//! Zero-copy Android `Bitmap` pixel access via `libjnigraphics.so` (`AndroidBitmap_lockPixels`).
//!
//! Eliminates JVM `Bitmap.getPixels`/`setPixels` `IntArray` copies on 4K images (saving 16–32 MB
//! of peak heap per pass). Android `ARGB_8888` bitmaps store bytes in native memory as `[R, G, B, A]`
//! (little-endian `0xAABBGGRR`), whereas Kotlin/Java ARGB ints pack `0xAARRGGBB`.
//! Uses `rayon` + ARM NEON 16-pixel-wide swizzling from `crate::simd_lut`.

#[cfg(target_os = "android")]
use jni::objects::JObject;
#[cfg(target_os = "android")]
use jni::JNIEnv;

/// Converts native Android `RGBA_8888` (little-endian `0xAABBGGRR`) to packed Java ARGB (`0xAARRGGBB`).
#[inline]
pub fn rgba_le_to_argb(px: u32) -> i32 {
    let r = px & 0xFF;
    let g = (px >> 8) & 0xFF;
    let b = (px >> 16) & 0xFF;
    let a = (px >> 24) & 0xFF;
    ((a << 24) | (r << 16) | (g << 8) | b) as i32
}

/// Converts packed Java ARGB (`0xAARRGGBB`) to native Android `RGBA_8888` (little-endian `0xAABBGGRR`).
#[inline]
pub fn argb_to_rgba_le(argb: i32) -> u32 {
    let px = argb as u32;
    let b = px & 0xFF;
    let g = (px >> 8) & 0xFF;
    let r = (px >> 16) & 0xFF;
    let a = (px >> 24) & 0xFF;
    (a << 24) | (b << 16) | (g << 8) | r
}

/// Swizzles a contiguous `u32` buffer in-place from RGBA_LE to ARGB using parallel NEON.
#[cfg(target_os = "android")]
fn swizzle_rgba_to_argb_in_place(buf: &mut [u32]) {
    use crate::simd_lut::rgba_le_to_argb_in_place;
    use rayon::prelude::*;

    const PAR_THRESHOLD: usize = 32_768;
    const CHUNK: usize = 16_384;
    if buf.len() >= PAR_THRESHOLD {
        buf.par_chunks_mut(CHUNK).for_each(rgba_le_to_argb_in_place);
    } else {
        rgba_le_to_argb_in_place(buf);
    }
}

/// Swizzles a contiguous `u32` buffer in-place from ARGB to RGBA_LE using parallel NEON.
#[cfg(target_os = "android")]
fn swizzle_argb_to_rgba_in_place(buf: &mut [u32]) {
    use crate::simd_lut::argb_to_rgba_le_in_place;
    use rayon::prelude::*;

    const PAR_THRESHOLD: usize = 32_768;
    const CHUNK: usize = 16_384;
    if buf.len() >= PAR_THRESHOLD {
        buf.par_chunks_mut(CHUNK).for_each(argb_to_rgba_le_in_place);
    } else {
        argb_to_rgba_le_in_place(buf);
    }
}

#[cfg(target_os = "android")]
mod ndk_bitmap {
    use super::*;
    use crate::simd_lut::{argb_to_rgba_le_slice, rgba_le_to_argb_slice};
    use std::ffi::c_void;

    pub const ANDROID_BITMAP_FORMAT_RGBA_8888: i32 = 1;
    pub const ANDROID_BITMAP_RESULT_SUCCESS: i32 = 0;

    #[repr(C)]
    #[derive(Default)]
    pub struct AndroidBitmapInfo {
        pub width: u32,
        pub height: u32,
        pub stride: u32,
        pub format: i32,
        pub flags: u32,
    }

    extern "C" {
        fn AndroidBitmap_getInfo(
            env: *mut jni::sys::JNIEnv,
            jbitmap: jni::sys::jobject,
            info: *mut AndroidBitmapInfo,
        ) -> i32;
        fn AndroidBitmap_lockPixels(
            env: *mut jni::sys::JNIEnv,
            jbitmap: jni::sys::jobject,
            addr_ptr: *mut *mut c_void,
        ) -> i32;
        fn AndroidBitmap_unlockPixels(
            env: *mut jni::sys::JNIEnv,
            jbitmap: jni::sys::jobject,
        ) -> i32;
    }

    struct BitmapLockGuard {
        raw_env: *mut jni::sys::JNIEnv,
        raw_bmp: jni::sys::jobject,
    }

    impl Drop for BitmapLockGuard {
        fn drop(&mut self) {
            // SAFETY: Matches successful AndroidBitmap_lockPixels call that constructed this guard.
            unsafe {
                AndroidBitmap_unlockPixels(self.raw_env, self.raw_bmp);
            }
        }
    }

