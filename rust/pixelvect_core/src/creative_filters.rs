//! Parallel creative raster filters, histogram analyzer, scanline lasso rasterizer,
//! and deterministic K-Means++ dominant photo palette extractor.

use rayon::prelude::*;

/// Parallel rotated dot-screen Halftone filter.
pub fn apply_halftone_in_place(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    dot_size: f32,
    angle_deg: f32,
    monochrome: bool,
) -> bool {
    let total = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return false,
    };
    let cell = dot_size.clamp(3.0, 48.0);
    let rad = (angle_deg as f64).to_radians() as f32;
    let cos_a = rad.cos();
    let sin_a = rad.sin();
    let half_cell = cell * 0.5;
    let max_rad = half_cell * 0.72;

    pixels[..total]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, row)| {
            let yf = y as f32;
            for (x, slot) in row.iter_mut().enumerate() {
                let px = *slot as u32;
                let a = (px >> 24) & 0xFF;
                if a == 0 {
                    continue;
                }
                let xf = x as f32;
                let rx = xf * cos_a - yf * sin_a;
                let ry = xf * sin_a + yf * cos_a;
                let gx = rx.rem_euclid(cell) - half_cell;
                let gy = ry.rem_euclid(cell) - half_cell;
                let dist = (gx * gx + gy * gy).sqrt();

                let r = ((px >> 16) & 0xFF) as f32;
                let g = ((px >> 8) & 0xFF) as f32;
                let b = (px & 0xFF) as f32;
                let lum = (0.299 * r + 0.587 * g + 0.114 * b) * (1.0 / 255.0);
                let dot_r = (1.0 - lum).max(0.0).sqrt() * max_rad;

                if dist <= dot_r {
                    let edge = ((dot_r - dist) + 0.5).clamp(0.0, 1.0);
                    if monochrome {
                        let v = ((1.0 - edge) * 245.0).round().clamp(0.0, 255.0) as u32;
                        *slot = ((a << 24) | (v << 16) | (v << 8) | v) as i32;
                    } else {
                        let nr = (r * (0.18 + 0.82 * (1.0 - edge))).round().clamp(0.0, 255.0) as u32;
                        let ng = (g * (0.18 + 0.82 * (1.0 - edge))).round().clamp(0.0, 255.0) as u32;
                        let nb = (b * (0.18 + 0.82 * (1.0 - edge))).round().clamp(0.0, 255.0) as u32;
                        *slot = ((a << 24) | (nr << 16) | (ng << 8) | nb) as i32;
                    }
                } else {
                    *slot = ((a << 24) | 0x00FA_F8F4) as i32;
                }
            }
        });
    true
}

/// Parallel block-average Mosaic Pixelate filter.
pub fn apply_pixelate_in_place(pixels: &mut [i32], w: usize, h: usize, block_size: usize) -> bool {
    let total = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return false,
    };
    let bs = block_size.clamp(2, 128);
    let src = pixels[..total].to_vec();
    let src_ref: &[i32] = &src;

    pixels[..total]
        .par_chunks_mut(w * bs)
        .enumerate()
        .for_each(|(band_i, band_out)| {
            let y0 = band_i * bs;
            let band_h = band_out.len() / w;
            let mut x0 = 0usize;
            while x0 < w {
                let x1 = (x0 + bs).min(w);
                let mut sr = 0_u64;
                let mut sg = 0_u64;
                let mut sb = 0_u64;
                let mut sa = 0_u64;
                let mut cnt = 0_u64;
                for ly in 0..band_h {
                    let row = (y0 + ly) * w;
                    for x in x0..x1 {
                        let u = src_ref[row + x] as u32;
                        sa += ((u >> 24) & 0xFF) as u64;
                        sr += ((u >> 16) & 0xFF) as u64;
                        sg += ((u >> 8) & 0xFF) as u64;
                        sb += (u & 0xFF) as u64;
                        cnt += 1;
                    }
                }
                let avg = if cnt > 0 {
                    let a = (sa / cnt).min(255) as u32;
                    let r = (sr / cnt).min(255) as u32;
                    let g = (sg / cnt).min(255) as u32;
                    let b = (sb / cnt).min(255) as u32;
                    ((a << 24) | (r << 16) | (g << 8) | b) as i32
                } else {
                    0
                };
                for ly in 0..band_h {
                    let dst_row = &mut band_out[ly * w..(ly + 1) * w];
                    dst_row[x0..x1].fill(avg);
                }
                x0 = x1;
            }
        });
    true
}

