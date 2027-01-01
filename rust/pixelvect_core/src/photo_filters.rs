use rayon::prelude::*;

#[inline(always)]
fn sanitize_finite(v: f32, fallback: f32) -> f32 {
    if v.is_finite() { v } else { fallback }
}

/// Premultiplied-alpha bilinear sample with clamped borders.
/// Returns `(a_0_255, pr, pg, pb)` where RGB are multiplied by `a / 255.0`.
#[inline]
fn sample_bilinear_premul(src: &[i32], w: usize, h: usize, fx: f32, fy: f32) -> (f32, f32, f32, f32) {
    let max_x = (w - 1) as f32;
    let max_y = (h - 1) as f32;
    let cx = fx.clamp(0.0, max_x);
    let cy = fy.clamp(0.0, max_y);
    let x0 = cx as usize;
    let y0 = cy as usize;
    let x1 = (x0 + 1).min(w - 1);
    let y1 = (y0 + 1).min(h - 1);
    let tx = cx - x0 as f32;
    let ty = cy - y0 as f32;

    let w00 = (1.0 - tx) * (1.0 - ty);
    let w10 = tx * (1.0 - ty);
    let w01 = (1.0 - tx) * ty;
    let w11 = tx * ty;

    let p00 = src[y0 * w + x0] as u32;
    let p10 = src[y0 * w + x1] as u32;
    let p01 = src[y1 * w + x0] as u32;
    let p11 = src[y1 * w + x1] as u32;

    let inv255 = 1.0_f32 / 255.0_f32;
    let a00 = ((p00 >> 24) & 0xFF) as f32;
    let a10 = ((p10 >> 24) & 0xFF) as f32;
    let a01 = ((p01 >> 24) & 0xFF) as f32;
    let a11 = ((p11 >> 24) & 0xFF) as f32;

    let fa00 = a00 * inv255 * w00;
    let fa10 = a10 * inv255 * w10;
    let fa01 = a01 * inv255 * w01;
    let fa11 = a11 * inv255 * w11;

    let a = a00 * w00 + a10 * w10 + a01 * w01 + a11 * w11;
    let pr = ((p00 >> 16) & 0xFF) as f32 * fa00
        + ((p10 >> 16) & 0xFF) as f32 * fa10
        + ((p01 >> 16) & 0xFF) as f32 * fa01
        + ((p11 >> 16) & 0xFF) as f32 * fa11;
    let pg = ((p00 >> 8) & 0xFF) as f32 * fa00
        + ((p10 >> 8) & 0xFF) as f32 * fa10
        + ((p01 >> 8) & 0xFF) as f32 * fa01
        + ((p11 >> 8) & 0xFF) as f32 * fa11;
    let pb = (p00 & 0xFF) as f32 * fa00
        + (p10 & 0xFF) as f32 * fa10
        + (p01 & 0xFF) as f32 * fa01
        + (p11 & 0xFF) as f32 * fa11;
    (a, pr, pg, pb)
}

#[inline(always)]
fn hash_noise_f32(x: i32, y: i32, seed: u32) -> f32 {
    let mut h = (x as u32)
        .wrapping_mul(374_761_393)
        .wrapping_add((y as u32).wrapping_mul(668_265_263))
        .wrapping_add(seed.wrapping_mul(1_442_695_041));
    h = (h ^ (h >> 13)).wrapping_mul(1_274_126_177);
    (((h ^ (h >> 16)) & 0xFFFF) as f32) * (1.0 / 32768.0) - 1.0
}

#[inline]
fn value_noise_smooth(fx: f32, fy: f32, seed: u32) -> f32 {
    let ix = fx.floor() as i32;
    let iy = fy.floor() as i32;
    let tx = fx - ix as f32;
    let ty = fy - iy as f32;
    let sx = tx * tx * (3.0 - 2.0 * tx);
    let sy = ty * ty * (3.0 - 2.0 * ty);
    let n00 = hash_noise_f32(ix, iy, seed);
    let n10 = hash_noise_f32(ix + 1, iy, seed);
    let n01 = hash_noise_f32(ix, iy + 1, seed);
    let n11 = hash_noise_f32(ix + 1, iy + 1, seed);
    let top = n00 + (n10 - n00) * sx;
    let bot = n01 + (n11 - n01) * sx;
    top + (bot - top) * sy
}

