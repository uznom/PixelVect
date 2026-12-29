use std::cmp::Ordering;

/// Self-contained 2D exact polygon boolean engine (Union, Subtract, Intersect, Exclude)
/// for flattened closed polygon contours using segment splitting, exact collinear boundary
/// tie-breaking, midpoint classification, and directed boundary contour chaining.
///
/// Operation codes:
/// - `0` = UNION (A ∪ B)
/// - `1` = SUBTRACT (A \ B)
/// - `2` = INTERSECT (A ∩ B)
/// - `3` = EXCLUDE (A ⊕ B)

#[derive(Clone, Copy, Debug)]
struct Pt {
    x: f64,
    y: f64,
}

#[derive(Clone, Copy, Debug)]
struct Seg {
    a: Pt,
    b: Pt,
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum EdgePos {
    Inside,
    Outside,
    SharedSameDir,
    SharedOppDir,
}

const EPS: f64 = 1e-6;

fn signed_area(poly: &[Pt]) -> f64 {
    if poly.len() < 3 {
        return 0.0;
    }
    let mut sum = 0.0;
    for i in 0..poly.len() {
        let p = poly[i];
        let q = poly[(i + 1) % poly.len()];
        sum += p.x * q.y - q.x * p.y;
    }
    0.5 * sum
}

fn ensure_ccw(mut poly: Vec<Pt>) -> Vec<Pt> {
    if signed_area(&poly) < 0.0 {
        poly.reverse();
    }
    poly
}

fn parse_flat_poly(flat: &[f32]) -> Vec<Pt> {
    let mut pts: Vec<Pt> = Vec::with_capacity(flat.len() / 2);
    let mut i = 0;
    while i + 1 < flat.len() {
        let p = Pt {
            x: flat[i] as f64,
            y: flat[i + 1] as f64,
        };
        if let Some(prev) = pts.last() {
            if (prev.x - p.x).hypot(prev.y - p.y) > EPS {
                pts.push(p);
            }
        } else {
            pts.push(p);
        }
        i += 2;
    }
    if pts.len() >= 2 {
        if let (Some(&first), Some(&last)) = (pts.first(), pts.last()) {
            if (first.x - last.x).hypot(first.y - last.y) <= EPS {
                pts.pop();
            }
        }
    }
    ensure_ccw(pts)
}

fn point_in_poly(p: Pt, poly: &[Pt]) -> bool {
    let mut inside = false;
    let n = poly.len();
    if n < 3 {
        return false;
    }
    let mut j = n - 1;
    for i in 0..n {
        let pi = poly[i];
        let pj = poly[j];
        let cond = (pi.y > p.y) != (pj.y > p.y);
        if cond {
            let x_inter = (pj.x - pi.x) * (p.y - pi.y) / (pj.y - pi.y) + pi.x;
            if p.x < x_inter {
                inside = !inside;
            }
        }
        j = i;
    }
    inside
}

fn classify_segment_against_poly(seg: Seg, other: &[Pt]) -> EdgePos {
    let mid = Pt {
        x: 0.5 * (seg.a.x + seg.b.x),
        y: 0.5 * (seg.a.y + seg.b.y),
    };
    let sdx = seg.b.x - seg.a.x;
    let sdy = seg.b.y - seg.a.y;
    let slen = sdx.hypot(sdy).max(1e-9);

    let n = other.len();
    for i in 0..n {
        let c = other[i];
        let d = other[(i + 1) % n];
        let edx = d.x - c.x;
        let edy = d.y - c.y;
        let elen = edx.hypot(edy).max(1e-9);

        // Distance from midpoint to infinite line of edge (c, d)
        let cross = ((mid.x - c.x) * edy - (mid.y - c.y) * edx).abs() / elen;
        if cross < 1e-3 {
            // Check projection lies within edge segment [0, elen]
            let proj = ((mid.x - c.x) * edx + (mid.y - c.y) * edy) / elen;
            if proj >= -1e-3 && proj <= elen + 1e-3 {
                // Check parallel direction
                let dot = (sdx * edx + sdy * edy) / (slen * elen);
                if dot.abs() > 0.999 {
                    return if dot > 0.0 {
                        EdgePos::SharedSameDir
                    } else {
                        EdgePos::SharedOppDir
                    };
                }
            }
        }
    }

    if point_in_poly(mid, other) {
        EdgePos::Inside
    } else {
        EdgePos::Outside
    }
}

fn seg_intersection_t(a: Pt, b: Pt, c: Pt, d: Pt) -> Option<f64> {
    let r_x = b.x - a.x;
    let r_y = b.y - a.y;
    let s_x = d.x - c.x;
    let s_y = d.y - c.y;
    let denom = r_x * s_y - r_y * s_x;
    if denom.abs() < 1e-10 {
        return None;
    }
    let qp_x = c.x - a.x;
    let qp_y = c.y - a.y;
    let t = (qp_x * s_y - qp_y * s_x) / denom;
    let u = (qp_x * r_y - qp_y * r_x) / denom;
    if t > EPS && t < 1.0 - EPS && u >= -EPS && u <= 1.0 + EPS {
        Some(t)
    } else {
        None
    }
}

fn project_vertex_onto_seg_t(a: Pt, b: Pt, p: Pt) -> Option<f64> {
    let dx = b.x - a.x;
    let dy = b.y - a.y;
    let len_sq = dx * dx + dy * dy;
    if len_sq < 1e-10 {
        return None;
    }
    let len = len_sq.sqrt();
    let cross = ((p.x - a.x) * dy - (p.y - a.y) * dx).abs() / len;
    if cross > 1e-3 {
        return None;
    }
    let t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / len_sq;
    if t > EPS && t < 1.0 - EPS {
        Some(t)
    } else {
        None
    }
}

fn split_polygon_against(subject: &[Pt], clip: &[Pt]) -> Vec<Seg> {
    let mut out = Vec::new();
    let ns = subject.len();
    let nc = clip.len();
    for i in 0..ns {
        let a = subject[i];
        let b = subject[(i + 1) % ns];
        let mut ts = vec![0.0_f64, 1.0_f64];
        for j in 0..nc {
            let c = clip[j];
            let d = clip[(j + 1) % nc];
            if let Some(t) = seg_intersection_t(a, b, c, d) {
                ts.push(t);
            }
            if let Some(t) = project_vertex_onto_seg_t(a, b, c) {
                ts.push(t);
            }
        }
        ts.sort_by(|x, y| x.partial_cmp(y).unwrap_or(Ordering::Equal));
        let mut dedup: Vec<f64> = Vec::with_capacity(ts.len());
        for t in ts {
            if dedup.last().map(|&prev| (t - prev).abs() > 1e-5).unwrap_or(true) {
                dedup.push(t);
            }
        }
        for w in dedup.windows(2) {
            let t0 = w[0];
            let t1 = w[1];
            let p0 = Pt {
                x: a.x + (b.x - a.x) * t0,
                y: a.y + (b.y - a.y) * t0,
            };
            let p1 = Pt {
                x: a.x + (b.x - a.x) * t1,
                y: a.y + (b.y - a.y) * t1,
            };
            if (p1.x - p0.x).hypot(p1.y - p0.y) > 1e-4 {
                out.push(Seg { a: p0, b: p1 });
            }
        }
    }
    out
}

fn chain_directed_segments(segs: Vec<Seg>) -> Vec<Vec<Pt>> {
    let mut used = vec![false; segs.len()];
    let mut loops = Vec::new();
    let snap_eps = 1e-2;

    for start in 0..segs.len() {
        if used[start] {
            continue;
        }
        used[start] = true;
        let mut chain = vec![segs[start].a, segs[start].b];
        let origin = segs[start].a;
        let mut cur = segs[start].b;

        for _ in 0..segs.len() {
            if (cur.x - origin.x).hypot(cur.y - origin.y) <= snap_eps {
                break;
            }
            let mut best_idx = None;
            let mut best_dist = snap_eps;
            for (j, s) in segs.iter().enumerate() {
                if used[j] {
                    continue;
                }
                let d = (s.a.x - cur.x).hypot(s.a.y - cur.y);
                if d < best_dist {
                    best_dist = d;
                    best_idx = Some(j);
                }
            }
            if let Some(j) = best_idx {
                used[j] = true;
                cur = segs[j].b;
                chain.push(cur);
            } else {
                break;
            }
        }

        if chain.len() >= 3 {
            if let (Some(&first), Some(&last)) = (chain.first(), chain.last()) {
                if (first.x - last.x).hypot(first.y - last.y) <= snap_eps {
                    chain.pop();
                }
            }
            if chain.len() >= 3 {
                loops.push(chain);
            }
        }
    }
    loops
}

/// Evaluates a 2D boolean operation on two closed polygons `poly_a_flat` and `poly_b_flat`
/// (`[x0, y0, x1, y1, ...]`) and packs resulting contours as:
/// `[contourCount, len0, x0, y0, ..., len1, x0, y0, ...]`.
pub fn boolean_polygon_op(poly_a_flat: &[f32], poly_b_flat: &[f32], op_code: i32) -> Vec<f32> {
    let a = parse_flat_poly(poly_a_flat);
    let b = parse_flat_poly(poly_b_flat);
    if a.len() < 3 || b.len() < 3 {
        return Vec::new();
    }

    let segs_a = split_polygon_against(&a, &b);
    let segs_b = split_polygon_against(&b, &a);

    let mut kept: Vec<Seg> = Vec::with_capacity(segs_a.len() + segs_b.len());

    // Classify A's sub-segments against B
    for s in segs_a {
        let pos = classify_segment_against_poly(s, &b);
        match (op_code, pos) {
            // UNION
            (0, EdgePos::Outside) | (0, EdgePos::SharedSameDir) => kept.push(s),
            // SUBTRACT (A \ B)
            (1, EdgePos::Outside) | (1, EdgePos::SharedOppDir) => kept.push(s),
            // INTERSECT
            (2, EdgePos::Inside) | (2, EdgePos::SharedSameDir) => kept.push(s),
            // EXCLUDE (XOR)
            (3, EdgePos::Outside) | (3, EdgePos::SharedOppDir) => kept.push(s),
            (3, EdgePos::Inside) => kept.push(Seg { a: s.b, b: s.a }),
            _ => {}
        }
    }

    // Classify B's sub-segments against A
    for s in segs_b {
        let pos = classify_segment_against_poly(s, &a);
        match (op_code, pos) {
            // UNION
            (0, EdgePos::Outside) => kept.push(s),
            // SUBTRACT (A \ B): B's interior edge forms the cut boundary reversed
            (1, EdgePos::Inside) => kept.push(Seg { a: s.b, b: s.a }),
            // INTERSECT
            (2, EdgePos::Inside) => kept.push(s),
            // EXCLUDE (XOR)
            (3, EdgePos::Outside) | (3, EdgePos::SharedOppDir) => kept.push(s),
            (3, EdgePos::Inside) => kept.push(Seg { a: s.b, b: s.a }),
            _ => {}
        }
    }

    let contours = chain_directed_segments(kept);
    if contours.is_empty() {
        return Vec::new();
    }

    let total_floats = 1 + contours.iter().map(|c| 1 + c.len() * 2).sum::<usize>();
    let mut packed = Vec::with_capacity(total_floats);
    packed.push(contours.len() as f32);
    for contour in contours {
        packed.push(contour.len() as f32);
        for p in contour {
            packed.push(p.x as f32);
            packed.push(p.y as f32);
        }
    }
    packed
}

#[cfg(test)]
mod tests {
    use super::*;

