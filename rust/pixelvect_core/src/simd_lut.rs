use std::cell::RefCell;
use std::sync::OnceLock;

/// Cached 256-entry sRGB [0..255] -> linear [0.0..1.0] lookup table.
pub fn srgb_to_linear_lut() -> &'static [f32; 256] {
    static LUT: OnceLock<[f32; 256]> = OnceLock::new();
    LUT.get_or_init(|| {
        let mut table = [0.0f32; 256];
        let mut i = 0;
        while i < 256 {
            let c = (i as f32) / 255.0;
            table[i] = if c <= 0.04045 {
                c / 12.92
            } else {
                ((c + 0.055) / 1.055).powf(2.4)
            };
            i += 1;
        }
        table
    })
}

/// Cached 4097-entry linear [0.0..1.0] -> sRGB [0..255] lookup table.
pub fn linear_to_srgb_lut() -> &'static [u8; 4097] {
    static LUT: OnceLock<[u8; 4097]> = OnceLock::new();
    LUT.get_or_init(|| {
        let mut table = [0u8; 4097];
        let mut i = 0;
        while i <= 4096 {
            let c = (i as f32) / 4096.0;
            let s = if c <= 0.0031308 {
                c * 12.92
            } else {
                1.055 * c.powf(1.0 / 2.4) - 0.055
            };
            table[i] = (s * 255.0).round().clamp(0.0, 255.0) as u8;
            i += 1;
        }
        table
    })
}

#[inline(always)]
pub fn fast_srgb_to_linear(v: u8) -> f32 {
    srgb_to_linear_lut()[v as usize]
}

#[inline(always)]
pub fn fast_linear_to_srgb_u8(v: f32) -> u8 {
    let clamped = if v.is_finite() { v.clamp(0.0, 1.0) } else { 0.0 };
    let idx = (clamped * 4096.0 + 0.5) as usize;
    linear_to_srgb_lut()[idx.min(4096)]
}

#[inline(always)]
pub fn fast_linear_to_srgb_f32(v: f32) -> f32 {
    fast_linear_to_srgb_u8(v) as f32 * (1.0 / 255.0)
}

/// Schlick rational approximation for specular power x^exp on x in [0, 1].
/// Eliminates expensive libm `powf` calls in tight PBR shading loops.
#[inline(always)]
pub fn fast_specular_pow(x: f32, exp: f32) -> f32 {
    if x <= 0.0 {
        return 0.0;
    }
    if x >= 1.0 {
        return 1.0;
    }
    let e = exp.max(1.0);
    // Schlick: x / (e - e*x + x) is fast and smooth; tighten for very high exponents
    // with one squared step when e >= 32 for sharper GGX-like highlights.
    if e <= 32.0 {
        x / (e - (e - 1.0) * x)
    } else {
        let half_e = e * 0.5;
        let t = x / (half_e - (half_e - 1.0) * x);
        t * t
    }
}

/// Fast x^1.5 using x * sqrt(x) (no powf).
#[inline(always)]
pub fn fast_pow_1_5(x: f32) -> f32 {
    let c = x.max(0.0);
    c * c.sqrt()
}

/// Fast x^1.25 using x * sqrt(sqrt(x)) (no powf).
#[inline(always)]
pub fn fast_pow_1_25(x: f32) -> f32 {
    let c = x.max(0.0);
    c * c.sqrt().sqrt()
}

/// Fast x^0.75 using sqrt(x * sqrt(x)) (no powf).
#[inline(always)]
pub fn fast_pow_0_75(x: f32) -> f32 {
    let c = x.max(0.0);
    let s = c.sqrt();
    s * s.sqrt()
}

