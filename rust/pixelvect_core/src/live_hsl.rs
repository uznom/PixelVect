//! Parallel 8-channel HSL (cosine-weighted 360-entry LUT) + Split-Toning +
//! 3x3 Midtone Micro-Contrast Clarity adjustment engine for non-destructive live stacks.

use rayon::prelude::*;

const HUE_CENTERS: [f32; 8] = [0.0, 30.0, 60.0, 120.0, 180.0, 240.0, 275.0, 315.0];
const HUE_WIDTHS: [f32; 8] = [34.0, 30.0, 36.0, 56.0, 52.0, 48.0, 40.0, 42.0];

#[inline(always)]
fn hue_dist_deg(a: f32, b: f32) -> f32 {
    let mut d = (a - b).abs();
    if d > 180.0 {
        d = 360.0 - d;
    }
    d
}

#[inline]
fn rgb_to_hsl(r: f32, g: f32, b: f32) -> (f32, f32, f32) {
    let max_c = r.max(g).max(b);
    let min_c = r.min(g).min(b);
    let l = 0.5 * (max_c + min_c);
    let d = max_c - min_c;
    if d <= 1e-5 {
        return (0.0, 0.0, l);
    }
    let s = if l > 0.5 {
        d / (2.0 - max_c - min_c).max(1e-5)
    } else {
        d / (max_c + min_c).max(1e-5)
    };
    let h = if (max_c - r).abs() <= 1e-6 {
        let mut v = (g - b) / d;
        if g < b {
            v += 6.0;
        }
        v * 60.0
    } else if (max_c - g).abs() <= 1e-6 {
        ((b - r) / d + 2.0) * 60.0
    } else {
        ((r - g) / d + 4.0) * 60.0
    };
    (h.rem_euclid(360.0), s.clamp(0.0, 1.0), l.clamp(0.0, 1.0))
}

#[inline]
fn hue_to_rgb(p: f32, q: f32, mut t: f32) -> f32 {
    if t < 0.0 {
        t += 1.0;
    }
    if t > 1.0 {
        t -= 1.0;
    }
    if t < 1.0 / 6.0 {
        p + (q - p) * 6.0 * t
    } else if t < 0.5 {
        q
    } else if t < 2.0 / 3.0 {
        p + (q - p) * (2.0 / 3.0 - t) * 6.0
    } else {
        p
    }
}

#[inline]
fn hsl_to_rgb(h: f32, s: f32, l: f32) -> (f32, f32, f32) {
    if s <= 1e-5 {
        return (l, l, l);
    }
    let q = if l < 0.5 {
        l * (1.0 + s)
    } else {
        l + s - l * s
    };
    let p = 2.0 * l - q;
    let hk = h.rem_euclid(360.0) * (1.0 / 360.0);
    (
        hue_to_rgb(p, q, hk + 1.0 / 3.0),
        hue_to_rgb(p, q, hk),
        hue_to_rgb(p, q, hk - 1.0 / 3.0),
    )
}

