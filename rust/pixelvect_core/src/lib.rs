pub mod android_bitmap;
pub mod bezier_ops;
pub mod bg_remove;
pub mod brush_engine;
pub mod cmyk_lut;
pub mod color_matte;
pub mod creative_filters;
pub mod export_codecs;
pub mod gif_quant;
pub mod guided_filter;
pub mod live_hsl;
pub mod mesh_gradient;
pub mod mesh_raster;
pub mod photo_filters;
pub mod png_filter;
pub mod poly_boolean;
pub mod retouch;
pub mod sdf_pbr;
pub mod simd_lut;
pub mod vectorizer_trace;
pub mod warp_mesh;

use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray, JObject};
use jni::sys::{jboolean, jbyteArray, jfloat, jfloatArray, jint, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

macro_rules! check_arr_len {
    ($env:expr, $arr:expr, $min:expr) => {
        matches!($env.get_array_length($arr), Ok(l) if l >= 0 && (l as usize) >= $min)
    };
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeVersionInfo<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let ver = format!(
            "pixelvect_core v{} (rayon+neon+jnigraphics+full)",
            env!("CARGO_PKG_VERSION")
        );
        env.new_string(ver)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut())
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeGuidedFilterAlpha<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    guide_i: JFloatArray<'local>,
    src_p: JFloatArray<'local>,
    w: jint,
    h: jint,
    radius: jint,
    eps: jfloat,
    out_alpha: JFloatArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return false;
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &guide_i, n)
            || !check_arr_len!(env, &src_p, n)
            || !check_arr_len!(env, &out_alpha, n)
        {
            return false;
        }
        let mut g_buf = vec![0.0_f32; n];
        let mut p_buf = vec![0.0_f32; n];
        let mut o_buf = vec![0.0_f32; n];

        if env.get_float_array_region(&guide_i, 0, &mut g_buf).is_err() {
            return false;
        }
        if env.get_float_array_region(&src_p, 0, &mut p_buf).is_err() {
            return false;
        }

        let ran = guided_filter::guided_filter_alpha(
            &g_buf,
            &p_buf,
            wu,
            hu,
            radius.max(1) as usize,
            eps,
            &mut o_buf,
        );
        if !ran {
            return false;
        }
        env.set_float_array_region(&out_alpha, 0, &o_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeComputeSdfGeometryField<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    mask_alpha: JIntArray<'local>,
    bmp_w: jint,
    bmp_h: jint,
    inflate_volume: jfloat,
    out_dhdx: JFloatArray<'local>,
    out_dhdy: JFloatArray<'local>,
    out_seam_ao: JFloatArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if bmp_w <= 0 || bmp_h <= 0 {
            return false;
        }
        let wu = bmp_w as usize;
        let hu = bmp_h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &mask_alpha, n)
            || !check_arr_len!(env, &out_dhdx, n)
            || !check_arr_len!(env, &out_dhdy, n)
            || !check_arr_len!(env, &out_seam_ao, n)
        {
            return false;
        }
        let mut mask_buf = vec![0_i32; n];
        let mut dhdx_buf = vec![0.0_f32; n];
        let mut dhdy_buf = vec![0.0_f32; n];
        let mut ao_buf = vec![0.0_f32; n];

        if env.get_int_array_region(&mask_alpha, 0, &mut mask_buf).is_err() {
            return false;
        }
        if !sdf_pbr::compute_sdf_geometry_field(
            &mask_buf,
            wu,
            hu,
            inflate_volume,
            &mut dhdx_buf,
            &mut dhdy_buf,
            &mut ao_buf,
        ) {
            return false;
        }
        env.set_float_array_region(&out_dhdx, 0, &dhdx_buf).is_ok()
            && env.set_float_array_region(&out_dhdy, 0, &dhdy_buf).is_ok()
            && env.set_float_array_region(&out_seam_ao, 0, &ao_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeRenderSdfInflatePbr<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    mask_alpha: JIntArray<'local>,
    albedo_rgb: JIntArray<'local>,
    dhdx: JFloatArray<'local>,
    dhdy: JFloatArray<'local>,
    seam_ao: JFloatArray<'local>,
    bmp_w: jint,
    bmp_h: jint,
    rot_mat9: JFloatArray<'local>,
    light_dir3: JFloatArray<'local>,
    material_ord: jint,
    roughness: jfloat,
    metallic: jfloat,
    ambient: jfloat,
    light_intensity: jfloat,
    showing_back: jboolean,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if bmp_w <= 0 || bmp_h <= 0 {
            return false;
        }
        let wu = bmp_w as usize;
        let hu = bmp_h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };

        if !check_arr_len!(env, &mask_alpha, n)
            || !check_arr_len!(env, &albedo_rgb, n)
            || !check_arr_len!(env, &dhdx, n)
            || !check_arr_len!(env, &dhdy, n)
            || !check_arr_len!(env, &seam_ao, n)
            || !check_arr_len!(env, &rot_mat9, 9)
            || !check_arr_len!(env, &light_dir3, 3)
            || !check_arr_len!(env, &out_pixels, n)
        {
            return false;
        }

        let mut mask_buf = vec![0_i32; n];
        let mut albedo_buf = vec![0_i32; n];
        let mut dhdx_buf = vec![0.0_f32; n];
        let mut dhdy_buf = vec![0.0_f32; n];
        let mut ao_buf = vec![0.0_f32; n];
        let mut rot_buf = [0.0_f32; 9];
        let mut light_buf = [0.0_f32; 3];
        let mut out_buf = vec![0_i32; n];

        if env.get_int_array_region(&mask_alpha, 0, &mut mask_buf).is_err()
            || env.get_int_array_region(&albedo_rgb, 0, &mut albedo_buf).is_err()
            || env.get_float_array_region(&dhdx, 0, &mut dhdx_buf).is_err()
            || env.get_float_array_region(&dhdy, 0, &mut dhdy_buf).is_err()
            || env.get_float_array_region(&seam_ao, 0, &mut ao_buf).is_err()
            || env.get_float_array_region(&rot_mat9, 0, &mut rot_buf).is_err()
            || env.get_float_array_region(&light_dir3, 0, &mut light_buf).is_err()
        {
            return false;
        }

        let ran = sdf_pbr::render_sdf_inflate_pbr(
            &mask_buf,
            &albedo_buf,
            &dhdx_buf,
            &dhdy_buf,
            &ao_buf,
            wu,
            hu,
            &rot_buf,
            &light_buf,
            material_ord,
            roughness,
            metallic,
            ambient,
            light_intensity,
            showing_back != 0,
            &mut out_buf,
        );
        if !ran {
            return false;
        }
        env.set_int_array_region(&out_pixels, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeQuantizeFloydSteinberg<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    width: jint,
    height: jint,
    palette_rgb: JIntArray<'local>,
    out_indices: JByteArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if width <= 0 || height <= 0 {
            return false;
        }
        let wu = width as usize;
        let hu = height as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &pixels, n)
            || !check_arr_len!(env, &palette_rgb, 256)
            || !check_arr_len!(env, &out_indices, n)
        {
            return false;
        }
        let mut px_buf = vec![0_i32; n];
        let mut pal_buf = [0_i32; 256];
        let mut out_buf = vec![0_i8; n];

        if env.get_int_array_region(&pixels, 0, &mut px_buf).is_err()
            || env.get_int_array_region(&palette_rgb, 0, &mut pal_buf).is_err()
        {
            return false;
        }
        if !gif_quant::quantize_floyd_steinberg(&px_buf, wu, hu, &pal_buf, &mut out_buf) {
            return false;
        }
        env.set_byte_array_region(&out_indices, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeBuildMedianCut256Palette<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    packed_pixels: JIntArray<'local>,
    out_palette_768: JByteArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&packed_pixels) {
            Ok(v) if v > 0 => v as usize,
            _ => return false,
        };
        if !check_arr_len!(env, &out_palette_768, 768) {
            return false;
        }
        let mut px_buf = vec![0_i32; len];
        if env.get_int_array_region(&packed_pixels, 0, &mut px_buf).is_err() {
            return false;
        }
        let mut pal_buf = [0_i8; 768];
        if !gif_quant::build_median_cut_256_palette(&px_buf, &mut pal_buf) {
            return false;
        }
        env.set_byte_array_region(&out_palette_768, 0, &pal_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeEncodeGifLzw<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    indices: JByteArray<'local>,
    min_code_size: jint,
) -> jbyteArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&indices) {
            Ok(v) if v >= 0 => v as usize,
            _ => return std::ptr::null_mut(),
        };
        let mut idx_buf = vec![0_i8; len];
        if len > 0 && env.get_byte_array_region(&indices, 0, &mut idx_buf).is_err() {
            return std::ptr::null_mut();
        }
        let encoded = gif_quant::encode_gif_lzw(&idx_buf, min_code_size.clamp(2, 8) as u8);
        match env.byte_array_from_slice(&encoded) {
            Ok(arr) => arr.into_raw(),
            Err(_) => std::ptr::null_mut(),
        }
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyExtraPhotoFilters<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    w: jint,
    h: jint,
    sharpen_amount: jfloat,
    motion_blur_radius: jfloat,
    motion_blur_angle: jfloat,
    radial_blur_amount: jfloat,
    grain_amount: jfloat,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return false;
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &pixels, n) || !check_arr_len!(env, &out_pixels, n) {
            return false;
        }
        let mut px_buf = vec![0_i32; n];
        let mut out_buf = vec![0_i32; n];

        if env.get_int_array_region(&pixels, 0, &mut px_buf).is_err() {
            return false;
        }
        let ran = photo_filters::apply_extra_photo_filters(
            &px_buf,
            wu,
            hu,
            sharpen_amount,
            motion_blur_radius,
            motion_blur_angle,
            radial_blur_amount,
            grain_amount,
            &mut out_buf,
        );
        if !ran {
            return false;
        }
        env.set_int_array_region(&out_pixels, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

/// Zero-copy Android `ARGB_8888` Bitmap entrypoint via `libjnigraphics.so` (`AndroidBitmap_lockPixels`).
#[no_mangle]
#[allow(clippy::too_many_arguments, unused_variables)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyExtraPhotoFiltersBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    sharpen_amount: jfloat,
    motion_blur_radius: jfloat,
    motion_blur_angle: jfloat,
    radial_blur_amount: jfloat,
    grain_amount: jfloat,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                let mut out_buf = vec![0_i32; w * h];
                if !photo_filters::apply_extra_photo_filters(
                    pixels,
                    w,
                    h,
                    sharpen_amount,
                    motion_blur_radius,
                    motion_blur_angle,
                    radial_blur_amount,
                    grain_amount,
                    &mut out_buf,
                ) {
                    return false;
                }
                pixels.copy_from_slice(&out_buf);
                true
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeRemoveBackgroundLab<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    w: jint,
    h: jint,
    sensitivity: jfloat,
    feather_px: jfloat,
    decontaminate: jfloat,
    keep_mask: JByteArray<'local>,
    remove_mask: JByteArray<'local>,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return false;
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &pixels, n)
            || !check_arr_len!(env, &keep_mask, n)
            || !check_arr_len!(env, &remove_mask, n)
            || !check_arr_len!(env, &out_pixels, n)
        {
            return false;
        }
        let mut px_buf = vec![0_i32; n];
        let mut keep_i8 = vec![0_i8; n];
        let mut rem_i8 = vec![0_i8; n];
        let mut out_buf = vec![0_i32; n];

        if env.get_int_array_region(&pixels, 0, &mut px_buf).is_err()
            || env.get_byte_array_region(&keep_mask, 0, &mut keep_i8).is_err()
            || env.get_byte_array_region(&remove_mask, 0, &mut rem_i8).is_err()
        {
            return false;
        }
        let keep_u8: &[u8] =
            unsafe { std::slice::from_raw_parts(keep_i8.as_ptr() as *const u8, keep_i8.len()) };
        let rem_u8: &[u8] =
            unsafe { std::slice::from_raw_parts(rem_i8.as_ptr() as *const u8, rem_i8.len()) };

        if !bg_remove::remove_background_lab(
            &px_buf,
            wu,
            hu,
            sensitivity,
            feather_px,
            decontaminate,
            keep_u8,
            rem_u8,
            &mut out_buf,
        ) {
            return false;
        }
        env.set_int_array_region(&out_pixels, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeKMeansQuantize<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    k: jint,
    out_palette: JIntArray<'local>,
) -> jint {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&pixels) {
            Ok(v) if v > 0 => v as usize,
            _ => return 0,
        };
        let out_len = match env.get_array_length(&out_palette) {
            Ok(v) if v > 0 => v as usize,
            _ => return 0,
        };
        let mut px_buf = vec![0_i32; len];
        if env.get_int_array_region(&pixels, 0, &mut px_buf).is_err() {
            return 0;
        }
        let mut pal_buf = vec![0_i32; out_len];
        let count = photo_filters::kmeans_quantize(&px_buf, k.max(2) as usize, &mut pal_buf);
        if count == 0 {
            return 0;
        }
        if env
            .set_int_array_region(&out_palette, 0, &pal_buf[..count])
            .is_err()
        {
            return 0;
        }
        count as jint
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeBooleanPolygonOp<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    poly_a_flat: JFloatArray<'local>,
    poly_b_flat: JFloatArray<'local>,
    op_code: jint,
) -> jfloatArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len_a = match env.get_array_length(&poly_a_flat) {
            Ok(v) if v >= 6 => v as usize,
            _ => return std::ptr::null_mut(),
        };
        let len_b = match env.get_array_length(&poly_b_flat) {
            Ok(v) if v >= 6 => v as usize,
            _ => return std::ptr::null_mut(),
        };
        let mut a_buf = vec![0.0_f32; len_a];
        let mut b_buf = vec![0.0_f32; len_b];
        if env.get_float_array_region(&poly_a_flat, 0, &mut a_buf).is_err()
            || env.get_float_array_region(&poly_b_flat, 0, &mut b_buf).is_err()
        {
            return std::ptr::null_mut();
        }
        let packed = poly_boolean::boolean_polygon_op(&a_buf, &b_buf, op_code);
        if packed.is_empty() {
            return std::ptr::null_mut();
        }
        match env.new_float_array(packed.len() as i32) {
            Ok(arr) => {
                if env.set_float_array_region(&arr, 0, &packed).is_ok() {
                    arr.into_raw()
                } else {
                    std::ptr::null_mut()
                }
            }
            Err(_) => std::ptr::null_mut(),
        }
    }))
    .unwrap_or(std::ptr::null_mut())
}

