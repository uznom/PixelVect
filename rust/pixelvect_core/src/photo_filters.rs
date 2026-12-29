use rayon::prelude::*;

/// Parallel Photoshop-grade extra raster filters: Sharpen (Unsharp Mask),
/// Motion Blur, Radial/Zoom Blur, and deterministic Film Grain.
#[allow(clippy::too_many_arguments)]
pub fn apply_extra_photo_filters(
    pixels: &[i32],
    w: usize,
    h: usize,
    sharpen_amount: f32,
    motion_blur_radius: f32,
    motion_blur_angle: f32,
    radial_blur_amount: f32,
    grain_amount: f32,
    out_pixels: &mut [i32],
) -> bool {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if pixels.len() < n || out_pixels.len() < n {
        return false;
    }

    let mut cur = pixels[..n].to_vec();
    let mut alt = vec![0_i32; n];

    // 1. Sharpen (3x3 unsharp kernel)
    if sharpen_amount > 0.5 {
        let amount = (sharpen_amount / 100.0) * 1.6;
        let src = &cur;
        alt.par_chunks_mut(w).enumerate().for_each(|(y, dst_row)| {
            let y_u = y.saturating_sub(1);
            let y_d = (y + 1).min(h - 1);
            for x in 0..w {
                let x_l = x.saturating_sub(1);
                let x_r = (x + 1).min(w - 1);
                let c = src[y * w + x] as u32;
                let a = c >> 24;
                if a == 0 {
                    dst_row[x] = c as i32;
                    continue;
                }
                let cu = src[y_u * w + x] as u32;
                let cd = src[y_d * w + x] as u32;
                let cl = src[y * w + x_l] as u32;
                let cr = src[y * w + x_r] as u32;

                let r0 = ((c >> 16) & 0xFF) as f32;
                let g0 = ((c >> 8) & 0xFF) as f32;
                let b0 = (c & 0xFF) as f32;

                let avg_r = (((cu >> 16) & 0xFF)
                    + ((cd >> 16) & 0xFF)
                    + ((cl >> 16) & 0xFF)
                    + ((cr >> 16) & 0xFF)) as f32
                    * 0.25;
                let avg_g = (((cu >> 8) & 0xFF)
                    + ((cd >> 8) & 0xFF)
                    + ((cl >> 8) & 0xFF)
                    + ((cr >> 8) & 0xFF)) as f32
                    * 0.25;
                let avg_b = ((cu & 0xFF) + (cd & 0xFF) + (cl & 0xFF) + (cr & 0xFF)) as f32 * 0.25;

                let nr = (r0 + (r0 - avg_r) * amount).clamp(0.0, 255.0) as u32;
                let ng = (g0 + (g0 - avg_g) * amount).clamp(0.0, 255.0) as u32;
                let nb = (b0 + (b0 - avg_b) * amount).clamp(0.0, 255.0) as u32;
                dst_row[x] = ((a << 24) | (nr << 16) | (ng << 8) | nb) as i32;
            }
        });
        std::mem::swap(&mut cur, &mut alt);
    }

    // 2. Motion Blur (directional multi-tap convolution)
    if motion_blur_radius > 0.5 {
        let radius = motion_blur_radius.clamp(1.0, 36.0);
        let rad = (motion_blur_angle as f64).to_radians();
        let dx = rad.cos() as f32;
        let dy = rad.sin() as f32;
        let taps = (radius as i32).clamp(3, 15);
        let cnt = (taps * 2 + 1) as u32;
        let src = &cur;
        let max_x = (w - 1) as i32;
        let max_y = (h - 1) as i32;

        alt.par_chunks_mut(w).enumerate().for_each(|(y, dst_row)| {
            let yf = y as f32;
            for x in 0..w {
                let xf = x as f32;
                let mut sum_a = 0_u32;
                let mut sum_r = 0_u32;
                let mut sum_g = 0_u32;
                let mut sum_b = 0_u32;
                for t in -taps..=taps {
                    let frac = (t as f32) / (taps as f32);
                    let sx = ((xf + dx * radius * frac) as i32).clamp(0, max_x) as usize;
                    let sy = ((yf + dy * radius * frac) as i32).clamp(0, max_y) as usize;
                    let p = src[sy * w + sx] as u32;
                    sum_a += p >> 24;
                    sum_r += (p >> 16) & 0xFF;
                    sum_g += (p >> 8) & 0xFF;
                    sum_b += p & 0xFF;
                }
                dst_row[x] = (((sum_a / cnt) << 24)
                    | ((sum_r / cnt) << 16)
                    | ((sum_g / cnt) << 8)
                    | (sum_b / cnt)) as i32;
            }
        });
        std::mem::swap(&mut cur, &mut alt);
    }

    // 3. Radial / Zoom Blur
    if radial_blur_amount > 0.5 {
        let strength = (radial_blur_amount / 40.0).clamp(0.02, 0.45);
        let cx = (w as f32) * 0.5;
        let cy = (h as f32) * 0.5;
        let samples = 9_u32;
        let src = &cur;
        let max_x = (w - 1) as i32;
        let max_y = (h - 1) as i32;

        alt.par_chunks_mut(w).enumerate().for_each(|(y, dst_row)| {
            let vy = (y as f32) - cy;
            for x in 0..w {
                let vx = (x as f32) - cx;
                let mut sum_a = 0_u32;
                let mut sum_r = 0_u32;
                let mut sum_g = 0_u32;
                let mut sum_b = 0_u32;
                for s in 0..samples {
                    let scale = 1.0 - strength * ((s as f32) / ((samples - 1) as f32));
                    let sx = ((cx + vx * scale) as i32).clamp(0, max_x) as usize;
                    let sy = ((cy + vy * scale) as i32).clamp(0, max_y) as usize;
                    let p = src[sy * w + sx] as u32;
                    sum_a += p >> 24;
                    sum_r += (p >> 16) & 0xFF;
                    sum_g += (p >> 8) & 0xFF;
                    sum_b += p & 0xFF;
                }
                dst_row[x] = (((sum_a / samples) << 24)
                    | ((sum_r / samples) << 16)
                    | ((sum_g / samples) << 8)
                    | (sum_b / samples)) as i32;
            }
        });
        std::mem::swap(&mut cur, &mut alt);
    }

    // 4. Deterministic Film Grain
    if grain_amount > 0.5 {
        let amp = (grain_amount / 100.0) * 58.0;
        cur.par_iter_mut().enumerate().for_each(|(i, px)| {
            let p = *px as u32;
            let a = p >> 24;
            if a == 0 {
                return;
            }
            let mut hash = (i as u32).wrapping_mul(374_761_393).wrapping_add(668_265_263);
            hash = (hash ^ (hash >> 13)).wrapping_mul(1_274_126_177);
            let n = ((((hash ^ (hash >> 16)) & 0xFFFF) as f32) / 32768.0 - 1.0) * amp;
            let r = ((((p >> 16) & 0xFF) as f32) + n).clamp(0.0, 255.0) as u32;
            let g = ((((p >> 8) & 0xFF) as f32) + n).clamp(0.0, 255.0) as u32;
            let b = (((p & 0xFF) as f32) + n).clamp(0.0, 255.0) as u32;
            *px = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
        });
    }

    out_pixels[..n].copy_from_slice(&cur);
    true
}

