use rayon::prelude::*;

/// Fused parallel RGB Tone Curves (256-entry LUTs) + luminance-weighted Shadows / Midtones /
/// Highlights Color Balance in-place on ARGB pixels (or zero-copy locked `AndroidBitmap`).
#[allow(clippy::too_many_arguments)]
pub fn apply_color_grading_in_place(
    pixels: &mut [i32],
    use_curves: bool,
    master_lut: &[i32],
    red_lut: &[i32],
    green_lut: &[i32],
    blue_lut: &[i32],
    use_balance: bool,
    shadows_rgb: &[f32; 3],
    midtones_rgb: &[f32; 3],
    highlights_rgb: &[f32; 3],
) -> bool {
    if !use_curves && !use_balance {
        return true;
    }
    if use_curves
        && (master_lut.len() < 256
            || red_lut.len() < 256
            || green_lut.len() < 256
            || blue_lut.len() < 256)
    {
        return false;
    }

    let mut w_shadow = [0.0_f32; 256];
    let mut w_mid = [0.0_f32; 256];
    let mut w_high = [0.0_f32; 256];
    if use_balance {
        for l in 0..256 {
            let n = l as f32 / 255.0;
            let ds = n / 0.35;
            w_shadow[l] = (-ds * ds).exp();
            let dm = (n - 0.5) / 0.28;
            w_mid[l] = (-dm * dm).exp();
            let dh = (1.0 - n) / 0.35;
            w_high[l] = (-dh * dh).exp();
        }
    }

    let scale = 0.85_f32;
    let san = |v: f32| if v.is_finite() { v } else { 0.0 };
    let sh = [san(shadows_rgb[0]), san(shadows_rgb[1]), san(shadows_rgb[2])];
    let md = [san(midtones_rgb[0]), san(midtones_rgb[1]), san(midtones_rgb[2])];
    let hi = [san(highlights_rgb[0]), san(highlights_rgb[1]), san(highlights_rgb[2])];

    pixels.par_chunks_mut(4096).for_each(|chunk| {
        for slot in chunk.iter_mut() {
            let px = *slot as u32;
            let a = (px >> 24) & 0xFF;
            if a == 0 {
                continue;
            }
            let mut r = ((px >> 16) & 0xFF) as usize;
            let mut g = ((px >> 8) & 0xFF) as usize;
            let mut b = (px & 0xFF) as usize;

            if use_curves {
                let mr = (master_lut[r]).clamp(0, 255) as usize;
                let mg = (master_lut[g]).clamp(0, 255) as usize;
                let mb = (master_lut[b]).clamp(0, 255) as usize;
                r = (red_lut[mr]).clamp(0, 255) as usize;
                g = (green_lut[mg]).clamp(0, 255) as usize;
                b = (blue_lut[mb]).clamp(0, 255) as usize;
            }

            if use_balance {
                let lum = ((77 * r + 150 * g + 29 * b) >> 8).min(255);
                let ws = w_shadow[lum];
                let wm = w_mid[lum];
                let wh = w_high[lum];
                let dr = (sh[0] * ws + md[0] * wm + hi[0] * wh) * scale;
                let dg = (sh[1] * ws + md[1] * wm + hi[1] * wh) * scale;
                let db = (sh[2] * ws + md[2] * wm + hi[2] * wh) * scale;
                r = (r as f32 + dr).round().clamp(0.0, 255.0) as usize;
                g = (g as f32 + dg).round().clamp(0.0, 255.0) as usize;
                b = (b as f32 + db).round().clamp(0.0, 255.0) as usize;
            }

            *slot = ((a << 24) | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32)) as i32;
        }
    });

    true
}