    fn rect(x0: f32, y0: f32, x1: f32, y1: f32) -> Vec<f32> {
        vec![x0, y0, x1, y0, x1, y1, x0, y1]
    }

    fn total_area(packed: &[f32]) -> f64 {
        if packed.is_empty() {
            return 0.0;
        }
        let count = packed[0] as usize;
        let mut idx = 1;
        let mut area = 0.0;
        for _ in 0..count {
            let n = packed[idx] as usize;
            idx += 1;
            let mut pts = Vec::with_capacity(n);
            for _ in 0..n {
                pts.push(Pt {
                    x: packed[idx] as f64,
                    y: packed[idx + 1] as f64,
                });
                idx += 2;
            }
            area += signed_area(&pts).abs();
        }
        area
    }

    #[test]
    fn boolean_ops_compute_exact_areas_for_overlapping_squares() {
        // Two 100x100 squares overlapping by 50x100 (overlap area = 5000)
        let a = rect(0.0, 0.0, 100.0, 100.0);
        let b = rect(50.0, 0.0, 150.0, 100.0);

        let union = boolean_polygon_op(&a, &b, 0);
        let sub = boolean_polygon_op(&a, &b, 1);
        let inter = boolean_polygon_op(&a, &b, 2);
        let xor = boolean_polygon_op(&a, &b, 3);

        assert!((total_area(&union) - 15000.0).abs() < 2.0, "union area mismatch");
        assert!((total_area(&sub) - 5000.0).abs() < 2.0, "subtract area mismatch");
        assert!((total_area(&inter) - 5000.0).abs() < 2.0, "intersect area mismatch");
        assert!((total_area(&xor) - 10000.0).abs() < 2.0, "xor area mismatch");
    }
}
