//! Stage 7 Pre-Press CMYK 3D-LUT Soft-Proof & Total Ink Coverage (TAC) Preflight Engine.
//!
//! Computes physically-grounded GCR (Gray Component Replacement) coated-press CMYK
//! ink densities, out-of-gamut detection, Total Area Coverage (`C + M + Y + K` up to 400%),
//! optional >TAC warning overlay tinting, and soft-proofed sRGB output in parallel via Rayon.

use rayon::prelude::*;

/// Output metrics produced by [`analyze_and_proof_cmyk_tac`].
#[derive(Debug, Clone, Copy, Default)]
pub struct CmykTacStats {
    pub max_tac_percent: f32,
    pub over_limit_pixels: u32,
    pub out_of_gamut_pixels: u32,
    pub opaque_pixels: u32,
}

/// Converts normalized sRGB (0..1) into coated-press CMYK (0..1 each) with GCR black
/// generation and returns `(c, m, y, k, tac_percent, is_out_of_gamut)`.
#[inline]
pub fn rgb_to_coated_cmyk(r: f32, g: f32, b: f32) -> (f32, f32, f32, f32, f32, bool) {
    let raw_c = 1.0 - r;
    let raw_m = 1.0 - g;
    let raw_y = 1.0 - b;
    let min_cmy = raw_c.min(raw_m).min(raw_y);

    // Medium GCR curve (~65% neutral black replacement) typical of ISO Coated v2 / FOGRA39
    let k = (min_cmy * 0.85).clamp(0.0, 0.96);
    let denom = (1.0 - k * 0.65).max(0.05);
    let c = ((raw_c - k * 0.65) / denom).clamp(0.0, 1.0);
    let m = ((raw_m - k * 0.65) / denom).clamp(0.0, 1.0);
    let y = ((raw_y - k * 0.65) / denom).clamp(0.0, 1.0);

    // Deep saturated primaries & bright electric blues/greens exceed coated press gamut
    let max_rgb = r.max(g).max(b);
    let min_rgb = r.min(g).min(b);
    let sat = if max_rgb > 1e-4 {
        (max_rgb - min_rgb) / max_rgb
    } else {
        0.0
    };
    let is_electric_neon = sat > 0.82 && max_rgb > 0.72 && (g > 0.82 || b > 0.85);
    let tac_percent = (c + m + y + k) * 100.0;

    (c, m, y, k, tac_percent, is_electric_neon)
}

/// Re-synthesizes coated-paper soft-proof sRGB from CMYK ink channels (paper white + dot gain).
#[inline]
pub fn cmyk_to_soft_proof_rgb(c: f32, m: f32, y: f32, k: f32) -> (u8, u8, u8) {
    // Coated press primaries attenuation (realistic cyan/magenta/yellow ink absorption + 4% black point lift)
    let r_lin = (1.0 - (c * 0.86 + m * 0.10 + y * 0.02 + k * 0.92).min(1.0)).max(0.0) * 0.96 + 0.03;
    let g_lin = (1.0 - (c * 0.14 + m * 0.82 + y * 0.06 + k * 0.92).min(1.0)).max(0.0) * 0.95 + 0.03;
    let b_lin = (1.0 - (c * 0.04 + m * 0.22 + y * 0.84 + k * 0.91).min(1.0)).max(0.0) * 0.93 + 0.035;

    let r = (r_lin.clamp(0.0, 1.0) * 255.0).round() as u8;
    let g = (g_lin.clamp(0.0, 1.0) * 255.0).round() as u8;
    let b = (b_lin.clamp(0.0, 1.0) * 255.0).round() as u8;
    (r, g, b)
}

