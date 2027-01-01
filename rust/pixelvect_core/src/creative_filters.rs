//! Parallel creative raster filters, histogram analyzer, scanline lasso rasterizer,
//! and deterministic K-Means++ dominant photo palette extractor.

use rayon::prelude::*;

#[inline(always)]
fn smoothstep01(t: f32) -> f32 {
    let c = t.clamp(0.0, 1.0);
    c * c * (3.0 - 2.0 * c)
}

#[inline(always)]
fn sanitize_finite(v: f32, fallback: f32) -> f32 {
    if v.is_finite() { v } else { fallback }
}

/// Parallel rotated dot-screen Halftone filter supporting custom dot & paper colors,
/// rotated cell-center luminance sampling (true circular dots), and smoothstep AA.
#[allow(clippy::too_many_arguments)]
pub fn apply_halftone_colored_in_place(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    dot_size: f32,
    angle_deg: f32,
    dot_color_argb: i32,
    paper_color_argb: i32,
    monochrome: bool,
) -> bool {
    let total = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return false,
    };
    let cell = sanitize_finite(dot_size, 12.0).clamp(3.0, 64.0);
    let rad = (sanitize_finite(angle_deg, 45.0) as f64).to_radians() as f32;
    let cos_a = rad.cos();
    let sin_a = rad.sin();
    let inv_cell = 1.0 / cell;
    let cx = w as f32 * 0.5;
    let cy = h as f32 * 0.5;
    let wi = (w - 1) as i32;
    let hi = (h - 1) as i32;

    let dot_u = dot_color_argb as u32;
    let dot_r = ((dot_u >> 16) & 0xFF) as f32;
    let dot_g = ((dot_u >> 8) & 0xFF) as f32;
    let dot_b = (dot_u & 0xFF) as f32;
    let pap_u = paper_color_argb as u32;
    let pap_r = ((pap_u >> 16) & 0xFF) as f32;
    let pap_g = ((pap_u >> 8) & 0xFF) as f32;
    let pap_b = (pap_u & 0xFF) as f32;

    // Sample luminance at rotated cell center from immutable snapshot for artifact-free round dots
    let src = pixels[..total].to_vec();
    let src_ref: &[i32] = &src;

    pixels[..total]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, row)| {
            let dy = y as f32 - cy;
            for (x, slot) in row.iter_mut().enumerate() {
                let px = src_ref[y * w + x] as u32;
                let a = (px >> 24) & 0xFF;
                if a == 0 {
                    continue;
                }
                let dx = x as f32 - cx;
                let u = (dx * cos_a + dy * sin_a) * inv_cell;
                let v = (-dx * sin_a + dy * cos_a) * inv_cell;

                let cell_u = u.floor() + 0.5;
                let cell_v = v.floor() + 0.5;
                let fu = u - cell_u;
                let fv = v - cell_v;
                let dist = (fu * fu + fv * fv).sqrt();

                // Map rotated cell center back into image space to sample a uniform dot size per cell
                let rdx = cell_u * cell;
                let rdy = cell_v * cell;
                let sx = (cx + rdx * cos_a - rdy * sin_a).round() as i32;
                let sy = (cy + rdx * sin_a + rdy * cos_a).round() as i32;
                let spx = src_ref[sy.clamp(0, hi) as usize * w + sx.clamp(0, wi) as usize] as u32;
                let sa = ((spx >> 24) & 0xFF) as f32 * (1.0 / 255.0);
                let sr = ((spx >> 16) & 0xFF) as f32;
                let sg = ((spx >> 8) & 0xFF) as f32;
                let sb = (spx & 0xFF) as f32;
                let lum = if sa > 0.02 {
                    (0.299 * sr + 0.587 * sg + 0.114 * sb) * (1.0 / 255.0)
                } else {
                    1.0
                };
                let dot_r_norm = (1.0 - lum).clamp(0.0, 1.0).sqrt() * 0.48;
                let aa_width = (1.25 * inv_cell).max(0.04);
                let cov = smoothstep01((dot_r_norm - dist) / aa_width + 0.5);

                let (nr, ng, nb) = if monochrome {
                    (
                        pap_r + (dot_r - pap_r) * cov,
                        pap_g + (dot_g - pap_g) * cov,
                        pap_b + (dot_b - pap_b) * cov,
                    )
                } else {
                    let cr = ((px >> 16) & 0xFF) as f32;
                    let cg = ((px >> 8) & 0xFF) as f32;
                    let cb = (px & 0xFF) as f32;
                    (
                        pap_r + (cr - pap_r) * cov,
                        pap_g + (cg - pap_g) * cov,
                        pap_b + (cb - pap_b) * cov,
                    )
                };
                let ir = nr.round().clamp(0.0, 255.0) as u32;
                let ig = ng.round().clamp(0.0, 255.0) as u32;
                let ib = nb.round().clamp(0.0, 255.0) as u32;
                *slot = ((a << 24) | (ir << 16) | (ig << 8) | ib) as i32;
            }
        });
    true
}