    fn lock_bitmap_meta(
        env: &JNIEnv<'_>,
        bitmap: &JObject<'_>,
    ) -> Option<(usize, usize, usize, usize, *mut c_void, BitmapLockGuard)> {
        if bitmap.is_null() {
            return None;
        }
        let raw_env = env.get_raw();
        let raw_bmp = bitmap.as_raw();

        let mut info = AndroidBitmapInfo::default();
        // SAFETY: Valid JNIEnv and non-null Android Bitmap jobject verified above.
        let rc = unsafe { AndroidBitmap_getInfo(raw_env, raw_bmp, &mut info) };
        if rc != ANDROID_BITMAP_RESULT_SUCCESS || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 {
            return None;
        }
        let w = info.width as usize;
        let h = info.height as usize;
        let stride_bytes = info.stride as usize;
        if stride_bytes % 4 != 0 {
            return None;
        }
        let stride_px = stride_bytes / 4;
        if w == 0 || h == 0 || stride_px < w {
            return None;
        }
        let total = w.checked_mul(h)?;
        // Guard against corrupt/overflowing stride metadata before any pointer arithmetic
        let _total_stride_px = stride_px.checked_mul(h)?;
        let _total_bytes = _total_stride_px.checked_mul(4)?;
        let _row_bytes = w.checked_mul(4)?;

        let mut raw_ptr: *mut c_void = std::ptr::null_mut();
        // SAFETY: `raw_ptr` is populated by AndroidBitmap_lockPixels when it returns SUCCESS.
        let lock_rc = unsafe { AndroidBitmap_lockPixels(raw_env, raw_bmp, &mut raw_ptr) };
        if lock_rc != ANDROID_BITMAP_RESULT_SUCCESS || raw_ptr.is_null() {
            return None;
        }
        let guard = BitmapLockGuard { raw_env, raw_bmp };
        if (raw_ptr as usize) % std::mem::align_of::<u32>() != 0 {
            return None;
        }
        Some((w, h, stride_px, total, raw_ptr, guard))
    }

