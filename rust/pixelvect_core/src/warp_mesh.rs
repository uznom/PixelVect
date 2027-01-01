//! Stage 4 Parallel Mesh Warp Kernel (Rayon):
//! 1. Closed-form 2D Similarity Moving Least Squares (MLS) Puppet Warp grid solver (`deform_grid_mls_puppet`).
//! 2. Parametric Illustrator Envelope Distort grid solver (`deform_grid_envelope`) for all 12 warp presets.
//! 3. Parallel bilinear quad-mesh bitmap sampler (`resample_mesh_bilinear`).

use rayon::prelude::*;

/// Evaluates a single vertex `(lx, ly)` under closed-form 2D Similarity MLS across control pins.
#[inline]
fn deform_point_mls(
    lx: f32,
    ly: f32,
    px: &[f32],
    py: &[f32],
    qx: &[f32],
    qy: &[f32],
    stiff: &[f32],
    eps: f32,
) -> (f32, f32) {
    let n = px.len();
    let mut sum_w = 0.0_f32;
    let mut p_star_x = 0.0_f32;
    let mut p_star_y = 0.0_f32;
    let mut q_star_x = 0.0_f32;
    let mut q_star_y = 0.0_f32;

    // Stack fast-path for typical <= 32 pins
    let mut weights_stack = [0.0_f32; 32];
    let mut weights_heap: Vec<f32> = Vec::new();
    let weights: &mut [f32] = if n <= 32 {
        &mut weights_stack[..n]
    } else {
        weights_heap.resize(n, 0.0);
        &mut weights_heap
    };

    for i in 0..n {
        let dx = lx - px[i];
        let dy = ly - py[i];
        let dist_sq = dx * dx + dy * dy;
        if dist_sq < 1e-3 {
            return (qx[i], qy[i]);
        }
        let wi = stiff[i] / (dist_sq + eps);
        weights[i] = wi;
        sum_w += wi;
        p_star_x += wi * px[i];
        p_star_y += wi * py[i];
        q_star_x += wi * qx[i];
        q_star_y += wi * qy[i];
    }

    if sum_w <= 1e-8 {
        return (lx, ly);
    }
    p_star_x /= sum_w;
    p_star_y /= sum_w;
    q_star_x /= sum_w;
    q_star_y /= sum_w;

    let mut mu_s = 0.0_f32;
    let mut num_a = 0.0_f32;
    let mut num_b = 0.0_f32;
    for i in 0..n {
        let wi = weights[i];
        let phx = px[i] - p_star_x;
        let phy = py[i] - p_star_y;
        let qhx = qx[i] - q_star_x;
        let qhy = qy[i] - q_star_y;
        mu_s += wi * (phx * phx + phy * phy);
        num_a += wi * (qhx * phx + qhy * phy);
        num_b += wi * (qhy * phx - qhx * phy);
    }

    let vx = lx - p_star_x;
    let vy = ly - p_star_y;
    if mu_s <= 1e-6 {
        return (q_star_x + vx, q_star_y + vy);
    }

    let a = num_a / mu_s;
    let b = num_b / mu_s;
    (q_star_x + (a * vx - b * vy), q_star_y + (b * vx + a * vy))
}