// -----------------------------------------------------------------------------
// PHASE 3: HIGH-ROI VECTORIZER, ZERO-COPY RETOUCH, PNG ADAPTIVE FILTER,
// FUSED COLOR GRADING + TRACK MATTE, AND HIGH-RES 2D MESH GRADIENT
// -----------------------------------------------------------------------------

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeTraceColorContours<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    labels: JIntArray<'local>,
    w: jint,
    h: jint,
    denoise: jboolean,
    min_component_pixels: jint,
    rdp_epsilon: jfloat,
    max_components: jint,
) -> jfloatArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return std::ptr::null_mut();
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return std::ptr::null_mut(),
        };
        if !check_arr_len!(env, &labels, n) {
            return std::ptr::null_mut();
        }
        let mut lbl_buf = vec![0_i32; n];
        if env.get_int_array_region(&labels, 0, &mut lbl_buf).is_err() {
            return std::ptr::null_mut();
        }
        let packed = vectorizer_trace::trace_color_contours_packed(
            &lbl_buf,
            wu,
            hu,
            denoise != 0,
            min_component_pixels.max(1) as usize,
            rdp_epsilon,
            max_components.clamp(1, 512) as usize,
        );
        if packed.is_empty() {
            return std::ptr::null_mut();
        }
        match env.new_float_array(packed.len() as i32) {
            Ok(arr) => {
                if env.set_float_array_region(&arr, 0, &packed).is_ok() {
                    arr.into_raw()
                } else {
                    std::ptr::null_mut()
                }
            }
            Err(_) => std::ptr::null_mut(),
        }
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeBilateralFilterArgb<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    w: jint,
    h: jint,
    strength: jfloat,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return 0;
        }
        let n = match (w as usize).checked_mul(h as usize) {
            Some(v) if v > 0 => v,
            _ => return 0,
        };
        if !check_arr_len!(env, &pixels, n) || !check_arr_len!(env, &out_pixels, n) {
            return 0;
        }
        let mut src = vec![0_i32; n];
        if env.get_int_array_region(&pixels, 0, &mut src).is_err() {
            return 0;
        }
        let filtered = vectorizer_trace::bilateral_denoise_argb(&src, w as usize, h as usize, strength);
        if env.set_int_array_region(&out_pixels, 0, &filtered).is_err() {
            return 0;
        }
        1
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeQuantizeOklabKMeans<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    k: jint,
    out_palette: JIntArray<'local>,
) -> jint {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&pixels) {
            Ok(v) if v > 0 => v as usize,
            _ => return 0,
        };
        let mut src = vec![0_i32; len];
        if env.get_int_array_region(&pixels, 0, &mut src).is_err() {
            return 0;
        }
        let pal = vectorizer_trace::quantize_palette_oklab(&src, k.clamp(2, 48) as usize);
        let max_out = env.get_array_length(&out_palette).unwrap_or(0).max(0) as usize;
        let count = pal.len().min(max_out);
        if count == 0 || env.set_int_array_region(&out_palette, 0, &pal[..count]).is_err() {
            return 0;
        }
        count as jint
    }))
    .unwrap_or(0)
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeTraceSubpixelContours<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    labels: JIntArray<'local>,
    w: jint,
    h: jint,
    min_component_pixels: jint,
    smooth_passes: jint,
    corner_deg: jfloat,
    rdp_micro_epsilon: jfloat,
    max_components: jint,
) -> jfloatArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return std::ptr::null_mut();
        }
        let n = match (w as usize).checked_mul(h as usize) {
            Some(v) if v > 0 => v,
            _ => return std::ptr::null_mut(),
        };
        if !check_arr_len!(env, &labels, n) {
            return std::ptr::null_mut();
        }
        let mut lbl_buf = vec![0_i32; n];
        if env.get_int_array_region(&labels, 0, &mut lbl_buf).is_err() {
            return std::ptr::null_mut();
        }
        let packed = vectorizer_trace::trace_subpixel_contours_packed(
            &lbl_buf,
            w as usize,
            h as usize,
            min_component_pixels.max(1) as usize,
            smooth_passes.clamp(0, 3) as usize,
            corner_deg,
            rdp_micro_epsilon,
            max_components.clamp(1, 1024) as usize,
        );
        if packed.is_empty() {
            return std::ptr::null_mut();
        }
        match env.new_float_array(packed.len() as i32) {
            Ok(arr) => {
                if env.set_float_array_region(&arr, 0, &packed).is_ok() {
                    arr.into_raw()
                } else {
                    std::ptr::null_mut()
                }
            }
            Err(_) => std::ptr::null_mut(),
        }
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
#[allow(clippy::too_many_arguments, unused_variables)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyCloneStampBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    pts_xy: JFloatArray<'local>,
    src_offset_x: jfloat,
    src_offset_y: jfloat,
    brush_radius_px: jfloat,
    hardness: jfloat,
    heal_blend: jboolean,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let len = match env.get_array_length(&pts_xy) {
                Ok(v) if v >= 2 => v as usize,
                _ => return false,
            };
            let mut pts = vec![0.0_f32; len];
            if env.get_float_array_region(&pts_xy, 0, &mut pts).is_err() {
                return false;
            }
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                retouch::apply_clone_stamp_stroke_in_place(
                    pixels,
                    w,
                    h,
                    &pts,
                    src_offset_x,
                    src_offset_y,
                    brush_radius_px,
                    hardness,
                    heal_blend != 0,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments, unused_variables)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyLiquifyBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    pts_xy: JFloatArray<'local>,
    mode_ord: jint,
    brush_radius_px: jfloat,
    strength: jfloat,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let len = match env.get_array_length(&pts_xy) {
                Ok(v) if v >= 2 => v as usize,
                _ => return false,
            };
            let mut pts = vec![0.0_f32; len];
            if env.get_float_array_region(&pts_xy, 0, &mut pts).is_err() {
                return false;
            }
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                retouch::apply_liquify_stroke_in_place(
                    pixels,
                    w,
                    h,
                    &pts,
                    mode_ord,
                    brush_radius_px,
                    strength,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeMagicWandMask<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    w: jint,
    h: jint,
    seed_x: jint,
    seed_y: jint,
    tolerance: jfloat,
    contiguous: jboolean,
    out_mask: JByteArray<'local>,
) -> jint {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return -1;
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return -1,
        };
        if !check_arr_len!(env, &pixels, n) || !check_arr_len!(env, &out_mask, n) {
            return -1;
        }
        let mut px_buf = vec![0_i32; n];
        if env.get_int_array_region(&pixels, 0, &mut px_buf).is_err() {
            return -1;
        }
        let mut mask_buf = vec![0_i8; n];
        let count = retouch::magic_wand_mask(
            &px_buf,
            wu,
            hu,
            seed_x.max(0) as usize,
            seed_y.max(0) as usize,
            tolerance,
            contiguous != 0,
            &mut mask_buf,
        );
        if env.set_byte_array_region(&out_mask, 0, &mask_buf).is_err() {
            return -1;
        }
        count as jint
    }))
    .unwrap_or(-1)
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeFilterPngStripAdaptive<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    width: jint,
    height: jint,
    cmyk_soft_proof: jboolean,
    prev_row_rgba_inout: JByteArray<'local>,
    out_filtered: JByteArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if width <= 0 || height <= 0 {
            return false;
        }
        let wu = width as usize;
        let hu = height as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        let row_bytes = match wu.checked_mul(4) {
            Some(v) => v,
            None => return false,
        };
        let out_len = match row_bytes.checked_add(1).and_then(|s| s.checked_mul(hu)) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &pixels, n)
            || !check_arr_len!(env, &prev_row_rgba_inout, row_bytes)
            || !check_arr_len!(env, &out_filtered, out_len)
        {
            return false;
        }
        let mut px_buf = vec![0_i32; n];
        let mut prev_i8 = vec![0_i8; row_bytes];
        if env.get_int_array_region(&pixels, 0, &mut px_buf).is_err()
            || env
                .get_byte_array_region(&prev_row_rgba_inout, 0, &mut prev_i8)
                .is_err()
        {
            return false;
        }
        let prev_u8: &mut [u8] =
            unsafe { std::slice::from_raw_parts_mut(prev_i8.as_mut_ptr() as *mut u8, prev_i8.len()) };
        let mut out_u8 = vec![0_u8; out_len];
        if !png_filter::filter_png_strip_adaptive(
            &px_buf,
            wu,
            hu,
            cmyk_soft_proof != 0,
            prev_u8,
            &mut out_u8,
        ) {
            return false;
        }
        let out_i8: &[i8] =
            unsafe { std::slice::from_raw_parts(out_u8.as_ptr() as *const i8, out_u8.len()) };
        env.set_byte_array_region(&prev_row_rgba_inout, 0, &prev_i8)
            .is_ok()
            && env.set_byte_array_region(&out_filtered, 0, out_i8).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyColorGrading<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    count: jint,
    use_curves: jboolean,
    master_lut: JIntArray<'local>,
    red_lut: JIntArray<'local>,
    green_lut: JIntArray<'local>,
    blue_lut: JIntArray<'local>,
    use_balance: jboolean,
    balance_9: JFloatArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if count <= 0 {
            return false;
        }
        let n = count as usize;
        if !check_arr_len!(env, &pixels, n) {
            return false;
        }
        let mut px_buf = vec![0_i32; n];
        if env.get_int_array_region(&pixels, 0, &mut px_buf).is_err() {
            return false;
        }
        let mut m_lut = [0_i32; 256];
        let mut r_lut = [0_i32; 256];
        let mut g_lut = [0_i32; 256];
        let mut b_lut = [0_i32; 256];
        if use_curves != 0 {
            if !check_arr_len!(env, &master_lut, 256)
                || !check_arr_len!(env, &red_lut, 256)
                || !check_arr_len!(env, &green_lut, 256)
                || !check_arr_len!(env, &blue_lut, 256)
            {
                return false;
            }
            if env.get_int_array_region(&master_lut, 0, &mut m_lut).is_err()
                || env.get_int_array_region(&red_lut, 0, &mut r_lut).is_err()
                || env.get_int_array_region(&green_lut, 0, &mut g_lut).is_err()
                || env.get_int_array_region(&blue_lut, 0, &mut b_lut).is_err()
            {
                return false;
            }
        }
        let mut bal = [0.0_f32; 9];
        if use_balance != 0
            && (!check_arr_len!(env, &balance_9, 9)
                || env.get_float_array_region(&balance_9, 0, &mut bal).is_err())
        {
            return false;
        }
        if !color_matte::apply_color_grading_in_place(
            &mut px_buf,
            use_curves != 0,
            &m_lut,
            &r_lut,
            &g_lut,
            &b_lut,
            use_balance != 0,
            &[bal[0], bal[1], bal[2]],
            &[bal[3], bal[4], bal[5]],
            &[bal[6], bal[7], bal[8]],
        ) {
            return false;
        }
        env.set_int_array_region(&pixels, 0, &px_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeCompositeMatte<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    base_pixels: JIntArray<'local>,
    clip_pixels: JIntArray<'local>,
    mode_ord: jint,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let n = match env.get_array_length(&out_pixels) {
            Ok(v) if v > 0 => v as usize,
            _ => return false,
        };
        if !check_arr_len!(env, &base_pixels, n) || !check_arr_len!(env, &clip_pixels, n) {
            return false;
        }
        let mut base_buf = vec![0_i32; n];
        let mut clip_buf = vec![0_i32; n];
        let mut out_buf = vec![0_i32; n];
        if env.get_int_array_region(&base_pixels, 0, &mut base_buf).is_err()
            || env.get_int_array_region(&clip_pixels, 0, &mut clip_buf).is_err()
        {
            return false;
        }
        if !color_matte::composite_matte_in_place(&base_buf, &clip_buf, mode_ord, &mut out_buf) {
            return false;
        }
        env.set_int_array_region(&out_pixels, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeRasterizeMeshGradient<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    us: JFloatArray<'local>,
    vs: JFloatArray<'local>,
    colors: JIntArray<'local>,
    bmp_w: jint,
    bmp_h: jint,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if bmp_w <= 0 || bmp_h <= 0 {
            return false;
        }
        let wu = bmp_w as usize;
        let hu = bmp_h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        let pt_count = match env.get_array_length(&colors) {
            Ok(v) if v > 0 => v as usize,
            _ => return false,
        };
        if !check_arr_len!(env, &us, pt_count)
            || !check_arr_len!(env, &vs, pt_count)
            || !check_arr_len!(env, &out_pixels, n)
        {
            return false;
        }
        let mut u_buf = vec![0.0_f32; pt_count];
        let mut v_buf = vec![0.0_f32; pt_count];
        let mut c_buf = vec![0_i32; pt_count];
        let mut out_buf = vec![0_i32; n];
        if env.get_float_array_region(&us, 0, &mut u_buf).is_err()
            || env.get_float_array_region(&vs, 0, &mut v_buf).is_err()
            || env.get_int_array_region(&colors, 0, &mut c_buf).is_err()
        {
            return false;
        }
        if !mesh_gradient::rasterize_mesh_gradient(&u_buf, &v_buf, &c_buf, wu, hu, &mut out_buf) {
            return false;
        }
        env.set_int_array_region(&out_pixels, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);

    if ok { JNI_TRUE } else { JNI_FALSE }
}

// -----------------------------------------------------------------------------
// STAGE 4: CUBIC BEZIER FITTING & OFFSET PATH, PARALLEL PUPPET/ENVELOPE MESH,
// AND ZERO-COPY PROCEDURAL BRUSH / SMUDGE / GRAIN ENGINE
// -----------------------------------------------------------------------------

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeFitCubicBeziers<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pts_xy: JFloatArray<'local>,
    max_error: jfloat,
    closed: jboolean,
) -> jfloatArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&pts_xy) {
            Ok(v) if v >= 4 => v as usize,
            _ => return std::ptr::null_mut(),
        };
        let mut pts = vec![0.0_f32; len];
        if env.get_float_array_region(&pts_xy, 0, &mut pts).is_err() {
            return std::ptr::null_mut();
        }
        let packed = bezier_ops::fit_cubic_beziers_packed(&pts, max_error, closed != 0);
        if packed.is_empty() {
            return std::ptr::null_mut();
        }
        match env.new_float_array(packed.len() as i32) {
            Ok(arr) => {
                if env.set_float_array_region(&arr, 0, &packed).is_ok() {
                    arr.into_raw()
                } else {
                    std::ptr::null_mut()
                }
            }
            Err(_) => std::ptr::null_mut(),
        }
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeOffsetPolygon<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    poly_xy: JFloatArray<'local>,
    offset_px: jfloat,
    join_style: jint,
    miter_limit: jfloat,
) -> jfloatArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&poly_xy) {
            Ok(v) if v >= 6 => v as usize,
            _ => return std::ptr::null_mut(),
        };
        let mut poly = vec![0.0_f32; len];
        if env.get_float_array_region(&poly_xy, 0, &mut poly).is_err() {
            return std::ptr::null_mut();
        }
        let out = bezier_ops::offset_polygon_flat(&poly, offset_px, join_style, miter_limit);
        if out.is_empty() {
            return std::ptr::null_mut();
        }
        match env.new_float_array(out.len() as i32) {
            Ok(arr) => {
                if env.set_float_array_region(&arr, 0, &out).is_ok() {
                    arr.into_raw()
                } else {
                    std::ptr::null_mut()
                }
            }
            Err(_) => std::ptr::null_mut(),
        }
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeDeformGridMlsPuppet<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    w: jfloat,
    h: jfloat,
    cols: jint,
    rows: jint,
    pin_origins_xy: JFloatArray<'local>,
    pin_targets_xy: JFloatArray<'local>,
    pin_stiffnesses: JFloatArray<'local>,
    out_verts_xy: JFloatArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if cols <= 0 || rows <= 0 {
            return false;
        }
        let pin_count = match env.get_array_length(&pin_stiffnesses) {
            Ok(v) if v > 0 => v as usize,
            _ => return false,
        };
        let cu = cols as usize;
        let ru = rows as usize;
        let vert_floats = match (cu + 1).checked_mul(ru + 1).and_then(|v| v.checked_mul(2)) {
            Some(v) => v,
            None => return false,
        };
        let pin_xy_len = match pin_count.checked_mul(2) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &pin_origins_xy, pin_xy_len)
            || !check_arr_len!(env, &pin_targets_xy, pin_xy_len)
            || !check_arr_len!(env, &out_verts_xy, vert_floats)
        {
            return false;
        }
        let mut orig = vec![0.0_f32; pin_xy_len];
        let mut targ = vec![0.0_f32; pin_xy_len];
        let mut stiff = vec![0.0_f32; pin_count];
        let mut out = vec![0.0_f32; vert_floats];
        if env.get_float_array_region(&pin_origins_xy, 0, &mut orig).is_err()
            || env.get_float_array_region(&pin_targets_xy, 0, &mut targ).is_err()
            || env.get_float_array_region(&pin_stiffnesses, 0, &mut stiff).is_err()
        {
            return false;
        }
        if !warp_mesh::deform_grid_mls_puppet(w, h, cu, ru, &orig, &targ, &stiff, &mut out) {
            return false;
        }
        env.set_float_array_region(&out_verts_xy, 0, &out).is_ok()
    }))
    .unwrap_or(false);
    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeDeformGridEnvelope<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    w: jfloat,
    h: jfloat,
    cols: jint,
    rows: jint,
    warp_type_ord: jint,
    bend: jfloat,
    distort_h: jfloat,
    distort_v: jfloat,
    out_verts_xy: JFloatArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if cols <= 0 || rows <= 0 {
            return false;
        }
        let cu = cols as usize;
        let ru = rows as usize;
        let vert_floats = match (cu + 1).checked_mul(ru + 1).and_then(|v| v.checked_mul(2)) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &out_verts_xy, vert_floats) {
            return false;
        }
        let mut out = vec![0.0_f32; vert_floats];
        if !warp_mesh::deform_grid_envelope(
            w,
            h,
            cu,
            ru,
            warp_type_ord,
            bend,
            distort_h,
            distort_v,
            &mut out,
        ) {
            return false;
        }
        env.set_float_array_region(&out_verts_xy, 0, &out).is_ok()
    }))
    .unwrap_or(false);
    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[allow(clippy::too_many_arguments, unused_variables)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyBrushDabStrokeBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    samples_xypt: JFloatArray<'local>,
    argb_color: jint,
    base_radius: jfloat,
    hardness: jfloat,
    opacity: jfloat,
    smudge_strength: jfloat,
    grain_amount: jfloat,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let len = match env.get_array_length(&samples_xypt) {
                Ok(v) if v >= 4 => v as usize,
                _ => return false,
            };
            let mut samples = vec![0.0_f32; len];
            if env.get_float_array_region(&samples_xypt, 0, &mut samples).is_err() {
                return false;
            }
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                brush_engine::apply_brush_dab_stroke_in_place(
                    pixels,
                    w,
                    h,
                    &samples,
                    argb_color,
                    base_radius,
                    hardness,
                    opacity,
                    smudge_strength,
                    grain_amount,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeSynthesizeProceduralGrain<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    w: jint,
    h: jint,
    scale: jfloat,
    octaves: jint,
    seed: jint,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return false;
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &out_pixels, n) {
            return false;
        }
        let mut out_buf = vec![0_i32; n];
        if !brush_engine::synthesize_procedural_grain(
            wu,
            hu,
            scale,
            octaves.clamp(1, 5) as usize,
            seed as u32,
            &mut out_buf,
        ) {
            return false;
        }
        env.set_int_array_region(&out_pixels, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);
    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeAnalyzeAndProofCmykTac<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    src_pixels: JIntArray<'local>,
    out_pixels: JIntArray<'local>,
    tac_limit_percent: jfloat,
    apply_soft_proof: jboolean,
    highlight_over_tac: jboolean,
    out_metrics4: JFloatArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&src_pixels) {
            Ok(l) if l > 0 => l as usize,
            _ => return false,
        };
        if !check_arr_len!(env, &out_pixels, len) || !check_arr_len!(env, &out_metrics4, 4) {
            return false;
        }
        let mut src = vec![0_i32; len];
        if env.get_int_array_region(&src_pixels, 0, &mut src).is_err() {
            return false;
        }
        let mut dst = vec![0_i32; len];
        let stats = cmyk_lut::analyze_and_proof_cmyk_tac(
            &src,
            &mut dst,
            tac_limit_percent,
            apply_soft_proof != 0,
            highlight_over_tac != 0,
        );
        if env.set_int_array_region(&out_pixels, 0, &dst).is_err() {
            return false;
        }
        let metrics = [
            stats.max_tac_percent,
            stats.over_limit_pixels as f32,
            stats.out_of_gamut_pixels as f32,
            stats.opaque_pixels as f32,
        ];
        env.set_float_array_region(&out_metrics4, 0, &metrics).is_ok()
    }))
    .unwrap_or(false);
    if ok { JNI_TRUE } else { JNI_FALSE }
}