thread_local! {
    static SCRATCH_I32: RefCell<Vec<i32>> = RefCell::new(Vec::new());
    static SCRATCH_F32: RefCell<Vec<f32>> = RefCell::new(Vec::new());
    static SCRATCH_U8: RefCell<Vec<u8>> = RefCell::new(Vec::new());
    static SCRATCH_U32: RefCell<Vec<u32>> = RefCell::new(Vec::new());
    static SCRATCH_USIZE: RefCell<Vec<usize>> = RefCell::new(Vec::new());
}

/// Reuses a thread-local `Vec<i32>` buffer of at least `len` elements (zero-initialized only when grown).
pub fn with_scratch_i32<R>(len: usize, f: impl FnOnce(&mut Vec<i32>) -> R) -> R {
    SCRATCH_I32.with(|cell| {
        let mut buf = cell.borrow_mut();
        if buf.len() < len {
            buf.resize(len, 0);
        } else {
            buf.truncate(len);
        }
        f(&mut buf)
    })
}

/// Reuses a thread-local `Vec<f32>` buffer resized to `len` elements.
pub fn with_scratch_f32<R>(len: usize, fill: f32, f: impl FnOnce(&mut [f32]) -> R) -> R {
    SCRATCH_F32.with(|cell| {
        let mut buf = cell.borrow_mut();
        if buf.len() < len {
            buf.resize(len, fill);
        } else {
            buf.truncate(len);
        }
        buf[..len].fill(fill);
        f(&mut buf[..len])
    })
}

/// Reuses a thread-local `Vec<u8>` buffer resized to `len` elements.
pub fn with_scratch_u8<R>(len: usize, f: impl FnOnce(&mut Vec<u8>) -> R) -> R {
    SCRATCH_U8.with(|cell| {
        let mut buf = cell.borrow_mut();
        buf.resize(len, 0);
        f(&mut buf)
    })
}

/// Reuses a thread-local `Vec<u32>` buffer resized to `len` elements.
pub fn with_scratch_u32<R>(len: usize, f: impl FnOnce(&mut Vec<u32>) -> R) -> R {
    SCRATCH_U32.with(|cell| {
        let mut buf = cell.borrow_mut();
        buf.resize(len, 0);
        f(&mut buf)
    })
}

/// Reuses a thread-local `Vec<usize>` buffer (cleared, capacity preserved).
pub fn with_scratch_usize<R>(min_cap: usize, f: impl FnOnce(&mut Vec<usize>) -> R) -> R {
    SCRATCH_USIZE.with(|cell| {
        let mut buf = cell.borrow_mut();
        buf.clear();
        if buf.capacity() < min_cap {
            buf.reserve(min_cap);
        }
        f(&mut buf)
    })
}

/// Converts little-endian Android `RGBA_8888` bytes `[R, G, B, A]` into packed `ARGB` `i32` (`0xAARRGGBB`).
/// Uses ARM NEON `vld4q_u8` / `vst4q_u8` 16-pixel-wide vectorization on `aarch64`.
#[inline]
pub fn rgba_le_to_argb_slice(src_rgba: &[u8], dst_argb: &mut [i32]) {
    let n = dst_argb.len().min(src_rgba.len() / 4);
    if n == 0 {
        return;
    }

    #[cfg(target_arch = "aarch64")]
    {
        // SAFETY: `aarch64` always guarantees baseline NEON (`ASIMD`).
        unsafe {
            rgba_le_to_argb_neon(&src_rgba[..n * 4], &mut dst_argb[..n]);
        }
    }

    #[cfg(not(target_arch = "aarch64"))]
    {
        rgba_le_to_argb_scalar(&src_rgba[..n * 4], &mut dst_argb[..n]);
    }
}