#[inline(always)]
fn hash2d(cx: i32, cy: i32, seed: u32) -> (f32, f32) {
    let mut h = (cx.wrapping_mul(374761393) as u32)
        ^ (cy.wrapping_mul(668265263) as u32)
        ^ seed.wrapping_mul(1442695041);
    h = (h ^ (h >> 13)).wrapping_mul(1274126177);
    let jx = (h & 0xFFFF) as f32 / 65535.0;
    let jy = ((h >> 16) & 0xFFFF) as f32 / 65535.0;
    (jx, jy)
}

/// Parallel jittered Voronoi Crystallize filter.
pub fn apply_crystallize_in_place(pixels: &mut [i32], w: usize, h: usize, cell_size: f32) -> bool {
    let total = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return false,
    };
    let cs = cell_size.clamp(4.0, 96.0);
    let inv_cs = 1.0 / cs;
    let src = pixels[..total].to_vec();
    let src_ref: &[i32] = &src;
    let wi = w as i32 - 1;
    let hi = h as i32 - 1;

    pixels[..total]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, row)| {
            let yf = y as f32;
            let gy = (yf * inv_cs).floor() as i32;
            for (x, slot) in row.iter_mut().enumerate() {
                let xf = x as f32;
                let gx = (xf * inv_cs).floor() as i32;
                let mut best_d = f32::MAX;
                let mut best_sx = x as i32;
                let mut best_sy = y as i32;
                for dy in -1..=1 {
                    let cy = gy + dy;
                    for dx in -1..=1 {
                        let cx = gx + dx;
                        let (jx, jy) = hash2d(cx, cy, 0xA53C_91D7);
                        let sx = (cx as f32 + jx) * cs;
                        let sy = (cy as f32 + jy) * cs;
                        let ex = xf - sx;
                        let ey = yf - sy;
                        let d = ex * ex + ey * ey;
                        if d < best_d {
                            best_d = d;
                            best_sx = sx.round() as i32;
                            best_sy = sy.round() as i32;
                        }
                    }
                }
                let px_x = best_sx.clamp(0, wi) as usize;
                let px_y = best_sy.clamp(0, hi) as usize;
                *slot = src_ref[px_y * w + px_x];
            }
        });
    true
}

/// Parallel radial Chromatic Aberration (RGB channel dispersion) filter.
pub fn apply_chromatic_aberration_in_place(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    offset_px: f32,
) -> bool {
    let total = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return false,
    };
    if offset_px.abs() < 0.05 {
        return true;
    }
    let src = pixels[..total].to_vec();
    let src_ref: &[i32] = &src;
    let cx = w as f32 * 0.5;
    let cy = h as f32 * 0.5;
    let inv_max_r = 1.0 / (cx.hypot(cy).max(1.0));
    let wi = w as i32 - 1;
    let hi = h as i32 - 1;

    pixels[..total]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, row)| {
            let dy = y as f32 - cy;
            for (x, slot) in row.iter_mut().enumerate() {
                let dx = x as f32 - cx;
                let dist = dx.hypot(dy);
                let scale = dist * inv_max_r * offset_px;
                let nx = if dist > 1e-4 { dx / dist } else { 0.0 };
                let ny = if dist > 1e-4 { dy / dist } else { 0.0 };
                let shift_x = (nx * scale).round() as i32;
                let shift_y = (ny * scale).round() as i32;

                let rx = (x as i32 + shift_x).clamp(0, wi) as usize;
                let ry = (y as i32 + shift_y).clamp(0, hi) as usize;
                let bx = (x as i32 - shift_x).clamp(0, wi) as usize;
                let by = (y as i32 - shift_y).clamp(0, hi) as usize;

                let center = src_ref[y * w + x] as u32;
                let r_px = src_ref[ry * w + rx] as u32;
                let b_px = src_ref[by * w + bx] as u32;

                let a = (center >> 24) & 0xFF;
                let r = (r_px >> 16) & 0xFF;
                let g = (center >> 8) & 0xFF;
                let b = b_px & 0xFF;
                *slot = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
            }
        });
    true
}

