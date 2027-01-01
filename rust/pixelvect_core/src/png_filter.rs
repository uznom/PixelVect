use crate::simd_lut::{argb_to_rgba_le_slice, png_sad_signed};
use rayon::prelude::*;

#[inline(always)]
fn paeth_predictor(a: u8, b: u8, c: u8) -> u8 {
    let ai = a as i32;
    let bi = b as i32;
    let ci = c as i32;
    let p = ai + bi - ci;
    let pa = (p - ai).abs();
    let pb = (p - bi).abs();
    let pc = (p - ci).abs();
    if pa <= pb && pa <= pc {
        a
    } else if pb <= pc {
        b
    } else {
        c
    }
}

#[inline]
fn argb_to_rgba_opt_cmyk(raw: i32, cmyk_soft_proof: bool) -> [u8; 4] {
    let px = raw as u32;
    let a = ((px >> 24) & 0xFF) as u8;
    let r = ((px >> 16) & 0xFF) as u8;
    let g = ((px >> 8) & 0xFF) as u8;
    let b = (px & 0xFF) as u8;
    if !cmyk_soft_proof || a == 0 {
        return [r, g, b, a];
    }
    let rf = r as f32;
    let gf = g as f32;
    let bf = b as f32;
    let luma = 0.2126 * rf + 0.7152 * gf + 0.0722 * bf;
    let sr = luma + (rf - luma) * 0.84;
    let sg = luma + (gf - luma) * 0.84;
    let sb = luma + (bf - luma) * 0.84;
    let nr = (sr * 0.96 + sg * 0.01 + 6.0).round().clamp(0.0, 255.0) as u8;
    let ng = (sg * 0.95 + sb * 0.01 + 6.0).round().clamp(0.0, 255.0) as u8;
    let nb = (sg * 0.01 + sb * 0.91 + 8.0).round().clamp(0.0, 255.0) as u8;
    [nr, ng, nb, a]
}