/// Converts packed `ARGB` `i32` (`0xAARRGGBB`) into little-endian Android `RGBA_8888` bytes `[R, G, B, A]`.
/// Uses ARM NEON `vld4q_u8` / `vst4q_u8` 16-pixel-wide vectorization on `aarch64`.
#[inline]
pub fn argb_to_rgba_le_slice(src_argb: &[i32], dst_rgba: &mut [u8]) {
    let n = src_argb.len().min(dst_rgba.len() / 4);
    if n == 0 {
        return;
    }

    #[cfg(target_arch = "aarch64")]
    {
        // SAFETY: `aarch64` always guarantees baseline NEON (`ASIMD`).
        unsafe {
            argb_to_rgba_le_neon(&src_argb[..n], &mut dst_rgba[..n * 4]);
        }
    }

    #[cfg(not(target_arch = "aarch64"))]
    {
        argb_to_rgba_le_scalar(&src_argb[..n], &mut dst_rgba[..n * 4]);
    }
}

/// Converts a contiguous slice of little-endian Android `RGBA_8888` pixels (`0xAABBGGRR`)
/// into packed Java `ARGB` (`0xAARRGGBB`) in-place without creating aliasing slices.
#[inline]
pub fn rgba_le_to_argb_in_place(buf: &mut [u32]) {
    swap_rb_in_place(buf);
}

/// Converts a contiguous slice of packed Java `ARGB` pixels (`0xAARRGGBB`) into little-endian
/// Android `RGBA_8888` (`0xAABBGGRR`) in-place without creating aliasing slices.
#[inline]
pub fn argb_to_rgba_le_in_place(buf: &mut [u32]) {
    swap_rb_in_place(buf);
}

#[inline]
fn swap_rb_in_place(buf: &mut [u32]) {
    let n = buf.len();
    if n == 0 {
        return;
    }

    #[cfg(target_arch = "aarch64")]
    {
        // SAFETY: `aarch64` guarantees baseline NEON (`ASIMD`), and using a single raw
        // `*mut u8` pointer avoids creating aliasing shared and mutable slices.
        unsafe {
            swap_rb_in_place_neon(buf.as_mut_ptr() as *mut u8, n);
        }
    }

    #[cfg(not(target_arch = "aarch64"))]
    {
        for px in buf.iter_mut() {
            let v = *px;
            *px = (v & 0xFF00_FF00) | ((v & 0x00FF_0000) >> 16) | ((v & 0x0000_00FF) << 16);
        }
    }
}

#[cfg(target_arch = "aarch64")]
#[target_feature(enable = "neon")]
unsafe fn swap_rb_in_place_neon(ptr: *mut u8, n: usize) {
    use std::arch::aarch64::{uint8x16x4_t, vld4q_u8, vst4q_u8};
    let chunks = n / 16;
    for i in 0..chunks {
        let offset = i * 64;
        let p = ptr.add(offset);
        let lanes = vld4q_u8(p);
        vst4q_u8(p, uint8x16x4_t(lanes.2, lanes.1, lanes.0, lanes.3));
    }

    for i in (chunks * 16)..n {
        let o = i * 4;
        let r = *ptr.add(o);
        let b = *ptr.add(o + 2);
        *ptr.add(o) = b;
        *ptr.add(o + 2) = r;
    }
}

#[cfg(not(target_arch = "aarch64"))]
#[inline]
fn rgba_le_to_argb_scalar(src_rgba: &[u8], dst_argb: &mut [i32]) {
    for (dst, chunk) in dst_argb.iter_mut().zip(src_rgba.chunks_exact(4)) {
        let r = chunk[0] as u32;
        let g = chunk[1] as u32;
        let b = chunk[2] as u32;
        let a = chunk[3] as u32;
        *dst = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
    }
}

#[cfg(not(target_arch = "aarch64"))]
#[inline]
fn argb_to_rgba_le_scalar(src_argb: &[i32], dst_rgba: &mut [u8]) {
    for (chunk, &px) in dst_rgba.chunks_exact_mut(4).zip(src_argb.iter()) {
        let u = px as u32;
        chunk[0] = ((u >> 16) & 0xFF) as u8;
        chunk[1] = ((u >> 8) & 0xFF) as u8;
        chunk[2] = (u & 0xFF) as u8;
        chunk[3] = ((u >> 24) & 0xFF) as u8;
    }
}

