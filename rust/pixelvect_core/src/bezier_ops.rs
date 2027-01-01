//! Stage 4 Vector Geometry Kernel:
//! 1. Corner-aware Schneider least-squares cubic Bezier curve fitting (`fit_cubic_beziers_packed`)
//!    producing clean editable `PathShapeNode` tuples (`[x, y, cInX, cInY, cOutX, cOutY, isSmooth]`).
//! 2. Exact polygon outward/inward offsetting (`offset_polygon_flat`) with Miter, Round, and Bevel joins.

use std::f32::consts::PI;

#[derive(Clone, Copy, Debug)]
struct Pt {
    x: f32,
    y: f32,
}

impl Pt {
    #[inline]
    fn add(self, o: Pt) -> Pt {
        Pt {
            x: self.x + o.x,
            y: self.y + o.y,
        }
    }
    #[inline]
    fn sub(self, o: Pt) -> Pt {
        Pt {
            x: self.x - o.x,
            y: self.y - o.y,
        }
    }
    #[inline]
    fn scale(self, s: f32) -> Pt {
        Pt {
            x: self.x * s,
            y: self.y * s,
        }
    }
    #[inline]
    fn dot(self, o: Pt) -> f32 {
        self.x * o.x + self.y * o.y
    }
    #[inline]
    fn len_sq(self) -> f32 {
        self.x * self.x + self.y * self.y
    }
    #[inline]
    fn len(self) -> f32 {
        self.len_sq().sqrt()
    }
    #[inline]
    fn norm(self) -> Pt {
        let l = self.len();
        if l > 1e-6 {
            self.scale(1.0 / l)
        } else {
            Pt { x: 1.0, y: 0.0 }
        }
    }
}

#[derive(Clone, Copy, Debug)]
struct CubicSeg {
    p0: Pt,
    c1: Pt,
    c2: Pt,
    p3: Pt,
}

#[inline]
fn eval_cubic(seg: &CubicSeg, t: f32) -> Pt {
    let u = 1.0 - t;
    let uu = u * u;
    let tt = t * t;
    let b0 = uu * u;
    let b1 = 3.0 * uu * t;
    let b2 = 3.0 * u * tt;
    let b3 = tt * t;
    Pt {
        x: b0 * seg.p0.x + b1 * seg.c1.x + b2 * seg.c2.x + b3 * seg.p3.x,
        y: b0 * seg.p0.y + b1 * seg.c1.y + b2 * seg.c2.y + b3 * seg.p3.y,
    }
}

#[inline]
fn eval_cubic_d1(seg: &CubicSeg, t: f32) -> Pt {
    let u = 1.0 - t;
    let a = seg.c1.sub(seg.p0).scale(3.0 * u * u);
    let b = seg.c2.sub(seg.c1).scale(6.0 * u * t);
    let c = seg.p3.sub(seg.c2).scale(3.0 * t * t);
    a.add(b).add(c)
}

#[inline]
fn eval_cubic_d2(seg: &CubicSeg, t: f32) -> Pt {
    let u = 1.0 - t;
    let a = seg.c2.sub(seg.c1.scale(2.0)).add(seg.p0).scale(6.0 * u);
    let b = seg.p3.sub(seg.c2.scale(2.0)).add(seg.c1).scale(6.0 * t);
    a.add(b)
}

fn chord_length_params(pts: &[Pt]) -> Vec<f32> {
    let n = pts.len();
    let mut u = vec![0.0_f32; n];
    for i in 1..n {
        u[i] = u[i - 1] + pts[i].sub(pts[i - 1]).len();
    }
    let total = u[n - 1];
    if total > 1e-6 {
        for v in &mut u {
            *v /= total;
        }
    } else if n > 1 {
        for (i, v) in u.iter_mut().enumerate() {
            *v = i as f32 / (n - 1) as f32;
        }
    }
    u
}

