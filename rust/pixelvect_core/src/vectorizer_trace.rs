use crate::simd_lut::{fast_linear_to_srgb_u8, fast_srgb_to_linear};
use rayon::prelude::*;
use std::collections::HashMap;

/// Parallel 3x3 majority speckle denoising on integer palette label maps.
pub fn denoise_labels_majority(labels: &mut [i32], w: usize, h: usize) {
    let total = match w.checked_mul(h) {
        Some(v) if w >= 3 && h >= 3 && labels.len() >= v => v,
        _ => return,
    };
    let copy = labels[..total].to_vec();
    let copy_ref: &[i32] = &copy;

    labels[..total]
        .par_chunks_mut(w)
        .enumerate()
        .for_each(|(y, out_row)| {
            if y == 0 || y + 1 >= h {
                return;
            }
            let row_m1 = (y - 1) * w;
            let row_0 = y * w;
            let row_p1 = (y + 1) * w;
            let mut freq = [0_u8; 64];

            for x in 1..(w - 1) {
                let center = copy_ref[row_0 + x];
                if center < 0 {
                    continue;
                }
                let nbs = [
                    copy_ref[row_m1 + x - 1],
                    copy_ref[row_m1 + x],
                    copy_ref[row_m1 + x + 1],
                    copy_ref[row_0 + x - 1],
                    center,
                    copy_ref[row_0 + x + 1],
                    copy_ref[row_p1 + x - 1],
                    copy_ref[row_p1 + x],
                    copy_ref[row_p1 + x + 1],
                ];
                let mut same_count = 0_u8;
                let mut best_label = center;
                let mut best_count = 0_u8;
                for &nl in &nbs {
                    if nl == center {
                        same_count += 1;
                    }
                    if nl >= 0 && (nl as usize) < freq.len() {
                        let u = nl as usize;
                        freq[u] += 1;
                        if freq[u] > best_count {
                            best_count = freq[u];
                            best_label = nl;
                        }
                    }
                }
                for &nl in &nbs {
                    if nl >= 0 && (nl as usize) < freq.len() {
                        freq[nl as usize] = 0;
                    }
                }
                if same_count <= 2 && best_count >= 5 {
                    out_row[x] = best_label;
                }
            }
        });
}

#[derive(Clone, Copy)]
struct Pt {
    x: f32,
    y: f32,
}

#[inline]
fn pack_vertex(x: usize, y: usize) -> u64 {
    ((x as u64) << 32) | (y as u64)
}

#[inline]
fn unpack_vertex(k: u64) -> (usize, usize) {
    ((k >> 32) as usize, (k & 0xFFFF_FFFF) as usize)
}

fn trace_directed_boundary_loops(
    comp_pixels: &[usize],
    comp_mask: &[bool],
    w: usize,
    h: usize,
) -> Vec<Vec<Pt>> {
    // Directed boundary edges around component pixels (CCW outer loops, CW inner holes)
    let mut adj: HashMap<u64, Vec<u64>> = HashMap::with_capacity(comp_pixels.len() * 2);

    let mut add_edge = |x0: usize, y0: usize, x1: usize, y1: usize| {
        adj.entry(pack_vertex(x0, y0))
            .or_default()
            .push(pack_vertex(x1, y1));
    };

    for &idx in comp_pixels {
        let y = idx / w;
        let x = idx - y * w;
        if y == 0 || !comp_mask[idx - w] {
            add_edge(x, y, x + 1, y);
        }
        if x + 1 == w || !comp_mask[idx + 1] {
            add_edge(x + 1, y, x + 1, y + 1);
        }
        if y + 1 == h || !comp_mask[idx + w] {
            add_edge(x + 1, y + 1, x, y + 1);
        }
        if x == 0 || !comp_mask[idx - 1] {
            add_edge(x, y + 1, x, y);
        }
    }

    let mut loops = Vec::new();
    let start_keys: Vec<u64> = adj.keys().copied().collect();
    for start in start_keys {
        loop {
            let next_opt = adj.get_mut(&start).and_then(|v| v.pop());
            let Some(mut cur) = next_opt else {
                break;
            };
            let (sx, sy) = unpack_vertex(start);
            let mut poly = Vec::with_capacity(32);
            poly.push(Pt {
                x: sx as f32,
                y: sy as f32,
            });
            let mut prev = start;
            let mut guard = 0_usize;
            while cur != start && guard < 200_000 {
                guard += 1;
                let (cx, cy) = unpack_vertex(cur);
                poly.push(Pt {
                    x: cx as f32,
                    y: cy as f32,
                });
                let next_v = if let Some(cands) = adj.get_mut(&cur) {
                    if cands.is_empty() {
                        break;
                    } else if cands.len() == 1 {
                        match cands.pop() {
                            Some(v) => v,
                            None => break,
                        }
                    } else {
                        // Prefer right-most turn to keep saddle-point loops non-self-intersecting
                        let (px, py) = unpack_vertex(prev);
                        let dir_x = cx as isize - px as isize;
                        let dir_y = cy as isize - py as isize;
                        let mut best_i = 0_usize;
                        let mut best_score = isize::MIN;
                        for (i, &cand) in cands.iter().enumerate() {
                            let (nx, ny) = unpack_vertex(cand);
                            let ndx = nx as isize - cx as isize;
                            let ndy = ny as isize - cy as isize;
                            let cross = dir_x * ndy - dir_y * ndx;
                            let dot = dir_x * ndx + dir_y * ndy;
                            let score = if cross > 0 {
                                3
                            } else if dot > 0 {
                                2
                            } else if cross < 0 {
                                1
                            } else {
                                0
                            };
                            if score > best_score {
                                best_score = score;
                                best_i = i;
                            }
                        }
                        cands.swap_remove(best_i)
                    }
                } else {
                    break;
                };
                prev = cur;
                cur = next_v;
            }
            if poly.len() >= 3 {
                loops.push(poly);
            }
        }
    }

    loops
}

