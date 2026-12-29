# `pixelvect_core` — Rust Native Compute Core for PixelVect Studio

Consolidated Rust `cdylib` (`libpixelvect_core.so`) accelerating PixelVect Studio's heaviest CPU & RAM bottlenecks using `rayon` multi-threading, zero-copy Android `libjnigraphics` bitmap pixel locking, and zero-GC native buffers.

## Modules

### Phase 1 — Core SIMD/Rayon Kernels
- **`guided_filter.rs`**: Parallel O(W×H) Summed Area Table Guided Image Filter for crisp hair/fur alpha matting.
- **`sdf_pbr.rs` (Stage 2)**: Parallel per-pixel PBR shading (GGX/Blinn-Phong, Fresnel rim, Clearcoat, Chrome, Glass, Gold, Clay, Matte) for 3D Balloon Inflate.
- **`gif_quant.rs` (Dither)**: Floyd-Steinberg error-diffusion dithering with a lazy 32K 15-bit LUT cache.
- **`photo_filters.rs`**: Parallel Unsharp Mask Sharpen, Directional Motion Blur, Radial Zoom Blur, deterministic Film Grain, and K-Means++ Color Quantization.

### Phase 2 — Zero-Copy RAM & Heavy Geometry
- **`android_bitmap.rs`**: Zero-copy `AndroidBitmap_lockPixels` / `AndroidBitmap_unlockPixels` (`libjnigraphics.so`) to process `ARGB_8888` Android Bitmaps in-place without JVM `getPixels`/`setPixels` `IntArray` allocations.
- **`sdf_pbr.rs` (Stage 1)**: Parallel exact 2-pass Meijster Euclidean Distance Transform + dome height gradients (`dhdx`, `dhdy`) + seam ambient occlusion (`seamAo`).
- **`bg_remove.rs`**: Full Chroma-Weighted CIE Lab Background Removal + border K-Means + 4-edge/seed-stroke BFS flood-fill + Guided Filter matting + edge halo spill decontamination.
- **`gif_quant.rs` (Palette & LZW)**: Adaptive 15-bit histogram Median-Cut 256-color palette builder and variable-bit-width GIF89a LZW sub-block encoder.
- **`poly_boolean.rs`**: Exact 2D polygon boolean kernel (`UNION`, `SUBTRACT`, `INTERSECT`, `EXCLUDE`) with collinear shared-edge tie-breaking.

### Phase 3 — High-ROI Vectorizer, Zero-Copy Retouch, PNG Adaptive Filter, Matte/Grading & Mesh
- **`vectorizer_trace.rs`**: 3×3 majority speckle denoising, 4-connected component labeling, hole-preserving directed grid boundary tracing, collinear pruning, and closed-loop Ramer-Douglas-Peucker simplification.
- **`retouch.rs`**: Zero-copy `libjnigraphics` Clone Stamp & luminance-matched Healing Brush, dirty-bounding-box parallel Liquify warp (Push/Twirl/Bloat/Pinch), and fast Magic Wand flood-fill/global selection.
- **`png_filter.rs`**: Parallel RFC-2083 adaptive per-scanline PNG filtering (`None`/`Sub`/`Up`/`Average`/`Paeth` via minimum-SAD scoring) + fused CMYK press soft-proofing across horizontal strips.
- **`color_matte.rs`**: Parallel fused RGB Tone Curves 256-LUT + Shadows/Midtones/Highlights Color Balance and Alpha/Inverted-Alpha/Luma/Inverted-Luma Track Matte Porter-Duff `SRC_OVER` compositing.
- **`mesh_gradient.rs`**: Parallel high-resolution 2D Shepard/RBF Gradient Mesh rasterizer (unlocks 256×256+ live meshes when native core is active).

### Stage 4 — Deep Vector Math, Parallel Mesh Warp & Procedural Brush Engine
- **`bezier_ops.rs`**: Corner-aware Schneider recursive least-squares cubic Bezier curve fitting (`fit_cubic_beziers_packed`) and exact Miter/Round/Bevel polygon offsetting (`offset_polygon_flat`).
- **`warp_mesh.rs`**: Rayon-parallel 2D Similarity Moving Least Squares (MLS) Puppet Warp grid solver (`deform_grid_mls_puppet`) and all-12-preset Envelope Distort grid evaluator (`deform_grid_envelope`).
- **`brush_engine.rs`**: Zero-copy `libjnigraphics` pressure/tilt-modulated procedural brush & Smudge dab engine (`apply_brush_dab_stroke_in_place`) and parallel multi-octave procedural value-noise grain generator (`synthesize_procedural_grain`).

### Stage 7 — Pre-Press CMYK Soft-Proof & TAC Preflight
- **`cmyk_lut.rs`**: Rayon-parallel coated-press GCR CMYK conversion (`rgb_to_coated_cmyk`), out-of-gamut detection, Total Area Coverage (`C + M + Y + K` up to 400%) calculation, and optional `>300% TAC` warning overlay tinting (`analyze_and_proof_cmyk_tac`).

## Building & Testing

Run host unit tests (all pure-Rust modules, `libjnigraphics` link automatically skipped on non-Android targets via `build.rs`):
```bash
cd rust/pixelvect_core
cargo test
```

Cross-compile for Android ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`) into `app/src/main/jniLibs`:
```bash
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../../app/src/main/jniLibs build --release
```