fn generate_cubic(pts: &[Pt], u: &[f32], t_hat1: Pt, t_hat2: Pt) -> CubicSeg {
    let p0 = pts[0];
    let p3 = pts[pts.len() - 1];
    let mut c00 = 0.0_f32;
    let mut c01 = 0.0_f32;
    let mut c11 = 0.0_f32;
    let mut x0 = 0.0_f32;
    let mut x1 = 0.0_f32;

    for i in 0..pts.len() {
        let t = u[i];
        let om = 1.0 - t;
        let b0 = om * om * om;
        let b1 = 3.0 * om * om * t;
        let b2 = 3.0 * om * t * t;
        let b3 = t * t * t;
        let a1 = t_hat1.scale(b1);
        let a2 = t_hat2.scale(b2);
        c00 += a1.dot(a1);
        c01 += a1.dot(a2);
        c11 += a2.dot(a2);

        let base = p0.scale(b0 + b1).add(p3.scale(b2 + b3));
        let diff = pts[i].sub(base);
        x0 += a1.dot(diff);
        x1 += a2.dot(diff);
    }

    let det_c0_c1 = c00 * c11 - c01 * c01;
    let chord = p3.sub(p0).len();
    let default_alpha = (chord / 3.0).max(1e-4);

    let (mut alpha_l, mut alpha_r) = if det_c0_c1.abs() > 1e-6 {
        let det_c0_x = c00 * x1 - c01 * x0;
        let det_x_c1 = x0 * c11 - x1 * c01;
        (det_x_c1 / det_c0_c1, det_c0_x / det_c0_c1)
    } else {
        (default_alpha, default_alpha)
    };

    let seg_eps = 1e-4 * chord.max(1.0);
    if alpha_l < seg_eps || alpha_r < seg_eps || alpha_l > chord * 2.0 || alpha_r > chord * 2.0 {
        alpha_l = default_alpha;
        alpha_r = default_alpha;
    }

    CubicSeg {
        p0,
        c1: p0.add(t_hat1.scale(alpha_l)),
        c2: p3.add(t_hat2.scale(alpha_r)),
        p3,
    }
}

fn reparameterize(pts: &[Pt], u: &mut [f32], seg: &CubicSeg) {
    for i in 1..pts.len().saturating_sub(1) {
        let t = u[i];
        let q = eval_cubic(seg, t);
        let d1 = eval_cubic_d1(seg, t);
        let d2 = eval_cubic_d2(seg, t);
        let diff = q.sub(pts[i]);
        let num = diff.dot(d1);
        let den = d1.dot(d1) + diff.dot(d2);
        if den.abs() > 1e-6 {
            u[i] = (t - num / den).clamp(0.0, 1.0);
        }
    }
}

fn compute_max_error(pts: &[Pt], u: &[f32], seg: &CubicSeg) -> (f32, usize) {
    let mut max_dist_sq = 0.0_f32;
    let mut split_idx = pts.len() / 2;
    for i in 1..pts.len().saturating_sub(1) {
        let q = eval_cubic(seg, u[i]);
        let d_sq = q.sub(pts[i]).len_sq();
        if d_sq >= max_dist_sq {
            max_dist_sq = d_sq;
            split_idx = i;
        }
    }
    (max_dist_sq, split_idx)
}

fn fit_cubic_recursive(
    pts: &[Pt],
    t_hat1: Pt,
    t_hat2: Pt,
    max_error_sq: f32,
    depth: usize,
    out: &mut Vec<CubicSeg>,
) {
    let n = pts.len();
    if n < 2 {
        return;
    }
    if n == 2 {
        let dist = pts[1].sub(pts[0]).len() / 3.0;
        out.push(CubicSeg {
            p0: pts[0],
            c1: pts[0].add(t_hat1.scale(dist)),
            c2: pts[1].add(t_hat2.scale(dist)),
            p3: pts[1],
        });
        return;
    }

    let mut u = chord_length_params(pts);
    let mut seg = generate_cubic(pts, &u, t_hat1, t_hat2);
    let (mut err_sq, mut split_idx) = compute_max_error(pts, &u, &seg);
    if err_sq <= max_error_sq || depth >= 10 {
        out.push(seg);
        return;
    }

    if err_sq < max_error_sq * 16.0 {
        for _ in 0..3 {
            reparameterize(pts, &mut u, &seg);
            seg = generate_cubic(pts, &u, t_hat1, t_hat2);
            let (e2, s2) = compute_max_error(pts, &u, &seg);
            err_sq = e2;
            split_idx = s2;
            if err_sq <= max_error_sq {
                out.push(seg);
                return;
            }
        }
    }

    let split = split_idx.clamp(1, n - 2);
    let t_center = pts[split + 1].sub(pts[split - 1]).norm();
    fit_cubic_recursive(
        &pts[..=split],
        t_hat1,
        t_center.scale(-1.0),
        max_error_sq,
        depth + 1,
        out,
    );
    fit_cubic_recursive(
        &pts[split..],
        t_center,
        t_hat2,
        max_error_sq,
        depth + 1,
        out,
    );
}

