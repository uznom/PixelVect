//! Pure-Rust zero-dependency export codec helpers:
//! - Adobe/Apple PackBits RLE encoder (for PSD channel streams)
//! - Table-driven IEEE CRC32 (for PNG chunks)
//! - Deferred-modulo Adler32 (for zlib / PDF FlateDecode streams)

use std::sync::OnceLock;

/// Encodes raw bytes with Adobe PSD PackBits Run-Length Encoding.
pub fn encode_packbits_rle(input: &[u8]) -> Vec<u8> {
    let n = input.len();
    if n == 0 {
        return Vec::new();
    }
    let mut out = Vec::with_capacity(n + (n / 64) + 8);
    let mut i = 0;

    while i < n {
        // Count identical run up to 128 bytes
        let mut run_len = 1usize;
        while i + run_len < n && run_len < 128 && input[i + run_len] == input[i] {
            run_len += 1;
        }
        if run_len >= 3 {
            // Header byte: (1 - run_len) as i8 -> two's complement u8
            out.push((1_i32 - run_len as i32) as i8 as u8);
            out.push(input[i]);
            i += run_len;
        } else {
            // Literal run until a 3+ repeat starts or 128 bytes reached
            let lit_start = i;
            i += run_len;
            while i < n && (i - lit_start) < 128 {
                let mut ahead = 1usize;
                while i + ahead < n && ahead < 3 && input[i + ahead] == input[i] {
                    ahead += 1;
                }
                if ahead >= 3 {
                    break;
                }
                i += 1;
            }
            let lit_len = i - lit_start;
            out.push((lit_len - 1) as u8);
            out.extend_from_slice(&input[lit_start..i]);
        }
    }
    out
}

fn crc32_table() -> &'static [u32; 256] {
    static TABLE: OnceLock<[u32; 256]> = OnceLock::new();
    TABLE.get_or_init(|| {
        let mut t = [0u32; 256];
        for (i, slot) in t.iter_mut().enumerate() {
            let mut c = i as u32;
            for _ in 0..8 {
                if (c & 1) != 0 {
                    c = 0xEDB8_8320 ^ (c >> 1);
                } else {
                    c >>= 1;
                }
            }
            *slot = c;
        }
        t
    })
}

/// Fast table-driven IEEE CRC32 checksum (compatible with PNG chunk CRCs).
pub fn crc32_ieee(initial: u32, data: &[u8]) -> u32 {
    let table = crc32_table();
    let mut crc = !initial;
    for &b in data {
        crc = table[((crc ^ (b as u32)) & 0xFF) as usize] ^ (crc >> 8);
    }
    !crc
}

/// Fast deferred-modulo Adler32 checksum (compatible with zlib / PDF streams).
pub fn adler32_fast(initial: u32, data: &[u8]) -> u32 {
    const MOD_ADLER: u32 = 65521;
    const NMAX: usize = 5552;
    let mut s1 = initial & 0xFFFF;
    let mut s2 = (initial >> 16) & 0xFFFF;

    for chunk in data.chunks(NMAX) {
        for &b in chunk {
            s1 += b as u32;
            s2 += s1;
        }
        s1 %= MOD_ADLER;
        s2 %= MOD_ADLER;
    }
    (s2 << 16) | s1
}

#[cfg(test)]
mod tests {
    use super::*;

    fn decode_packbits(encoded: &[u8]) -> Vec<u8> {
        let mut out = Vec::new();
        let mut i = 0;
        while i < encoded.len() {
            let h = encoded[i] as i8;
            i += 1;
            if h >= 0 {
                let count = (h as usize) + 1;
                out.extend_from_slice(&encoded[i..i + count]);
                i += count;
            } else if h != -128 {
                let count = (1 - h as i32) as usize;
                let v = encoded[i];
                i += 1;
                out.resize(out.len() + count, v);
            }
        }
        out
    }

    #[test]
    fn packbits_roundtrips_mixed_runs_and_literals() {
        let mut raw = vec![0xAA_u8; 200];
        raw.extend_from_slice(&[1, 2, 3, 4, 5, 6, 7]);
        raw.resize(raw.len() + 15, 0x00);
        let enc = encode_packbits_rle(&raw);
        assert!(enc.len() < raw.len());
        assert_eq!(decode_packbits(&enc), raw);
    }

    #[test]
    fn crc32_and_adler32_match_known_vectors() {
        assert_eq!(crc32_ieee(0, b"123456789"), 0xCBF4_3926);
        assert_eq!(adler32_fast(1, b"Wikipedia"), 0x11E6_0398);
    }
}