/// Parallel Alpha / Inverted Alpha / Luma / Inverted Luma Track Matte Porter-Duff `SRC_OVER`
/// compositing (`out_pixels` updated in-place).
///
/// `mode_ord`:
/// - `0` = ALPHA_MATTE / VECTOR_CONTOUR
/// - `1` = INVERTED_ALPHA_MATTE
/// - `2` = LUMA_MATTE
/// - `3` = INVERTED_LUMA_MATTE
pub fn composite_matte_in_place(
    base_pixels: &[i32],
    clip_pixels: &[i32],
    mode_ord: i32,
    out_pixels: &mut [i32],
) -> bool {
    let n = out_pixels.len();
    if n == 0 || base_pixels.len() < n || clip_pixels.len() < n {
        return false;
    }

    out_pixels
        .par_chunks_mut(4096)
        .enumerate()
        .for_each(|(chunk_idx, dst_chunk)| {
            let base_off = chunk_idx * 4096;
            for (local_i, dst_slot) in dst_chunk.iter_mut().enumerate() {
                let k = base_off + local_i;
                let c_px = clip_pixels[k] as u32;
                let ca = (c_px >> 24) & 0xFF;
                if ca == 0 {
                    continue;
                }
                let b_px = base_pixels[k] as u32;
                let ba_u = (b_px >> 24) & 0xFF;
                let src_a = if mode_ord == 0 {
                    ((ca * ba_u + 127) / 255).min(255)
                } else if mode_ord == 1 {
                    ((ca * (255 - ba_u) + 127) / 255).min(255)
                } else {
                    let ba = ba_u as f32;
                    let br = ((b_px >> 16) & 0xFF) as f32;
                    let bg = ((b_px >> 8) & 0xFF) as f32;
                    let bb = (b_px & 0xFF) as f32;
                    let luma = ((0.299 * br + 0.587 * bg + 0.114 * bb) * (1.0 / 255.0))
                        * (ba * (1.0 / 255.0));
                    let factor = if mode_ord == 2 { luma } else { 1.0 - luma };
                    ((ca as f32 * factor).round() as i32).clamp(0, 255) as u32
                };
                if src_a == 0 {
                    continue;
                }
                let dst_px = *dst_slot as u32;
                let dst_a = (dst_px >> 24) & 0xFF;
                if dst_a == 0 || src_a == 255 {
                    *dst_slot = ((src_a << 24) | (c_px & 0x00FF_FFFF)) as i32;
                } else {
                    let sa = src_a as f32 * (1.0 / 255.0);
                    let da = dst_a as f32 * (1.0 / 255.0);
                    let inv_sa = 1.0 - sa;
                    let out_a = sa + da * inv_sa;
                    if out_a > 1e-4 {
                        let inv_oa = 1.0 / out_a;
                        let sr = ((c_px >> 16) & 0xFF) as f32;
                        let sg = ((c_px >> 8) & 0xFF) as f32;
                        let sb = (c_px & 0xFF) as f32;
                        let dr = ((dst_px >> 16) & 0xFF) as f32;
                        let dg = ((dst_px >> 8) & 0xFF) as f32;
                        let db = (dst_px & 0xFF) as f32;
                        let r = ((sr * sa + dr * da * inv_sa) * inv_oa)
                            .round()
                            .clamp(0.0, 255.0) as u32;
                        let g = ((sg * sa + dg * da * inv_sa) * inv_oa)
                            .round()
                            .clamp(0.0, 255.0) as u32;
                        let b = ((sb * sa + db * da * inv_sa) * inv_oa)
                            .round()
                            .clamp(0.0, 255.0) as u32;
                        let oa = (out_a * 255.0).round().clamp(0.0, 255.0) as u32;
                        *dst_slot = ((oa << 24) | (r << 16) | (g << 8) | b) as i32;
                    }
                }
            }
        });

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn color_grading_and_luma_matte_produce_expected_pixels() {
        let mut px = [0xFF404040_u32 as i32, 0x00000000];
        let mut master = [0_i32; 256];
        for i in 0..256 {
            master[i] = (i as i32 * 2).min(255);
        }
        let ident: [i32; 256] = core::array::from_fn(|i| i as i32);
        assert!(apply_color_grading_in_place(
            &mut px,
            true,
            &master,
            &ident,
            &ident,
            &ident,
            true,
            &[20.0, 0.0, 0.0],
            &[0.0, 0.0, 0.0],
            &[0.0, 0.0, 0.0],
        ));
        let r = ((px[0] as u32) >> 16) & 0xFF;
        assert!(r > 128, "curve + warm shadow shift should brighten red channel, got {r}");
        assert_eq!(px[1], 0, "transparent pixel must stay transparent");

        let base = [0xFFFFFFFF_u32 as i32, 0xFF000000_u32 as i32];
        let clip = [0xFFFF0000_u32 as i32, 0xFFFF0000_u32 as i32];
        let mut out = [0_i32; 2];
        assert!(composite_matte_in_place(&base, &clip, 2, &mut out)); // LUMA_MATTE
        assert_eq!(((out[0] as u32) >> 24) & 0xFF, 255);
        assert_eq!(((out[1] as u32) >> 24) & 0xFF, 0);
    }
}