    /// Locks an Android `ARGB_8888` `Bitmap` in-place, runs `op(width, height, argb_slice)` directly
    /// against native pixel memory, and unlocks cleanly even if `op` returns `false` or panics.
    pub fn with_locked_bitmap_argb<F>(env: &JNIEnv<'_>, bitmap: &JObject<'_>, op: F) -> bool
    where
        F: FnOnce(usize, usize, &mut [i32]) -> bool,
    {
        let (w, h, stride_px, total, raw_ptr, _unlock_guard) = match lock_bitmap_meta(env, bitmap) {
            Some(v) => v,
            None => return false,
        };

        if stride_px == w {
            {
                // SAFETY: Locked, aligned, contiguous RGBA_8888 buffer of `total` u32 pixels.
                let slice = unsafe { std::slice::from_raw_parts_mut(raw_ptr as *mut u32, total) };
                swizzle_rgba_to_argb_in_place(slice);
            }
            let op_result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
                // SAFETY: Same length & alignment (`u32` <-> `i32`); previous slice is dropped.
                let argb_slice =
                    unsafe { std::slice::from_raw_parts_mut(raw_ptr as *mut i32, total) };
                op(w, h, argb_slice)
            }));
            {
                // SAFETY: Always restore pixels back to native RGBA_8888 even if `op` panicked.
                let slice = unsafe { std::slice::from_raw_parts_mut(raw_ptr as *mut u32, total) };
                swizzle_argb_to_rgba_in_place(slice);
            }
            op_result.unwrap_or(false)
        } else {
            let row_bytes = match w.checked_mul(4) {
                Some(v) => v,
                None => return false,
            };
            let mut argb_buf = vec![0_i32; total];
            let base = raw_ptr as *mut u32;
            for y in 0..h {
                let row_ptr = unsafe { base.add(y * stride_px) as *const u8 };
                let row = unsafe { std::slice::from_raw_parts(row_ptr, row_bytes) };
                rgba_le_to_argb_slice(row, &mut argb_buf[y * w..(y + 1) * w]);
            }
            let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
                op(w, h, &mut argb_buf)
            }))
            .unwrap_or(false);
            if ok {
                for y in 0..h {
                    let row_ptr = unsafe { base.add(y * stride_px) as *mut u8 };
                    let row = unsafe { std::slice::from_raw_parts_mut(row_ptr, row_bytes) };
                    argb_to_rgba_le_slice(&argb_buf[y * w..(y + 1) * w], row);
                }
            }
            ok
        }
    }

    /// Reads an Android `ARGB_8888` `Bitmap` without mutating native memory and without any
    /// write-back swizzle. Ideal for histograms, palette extraction, magic wand, and vectorization.
    pub fn with_locked_bitmap_argb_readonly<R, F>(
        env: &JNIEnv<'_>,
        bitmap: &JObject<'_>,
        op: F,
    ) -> Option<R>
    where
        F: FnOnce(usize, usize, &[i32]) -> R,
    {
        let (w, h, stride_px, total, raw_ptr, _unlock_guard) = lock_bitmap_meta(env, bitmap)?;
        let row_bytes = w.checked_mul(4)?;
        let total_bytes = total.checked_mul(4)?;
        let mut argb_buf = vec![0_i32; total];
        if stride_px == w {
            let src = unsafe { std::slice::from_raw_parts(raw_ptr as *const u8, total_bytes) };
            rgba_le_to_argb_slice(src, &mut argb_buf);
        } else {
            let base = raw_ptr as *const u32;
            for y in 0..h {
                let row_ptr = unsafe { base.add(y * stride_px) as *const u8 };
                let row = unsafe { std::slice::from_raw_parts(row_ptr, row_bytes) };
                rgba_le_to_argb_slice(row, &mut argb_buf[y * w..(y + 1) * w]);
            }
        }
        std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| op(w, h, &argb_buf))).ok()
    }

    /// Locks a destination Android `ARGB_8888` `Bitmap` for write-only rendering (skips the
    /// initial RGBA->ARGB read swizzle). Ideal for SDF PBR output & 3D software rasterization.
    pub fn with_locked_bitmap_write_only_argb<F>(
        env: &JNIEnv<'_>,
        bitmap: &JObject<'_>,
        op: F,
    ) -> bool
    where
        F: FnOnce(usize, usize, &mut [i32]) -> bool,
    {
        let (w, h, stride_px, total, raw_ptr, _unlock_guard) = match lock_bitmap_meta(env, bitmap) {
            Some(v) => v,
            None => return false,
        };

        if stride_px == w {
            let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
                let argb_slice =
                    unsafe { std::slice::from_raw_parts_mut(raw_ptr as *mut i32, total) };
                op(w, h, argb_slice)
            }))
            .unwrap_or(false);
            if ok {
                let slice = unsafe { std::slice::from_raw_parts_mut(raw_ptr as *mut u32, total) };
                swizzle_argb_to_rgba_in_place(slice);
            }
            ok
        } else {
            let row_bytes = match w.checked_mul(4) {
                Some(v) => v,
                None => return false,
            };
            let mut argb_buf = vec![0_i32; total];
            let ok = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
                op(w, h, &mut argb_buf)
            }))
            .unwrap_or(false);
            if ok {
                let base = raw_ptr as *mut u32;
                for y in 0..h {
                    let row_ptr = unsafe { base.add(y * stride_px) as *mut u8 };
                    let row = unsafe { std::slice::from_raw_parts_mut(row_ptr, row_bytes) };
                    argb_to_rgba_le_slice(&argb_buf[y * w..(y + 1) * w], row);
                }
            }
            ok
        }
    }

    /// Safely reads `src` (copied into native ARGB and unlocked immediately to avoid aliasing)
    /// and executes `op(w, h, src_argb, dst_argb)` against locked `dst` pixel memory.
    pub fn with_locked_two_bitmaps_argb<F>(
        env: &JNIEnv<'_>,
        src_bitmap: &JObject<'_>,
        dst_bitmap: &JObject<'_>,
        op: F,
    ) -> bool
    where
        F: FnOnce(usize, usize, &[i32], &mut [i32]) -> bool,
    {
        let src_data = with_locked_bitmap_argb_readonly(env, src_bitmap, |sw, sh, buf| {
            (sw, sh, buf.to_vec())
        });
        let (sw, sh, src_vec) = match src_data {
            Some(v) => v,
            None => return false,
        };
        with_locked_bitmap_argb(env, dst_bitmap, |dw, dh, dst_slice| {
            if sw != dw || sh != dh {
                return false;
            }
            op(dw, dh, &src_vec, dst_slice)
        })
    }
}

#[cfg(target_os = "android")]
pub use ndk_bitmap::{
    with_locked_bitmap_argb, with_locked_bitmap_argb_readonly,
    with_locked_bitmap_write_only_argb, with_locked_two_bitmaps_argb,
};

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rgba_argb_roundtrip_preserves_all_channels() {
        let argb = 0xCC112233_u32 as i32; // A=CC, R=11, G=22, B=33
        let rgba_le = argb_to_rgba_le(argb);
        assert_eq!(rgba_le, 0xCC332211_u32);
        assert_eq!(rgba_le_to_argb(rgba_le), argb);
    }
}
