# Third-Party Notices

**PixelVect (PixelVect Studio)** source code in this repository is licensed under the **MIT License** (see [`LICENSE`](LICENSE)).

This software incorporates or depends on the following third-party open-source libraries and assets, each remaining under its own respective license.

---

## Android Runtime Libraries

| Library | License |
| :--- | :--- |
| AndroidX Core KTX (`androidx.core:core-ktx`) | Apache License 2.0 |
| AndroidX Activity Compose (`androidx.activity:activity-compose`) | Apache License 2.0 |
| AndroidX Lifecycle (`androidx.lifecycle:*`) | Apache License 2.0 |
| Jetpack Compose (`androidx.compose.*`, Material 3, Material 3 Adaptive) | Apache License 2.0 |
| AndroidX Room (`androidx.room:room-runtime`, `room-ktx`, `room-compiler`) | Apache License 2.0 |
| Kotlinx Coroutines (`org.jetbrains.kotlinx:kotlinx-coroutines-*`) | Apache License 2.0 |
| Secrets Gradle Plugin (`com.google.android.libraries.mapsplatform.secrets-gradle-plugin`, build-time) | Apache License 2.0 |

## Rust Native Libraries (`rust/pixelvect_core`)

| Crate | Version | License |
| :--- | :--- | :--- |
| `jni` | `0.21` | MIT OR Apache-2.0 |
| `rayon` | `1.12` | MIT OR Apache-2.0 |

## Testing & Development Dependencies (not shipped in release builds)

| Library | License |
| :--- | :--- |
| JUnit 4 (`junit:junit`) | Eclipse Public License 1.0 |
| Robolectric (`org.robolectric:robolectric`) | MIT License |
| Roborazzi (`io.github.takahirom.roborazzi:*`) | Apache License 2.0 |
| AndroidX Test (`androidx.test:*`, Espresso) | Apache License 2.0 |

## Bundled Fonts (`app/src/main/res/font/`)

The following 17 bundled typefaces are sourced from Google Fonts and distributed separately from PixelVect's MIT source code (verify each font's exact upstream license file before redistribution):

- `abril_fatface.ttf` — Abril Fatface (typically SIL Open Font License 1.1)
- `bebas_neue.ttf` — Bebas Neue (typically SIL Open Font License 1.1)
- `caveat.ttf` — Caveat (typically SIL Open Font License 1.1)
- `cinzel.ttf` — Cinzel (typically SIL Open Font License 1.1)
- `dancing_script.ttf` — Dancing Script (typically SIL Open Font License 1.1)
- `inter.ttf` — Inter (typically SIL Open Font License 1.1)
- `jetbrains_mono.ttf` — JetBrains Mono (typically SIL Open Font License 1.1)
- `lobster.ttf` — Lobster (typically SIL Open Font License 1.1)
- `lora.ttf` — Lora (typically SIL Open Font License 1.1)
- `merriweather.ttf` — Merriweather (typically SIL Open Font License 1.1)
- `montserrat.ttf` — Montserrat (typically SIL Open Font License 1.1)
- `oswald.ttf` — Oswald (typically SIL Open Font License 1.1)
- `pacifico.ttf` — Pacifico (typically SIL Open Font License 1.1)
- `playfair_display.ttf` — Playfair Display (typically SIL Open Font License 1.1)
- `plus_jakarta_sans.ttf` — Plus Jakarta Sans (typically SIL Open Font License 1.1)
- `righteous.ttf` — Righteous (typically SIL Open Font License 1.1)
- `space_grotesk.ttf` — Space Grotesk (typically SIL Open Font License 1.1)

---

For full license texts, consult each project's upstream repository or [https://www.apache.org/licenses/LICENSE-2.0](https://www.apache.org/licenses/LICENSE-2.0), [https://opensource.org/licenses/MIT](https://opensource.org/licenses/MIT), and [https://openfontlicense.org/](https://openfontlicense.org/).