fn remove_collinear_grid_points(pts: &[Pt]) -> Vec<Pt> {
    let n = pts.len();
    if n < 3 {
        return pts.to_vec();
    }
    let mut out = Vec::with_capacity(n);
    for i in 0..n {
        let prev = pts[(i + n - 1) % n];
        let cur = pts[i];
        let next = pts[(i + 1) % n];
        let cross = (cur.x - prev.x) * (next.y - cur.y) - (cur.y - prev.y) * (next.x - cur.x);
        if cross.abs() > 1e-4 {
            out.push(cur);
        }
    }
    if out.len() >= 3 {
        out
    } else {
        pts.to_vec()
    }
}

fn point_line_dist_sq(p: Pt, a: Pt, b: Pt) -> f32 {
    let dx = b.x - a.x;
    let dy = b.y - a.y;
    let len_sq = dx * dx + dy * dy;
    if len_sq <= 1e-8 {
        let ex = p.x - a.x;
        let ey = p.y - a.y;
        return ex * ex + ey * ey;
    }
    let t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len_sq).clamp(0.0, 1.0);
    let px = a.x + t * dx;
    let py = a.y + t * dy;
    let ex = p.x - px;
    let ey = p.y - py;
    ex * ex + ey * ey
}

fn rdp_open(pts: &[Pt], eps_sq: f32, out: &mut Vec<Pt>) {
    if pts.len() <= 2 {
        out.extend_from_slice(pts);
        return;
    }
    let first = pts[0];
    let last = pts[pts.len() - 1];
    let mut max_d = -1.0_f32;
    let mut max_i = 0_usize;
    for (i, &p) in pts.iter().enumerate().take(pts.len() - 1).skip(1) {
        let d = point_line_dist_sq(p, first, last);
        if d > max_d {
            max_d = d;
            max_i = i;
        }
    }
    if max_d > eps_sq {
        let mut left = Vec::new();
        let mut right = Vec::new();
        rdp_open(&pts[..=max_i], eps_sq, &mut left);
        rdp_open(&pts[max_i..], eps_sq, &mut right);
        out.extend_from_slice(&left[..left.len().saturating_sub(1)]);
        out.extend_from_slice(&right);
    } else {
        out.push(first);
        out.push(last);
    }
}