/// Fits corner-aware cubic Bezier curves to an open or closed polyline.
///
/// Input: `pts_xy` as flat `[x0, y0, x1, y1, ...]`.
/// Output: flat `[x, y, ctrlInX, ctrlInY, ctrlOutX, ctrlOutY, isSmooth]` (7 floats per `PathShapeNode`).
pub fn fit_cubic_beziers_packed(pts_xy: &[f32], max_error: f32, closed: bool) -> Vec<f32> {
    let raw_count = pts_xy.len() / 2;
    if raw_count < 2 {
        return Vec::new();
    }

    // Deduplicate near-identical consecutive samples
    let mut pts: Vec<Pt> = Vec::with_capacity(raw_count + 1);
    for i in 0..raw_count {
        let p = Pt {
            x: pts_xy[i * 2],
            y: pts_xy[i * 2 + 1],
        };
        if pts
            .last()
            .map(|prev| p.sub(*prev).len_sq() > 1e-4)
            .unwrap_or(true)
        {
            pts.push(p);
        }
    }
    if closed
        && pts.len() >= 3
        && matches!(pts.last(), Some(last) if last.sub(pts[0]).len_sq() < 1e-4)
    {
        pts.pop();
    }
    let n = pts.len();
    if n < 2 {
        return Vec::new();
    }
    if n == 2 {
        let a = pts[0];
        let b = pts[1];
        return vec![
            a.x, a.y, a.x, a.y, a.x, a.y, 0.0,
            b.x, b.y, b.x, b.y, b.x, b.y, 0.0,
        ];
    }

    let err = if max_error.is_finite() { max_error.clamp(0.15, 32.0) } else { 1.0 };
    let err_sq = err * err;

    // Detect sharp corners (turning angle > ~62 deg, cos < 0.47)
    let corner_cos_thresh = 0.47_f32;
    let mut corner_indices: Vec<usize> = Vec::new();
    if closed {
        for i in 0..n {
            let prev = pts[(i + n - 1) % n];
            let curr = pts[i];
            let next = pts[(i + 1) % n];
            let d1 = curr.sub(prev).norm();
            let d2 = next.sub(curr).norm();
            if d1.dot(d2) < corner_cos_thresh {
                corner_indices.push(i);
            }
        }
    } else {
        corner_indices.push(0);
        for i in 1..(n - 1) {
            let d1 = pts[i].sub(pts[i - 1]).norm();
            let d2 = pts[i + 1].sub(pts[i]).norm();
            if d1.dot(d2) < corner_cos_thresh {
                corner_indices.push(i);
            }
        }
        corner_indices.push(n - 1);
    }

    let mut segments: Vec<CubicSeg> = Vec::new();
    if closed {
        if corner_indices.is_empty() {
            // Split smooth closed loops at evenly spaced anchors (quarters for n >= 8)
            // so zero-chord closed rings fit cleanly as editable quadrant Beziers.
            let splits: Vec<usize> = if n >= 8 {
                vec![0, n / 4, n / 2, (3 * n) / 4]
            } else if n >= 3 {
                vec![0, n / 3, (2 * n) / 3]
            } else {
                vec![0]
            };
            let tangents: Vec<Pt> = splits
                .iter()
                .map(|&s| pts[(s + 1) % n].sub(pts[(s + n - 1) % n]).norm())
                .collect();
            let m = splits.len();
            for k in 0..m {
                let start = splits[k];
                let end = splits[(k + 1) % m];
                let mut sub = Vec::new();
                let mut idx = start;
                loop {
                    sub.push(pts[idx]);
                    if idx == end && sub.len() > 1 {
                        break;
                    }
                    idx = (idx + 1) % n;
                    if sub.len() > n + 1 {
                        break;
                    }
                }
                if sub.len() >= 2 {
                    let t1 = tangents[k];
                    let t2 = tangents[(k + 1) % m].scale(-1.0);
                    fit_cubic_recursive(&sub, t1, t2, err_sq, 0, &mut segments);
                }
            }
        } else {
            let m = corner_indices.len();
            for k in 0..m {
                let start = corner_indices[k];
                let end = corner_indices[(k + 1) % m];
                let mut sub = Vec::new();
                let mut idx = start;
                loop {
                    sub.push(pts[idx]);
                    if idx == end && sub.len() > 1 {
                        break;
                    }
                    idx = (idx + 1) % n;
                    if sub.len() > n + 1 {
                        break;
                    }
                }
                if sub.len() >= 2 {
                    let t1 = sub[1].sub(sub[0]).norm();
                    let t2 = sub[sub.len() - 2].sub(sub[sub.len() - 1]).norm();
                    fit_cubic_recursive(&sub, t1, t2, err_sq, 0, &mut segments);
                }
            }
        }
    } else {
        for win in corner_indices.windows(2) {
            let sub = &pts[win[0]..=win[1]];
            if sub.len() >= 2 {
                let t1 = sub[1].sub(sub[0]).norm();
                let t2 = sub[sub.len() - 2].sub(sub[sub.len() - 1]).norm();
                fit_cubic_recursive(sub, t1, t2, err_sq, 0, &mut segments);
            }
        }
    }

    if segments.is_empty() {
        return Vec::new();
    }

    // Convert cubic segments into PathShapeNode anchor sequence
    let seg_count = segments.len();
    let node_count = if closed { seg_count } else { seg_count + 1 };
    let mut packed = Vec::with_capacity(node_count * 7);

    if closed {
        for i in 0..seg_count {
            let prev_seg = &segments[(i + seg_count - 1) % seg_count];
            let curr_seg = &segments[i];
            let anchor = curr_seg.p0;
            let cin = prev_seg.c2;
            let cout = curr_seg.c1;
            let v_in = anchor.sub(cin).norm();
            let v_out = cout.sub(anchor).norm();
            let is_smooth = if v_in.dot(v_out) > 0.85 { 1.0 } else { 0.0 };
            packed.extend_from_slice(&[anchor.x, anchor.y, cin.x, cin.y, cout.x, cout.y, is_smooth]);
        }
    } else {
        for i in 0..node_count {
            let anchor = if i < seg_count {
                segments[i].p0
            } else {
                segments[seg_count - 1].p3
            };
            let cin = if i > 0 { segments[i - 1].c2 } else { anchor };
            let cout = if i < seg_count { segments[i].c1 } else { anchor };
            let is_smooth = if i > 0 && i < seg_count {
                let v_in = anchor.sub(cin).norm();
                let v_out = cout.sub(anchor).norm();
                if v_in.dot(v_out) > 0.85 { 1.0 } else { 0.0 }
            } else {
                0.0
            };
            packed.extend_from_slice(&[anchor.x, anchor.y, cin.x, cin.y, cout.x, cout.y, is_smooth]);
        }
    }

    packed
}