#[inline]
fn perceptual_dist_sq(r1: f32, g1: f32, b1: f32, r2: f32, g2: f32, b2: f32) -> f32 {
    let dr = r1 - r2;
    let dg = g1 - g2;
    let db = b1 - b2;
    0.30 * dr * dr + 0.59 * dg * dg + 0.11 * db * db
}

/// Fast deterministic K-Means++ perceptual color palette quantizer for the Vectorizer engine.
pub fn kmeans_quantize(pixels: &[i32], k: usize, out_palette: &mut [i32]) -> usize {
    if pixels.is_empty() || k < 2 || out_palette.is_empty() {
        return 0;
    }
    let k_clamped = k.min(out_palette.len()).min(64);
    let stride = (pixels.len() / 3000).max(1);
    let mut opaque: Vec<u32> = Vec::with_capacity(pixels.len().min(4096));
    let mut idx = 0;
    while idx < pixels.len() {
        let c = pixels[idx] as u32;
        if (c >> 24) >= 60 {
            opaque.push(c | 0xFF000000);
        }
        idx += stride;
    }
    if opaque.is_empty() {
        out_palette[0] = 0xFF000000_u32 as i32;
        if out_palette.len() > 1 {
            out_palette[1] = 0xFFFFFFFF_u32 as i32;
            return 2;
        }
        return 1;
    }

    let mut unique = opaque.clone();
    unique.sort_unstable();
    unique.dedup();
    if unique.len() <= k_clamped {
        for (i, &c) in unique.iter().enumerate() {
            out_palette[i] = c as i32;
        }
        return unique.len();
    }

    // Simple deterministic LCG matching K-Means++ seeding
    let mut seed: u64 = 42;
    let mut next_f64 = || -> f64 {
        seed = seed.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        ((seed >> 11) as f64) / ((1_u64 << 53) as f64)
    };

    let mut centroids = vec![[0.0_f32; 3]; k_clamped];
    let first_idx = ((next_f64() * (unique.len() as f64)) as usize).min(unique.len() - 1);
    let first = unique[first_idx];
    centroids[0] = [
        ((first >> 16) & 0xFF) as f32,
        ((first >> 8) & 0xFF) as f32,
        (first & 0xFF) as f32,
    ];

    let mut min_dists = vec![f64::MAX; unique.len()];
    for c_idx in 1..k_clamped {
        let prev = centroids[c_idx - 1];
        let mut total_dist = 0.0_f64;
        for (u_idx, &u) in unique.iter().enumerate() {
            let d = perceptual_dist_sq(
                ((u >> 16) & 0xFF) as f32,
                ((u >> 8) & 0xFF) as f32,
                (u & 0xFF) as f32,
                prev[0],
                prev[1],
                prev[2],
            ) as f64;
            if d < min_dists[u_idx] {
                min_dists[u_idx] = d;
            }
            total_dist += min_dists[u_idx];
        }
        let mut target = next_f64() * total_dist;
        let mut chosen = *unique.last().unwrap_or(&first);
        for (u_idx, &u) in unique.iter().enumerate() {
            target -= min_dists[u_idx];
            if target <= 0.0 {
                chosen = u;
                break;
            }
        }
        centroids[c_idx] = [
            ((chosen >> 16) & 0xFF) as f32,
            ((chosen >> 8) & 0xFF) as f32,
            (chosen & 0xFF) as f32,
        ];
    }

    // 8 Lloyd iterations
    let mut sum_r = vec![0.0_f32; k_clamped];
    let mut sum_g = vec![0.0_f32; k_clamped];
    let mut sum_b = vec![0.0_f32; k_clamped];
    let mut counts = vec![0_u32; k_clamped];

    for _ in 0..8 {
        sum_r.fill(0.0);
        sum_g.fill(0.0);
        sum_b.fill(0.0);
        counts.fill(0);

        for &p in &opaque {
            let r = ((p >> 16) & 0xFF) as f32;
            let g = ((p >> 8) & 0xFF) as f32;
            let b = (p & 0xFF) as f32;
            let mut best = 0_usize;
            let mut best_d = f32::MAX;
            for (c_idx, c) in centroids.iter().enumerate() {
                let d = perceptual_dist_sq(r, g, b, c[0], c[1], c[2]);
                if d < best_d {
                    best_d = d;
                    best = c_idx;
                }
            }
            sum_r[best] += r;
            sum_g[best] += g;
            sum_b[best] += b;
            counts[best] += 1;
        }
        for c_idx in 0..k_clamped {
            if counts[c_idx] > 0 {
                let inv = 1.0 / (counts[c_idx] as f32);
                centroids[c_idx][0] = sum_r[c_idx] * inv;
                centroids[c_idx][1] = sum_g[c_idx] * inv;
                centroids[c_idx][2] = sum_b[c_idx] * inv;
            }
        }
    }

    let mut result: Vec<u32> = centroids
        .iter()
        .map(|c| {
            let r = c[0].round().clamp(0.0, 255.0) as u32;
            let g = c[1].round().clamp(0.0, 255.0) as u32;
            let b = c[2].round().clamp(0.0, 255.0) as u32;
            0xFF000000 | (r << 16) | (g << 8) | b
        })
        .collect();
    result.sort_unstable();
    result.dedup();
    for (i, &c) in result.iter().enumerate() {
        out_palette[i] = c as i32;
    }
    result.len()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn extra_photo_filters_runs_all_four_passes() {
        let w = 24;
        let h = 24;
        let mut pixels = vec![0_i32; w * h];
        for y in 0..h {
            for x in 0..w {
                let c = if x < 12 { 0xFF2040A0_u32 } else { 0xFFE0A030_u32 };
                pixels[y * w + x] = c as i32;
            }
        }
        let mut out = vec![0_i32; w * h];
        assert!(apply_extra_photo_filters(
            &pixels, w, h, 40.0, 6.0, 0.0, 12.0, 20.0, &mut out
        ));
        assert_ne!(out[12 * w + 12], pixels[12 * w + 12]);
    }

    #[test]
    fn kmeans_separates_primary_colors() {
        let mut pixels = Vec::new();
        for _ in 0..200 {
            pixels.push(0xFFFF0000_u32 as i32);
            pixels.push(0xFF00FF00_u32 as i32);
            pixels.push(0xFF0000FF_u32 as i32);
        }
        let mut pal = [0_i32; 4];
        let count = kmeans_quantize(&pixels, 3, &mut pal);
        assert_eq!(count, 3);
    }
}