// =============================================================================
// FULL RUST + NEON + ZERO-COPY + FUSED PIPELINE JNI EXPORTS
// =============================================================================

#[no_mangle]
#[allow(clippy::too_many_arguments)]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyLiveHslSplitToneClarityBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    hue8: JFloatArray<'local>,
    sat8: JFloatArray<'local>,
    lum8: JFloatArray<'local>,
    use_hsl: jboolean,
    shadow_rgb3: JFloatArray<'local>,
    highlight_rgb3: JFloatArray<'local>,
    split_balance: jfloat,
    split_strength: jfloat,
    clarity: jfloat,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let mut h_arr = [0.0_f32; 8];
            let mut s_arr = [0.0_f32; 8];
            let mut l_arr = [0.0_f32; 8];
            let do_hsl = use_hsl != 0;
            if do_hsl {
                if !check_arr_len!(env, &hue8, 8)
                    || !check_arr_len!(env, &sat8, 8)
                    || !check_arr_len!(env, &lum8, 8)
                {
                    return false;
                }
                if env.get_float_array_region(&hue8, 0, &mut h_arr).is_err()
                    || env.get_float_array_region(&sat8, 0, &mut s_arr).is_err()
                    || env.get_float_array_region(&lum8, 0, &mut l_arr).is_err()
                {
                    return false;
                }
            }
            let mut sh = [0.0_f32; 3];
            let mut hi = [0.0_f32; 3];
            if split_strength.abs() > 0.005 {
                if !check_arr_len!(env, &shadow_rgb3, 3) || !check_arr_len!(env, &highlight_rgb3, 3)
                {
                    return false;
                }
                if env.get_float_array_region(&shadow_rgb3, 0, &mut sh).is_err()
                    || env
                        .get_float_array_region(&highlight_rgb3, 0, &mut hi)
                        .is_err()
                {
                    return false;
                }
            }
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                live_hsl::apply_live_hsl_split_tone_clarity(
                    pixels,
                    w,
                    h,
                    &h_arr,
                    &s_arr,
                    &l_arr,
                    do_hsl,
                    &sh,
                    &hi,
                    split_balance,
                    split_strength,
                    clarity,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeRasterizeMesh3D<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    positions: JFloatArray<'local>,
    normals: JFloatArray<'local>,
    indices: JIntArray<'local>,
    mvp16: JFloatArray<'local>,
    rot_mat9: JFloatArray<'local>,
    light_dir3: JFloatArray<'local>,
    base_color_argb: jint,
    material_ord: jint,
    roughness: jfloat,
    metallic: jfloat,
    ambient: jfloat,
    light_intensity: jfloat,
    out_w: jint,
    out_h: jint,
    ssaa_scale: jint,
    backface_cull: jboolean,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if out_w <= 0 || out_h <= 0 {
            return false;
        }
        let wu = out_w as usize;
        let hu = out_h as usize;
        let out_n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &out_pixels, out_n)
            || !check_arr_len!(env, &mvp16, 16)
            || !check_arr_len!(env, &rot_mat9, 9)
            || !check_arr_len!(env, &light_dir3, 3)
        {
            return false;
        }
        let pos_len = match env.get_array_length(&positions) {
            Ok(l) if l > 0 => l as usize,
            _ => return false,
        };
        let norm_len = match env.get_array_length(&normals) {
            Ok(l) if l >= pos_len as i32 => l as usize,
            _ => return false,
        };
        let idx_len = match env.get_array_length(&indices) {
            Ok(l) if l >= 3 => l as usize,
            _ => return false,
        };

        let mut pos = vec![0.0_f32; pos_len];
        let mut nrm = vec![0.0_f32; norm_len];
        let mut idx = vec![0_i32; idx_len];
        let mut mvp = [0.0_f32; 16];
        let mut rot = [0.0_f32; 9];
        let mut lgt = [0.0_f32; 3];
        if env.get_float_array_region(&positions, 0, &mut pos).is_err()
            || env.get_float_array_region(&normals, 0, &mut nrm).is_err()
            || env.get_int_array_region(&indices, 0, &mut idx).is_err()
            || env.get_float_array_region(&mvp16, 0, &mut mvp).is_err()
            || env.get_float_array_region(&rot_mat9, 0, &mut rot).is_err()
            || env.get_float_array_region(&light_dir3, 0, &mut lgt).is_err()
        {
            return false;
        }

        let mut out_buf = vec![0_i32; out_n];
        if !mesh_raster::rasterize_mesh_pbr(
            &pos,
            &nrm,
            &idx,
            &mvp,
            &rot,
            &lgt,
            base_color_argb,
            material_ord,
            roughness,
            metallic,
            ambient,
            light_intensity,
            wu,
            hu,
            ssaa_scale.max(1) as usize,
            backface_cull != 0,
            &mut out_buf,
        ) {
            return false;
        }
        env.set_int_array_region(&out_pixels, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);
    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeRasterizeMesh3DBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    positions: JFloatArray<'local>,
    normals: JFloatArray<'local>,
    indices: JIntArray<'local>,
    mvp16: JFloatArray<'local>,
    rot_mat9: JFloatArray<'local>,
    light_dir3: JFloatArray<'local>,
    base_color_argb: jint,
    material_ord: jint,
    roughness: jfloat,
    metallic: jfloat,
    ambient: jfloat,
    light_intensity: jfloat,
    ssaa_scale: jint,
    backface_cull: jboolean,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            if !check_arr_len!(env, &mvp16, 16)
                || !check_arr_len!(env, &rot_mat9, 9)
                || !check_arr_len!(env, &light_dir3, 3)
            {
                return false;
            }
            let pos_len = match env.get_array_length(&positions) {
                Ok(l) if l > 0 => l as usize,
                _ => return false,
            };
            let norm_len = match env.get_array_length(&normals) {
                Ok(l) if l >= pos_len as i32 => l as usize,
                _ => return false,
            };
            let idx_len = match env.get_array_length(&indices) {
                Ok(l) if l >= 3 => l as usize,
                _ => return false,
            };
            let mut pos = vec![0.0_f32; pos_len];
            let mut nrm = vec![0.0_f32; norm_len];
            let mut idx = vec![0_i32; idx_len];
            let mut mvp = [0.0_f32; 16];
            let mut rot = [0.0_f32; 9];
            let mut lgt = [0.0_f32; 3];
            if env.get_float_array_region(&positions, 0, &mut pos).is_err()
                || env.get_float_array_region(&normals, 0, &mut nrm).is_err()
                || env.get_int_array_region(&indices, 0, &mut idx).is_err()
                || env.get_float_array_region(&mvp16, 0, &mut mvp).is_err()
                || env.get_float_array_region(&rot_mat9, 0, &mut rot).is_err()
                || env.get_float_array_region(&light_dir3, 0, &mut lgt).is_err()
            {
                return false;
            }
            android_bitmap::with_locked_bitmap_write_only_argb(&env, &bitmap, |w, h, dst| {
                mesh_raster::rasterize_mesh_pbr(
                    &pos,
                    &nrm,
                    &idx,
                    &mvp,
                    &rot,
                    &lgt,
                    base_color_argb,
                    material_ord,
                    roughness,
                    metallic,
                    ambient,
                    light_intensity,
                    w,
                    h,
                    ssaa_scale.max(1) as usize,
                    backface_cull != 0,
                    dst,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeRenderSdfInflatePbrBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    mask_alpha: JIntArray<'local>,
    albedo_rgb: JIntArray<'local>,
    dhdx: JFloatArray<'local>,
    dhdy: JFloatArray<'local>,
    seam_ao: JFloatArray<'local>,
    rot_mat9: JFloatArray<'local>,
    light_dir3: JFloatArray<'local>,
    material_ord: jint,
    roughness: jfloat,
    metallic: jfloat,
    ambient: jfloat,
    light_intensity: jfloat,
    showing_back: jboolean,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            if !check_arr_len!(env, &rot_mat9, 9) || !check_arr_len!(env, &light_dir3, 3) {
                return false;
            }
            let mut rot = [0.0_f32; 9];
            let mut lgt = [0.0_f32; 3];
            if env.get_float_array_region(&rot_mat9, 0, &mut rot).is_err()
                || env.get_float_array_region(&light_dir3, 0, &mut lgt).is_err()
            {
                return false;
            }
            android_bitmap::with_locked_bitmap_write_only_argb(&env, &bitmap, |w, h, out_px| {
                let total = match w.checked_mul(h) {
                    Some(v) => v,
                    None => return false,
                };
                if !check_arr_len!(env, &mask_alpha, total)
                    || !check_arr_len!(env, &albedo_rgb, total)
                    || !check_arr_len!(env, &dhdx, total)
                    || !check_arr_len!(env, &dhdy, total)
                    || !check_arr_len!(env, &seam_ao, total)
                {
                    return false;
                }
                let mut m_buf = vec![0_i32; total];
                let mut a_buf = vec![0_i32; total];
                let mut dx_buf = vec![0.0_f32; total];
                let mut dy_buf = vec![0.0_f32; total];
                let mut ao_buf = vec![0.0_f32; total];
                if env.get_int_array_region(&mask_alpha, 0, &mut m_buf).is_err()
                    || env.get_int_array_region(&albedo_rgb, 0, &mut a_buf).is_err()
                    || env.get_float_array_region(&dhdx, 0, &mut dx_buf).is_err()
                    || env.get_float_array_region(&dhdy, 0, &mut dy_buf).is_err()
                    || env.get_float_array_region(&seam_ao, 0, &mut ao_buf).is_err()
                {
                    return false;
                }
                sdf_pbr::render_sdf_inflate_pbr(
                    &m_buf,
                    &a_buf,
                    &dx_buf,
                    &dy_buf,
                    &ao_buf,
                    w,
                    h,
                    &rot,
                    &lgt,
                    material_ord,
                    roughness,
                    metallic,
                    ambient,
                    light_intensity,
                    showing_back != 0,
                    out_px,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyColorGradingBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    use_curves: jboolean,
    master_lut: JIntArray<'local>,
    red_lut: JIntArray<'local>,
    green_lut: JIntArray<'local>,
    blue_lut: JIntArray<'local>,
    use_balance: jboolean,
    balance9: JFloatArray<'local>,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let do_c = use_curves != 0;
            let do_b = use_balance != 0;
            let mut m = [0_i32; 256];
            let mut r = [0_i32; 256];
            let mut g = [0_i32; 256];
            let mut b = [0_i32; 256];
            if do_c {
                if !check_arr_len!(env, &master_lut, 256)
                    || !check_arr_len!(env, &red_lut, 256)
                    || !check_arr_len!(env, &green_lut, 256)
                    || !check_arr_len!(env, &blue_lut, 256)
                {
                    return false;
                }
                if env.get_int_array_region(&master_lut, 0, &mut m).is_err()
                    || env.get_int_array_region(&red_lut, 0, &mut r).is_err()
                    || env.get_int_array_region(&green_lut, 0, &mut g).is_err()
                    || env.get_int_array_region(&blue_lut, 0, &mut b).is_err()
                {
                    return false;
                }
            }
            let mut bal = [0.0_f32; 9];
            if do_b
                && (!check_arr_len!(env, &balance9, 9)
                    || env.get_float_array_region(&balance9, 0, &mut bal).is_err())
            {
                return false;
            }
            let sh = [bal[0], bal[1], bal[2]];
            let md = [bal[3], bal[4], bal[5]];
            let hi = [bal[6], bal[7], bal[8]];
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |_w, _h, pixels| {
                color_matte::apply_color_grading_in_place(
                    pixels, do_c, &m, &r, &g, &b, do_b, &sh, &md, &hi,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeCompositeMatteBitmaps<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    base_bitmap: JObject<'local>,
    clip_bitmap: JObject<'local>,
    out_bitmap: JObject<'local>,
    mode_ord: jint,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let base =
                android_bitmap::with_locked_bitmap_argb_readonly(&env, &base_bitmap, |w, h, buf| {
                    (w, h, buf.to_vec())
                });
            let (bw, bh, base_vec) = match base {
                Some(v) => v,
                None => return false,
            };
            let clip =
                android_bitmap::with_locked_bitmap_argb_readonly(&env, &clip_bitmap, |w, h, buf| {
                    (w, h, buf.to_vec())
                });
            let (cw, ch, clip_vec) = match clip {
                Some(v) => v,
                None => return false,
            };
            if bw != cw || bh != ch {
                return false;
            }
            android_bitmap::with_locked_bitmap_argb(&env, &out_bitmap, |ow, oh, dst| {
                if ow != bw || oh != bh {
                    return false;
                }
                color_matte::composite_matte_in_place(&base_vec, &clip_vec, mode_ord, dst)
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyHalftoneFilterBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    dot_size: jfloat,
    angle_deg: jfloat,
    monochrome: jboolean,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                creative_filters::apply_halftone_in_place(
                    pixels,
                    w,
                    h,
                    dot_size,
                    angle_deg,
                    monochrome != 0,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyPixelateFilterBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    block_size: jint,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                creative_filters::apply_pixelate_in_place(pixels, w, h, block_size.max(2) as usize)
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyCrystallizeFilterBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    cell_size: jfloat,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                creative_filters::apply_crystallize_in_place(pixels, w, h, cell_size)
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyChromaticAberrationFilterBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    offset_px: jfloat,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                creative_filters::apply_chromatic_aberration_in_place(pixels, w, h, offset_px)
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeComputeRgbHistogramBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    out_1024: JIntArray<'local>,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            if !check_arr_len!(env, &out_1024, 1024) {
                return false;
            }
            let hist_opt =
                android_bitmap::with_locked_bitmap_argb_readonly(&env, &bitmap, |_w, _h, pixels| {
                    let mut h_buf = vec![0_i32; 1024];
                    if creative_filters::compute_rgb_histogram(pixels, &mut h_buf) {
                        Some(h_buf)
                    } else {
                        None
                    }
                })
                .flatten();
            match hist_opt {
                Some(h_buf) => env.set_int_array_region(&out_1024, 0, &h_buf).is_ok(),
                None => false,
            }
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeRasterizeLassoMask<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    poly_xy: JFloatArray<'local>,
    w: jint,
    h: jint,
    out_mask: JByteArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return false;
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &out_mask, n) {
            return false;
        }
        let plen = match env.get_array_length(&poly_xy) {
            Ok(l) if l >= 6 => l as usize,
            _ => return false,
        };
        let mut pts = vec![0.0_f32; plen];
        if env.get_float_array_region(&poly_xy, 0, &mut pts).is_err() {
            return false;
        }
        let mut mask = vec![0_u8; n];
        if !creative_filters::rasterize_lasso_mask(&pts, wu, hu, &mut mask) {
            return false;
        }
        let signed: &[i8] =
            unsafe { std::slice::from_raw_parts(mask.as_ptr() as *const i8, mask.len()) };
        env.set_byte_array_region(&out_mask, 0, signed).is_ok()
    }))
    .unwrap_or(false);
    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeExtractPhotoPaletteBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    k: jint,
    out_palette: JIntArray<'local>,
) -> jint {
    #[cfg(target_os = "android")]
    {
        return std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let max_k = match env.get_array_length(&out_palette) {
                Ok(l) if l > 0 => l as usize,
                _ => return 0,
            };
            let target_k = (k.max(1) as usize).min(max_k);
            let pal = android_bitmap::with_locked_bitmap_argb_readonly(
                &env,
                &bitmap,
                |_w, _h, pixels| creative_filters::extract_photo_palette_kmeans(pixels, target_k),
            );
            match pal {
                Some(ref colors) if !colors.is_empty() => {
                    let count = colors.len().min(max_k);
                    if env
                        .set_int_array_region(&out_palette, 0, &colors[..count])
                        .is_ok()
                    {
                        count as jint
                    } else {
                        0
                    }
                }
                _ => 0,
            }
        }))
        .unwrap_or(0);
    }
    #[cfg(not(target_os = "android"))]
    {
        0
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeTraceColorContoursEndToEnd<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    w: jint,
    h: jint,
    k_colors: jint,
    bilateral_strength: jfloat,
    denoise_majority: jboolean,
    min_component_pixels: jint,
    smooth_passes: jint,
    corner_deg: jfloat,
    rdp_micro_epsilon: jfloat,
    max_components: jint,
) -> jfloatArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return std::ptr::null_mut();
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return std::ptr::null_mut(),
        };
        if !check_arr_len!(env, &pixels, n) {
            return std::ptr::null_mut();
        }
        let mut px = vec![0_i32; n];
        if env.get_int_array_region(&pixels, 0, &mut px).is_err() {
            return std::ptr::null_mut();
        }
        let packed = vectorizer_trace::trace_color_contours_end_to_end(
            &px,
            wu,
            hu,
            k_colors.clamp(2, 48) as usize,
            bilateral_strength,
            denoise_majority != 0,
            min_component_pixels.max(1) as usize,
            smooth_passes.clamp(0, 3) as usize,
            corner_deg,
            rdp_micro_epsilon,
            max_components.max(1) as usize,
        );
        if packed.is_empty() {
            return std::ptr::null_mut();
        }
        match env.new_float_array(packed.len() as i32) {
            Ok(arr) => {
                if env.set_float_array_region(&arr, 0, &packed).is_ok() {
                    arr.into_raw()
                } else {
                    std::ptr::null_mut()
                }
            }
            Err(_) => std::ptr::null_mut(),
        }
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeTraceColorContoursEndToEndBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    k_colors: jint,
    bilateral_strength: jfloat,
    denoise_majority: jboolean,
    min_component_pixels: jint,
    smooth_passes: jint,
    corner_deg: jfloat,
    rdp_micro_epsilon: jfloat,
    max_components: jint,
) -> jfloatArray {
    #[cfg(target_os = "android")]
    {
        return std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            let packed_opt =
                android_bitmap::with_locked_bitmap_argb_readonly(&env, &bitmap, |w, h, px| {
                    vectorizer_trace::trace_color_contours_end_to_end(
                        px,
                        w,
                        h,
                        k_colors.clamp(2, 48) as usize,
                        bilateral_strength,
                        denoise_majority != 0,
                        min_component_pixels.max(1) as usize,
                        smooth_passes.clamp(0, 3) as usize,
                        corner_deg,
                        rdp_micro_epsilon,
                        max_components.max(1) as usize,
                    )
                });
            let packed = match packed_opt {
                Some(v) if !v.is_empty() => v,
                _ => return std::ptr::null_mut(),
            };
            match env.new_float_array(packed.len() as i32) {
                Ok(arr) => {
                    if env.set_float_array_region(&arr, 0, &packed).is_ok() {
                        arr.into_raw()
                    } else {
                        std::ptr::null_mut()
                    }
                }
                Err(_) => std::ptr::null_mut(),
            }
        }))
        .unwrap_or(std::ptr::null_mut());
    }
    #[cfg(not(target_os = "android"))]
    {
        std::ptr::null_mut()
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeQuantizeOrderedBayer<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    width: jint,
    height: jint,
    palette_rgb: JIntArray<'local>,
    out_indices: JByteArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if width <= 0 || height <= 0 {
            return false;
        }
        let wu = width as usize;
        let hu = height as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &pixels, n)
            || !check_arr_len!(env, &palette_rgb, 256)
            || !check_arr_len!(env, &out_indices, n)
        {
            return false;
        }
        let mut px = vec![0_i32; n];
        let mut pal = vec![0_i32; 256];
        let mut out = vec![0_i8; n];
        if env.get_int_array_region(&pixels, 0, &mut px).is_err()
            || env.get_int_array_region(&palette_rgb, 0, &mut pal).is_err()
        {
            return false;
        }
        if !gif_quant::quantize_ordered_bayer(&px, wu, hu, &pal, &mut out) {
            return false;
        }
        env.set_byte_array_region(&out_indices, 0, &out).is_ok()
    }))
    .unwrap_or(false);
    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeEncodePackBitsRle<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    input: JByteArray<'local>,
) -> jbyteArray {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&input) {
            Ok(l) if l > 0 => l as usize,
            _ => return std::ptr::null_mut(),
        };
        let mut raw = vec![0_i8; len];
        if env.get_byte_array_region(&input, 0, &mut raw).is_err() {
            return std::ptr::null_mut();
        }
        let unsigned: &[u8] =
            unsafe { std::slice::from_raw_parts(raw.as_ptr() as *const u8, raw.len()) };
        let encoded = export_codecs::encode_packbits_rle(unsigned);
        match env.byte_array_from_slice(&encoded) {
            Ok(arr) => arr.into_raw(),
            Err(_) => std::ptr::null_mut(),
        }
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeCrc32Ieee<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    initial: jint,
    data: JByteArray<'local>,
) -> jint {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&data) {
            Ok(l) if l >= 0 => l as usize,
            _ => return initial,
        };
        if len == 0 {
            return initial;
        }
        let mut raw = vec![0_i8; len];
        if env.get_byte_array_region(&data, 0, &mut raw).is_err() {
            return initial;
        }
        let unsigned: &[u8] =
            unsafe { std::slice::from_raw_parts(raw.as_ptr() as *const u8, raw.len()) };
        export_codecs::crc32_ieee(initial as u32, unsigned) as jint
    }))
    .unwrap_or(initial)
}

