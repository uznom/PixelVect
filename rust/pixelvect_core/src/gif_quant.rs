use rayon::prelude::*;
use std::cmp::Ordering;
use std::collections::BinaryHeap;

#[derive(Clone, Copy)]
struct ColorBin {
    r: u8,
    g: u8,
    b: u8,
    count: u32,
}

struct ColorBox {
    bins: Vec<ColorBin>,
    min_r: u8,
    max_r: u8,
    min_g: u8,
    max_g: u8,
    min_b: u8,
    max_b: u8,
    total_count: u64,
    priority: f64,
}

impl ColorBox {
    fn new(bins: Vec<ColorBin>) -> Self {
        let mut lo_r = 255_u8;
        let mut hi_r = 0_u8;
        let mut lo_g = 255_u8;
        let mut hi_g = 0_u8;
        let mut lo_b = 255_u8;
        let mut hi_b = 0_u8;
        let mut total = 0_u64;
        for bin in &bins {
            lo_r = lo_r.min(bin.r);
            hi_r = hi_r.max(bin.r);
            lo_g = lo_g.min(bin.g);
            hi_g = hi_g.max(bin.g);
            lo_b = lo_b.min(bin.b);
            hi_b = hi_b.max(bin.b);
            total += bin.count as u64;
        }
        let span = (hi_r - lo_r).max(hi_g - lo_g).max(hi_b - lo_b) as f64;
        let priority = if bins.len() <= 1 || span == 0.0 {
            0.0
        } else {
            span * ((total as f64) + 2.0).ln()
        };
        Self {
            bins,
            min_r: lo_r,
            max_r: hi_r,
            min_g: lo_g,
            max_g: hi_g,
            min_b: lo_b,
            max_b: hi_b,
            total_count: total,
            priority,
        }
    }

    fn can_split(&self) -> bool {
        self.bins.len() > 1 && self.priority > 0.0
    }

    fn split(mut self) -> (Self, Self) {
        let span_r = self.max_r - self.min_r;
        let span_g = self.max_g - self.min_g;
        let span_b = self.max_b - self.min_b;
        if span_g >= span_r && span_g >= span_b {
            self.bins.sort_unstable_by_key(|b| b.g);
        } else if span_r >= span_b {
            self.bins.sort_unstable_by_key(|b| b.r);
        } else {
            self.bins.sort_unstable_by_key(|b| b.b);
        }
        let half = self.total_count / 2;
        let mut acc = 0_u64;
        let mut split_idx = 1_usize;
        let last = self.bins.len() - 1;
        for (i, b) in self.bins[..last].iter().enumerate() {
            acc += b.count as u64;
            if acc >= half {
                split_idx = (i + 1).clamp(1, last);
                break;
            }
        }
        let right = self.bins.split_off(split_idx);
        (Self::new(self.bins), Self::new(right))
    }

    fn average_rgb(&self) -> [u8; 3] {
        let mut sr = 0_u64;
        let mut sg = 0_u64;
        let mut sb = 0_u64;
        let mut sc = 0_u64;
        for b in &self.bins {
            let c = b.count as u64;
            sr += b.r as u64 * c;
            sg += b.g as u64 * c;
            sb += b.b as u64 * c;
            sc += c;
        }
        if sc == 0 {
            return [0, 0, 0];
        }
        [
            (sr / sc).min(255) as u8,
            (sg / sc).min(255) as u8,
            (sb / sc).min(255) as u8,
        ]
    }
}

impl PartialEq for ColorBox {
    fn eq(&self, other: &Self) -> bool {
        self.priority == other.priority
    }
}
impl Eq for ColorBox {}
impl PartialOrd for ColorBox {
    fn partial_cmp(&self, other: &Self) -> Option<Ordering> {
        Some(self.cmp(other))
    }
}
impl Ord for ColorBox {
    fn cmp(&self, other: &Self) -> Ordering {
        self.priority
            .partial_cmp(&other.priority)
            .unwrap_or(Ordering::Equal)
    }
}