fn rdp_simplify_closed(pts: &[Pt], epsilon: f32) -> Vec<Pt> {
    if pts.len() <= 4 || epsilon <= 0.01 {
        return pts.to_vec();
    }
    let n = pts.len();
    let p0 = pts[0];
    let mut far_i = n / 2;
    let mut far_d = -1.0_f32;
    for (i, &p) in pts.iter().enumerate().skip(1) {
        let dx = p.x - p0.x;
        let dy = p.y - p0.y;
        let d = dx * dx + dy * dy;
        if d > far_d {
            far_d = d;
            far_i = i;
        }
    }
    let eps_sq = epsilon * epsilon;
    let mut half1 = Vec::with_capacity(far_i + 1);
    half1.extend_from_slice(&pts[..=far_i]);
    let mut half2 = Vec::with_capacity(n - far_i + 1);
    half2.extend_from_slice(&pts[far_i..]);
    half2.push(p0);

    let mut s1 = Vec::new();
    let mut s2 = Vec::new();
    rdp_open(&half1, eps_sq, &mut s1);
    rdp_open(&half2, eps_sq, &mut s2);

    let mut merged = Vec::with_capacity(s1.len() + s2.len());
    merged.extend_from_slice(&s1[..s1.len().saturating_sub(1)]);
    merged.extend_from_slice(&s2[..s2.len().saturating_sub(1)]);
    if merged.len() >= 3 {
        merged
    } else {
        pts.to_vec()
    }
}

struct RawComp {
    label: i32,
    area: usize,
    raw_loops: Vec<Vec<Pt>>,
}

struct Comp {
    label: i32,
    area: usize,
    loops: Vec<Vec<Pt>>,
}

/// Fast 4-connected BFS + directed boundary extraction using a primitive `Vec<usize>` queue.
fn extract_raw_components(
    labels: &[i32],
    w: usize,
    h: usize,
    min_area: usize,
) -> Vec<RawComp> {
    let n = w * h;
    let mut visited = vec![false; n];
    let mut comp_mask = vec![false; n];
    let mut comp_pixels: Vec<usize> = Vec::with_capacity(1024);
    let mut queue: Vec<usize> = Vec::with_capacity(1024);
    let mut raw_comps: Vec<RawComp> = Vec::new();

    for start in 0..n {
        let lbl = labels[start];
        if lbl < 0 || visited[start] {
            continue;
        }
        comp_pixels.clear();
        queue.clear();
        visited[start] = true;
        queue.push(start);
        let mut head = 0_usize;

        while head < queue.len() {
            let cur = queue[head];
            head += 1;
            comp_pixels.push(cur);
            comp_mask[cur] = true;
            let cy = cur / w;
            let cx = cur - cy * w;

            if cx > 0 {
                let nb = cur - 1;
                if !visited[nb] && labels[nb] == lbl {
                    visited[nb] = true;
                    queue.push(nb);
                }
            }
            if cx + 1 < w {
                let nb = cur + 1;
                if !visited[nb] && labels[nb] == lbl {
                    visited[nb] = true;
                    queue.push(nb);
                }
            }
            if cy > 0 {
                let nb = cur - w;
                if !visited[nb] && labels[nb] == lbl {
                    visited[nb] = true;
                    queue.push(nb);
                }
            }
            if cy + 1 < h {
                let nb = cur + w;
                if !visited[nb] && labels[nb] == lbl {
                    visited[nb] = true;
                    queue.push(nb);
                }
            }
        }

        if comp_pixels.len() >= min_area {
            let raw_loops = trace_directed_boundary_loops(&comp_pixels, &comp_mask, w, h);
            if !raw_loops.is_empty() {
                raw_comps.push(RawComp {
                    label: lbl,
                    area: comp_pixels.len(),
                    raw_loops,
                });
            }
        }

        for &p in &comp_pixels {
            comp_mask[p] = false;
        }
    }

    raw_comps
}

fn pack_components(mut components: Vec<Comp>, max_components: usize) -> Vec<f32> {
    components.sort_by(|a, b| b.area.cmp(&a.area));
    if components.len() > max_components {
        components.truncate(max_components);
    }
    if components.is_empty() {
        return Vec::new();
    }

    let mut out = Vec::with_capacity(1 + components.len() * 24);
    out.push(components.len() as f32);
    for comp in components {
        out.push(comp.label as f32);
        out.push(comp.area as f32);
        out.push(comp.loops.len() as f32);
        for lp in comp.loops {
            out.push(lp.len() as f32);
            for pt in lp {
                out.push(pt.x);
                out.push(pt.y);
            }
        }
    }
    out
}

