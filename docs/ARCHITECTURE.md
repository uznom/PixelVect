# Architecture, Tech Stack & Build Setup

Technical reference for contributors inspecting or building **PixelVect** (**PixelVect Studio**) locally.

---

## High-Level Offline-First Architecture

```text
┌────────────────────────────────────────────────────────────────────┐
│                       Jetpack Compose UI                           │
│   ProjectBrowser · EditorScreen · QuickBar · Layers · Inspector    │
│                 ExportDialog · SettingsDialog                      │
└────────────────────────────────┬───────────────────────────────────┘
                                 │ Unidirectional Intents / StateFlow
                                 ▼
┌────────────────────────────────────────────────────────────────────┐
│                       EditorViewModel (MVVM)                       │
│   EditorState · Undo/Redo History · Multi-Artboard · Tool Logic    │
└──────────────┬─────────────────────────────────────┬───────────────┘
               │                                     │
               ▼                                     ▼
┌──────────────────────────────┐      ┌──────────────────────────────┐
│   VectorDrawingEngine &      │      │   Offline Local Persistence  │
│   Rust Native Core (JNI)     │      │   Room SQLite (Projects)     │
│   Canvas · Shaders · 3D ·    │      │   Scoped Storage / MediaStore│
│   GIF · SVG · PDF · .pvect   │      │   Local Custom Font Cache    │
└──────────────────────────────┘      └──────────────────────────────┘
```

---

## Core Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin `2.2.10` (JDK 11 bytecode target) + Rust `2021` (`pixelvect_core`) |
| **UI Toolkit** | Jetpack Compose (`BOM 2026.12.00`), Material 3 (`1.5.0`), Material 3 Adaptive (`1.3.0`) |
| **Architecture** | MVVM with unidirectional `EditorIntent` + immutable `StateFlow<EditorState>` |
| **Native Acceleration** | Rust (`jni`, `rayon`, ARM64 NEON SIMD) for SDF/PBR 3D, filters, vectorizer & codecs |
| **Local Storage** | Room `2.8.5` (with KSP `2.3.5`) + Android `MediaStore` & `FileProvider` |
| **Concurrency** | Kotlinx Coroutines `1.11.0` |
| **Android SDK** | `minSdk 24` · `targetSdk 36` · `compileSdk 37` · AGP `9.1.1` |
| **Testing** | JUnit 4, Compose UI Test (`v2`), Robolectric `4.18.1`, Roborazzi `1.82.0`, `cargo test` |

---

## Building & Running Tests Locally

PixelVect Studio is completely offline-first and requires **no external API keys** to build or run.

```bash
# 1. Clone the repository
git clone https://github.com/uznom/PixelVect.git
cd PixelVect

# 2. Run Rust native core unit tests (optional, requires Rust toolchain)
cargo test --manifest-path rust/pixelvect_core/Cargo.toml

# 3. Assemble the Debug APK
./gradlew :app:assembleDebug

# 4. Run the full local JVM & Robolectric test suite (no emulator required)
./gradlew :app:testDebugUnitTest

# 5. Re-record README screenshots directly from Compose UI (Roborazzi)
./gradlew :app:recordRoborazziDebug \
  --tests "com.example.ReadmeScreenshotsTest" \
  --tests "com.example.ReadmeTabletScreenshotTest"
```

---

[← Back to README](../README.md)
