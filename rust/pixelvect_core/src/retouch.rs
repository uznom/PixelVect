use rayon::prelude::*;

/// Applies a Clone Stamp or Healing Brush stroke directly on an ARGB pixel slice.
/// Works seamlessly with zero-copy `android_bitmap::with_locked_bitmap_argb` to avoid
/// allocating full-frame JVM `IntArray` buffers on every stroke.
#[allow(clippy::too_many_arguments)]
pub fn apply_clone_stamp_stroke_in_place(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    pts_xy: &[f32],
    src_offset_x: f32,
    src_offset_y: f32,
    brush_radius_px: f32,
    hardness: f32,
    heal_blend: bool,
) -> bool {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if pixels.len() < n || pts_xy.len() < 2 {
        return false;
    }

    if !src_offset_x.is_finite() || !src_offset_y.is_finite() {
        return false;
    }
    let src_snapshot = pixels[..n].to_vec();
    let r = if brush_radius_px.is_finite() {
        brush_radius_px.clamp(2.0, (w.max(h) as f32).max(2.0))
    } else {
        8.0
    };
    let r_int = r as isize + 1;
    let hard_start = if hardness.is_finite() { hardness.clamp(0.05, 0.98) } else { 0.5 };
    let step = (r * 0.25).max(1.5);

    let pt_count = pts_xy.len() / 2;
    let mut dense_pts = Vec::with_capacity(pt_count * 4);
    for i in 0..pt_count {
        let x1 = pts_xy[i * 2];
        let y1 = pts_xy[i * 2 + 1];
        if !x1.is_finite() || !y1.is_finite() {
            continue;
        }
        if dense_pts.is_empty() {
            dense_pts.push((x1, y1));
        } else {
            let (x0, y0) = *dense_pts.last().unwrap();
            let dist = (x1 - x0).hypot(y1 - y0);
            let steps = ((dist / step) as usize).clamp(1, 2048);
            for s in 1..=steps {
                let t = s as f32 / steps as f32;
                dense_pts.push((x0 + (x1 - x0) * t, y0 + (y1 - y0) * t));
            }
        }
    }
    if dense_pts.is_empty() {
        return true;
    }

    let wi = w as isize;
    let hi = h as isize;

    for (cx, cy) in dense_pts {
        let min_x = ((cx as isize - r_int).clamp(0, wi - 1)) as usize;
        let max_x = ((cx as isize + r_int).clamp(0, wi - 1)) as usize;
        let min_y = ((cy as isize - r_int).clamp(0, hi - 1)) as usize;
        let max_y = ((cy as isize + r_int).clamp(0, hi - 1)) as usize;

        let mut heal_r = 0.0_f32;
        let mut heal_g = 0.0_f32;
        let mut heal_b = 0.0_f32;
        if heal_blend {
            let mut sum_dr = 0.0_f32;
            let mut sum_dg = 0.0_f32;
            let mut sum_db = 0.0_f32;
            let mut cnt = 0_u32;
            let ring_step = ((r_int / 4).max(1)) as usize;
            let mut ry = min_y;
            while ry <= max_y {
                let mut rx = min_x;
                while rx <= max_x {
                    let dn = (rx as f32 - cx).hypot(ry as f32 - cy) / r;
                    if (0.65..=1.0).contains(&dn) {
                        let sx = ((rx as f32 + src_offset_x) as isize).clamp(0, wi - 1) as usize;
                        let sy = ((ry as f32 + src_offset_y) as isize).clamp(0, hi - 1) as usize;
                        let sp = src_snapshot[sy * w + sx] as u32;
                        let dp = pixels[ry * w + rx] as u32;
                        sum_dr += ((dp >> 16) & 0xFF) as f32 - ((sp >> 16) & 0xFF) as f32;
                        sum_dg += ((dp >> 8) & 0xFF) as f32 - ((sp >> 8) & 0xFF) as f32;
                        sum_db += (dp & 0xFF) as f32 - (sp & 0xFF) as f32;
                        cnt += 1;
                    }
                    rx += ring_step;
                }
                ry += ring_step;
            }
            if cnt > 0 {
                let inv = 0.72 / cnt as f32;
                heal_r = sum_dr * inv;
                heal_g = sum_dg * inv;
                heal_b = sum_db * inv;
            }
        }

        for y in min_y..=max_y {
            let dy = y as f32 - cy;
            let row_off = y * w;
            for x in min_x..=max_x {
                let dn = (x as f32 - cx).hypot(dy) / r;
                if dn >= 1.0 {
                    continue;
                }
                let sx = (x as f32 + src_offset_x) as isize;
                let sy = (y as f32 + src_offset_y) as isize;
                if sx < 0 || sx >= wi || sy < 0 || sy >= hi {
                    continue;
                }

                let alpha = if dn <= hard_start {
                    1.0
                } else {
                    let t = ((dn - hard_start) / (1.0 - hard_start)).clamp(0.0, 1.0);
                    let s = 1.0 - t;
                    s * s * (3.0 - 2.0 * s)
                };

                let sp = src_snapshot[sy as usize * w + sx as usize] as u32;
                let dp = pixels[row_off + x] as u32;
                let sr = (((sp >> 16) & 0xFF) as f32 + heal_r).clamp(0.0, 255.0);
                let sg = (((sp >> 8) & 0xFF) as f32 + heal_g).clamp(0.0, 255.0);
                let sb = ((sp & 0xFF) as f32 + heal_b).clamp(0.0, 255.0);
                let sa = ((sp >> 24) & 0xFF) as f32;

                let dr = ((dp >> 16) & 0xFF) as f32;
                let dg = ((dp >> 8) & 0xFF) as f32;
                let db = (dp & 0xFF) as f32;
                let da = ((dp >> 24) & 0xFF) as f32;

                let inv = 1.0 - alpha;
                let nr = (dr * inv + sr * alpha).round().clamp(0.0, 255.0) as u32;
                let ng = (dg * inv + sg * alpha).round().clamp(0.0, 255.0) as u32;
                let nb = (db * inv + sb * alpha).round().clamp(0.0, 255.0) as u32;
                let na = (da * inv + sa * alpha).round().clamp(0.0, 255.0) as u32;
                pixels[row_off + x] = ((na << 24) | (nr << 16) | (ng << 8) | nb) as i32;
            }
        }
    }

    true
}

