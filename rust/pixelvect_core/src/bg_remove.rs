use crate::guided_filter;
use crate::simd_lut::fast_srgb_to_linear;
use rayon::prelude::*;

#[inline(always)]
fn srgb_to_linear(v: u8) -> f32 {
    fast_srgb_to_linear(v)
}

#[inline]
fn lab_f(t: f32) -> f32 {
    if t > 0.008856 {
        t.cbrt()
    } else {
        7.787 * t + 16.0 / 116.0
    }
}

#[inline]
fn rgb_to_lab(r: u8, g: u8, b: u8) -> [f32; 3] {
    let rl = srgb_to_linear(r);
    let gl = srgb_to_linear(g);
    let bl = srgb_to_linear(b);

    let x = (rl * 0.4124564 + gl * 0.3575761 + bl * 0.1804375) / 0.95047;
    let y = rl * 0.2126729 + gl * 0.7151522 + bl * 0.0721750;
    let z = (rl * 0.0193339 + gl * 0.1191920 + bl * 0.9503041) / 1.08883;

    let fx = lab_f(x);
    let fy = lab_f(y);
    let fz = lab_f(z);
    [116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz)]
}

fn compute_rgb_clusters(samples: &[i32], k: usize) -> Vec<[u8; 3]> {
    if samples.is_empty() || k == 0 {
        return Vec::new();
    }
    let count = k.min(samples.len());
    let mut centers = Vec::with_capacity(count);
    let step = (samples.len() / count).max(1);
    for i in 0..count {
        let px = samples[(i * step).min(samples.len() - 1)] as u32;
        centers.push([
            ((px >> 16) & 0xFF) as f32,
            ((px >> 8) & 0xFF) as f32,
            (px & 0xFF) as f32,
        ]);
    }

    let mut sum_r = vec![0.0_f64; count];
    let mut sum_g = vec![0.0_f64; count];
    let mut sum_b = vec![0.0_f64; count];
    let mut cnt = vec![0_u32; count];

    for _ in 0..6 {
        sum_r.fill(0.0);
        sum_g.fill(0.0);
        sum_b.fill(0.0);
        cnt.fill(0);

        for &raw in samples {
            let px = raw as u32;
            let r = ((px >> 16) & 0xFF) as f32;
            let g = ((px >> 8) & 0xFF) as f32;
            let b = (px & 0xFF) as f32;
            let mut best_c = 0_usize;
            let mut best_d = f32::MAX;
            for (ci, c) in centers.iter().enumerate() {
                let dr = r - c[0];
                let dg = g - c[1];
                let db = b - c[2];
                let d = dr * dr + dg * dg + db * db;
                if d < best_d {
                    best_d = d;
                    best_c = ci;
                }
            }
            sum_r[best_c] += r as f64;
            sum_g[best_c] += g as f64;
            sum_b[best_c] += b as f64;
            cnt[best_c] += 1;
        }
        for ci in 0..count {
            if cnt[ci] > 0 {
                let inv = 1.0 / cnt[ci] as f64;
                centers[ci] = [
                    (sum_r[ci] * inv) as f32,
                    (sum_g[ci] * inv) as f32,
                    (sum_b[ci] * inv) as f32,
                ];
            }
        }
    }

    centers
        .into_iter()
        .map(|c| {
            [
                c[0].round().clamp(0.0, 255.0) as u8,
                c[1].round().clamp(0.0, 255.0) as u8,
                c[2].round().clamp(0.0, 255.0) as u8,
            ]
        })
        .collect()
}