/// Full 4-connected component labeling + directed grid boundary tracing (outer + holes)
/// + parallel collinear pruning + RDP simplification + painter's-order area sort.
///
/// Output packed layout:
/// `[compCount, (labelIdx, pixelArea, loopCount, (ptCount, x0, y0, ...)* )*]`
pub fn trace_color_contours_packed(
    labels_in: &[i32],
    w: usize,
    h: usize,
    denoise: bool,
    min_component_pixels: usize,
    rdp_epsilon: f32,
    max_components: usize,
) -> Vec<f32> {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 => v,
        _ => return Vec::new(),
    };
    if labels_in.len() < n {
        return Vec::new();
    }

    let mut labels = labels_in[..n].to_vec();
    if denoise {
        denoise_labels_majority(&mut labels, w, h);
    }

    let raw_comps = extract_raw_components(&labels, w, h, min_component_pixels.max(1));
    let safe_eps = if rdp_epsilon.is_finite() { rdp_epsilon.max(0.0) } else { 0.5 };
    let components: Vec<Comp> = raw_comps
        .into_par_iter()
        .filter_map(|rc| {
            let mut simplified_loops = Vec::with_capacity(rc.raw_loops.len());
            for raw in rc.raw_loops {
                let pruned = remove_collinear_grid_points(&raw);
                let simp = rdp_simplify_closed(&pruned, safe_eps);
                if simp.len() >= 3 {
                    simplified_loops.push(simp);
                }
            }
            if simplified_loops.is_empty() {
                None
            } else {
                Some(Comp {
                    label: rc.label,
                    area: rc.area,
                    loops: simplified_loops,
                })
            }
        })
        .collect();

    pack_components(components, max_components)
}

// -----------------------------------------------------------------------------
// STAGE 8: SUB-PIXEL SPLINE VECTORIZER (OKLAB + BILATERAL + PARALLEL PIPELINE)
// -----------------------------------------------------------------------------

/// Converts ARGB8888 sRGB to perceptual Oklab `(L, a, b)` using cached sRGB->linear LUT.
#[inline]
pub fn argb_to_oklab(argb: u32) -> [f32; 3] {
    let r = fast_srgb_to_linear(((argb >> 16) & 0xFF) as u8);
    let g = fast_srgb_to_linear(((argb >> 8) & 0xFF) as u8);
    let b = fast_srgb_to_linear((argb & 0xFF) as u8);

    let l = 0.41222146 * r + 0.53633255 * g + 0.051445995 * b;
    let m = 0.2119035 * r + 0.6806995 * g + 0.10739696 * b;
    let s = 0.08830246 * r + 0.28171885 * g + 0.6299787 * b;

    let l_ = l.max(0.0).cbrt();
    let m_ = m.max(0.0).cbrt();
    let s_ = s.max(0.0).cbrt();

    [
        0.21045426 * l_ + 0.7936178 * m_ - 0.004072047 * s_,
        1.9779985 * l_ - 2.4285922 * m_ + 0.4505937 * s_,
        0.025904037 * l_ + 0.78277177 * m_ - 0.80867577 * s_,
    ]
}

/// Converts perceptual Oklab `(L, a, b)` back to opaque ARGB8888 sRGB using cached linear->sRGB LUT.
#[inline]
pub fn oklab_to_argb(lab: [f32; 3]) -> u32 {
    let l_ = lab[0] + 0.39633778 * lab[1] + 0.21580376 * lab[2];
    let m_ = lab[0] - 0.105561346 * lab[1] - 0.06385417 * lab[2];
    let s_ = lab[0] - 0.08948418 * lab[1] - 1.2914855 * lab[2];

    let l = l_ * l_ * l_;
    let m = m_ * m_ * m_;
    let s = s_ * s_ * s_;

    let r = fast_linear_to_srgb_u8(4.0767417 * l - 3.3077116 * m + 0.23096994 * s);
    let g = fast_linear_to_srgb_u8(-1.268438 * l + 2.6097574 * m - 0.34131938 * s);
    let b = fast_linear_to_srgb_u8(-0.0041960863 * l - 0.7034186 * m + 1.7076147 * s);

    0xFF00_0000 | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32)
}

