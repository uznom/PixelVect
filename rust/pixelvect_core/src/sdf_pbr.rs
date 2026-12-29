use crate::simd_lut::{fast_pow_1_25, fast_pow_1_5, fast_specular_pow};
use rayon::prelude::*;

#[inline(always)]
fn normalize3(x: f32, y: f32, z: f32) -> (f32, f32, f32) {
    let len_sq = x * x + y * y + z * z;
    if len_sq > 1e-12 {
        let inv = 1.0 / len_sq.sqrt();
        (x * inv, y * inv, z * inv)
    } else {
        (0.0, 0.0, 1.0)
    }
}

/// Fast PBR shader shared by both SDF Balloon Inflate (`sdf_pbr`) and the pure-Rust
/// Z-buffered 3D triangle rasterizer (`mesh_raster`). Zero `powf()` calls per pixel.
#[inline]
#[allow(clippy::too_many_arguments)]
pub(crate) fn evaluate_pbr_scalar(
    base_rgb: u32,
    seam_ao: f32,
    nx: f32,
    ny: f32,
    nz: f32,
    lx: f32,
    ly: f32,
    lz: f32,
    material_ord: i32,
    roughness: f32,
    metallic: f32,
    ambient: f32,
    light_intensity: f32,
) -> (u8, u8, u8) {
    let r = (((base_rgb >> 16) & 0xFF) as f32 * seam_ao).clamp(0.0, 255.0) * (1.0 / 255.0);
    let g = (((base_rgb >> 8) & 0xFF) as f32 * seam_ao).clamp(0.0, 255.0) * (1.0 / 255.0);
    let b = ((base_rgb & 0xFF) as f32 * seam_ao).clamp(0.0, 255.0) * (1.0 / 255.0);

    let n_dot_l = (nx * lx + ny * ly + nz * lz).max(0.0);
    let (hx, hy, hz) = normalize3(lx, ly, lz + 1.0);
    let n_dot_h = (nx * hx + ny * hy + nz * hz).max(0.0);
    let n_dot_v = nz.clamp(0.0, 1.0);
    let one_minus_v = 1.0 - n_dot_v;
    let fresnel = one_minus_v * one_minus_v * one_minus_v;

    let safe_rough = roughness.clamp(0.04, 1.0);
    let safe_metal = metallic.clamp(0.0, 1.0);
    let inv_r = 1.0 - safe_rough;
    let shininess = 2.0 + inv_r * inv_r * 96.0;
    let spec = fast_specular_pow(n_dot_h, shininess) * light_intensity;

    let (out_r, out_g, out_b) = match material_ord {
        // 0 = MATTE_CLAY
        0 => {
            let diff = (ambient + n_dot_l * 0.85 * light_intensity).clamp(0.15, 1.35);
            let soft_spec = spec * 0.14;
            (r * diff + soft_spec, g * diff + soft_spec, b * diff + soft_spec)
        }
        // 1 = GLOSSY_PLASTIC
        1 => {
            let diff = (ambient + n_dot_l * 0.82 * light_intensity).clamp(0.18, 1.35);
            let plastic_spec = spec * (0.65 + inv_r * 0.45) + fresnel * 0.24;
            (
                r * diff + plastic_spec,
                g * diff + plastic_spec,
                b * diff + plastic_spec,
            )
        }
        // 2 = METALLIC_CHROME
        2 => {
            let env_band = fast_pow_1_5(0.5 + 0.5 * (ny * 4.2 + nx * 2.1).sin());
            let sky_mix = (0.35 + env_band * 0.65) * (0.45 + n_dot_l * 0.55);
            let metal_spec = spec * (0.95 + safe_metal * 0.45) + fresnel * 0.42;
            let tint_mix = 1.0 - safe_metal * 0.72;
            (
                (0.86 * (1.0 - tint_mix) + r * tint_mix) * sky_mix + metal_spec,
                (0.91 * (1.0 - tint_mix) + g * tint_mix) * sky_mix + metal_spec,
                (0.98 * (1.0 - tint_mix) + b * tint_mix) * sky_mix + metal_spec,
            )
        }
        // 3 = BRUSHED_GOLD
        3 => {
            let env_band = fast_pow_1_25(0.5 + 0.5 * (nx * 3.8 - ny * 2.6).cos());
            let lum = (ambient + n_dot_l * 0.78 * light_intensity + env_band * 0.32).clamp(0.22, 1.45);
            let gold_spec = spec * 0.92 + fresnel * 0.28;
            (
                (0.96 * safe_metal + r * (1.0 - safe_metal)) * lum + gold_spec,
                (0.78 * safe_metal + g * (1.0 - safe_metal)) * lum + gold_spec * 0.88,
                (0.28 * safe_metal + b * (1.0 - safe_metal)) * lum + gold_spec * 0.45,
            )
        }
        // 4 = FROSTED_GLASS
        4 => {
            let diff = (ambient + 0.35 + n_dot_l * 0.55 * light_intensity).clamp(0.3, 1.3);
            let ice_rim = fresnel * 0.62;
            let glass_spec = spec * 0.85;
            (
                r * diff * 0.78 + 0.16 + glass_spec + ice_rim * 0.72,
                g * diff * 0.82 + 0.20 + glass_spec + ice_rim * 0.90,
                b * diff * 0.92 + 0.24 + glass_spec + ice_rim,
            )
        }
        // 5 = NEON_EMISSIVE
        _ => {
            let emissive_core = 0.78 + n_dot_v * 0.35;
            let rim_glow = fresnel * 0.65 + spec * 0.55;
            (
                r * emissive_core + rim_glow * (0.4 + r * 0.6),
                g * emissive_core + rim_glow * (0.4 + g * 0.6),
                b * emissive_core + rim_glow * (0.4 + b * 0.6),
            )
        }
    };

    (
        (out_r * 255.0).round().clamp(0.0, 255.0) as u8,
        (out_g * 255.0).round().clamp(0.0, 255.0) as u8,
        (out_b * 255.0).round().clamp(0.0, 255.0) as u8,
    )
}