#[inline]
fn sample_noise_channel(
    x: i32,
    y: i32,
    seed: u32,
    noise_type_ord: i32,
    norm_amt: f32,
    amp: f32,
    safe_scale: f32,
    inv_scale: f32,
) -> f32 {
    let sx = (x as f32 * inv_scale) as i32;
    let sy = (y as f32 * inv_scale) as i32;
    match noise_type_ord {
        // 0 = FILM_GRAIN
        0 => hash_noise_f32(sx, sy, seed) * amp * 0.85,
        // 1 = GAUSSIAN (Irwin-Hall 3-sample bell curve)
        1 => {
            let sum = hash_noise_f32(sx, sy, seed)
                + hash_noise_f32(sx.wrapping_add(17), sy.wrapping_add(31), seed.wrapping_add(7))
                + hash_noise_f32(sx.wrapping_sub(29), sy.wrapping_add(11), seed.wrapping_add(13));
            (sum * (1.0 / 1.732_050_8)) * amp * 0.92
        }
        // 2 = RGB_COLOR
        2 => hash_noise_f32(sx, sy, seed) * amp * 1.05,
        // 3 = PERLIN_ORGANIC (3-octave fBm smooth value noise)
        3 => {
            let inv_base = 1.0 / (8.0 * safe_scale);
            let fx = x as f32 * inv_base;
            let fy = y as f32 * inv_base;
            let o1 = value_noise_smooth(fx, fy, seed);
            let o2 = value_noise_smooth(fx * 2.1, fy * 2.1, seed.wrapping_add(5)) * 0.5;
            let o3 = value_noise_smooth(fx * 4.2, fy * 4.2, seed.wrapping_add(19)) * 0.25;
            (o1 + o2 + o3) * (1.0 / 1.75) * amp * 1.15
        }
        // 4 = PAPER_FIBER (anisotropic woven strands + fine tooth)
        4 => {
            let h_strand = value_noise_smooth(
                x as f32 / (18.0 * safe_scale),
                y as f32 / (1.8 * safe_scale),
                seed,
            );
            let v_strand = value_noise_smooth(
                x as f32 / (2.0 * safe_scale),
                y as f32 / (16.0 * safe_scale),
                seed.wrapping_add(11),
            );
            let fine = hash_noise_f32(sx, sy, seed.wrapping_add(23)) * 0.25;
            (h_strand * 0.55 + v_strand * 0.45 + fine) * amp * 0.85
        }
        // 5 = SPECKLE_DUST (sparse salt & pepper)
        5 => {
            let p = (hash_noise_f32(sx, sy, seed) + 1.0) * 0.5;
            let thresh = (0.04 + norm_amt * 0.22).clamp(0.04, 0.35);
            let half_t = thresh * 0.5;
            if p > 1.0 - half_t {
                amp * 1.65
            } else if p < half_t {
                -amp * 1.65
            } else {
                0.0
            }
        }
        // 6 = HALFTONE_GRAIN (dot screen modulation + diagonal wave)
        6 => {
            let cell = (3.0 * safe_scale).max(1.5);
            let xf = x as f32;
            let yf = y as f32;
            let gx = xf.rem_euclid(cell) / cell - 0.5;
            let gy = yf.rem_euclid(cell) / cell - 0.5;
            let dist = (gx * gx + gy * gy).sqrt() * 1.414_213_5;
            let jitter = hash_noise_f32((xf / cell).floor() as i32, (yf / cell).floor() as i32, seed) * 0.22;
            let wave = ((xf + yf) * (1.2 / safe_scale)).sin() * 0.15;
            ((0.5 - dist) * 1.6 + jitter + wave) * amp * 0.95
        }
        _ => hash_noise_f32(sx, sy, seed) * amp * 0.85,
    }
}