/// Applies 8-channel HSL shifts (using precomputed 360-entry cosine LUTs), Split-Toning,
/// and optional 3x3 Midtone Micro-Contrast Clarity in-place in parallel.
#[allow(clippy::too_many_arguments)]
pub fn apply_live_hsl_split_tone_clarity(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    hue_shifts8: &[f32],
    sat_shifts8: &[f32],
    lum_shifts8: &[f32],
    use_hsl: bool,
    shadow_tint_rgb: &[f32; 3],
    highlight_tint_rgb: &[f32; 3],
    split_balance: f32,
    split_strength: f32,
    clarity: f32,
) -> bool {
    let total = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return false,
    };
    if use_hsl && (hue_shifts8.len() < 8 || sat_shifts8.len() < 8 || lum_shifts8.len() < 8) {
        return false;
    }

    let split_strength_safe = if split_strength.is_finite() { split_strength } else { 0.0 };
    let clarity_safe = if clarity.is_finite() { clarity } else { 0.0 };
    let do_split = split_strength_safe.abs() > 0.005;
    let do_clarity = clarity_safe.abs() > 0.005 && w >= 3 && h >= 3;
    if !use_hsl && !do_split && !do_clarity {
        return true;
    }

    // Build 360-degree cosine-weighted LUTs once per frame
    let mut d_hue_lut = [0.0_f32; 360];
    let mut d_sat_lut = [0.0_f32; 360];
    let mut d_lum_lut = [0.0_f32; 360];
    if use_hsl {
        for deg in 0..360 {
            let hd = deg as f32;
            let mut dh = 0.0_f32;
            let mut ds = 0.0_f32;
            let mut dl = 0.0_f32;
            for ch in 0..8 {
                let dist = hue_dist_deg(hd, HUE_CENTERS[ch]);
                let width = HUE_WIDTHS[ch];
                if dist < width {
                    let wt = 0.5 + 0.5 * (dist / width * std::f32::consts::PI).cos();
                    let hs = if hue_shifts8[ch].is_finite() { hue_shifts8[ch] } else { 0.0 };
                    let ss = if sat_shifts8[ch].is_finite() { sat_shifts8[ch] } else { 0.0 };
                    let ls = if lum_shifts8[ch].is_finite() { lum_shifts8[ch] } else { 0.0 };
                    dh += hs * wt;
                    ds += ss * wt;
                    dl += ls * wt;
                }
            }
            d_hue_lut[deg] = dh;
            d_sat_lut[deg] = ds;
            d_lum_lut[deg] = dl;
        }
    }

    let safe_bal = if split_balance.is_finite() { split_balance } else { 0.0 };
    let bal = safe_bal.clamp(-1.0, 1.0) * 0.35;
    let pivot = (0.5 - bal).clamp(0.15, 0.85);
    let ss = split_strength_safe.clamp(0.0, 1.0);
    let san01 = |v: f32| if v.is_finite() { v.clamp(0.0, 1.0) } else { 0.0 };
    let sr_t = san01(shadow_tint_rgb[0]);
    let sg_t = san01(shadow_tint_rgb[1]);
    let sb_t = san01(shadow_tint_rgb[2]);
    let hr_t = san01(highlight_tint_rgb[0]);
    let hg_t = san01(highlight_tint_rgb[1]);
    let hb_t = san01(highlight_tint_rgb[2]);

    if use_hsl || do_split {
        pixels[..total].par_chunks_mut(4096).for_each(|chunk| {
            for slot in chunk.iter_mut() {
                let px = *slot as u32;
                let a = (px >> 24) & 0xFF;
                if a == 0 {
                    continue;
                }
                let mut r = ((px >> 16) & 0xFF) as f32 * (1.0 / 255.0);
                let mut g = ((px >> 8) & 0xFF) as f32 * (1.0 / 255.0);
                let mut b = (px & 0xFF) as f32 * (1.0 / 255.0);

                if use_hsl {
                    let (hh, sat, lum) = rgb_to_hsl(r, g, b);
                    if sat > 0.02 {
                        let idx = (hh as usize).min(359);
                        let dh = d_hue_lut[idx];
                        let ds = d_sat_lut[idx];
                        let dl = d_lum_lut[idx];
                        if dh.abs() > 1e-4 || ds.abs() > 1e-4 || dl.abs() > 1e-4 {
                            let nh = (hh + dh * 30.0).rem_euclid(360.0);
                            let ns = (sat * (1.0 + ds)).clamp(0.0, 1.0);
                            let nl = (lum + dl * 0.25 * sat).clamp(0.0, 1.0);
                            let rgb = hsl_to_rgb(nh, ns, nl);
                            r = rgb.0;
                            g = rgb.1;
                            b = rgb.2;
                        }
                    }
                }

                if do_split {
                    let lum = 0.2126 * r + 0.7152 * g + 0.0722 * b;
                    if lum < pivot {
                        let wgt = ((pivot - lum) / pivot).clamp(0.0, 1.0) * ss * 0.45;
                        r = r + (sr_t - r) * wgt;
                        g = g + (sg_t - g) * wgt;
                        b = b + (sb_t - b) * wgt;
                    } else {
                        let denom = (1.0 - pivot).max(1e-4);
                        let wgt = ((lum - pivot) / denom).clamp(0.0, 1.0) * ss * 0.45;
                        r = r + (hr_t - r) * wgt;
                        g = g + (hg_t - g) * wgt;
                        b = b + (hb_t - b) * wgt;
                    }
                }

                let ir = (r * 255.0).round().clamp(0.0, 255.0) as u32;
                let ig = (g * 255.0).round().clamp(0.0, 255.0) as u32;
                let ib = (b * 255.0).round().clamp(0.0, 255.0) as u32;
                *slot = ((a << 24) | (ir << 16) | (ig << 8) | ib) as i32;
            }
        });
    }

    if do_clarity {
        let src = pixels[..total].to_vec();
        let src_ref: &[i32] = &src;
        let amt = clarity_safe.clamp(-1.0, 1.0) * 0.85;
        pixels[..total]
            .par_chunks_mut(w)
            .enumerate()
            .for_each(|(y, out_row)| {
                if y == 0 || y + 1 >= h {
                    return;
                }
                let row_m1 = (y - 1) * w;
                let row_0 = y * w;
                let row_p1 = (y + 1) * w;
                for x in 1..(w - 1) {
                    let px = src_ref[row_0 + x] as u32;
                    let a = (px >> 24) & 0xFF;
                    if a == 0 {
                        continue;
                    }
                    let r = ((px >> 16) & 0xFF) as f32;
                    let g = ((px >> 8) & 0xFF) as f32;
                    let b = (px & 0xFF) as f32;
                    let lum = 0.299 * r + 0.587 * g + 0.114 * b;

                    let mut blur_l = 0.0_f32;
                    let mut a_sum = 0.0_f32;
                    for &ri in &[row_m1, row_0, row_p1] {
                        let base = ri + x - 1;
                        for dx in 0..3_usize {
                            let nb = src_ref[base + dx] as u32;
                            let na = ((nb >> 24) & 0xFF) as f32;
                            if na > 0.0 {
                                let nr = ((nb >> 16) & 0xFF) as f32;
                                let ng = ((nb >> 8) & 0xFF) as f32;
                                let nb_c = (nb & 0xFF) as f32;
                                blur_l += (0.299 * nr + 0.587 * ng + 0.114 * nb_c) * na;
                                a_sum += na;
                            }
                        }
                    }
                    let avg_l = if a_sum > 0.0 { blur_l / a_sum } else { lum };
                    let hp = lum - avg_l;
                    let norm_l = lum * (1.0 / 255.0);
                    let midtone_mask = (4.0 * norm_l * (1.0 - norm_l)).clamp(0.0, 1.0);
                    let delta = hp * amt * midtone_mask;
                    let ir = (r + delta).round().clamp(0.0, 255.0) as u32;
                    let ig = (g + delta).round().clamp(0.0, 255.0) as u32;
                    let ib = (b + delta).round().clamp(0.0, 255.0) as u32;
                    out_row[x] = ((a << 24) | (ir << 16) | (ig << 8) | ib) as i32;
                }
            });
    }

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hsl_shift_and_clarity_run_cleanly() {
        let mut px = vec![0xFFCC4422_u32 as i32; 16 * 16];
        px[8 * 16 + 8] = 0xFFFF8844_u32 as i32;
        let orig = px[0];
        let mut h_s = [0.0_f32; 8];
        let mut s_s = [0.0_f32; 8];
        let l_s = [0.0_f32; 8];
        h_s[0] = 1.0;
        s_s[0] = 0.2;
        assert!(apply_live_hsl_split_tone_clarity(
            &mut px,
            16,
            16,
            &h_s,
            &s_s,
            &l_s,
            true,
            &[0.1, 0.2, 0.4],
            &[1.0, 0.8, 0.6],
            0.0,
            0.25,
            0.4,
        ));
        assert_ne!(px[0], orig);
    }
}
