//! Stage 4 Zero-Copy Procedural Brush, Smudge & Grain Synthesis Kernel:
//! 1. `apply_brush_dab_stroke_in_place`: pressure/tilt-modulated dab stamping with optional
//!    color-pickup Smudge physics and paper-grain modulation directly on ARGB_8888 pixels.
//! 2. `synthesize_procedural_grain`: parallel Rayon multi-octave smooth value-noise texture generator.

use rayon::prelude::*;

#[inline]
fn hash2d(ix: i32, iy: i32, seed: u32) -> f32 {
    let mut h = (ix as u32).wrapping_mul(374761393)
        ^ (iy as u32).wrapping_mul(668265263)
        ^ seed.wrapping_mul(2246822519);
    h = (h ^ (h >> 13)).wrapping_mul(1274126177);
    h ^= h >> 16;
    (h & 0x00FF_FFFF) as f32 / 16_777_215.0
}

#[inline]
fn value_noise_2d(x: f32, y: f32, seed: u32) -> f32 {
    let ix = x.floor() as i32;
    let iy = y.floor() as i32;
    let fx = x - ix as f32;
    let fy = y - iy as f32;
    let ux = fx * fx * (3.0 - 2.0 * fx);
    let uy = fy * fy * (3.0 - 2.0 * fy);

    let a = hash2d(ix, iy, seed);
    let b = hash2d(ix + 1, iy, seed);
    let c = hash2d(ix, iy + 1, seed);
    let d = hash2d(ix + 1, iy + 1, seed);
    let top = a + (b - a) * ux;
    let bot = c + (d - c) * ux;
    top + (bot - top) * uy
}

/// Applies a pressure + tilt modulated procedural brush or smudge stroke directly to `pixels`.
/// `samples_xypt`: flat `[x, y, pressure, tilt]` quadruples (4 floats per sample).
#[allow(clippy::too_many_arguments)]
pub fn apply_brush_dab_stroke_in_place(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    samples_xypt: &[f32],
    argb_color: i32,
    base_radius: f32,
    hardness: f32,
    opacity: f32,
    smudge_strength: f32,
    grain_amount: f32,
) -> bool {
    let n = w.saturating_mul(h);
    let sample_count = samples_xypt.len() / 4;
    if n == 0 || pixels.len() < n || sample_count == 0 || base_radius <= 0.25 {
        return false;
    }

    let br_a = (((argb_color >> 24) & 0xFF) as f32 / 255.0) * opacity.clamp(0.02, 1.0);
    let br_r = ((argb_color >> 16) & 0xFF) as f32;
    let br_g = ((argb_color >> 8) & 0xFF) as f32;
    let br_b = (argb_color & 0xFF) as f32;
    let hard = hardness.clamp(0.05, 0.99);
    let smudge = smudge_strength.clamp(0.0, 0.95);
    let grain = grain_amount.clamp(0.0, 1.0);

    // Track pickup color for Smudge mode (initialized at first sample)
    let init_x = (samples_xypt[0].round() as isize).clamp(0, w as isize - 1) as usize;
    let init_y = (samples_xypt[1].round() as isize).clamp(0, h as isize - 1) as usize;
    let init_px = pixels[init_y * w + init_x];
    let mut pick_r = ((init_px >> 16) & 0xFF) as f32;
    let mut pick_g = ((init_px >> 8) & 0xFF) as f32;
    let mut pick_b = (init_px & 0xFF) as f32;

    let mut stamp_dab = |cx: f32, cy: f32, pressure: f32, tilt: f32| {
        let p = pressure.clamp(0.15, 1.5);
        let t_scale = 1.0 + tilt.clamp(0.0, 1.0) * 0.45;
        let rad = (base_radius * p * t_scale).clamp(1.0, 256.0);
        let rad_sq = rad * rad;
        let x0 = ((cx - rad).floor() as isize).max(0) as usize;
        let x1 = ((cx + rad).ceil() as isize).min(w as isize - 1) as usize;
        let y0 = ((cy - rad).floor() as isize).max(0) as usize;
        let y1 = ((cy + rad).ceil() as isize).min(h as isize - 1) as usize;
        if x0 > x1 || y0 > y1 {
            return;
        }

        let dab_alpha = (br_a * (0.35 + 0.65 * p.min(1.0))).clamp(0.01, 1.0);
        let src_r = if smudge > 0.01 {
            br_r * (1.0 - smudge) + pick_r * smudge
        } else {
            br_r
        };
        let src_g = if smudge > 0.01 {
            br_g * (1.0 - smudge) + pick_g * smudge
        } else {
            br_g
        };
        let src_b = if smudge > 0.01 {
            br_b * (1.0 - smudge) + pick_b * smudge
        } else {
            br_b
        };

        for py in y0..=y1 {
            let dy = py as f32 - cy;
            let row_off = py * w;
            for px in x0..=x1 {
                let dx = px as f32 - cx;
                let d2 = dx * dx + dy * dy;
                if d2 > rad_sq {
                    continue;
                }
                let norm_d = (d2 / rad_sq).sqrt();
                let falloff = if norm_d <= hard {
                    1.0
                } else {
                    let u = ((norm_d - hard) / (1.0 - hard).max(1e-3)).clamp(0.0, 1.0);
                    let s = 1.0 - u;
                    s * s * (3.0 - 2.0 * s)
                };

                let grain_mod = if grain > 0.01 {
                    let n_val = value_noise_2d(px as f32 * 0.28, py as f32 * 0.28, 1337);
                    1.0 - grain * (1.0 - n_val) * 0.75
                } else {
                    1.0
                };

                let a = (dab_alpha * falloff * grain_mod).clamp(0.0, 1.0);
                if a <= 0.002 {
                    continue;
                }

                let dst = pixels[row_off + px];
                let da = ((dst >> 24) & 0xFF) as f32 / 255.0;
                let dr = ((dst >> 16) & 0xFF) as f32;
                let dg = ((dst >> 8) & 0xFF) as f32;
                let db = (dst & 0xFF) as f32;

                let out_a = a + da * (1.0 - a);
                if out_a > 1e-4 {
                    let inv_out = 1.0 / out_a;
                    let nr = ((src_r * a + dr * da * (1.0 - a)) * inv_out).clamp(0.0, 255.0) as i32;
                    let ng = ((src_g * a + dg * da * (1.0 - a)) * inv_out).clamp(0.0, 255.0) as i32;
                    let nb = ((src_b * a + db * da * (1.0 - a)) * inv_out).clamp(0.0, 255.0) as i32;
                    let na = (out_a * 255.0).round().clamp(0.0, 255.0) as i32;
                    pixels[row_off + px] = (na << 24) | (nr << 16) | (ng << 8) | nb;
                }
            }
        }

        // Update Smudge pickup sample from dab center
        if smudge > 0.01 {
            let sx = (cx.round() as isize).clamp(0, w as isize - 1) as usize;
            let sy = (cy.round() as isize).clamp(0, h as isize - 1) as usize;
            let cpx = pixels[sy * w + sx];
            let cr = ((cpx >> 16) & 0xFF) as f32;
            let cg = ((cpx >> 8) & 0xFF) as f32;
            let cb = (cpx & 0xFF) as f32;
            let blend = 0.28;
            pick_r = pick_r * (1.0 - blend) + cr * blend;
            pick_g = pick_g * (1.0 - blend) + cg * blend;
            pick_b = pick_b * (1.0 - blend) + cb * blend;
        }
    };

    if sample_count == 1 {
        stamp_dab(
            samples_xypt[0],
            samples_xypt[1],
            samples_xypt[2],
            samples_xypt[3],
        );
        return true;
    }

    let spacing = (base_radius * 0.25).clamp(1.0, 16.0);
    for i in 0..(sample_count - 1) {
        let x0 = samples_xypt[i * 4];
        let y0 = samples_xypt[i * 4 + 1];
        let p0 = samples_xypt[i * 4 + 2];
        let t0 = samples_xypt[i * 4 + 3];

        let x1 = samples_xypt[(i + 1) * 4];
        let y1 = samples_xypt[(i + 1) * 4 + 1];
        let p1 = samples_xypt[(i + 1) * 4 + 2];
        let t1 = samples_xypt[(i + 1) * 4 + 3];

        let dist = (x1 - x0).hypot(y1 - y0);
        let steps = (dist / spacing).ceil().max(1.0) as usize;
        for s in 0..=steps {
            if i > 0 && s == 0 {
                continue;
            }
            let frac = s as f32 / steps as f32;
            stamp_dab(
                x0 + (x1 - x0) * frac,
                y0 + (y1 - y0) * frac,
                p0 + (p1 - p0) * frac,
                t0 + (t1 - t0) * frac,
            );
        }
    }

    true
}