/// Applies one of 7 deterministic procedural noise/grain modes in-place in parallel.
/// Matches Kotlin `ColorGradingEngine.applyNoiseInPlace` (`NoiseType` ordinal 0..=6).
pub fn apply_noise_in_place(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    amount: f32,
    noise_type_ord: i32,
    noise_scale: f32,
    monochrome: bool,
) -> bool {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return false,
    };
    let amt_val = sanitize_finite(amount, 0.0);
    if amt_val <= 0.5 {
        return true;
    }
    let norm_amt = (amt_val / 100.0).clamp(0.0, 1.0);
    let amp = norm_amt * 68.0;
    let safe_scale = sanitize_finite(noise_scale, 1.0).clamp(0.25, 4.0);
    let inv_scale = 1.0 / safe_scale;
    let is_mono = monochrome && noise_type_ord != 2;

    pixels[..n]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, row)| {
            let yi = y as i32;
            for (x, px) in row.iter_mut().enumerate() {
                let p = *px as u32;
                let a = p >> 24;
                if a == 0 {
                    continue;
                }
                let xi = x as i32;
                let r0 = ((p >> 16) & 0xFF) as f32;
                let g0 = ((p >> 8) & 0xFF) as f32;
                let b0 = (p & 0xFF) as f32;
                if is_mono {
                    let dv = sample_noise_channel(xi, yi, 0, noise_type_ord, norm_amt, amp, safe_scale, inv_scale);
                    let r = (r0 + dv).round().clamp(0.0, 255.0) as u32;
                    let g = (g0 + dv).round().clamp(0.0, 255.0) as u32;
                    let b = (b0 + dv).round().clamp(0.0, 255.0) as u32;
                    *px = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
                } else {
                    let dr = sample_noise_channel(xi, yi, 1, noise_type_ord, norm_amt, amp, safe_scale, inv_scale);
                    let dg = sample_noise_channel(xi, yi, 2, noise_type_ord, norm_amt, amp, safe_scale, inv_scale);
                    let db = sample_noise_channel(xi, yi, 3, noise_type_ord, norm_amt, amp, safe_scale, inv_scale);
                    let r = (r0 + dr).round().clamp(0.0, 255.0) as u32;
                    let g = (g0 + dg).round().clamp(0.0, 255.0) as u32;
                    let b = (b0 + db).round().clamp(0.0, 255.0) as u32;
                    *px = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
                }
            }
        });
    true
}