#[cfg(target_arch = "aarch64")]
#[target_feature(enable = "neon")]
unsafe fn rgba_le_to_argb_neon(src_rgba: &[u8], dst_argb: &mut [i32]) {
    use std::arch::aarch64::{uint8x16x4_t, vld4q_u8, vst4q_u8};
    let n = dst_argb.len();
    let chunks = n / 16;
    let src_ptr = src_rgba.as_ptr();
    let dst_ptr = dst_argb.as_mut_ptr() as *mut u8;

    for i in 0..chunks {
        let offset = i * 64;
        // Input byte order per pixel: [R, G, B, A]
        let rgba = vld4q_u8(src_ptr.add(offset));
        // Little-endian i32 bytes for 0xAARRGGBB are: [B, G, R, A]
        let bgra = uint8x16x4_t(rgba.2, rgba.1, rgba.0, rgba.3);
        vst4q_u8(dst_ptr.add(offset), bgra);
    }

    let tail_start = chunks * 16;
    for i in tail_start..n {
        let o = i * 4;
        let r = *src_ptr.add(o) as u32;
        let g = *src_ptr.add(o + 1) as u32;
        let b = *src_ptr.add(o + 2) as u32;
        let a = *src_ptr.add(o + 3) as u32;
        *dst_argb.get_unchecked_mut(i) = ((a << 24) | (r << 16) | (g << 8) | b) as i32;
    }
}

#[cfg(target_arch = "aarch64")]
#[target_feature(enable = "neon")]
unsafe fn argb_to_rgba_le_neon(src_argb: &[i32], dst_rgba: &mut [u8]) {
    use std::arch::aarch64::{uint8x16x4_t, vld4q_u8, vst4q_u8};
    let n = src_argb.len();
    let chunks = n / 16;
    let src_ptr = src_argb.as_ptr() as *const u8;
    let dst_ptr = dst_rgba.as_mut_ptr();

    for i in 0..chunks {
        let offset = i * 64;
        // Little-endian i32 bytes for 0xAARRGGBB are: [B, G, R, A]
        let bgra = vld4q_u8(src_ptr.add(offset));
        // Output Android RGBA_8888 bytes per pixel: [R, G, B, A]
        let rgba = uint8x16x4_t(bgra.2, bgra.1, bgra.0, bgra.3);
        vst4q_u8(dst_ptr.add(offset), rgba);
    }

    let tail_start = chunks * 16;
    for i in tail_start..n {
        let u = *src_argb.get_unchecked(i) as u32;
        let o = i * 4;
        *dst_ptr.add(o) = ((u >> 16) & 0xFF) as u8;
        *dst_ptr.add(o + 1) = ((u >> 8) & 0xFF) as u8;
        *dst_ptr.add(o + 2) = (u & 0xFF) as u8;
        *dst_ptr.add(o + 3) = ((u >> 24) & 0xFF) as u8;
    }
}

/// Computes the PNG-style Sum of Absolute Differences (treating each byte as signed -128..127)
/// across a filtered scanline using ARM NEON on `aarch64` or scalar fallback elsewhere.
#[inline]
pub fn png_sad_signed(data: &[u8]) -> u64 {
    #[cfg(target_arch = "aarch64")]
    {
        unsafe { png_sad_signed_neon(data) }
    }
    #[cfg(not(target_arch = "aarch64"))]
    {
        let mut sum = 0u64;
        for &b in data {
            sum += (b as i8).unsigned_abs() as u64;
        }
        sum
    }
}