/// Parallel edge-preserving 3x3/5x5 bilateral filter with precomputed spatial weights
/// and a 1025-entry range-weight exp LUT (zero `exp()` calls per pixel).
pub fn bilateral_denoise_argb(pixels: &[i32], w: usize, h: usize, strength: f32) -> Vec<i32> {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return pixels.to_vec(),
    };
    let safe_str = if strength.is_finite() { strength } else { 0.5 };
    let sigma_color = (18.0 + safe_str.clamp(0.1, 1.5) * 32.0).max(8.0);
    let inv_2_sigma_c_sq = 1.0 / (2.0 * sigma_color * sigma_color);
    let radius: isize = if safe_str >= 0.75 { 2 } else { 1 };

    // Precompute spatial Gaussian weights for offset [-2..=2]
    let mut spatial_lut = [0.0_f32; 9]; // indexed by dx^2 + dy^2 in 0..=8
    for d2 in 0..9 {
        spatial_lut[d2] = (-(d2 as f32) / 4.5).exp();
    }
    // Precompute range Gaussian LUT for quantized weighted color distance squared (0..=65025, step 64)
    let mut range_lut = [0.0_f32; 1025];
    for (i, slot) in range_lut.iter_mut().enumerate() {
        let dist_sq = (i * 64) as f32;
        *slot = (-dist_sq * inv_2_sigma_c_sq).exp();
    }

    let mut out = vec![0_i32; n];
    out.par_chunks_mut(w).enumerate().for_each(|(y, out_row)| {
        let y0 = (y as isize - radius).max(0) as usize;
        let y1 = (y as isize + radius).min(h as isize - 1) as usize;
        let row_y = y * w;
        for x in 0..w {
            let c = pixels[row_y + x] as u32;
            let a = (c >> 24) & 0xFF;
            if a < 16 {
                out_row[x] = c as i32;
                continue;
            }
            let cr = ((c >> 16) & 0xFF) as i32;
            let cg = ((c >> 8) & 0xFF) as i32;
            let cb = (c & 0xFF) as i32;

            let mut sr = 0.0_f32;
            let mut sg = 0.0_f32;
            let mut sb = 0.0_f32;
            let mut sw = 0.0_f32;

            let x0 = (x as isize - radius).max(0) as usize;
            let x1 = (x as isize + radius).min(w as isize - 1) as usize;

            for ny in y0..=y1 {
                let dy = ny as isize - y as isize;
                let dy2 = (dy * dy) as usize;
                let row = ny * w;
                for nx in x0..=x1 {
                    let nc = pixels[row + nx] as u32;
                    if ((nc >> 24) & 0xFF) < 32 {
                        continue;
                    }
                    let dx = nx as isize - x as isize;
                    let d2 = dy2 + (dx * dx) as usize;
                    let nr = ((nc >> 16) & 0xFF) as i32;
                    let ng = ((nc >> 8) & 0xFF) as i32;
                    let nb = (nc & 0xFF) as i32;
                    let dr = nr - cr;
                    let dg = ng - cg;
                    let db = nb - cb;
                    // Integer luma-weighted distance squared (~0.299, 0.587, 0.114 scaled by 1024)
                    let dist_c_sq = ((306 * dr * dr + 601 * dg * dg + 117 * db * db) >> 10) as usize;
                    let r_idx = (dist_c_sq >> 6).min(1024);
                    let wgt = spatial_lut[d2] * range_lut[r_idx];
                    sr += nr as f32 * wgt;
                    sg += ng as f32 * wgt;
                    sb += nb as f32 * wgt;
                    sw += wgt;
                }
            }
            if sw > 1e-4 {
                let inv_w = 1.0 / sw;
                let rr = (sr * inv_w).round().clamp(0.0, 255.0) as u32;
                let gg = (sg * inv_w).round().clamp(0.0, 255.0) as u32;
                let bb = (sb * inv_w).round().clamp(0.0, 255.0) as u32;
                out_row[x] = ((a << 24) | (rr << 16) | (gg << 8) | bb) as i32;
            } else {
                out_row[x] = c as i32;
            }
        }
    });
    out
}