/// Parallel 256-bin R/G/B/Luminance histogram (`out_1024`: R[0..256], G[256..512], B[512..768], L[768..1024]).
pub fn compute_rgb_histogram(pixels: &[i32], out_1024: &mut [i32]) -> bool {
    if out_1024.len() < 1024 {
        return false;
    }
    let hist = pixels
        .par_chunks(16_384)
        .fold(
            || vec![0_u32; 1024],
            |mut acc, chunk| {
                for &raw in chunk {
                    let u = raw as u32;
                    if ((u >> 24) & 0xFF) < 8 {
                        continue;
                    }
                    let r = ((u >> 16) & 0xFF) as usize;
                    let g = ((u >> 8) & 0xFF) as usize;
                    let b = (u & 0xFF) as usize;
                    let l = ((77 * r + 150 * g + 29 * b) >> 8).min(255);
                    acc[r] += 1;
                    acc[256 + g] += 1;
                    acc[512 + b] += 1;
                    acc[768 + l] += 1;
                }
                acc
            },
        )
        .reduce(
            || vec![0_u32; 1024],
            |mut a, b| {
                for i in 0..1024 {
                    a[i] += b[i];
                }
                a
            },
        );

    for (dst, val) in out_1024[..1024].iter_mut().zip(hist.into_iter()) {
        *dst = val as i32;
    }
    true
}

/// Fast scanline even-odd polygon fill rasterizing a closed lasso polygon into a `w * h` mask.
pub fn rasterize_lasso_mask(poly_xy: &[f32], w: usize, h: usize, out_mask: &mut [u8]) -> bool {
    let total = match w.checked_mul(h) {
        Some(v) if v > 0 && out_mask.len() >= v => v,
        _ => return false,
    };
    let n = poly_xy.len() / 2;
    if n < 3 {
        out_mask[..total].fill(0);
        return true;
    }
    out_mask[..total]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, row)| {
            row.fill(0);
            let yf = y as f32 + 0.5;
            let mut xs: Vec<f32> = Vec::with_capacity(16);
            let mut j = n - 1;
            for i in 0..n {
                let xi = poly_xy[i * 2];
                let yi = poly_xy[i * 2 + 1];
                let xj = poly_xy[j * 2];
                let yj = poly_xy[j * 2 + 1];
                if (yi > yf) != (yj > yf) {
                    let t = (yf - yi) / (yj - yi);
                    xs.push(xi + t * (xj - xi));
                }
                j = i;
            }
            if xs.len() < 2 {
                return;
            }
            xs.sort_unstable_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
            let mut k = 0;
            while k + 1 < xs.len() {
                let x0 = xs[k].ceil().max(0.0) as usize;
                let x1 = xs[k + 1].floor().min((w - 1) as f32) as usize;
                if x0 <= x1 && x0 < w {
                    row[x0..=x1].fill(255);
                }
                k += 2;
            }
        });
    true
}