/// Converts a horizontal ARGB strip to RGBA (with optional fused CMYK press soft-proofing)
/// and applies RFC-2083 adaptive per-row PNG filtering (None/Sub/Up/Average/Paeth) choosing
/// the minimum-SAD filter per scanline in parallel via `rayon` + ARM NEON SAD.
pub fn filter_png_strip_adaptive(
    pixels: &[i32],
    width: usize,
    height: usize,
    cmyk_soft_proof: bool,
    prev_row_rgba_inout: &mut [u8],
    out_filtered: &mut [u8],
) -> bool {
    let n = match width.checked_mul(height) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    let row_bytes = match width.checked_mul(4) {
        Some(v) => v,
        None => return false,
    };
    let stride = row_bytes + 1;
    let out_len = match stride.checked_mul(height) {
        Some(v) => v,
        None => return false,
    };
    if pixels.len() < n || prev_row_rgba_inout.len() < row_bytes || out_filtered.len() < out_len {
        return false;
    }

    // 1. Convert strip ARGB -> contiguous RGBA (NEON 16-px swizzle when CMYK soft-proof disabled)
    let strip_bytes = match row_bytes.checked_mul(height) {
        Some(v) => v,
        None => return false,
    };
    let mut rgba_strip = vec![0_u8; strip_bytes];
    rgba_strip
        .par_chunks_mut(row_bytes)
        .enumerate()
        .for_each(|(y, dst_row)| {
            let src_row = &pixels[y * width..(y + 1) * width];
            if !cmyk_soft_proof {
                argb_to_rgba_le_slice(src_row, dst_row);
            } else {
                for (x, &px) in src_row.iter().enumerate() {
                    let c = argb_to_rgba_opt_cmyk(px, true);
                    let off = x * 4;
                    dst_row[off] = c[0];
                    dst_row[off + 1] = c[1];
                    dst_row[off + 2] = c[2];
                    dst_row[off + 3] = c[3];
                }
            }
        });

    // 2. Evaluate all 5 PNG predictors in band-parallel batches, reusing candidate buffers
    //    and scoring each candidate with NEON `png_sad_signed`.
    let prev_top: &[u8] = &prev_row_rgba_inout[..row_bytes];
    let rgba_ref: &[u8] = &rgba_strip;
    let rows_per_band = (height / rayon::current_num_threads().max(1)).clamp(4, 32);

    out_filtered[..out_len]
        .par_chunks_mut(stride * rows_per_band)
        .enumerate()
        .for_each(|(band_idx, band_out)| {
            let y_start = band_idx * rows_per_band;
            let band_rows = band_out.len() / stride;
            let mut sub_buf = vec![0_u8; row_bytes];
            let mut up_buf = vec![0_u8; row_bytes];
            let mut avg_buf = vec![0_u8; row_bytes];
            let mut paeth_buf = vec![0_u8; row_bytes];

            for local_y in 0..band_rows {
                let y = y_start + local_y;
                let cur = &rgba_ref[y * row_bytes..(y + 1) * row_bytes];
                let up = if y == 0 {
                    prev_top
                } else {
                    &rgba_ref[(y - 1) * row_bytes..y * row_bytes]
                };

                for i in 0..row_bytes {
                    let x = cur[i];
                    let a = if i >= 4 { cur[i - 4] } else { 0 };
                    let b = up[i];
                    let c = if i >= 4 { up[i - 4] } else { 0 };
                    sub_buf[i] = x.wrapping_sub(a);
                    up_buf[i] = x.wrapping_sub(b);
                    let avg = (((a as u16) + (b as u16)) >> 1) as u8;
                    avg_buf[i] = x.wrapping_sub(avg);
                    paeth_buf[i] = x.wrapping_sub(paeth_predictor(a, b, c));
                }

                let sad_none = png_sad_signed(cur);
                let sad_sub = png_sad_signed(&sub_buf);
                let sad_up = png_sad_signed(&up_buf);
                let sad_avg = png_sad_signed(&avg_buf);
                let sad_paeth = png_sad_signed(&paeth_buf);

                let mut best_type: u8 = 0;
                let mut best_sad = sad_none;
                if sad_sub < best_sad {
                    best_sad = sad_sub;
                    best_type = 1;
                }
                if sad_up < best_sad {
                    best_sad = sad_up;
                    best_type = 2;
                }
                if sad_avg < best_sad {
                    best_sad = sad_avg;
                    best_type = 3;
                }
                if sad_paeth < best_sad {
                    best_type = 4;
                }

                let out_row = &mut band_out[local_y * stride..(local_y + 1) * stride];
                out_row[0] = best_type;
                let dst = &mut out_row[1..];
                match best_type {
                    0 => dst.copy_from_slice(cur),
                    1 => dst.copy_from_slice(&sub_buf),
                    2 => dst.copy_from_slice(&up_buf),
                    3 => dst.copy_from_slice(&avg_buf),
                    _ => dst.copy_from_slice(&paeth_buf),
                }
            }
        });

    let last_row = &rgba_strip[(height - 1) * row_bytes..height * row_bytes];
    prev_row_rgba_inout[..row_bytes].copy_from_slice(last_row);
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    fn unfilter_row(filter_type: u8, filtered: &[u8], prev: &[u8], out: &mut [u8]) {
        for i in 0..filtered.len() {
            let a = if i >= 4 { out[i - 4] } else { 0 };
            let b = prev[i];
            let c = if i >= 4 { prev[i - 4] } else { 0 };
            out[i] = match filter_type {
                0 => filtered[i],
                1 => filtered[i].wrapping_add(a),
                2 => filtered[i].wrapping_add(b),
                3 => filtered[i].wrapping_add((((a as u16) + (b as u16)) >> 1) as u8),
                4 => filtered[i].wrapping_add(paeth_predictor(a, b, c)),
                _ => filtered[i],
            };
        }
    }

    #[test]
    fn adaptive_filter_roundtrips_gradient_bit_identically() {
        let w = 64;
        let h = 16;
        let mut pixels = vec![0_i32; w * h];
        for y in 0..h {
            for x in 0..w {
                let r = ((x * 4) & 0xFF) as u32;
                let g = ((y * 16) & 0xFF) as u32;
                let b = (((x + y) * 3) & 0xFF) as u32;
                pixels[y * w + x] = (0xFF00_0000 | (r << 16) | (g << 8) | b) as i32;
            }
        }
        let row_bytes = w * 4;
        let stride = row_bytes + 1;
        let mut prev_row = vec![0_u8; row_bytes];
        let mut filtered = vec![0_u8; stride * h];
        assert!(filter_png_strip_adaptive(
            &pixels, w, h, false, &mut prev_row, &mut filtered
        ));

        let mut recon_prev = vec![0_u8; row_bytes];
        let mut recon_cur = vec![0_u8; row_bytes];
        for y in 0..h {
            let ftype = filtered[y * stride];
            let fdata = &filtered[y * stride + 1..(y + 1) * stride];
            unfilter_row(ftype, fdata, &recon_prev, &mut recon_cur);
            for x in 0..w {
                let px = pixels[y * w + x] as u32;
                assert_eq!(recon_cur[x * 4], ((px >> 16) & 0xFF) as u8);
                assert_eq!(recon_cur[x * 4 + 1], ((px >> 8) & 0xFF) as u8);
                assert_eq!(recon_cur[x * 4 + 2], (px & 0xFF) as u8);
                assert_eq!(recon_cur[x * 4 + 3], ((px >> 24) & 0xFF) as u8);
            }
            recon_prev.copy_from_slice(&recon_cur);
        }
    }
}