/// Analyzes ARGB pixel buffer for Total Ink Coverage (`tac_limit_percent`, default 300%)
/// and optionally writes soft-proofed CMYK pixels and/or magenta TAC warning overlay into `out_pixels`.
pub fn analyze_and_proof_cmyk_tac(
    src_pixels: &[i32],
    out_pixels: &mut [i32],
    tac_limit_percent: f32,
    apply_soft_proof: bool,
    highlight_over_tac: bool,
) -> CmykTacStats {
    let n = src_pixels.len().min(out_pixels.len());
    if n == 0 {
        return CmykTacStats::default();
    }
    let limit = tac_limit_percent.clamp(200.0, 380.0);

    let chunk_size = 4096;
    let stats_list: Vec<CmykTacStats> = src_pixels[..n]
        .par_chunks(chunk_size)
        .zip(out_pixels[..n].par_chunks_mut(chunk_size))
        .map(|(src_chunk, dst_chunk)| {
            let mut local = CmykTacStats::default();
            for (&px, out_px) in src_chunk.iter().zip(dst_chunk.iter_mut()) {
                let u = px as u32;
                let a = (u >> 24) & 0xFF;
                if a < 8 {
                    *out_px = px;
                    continue;
                }
                local.opaque_pixels += 1;
                let r = ((u >> 16) & 0xFF) as f32 / 255.0;
                let g = ((u >> 8) & 0xFF) as f32 / 255.0;
                let b = (u & 0xFF) as f32 / 255.0;

                let (c, m, y, k, tac, oog) = rgb_to_coated_cmyk(r, g, b);
                if tac > local.max_tac_percent {
                    local.max_tac_percent = tac;
                }
                let over_tac = tac > limit;
                if over_tac {
                    local.over_limit_pixels += 1;
                }
                if oog {
                    local.out_of_gamut_pixels += 1;
                }

                if highlight_over_tac && over_tac {
                    // Vivid pre-press magenta/red alert overlay blended at 75%
                    let sr = ((u >> 16) & 0xFF) as f32;
                    let sg = ((u >> 8) & 0xFF) as f32;
                    let sb = (u & 0xFF) as f32;
                    let nr = (sr * 0.25 + 255.0 * 0.75).round().clamp(0.0, 255.0) as u32;
                    let ng = (sg * 0.25 + 24.0 * 0.75).round().clamp(0.0, 255.0) as u32;
                    let nb = (sb * 0.25 + 96.0 * 0.75).round().clamp(0.0, 255.0) as u32;
                    *out_px = ((a << 24) | (nr << 16) | (ng << 8) | nb) as i32;
                } else if apply_soft_proof {
                    let (pr, pg, pb) = cmyk_to_soft_proof_rgb(c, m, y, k);
                    *out_px = ((a << 24) | ((pr as u32) << 16) | ((pg as u32) << 8) | (pb as u32)) as i32;
                } else {
                    *out_px = px;
                }
            }
            local
        })
        .collect();

    let mut total = CmykTacStats::default();
    for s in stats_list {
        if s.max_tac_percent > total.max_tac_percent {
            total.max_tac_percent = s.max_tac_percent;
        }
        total.over_limit_pixels += s.over_limit_pixels;
        total.out_of_gamut_pixels += s.out_of_gamut_pixels;
        total.opaque_pixels += s.opaque_pixels;
    }
    total
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rich_black_triggers_tac_warning_and_white_stays_zero() {
        let rich_black = 0xFF020202_u32 as i32;
        let pure_white = 0xFFFFFFFF_u32 as i32;
        let neon_cyan = 0xFF00FFFF_u32 as i32;
        let src = vec![rich_black, pure_white, neon_cyan];
        let mut out = vec![0_i32; 3];

        let stats = analyze_and_proof_cmyk_tac(&src, &mut out, 280.0, true, true);
        assert_eq!(stats.opaque_pixels, 3);
        assert!(stats.max_tac_percent > 280.0, "Expected rich black TAC > 280, got {}", stats.max_tac_percent);
        assert_eq!(stats.over_limit_pixels, 1);
        assert!(stats.out_of_gamut_pixels >= 1);
        // Over-limit pixel should be highlighted in magenta/red alert
        let alert_r = ((out[0] as u32) >> 16) & 0xFF;
        assert!(alert_r > 180);
    }
}