/// Parallel Photoshop-grade extra raster filters (V2):
/// Alpha-weighted Sharpen (Unsharp Mask), bilinear premultiplied Motion Blur,
/// bilinear premultiplied Radial/Zoom Blur, and 7-mode deterministic procedural Noise/Grain.
#[allow(clippy::too_many_arguments)]
pub fn apply_extra_photo_filters_v2(
    pixels: &[i32],
    w: usize,
    h: usize,
    sharpen_amount: f32,
    motion_blur_radius: f32,
    motion_blur_angle: f32,
    radial_blur_amount: f32,
    grain_amount: f32,
    noise_type_ord: i32,
    noise_scale: f32,
    noise_monochrome: bool,
    out_pixels: &mut [i32],
) -> bool {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if pixels.len() < n || out_pixels.len() < n {
        return false;
    }

    let sharpen = sanitize_finite(sharpen_amount, 0.0);
    let motion_r = sanitize_finite(motion_blur_radius, 0.0);
    let motion_ang = sanitize_finite(motion_blur_angle, 0.0);
    let radial_amt = sanitize_finite(radial_blur_amount, 0.0);
    let grain_amt = sanitize_finite(grain_amount, 0.0);

    let do_sharpen = sharpen > 0.5;
    let do_motion = motion_r > 0.5;
    let do_radial = radial_amt > 0.5;
    let do_grain = grain_amt > 0.5;

    let mut cur = pixels[..n].to_vec();
    // Allocate ping-pong buffer lazily (saves 16–32 MB on 4K images when only grain runs).
    let mut alt: Vec<i32> = if do_sharpen || do_motion || do_radial {
        vec![0_i32; n]
    } else {
        Vec::new()
    };

    // 1. Alpha-weighted Sharpen (zero transparent-edge halos)
    if do_sharpen {
        let amount = (sharpen.clamp(0.0, 200.0) / 100.0) * 1.6;
        let src = &cur;
        alt.par_chunks_mut(w).enumerate().for_each(|(y, dst_row)| {
            let y_u = y.saturating_sub(1);
            let y_d = (y + 1).min(h - 1);
            let row_0 = y * w;
            let row_u = y_u * w;
            let row_d = y_d * w;
            for x in 0..w {
                let c = src[row_0 + x] as u32;
                let a = c >> 24;
                if a == 0 {
                    dst_row[x] = 0;
                    continue;
                }
                let x_l = x.saturating_sub(1);
                let x_r = (x + 1).min(w - 1);
                let nbs = [
                    src[row_u + x] as u32,
                    src[row_d + x] as u32,
                    src[row_0 + x_l] as u32,
                    src[row_0 + x_r] as u32,
                ];
                let mut sum_w = 0.0_f32;
                let mut sum_r = 0.0_f32;
                let mut sum_g = 0.0_f32;
                let mut sum_b = 0.0_f32;
                for &nb in &nbs {
                    let na = (nb >> 24) as f32;
                    if na > 0.0 {
                        sum_w += na;
                        sum_r += ((nb >> 16) & 0xFF) as f32 * na;
                        sum_g += ((nb >> 8) & 0xFF) as f32 * na;
                        sum_b += (nb & 0xFF) as f32 * na;
                    }
                }
                let r0 = ((c >> 16) & 0xFF) as f32;
                let g0 = ((c >> 8) & 0xFF) as f32;
                let b0 = (c & 0xFF) as f32;
                let (avg_r, avg_g, avg_b) = if sum_w > 0.0 {
                    let inv = 1.0 / sum_w;
                    (sum_r * inv, sum_g * inv, sum_b * inv)
                } else {
                    (r0, g0, b0)
                };
                let nr = (r0 + (r0 - avg_r) * amount).round().clamp(0.0, 255.0) as u32;
                let ng = (g0 + (g0 - avg_g) * amount).round().clamp(0.0, 255.0) as u32;
                let nb = (b0 + (b0 - avg_b) * amount).round().clamp(0.0, 255.0) as u32;
                dst_row[x] = ((a << 24) | (nr << 16) | (ng << 8) | nb) as i32;
            }
        });
        std::mem::swap(&mut cur, &mut alt);
    }

    // 2. Motion Blur (directional bilinear premultiplied multi-tap convolution)
    if do_motion {
        let radius = motion_r.clamp(1.0, 48.0);
        let rad = (motion_ang as f64).to_radians();
        let dx = rad.cos() as f32;
        let dy = rad.sin() as f32;
        let taps = (radius as i32).clamp(3, 17);
        let inv_taps = 1.0 / (taps as f32);
        let inv_cnt = 1.0 / ((taps * 2 + 1) as f32);
        let src = &cur;

        alt.par_chunks_mut(w).enumerate().for_each(|(y, dst_row)| {
            let yf = y as f32;
            for x in 0..w {
                let xf = x as f32;
                let mut sum_a = 0.0_f32;
                let mut sum_pr = 0.0_f32;
                let mut sum_pg = 0.0_f32;
                let mut sum_pb = 0.0_f32;
                for t in -taps..=taps {
                    let frac = (t as f32) * inv_taps * radius;
                    let (a, pr, pg, pb) = sample_bilinear_premul(src, w, h, xf + dx * frac, yf + dy * frac);
                    sum_a += a;
                    sum_pr += pr;
                    sum_pg += pg;
                    sum_pb += pb;
                }
                let out_a = sum_a * inv_cnt;
                if out_a <= 0.5 {
                    dst_row[x] = 0;
                } else {
                    let inv_a = 255.0 / sum_a;
                    let oa = out_a.round().clamp(0.0, 255.0) as u32;
                    let r = (sum_pr * inv_a).round().clamp(0.0, 255.0) as u32;
                    let g = (sum_pg * inv_a).round().clamp(0.0, 255.0) as u32;
                    let b = (sum_pb * inv_a).round().clamp(0.0, 255.0) as u32;
                    dst_row[x] = ((oa << 24) | (r << 16) | (g << 8) | b) as i32;
                }
            }
        });
        std::mem::swap(&mut cur, &mut alt);
    }

    // 3. Radial / Zoom Blur (smooth bilinear premultiplied sampling)
    if do_radial {
        let strength = (radial_amt / 40.0).clamp(0.02, 0.45);
        let cx = (w as f32) * 0.5;
        let cy = (h as f32) * 0.5;
        let samples = 11_usize;
        let inv_s_m1 = 1.0 / ((samples - 1) as f32);
        let inv_samples = 1.0 / (samples as f32);
        let src = &cur;

        alt.par_chunks_mut(w).enumerate().for_each(|(y, dst_row)| {
            let vy = (y as f32) - cy;
            for x in 0..w {
                let vx = (x as f32) - cx;
                let mut sum_a = 0.0_f32;
                let mut sum_pr = 0.0_f32;
                let mut sum_pg = 0.0_f32;
                let mut sum_pb = 0.0_f32;
                for s in 0..samples {
                    let scale = 1.0 - strength * ((s as f32) * inv_s_m1);
                    let (a, pr, pg, pb) = sample_bilinear_premul(src, w, h, cx + vx * scale, cy + vy * scale);
                    sum_a += a;
                    sum_pr += pr;
                    sum_pg += pg;
                    sum_pb += pb;
                }
                let out_a = sum_a * inv_samples;
                if out_a <= 0.5 {
                    dst_row[x] = 0;
                } else {
                    let inv_a = 255.0 / sum_a;
                    let oa = out_a.round().clamp(0.0, 255.0) as u32;
                    let r = (sum_pr * inv_a).round().clamp(0.0, 255.0) as u32;
                    let g = (sum_pg * inv_a).round().clamp(0.0, 255.0) as u32;
                    let b = (sum_pb * inv_a).round().clamp(0.0, 255.0) as u32;
                    dst_row[x] = ((oa << 24) | (r << 16) | (g << 8) | b) as i32;
                }
            }
        });
        std::mem::swap(&mut cur, &mut alt);
    }

    // 4. Deterministic 7-mode Procedural Noise / Grain
    if do_grain {
        apply_noise_in_place(&mut cur, w, h, grain_amt, noise_type_ord, noise_scale, noise_monochrome);
    }

    out_pixels[..n].copy_from_slice(&cur);
    true
}