/// Parallel adaptive 256-color Median-Cut palette builder operating on a 15-bit RGB histogram.
/// Writes 768 bytes (256 * RGB) into `out_palette_768`.
pub fn build_median_cut_256_palette(packed_pixels: &[i32], out_palette_768: &mut [i8]) -> bool {
    if packed_pixels.is_empty() || out_palette_768.len() < 768 {
        return false;
    }

    let stride = (packed_pixels.len() / 28_000).max(1);
    let (hist_count, hist_r, hist_g, hist_b) = if packed_pixels.len() >= 32_768 {
        packed_pixels
            .par_chunks(16_384)
            .fold(
                || {
                    (
                        vec![0_u32; 32768],
                        vec![0_u64; 32768],
                        vec![0_u64; 32768],
                        vec![0_u64; 32768],
                    )
                },
                |mut acc, chunk| {
                    let mut i = 0;
                    while i < chunk.len() {
                        let px = chunk[i] as u32;
                        let r = (px >> 16) & 0xFF;
                        let g = (px >> 8) & 0xFF;
                        let b = px & 0xFF;
                        let key = (((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3)) as usize;
                        acc.0[key] += 1;
                        acc.1[key] += r as u64;
                        acc.2[key] += g as u64;
                        acc.3[key] += b as u64;
                        i += stride;
                    }
                    acc
                },
            )
            .reduce(
                || {
                    (
                        vec![0_u32; 32768],
                        vec![0_u64; 32768],
                        vec![0_u64; 32768],
                        vec![0_u64; 32768],
                    )
                },
                |mut a, b| {
                    for k in 0..32768 {
                        if b.0[k] != 0 {
                            a.0[k] += b.0[k];
                            a.1[k] += b.1[k];
                            a.2[k] += b.2[k];
                            a.3[k] += b.3[k];
                        }
                    }
                    a
                },
            )
    } else {
        let mut hc = vec![0_u32; 32768];
        let mut hr = vec![0_u64; 32768];
        let mut hg = vec![0_u64; 32768];
        let mut hb = vec![0_u64; 32768];
        let mut i = 0;
        while i < packed_pixels.len() {
            let px = packed_pixels[i] as u32;
            let r = (px >> 16) & 0xFF;
            let g = (px >> 8) & 0xFF;
            let b = px & 0xFF;
            let key = (((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3)) as usize;
            hc[key] += 1;
            hr[key] += r as u64;
            hg[key] += g as u64;
            hb[key] += b as u64;
            i += stride;
        }
        (hc, hr, hg, hb)
    };

    let mut bins = Vec::with_capacity(4096);
    for k in 0..32768 {
        let c = hist_count[k];
        if c > 0 {
            let cu = c as u64;
            bins.push(ColorBin {
                r: (hist_r[k] / cu).min(255) as u8,
                g: (hist_g[k] / cu).min(255) as u8,
                b: (hist_b[k] / cu).min(255) as u8,
                count: c,
            });
        }
    }

    out_palette_768[..768].fill(0);
    if bins.is_empty() {
        return true;
    }

    let mut pq = BinaryHeap::with_capacity(256);
    pq.push(ColorBox::new(bins));
    while pq.len() < 256 {
        let can = pq.peek().map(|b| b.can_split()).unwrap_or(false);
        if !can {
            break;
        }
        if let Some(top) = pq.pop() {
            let (left, right) = top.split();
            pq.push(left);
            pq.push(right);
        }
    }

    for (idx, b) in pq.into_iter().take(256).enumerate() {
        let rgb = b.average_rgb();
        out_palette_768[idx * 3] = rgb[0] as i8;
        out_palette_768[idx * 3 + 1] = rgb[1] as i8;
        out_palette_768[idx * 3 + 2] = rgb[2] as i8;
    }
    true
}

#[inline]
fn nearest_palette_cached(
    r: i32,
    g: i32,
    b: i32,
    pal_r: &[i32; 256],
    pal_g: &[i32; 256],
    pal_b: &[i32; 256],
    lut: &mut [i16],
) -> usize {
    let key = (((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3)) as usize;
    let cached = lut[key];
    if cached >= 0 {
        return cached as usize;
    }
    let mut best_idx = 0_usize;
    let mut best_dist = i32::MAX;
    for p in 0..256 {
        let dr = r - pal_r[p];
        let dg = g - pal_g[p];
        let db = b - pal_b[p];
        let d = 2 * dr * dr + 4 * dg * dg + db * db;
        if d < best_dist {
            best_dist = d;
            best_idx = p;
            if d == 0 {
                break;
            }
        }
    }
    lut[key] = best_idx as i16;
    best_idx
}

/// Fast Floyd-Steinberg error-diffusion GIF quantizer using two rolling row buffers
/// (O(width) memory instead of O(width*height)) and a lazy 32K 15-bit LUT cache.
pub fn quantize_floyd_steinberg(
    pixels: &[i32],
    width: usize,
    height: usize,
    palette_rgb: &[i32],
    out_indices: &mut [i8],
) -> bool {
    let total = match width.checked_mul(height) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if pixels.len() < total || palette_rgb.len() < 256 || out_indices.len() < total {
        return false;
    }

    let mut pal_r = [0_i32; 256];
    let mut pal_g = [0_i32; 256];
    let mut pal_b = [0_i32; 256];
    for i in 0..256 {
        let rgb = palette_rgb[i] as u32;
        pal_r[i] = ((rgb >> 16) & 0xFF) as i32;
        pal_g[i] = ((rgb >> 8) & 0xFF) as i32;
        pal_b[i] = (rgb & 0xFF) as i32;
    }

    let mut lut = vec![-1_i16; 32768];
    let mut cur_r = vec![0_i32; width];
    let mut cur_g = vec![0_i32; width];
    let mut cur_b = vec![0_i32; width];
    let mut nxt_r = vec![0_i32; width];
    let mut nxt_g = vec![0_i32; width];
    let mut nxt_b = vec![0_i32; width];

    for x in 0..width {
        let px = pixels[x] as u32;
        cur_r[x] = ((px >> 16) & 0xFF) as i32;
        cur_g[x] = ((px >> 8) & 0xFF) as i32;
        cur_b[x] = (px & 0xFF) as i32;
    }

    for y in 0..height {
        let row = y * width;
        let has_next_row = y + 1 < height;
        if has_next_row {
            let next_row = (y + 1) * width;
            for x in 0..width {
                let px = pixels[next_row + x] as u32;
                nxt_r[x] = ((px >> 16) & 0xFF) as i32;
                nxt_g[x] = ((px >> 8) & 0xFF) as i32;
                nxt_b[x] = (px & 0xFF) as i32;
            }
        }
        for x in 0..width {
            let old_r = cur_r[x].clamp(0, 255);
            let old_g = cur_g[x].clamp(0, 255);
            let old_b = cur_b[x].clamp(0, 255);

            let pal_idx = nearest_palette_cached(
                old_r, old_g, old_b, &pal_r, &pal_g, &pal_b, &mut lut,
            );
            out_indices[row + x] = (pal_idx as u8) as i8;

            let err_r = (old_r - pal_r[pal_idx]).clamp(-64, 64);
            let err_g = (old_g - pal_g[pal_idx]).clamp(-64, 64);
            let err_b = (old_b - pal_b[pal_idx]).clamp(-64, 64);

            if x + 1 < width {
                cur_r[x + 1] += (err_r * 7) >> 4;
                cur_g[x + 1] += (err_g * 7) >> 4;
                cur_b[x + 1] += (err_b * 7) >> 4;
            }
            if has_next_row {
                if x > 0 {
                    nxt_r[x - 1] += (err_r * 3) >> 4;
                    nxt_g[x - 1] += (err_g * 3) >> 4;
                    nxt_b[x - 1] += (err_b * 3) >> 4;
                }
                nxt_r[x] += (err_r * 5) >> 4;
                nxt_g[x] += (err_g * 5) >> 4;
                nxt_b[x] += (err_b * 5) >> 4;
                if x + 1 < width {
                    nxt_r[x + 1] += err_r >> 4;
                    nxt_g[x + 1] += err_g >> 4;
                    nxt_b[x + 1] += err_b >> 4;
                }
            }
        }
        if has_next_row {
            std::mem::swap(&mut cur_r, &mut nxt_r);
            std::mem::swap(&mut cur_g, &mut nxt_g);
            std::mem::swap(&mut cur_b, &mut nxt_b);
        }
    }

    true
}

/// Ultra-fast fully parallel 4x4 ordered Bayer dithering quantizer for GIF frame export.
pub fn quantize_ordered_bayer(
    pixels: &[i32],
    width: usize,
    height: usize,
    palette_rgb: &[i32],
    out_indices: &mut [i8],
) -> bool {
    let total = match width.checked_mul(height) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if pixels.len() < total || palette_rgb.len() < 256 || out_indices.len() < total {
        return false;
    }

    const BAYER4: [[i32; 4]; 4] = [
        [-8, 0, -6, 2],
        [4, -4, 6, -2],
        [-5, 3, -7, 1],
        [7, -1, 5, -3],
    ];

    let mut pal_r = [0_i32; 256];
    let mut pal_g = [0_i32; 256];
    let mut pal_b = [0_i32; 256];
    for i in 0..256 {
        let rgb = palette_rgb[i] as u32;
        pal_r[i] = ((rgb >> 16) & 0xFF) as i32;
        pal_g[i] = ((rgb >> 8) & 0xFF) as i32;
        pal_b[i] = (rgb & 0xFF) as i32;
    }

    out_indices[..total]
        .par_chunks_mut(width)
        .enumerate()
        .for_each(|(y, out_row)| {
            let mut lut = vec![-1_i16; 32768];
            let b_row = &BAYER4[y & 3];
            let src_row = &pixels[y * width..(y + 1) * width];
            for (x, (dst, &raw)) in out_row.iter_mut().zip(src_row.iter()).enumerate() {
                let d = b_row[x & 3];
                let px = raw as u32;
                let r = (((px >> 16) & 0xFF) as i32 + d).clamp(0, 255);
                let g = (((px >> 8) & 0xFF) as i32 + d).clamp(0, 255);
                let b = ((px & 0xFF) as i32 + d).clamp(0, 255);
                let idx = nearest_palette_cached(r, g, b, &pal_r, &pal_g, &pal_b, &mut lut);
                *dst = (idx as u8) as i8;
            }
        });

    true
}

/// Variable-bit-width GIF89a LZW encoder producing complete sub-block framed data
/// (starting with `min_code_size` byte and ending with `0x00` block terminator).
pub fn encode_gif_lzw(indices: &[i8], min_code_size: u8) -> Vec<u8> {
    let min_cs = min_code_size.clamp(2, 8);
    let mut out = Vec::with_capacity(indices.len() / 2 + 64);
    out.push(min_cs);

    let clear_code = 1_u32 << min_cs;
    let eoi_code = clear_code + 1;

    const TABLE_SIZE: usize = 5003;
    let mut keys = [-1_i32; TABLE_SIZE];
    let mut vals = [0_u16; TABLE_SIZE];

    let mut code_size = (min_cs + 1) as u32;
    let mut next_code = eoi_code + 1;
    let mut cur_bit_buf: u32 = 0;
    let mut cur_bit_count: u32 = 0;

    let mut sub_block = [0_u8; 255];
    let mut sub_len = 0_usize;

    let flush_sub = |out: &mut Vec<u8>, sub_block: &[u8; 255], sub_len: &mut usize| {
        if *sub_len > 0 {
            out.push(*sub_len as u8);
            out.extend_from_slice(&sub_block[..*sub_len]);
            *sub_len = 0;
        }
    };

    let emit_code = |code: u32,
                     code_size: u32,
                     cur_bit_buf: &mut u32,
                     cur_bit_count: &mut u32,
                     sub_block: &mut [u8; 255],
                     sub_len: &mut usize,
                     out: &mut Vec<u8>| {
        *cur_bit_buf |= code << *cur_bit_count;
        *cur_bit_count += code_size;
        while *cur_bit_count >= 8 {
            sub_block[*sub_len] = (*cur_bit_buf & 0xFF) as u8;
            *sub_len += 1;
            *cur_bit_buf >>= 8;
            *cur_bit_count -= 8;
            if *sub_len == 255 {
                flush_sub(out, sub_block, sub_len);
            }
        }
    };

    emit_code(
        clear_code,
        code_size,
        &mut cur_bit_buf,
        &mut cur_bit_count,
        &mut sub_block,
        &mut sub_len,
        &mut out,
    );

    if indices.is_empty() {
        emit_code(
            eoi_code,
            code_size,
            &mut cur_bit_buf,
            &mut cur_bit_count,
            &mut sub_block,
            &mut sub_len,
            &mut out,
        );
        if cur_bit_count > 0 {
            sub_block[sub_len] = (cur_bit_buf & 0xFF) as u8;
            sub_len += 1;
        }
        flush_sub(&mut out, &sub_block, &mut sub_len);
        out.push(0);
        return out;
    }

    let mut prefix = (indices[0] as u8) as u32;
    for &raw_k in &indices[1..] {
        let k = (raw_k as u8) as u32;
        let key = ((prefix << 8) | k) as i32;
        let mut slot = ((key as u32).wrapping_mul(2654435761) & 0x7FFF_FFFF) as usize % TABLE_SIZE;
        let mut found: i32 = -1;
        while keys[slot] != -1 {
            if keys[slot] == key {
                found = vals[slot] as i32;
                break;
            }
            slot = (slot + 1) % TABLE_SIZE;
        }
        if found != -1 {
            prefix = found as u32;
        } else {
            emit_code(
                prefix,
                code_size,
                &mut cur_bit_buf,
                &mut cur_bit_count,
                &mut sub_block,
                &mut sub_len,
                &mut out,
            );
            if next_code < 4096 {
                keys[slot] = key;
                vals[slot] = next_code as u16;
                if next_code == (1_u32 << code_size) && code_size < 12 {
                    code_size += 1;
                }
                next_code += 1;
            } else {
                emit_code(
                    clear_code,
                    code_size,
                    &mut cur_bit_buf,
                    &mut cur_bit_count,
                    &mut sub_block,
                    &mut sub_len,
                    &mut out,
                );
                keys.fill(-1);
                code_size = (min_cs + 1) as u32;
                next_code = eoi_code + 1;
            }
            prefix = k;
        }
    }

    emit_code(
        prefix,
        code_size,
        &mut cur_bit_buf,
        &mut cur_bit_count,
        &mut sub_block,
        &mut sub_len,
        &mut out,
    );
    emit_code(
        eoi_code,
        code_size,
        &mut cur_bit_buf,
        &mut cur_bit_count,
        &mut sub_block,
        &mut sub_len,
        &mut out,
    );
    if cur_bit_count > 0 {
        sub_block[sub_len] = (cur_bit_buf & 0xFF) as u8;
        sub_len += 1;
    }
    flush_sub(&mut out, &sub_block, &mut sub_len);
    out.push(0);
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn quantizes_gradient_using_multiple_palette_entries() {
        let mut pal = [0_i32; 256];
        for i in 0..256 {
            pal[i] = ((i as i32) << 16) | ((i as i32) << 8) | (i as i32);
        }
        let w = 32;
        let h = 8;
        let mut pixels = vec![0_i32; w * h];
        for y in 0..h {
            for x in 0..w {
                let v = (x * 8).min(255) as u32;
                pixels[y * w + x] = (0xFF000000 | (v << 16) | (v << 8) | v) as i32;
            }
        }
        let mut out_fs = vec![0_i8; w * h];
        let mut out_bayer = vec![0_i8; w * h];
        assert!(quantize_floyd_steinberg(&pixels, w, h, &pal, &mut out_fs));
        assert!(quantize_ordered_bayer(&pixels, w, h, &pal, &mut out_bayer));
        assert!((out_fs[w - 1] as u8) > (out_fs[0] as u8) + 100);
        assert!((out_bayer[w - 1] as u8) > (out_bayer[0] as u8) + 100);
    }

    #[test]
    fn median_cut_and_lzw_compress_image() {
        let mut pixels = Vec::with_capacity(64 * 64);
        for y in 0..64 {
            for x in 0..64 {
                let r = (x * 4).min(255) as u32;
                let g = (y * 4).min(255) as u32;
                let b = ((x + y) * 2).min(255) as u32;
                pixels.push((0xFF000000 | (r << 16) | (g << 8) | b) as i32);
            }
        }
        let mut pal768 = [0_i8; 768];
        assert!(build_median_cut_256_palette(&pixels, &mut pal768));

        let mut indices = vec![0_i8; 256];
        for i in 0..256 {
            indices[i] = (i % 4) as i8;
        }
        let lzw = encode_gif_lzw(&indices, 8);
        assert_eq!(lzw[0], 8);
        assert_eq!(*lzw.last().unwrap(), 0);
        assert!(lzw.len() < indices.len(), "LZW should compress repeating pattern");
    }
}