/// Full Chroma-Weighted CIE Lab Background Removal + Seed-Stroke Flood-Fill +
/// Guided Filter Alpha Matting + Edge Halo Spill Decontamination.
#[allow(clippy::too_many_arguments)]
pub fn remove_background_lab(
    pixels: &[i32],
    w: usize,
    h: usize,
    sensitivity: f32,
    feather_px: f32,
    decontaminate: f32,
    keep_mask: &[u8],
    remove_mask: &[u8],
    out_pixels: &mut [i32],
) -> bool {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if pixels.len() < n
        || keep_mask.len() < n
        || remove_mask.len() < n
        || out_pixels.len() < n
    {
        return false;
    }

    // 1. Sample border ring + user seed strokes
    let mut border_samples = Vec::with_capacity(w * 2 + h * 2 + 512);
    let strip = (w.min(h) / 28).max(2).min(w.min(h));
    let step_x = (w / 96).max(1);
    let step_y = (h / 96).max(1);
    let mut x = 0;
    while x < w {
        for dy in 0..strip {
            let top = dy * w + x;
            let bot = (h - 1 - dy) * w + x;
            if keep_mask[top] == 0 {
                border_samples.push(pixels[top]);
            }
            if keep_mask[bot] == 0 {
                border_samples.push(pixels[bot]);
            }
        }
        x += step_x;
    }
    let mut y = strip;
    while y + strip < h {
        for dx in 0..strip {
            let left = y * w + dx;
            let right = y * w + (w - 1 - dx);
            if keep_mask[left] == 0 {
                border_samples.push(pixels[left]);
            }
            if keep_mask[right] == 0 {
                border_samples.push(pixels[right]);
            }
        }
        y += step_y;
    }
    let mut fg_samples = Vec::with_capacity(512);
    let seed_step = (n / 16000).max(1);
    let mut idx = 0;
    while idx < n {
        if remove_mask[idx] != 0 {
            border_samples.push(pixels[idx]);
        }
        if keep_mask[idx] != 0 {
            fg_samples.push(pixels[idx]);
        }
        idx += seed_step;
    }

    let bg_clusters = compute_rgb_clusters(&border_samples, 5);
    let fg_clusters = if fg_samples.is_empty() {
        Vec::new()
    } else {
        compute_rgb_clusters(&fg_samples, 4)
    };
    let bg_lab: Vec<[f32; 3]> = bg_clusters
        .iter()
        .map(|c| rgb_to_lab(c[0], c[1], c[2]))
        .collect();
    let fg_lab: Vec<[f32; 3]> = fg_clusters
        .iter()
        .map(|c| rgb_to_lab(c[0], c[1], c[2]))
        .collect();

    // 2. Parallel chroma-weighted CIE Lab distance + luma guide extraction
    let sens = if sensitivity.is_finite() { sensitivity.clamp(0.10, 1.0) } else { 0.5 };
    let base_thresh = 14.0 + sens * 48.0;
    let mut bg_candidate = vec![0_u8; n];
    let mut guide_luma = vec![0.0_f32; n];
    let wf = w as f32;
    let hf = h as f32;

    bg_candidate
        .par_chunks_mut(w)
        .zip(guide_luma.par_chunks_mut(w))
        .enumerate()
        .for_each(|(row_y, (cand_row, luma_row))| {
            let row_off = row_y * w;
            let ny = (row_y as f32 / hf - 0.5) * 2.0;
            for col_x in 0..w {
                let i = row_off + col_x;
                let px = pixels[i] as u32;
                let a = (px >> 24) & 0xFF;
                let r = ((px >> 16) & 0xFF) as u8;
                let g = ((px >> 8) & 0xFF) as u8;
                let b = (px & 0xFF) as u8;
                luma_row[col_x] = (0.299 * r as f32 + 0.587 * g as f32 + 0.114 * b as f32) / 255.0;

                if keep_mask[i] != 0 {
                    cand_row[col_x] = 0;
                    continue;
                }
                if remove_mask[i] != 0 || a < 20 {
                    cand_row[col_x] = 1;
                    continue;
                }
                let lab = rgb_to_lab(r, g, b);
                let mut min_bg_sq = f32::MAX;
                for c in &bg_lab {
                    let dl = lab[0] - c[0];
                    let da = lab[1] - c[1];
                    let db = lab[2] - c[2];
                    let d_sq = 0.45 * dl * dl + 1.35 * (da * da + db * db);
                    if d_sq < min_bg_sq {
                        min_bg_sq = d_sq;
                    }
                }
                let mut min_fg_sq = f32::MAX;
                for c in &fg_lab {
                    let dl = lab[0] - c[0];
                    let da = lab[1] - c[1];
                    let db = lab[2] - c[2];
                    let d_sq = 0.45 * dl * dl + 1.35 * (da * da + db * db);
                    if d_sq < min_fg_sq {
                        min_fg_sq = d_sq;
                    }
                }
                let nx = (col_x as f32 / wf - 0.5) * 2.0;
                let radial = nx.hypot(ny).clamp(0.0, 1.4);
                let local_thresh = base_thresh * (0.86 + 0.24 * (radial / 1.4));
                let closer_to_fg = !fg_lab.is_empty() && (min_fg_sq * 1.3225 < min_bg_sq);
                cand_row[col_x] = if !closer_to_fg && min_bg_sq <= local_thresh * local_thresh {
                    1
                } else {
                    0
                };
            }
        });

    // 3. BFS flood-fill from all 4 edges + user Remove (-) seeds
    let mut is_bg = vec![0_u8; n];
    let mut queue = Vec::with_capacity((n / 8).max(64));
    let mut head = 0_usize;

    let enqueue = |i: usize, is_bg: &mut [u8], queue: &mut Vec<usize>| {
        if is_bg[i] == 0 && keep_mask[i] == 0 && bg_candidate[i] != 0 {
            is_bg[i] = 1;
            queue.push(i);
        }
    };
    for col_x in 0..w {
        enqueue(col_x, &mut is_bg, &mut queue);
        enqueue((h - 1) * w + col_x, &mut is_bg, &mut queue);
    }
    for row_y in 0..h {
        enqueue(row_y * w, &mut is_bg, &mut queue);
        enqueue(row_y * w + (w - 1), &mut is_bg, &mut queue);
    }
    for i in 0..n {
        if remove_mask[i] != 0 {
            enqueue(i, &mut is_bg, &mut queue);
        }
    }
    while head < queue.len() {
        let i = queue[head];
        head += 1;
        let row_y = i / w;
        let col_x = i - row_y * w;
        if col_x > 0 {
            enqueue(i - 1, &mut is_bg, &mut queue);
        }
        if col_x + 1 < w {
            enqueue(i + 1, &mut is_bg, &mut queue);
        }
        if row_y > 0 {
            enqueue(i - w, &mut is_bg, &mut queue);
        }
        if row_y + 1 < h {
            enqueue(i + w, &mut is_bg, &mut queue);
        }
    }

    // 4. Edge-aware O(W*H) Guided Filter matting
    let fg_alpha: Vec<f32> = is_bg.iter().map(|&b| if b != 0 { 0.0 } else { 1.0 }).collect();
    let f_rad = if feather_px.is_finite() { feather_px.round().clamp(0.0, 8.0) as usize } else { 0 };
    let final_alpha = if f_rad > 0 && w >= 4 && h >= 4 {
        let mut refined = vec![0.0_f32; n];
        let radius = (f_rad * 2).clamp(2, 12);
        if guided_filter::guided_filter_alpha(&guide_luma, &fg_alpha, w, h, radius, 0.0025, &mut refined) {
            refined
        } else {
            fg_alpha
        }
    } else {
        fg_alpha
    };

    // 5. Parallel edge halo decontamination & ARGB pack
    let decon = if decontaminate.is_finite() { decontaminate.clamp(0.0, 1.0) } else { 0.0 };
    out_pixels[..n]
        .par_iter_mut()
        .enumerate()
        .for_each(|(i, dst)| {
            let px = pixels[i] as u32;
            let orig_a = ((px >> 24) & 0xFF) as f32;
            let mut r = ((px >> 16) & 0xFF) as f32;
            let mut g = ((px >> 8) & 0xFF) as f32;
            let mut b = (px & 0xFF) as f32;
            let alpha_factor = if keep_mask[i] != 0 { 1.0 } else { final_alpha[i] };
            let na = (orig_a * alpha_factor).round().clamp(0.0, 255.0) as u32;

            if decon > 0.01 && (0.04..=0.96).contains(&alpha_factor) && !bg_clusters.is_empty() {
                let mut nearest = bg_clusters[0];
                let mut min_d = f32::MAX;
                for &c in &bg_clusters {
                    let dr = r - c[0] as f32;
                    let dg = g - c[1] as f32;
                    let db = b - c[2] as f32;
                    let d = dr * dr + dg * dg + db * db;
                    if d < min_d {
                        min_d = d;
                        nearest = c;
                    }
                }
                let spill = (1.0 - alpha_factor) * decon * 0.65;
                let inv_a = (1.0 - spill).max(0.25);
                r = ((r - nearest[0] as f32 * spill) / inv_a).clamp(0.0, 255.0);
                g = ((g - nearest[1] as f32 * spill) / inv_a).clamp(0.0, 255.0);
                b = ((b - nearest[2] as f32 * spill) / inv_a).clamp(0.0, 255.0);
            }

            let ir = r.round().clamp(0.0, 255.0) as u32;
            let ig = g.round().clamp(0.0, 255.0) as u32;
            let ib = b.round().clamp(0.0, 255.0) as u32;
            *dst = ((na << 24) | (ir << 16) | (ig << 8) | ib) as i32;
        });

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn removes_solid_backdrop_and_keeps_center_subject() {
        let w = 48;
        let h = 48;
        let mut pixels = vec![0xFF22CC44_u32 as i32; w * h];
        for y in 14..34 {
            for x in 14..34 {
                pixels[y * w + x] = 0xFFCC2233_u32 as i32;
            }
        }
        let keep = vec![0_u8; w * h];
        let remove = vec![0_u8; w * h];
        let mut out = vec![0_i32; w * h];
        assert!(remove_background_lab(
            &pixels, w, h, 0.55, 1.0, 0.35, &keep, &remove, &mut out
        ));
        let corner_alpha = (out[0] as u32) >> 24;
        let center_alpha = (out[24 * w + 24] as u32) >> 24;
        assert!(corner_alpha < 30, "expected transparent corner, got {corner_alpha}");
        assert!(center_alpha > 220, "expected opaque subject, got {center_alpha}");
    }
}