/// Offsets a closed 2D polygon outward (`offset_px > 0`) or inward (`offset_px < 0`).
/// `join_style`: 0 = Miter, 1 = Round, 2 = Bevel.
pub fn offset_polygon_flat(
    poly_xy: &[f32],
    offset_px: f32,
    join_style: i32,
    miter_limit: f32,
) -> Vec<f32> {
    let n_raw = poly_xy.len() / 2;
    if n_raw < 3 || !offset_px.is_finite() || offset_px.abs() < 1e-4 {
        return poly_xy.to_vec();
    }

    let mut pts: Vec<Pt> = Vec::with_capacity(n_raw);
    for i in 0..n_raw {
        let px = poly_xy[i * 2];
        let py = poly_xy[i * 2 + 1];
        if !px.is_finite() || !py.is_finite() {
            continue;
        }
        let p = Pt { x: px, y: py };
        if pts
            .last()
            .map(|prev| p.sub(*prev).len_sq() > 1e-4)
            .unwrap_or(true)
        {
            pts.push(p);
        }
    }
    if pts.len() >= 3 && matches!(pts.last(), Some(last) if last.sub(pts[0]).len_sq() < 1e-4) {
        pts.pop();
    }
    let n = pts.len();
    if n < 3 {
        return Vec::new();
    }

    let mut signed_area = 0.0_f32;
    for i in 0..n {
        let a = pts[i];
        let b = pts[(i + 1) % n];
        signed_area += a.x * b.y - b.x * a.y;
    }
    let sign = if signed_area >= 0.0 { 1.0_f32 } else { -1.0_f32 };
    let offset_sign = if offset_px >= 0.0 { 1.0_f32 } else { -1.0_f32 };
    let abs_off = offset_px.abs();
    let max_miter = if miter_limit.is_finite() { miter_limit.clamp(1.2, 8.0) } else { 4.0 };

    let mut out: Vec<f32> = Vec::with_capacity(n * 6);
    for i in 0..n {
        let prev = pts[(i + n - 1) % n];
        let curr = pts[i];
        let next = pts[(i + 1) % n];

        let e1 = curr.sub(prev);
        let l1 = e1.len().max(1e-4);
        let n1 = Pt {
            x: (e1.y / l1) * sign,
            y: (-e1.x / l1) * sign,
        };

        let e2 = next.sub(curr);
        let l2 = e2.len().max(1e-4);
        let n2 = Pt {
            x: (e2.y / l2) * sign,
            y: (-e2.x / l2) * sign,
        };

        let cross = n1.x * n2.y - n1.y * n2.x;
        let dot = n1.dot(n2).clamp(-1.0, 1.0);
        let is_outer = (cross * sign * offset_px) > 1e-3 && dot < 0.995;

        if is_outer && join_style == 2 {
            // Bevel
            out.push(curr.x + n1.x * offset_px);
            out.push(curr.y + n1.y * offset_px);
            out.push(curr.x + n2.x * offset_px);
            out.push(curr.y + n2.y * offset_px);
        } else if is_outer && join_style == 1 {
            // Round arc fan
            let a1 = (n1.y * offset_sign).atan2(n1.x * offset_sign);
            let a2 = (n2.y * offset_sign).atan2(n2.x * offset_sign);
            let mut delta = a2 - a1;
            while delta > PI {
                delta -= 2.0 * PI;
            }
            while delta < -PI {
                delta += 2.0 * PI;
            }
            let steps = (delta.abs() / (PI / 8.0)).ceil().clamp(2.0, 10.0) as usize;
            for s in 0..=steps {
                let ang = a1 + delta * (s as f32 / steps as f32);
                out.push(curr.x + ang.cos() * abs_off);
                out.push(curr.y + ang.sin() * abs_off);
            }
        } else {
            // Miter with limit fallback to bevel
            let b = n1.add(n2);
            let b_len = b.len();
            if b_len < 1e-3 {
                out.push(curr.x + n1.x * offset_px);
                out.push(curr.y + n1.y * offset_px);
            } else {
                let bn = b.scale(1.0 / b_len);
                let cos_half = bn.dot(n1).clamp(0.15, 1.0);
                let inv_cos = 1.0 / cos_half;
                if is_outer && inv_cos > max_miter {
                    out.push(curr.x + n1.x * offset_px);
                    out.push(curr.y + n1.y * offset_px);
                    out.push(curr.x + n2.x * offset_px);
                    out.push(curr.y + n2.y * offset_px);
                } else {
                    let scale = inv_cos.min(max_miter);
                    out.push(curr.x + bn.x * offset_px * scale);
                    out.push(curr.y + bn.y * offset_px * scale);
                }
            }
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fits_smooth_circle_with_compact_bezier_nodes() {
        let mut ring = Vec::new();
        let steps = 64;
        for i in 0..steps {
            let a = (i as f32 / steps as f32) * 2.0 * PI;
            ring.push(100.0 + 50.0 * a.cos());
            ring.push(100.0 + 50.0 * a.sin());
        }
        let packed = fit_cubic_beziers_packed(&ring, 1.2, true);
        let node_count = packed.len() / 7;
        assert!(node_count >= 3 && node_count <= 20, "Unexpected node count: {node_count}");
    }

    #[test]
    fn preserves_sharp_square_corners() {
        let square = vec![
            0.0, 0.0, 50.0, 0.0, 100.0, 0.0,
            100.0, 50.0, 100.0, 100.0,
            50.0, 100.0, 0.0, 100.0, 0.0, 50.0,
        ];
        let packed = fit_cubic_beziers_packed(&square, 0.8, true);
        assert_eq!(packed.len() / 7, 4);
    }

    #[test]
    fn offsets_square_outward_and_inward() {
        let sq = vec![0.0, 0.0, 100.0, 0.0, 100.0, 100.0, 0.0, 100.0];
        let expanded = offset_polygon_flat(&sq, 10.0, 0, 4.0);
        assert_eq!(expanded.len(), 8);
        assert!((expanded[0] - (-10.0)).abs() < 1e-2);
        assert!((expanded[1] - (-10.0)).abs() < 1e-2);

        let rounded = offset_polygon_flat(&sq, 10.0, 1, 4.0);
        assert!(rounded.len() > 8);
    }
}
