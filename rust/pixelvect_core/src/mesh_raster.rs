//! Parallel scanline-band pure-Rust Z-buffered PBR 3D triangle rasterizer with
//! incremental edge-function barycentric stepping and 2x2 alpha-weighted SSAA downsample.
//! Reuses `crate::sdf_pbr::evaluate_pbr_scalar` for consistent lighting with zero `powf`.

use crate::sdf_pbr::PreparedPbr;
use rayon::prelude::*;

#[derive(Clone, Copy)]
struct ScreenTri {
    x0: f32,
    y0: f32,
    z0: f32,
    x1: f32,
    y1: f32,
    z1: f32,
    x2: f32,
    y2: f32,
    z2: f32,
    n0: [f32; 3],
    n1: [f32; 3],
    n2: [f32; 3],
    inv_area: f32,
    min_x: usize,
    max_x: usize,
    min_y: usize,
    max_y: usize,
    // Precomputed edge deltas for incremental barycentric stepping
    dx12: f32,
    dy12: f32,
    dx20: f32,
    dy20: f32,
    dx01: f32,
    dy01: f32,
}

#[inline(always)]
fn xform_pos(m: &[f32], x: f32, y: f32, z: f32) -> (f32, f32, f32, f32) {
    (
        m[0] * x + m[4] * y + m[8] * z + m[12],
        m[1] * x + m[5] * y + m[9] * z + m[13],
        m[2] * x + m[6] * y + m[10] * z + m[14],
        m[3] * x + m[7] * y + m[11] * z + m[15],
    )
}

#[inline(always)]
fn xform_norm(r: &[f32], x: f32, y: f32, z: f32) -> [f32; 3] {
    let tx = r[0] * x + r[1] * y + r[2] * z;
    let ty = r[3] * x + r[4] * y + r[5] * z;
    let tz = r[6] * x + r[7] * y + r[8] * z;
    let len_sq = tx * tx + ty * ty + tz * tz;
    if len_sq.is_finite() && len_sq > 1e-12 {
        let inv = 1.0 / len_sq.sqrt();
        [tx * inv, ty * inv, tz * inv]
    } else {
        [0.0, 0.0, 1.0]
    }
}

