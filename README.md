# PixelVect Studio

[![Latest Release](https://img.shields.io/github/v/release/uznom/PixelVect?include_prereleases&label=Release&color=6750A4)](https://github.com/uznom/PixelVect/releases/latest)
[![Android API 24+](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?logo=android&logoColor=white)](https://github.com/uznom/PixelVect/releases/latest)
[![Kotlin 2.2](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![License](https://img.shields.io/github/license/uznom/PixelVect?label=License)](https://github.com/uznom/PixelVect)

> ### 📲 Try It in 10 Seconds — No Build Required
> Download the latest installable `.apk` directly from **[GitHub Releases](https://github.com/uznom/PixelVect/releases/latest)** and install it on any Android 7.0+ phone, foldable, or tablet. **100% offline-first** — zero accounts, zero cloud lock-in, and zero API keys required.

**PixelVect** (**PixelVect Studio**) is a desktop-caliber, offline-first vector illustration, typography, photo-retouching, and 3D design studio built natively with Jetpack Compose and Material 3 for Android.

---

## Contents

- [App Screenshots](#app-screenshots)
- [Why PixelVect Studio](#why-pixelvect-studio)
- [Quick Start](#quick-start)
- [Export Formats](#export-formats)
- [Build from Source](#build-from-source)
- [Documentation](#documentation)

---

## App Screenshots

All screenshots below are rendered directly from PixelVect Studio's Jetpack Compose UI.

### Phone Workspace & Creative Studios

| Project Browser & Templates | Vector & Typography Canvas | True 3D Studio & Trackball Gizmo |
| :---: | :---: | :---: |
| <img src="docs/screenshots/01_project_browser.png" alt="PixelVect Studio Project Browser and Offline Templates" width="260" /> | <img src="docs/screenshots/02_editor_workspace.png" alt="PixelVect Studio Vector and Typography Editor Canvas" width="260" /> | <img src="docs/screenshots/03_true_3d_studio.png" alt="PixelVect Studio True 3D Engine with SDF Balloon Inflate and 360 XYZ Trackball" width="260" /> |

| Custom Brush Studio | Seamless Pattern Maker | Export Studio (Multi-Format & ZIP) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/05_custom_brush_studio.png" alt="PixelVect Studio Custom Brush Studio" width="260" /> | <img src="docs/screenshots/06_pattern_maker.png" alt="PixelVect Studio Seamless Pattern Maker" width="260" /> | <img src="docs/screenshots/07_export_studio.png" alt="PixelVect Studio Export Studio Dialog" width="260" /> |

### Adaptive Tablet & Foldable 3-Pane Workspace

![PixelVect Studio Expanded Tablet Workspace with Layers Rail, Interactive Vector Canvas, and Inspector Pane](docs/screenshots/04_tablet_workspace.png)

---

## Why PixelVect Studio

- **26 Vector & Retouch Tools**: Bézier Pen, Width Tool, Shape Builder, Scissors/Knife, Live Pathfinder Booleans, Live Intertwine, Clone Stamp, Liquify, Magic Wand, and Multi-Color Image Trace.
- **True 3D Engine**: 360° XYZ Trackball Gizmo, Extrude & Bevel, SDF Volumetric Balloon Inflate, Lathe Revolve, and 6 PBR materials with live lighting.
- **Typography & Custom Studios**: Custom `.TTF`/`.OTF` fonts, Type on a Path, Custom Brush Studio (`.png` stamp tips + stylus pressure), and 4-mode Seamless Pattern Maker.
- **Native Rust Performance**: Parallel `pixelvect_core` kernels (`rayon` + ARM64 NEON SIMD) accelerate 3D PBR shading, filters, GIF quantization, and vectorization completely offline.
- **Adaptive M3 Workspace**: Seamlessly transitions from phone bottom sheets + contextual top-6 Quick Bar to a tablet/foldable 3-pane workspace with full hardware keyboard support (`Ctrl + K` Command Palette).
- **Privacy & Durability First**: Zero-permission Photo Picker, local Room SQLite projects, multi-artboard support, and atomic crash-recovery autosave.

---

## Quick Start

1. **Start a Project**: Tap **New Canvas**, choose a template, or launch directly into **Trace Photo (Vectorizer)** or **Edit Photo**.
2. **Pick a Tool**: Draw with Pen, Pencil, Text, or Parametric Shapes from the floating dock, or import an image via Android's Photo Picker.
3. **Style with the Quick Bar**: Select any layer to reveal its top 6 contextual controls; tap **More (+N)** for deeper effects.
4. **Organize with Layers**: Drag to reorder, group selections, add clipping masks, or apply non-destructive Live Pathfinder Booleans.
5. **Export & Share**: Pick `PNG`, `JPG`, `WEBP`, `GIF`, `SVG`, `PSD`, `PDF` (with crop marks & bleed), or `.pvect v3`, then share straight from the preview card.

---

## Export Formats

<details>
<summary><strong>View full export compatibility matrix (8 formats)</strong></summary>

<br />

| Format | Type | Multi-Page / Animation | Key Studio Options |
| :--- | :---: | :---: | :--- |
| **PNG** | Raster (Lossless) | Pages or ZIP Bundle | 1x–4x scale, CMYK soft-proof & `>300% TAC` preflight, batch 1x/2x/3x `.zip` |
| **JPG** | Raster (Lossy) | Pages or ZIP Bundle | 1x–4x scale, quality `50%–100%`, ZIP bundle |
| **WEBP** | Raster (Lossy / Lossless) | Pages or ZIP Bundle | 1x–4x scale, `100%` lossless mode, batch 1x/2x/3x `.zip` |
| **GIF** | Animated Raster | Multi-artboard / Timeline | Live preview, per-frame delay, loop, cross-fade |
| **SVG** | Hybrid Scalable Vector | Single or ZIP Bundle | True vector paths, `<pattern>` fills, embedded PNG fallbacks |
| **PSD** | Layered Raster | Multi-layer document | Preserves layer names, opacity, and bounds |
| **PDF** | Print Vector | Multi-page PDF | Crop marks, bleed box (`0–36 px`), CMYK preflight |
| **`.pvect v3`** | Project Archive | Full project | Self-contained JSON with embedded photos, brushes, swatches & guides |

</details>

<details>
<summary><strong>Common keyboard shortcuts & touch gestures</strong></summary>

<br />

| Shortcut | Action |
| :--- | :--- |
| `Ctrl + K` | Open Command Palette |
| `Ctrl + Z` / `Ctrl + Shift + Z` | Undo / Redo |
| `V` / `P` / `B` / `T` / `R` | Select / Pen / Pencil / Text / Shape |
| **Pinch / Two-finger drag** | Zoom / Pan canvas |

See the full shortcut table in **[docs/SHORTCUTS.md](docs/SHORTCUTS.md)**.

</details>

<details>
<summary><strong>Studio Settings & UX Principles</strong></summary>

<br />

Includes **6 settings sections**: Scalable UI Density (`80%–130%`), Theme & Contrast, Hardware Render Pipeline, Grid/Snapping/Zoom, Custom `.TTF`/`.OTF` Font Importer, and About. Designed around 8 foundational UX laws (Jakob's, Hick's, Miller's, Fitts's, Von Restorff, Doherty, Aesthetic-Usability, and Peak-End).

See full details in **[docs/USER_GUIDE.md](docs/USER_GUIDE.md#uiux-design-principles--studio-settings)**.

</details>

---

## Build from Source

<details>
<summary><strong>Expand local Gradle & Rust build commands</strong></summary>

<br />

```bash
git clone https://github.com/uznom/PixelVect.git
cd PixelVect

# Assemble Debug APK (no external API keys required)
./gradlew :app:assembleDebug

# Run local JVM & Robolectric test suite
./gradlew :app:testDebugUnitTest

# Optional: Run Rust native core unit tests
cargo test --manifest-path rust/pixelvect_core/Cargo.toml
```

Full architecture diagram, tech stack versions, and Roborazzi screenshot commands live in **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**.

</details>

---

## Documentation

- **[User Guide & Settings](docs/USER_GUIDE.md)** — Workspace layouts, all 8 feature guides, Export Complete flow, UX laws, and Studio Settings.
- **[Keyboard Shortcuts & Gestures](docs/SHORTCUTS.md)** — Full hardware keyboard shortcut grid and touch/stylus gestures.
- **[Architecture & Build Setup](docs/ARCHITECTURE.md)** — Offline-first architecture diagram, tech stack versions, and local build/test commands.