/// Parallel rotated dot-screen Halftone filter (classic ink-on-cream defaults).
pub fn apply_halftone_in_place(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    dot_size: f32,
    angle_deg: f32,
    monochrome: bool,
) -> bool {
    apply_halftone_colored_in_place(
        pixels,
        w,
        h,
        dot_size,
        angle_deg,
        0xFF14_1824_u32 as i32,
        0xFFFA_F8F4_u32 as i32,
        monochrome,
    )
}

/// Parallel alpha-weighted block-average Mosaic Pixelate filter (no dark halos on transparent edges).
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
                        let a = ((u >> 24) & 0xFF) as u64;
                        sa += a;
                        if a > 0 {
                            sr += ((u >> 16) & 0xFF) as u64 * a;
                            sg += ((u >> 8) & 0xFF) as u64 * a;
                            sb += (u & 0xFF) as u64 * a;
                        }
                        cnt += 1;
                    }
                }
                let avg = if cnt == 0 || sa == 0 {
                    0
                } else {
                    let a = ((sa + cnt / 2) / cnt).min(255) as u32;
                    let half = sa / 2;
                    let r = ((sr + half) / sa).min(255) as u32;
                    let g = ((sg + half) / sa).min(255) as u32;
                    let b = ((sb + half) / sa).min(255) as u32;
                    ((a << 24) | (r << 16) | (g << 8) | b) as i32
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
    let cs = sanitize_finite(cell_size, 12.0).clamp(4.0, 96.0);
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

#[inline]
fn sample_channel_bilinear_alpha(src: &[i32], w: usize, h: usize, fx: f32, fy: f32, shift: u32, fallback: f32) -> f32 {
    let cx = fx.clamp(0.0, (w - 1) as f32);
    let cy = fy.clamp(0.0, (h - 1) as f32);
    let x0 = cx as usize;
    let y0 = cy as usize;
    let x1 = (x0 + 1).min(w - 1);
    let y1 = (y0 + 1).min(h - 1);
    let tx = cx - x0 as f32;
    let ty = cy - y0 as f32;

    let coords = [
        (src[y0 * w + x0] as u32, (1.0 - tx) * (1.0 - ty)),
        (src[y0 * w + x1] as u32, tx * (1.0 - ty)),
        (src[y1 * w + x0] as u32, (1.0 - tx) * ty),
        (src[y1 * w + x1] as u32, tx * ty),
    ];
    let mut sum_w = 0.0_f32;
    let mut sum_c = 0.0_f32;
    for (p, wgt) in coords {
        let a = ((p >> 24) & 0xFF) as f32;
        if a > 0.0 {
            let aw = a * wgt;
            sum_w += aw;
            sum_c += ((p >> shift) & 0xFF) as f32 * aw;
        }
    }
    if sum_w > 0.0 { sum_c / sum_w } else { fallback }
}

/// Parallel radial Chromatic Aberration (RGB channel dispersion) with smooth bilinear sub-pixel sampling.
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
    let safe_off = sanitize_finite(offset_px, 0.0).clamp(-64.0, 64.0);
    if safe_off.abs() < 0.05 {
        return true;
    }
    let src = pixels[..total].to_vec();
    let src_ref: &[i32] = &src;
    let cx = w as f32 * 0.5;
    let cy = h as f32 * 0.5;
    let inv_max_r = 1.0 / (cx.hypot(cy).max(1.0));

    pixels[..total]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, row)| {
            let yf = y as f32;
            let dy = yf - cy;
            for (x, slot) in row.iter_mut().enumerate() {
                let xf = x as f32;
                let center = src_ref[y * w + x] as u32;
                let a = (center >> 24) & 0xFF;
                if a == 0 {
                    *slot = 0;
                    continue;
                }
                let dx = xf - cx;
                let dist = dx.hypot(dy);
                let (shift_x, shift_y) = if dist > 1e-4 {
                    let scale = inv_max_r * safe_off;
                    (dx * scale, dy * scale)
                } else {
                    (0.0, 0.0)
                };

                let cr = ((center >> 16) & 0xFF) as f32;
                let cg = (center >> 8) & 0xFF;
                let cb = (center & 0xFF) as f32;

                let r = sample_channel_bilinear_alpha(src_ref, w, h, xf + shift_x, yf + shift_y, 16, cr)
                    .round()
                    .clamp(0.0, 255.0) as u32;
                let b = sample_channel_bilinear_alpha(src_ref, w, h, xf - shift_x, yf - shift_y, 0, cb)
                    .round()
                    .clamp(0.0, 255.0) as u32;
                *slot = ((a << 24) | (r << 16) | (cg << 8) | b) as i32;
            }
        });
    true
}