#[inline]
fn sample_bilinear(pixels: &[i32], w: usize, h: usize, fx: f32, fy: f32) -> i32 {
    let fx_safe = if fx.is_finite() { fx } else { 0.0 };
    let fy_safe = if fy.is_finite() { fy } else { 0.0 };
    let x = fx_safe.clamp(0.0, (w - 1) as f32);
    let y = fy_safe.clamp(0.0, (h - 1) as f32);
    let x0 = x as usize;
    let y0 = y as usize;
    let x1 = (x0 + 1).min(w - 1);
    let y1 = (y0 + 1).min(h - 1);
    let tx = x - x0 as f32;
    let ty = y - y0 as f32;

    let c00 = pixels[y0 * w + x0] as u32;
    let c10 = pixels[y0 * w + x1] as u32;
    let c01 = pixels[y1 * w + x0] as u32;
    let c11 = pixels[y1 * w + x1] as u32;

    let lerp_ch = |shift: u32| -> u32 {
        let v00 = ((c00 >> shift) & 0xFF) as f32;
        let v10 = ((c10 >> shift) & 0xFF) as f32;
        let v01 = ((c01 >> shift) & 0xFF) as f32;
        let v11 = ((c11 >> shift) & 0xFF) as f32;
        let top = v00 + (v10 - v00) * tx;
        let bot = v01 + (v11 - v01) * tx;
        (top + (bot - top) * ty).clamp(0.0, 255.0) as u32
    };

    ((lerp_ch(24) << 24) | (lerp_ch(16) << 16) | (lerp_ch(8) << 8) | lerp_ch(0)) as i32
}