/// Parallel multi-octave smooth value-noise grain texture generator (outputs grayscale ARGB_8888).
pub fn synthesize_procedural_grain(
    w: usize,
    h: usize,
    scale: f32,
    octaves: usize,
    seed: u32,
    out_pixels: &mut [i32],
) -> bool {
    let n = w.saturating_mul(h);
    if n == 0 || out_pixels.len() < n {
        return false;
    }
    let base_freq = (1.0 / scale.clamp(2.0, 256.0)).max(1e-4);
    let oct_count = octaves.clamp(1, 5);

    out_pixels[..n]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, row)| {
            let yf = y as f32;
            for (x, px) in row.iter_mut().enumerate() {
                let xf = x as f32;
                let mut amp = 0.5_f32;
                let mut freq = base_freq;
                let mut sum = 0.0_f32;
                let mut norm = 0.0_f32;
                for o in 0..oct_count {
                    sum += value_noise_2d(xf * freq, yf * freq, seed.wrapping_add(o as u32 * 97)) * amp;
                    norm += amp;
                    amp *= 0.5;
                    freq *= 2.0;
                }
                let v = ((sum / norm.max(1e-4)) * 255.0).round().clamp(0.0, 255.0) as i32;
                *px = (0xFF << 24) | (v << 16) | (v << 8) | v;
            }
        });

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn brush_dab_deposits_color_with_pressure() {
        let mut pixels = vec![0xFF000000_u32 as i32; 32 * 32];
        let samples = [8.0, 16.0, 1.0, 0.0, 24.0, 16.0, 1.0, 0.0];
        let red = 0xFFFF2020_u32 as i32;
        assert!(apply_brush_dab_stroke_in_place(
            &mut pixels, 32, 32, &samples, red, 4.0, 0.8, 1.0, 0.0, 0.0
        ));
        let center = pixels[16 * 32 + 16];
        assert!(((center >> 16) & 0xFF) > 200);
    }

    #[test]
    fn procedural_grain_produces_non_uniform_texture() {
        let mut out = vec![0_i32; 32 * 32];
        assert!(synthesize_procedural_grain(32, 32, 8.0, 3, 42, &mut out));
        let min_v = out.iter().map(|&p| p & 0xFF).min().unwrap();
        let max_v = out.iter().map(|&p| p & 0xFF).max().unwrap();
        assert!(max_v > min_v + 20);
    }
}