/// Computes a `(cols + 1) * (rows + 1) * 2` flat vertex array for `Canvas.drawBitmapMesh`
/// using parallel 2D Similarity MLS Puppet Warp.
#[allow(clippy::too_many_arguments)]
pub fn deform_grid_mls_puppet(
    w: f32,
    h: f32,
    cols: usize,
    rows: usize,
    pin_origins_xy: &[f32],
    pin_targets_xy: &[f32],
    pin_stiffnesses: &[f32],
    out_verts_xy: &mut [f32],
) -> bool {
    let pin_count = pin_stiffnesses.len();
    let vert_count = (cols + 1).saturating_mul(rows + 1);
    if !w.is_finite()
        || !h.is_finite()
        || w <= 1.0
        || h <= 1.0
        || cols == 0
        || rows == 0
        || pin_count == 0
        || pin_origins_xy.len() < pin_count * 2
        || pin_targets_xy.len() < pin_count * 2
        || out_verts_xy.len() < vert_count * 2
    {
        return false;
    }

    let mut px = Vec::with_capacity(pin_count + 4);
    let mut py = Vec::with_capacity(pin_count + 4);
    let mut qx = Vec::with_capacity(pin_count + 4);
    let mut qy = Vec::with_capacity(pin_count + 4);
    let mut stiff = Vec::with_capacity(pin_count + 4);

    if pin_count == 1 {
        let p0x = pin_origins_xy[0];
        let p0y = pin_origins_xy[1];
        let t0x = pin_targets_xy[0];
        let t0y = pin_targets_xy[1];
        if !p0x.is_finite() || !p0y.is_finite() || !t0x.is_finite() || !t0y.is_finite() {
            return false;
        }
        let s0 = if pin_stiffnesses[0].is_finite() { pin_stiffnesses[0] } else { 1.0 };
        px.push(p0x);
        py.push(p0y);
        qx.push(t0x);
        qy.push(t0y);
        stiff.push(s0.clamp(0.2, 3.0));

        let min_dist = w.min(h) * 0.14;
        for (cx, cy) in [(0.0, 0.0), (w, 0.0), (w, h), (0.0, h)] {
            if ((cx - p0x).hypot(cy - p0y)) > min_dist {
                px.push(cx);
                py.push(cy);
                qx.push(cx);
                qy.push(cy);
                stiff.push(0.35);
            }
        }
    } else {
        for i in 0..pin_count {
            let ox = pin_origins_xy[i * 2];
            let oy = pin_origins_xy[i * 2 + 1];
            let tx = pin_targets_xy[i * 2];
            let ty = pin_targets_xy[i * 2 + 1];
            if !ox.is_finite() || !oy.is_finite() || !tx.is_finite() || !ty.is_finite() {
                continue;
            }
            let si = if pin_stiffnesses[i].is_finite() { pin_stiffnesses[i] } else { 1.0 };
            px.push(ox);
            py.push(oy);
            qx.push(tx);
            qy.push(ty);
            stiff.push(si.clamp(0.2, 3.0));
        }
        if px.is_empty() {
            return false;
        }
    }

    let eps = (w * w + h * h).max(1.0) * 1e-6;
    let row_stride = (cols + 1) * 2;
    let inv_rows = 1.0 / rows as f32;
    let inv_cols = 1.0 / cols as f32;

    out_verts_xy[..vert_count * 2]
        .par_chunks_mut(row_stride)
        .enumerate()
        .for_each(|(r, row_slice)| {
            let ly = (r as f32 * inv_rows) * h;
            for c in 0..=cols {
                let lx = (c as f32 * inv_cols) * w;
                let (ox, oy) = deform_point_mls(lx, ly, &px, &py, &qx, &qy, &stiff, eps);
                row_slice[c * 2] = ox;
                row_slice[c * 2 + 1] = oy;
            }
        });

    true
}