/// Applies Photoshop Liquify warp stroke directly on an ARGB pixel slice.
/// `mode_ord`: 0=PUSH, 1=TWIRL_CW, 2=TWIRL_CCW, 3=BLOAT, 4=PINCH.
pub fn apply_liquify_stroke_in_place(
    pixels: &mut [i32],
    w: usize,
    h: usize,
    pts_xy: &[f32],
    mode_ord: i32,
    brush_radius_px: f32,
    strength: f32,
) -> bool {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if pixels.len() < n || pts_xy.len() < 2 {
        return false;
    }

    let r = if brush_radius_px.is_finite() {
        brush_radius_px.clamp(4.0, (w.max(h) as f32).max(4.0))
    } else {
        16.0
    };
    let r_int = r as isize + 1;
    let str_val = if strength.is_finite() { strength.clamp(0.05, 1.0) } else { 0.5 };
    let pt_count = pts_xy.len() / 2;

    let mut steps = Vec::with_capacity(pt_count * 4);
    if pt_count == 1 {
        if pts_xy[0].is_finite() && pts_xy[1].is_finite() {
            steps.push((pts_xy[0], pts_xy[1], 0.0_f32, 0.0_f32));
        }
    } else {
        let step_len = (r * 0.2).max(2.0);
        for i in 1..pt_count {
            let x0 = pts_xy[(i - 1) * 2];
            let y0 = pts_xy[(i - 1) * 2 + 1];
            let x1 = pts_xy[i * 2];
            let y1 = pts_xy[i * 2 + 1];
            if !x0.is_finite() || !y0.is_finite() || !x1.is_finite() || !y1.is_finite() {
                continue;
            }
            let dx = x1 - x0;
            let dy = y1 - y0;
            let dist = dx.hypot(dy);
            let cnt = ((dist / step_len) as usize).clamp(1, 2048);
            let sdx = dx / cnt as f32;
            let sdy = dy / cnt as f32;
            for s in 1..=cnt {
                let t = s as f32 / cnt as f32;
                steps.push((x0 + dx * t, y0 + dy * t, sdx, sdy));
            }
        }
    }
    if steps.is_empty() {
        return true;
    }

    let wi = w as isize;
    let hi = h as isize;
    // Reuse a small dirty-bbox scratch buffer instead of copying the entire image!
    let max_box_side = (r_int as usize * 2 + 2).min(w.max(h));
    let mut patch_buf = Vec::with_capacity(max_box_side * max_box_side);

    for (cx, cy, delta_x, delta_y) in steps {
        let min_x = ((cx as isize - r_int).clamp(0, wi - 1)) as usize;
        let max_x = ((cx as isize + r_int).clamp(0, wi - 1)) as usize;
        let min_y = ((cy as isize - r_int).clamp(0, hi - 1)) as usize;
        let max_y = ((cy as isize + r_int).clamp(0, hi - 1)) as usize;
        let bw = max_x - min_x + 1;
        let bh = max_y - min_y + 1;
        patch_buf.resize(bw * bh, 0);

        let src_ref: &[i32] = pixels;
        patch_buf
            .par_chunks_mut(bw)
            .enumerate()
            .for_each(|(py, dst_row)| {
                let y = min_y + py;
                let dy = y as f32 - cy;
                for px in 0..bw {
                    let x = min_x + px;
                    let dx = x as f32 - cx;
                    let dist = dx.hypot(dy);
                    if dist >= r {
                        dst_row[px] = src_ref[y * w + x];
                        continue;
                    }
                    let norm = dist / r;
                    let f1 = 1.0 - norm * norm;
                    let falloff = f1 * f1;
                    let (sx, sy) = match mode_ord {
                        0 => {
                            let pull = falloff * (0.45 + str_val * 0.85);
                            (x as f32 - delta_x * pull, y as f32 - delta_y * pull)
                        }
                        1 | 2 => {
                            let sign = if mode_ord == 1 { -1.0 } else { 1.0 };
                            let angle = sign * falloff * str_val * 0.42;
                            let (sin_a, cos_a) = angle.sin_cos();
                            (cx + dx * cos_a - dy * sin_a, cy + dx * sin_a + dy * cos_a)
                        }
                        3 => {
                            let factor = 1.0 - falloff * str_val * 0.28;
                            (cx + dx * factor, cy + dy * factor)
                        }
                        _ => {
                            let factor = 1.0 + falloff * str_val * 0.32;
                            (cx + dx * factor, cy + dy * factor)
                        }
                    };
                    dst_row[px] = sample_bilinear(src_ref, w, h, sx, sy);
                }
            });

        for py in 0..bh {
            let y = min_y + py;
            pixels[y * w + min_x..y * w + min_x + bw]
                .copy_from_slice(&patch_buf[py * bw..(py + 1) * bw]);
        }
    }

    true
}