/// Backwards-compatible V1 entry point delegating to V2 with monochrome Film Grain.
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
    apply_extra_photo_filters_v2(
        pixels,
        w,
        h,
        sharpen_amount,
        motion_blur_radius,
        motion_blur_angle,
        radial_blur_amount,
        grain_amount,
        0,
        1.0,
        true,
        out_pixels,
    )
}

/// True O(W*H) 3-pass separable sliding-window Gaussian blur approximation in-place.
/// Uses premultiplied alpha so soft glows, shadows, and transparent edges never darken or halo.
pub fn apply_gaussian_blur_in_place(pixels: &mut [i32], w: usize, h: usize, radius_px: f32) -> bool {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return false,
    };
    let r_f = sanitize_finite(radius_px, 0.0).clamp(0.0, 128.0);
    if r_f < 0.5 || w < 2 || h < 2 {
        return true;
    }
    let rad = (r_f * 0.52).round().clamp(1.0, 64.0) as usize;
    let inv_win = 1.0_f32 / ((rad * 2 + 1) as f32);

    // Store premultiplied [a, pr, pg, pb] as flat f32 quads for zero rounding drift across passes
    let n4 = match n.checked_mul(4) {
        Some(v) => v,
        None => return false,
    };
    let mut buf_a = vec![0.0_f32; n4];
    let mut buf_b = vec![0.0_f32; n4];
    buf_a
        .par_chunks_mut(4)
        .zip(pixels[..n].par_iter())
        .for_each(|(dst, &raw)| {
            let p = raw as u32;
            let a = ((p >> 24) & 0xFF) as f32;
            let af = a * (1.0 / 255.0);
            dst[0] = a;
            dst[1] = ((p >> 16) & 0xFF) as f32 * af;
            dst[2] = ((p >> 8) & 0xFF) as f32 * af;
            dst[3] = (p & 0xFF) as f32 * af;
        });

    let row_floats = w * 4;
    for _pass in 0..3 {
        // Horizontal sliding-window pass (parallel per row)
        {
            let src_ref: &[f32] = &buf_a;
            buf_b
                .par_chunks_mut(row_floats)
                .enumerate()
                .for_each(|(y, dst_row)| {
                    let src_row = &src_ref[y * row_floats..(y + 1) * row_floats];
                    let mut sa = 0.0_f32;
                    let mut sr = 0.0_f32;
                    let mut sg = 0.0_f32;
                    let mut sb = 0.0_f32;
                    // Initialize window for x = 0 with clamped left border
                    let first_a = src_row[0];
                    let first_r = src_row[1];
                    let first_g = src_row[2];
                    let first_b = src_row[3];
                    sa += first_a * (rad + 1) as f32;
                    sr += first_r * (rad + 1) as f32;
                    sg += first_g * (rad + 1) as f32;
                    sb += first_b * (rad + 1) as f32;
                    for k in 1..=rad {
                        let kx = k.min(w - 1) * 4;
                        sa += src_row[kx];
                        sr += src_row[kx + 1];
                        sg += src_row[kx + 2];
                        sb += src_row[kx + 3];
                    }
                    for x in 0..w {
                        let o = x * 4;
                        dst_row[o] = sa * inv_win;
                        dst_row[o + 1] = sr * inv_win;
                        dst_row[o + 2] = sg * inv_win;
                        dst_row[o + 3] = sb * inv_win;

                        let out_x = x.saturating_sub(rad) * 4;
                        let in_x = (x + rad + 1).min(w - 1) * 4;
                        sa += src_row[in_x] - src_row[out_x];
                        sr += src_row[in_x + 1] - src_row[out_x + 1];
                        sg += src_row[in_x + 2] - src_row[out_x + 2];
                        sb += src_row[in_x + 3] - src_row[out_x + 3];
                    }
                });
        }

        // Vertical sliding-window pass (parallel per column band writing to buf_a)
        {
            let src_ref: &[f32] = &buf_b;
            let num_cols = w;
            let band_w = 16usize.min(num_cols);
            let mut col_bands: Vec<Vec<f32>> = (0..num_cols)
                .step_by(band_w)
                .collect::<Vec<_>>()
                .into_par_iter()
                .map(|x0| {
                    let x1 = (x0 + band_w).min(num_cols);
                    let bw = x1 - x0;
                    let mut strip = vec![0.0_f32; h * bw * 4];
                    for lx in 0..bw {
                        let x = x0 + lx;
                        let x_off = x * 4;
                        let mut sa = src_ref[x_off] * (rad + 1) as f32;
                        let mut sr = src_ref[x_off + 1] * (rad + 1) as f32;
                        let mut sg = src_ref[x_off + 2] * (rad + 1) as f32;
                        let mut sb = src_ref[x_off + 3] * (rad + 1) as f32;
                        for k in 1..=rad {
                            let ky = k.min(h - 1) * row_floats + x_off;
                            sa += src_ref[ky];
                            sr += src_ref[ky + 1];
                            sg += src_ref[ky + 2];
                            sb += src_ref[ky + 3];
                        }
                        for y in 0..h {
                            let o = (y * bw + lx) * 4;
                            strip[o] = sa * inv_win;
                            strip[o + 1] = sr * inv_win;
                            strip[o + 2] = sg * inv_win;
                            strip[o + 3] = sb * inv_win;

                            let out_y = y.saturating_sub(rad) * row_floats + x_off;
                            let in_y = (y + rad + 1).min(h - 1) * row_floats + x_off;
                            sa += src_ref[in_y] - src_ref[out_y];
                            sr += src_ref[in_y + 1] - src_ref[out_y + 1];
                            sg += src_ref[in_y + 2] - src_ref[out_y + 2];
                            sb += src_ref[in_y + 3] - src_ref[out_y + 3];
                        }
                    }
                    strip
                })
                .collect();

            for (bi, strip) in col_bands.drain(..).enumerate() {
                let x0 = bi * band_w;
                let bw = (x0 + band_w).min(num_cols) - x0;
                for y in 0..h {
                    let dst_off = y * row_floats + x0 * 4;
                    let src_off = y * bw * 4;
                    buf_a[dst_off..dst_off + bw * 4]
                        .copy_from_slice(&strip[src_off..src_off + bw * 4]);
                }
            }
        }
    }

    // Unpremultiply back to straight ARGB8888
    pixels[..n]
        .par_iter_mut()
        .zip(buf_a.par_chunks_exact(4))
        .for_each(|(dst, s)| {
            let a = s[0];
            if a <= 0.5 {
                *dst = 0;
            } else {
                let inv_a = 255.0 / a;
                let oa = a.round().clamp(0.0, 255.0) as u32;
                let r = (s[1] * inv_a).round().clamp(0.0, 255.0) as u32;
                let g = (s[2] * inv_a).round().clamp(0.0, 255.0) as u32;
                let b = (s[3] * inv_a).round().clamp(0.0, 255.0) as u32;
                *dst = ((oa << 24) | (r << 16) | (g << 8) | b) as i32;
            }
        });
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

    #[test]
    fn all_seven_noise_modes_apply_deterministically() {
        let w = 24;
        let h = 24;
        let base = vec![0xFF808080_u32 as i32; w * h];
        for mode in 0..=6 {
            let mut a = base.clone();
            let mut b = base.clone();
            assert!(apply_noise_in_place(&mut a, w, h, 45.0, mode, 1.25, mode != 2));
            assert!(apply_noise_in_place(&mut b, w, h, 45.0, mode, 1.25, mode != 2));
            assert_eq!(a, b, "noise mode {mode} must be deterministic");
            assert_ne!(a, base, "noise mode {mode} must modify opaque pixels");
        }
    }

    #[test]
    fn gaussian_blur_preserves_transparent_edge_hue_without_dark_halo() {
        let w = 24;
        let h = 24;
        let mut px = vec![0_i32; w * h];
        for y in 6..18 {
            for x in 6..18 {
                px[y * w + x] = 0xFFFFFFFF_u32 as i32;
            }
        }
        assert!(apply_gaussian_blur_in_place(&mut px, w, h, 6.0));
        // Softened halo pixel just outside the opaque white square must stay white RGB (no black bleed)
        let halo = px[12 * w + 4] as u32;
        let ha = (halo >> 24) & 0xFF;
        assert!(ha > 0 && ha < 255, "expected soft alpha halo, got {ha}");
        let hr = (halo >> 16) & 0xFF;
        assert!(hr >= 250, "expected white unpremultiplied halo without dark edge, got r={hr}");
    }
}
