use rayon::prelude::*;

/// High-resolution parallel Shepard/RBF 2D Gradient Mesh rasterizer.
/// Allows rendering crisp 256×256+ meshes in ~1ms during live handle dragging.
pub fn rasterize_mesh_gradient(
    us: &[f32],
    vs: &[f32],
    colors: &[i32],
    bmp_w: usize,
    bmp_h: usize,
    out_pixels: &mut [i32],
) -> bool {
    let n = match bmp_w.checked_mul(bmp_h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    let pt_count = us.len().min(vs.len()).min(colors.len());
    if pt_count == 0 || out_pixels.len() < n {
        return false;
    }

    let mut rs = Vec::with_capacity(pt_count);
    let mut gs = Vec::with_capacity(pt_count);
    let mut bs = Vec::with_capacity(pt_count);
    let mut a_s = Vec::with_capacity(pt_count);
    for &raw in &colors[..pt_count] {
        let px = raw as u32;
        a_s.push(((px >> 24) & 0xFF) as f32);
        rs.push(((px >> 16) & 0xFF) as f32);
        gs.push(((px >> 8) & 0xFF) as f32);
        bs.push((px & 0xFF) as f32);
    }

    let denom_x = (bmp_w.saturating_sub(1)).max(1) as f32;
    let denom_y = (bmp_h.saturating_sub(1)).max(1) as f32;
    let eps = 0.008_f32;

    out_pixels[..n]
        .par_chunks_mut(bmp_w)
        .enumerate()
        .for_each(|(py, row)| {
            let v = py as f32 / denom_y;
            for (px, dst) in row.iter_mut().enumerate() {
                let u = px as f32 / denom_x;
                let mut w_sum = 0.0_f32;
                let mut r_acc = 0.0_f32;
                let mut g_acc = 0.0_f32;
                let mut b_acc = 0.0_f32;
                let mut a_acc = 0.0_f32;
                for i in 0..pt_count {
                    let du = u - us[i];
                    let dv = v - vs[i];
                    let d2 = du * du + dv * dv + eps;
                    let wgt = 1.0 / (d2 * d2);
                    w_sum += wgt;
                    r_acc += rs[i] * wgt;
                    g_acc += gs[i] * wgt;
                    b_acc += bs[i] * wgt;
                    a_acc += a_s[i] * wgt;
                }
                let inv = 1.0 / w_sum.max(1e-6);
                let a = (a_acc * inv).round().clamp(0.0, 255.0) as u32;
                let r = (r_acc * inv).round().clamp(0.0, 255.0) as u32;
                let g = (g_acc * inv).round().clamp(0.0, 255.0) as u32;
                let b = (b_acc * inv).round().clamp(0.0, 255.0) as u32;
                *dst = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
            }
        });

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rasterizes_four_corner_mesh_smoothly() {
        let us = [0.0, 1.0, 0.0, 1.0];
        let vs = [0.0, 0.0, 1.0, 1.0];
        let colors = [
            0xFFFF0000_u32 as i32,
            0xFF00FF00_u32 as i32,
            0xFF0000FF_u32 as i32,
            0xFFFFFFFF_u32 as i32,
        ];
        let mut out = vec![0_i32; 64 * 64];
        assert!(rasterize_mesh_gradient(&us, &vs, &colors, 64, 64, &mut out));
        let top_left = out[0] as u32;
        assert!(((top_left >> 16) & 0xFF) > 220, "top-left should be red");
        let bot_right = out[64 * 64 - 1] as u32;
        assert!(((bot_right >> 16) & 0xFF) > 220 && ((bot_right >> 8) & 0xFF) > 220);
    }
}