/// Deterministic K-Means++ dominant photo palette extractor returning `k` packed ARGB colors.
pub fn extract_photo_palette_kmeans(pixels: &[i32], k_req: usize) -> Vec<i32> {
    let k = k_req.clamp(1, 24);
    if pixels.is_empty() {
        return Vec::new();
    }
    let stride = (pixels.len() / 8000).max(1);
    let mut samples: Vec<[f32; 3]> = Vec::with_capacity(8000.min(pixels.len()));
    let mut i = 0;
    while i < pixels.len() {
        let u = pixels[i] as u32;
        if ((u >> 24) & 0xFF) >= 128 {
            samples.push([
                ((u >> 16) & 0xFF) as f32,
                ((u >> 8) & 0xFF) as f32,
                (u & 0xFF) as f32,
            ]);
        }
        i += stride;
    }
    if samples.is_empty() {
        return Vec::new();
    }
    let actual_k = k.min(samples.len());
    let mut centers: Vec<[f32; 3]> = Vec::with_capacity(actual_k);
    centers.push(samples[0]);
    let mut min_d = vec![f32::MAX; samples.len()];
    let mut seed: u64 = 0x517C_C1B7_2722_0A95;

    for _ in 1..actual_k {
        let Some(&last) = centers.last() else {
            break;
        };
        let mut total_d = 0.0_f64;
        for (idx, s) in samples.iter().enumerate() {
            let dr = s[0] - last[0];
            let dg = s[1] - last[1];
            let db = s[2] - last[2];
            let d = dr * dr + dg * dg + db * db;
            if d < min_d[idx] {
                min_d[idx] = d;
            }
            total_d += min_d[idx] as f64;
        }
        seed = seed
            .wrapping_mul(6364136223846793005)
            .wrapping_add(1442695040888963407);
        let rnd = ((seed >> 11) as f64) / ((1_u64 << 53) as f64);
        let mut target = rnd * total_d;
        let mut chosen = samples.len() - 1;
        for (idx, &d) in min_d.iter().enumerate() {
            target -= d as f64;
            if target <= 0.0 {
                chosen = idx;
                break;
            }
        }
        centers.push(samples[chosen]);
    }

    let mut sums = vec![[0.0_f64; 3]; actual_k];
    let mut counts = vec![0_u64; actual_k];
    for _ in 0..8 {
        for s in &mut sums {
            *s = [0.0; 3];
        }
        counts.fill(0);
        for s in &samples {
            let mut best = 0usize;
            let mut best_d = f32::MAX;
            for (ci, c) in centers.iter().enumerate() {
                let dr = s[0] - c[0];
                let dg = s[1] - c[1];
                let db = s[2] - c[2];
                let d = dr * dr + dg * dg + db * db;
                if d < best_d {
                    best_d = d;
                    best = ci;
                }
            }
            sums[best][0] += s[0] as f64;
            sums[best][1] += s[1] as f64;
            sums[best][2] += s[2] as f64;
            counts[best] += 1;
        }
        for ci in 0..actual_k {
            if counts[ci] > 0 {
                let inv = 1.0 / counts[ci] as f64;
                centers[ci] = [
                    (sums[ci][0] * inv) as f32,
                    (sums[ci][1] * inv) as f32,
                    (sums[ci][2] * inv) as f32,
                ];
            }
        }
    }

    let mut ranked: Vec<(u64, i32)> = (0..actual_k)
        .filter(|&ci| counts[ci] > 0)
        .map(|ci| {
            let r = centers[ci][0].round().clamp(0.0, 255.0) as u32;
            let g = centers[ci][1].round().clamp(0.0, 255.0) as u32;
            let b = centers[ci][2].round().clamp(0.0, 255.0) as u32;
            (counts[ci], (0xFF00_0000 | (r << 16) | (g << 8) | b) as i32)
        })
        .collect();
    ranked.sort_by(|a, b| b.0.cmp(&a.0));
    ranked.into_iter().map(|(_, c)| c).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn histogram_and_lasso_and_palette_work() {
        let px = vec![0xFFFF0000_u32 as i32; 64];
        let mut hist = vec![0_i32; 1024];
        assert!(compute_rgb_histogram(&px, &mut hist));
        assert_eq!(hist[255], 64);

        let poly = [4.0_f32, 4.0, 12.0, 4.0, 12.0, 12.0, 4.0, 12.0];
        let mut mask = vec![0_u8; 16 * 16];
        assert!(rasterize_lasso_mask(&poly, 16, 16, &mut mask));
        assert_eq!(mask[8 * 16 + 8], 255);
        assert_eq!(mask[0], 0);

        let pal = extract_photo_palette_kmeans(&px, 3);
        assert!(!pal.is_empty());
        assert_eq!(pal[0], 0xFFFF0000_u32 as i32);
    }

    #[test]
    fn filters_run_without_panicking() {
        let mut px = vec![0xFF4488CC_u32 as i32; 32 * 32];
        assert!(apply_halftone_in_place(&mut px, 32, 32, 6.0, 15.0, false));
        assert!(apply_pixelate_in_place(&mut px, 32, 32, 4));
        assert!(apply_crystallize_in_place(&mut px, 32, 32, 8.0));
        assert!(apply_chromatic_aberration_in_place(&mut px, 32, 32, 2.0));
    }
}