/// Perceptual Oklab K-Means++ palette quantizer (deterministic seed, parallel sample conversion).
pub fn quantize_palette_oklab(pixels: &[i32], k_req: usize) -> Vec<i32> {
    let k = k_req.clamp(2, 48);
    let stride = (pixels.len() / 6000).max(1);
    let mut samples: Vec<[f32; 3]> = Vec::with_capacity(6000.min(pixels.len()));
    let mut unique_rgb: HashMap<u32, usize> = HashMap::new();

    let mut i = 0;
    while i < pixels.len() {
        let c = pixels[i] as u32;
        if ((c >> 24) & 0xFF) >= 60 {
            let opaque = c | 0xFF00_0000;
            if !unique_rgb.contains_key(&opaque) {
                unique_rgb.insert(opaque, samples.len());
                samples.push(argb_to_oklab(opaque));
            }
        }
        i += stride;
    }
    if samples.is_empty() {
        return vec![0xFF00_0000_u32 as i32, 0xFFFF_FFFF_u32 as i32];
    }
    if samples.len() <= k {
        return unique_rgb.into_keys().map(|v| v as i32).collect();
    }

    // Deterministic K-Means++ seeding in Oklab space
    let mut centroids: Vec<[f32; 3]> = Vec::with_capacity(k);
    centroids.push(samples[0]);
    let mut min_d = vec![f32::MAX; samples.len()];
    let mut seed: u64 = 0x9E37_79B9_7F4A_7C15;

    for _ in 1..k {
        let Some(&last) = centroids.last() else {
            break;
        };
        let mut total = 0.0_f64;
        for (idx, s) in samples.iter().enumerate() {
            let dl = s[0] - last[0];
            let da = s[1] - last[1];
            let db = s[2] - last[2];
            let d = dl * dl + da * da + db * db;
            if d < min_d[idx] {
                min_d[idx] = d;
            }
            total += min_d[idx] as f64;
        }
        seed = seed
            .wrapping_mul(6364136223846793005)
            .wrapping_add(1442695040888963407);
        let rnd = ((seed >> 11) as f64) / ((1_u64 << 53) as f64);
        let mut target = rnd * total;
        let mut chosen = samples.len() - 1;
        for (idx, &d) in min_d.iter().enumerate() {
            target -= d as f64;
            if target <= 0.0 {
                chosen = idx;
                break;
            }
        }
        centroids.push(samples[chosen]);
    }

    let mut sums = vec![[0.0_f32; 3]; k];
    let mut counts = vec![0_usize; k];
    for _iter in 0..10 {
        for s in &mut sums {
            *s = [0.0; 3];
        }
        counts.fill(0);
        for s in &samples {
            let mut best = 0;
            let mut best_d = f32::MAX;
            for (ci, c) in centroids.iter().enumerate() {
                let dl = s[0] - c[0];
                let da = s[1] - c[1];
                let db = s[2] - c[2];
                let d = dl * dl + da * da + db * db;
                if d < best_d {
                    best_d = d;
                    best = ci;
                }
            }
            sums[best][0] += s[0];
            sums[best][1] += s[1];
            sums[best][2] += s[2];
            counts[best] += 1;
        }
        for ci in 0..k {
            if counts[ci] > 0 {
                let inv = 1.0 / counts[ci] as f32;
                centroids[ci] = [sums[ci][0] * inv, sums[ci][1] * inv, sums[ci][2] * inv];
            }
        }
    }

    let mut out = Vec::with_capacity(k);
    for c in centroids {
        let rgb = oklab_to_argb(c) as i32;
        if !out.contains(&rgb) {
            out.push(rgb);
        }
    }
    out
}

/// Parallel nearest-Oklab palette labeling using a per-thread 4096-slot direct-mapped RGB cache.
/// Pixels with alpha < `alpha_threshold` receive label `-1`.
pub fn label_pixels_oklab_parallel(
    pixels: &[i32],
    palette_argb: &[i32],
    alpha_threshold: u32,
) -> Vec<i32> {
    let n = pixels.len();
    if n == 0 || palette_argb.is_empty() {
        return vec![-1; n];
    }
    let pal_lab: Vec<[f32; 3]> = palette_argb
        .iter()
        .map(|&c| argb_to_oklab((c as u32) | 0xFF00_0000))
        .collect();
    let mut labels = vec![-1_i32; n];
    let pal_ref = &pal_lab;

    const CHUNK: usize = 8192;
    labels
        .par_chunks_mut(CHUNK)
        .zip(pixels.par_chunks(CHUNK))
        .for_each(|(lbl_chunk, px_chunk)| {
            // Direct-mapped 4096-entry cache: (key_rgb_or_sentinel, best_label)
            let mut cache = vec![(u32::MAX, 0_i32); 4096];
            for (dst, &raw) in lbl_chunk.iter_mut().zip(px_chunk.iter()) {
                let u = raw as u32;
                if ((u >> 24) & 0xFF) < alpha_threshold {
                    *dst = -1;
                    continue;
                }
                let rgb = u & 0x00FF_FFFF;
                let slot = ((rgb.wrapping_mul(2654435761)) >> 20) as usize & 4095;
                let entry = cache[slot];
                if entry.0 == rgb {
                    *dst = entry.1;
                    continue;
                }
                let lab = argb_to_oklab(rgb | 0xFF00_0000);
                let mut best_i = 0_i32;
                let mut best_d = f32::MAX;
                for (ci, c) in pal_ref.iter().enumerate() {
                    let dl = lab[0] - c[0];
                    let da = lab[1] - c[1];
                    let db = lab[2] - c[2];
                    let d = dl * dl + da * da + db * db;
                    if d < best_d {
                        best_d = d;
                        best_i = ci as i32;
                    }
                }
                cache[slot] = (rgb, best_i);
                *dst = best_i;
            }
        });

    labels
}