#[no_mangle]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeAdler32Fast<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    initial: jint,
    data: JByteArray<'local>,
) -> jint {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let len = match env.get_array_length(&data) {
            Ok(l) if l >= 0 => l as usize,
            _ => return initial,
        };
        if len == 0 {
            return initial;
        }
        let mut raw = vec![0_i8; len];
        if env.get_byte_array_region(&data, 0, &mut raw).is_err() {
            return initial;
        }
        let unsigned: &[u8] =
            unsafe { std::slice::from_raw_parts(raw.as_ptr() as *const u8, raw.len()) };
        export_codecs::adler32_fast(initial as u32, unsigned) as jint
    }))
    .unwrap_or(initial)
}

// =============================================================================
// V2 ADDITIVE EXPORTS: 7-MODE NOISE, COLORED SMOOTHSTEP HALFTONE, O(W*H) BLUR
// =============================================================================

#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyExtraPhotoFiltersV2<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    pixels: JIntArray<'local>,
    w: jint,
    h: jint,
    sharpen_amount: jfloat,
    motion_blur_radius: jfloat,
    motion_blur_angle: jfloat,
    radial_blur_amount: jfloat,
    grain_amount: jfloat,
    noise_type_ord: jint,
    noise_scale: jfloat,
    noise_monochrome: jboolean,
    out_pixels: JIntArray<'local>,
) -> jboolean {
    let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        if w <= 0 || h <= 0 {
            return false;
        }
        let wu = w as usize;
        let hu = h as usize;
        let n = match wu.checked_mul(hu) {
            Some(v) => v,
            None => return false,
        };
        if !check_arr_len!(env, &pixels, n) || !check_arr_len!(env, &out_pixels, n) {
            return false;
        }
        let mut px_buf = vec![0_i32; n];
        let mut out_buf = vec![0_i32; n];
        if env.get_int_array_region(&pixels, 0, &mut px_buf).is_err() {
            return false;
        }
        let ran = photo_filters::apply_extra_photo_filters_v2(
            &px_buf,
            wu,
            hu,
            sharpen_amount,
            motion_blur_radius,
            motion_blur_angle,
            radial_blur_amount,
            grain_amount,
            noise_type_ord,
            noise_scale,
            noise_monochrome != 0,
            &mut out_buf,
        );
        if !ran {
            return false;
        }
        env.set_int_array_region(&out_pixels, 0, &out_buf).is_ok()
    }))
    .unwrap_or(false);
    if ok { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
#[allow(clippy::too_many_arguments, unused_variables)]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyExtraPhotoFiltersBitmapV2<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    sharpen_amount: jfloat,
    motion_blur_radius: jfloat,
    motion_blur_angle: jfloat,
    radial_blur_amount: jfloat,
    grain_amount: jfloat,
    noise_type_ord: jint,
    noise_scale: jfloat,
    noise_monochrome: jboolean,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                let n = match w.checked_mul(h) {
                    Some(v) => v,
                    None => return false,
                };
                // Fast zero-copy path when only procedural noise/grain is active.
                let only_grain = (!sharpen_amount.is_finite() || sharpen_amount <= 0.5)
                    && (!motion_blur_radius.is_finite() || motion_blur_radius <= 0.5)
                    && (!radial_blur_amount.is_finite() || radial_blur_amount <= 0.5);
                if only_grain {
                    return photo_filters::apply_noise_in_place(
                        pixels,
                        w,
                        h,
                        grain_amount,
                        noise_type_ord,
                        noise_scale,
                        noise_monochrome != 0,
                    );
                }
                let mut out_buf = vec![0_i32; n];
                if !photo_filters::apply_extra_photo_filters_v2(
                    pixels,
                    w,
                    h,
                    sharpen_amount,
                    motion_blur_radius,
                    motion_blur_angle,
                    radial_blur_amount,
                    grain_amount,
                    noise_type_ord,
                    noise_scale,
                    noise_monochrome != 0,
                    &mut out_buf,
                ) {
                    return false;
                }
                pixels.copy_from_slice(&out_buf);
                true
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyHalftoneFilterColoredBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    dot_size: jfloat,
    angle_deg: jfloat,
    dot_color_argb: jint,
    paper_color_argb: jint,
    monochrome: jboolean,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                creative_filters::apply_halftone_colored_in_place(
                    pixels,
                    w,
                    h,
                    dot_size,
                    angle_deg,
                    dot_color_argb,
                    paper_color_argb,
                    monochrome != 0,
                )
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

#[no_mangle]
#[cfg_attr(not(target_os = "android"), allow(unused_variables))]
pub extern "system" fn Java_com_example_nativecore_NativePixelVectBridge_nativeApplyGaussianBlurBitmap<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    bitmap: JObject<'local>,
    radius_px: jfloat,
) -> jboolean {
    #[cfg(target_os = "android")]
    {
        let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            android_bitmap::with_locked_bitmap_argb(&env, &bitmap, |w, h, pixels| {
                photo_filters::apply_gaussian_blur_in_place(pixels, w, h, radius_px)
            })
        }))
        .unwrap_or(false);
        return if ok { JNI_TRUE } else { JNI_FALSE };
    }
    #[cfg(not(target_os = "android"))]
    {
        JNI_FALSE
    }
}