/// Fast Magic Wand selection mask (contiguous 4-connected BFS or parallel global scan).
/// Writes `1` (selected) or `0` into `out_mask` and returns selected pixel count.
pub fn magic_wand_mask(
    pixels: &[i32],
    w: usize,
    h: usize,
    seed_x: usize,
    seed_y: usize,
    tolerance: f32,
    contiguous: bool,
    out_mask: &mut [i8],
) -> usize {
    let n = match w.checked_mul(h) {
        Some(v) if v > 0 => v,
        _ => return 0,
    };
    if pixels.len() < n || out_mask.len() < n {
        return 0;
    }
    let sx = seed_x.min(w - 1);
    let sy = seed_y.min(h - 1);
    let seed = pixels[sy * w + sx] as u32;
    let sa = ((seed >> 24) & 0xFF) as f32;
    let sr = ((seed >> 16) & 0xFF) as f32;
    let sg = ((seed >> 8) & 0xFF) as f32;
    let sb = (seed & 0xFF) as f32;

    let tol = if tolerance.is_finite() { tolerance.clamp(0.0, 100.0) } else { 0.0 };
    let max_dist = (tol / 100.0) * 442.0;
    let max_dist_sq = max_dist * max_dist;

    let matches = |raw: i32| -> bool {
        let px = raw as u32;
        let dr = ((px >> 16) & 0xFF) as f32 - sr;
        let dg = ((px >> 8) & 0xFF) as f32 - sg;
        let db = (px & 0xFF) as f32 - sb;
        let da = ((px >> 24) & 0xFF) as f32 - sa;
        (dr * dr + dg * dg + db * db + da * da * 0.5) <= max_dist_sq
    };

    if !contiguous {
        let count: usize = out_mask[..n]
            .par_iter_mut()
            .enumerate()
            .map(|(i, dst)| {
                if matches(pixels[i]) {
                    *dst = 1;
                    1
                } else {
                    *dst = 0;
                    0
                }
            })
            .sum();
        return count;
    }

    out_mask[..n].fill(0);
    let mut queue = Vec::with_capacity(n / 4);
    let start_idx = sy * w + sx;
    out_mask[start_idx] = 1;
    queue.push(start_idx);
    let mut head = 0_usize;

    while head < queue.len() {
        let idx = queue[head];
        head += 1;
        let y = idx / w;
        let x = idx - y * w;
        if x > 0 {
            let nb = idx - 1;
            if out_mask[nb] == 0 && matches(pixels[nb]) {
                out_mask[nb] = 1;
                queue.push(nb);
            }
        }
        if x + 1 < w {
            let nb = idx + 1;
            if out_mask[nb] == 0 && matches(pixels[nb]) {
                out_mask[nb] = 1;
                queue.push(nb);
            }
        }
        if y > 0 {
            let nb = idx - w;
            if out_mask[nb] == 0 && matches(pixels[nb]) {
                out_mask[nb] = 1;
                queue.push(nb);
            }
        }
        if y + 1 < h {
            let nb = idx + w;
            if out_mask[nb] == 0 && matches(pixels[nb]) {
                out_mask[nb] = 1;
                queue.push(nb);
            }
        }
    }

    queue.len()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn liquify_and_magic_wand_operate_cleanly() {
        let w = 32;
        let h = 32;
        let mut px = vec![0xFF102030_u32 as i32; w * h];
        for y in 8..24 {
            for x in 8..24 {
                px[y * w + x] = 0xFFFF3344_u32 as i32;
            }
        }
        let mut mask = vec![0_i8; w * h];
        let count = magic_wand_mask(&px, w, h, 16, 16, 15.0, true, &mut mask);
        assert_eq!(count, 16 * 16);

        let pts = [12.0_f32, 16.0, 20.0, 16.0];
        assert!(apply_liquify_stroke_in_place(&mut px, w, h, &pts, 0, 8.0, 0.8));
        assert!(apply_clone_stamp_stroke_in_place(
            &mut px, w, h, &pts, -4.0, 0.0, 6.0, 0.7, true
        ));
    }
}