/// Corner-preserving Chaikin smoothing: keeps sharp vertices (< 112°) anchored while smoothing
/// pixel staircases into silky sub-pixel curves suitable for direct Schneider cubic Bézier fitting.
fn corner_preserving_chaikin_closed(pts: &[Pt], passes: usize, corner_deg: f32) -> Vec<Pt> {
    if pts.len() < 4 || passes == 0 {
        return pts.to_vec();
    }
    let safe_corner = if corner_deg.is_finite() { corner_deg } else { 112.0 };
    let cos_thresh = (safe_corner.clamp(45.0, 160.0) as f64).to_radians().cos() as f32;
    let mut cur = pts.to_vec();
    for _ in 0..passes {
        let n = cur.len();
        if n > 2400 {
            break;
        }
        let mut next = Vec::with_capacity(n * 2);
        for i in 0..n {
            let prev = cur[(i + n - 1) % n];
            let p = cur[i];
            let nxt = cur[(i + 1) % n];
            let v1x = prev.x - p.x;
            let v1y = prev.y - p.y;
            let v2x = nxt.x - p.x;
            let v2y = nxt.y - p.y;
            let l1 = (v1x * v1x + v1y * v1y).sqrt();
            let l2 = (v2x * v2x + v2y * v2y).sqrt();
            let is_corner = if l1 > 1e-4 && l2 > 1e-4 {
                let cos_a = ((v1x * v2x + v1y * v2y) / (l1 * l2)).clamp(-1.0, 1.0);
                cos_a > cos_thresh
            } else {
                false
            };
            if is_corner {
                next.push(p);
            } else {
                next.push(Pt {
                    x: 0.75 * p.x + 0.25 * prev.x,
                    y: 0.75 * p.y + 0.25 * prev.y,
                });
                next.push(Pt {
                    x: 0.75 * p.x + 0.25 * nxt.x,
                    y: 0.75 * p.y + 0.25 * nxt.y,
                });
            }
        }
        if next.len() >= 3 {
            cur = next;
        }
    }
    cur
}

/// Parallel sub-pixel contour tracer using corner-preserving Chaikin spline smoothing without
/// destructive pre-RDP polygon flattening (preserves smooth arcs AND sharp corners).
pub fn trace_subpixel_contours_packed(
    labels_in: &[i32],
    w: usize,
    h: usize,
    min_component_pixels: usize,
    smooth_passes: usize,
    corner_deg: f32,
    rdp_micro_epsilon: f32,
    max_components: usize,
) -> Vec<f32> {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 && labels_in.len() >= v => v,
        _ => return Vec::new(),
    };
    let raw_comps = extract_raw_components(&labels_in[..n], w, h, min_component_pixels.max(1));
    let passes = smooth_passes.min(3);
    let micro_eps = if rdp_micro_epsilon.is_finite() {
        rdp_micro_epsilon.max(0.08)
    } else {
        0.15
    };

    let components: Vec<Comp> = raw_comps
        .into_par_iter()
        .filter_map(|rc| {
            let mut smooth_loops = Vec::with_capacity(rc.raw_loops.len());
            for raw in rc.raw_loops {
                let pruned = remove_collinear_grid_points(&raw);
                let smoothed = corner_preserving_chaikin_closed(&pruned, passes, corner_deg);
                let micro = rdp_simplify_closed(&smoothed, micro_eps);
                if micro.len() >= 3 {
                    smooth_loops.push(micro);
                }
            }
            if smooth_loops.is_empty() {
                None
            } else {
                Some(Comp {
                    label: rc.label,
                    area: rc.area,
                    loops: smooth_loops,
                })
            }
        })
        .collect();

    pack_components(components, max_components)
}