/// Rasterizes an indexed triangle mesh into `out_pixels` (`out_w x out_h` ARGB8888)
/// with optional 2x2 alpha-weighted supersampling (`ssaa_scale` = 1 or 2).
///
/// Each horizontal band of rows is rendered independently into disjoint memory slices via `rayon`,
/// guaranteeing zero lock contention and deterministic results.
#[allow(clippy::too_many_arguments)]
pub fn rasterize_mesh_pbr(
    positions: &[f32],
    normals: &[f32],
    indices: &[i32],
    mvp16: &[f32],
    rot_mat9: &[f32],
    light_dir3: &[f32],
    base_color_argb: i32,
    material_ord: i32,
    roughness: f32,
    metallic: f32,
    ambient: f32,
    light_intensity: f32,
    out_w: usize,
    out_h: usize,
    ssaa_scale: usize,
    backface_cull: bool,
    out_pixels: &mut [i32],
) -> bool {
    let out_total = match out_w.checked_mul(out_h) {
        Some(v) if v > 0 && out_pixels.len() >= v => v,
        _ => return false,
    };
    if mvp16.len() < 16 || rot_mat9.len() < 9 || light_dir3.len() < 3 {
        return false;
    }
    let vert_count = positions.len() / 3;
    if vert_count == 0 || normals.len() < vert_count * 3 || indices.len() < 3 {
        out_pixels[..out_total].fill(0);
        return true;
    }

    let scale = if ssaa_scale >= 2 { 2usize } else { 1usize };
    let rw = match out_w.checked_mul(scale) {
        Some(v) => v,
        None => return false,
    };
    let rh = match out_h.checked_mul(scale) {
        Some(v) => v,
        None => return false,
    };
    let r_total = match rw.checked_mul(rh) {
        Some(v) if v > 0 => v,
        _ => return false,
    };

    let hw = rw as f32 * 0.5;
    let hh = rh as f32 * 0.5;

    // 1. Transform vertices & normals once (parallel for large meshes)
    let mut sx = vec![0.0_f32; vert_count];
    let mut sy = vec![0.0_f32; vert_count];
    let mut sz = vec![0.0_f32; vert_count];
    let mut sn = vec![[0.0_f32; 3]; vert_count];

    if vert_count >= 2048 {
        sx.par_iter_mut()
            .zip(sy.par_iter_mut())
            .zip(sz.par_iter_mut())
            .zip(sn.par_iter_mut())
            .enumerate()
            .for_each(|(i, (((ox, oy), oz), on))| {
                let b = i * 3;
                let (cx, cy, cz, cw) = xform_pos(mvp16, positions[b], positions[b + 1], positions[b + 2]);
                if cw.is_finite() && cw > 1e-4 && cx.is_finite() && cy.is_finite() && cz.is_finite() {
                    let inv_w = 1.0 / cw;
                    *ox = (cx * inv_w + 1.0) * hw;
                    *oy = (1.0 - cy * inv_w) * hh;
                    *oz = cz * inv_w;
                } else {
                    *ox = f32::NAN;
                    *oy = f32::NAN;
                    *oz = f32::NAN;
                }
                *on = xform_norm(rot_mat9, normals[b], normals[b + 1], normals[b + 2]);
            });
    } else {
        for i in 0..vert_count {
            let b = i * 3;
            let (cx, cy, cz, cw) = xform_pos(mvp16, positions[b], positions[b + 1], positions[b + 2]);
            if cw.is_finite() && cw > 1e-4 && cx.is_finite() && cy.is_finite() && cz.is_finite() {
                let inv_w = 1.0 / cw;
                sx[i] = (cx * inv_w + 1.0) * hw;
                sy[i] = (1.0 - cy * inv_w) * hh;
                sz[i] = cz * inv_w;
            } else {
                sx[i] = f32::NAN;
                sy[i] = f32::NAN;
                sz[i] = f32::NAN;
            }
            sn[i] = xform_norm(rot_mat9, normals[b], normals[b + 1], normals[b + 2]);
        }
    }

    // 2. Project & cull triangles, keeping screen bounds for band dispatch
    let tri_count = indices.len() / 3;
    let mut tris: Vec<ScreenTri> = Vec::with_capacity(tri_count);
    for t in 0..tri_count {
        let i0r = indices[t * 3];
        let i1r = indices[t * 3 + 1];
        let i2r = indices[t * 3 + 2];
        if i0r < 0 || i1r < 0 || i2r < 0 {
            continue;
        }
        let i0 = i0r as usize;
        let i1 = i1r as usize;
        let i2 = i2r as usize;
        if i0 >= vert_count || i1 >= vert_count || i2 >= vert_count {
            continue;
        }
        let (x0, y0, z0) = (sx[i0], sy[i0], sz[i0]);
        let (x1, y1, z1) = (sx[i1], sy[i1], sz[i1]);
        let (x2, y2, z2) = (sx[i2], sy[i2], sz[i2]);
        if !x0.is_finite() || !x1.is_finite() || !x2.is_finite() {
            continue;
        }

        let area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
        if !area.is_finite() {
            continue;
        }
        if backface_cull && area >= 0.0 {
            continue;
        }
        if area.abs() < 1e-4 {
            continue;
        }

        let min_xf = x0.min(x1).min(x2).floor();
        let max_xf = x0.max(x1).max(x2).ceil();
        let min_yf = y0.min(y1).min(y2).floor();
        let max_yf = y0.max(y1).max(y2).ceil();
        if max_xf < 0.0 || max_yf < 0.0 || min_xf >= rw as f32 || min_yf >= rh as f32 {
            continue;
        }

        tris.push(ScreenTri {
            x0,
            y0,
            z0,
            x1,
            y1,
            z1,
            x2,
            y2,
            z2,
            n0: sn[i0],
            n1: sn[i1],
            n2: sn[i2],
            inv_area: 1.0 / area,
            min_x: min_xf.max(0.0) as usize,
            max_x: (max_xf.min((rw - 1) as f32)) as usize,
            min_y: min_yf.max(0.0) as usize,
            max_y: (max_yf.min((rh - 1) as f32)) as usize,
            dx12: x2 - x1,
            dy12: y2 - y1,
            dx20: x0 - x2,
            dy20: y0 - y2,
            dx01: x1 - x0,
            dy01: y1 - y0,
        });
    }

    if tris.is_empty() {
        out_pixels[..out_total].fill(0);
        return true;
    }

    // 3. Allocate color buffer (either directly out_pixels when scale == 1 or SSAA scratch)
    let mut ss_color = if scale == 2 {
        vec![0_i32; r_total]
    } else {
        Vec::new()
    };
    let color_buf: &mut [i32] = if scale == 2 {
        &mut ss_color
    } else {
        &mut out_pixels[..out_total]
    };
    color_buf.fill(0);

    let pbr = PreparedPbr::new(
        light_dir3[0],
        light_dir3[1],
        light_dir3[2],
        material_ord,
        roughness,
        metallic,
        ambient,
        light_intensity,
    );
    let base_rgb = (base_color_argb as u32) & 0x00FF_FFFF;
    let raw_a = (base_color_argb as u32) >> 24;
    let base_a = if raw_a == 0 { 255 } else { raw_a };
    let band_h = 16usize;
    let num_bands = (rh + band_h - 1) / band_h;

    // Bin triangle indices into horizontal bands (O(T * touched_bands), ultra-fast)
    let mut bins: Vec<Vec<u32>> = vec![Vec::new(); num_bands];
    for (ti, tri) in tris.iter().enumerate() {
        let b0 = tri.min_y / band_h;
        let b1 = (tri.max_y / band_h).min(num_bands - 1);
        for bin in &mut bins[b0..=b1] {
            bin.push(ti as u32);
        }
    }

    // 4. Rasterize each horizontal band in parallel with local Z-buffer slice (L1/L2 cache resident)
    color_buf
        .par_chunks_mut(rw * band_h)
        .enumerate()
        .for_each(|(bi, band_px)| {
            let bin = &bins[bi];
            if bin.is_empty() {
                return;
            }
            let y_base = bi * band_h;
            let band_rows = band_px.len() / rw;
            let mut z_band = vec![f32::INFINITY; band_px.len()];

            for &ti in bin {
                let tri = &tris[ti as usize];
                let y0 = tri.min_y.max(y_base);
                let y1 = tri.max_y.min(y_base + band_rows - 1);
                // Edge function (P - v1) x (v2 - v1) at v0 equals -area, so flip when inv_area > 0.
                let flip = if tri.inv_area > 0.0 { -1.0_f32 } else { 1.0_f32 };

                let py_start = y0 as f32 + 0.5;
                let px_start = tri.min_x as f32 + 0.5;

                // Edge functions at (px_start, py_start)
                let mut w0_row = (px_start - tri.x1) * tri.dy12 - (py_start - tri.y1) * tri.dx12;
                let mut w1_row = (px_start - tri.x2) * tri.dy20 - (py_start - tri.y2) * tri.dx20;
                let mut w2_row = (px_start - tri.x0) * tri.dy01 - (py_start - tri.y0) * tri.dx01;

                // Orientation-normalized steps so inside test is always >= 0
                w0_row *= flip;
                w1_row *= flip;
                w2_row *= flip;
                let dw0_dx = tri.dy12 * flip;
                let dw1_dx = tri.dy20 * flip;
                let dw2_dx = tri.dy01 * flip;
                let dw0_dy = -tri.dx12 * flip;
                let dw1_dy = -tri.dx20 * flip;
                let dw2_dy = -tri.dx01 * flip;
                let abs_inv_area = tri.inv_area.abs();

                for y in y0..=y1 {
                    let row_off = (y - y_base) * rw;
                    let mut w0 = w0_row;
                    let mut w1 = w1_row;
                    let mut w2 = w2_row;

                    for x in tri.min_x..=tri.max_x {
                        if w0 >= 0.0 && w1 >= 0.0 && w2 >= 0.0 {
                            let b0 = w0 * abs_inv_area;
                            let b1 = w1 * abs_inv_area;
                            let b2 = w2 * abs_inv_area;
                            let z = b0 * tri.z0 + b1 * tri.z1 + b2 * tri.z2;
                            let idx = row_off + x;
                            if z < z_band[idx] {
                                z_band[idx] = z;
                                let nx = b0 * tri.n0[0] + b1 * tri.n1[0] + b2 * tri.n2[0];
                                let ny = b0 * tri.n0[1] + b1 * tri.n1[1] + b2 * tri.n2[1];
                                let nz = b0 * tri.n0[2] + b1 * tri.n1[2] + b2 * tri.n2[2];
                                let n_len_sq = nx * nx + ny * ny + nz * nz;
                                let (nnx, nny, nnz) = if n_len_sq > 1e-12 {
                                    let inv = 1.0 / n_len_sq.sqrt();
                                    (nx * inv, ny * inv, nz * inv)
                                } else {
                                    (0.0, 0.0, 1.0)
                                };
                                let (r, g, b) = pbr.evaluate(base_rgb, 1.0, nnx, nny, nnz);
                                band_px[idx] = ((base_a << 24)
                                    | ((r as u32) << 16)
                                    | ((g as u32) << 8)
                                    | (b as u32)) as i32;
                            }
                        }
                        w0 += dw0_dx;
                        w1 += dw1_dx;
                        w2 += dw2_dx;
                    }
                    w0_row += dw0_dy;
                    w1_row += dw1_dy;
                    w2_row += dw2_dy;
                }
            }
        });

    // 5. Parallel 2x2 alpha-weighted SSAA downsample when ssaa_scale == 2
    if scale == 2 {
        let ss_ref: &[i32] = &ss_color;
        out_pixels[..out_total]
            .par_chunks_mut(out_w)
            .enumerate()
            .for_each(|(y, out_row)| {
                let r0 = (y * 2) * rw;
                let r1 = r0 + rw;
                for (x, dst) in out_row.iter_mut().enumerate() {
                    let sx0 = x * 2;
                    let s0 = ss_ref[r0 + sx0] as u32;
                    let s1 = ss_ref[r0 + sx0 + 1] as u32;
                    let s2 = ss_ref[r1 + sx0] as u32;
                    let s3 = ss_ref[r1 + sx0 + 1] as u32;

                    let a0 = (s0 >> 24) & 0xFF;
                    let a1 = (s1 >> 24) & 0xFF;
                    let a2 = (s2 >> 24) & 0xFF;
                    let a3 = (s3 >> 24) & 0xFF;
                    let a_sum = a0 + a1 + a2 + a3;
                    if a_sum == 0 {
                        *dst = 0;
                        continue;
                    }
                    let r_acc = ((s0 >> 16) & 0xFF) * a0
                        + ((s1 >> 16) & 0xFF) * a1
                        + ((s2 >> 16) & 0xFF) * a2
                        + ((s3 >> 16) & 0xFF) * a3;
                    let g_acc = ((s0 >> 8) & 0xFF) * a0
                        + ((s1 >> 8) & 0xFF) * a1
                        + ((s2 >> 8) & 0xFF) * a2
                        + ((s3 >> 8) & 0xFF) * a3;
                    let b_acc = (s0 & 0xFF) * a0
                        + (s1 & 0xFF) * a1
                        + (s2 & 0xFF) * a2
                        + (s3 & 0xFF) * a3;

                    let oa = (a_sum + 2) >> 2;
                    let or = ((r_acc + a_sum / 2) / a_sum).min(255);
                    let og = ((g_acc + a_sum / 2) / a_sum).min(255);
                    let ob = ((b_acc + a_sum / 2) / a_sum).min(255);
                    *dst = ((oa << 24) | (or << 16) | (og << 8) | ob) as i32;
                }
            });
    }

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rasterizes_lit_quad_with_ssaa() {
        let positions = [
            -0.5, -0.5, 0.0, 0.5, -0.5, 0.0, 0.5, 0.5, 0.0, -0.5, 0.5, 0.0,
        ];
        let normals = [
            0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0,
        ];
        let indices = [0, 1, 2, 0, 2, 3];
        let mvp = [
            1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0,
        ];
        let rot = [1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0];
        let light = [0.2, -0.3, 0.9];
        let mut out = vec![0_i32; 32 * 32];
        assert!(rasterize_mesh_pbr(
            &positions,
            &normals,
            &indices,
            &mvp,
            &rot,
            &light,
            0xFF44AAFF_u32 as i32,
            1,
            0.25,
            0.2,
            0.35,
            1.0,
            32,
            32,
            2,
            false,
            &mut out,
        ));
        let center = out[16 * 32 + 16] as u32;
        assert_eq!(center >> 24, 255);
        assert_ne!(center & 0x00FF_FFFF, 0);
        assert_eq!(out[0], 0);
    }
}