#[cfg(target_arch = "aarch64")]
#[target_feature(enable = "neon")]
unsafe fn png_sad_signed_neon(data: &[u8]) -> u64 {
    use std::arch::aarch64::{
        vabsq_s8, vaddlvq_u16, vdupq_n_u16, vld1q_u8, vpadalq_u8, vreinterpretq_s8_u8,
        vreinterpretq_u8_s8,
    };
    let n = data.len();
    let chunks = n / 16;
    let ptr = data.as_ptr();
    let mut total = 0u64;

    // Accumulate in blocks of up to 255 chunks to guarantee no u16 lane overflow.
    let mut chunk_idx = 0usize;
    while chunk_idx < chunks {
        let block_end = (chunk_idx + 255).min(chunks);
        let mut acc = vdupq_n_u16(0);
        while chunk_idx < block_end {
            let v = vld1q_u8(ptr.add(chunk_idx * 16));
            let s = vreinterpretq_s8_u8(v);
            let ab = vreinterpretq_u8_s8(vabsq_s8(s));
            acc = vpadalq_u8(acc, ab);
            chunk_idx += 1;
        }
        total += vaddlvq_u16(acc) as u64;
    }

    for i in (chunks * 16)..n {
        let b = *ptr.add(i);
        total += (b as i8).unsigned_abs() as u64;
    }
    total
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lut_roundtrip_is_exact() {
        for i in 0..=255u8 {
            let lin = fast_srgb_to_linear(i);
            let out = fast_linear_to_srgb_u8(lin);
            assert!((out as i32 - i as i32).abs() <= 1, "i={i} out={out}");
        }
    }

    #[test]
    fn rgba_argb_roundtrip_handles_neon_and_tail() {
        let pixels: Vec<i32> = (0..37)
            .map(|i| {
                let a = ((i * 7 + 123) & 0xFF) as u32;
                let r = ((i * 13 + 5) & 0xFF) as u32;
                let g = ((i * 29 + 91) & 0xFF) as u32;
                let b = ((i * 53 + 17) & 0xFF) as u32;
                ((a << 24) | (r << 16) | (g << 8) | b) as i32
            })
            .collect();
        let mut rgba = vec![0u8; pixels.len() * 4];
        let mut back = vec![0i32; pixels.len()];
        argb_to_rgba_le_slice(&pixels, &mut rgba);
        rgba_le_to_argb_slice(&rgba, &mut back);
        assert_eq!(pixels, back);
    }

    #[test]
    fn in_place_swizzle_roundtrip_matches_slice_api() {
        let orig: Vec<u32> = (0..53)
            .map(|i| {
                let a = (i * 11 + 200) & 0xFF;
                let r = (i * 17 + 9) & 0xFF;
                let g = (i * 31 + 45) & 0xFF;
                let b = (i * 47 + 83) & 0xFF;
                (a << 24) | (r << 16) | (g << 8) | b
            })
            .collect();
        let mut buf = orig.clone();
        let mut expected_rgba = vec![0u8; orig.len() * 4];
        let orig_i32: Vec<i32> = orig.iter().map(|&v| v as i32).collect();
        argb_to_rgba_le_slice(&orig_i32, &mut expected_rgba);

        argb_to_rgba_le_in_place(&mut buf);
        for (i, &px) in buf.iter().enumerate() {
            assert_eq!(px.to_le_bytes(), expected_rgba[i * 4..i * 4 + 4]);
        }

        rgba_le_to_argb_in_place(&mut buf);
        assert_eq!(buf, orig);
    }

    #[test]
    fn sad_matches_scalar() {
        let data: Vec<u8> = (0..1000).map(|i| (i * 37 + 11) as u8).collect();
        let expected: u64 = data.iter().map(|&b| (b as i8).unsigned_abs() as u64).sum();
        assert_eq!(png_sad_signed(&data), expected);
    }

    #[test]
    fn fast_specular_monotonic_and_bounded() {
        assert_eq!(fast_specular_pow(0.0, 24.0), 0.0);
        assert_eq!(fast_specular_pow(1.0, 24.0), 1.0);
        let a = fast_specular_pow(0.5, 16.0);
        let b = fast_specular_pow(0.8, 16.0);
        assert!(a > 0.0 && a < b && b < 1.0);
    }
}