/// Fused single-JNI-call end-to-end color vectorizer pipeline:
/// Bilateral denoise -> Oklab K-Means++ palette -> parallel RGB-cached Oklab labeling
/// -> parallel 3x3 majority denoise -> parallel sub-pixel contour tracing.
///
/// Output layout:
/// `[paletteCount, (r, g, b)*paletteCount, compCount, (labelIdx, area, loopCount, (ptCount, x, y...)*)*]`
#[allow(clippy::too_many_arguments)]
pub fn trace_color_contours_end_to_end(
    pixels: &[i32],
    w: usize,
    h: usize,
    k_colors: usize,
    bilateral_strength: f32,
    denoise_majority: bool,
    min_component_pixels: usize,
    smooth_passes: usize,
    corner_deg: f32,
    rdp_micro_epsilon: f32,
    max_components: usize,
) -> Vec<f32> {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 && pixels.len() >= v => v,
        _ => return Vec::new(),
    };
    let safe_bilat = if bilateral_strength.is_finite() { bilateral_strength } else { 0.0 };
    let denoised = if safe_bilat > 0.05 {
        bilateral_denoise_argb(&pixels[..n], w, h, safe_bilat)
    } else {
        pixels[..n].to_vec()
    };
    let palette = quantize_palette_oklab(&denoised, k_colors);
    if palette.is_empty() {
        return Vec::new();
    }
    let mut labels = label_pixels_oklab_parallel(&denoised, &palette, 48);
    if denoise_majority {
        denoise_labels_majority(&mut labels, w, h);
    }
    let contours = trace_subpixel_contours_packed(
        &labels,
        w,
        h,
        min_component_pixels,
        smooth_passes,
        corner_deg,
        rdp_micro_epsilon,
        max_components,
    );
    if contours.is_empty() {
        return Vec::new();
    }
    let mut packed = Vec::with_capacity(1 + palette.len() * 3 + contours.len());
    packed.push(palette.len() as f32);
    for &c in &palette {
        let u = c as u32;
        packed.push(((u >> 16) & 0xFF) as f32);
        packed.push(((u >> 8) & 0xFF) as f32);
        packed.push((u & 0xFF) as f32);
    }
    packed.extend_from_slice(&contours);
    packed
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn traces_hollow_donut_with_outer_and_inner_hole_loops() {
        let w = 16;
        let h = 16;
        let mut labels = vec![-1_i32; w * h];
        for y in 2..14 {
            for x in 2..14 {
                if !(6..10).contains(&x) || !(6..10).contains(&y) {
                    labels[y * w + x] = 0;
                }
            }
        }
        let packed = trace_color_contours_packed(&labels, w, h, false, 4, 0.5, 180);
        assert!(!packed.is_empty());
        assert_eq!(packed[0] as usize, 1);
        assert_eq!(packed[3] as usize, 2);
    }

    #[test]
    fn oklab_roundtrip_preserves_primary_colors() {
        for &c in &[0xFFFF0000_u32, 0xFF00FF00_u32, 0xFF0000FF_u32, 0xFFFFFFFF_u32, 0xFF000000_u32] {
            let rt = oklab_to_argb(argb_to_oklab(c));
            let dr = (((rt >> 16) & 0xFF) as i32 - ((c >> 16) & 0xFF) as i32).abs();
            let dg = (((rt >> 8) & 0xFF) as i32 - ((c >> 8) & 0xFF) as i32).abs();
            let db = ((rt & 0xFF) as i32 - (c & 0xFF) as i32).abs();
            assert!(dr <= 2 && dg <= 2 && db <= 2, "Oklab roundtrip drift too large for {c:#X}");
        }
    }

    #[test]
    fn subpixel_tracer_and_end_to_end_pipeline_work() {
        let w = 24;
        let h = 24;
        let mut px = vec![0xFF1122CC_u32 as i32; w * h];
        for y in 6..18 {
            for x in 6..18 {
                px[y * w + x] = 0xFFEECC22_u32 as i32;
            }
        }
        let packed = trace_color_contours_end_to_end(&px, w, h, 4, 0.4, true, 4, 1, 112.0, 0.15, 64);
        assert!(!packed.is_empty());
        let pal_count = packed[0] as usize;
        assert!(pal_count >= 2 && pal_count <= 4);
        let comp_offset = 1 + pal_count * 3;
        assert!(packed[comp_offset] >= 2.0);
    }
}