/// Evaluates parametric Illustrator-style Envelope Distort across a `(cols + 1) * (rows + 1)` grid.
/// `warp_type_ord` matches Kotlin `EnvelopeWarpType.ordinal`:
/// 0=NONE, 1=ARC, 2=ARC_LOWER, 3=ARC_UPPER, 4=ARCH, 5=BULGE, 6=SHELL, 7=FLAG, 8=WAVE, 9=FISH, 10=RISE, 11=FISHEYE, 12=SQUEEZE.
#[allow(clippy::too_many_arguments)]
pub fn deform_grid_envelope(
    w: f32,
    h: f32,
    cols: usize,
    rows: usize,
    warp_type_ord: i32,
    bend: f32,
    distort_h: f32,
    distort_v: f32,
    out_verts_xy: &mut [f32],
) -> bool {
    let vert_count = (cols + 1).saturating_mul(rows + 1);
    if !w.is_finite()
        || !h.is_finite()
        || w <= 1.0
        || h <= 1.0
        || cols == 0
        || rows == 0
        || out_verts_xy.len() < vert_count * 2
    {
        return false;
    }

    let b = if bend.is_finite() { bend.clamp(-1.0, 1.0) } else { 0.0 };
    let dh = if distort_h.is_finite() { distort_h.clamp(-1.0, 1.0) } else { 0.0 };
    let dv = if distort_v.is_finite() { distort_v.clamp(-1.0, 1.0) } else { 0.0 };
    let row_stride = (cols + 1) * 2;
    let inv_rows = 1.0 / rows as f32;
    let inv_cols = 1.0 / cols as f32;
    let pi = std::f32::consts::PI;

    out_verts_xy[..vert_count * 2]
        .par_chunks_mut(row_stride)
        .enumerate()
        .for_each(|(r, row_slice)| {
            let y = (r as f32 * inv_rows) * h;
            let base_v = (y / h) * 2.0 - 1.0;
            for c in 0..=cols {
                let x = (c as f32 * inv_cols) * w;
                if warp_type_ord == 0 {
                    row_slice[c * 2] = x;
                    row_slice[c * 2 + 1] = y;
                    continue;
                }
                let base_u = (x / w) * 2.0 - 1.0;
                let v_scale = (1.0 + dh * base_u * 0.45).clamp(0.25, 1.85);
                let u_scale = (1.0 + dv * base_v * 0.45).clamp(0.25, 1.85);
                let u = base_u * u_scale;
                let v = base_v * v_scale;

                let mut out_u = u;
                let mut out_v = v;
                match warp_type_ord {
                    1 => {
                        // ARC
                        if b.abs() > 0.02 {
                            let angle = u * b * 1.15;
                            let radius = 1.5 / b.abs();
                            let sign = if b >= 0.0 { 1.0 } else { -1.0 };
                            let r_local = radius - sign * v * 0.55;
                            out_u = angle.sin() * r_local * sign;
                            out_v = sign * (radius - angle.cos() * r_local);
                        }
                    }
                    2 => {
                        // ARC_LOWER
                        let bottom_w = ((v + 1.0) * 0.5).clamp(0.0, 1.0);
                        out_v = v + b * (1.0 - u * u) * bottom_w * 0.85;
                    }
                    3 => {
                        // ARC_UPPER
                        let top_w = ((1.0 - v) * 0.5).clamp(0.0, 1.0);
                        out_v = v - b * (1.0 - u * u) * top_w * 0.85;
                    }
                    4 => {
                        // ARCH
                        out_v = v - b * (1.0 - u * u) * 0.65;
                    }
                    5 => {
                        // BULGE
                        out_u = u * (1.0 + b * (1.0 - v * v) * 0.30);
                        out_v = v * (1.0 + b * (1.0 - u * u) * 0.55);
                    }
                    6 => {
                        // SHELL
                        out_u = u * (1.0 + b * (1.0 - v) * 0.35);
                        out_v = v - b * (1.0 - u * u) * 0.45;
                    }
                    7 => {
                        // FLAG
                        out_v = v + b * (u * pi).sin() * 0.50;
                    }
                    8 => {
                        // WAVE
                        out_v = v + b * (u * pi * 1.5).sin() * 0.42;
                        out_u = u + b * (v * pi * 0.5).sin() * 0.10;
                    }
                    9 => {
                        // FISH
                        let amp = (u * pi).cos() * 0.5 + 0.5;
                        out_v = v * (1.0 + b * (amp - 0.5) * 1.15);
                    }
                    10 => {
                        // RISE
                        out_v = v - b * u * 0.45;
                    }
                    11 => {
                        // FISHEYE
                        let r_dist = u.hypot(v).min(1.414);
                        let radial_scale = 1.0 + b * (1.0 - r_dist * 0.65).max(0.0) * 0.60;
                        out_u = u * radial_scale;
                        out_v = v * radial_scale;
                    }
                    12 => {
                        // SQUEEZE
                        out_v = v * (1.0 - b * (1.0 - u * u) * 0.45);
                        out_u = u * (1.0 + b * (1.0 - v * v) * 0.25);
                    }
                    _ => {}
                }

                row_slice[c * 2] = (out_u + 1.0) * 0.5 * w;
                row_slice[c * 2 + 1] = (out_v + 1.0) * 0.5 * h;
            }
        });

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn identity_puppet_pins_preserve_mesh() {
        let cols = 8;
        let rows = 8;
        let mut verts = vec![0.0_f32; (cols + 1) * (rows + 1) * 2];
        let origins = [0.0, 0.0, 100.0, 0.0, 100.0, 100.0, 0.0, 100.0];
        let stiff = [1.0, 1.0, 1.0, 1.0];
        assert!(deform_grid_mls_puppet(
            100.0, 100.0, cols, rows, &origins, &origins, &stiff, &mut verts
        ));
        // Center vertex (4,4) should remain at (50, 50)
        let center_idx = (4 * (cols + 1) + 4) * 2;
        assert!((verts[center_idx] - 50.0).abs() < 1e-2);
        assert!((verts[center_idx + 1] - 50.0).abs() < 1e-2);
    }

    #[test]
    fn shifted_center_pin_pulls_mesh_to_target() {
        let cols = 4;
        let rows = 4;
        let mut verts = vec![0.0_f32; (cols + 1) * (rows + 1) * 2];
        let origins = [50.0, 50.0];
        let targets = [65.0, 40.0];
        let stiff = [1.0];
        assert!(deform_grid_mls_puppet(
            100.0, 100.0, cols, rows, &origins, &targets, &stiff, &mut verts
        ));
        let center_idx = (2 * (cols + 1) + 2) * 2;
        assert!((verts[center_idx] - 65.0).abs() < 1e-2);
        assert!((verts[center_idx + 1] - 40.0).abs() < 1e-2);
    }

    #[test]
    fn envelope_arch_lifts_center_vertex() {
        let cols = 4;
        let rows = 4;
        let mut verts = vec![0.0_f32; (cols + 1) * (rows + 1) * 2];
        assert!(deform_grid_envelope(100.0, 100.0, cols, rows, 4, 0.6, 0.0, 0.0, &mut verts));
        let center_idx = (2 * (cols + 1) + 2) * 2;
        assert!(verts[center_idx + 1] < 50.0, "Arch bend > 0 should lift center Y");
    }
}