#[inline]
#[allow(clippy::too_many_arguments)]
fn evaluate_pbr(
    base_rgb: u32,
    seam_ao: f32,
    nx: f32,
    ny: f32,
    nz: f32,
    lx: f32,
    ly: f32,
    lz: f32,
    material_ord: i32,
    roughness: f32,
    metallic: f32,
    ambient: f32,
    light_intensity: f32,
) -> (u8, u8, u8) {
    evaluate_pbr_scalar(
        base_rgb,
        seam_ao,
        nx,
        ny,
        nz,
        lx,
        ly,
        lz,
        material_ord,
        roughness,
        metallic,
        ambient,
        light_intensity,
    )
}

/// Parallel Stage-2 3D Balloon Inflate normal-map PBR shader.
#[allow(clippy::too_many_arguments)]
pub fn render_sdf_inflate_pbr(
    mask_alpha: &[i32],
    albedo_rgb: &[i32],
    dhdx: &[f32],
    dhdy: &[f32],
    seam_ao: &[f32],
    bmp_w: usize,
    bmp_h: usize,
    rot_mat9: &[f32],
    light_dir3: &[f32],
    material_ord: i32,
    roughness: f32,
    metallic: f32,
    ambient: f32,
    light_intensity: f32,
    showing_back: bool,
    out_pixels: &mut [i32],
) -> bool {
    let total = match bmp_w.checked_mul(bmp_h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if mask_alpha.len() < total
        || albedo_rgb.len() < total
        || dhdx.len() < total
        || dhdy.len() < total
        || seam_ao.len() < total
        || out_pixels.len() < total
        || rot_mat9.len() < 9
        || light_dir3.len() < 3
    {
        return false;
    }

    let (m00, m01, m02) = (rot_mat9[0], rot_mat9[1], rot_mat9[2]);
    let (m10, m11, m12) = (rot_mat9[3], rot_mat9[4], rot_mat9[5]);
    let (m20, m21, m22) = (rot_mat9[6], rot_mat9[7], rot_mat9[8]);
    let (lx, ly, lz) = (light_dir3[0], light_dir3[1], light_dir3[2]);
    let z_sign = if showing_back { -1.0_f32 } else { 1.0_f32 };

    out_pixels[..total]
        .par_chunks_mut(bmp_w)
        .enumerate()
        .for_each(|(y, out_row)| {
            if y == 0 || y + 1 >= bmp_h {
                out_row.fill(0);
                return;
            }
            let row = y * bmp_w;
            out_row[0] = 0;
            if bmp_w > 1 {
                out_row[bmp_w - 1] = 0;
            }
            for x in 1..(bmp_w.saturating_sub(1)) {
                let idx = row + x;
                let a = mask_alpha[idx];
                if a < 4 {
                    out_row[x] = 0;
                    continue;
                }
                let (lnx, lny, lnz) = normalize3(-dhdx[idx], -dhdy[idx], 1.15 * z_sign);
                let tx = m00 * lnx + m01 * lny + m02 * lnz;
                let ty = m10 * lnx + m11 * lny + m12 * lnz;
                let tz = m20 * lnx + m21 * lny + m22 * lnz;
                let (wnx, wny, wnz) = if showing_back {
                    normalize3(tx, ty, tz.abs())
                } else {
                    normalize3(tx, ty, tz)
                };

                let (r, g, b) = evaluate_pbr(
                    albedo_rgb[idx] as u32,
                    seam_ao[idx],
                    wnx,
                    wny,
                    wnz,
                    lx,
                    ly,
                    lz,
                    material_ord,
                    roughness,
                    metallic,
                    ambient,
                    light_intensity,
                );
                let a_clamped = a.clamp(0, 255) as u32;
                let argb = (a_clamped << 24) | ((r as u32) << 16) | ((g as u32) << 8) | (b as u32);
                out_row[x] = argb as i32;
            }
        });

    true
}

/// Stage-1 rotation-invariant exact 2-pass Meijster Euclidean Distance Transform (EDT)
/// computing dome height slopes (`dhdx`, `dhdy`) and contact `seam_ao` in parallel.
pub fn compute_sdf_geometry_field(
    mask_alpha: &[i32],
    bmp_w: usize,
    bmp_h: usize,
    inflate_volume: f32,
    out_dhdx: &mut [f32],
    out_dhdy: &mut [f32],
    out_seam_ao: &mut [f32],
) -> bool {
    let total = match bmp_w.checked_mul(bmp_h) {
        Some(v) if v > 0 => v,
        _ => return false,
    };
    if mask_alpha.len() < total
        || out_dhdx.len() < total
        || out_dhdy.len() < total
        || out_seam_ao.len() < total
    {
        return false;
    }

    let inf = ((bmp_w + bmp_h) as i32).saturating_mul((bmp_w + bmp_h) as i32);

    // Pass 1: Transpose mask into column-major layout for 100% lock-free parallel vertical EDT
    let mut g_col = vec![0_i32; total];
    g_col
        .par_chunks_mut(bmp_h)
        .enumerate()
        .for_each(|(x, col)| {
            let mut d = if mask_alpha[x] < 128 { 0 } else { inf };
            col[0] = d;
            for y in 1..bmp_h {
                d = if mask_alpha[y * bmp_w + x] < 128 {
                    0
                } else {
                    inf.min(col[y - 1] + 1)
                };
                col[y] = d;
            }
            if bmp_h >= 2 {
                for y in (0..=(bmp_h - 2)).rev() {
                    let below = col[y + 1] + 1;
                    if below < col[y] {
                        col[y] = below;
                    }
                }
            }
        });

    // Transpose column-major `g_col` back to row-major `g` in parallel for L1-friendly Pass 2
    let mut g = vec![0_i32; total];
    let g_col_ref: &[i32] = &g_col;
    g.par_chunks_mut(bmp_w).enumerate().for_each(|(y, g_row)| {
        for (x, slot) in g_row.iter_mut().enumerate() {
            *slot = g_col_ref[x * bmp_h + y];
        }
    });
    drop(g_col);

    // Pass 2: Band-parallel horizontal Meijster parabolic lower-envelope scan (reusing scratch)
    let mut dist = vec![0.0_f32; total];
    let g_ref: &[i32] = &g;
    let rows_per_band = (bmp_h / rayon::current_num_threads().max(1)).clamp(4, 32);
    dist.par_chunks_mut(bmp_w * rows_per_band)
        .enumerate()
        .for_each(|(band_idx, dist_band)| {
            let y_start = band_idx * rows_per_band;
            let band_rows = dist_band.len() / bmp_w;
            let mut s_arr = vec![0_usize; bmp_w];
            let mut t_arr = vec![0_i64; bmp_w];

            for local_y in 0..band_rows {
                let y = y_start + local_y;
                let row_off = y * bmp_w;
                let dist_row = &mut dist_band[local_y * bmp_w..(local_y + 1) * bmp_w];
                let mut q: isize = 0;
                s_arr[0] = 0;
                t_arr[0] = 0;

                for u in 1..bmp_w {
                    let gu = g_ref[row_off + u] as i64;
                    let gu_sq = gu * gu;
                    let u64v = u as i64;
                    while q >= 0 {
                        let sq = s_arr[q as usize] as i64;
                        let tq = t_arr[q as usize];
                        let gsq = g_ref[row_off + sq as usize] as i64;
                        let gsq_sq = gsq * gsq;
                        let lhs = (tq - sq) * (tq - sq) + gsq_sq;
                        let rhs = (tq - u64v) * (tq - u64v) + gu_sq;
                        if lhs > rhs {
                            q -= 1;
                        } else {
                            break;
                        }
                    }
                    if q < 0 {
                        q = 0;
                        s_arr[0] = u;
                        t_arr[0] = 0;
                    } else {
                        let sq = s_arr[q as usize] as i64;
                        let gsq = g_ref[row_off + sq as usize] as i64;
                        let num = u64v * u64v - sq * sq + gu * gu - gsq * gsq;
                        let den = 2 * (u64v - sq);
                        let sep = if den > 0 { num / den + 1 } else { bmp_w as i64 };
                        if sep < bmp_w as i64 {
                            q += 1;
                            s_arr[q as usize] = u;
                            t_arr[q as usize] = sep.max(0);
                        }
                    }
                }

                for u in (0..bmp_w).rev() {
                    while q > 0 && (u as i64) < t_arr[q as usize] {
                        q -= 1;
                    }
                    let sq = s_arr[q as usize];
                    let dx = (u as f32) - (sq as f32);
                    let dy = g_ref[row_off + sq] as f32;
                    dist_row[u] = (dx * dx + dy * dy).sqrt();
                }
            }
        });

    let max_dist = dist
        .par_iter()
        .cloned()
        .reduce(|| 1.0_f32, f32::max)
        .max(1.0);
    let height_scale = max_dist * (0.85 * inflate_volume.clamp(0.1, 1.5));

    let mut heights = vec![0.0_f32; total];
    heights
        .par_iter_mut()
        .zip(out_seam_ao[..total].par_iter_mut())
        .enumerate()
        .for_each(|(i, (h_out, ao_out))| {
            let d = dist[i];
            if d > 0.0 {
                let u = (d / max_dist).clamp(0.0, 1.0);
                let inv = 1.0 - u;
                let dome = (1.0 - inv * inv).clamp(0.0, 1.0).sqrt();
                *h_out = dome * height_scale;
                *ao_out = (0.76 + 0.24 * u.sqrt()).clamp(0.7, 1.0);
            } else {
                *h_out = 0.0;
                *ao_out = 0.76;
            }
        });

    out_dhdx[..total].fill(0.0);
    out_dhdy[..total].fill(0.0);
    let heights_ref: &[f32] = &heights;
    out_dhdx[..total]
        .par_chunks_mut(bmp_w)
        .zip(out_dhdy[..total].par_chunks_mut(bmp_w))
        .enumerate()
        .for_each(|(y, (dx_row, dy_row))| {
            if y == 0 || y + 1 >= bmp_h {
                return;
            }
            let row = y * bmp_w;
            for x in 1..(bmp_w.saturating_sub(1)) {
                let idx = row + x;
                if mask_alpha[idx] < 4 {
                    continue;
                }
                dx_row[x] = (heights_ref[idx + 1] - heights_ref[idx - 1]) * 0.5;
                dy_row[x] = (heights_ref[idx + bmp_w] - heights_ref[idx - bmp_w]) * 0.5;
            }
        });

    true
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn renders_non_zero_lit_pixels_for_inflated_dome() {
        let w = 16;
        let h = 16;
        let n = w * h;
        let mask = vec![255_i32; n];
        let albedo = vec![0xFF3366FF_u32 as i32; n];
        let dhdx = vec![0.25_f32; n];
        let dhdy = vec![-0.25_f32; n];
        let ao = vec![0.95_f32; n];
        let rot = [1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0];
        let light = [0.3, -0.4, 0.86];
        let mut out = vec![0_i32; n];

        assert!(render_sdf_inflate_pbr(
            &mask, &albedo, &dhdx, &dhdy, &ao, w, h, &rot, &light, 1, 0.25, 0.1, 0.35, 1.0,
            false, &mut out
        ));
        let center = out[8 * w + 8] as u32;
        assert_eq!(center >> 24, 255);
        assert!((center & 0x00FFFFFF) != 0);
    }

    #[test]
    fn stage1_sdf_computes_symmetric_slopes_on_circle() {
        let w = 32;
        let h = 32;
        let mut mask = vec![0_i32; w * h];
        for y in 0..h {
            for x in 0..w {
                let dx = x as f32 - 16.0;
                let dy = y as f32 - 16.0;
                if dx * dx + dy * dy <= 100.0 {
                    mask[y * w + x] = 255;
                }
            }
        }
        let mut dhdx = vec![0.0_f32; w * h];
        let mut dhdy = vec![0.0_f32; w * h];
        let mut ao = vec![0.0_f32; w * h];
        assert!(compute_sdf_geometry_field(
            &mask, w, h, 0.8, &mut dhdx, &mut dhdy, &mut ao
        ));
        // Left of center slopes upward (+x), right of center slopes downward (-x)
        assert!(dhdx[16 * w + 10] > 0.0);
        assert!(dhdx[16 * w + 22] < 0.0);
        assert!(ao[16 * w + 16] > ao[16 * w + 7]);
    }
}