/// Parallel 256-bin R/G/B/Luminance histogram (`out_1024`: R[0..256], G[256..512], B[512..768], L[768..1024]).
/// Uses stack-allocated `[u32; 1024]` accumulators to eliminate heap allocations per Rayon chunk.
pub fn compute_rgb_histogram(pixels: &[i32], out_1024: &mut [i32]) -> bool {
    if out_1024.len() < 1024 {
        return false;
    }
    let hist = pixels
        .par_chunks(16_384)
        .fold(
            || [0_u32; 1024],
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
            || [0_u32; 1024],
            |mut a, b| {
                for i in 0..1024 {
                    a[i] += b[i];
                }
                a
            },
        );

    for (dst, &val) in out_1024[..1024].iter_mut().zip(hist.iter()) {
        *dst = val as i32;
    }
    true
}

/// Fast scanline even-odd polygon fill rasterizing a closed lasso polygon into a `w * h` mask.
/// Reuses one intersection scratch `Vec<f32>` per Rayon worker thread.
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
        .for_each_init(
            || Vec::<f32>::with_capacity(32),
            |xs, (y, row)| {
                row.fill(0);
                xs.clear();
                let yf = y as f32 + 0.5;
                let mut j = n - 1;
                for i in 0..n {
                    let xi = poly_xy[i * 2];
                    let yi = poly_xy[i * 2 + 1];
                    let xj = poly_xy[j * 2];
                    let yj = poly_xy[j * 2 + 1];
                    if (yi > yf) != (yj > yf) {
                        let denom = yj - yi;
                        if denom.abs() > 1e-9 {
                            let t = (yf - yi) / denom;
                            let ix = xi + t * (xj - xi);
                            if ix.is_finite() {
                                xs.push(ix);
                            }
                        }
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
            },
        );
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

    #[test]
    fn colored_halftone_and_alpha_weighted_pixelate_preserve_edges() {
        let mut dark = vec![0xFF000000_u32 as i32; 32 * 32];
        let dot = 0xFFFF0055_u32 as i32;
        let paper = 0xFF112233_u32 as i32;
        assert!(apply_halftone_colored_in_place(&mut dark, 32, 32, 8.0, 22.5, dot, paper, true));
        assert_ne!(dark[16 * 32 + 16], 0xFF000000_u32 as i32);

        // Half-transparent, half-opaque pure white 4x4 block -> RGB must stay 255, alpha ~128
        let mut block = vec![0_i32; 4 * 4];
        for y in 0..4 {
            for x in 0..2 {
                block[y * 4 + x] = 0xFFFFFFFF_u32 as i32;
            }
        }
        assert!(apply_pixelate_in_place(&mut block, 4, 4, 4));
        let out = block[0] as u32;
        let a = (out >> 24) & 0xFF;
        let r = (out >> 16) & 0xFF;
        assert!((126..=130).contains(&a), "expected ~128 alpha, got {a}");
        assert!(r >= 254, "alpha-weighted pixelate must avoid dark halo, got r={r}");
    }
}
