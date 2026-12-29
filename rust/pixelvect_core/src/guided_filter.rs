use rayon::prelude::*;

/// O(W*H) integral-image Box Mean filter using a reusable SAT buffer.
fn box_mean_integral_into(
    src: &[f32],
    w: usize,
    h: usize,
    radius: usize,
    sat: &mut [f64],
    out: &mut [f32],
) {
    let stride = w + 1;
    sat[..stride].fill(0.0);
    for y in 0..h {
        let mut row_sum = 0.0_f64;
        let src_row = y * w;
        let prev_sat = y * stride;
        let cur_sat = (y + 1) * stride;
        sat[cur_sat] = 0.0;
        for x in 0..w {
            row_sum += src[src_row + x] as f64;
            sat[cur_sat + x + 1] = sat[prev_sat + x + 1] + row_sum;
        }
    }

    let sat_ref: &[f64] = sat;
    out.par_chunks_mut(w).enumerate().for_each(|(y, out_row)| {
        let y0 = y.saturating_sub(radius);
        let y1 = (y + radius).min(h - 1);
        let r0 = y0 * stride;
        let r1 = (y1 + 1) * stride;
        let dy = (y1 - y0 + 1) as f64;
        for x in 0..w {
            let x0 = x.saturating_sub(radius);
            let x1 = (x + radius).min(w - 1);
            let sum = sat_ref[r1 + x1 + 1] - sat_ref[r0 + x1 + 1] - sat_ref[r1 + x0]
                + sat_ref[r0 + x0];
            let area = ((x1 - x0 + 1) as f64) * dy;
            out_row[x] = (sum / area) as f32;
        }
    });
}

/// Fast O(W*H) Edge-Aware Guided Image Filter (He et al.) for alpha matting.
pub fn guided_filter_alpha(
    guide_i: &[f32],
    src_p: &[f32],
    w: usize,
    h: usize,
    radius: usize,
    eps: f32,
    out_alpha: &mut [f32],
) -> bool {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if guide_i.len() < n || src_p.len() < n || out_alpha.len() < n {
        return false;
    }

    let mut sat = vec![0.0_f64; (w + 1) * (h + 1)];
    let mut mean_i = vec![0.0_f32; n];
    let mut mean_p = vec![0.0_f32; n];
    let mut tmp_a = vec![0.0_f32; n];
    let mut tmp_b = vec![0.0_f32; n];
    let mut corr_i = vec![0.0_f32; n];
    let mut corr_ip = vec![0.0_f32; n];

    box_mean_integral_into(&guide_i[..n], w, h, radius, &mut sat, &mut mean_i);
    box_mean_integral_into(&src_p[..n], w, h, radius, &mut sat, &mut mean_p);

    tmp_a
        .par_iter_mut()
        .zip(tmp_b.par_iter_mut())
        .enumerate()
        .for_each(|(i, (ii, ip))| {
            let gi = guide_i[i];
            *ii = gi * gi;
            *ip = gi * src_p[i];
        });

    box_mean_integral_into(&tmp_a, w, h, radius, &mut sat, &mut corr_i);
    box_mean_integral_into(&tmp_b, w, h, radius, &mut sat, &mut corr_ip);

    let safe_eps = eps.max(1e-6);
    tmp_a
        .par_iter_mut()
        .zip(tmp_b.par_iter_mut())
        .enumerate()
        .for_each(|(i, (a, b))| {
            let mi = mean_i[i];
            let mp = mean_p[i];
            let var_i = (corr_i[i] - mi * mi).max(0.0);
            let cov_ip = corr_ip[i] - mi * mp;
            let ai = cov_ip / (var_i + safe_eps);
            *a = ai;
            *b = mp - ai * mi;
        });

    // Reuse corr_i / corr_ip for mean_a / mean_b
    box_mean_integral_into(&tmp_a, w, h, radius, &mut sat, &mut corr_i);
    box_mean_integral_into(&tmp_b, w, h, radius, &mut sat, &mut corr_ip);

    out_alpha[..n]
        .par_iter_mut()
        .enumerate()
        .for_each(|(i, dst)| {
            *dst = (corr_i[i] * guide_i[i] + corr_ip[i]).clamp(0.0, 1.0);
        });

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn guided_filter_preserves_sharp_step_edge() {
        let w = 32;
        let h = 32;
        let mut guide = vec![0.0_f32; w * h];
        let mut mask = vec![0.0_f32; w * h];
        for y in 0..h {
            for x in 0..w {
                let v = if x >= 16 { 1.0 } else { 0.0 };
                guide[y * w + x] = v;
                mask[y * w + x] = v;
            }
        }
        let mut out = vec![0.0_f32; w * h];
        assert!(guided_filter_alpha(&guide, &mask, w, h, 3, 0.0025, &mut out));
        let left = out[16 * w + 14];
        let right = out[16 * w + 17];
        assert!(left < 0.1, "left edge bled: {left}");
        assert!(right > 0.9, "right edge bled: {right}");
    }
}
