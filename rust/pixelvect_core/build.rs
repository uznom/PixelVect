fn main() {
    let target_os = std::env::var("CARGO_CFG_TARGET_OS").unwrap_or_default();
    if target_os == "android" {
        // Link Android NDK libjnigraphics for zero-copy AndroidBitmap_lockPixels
        println!("cargo:rustc-link-lib=jnigraphics");
    }
}
