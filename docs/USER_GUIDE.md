# PixelVect Studio — Complete User Guide

This guide covers the full feature set of **PixelVect** (**PixelVect Studio**), moved out of the main `README.md` to keep the landing page concise.

---

## Workspace Anatomy & Adaptive Layouts

PixelVect Studio adapts automatically to phones, foldables, and tablets using Material 3 Adaptive Window Size Classes:

### Compact Layout (Phones)

```text
┌────────────────────────────────────────────────────────┐
│  ←   Artboard Title     [Undo] [Redo] [Zoom] [Edit] ⋮  │  <- Top App Bar
├────────────────────────────────────────────────────────┤
│                                                        │
│   ┌────┐                                               │
│   │ ▸  │              ┌───────────────────┐            │
│   │ ✎  │              │                   │            │
│   │ T  │              │   Interactive     │            │
│   │ □  │              │    Artboard       │            │
│   │ ✂  │              │     Canvas        │            │
│   └────┘              │                   │            │
│  Floating             └───────────────────┘            │
│  Tool Dock                                             │
│                                                        │
├────────────────────────────────────────────────────────┤
│ [Color] [Gradient] [Position] [Font] [Size] [More +12] │  <- Contextual Quick Bar
├────────────────────────────────────────────────────────┤
│    [Layers Drawer]    [Quick Actions]    [Edit Sheet]  │  <- Bottom Controls
└────────────────────────────────────────────────────────┘
```

### Expanded Layout (Tablets & Foldables)

```text
┌─────────────────────────────────────────────────────────────────────────┐
│  ←   Artboard Title       [Undo] [Redo] [Zoom] [Export ▾] [Inspector] ⋮ │
├─────────────┬───────────────────────────────────────────┬───────────────┤
│             │  [Page 1] [Page 2] [+ Add Artboard]       │               │
│   Layers    ├───────────────────────────────────────────┤   Inspector   │
│    Rail     │   ┌──┐                                    │     Pane      │
│             │   │▸ │          Interactive               │               │
│  • Group 1  │   │✎ │           Artboard                 │  Fill/Stroke  │
│    ↳ Shape  │   │T │            Canvas                  │  Typography   │
│  • Text     │   │□ │                                    │  3D & FX      │
│  • Photo    │   └──┘                                    │  Transform    │
│             ├───────────────────────────────────────────┤               │
│ [Group/Bool]│ [Top 6 Contextual Quick Bar Chips] [More] │               │
└─────────────┴───────────────────────────────────────────┴───────────────┘
```

> [!NOTE]
> On compact screens, opening the **Layers Drawer** automatically clears the floating tool dock out of the way so every layer row, drag handle, and action button remains unobstructed.

---

## Core Features & Step-by-Step Guides

### 1. Vector Illustration & Path Editing

PixelVect Studio includes a full suite of **26 creative tools** anchored by precision Bézier vector editing.

| Tool | Best Used For | How to Use It |
| :--- | :--- | :--- |
| **Select (`V`)** | Moving, scaling, rotating, aspect-ratio locking, and multi-selecting layers | Tap a layer to select; drag corner handles to scale proportionally when **Ratio Locked** (default for photos) or stretch freely when **Ratio Free** (default for vector shapes & text). Toggle Lock/Unlock in 1 tap from the canvas pill, Quick Bar, or Inspector W/H chain link. |
| **Pen (`P`)** | Crisp logos, icons, and custom Bézier curves | Tap to place sharp anchor points; tap and drag to pull smooth Bézier control handles. Close the path by tapping the starting node. |
| **Pencil (`B`)** | Natural freehand sketching and organic strokes | Draw freely on the canvas; strokes convert into smooth editable vector paths. |
| **Width Tool (`Shift+W`)** | Calligraphic and variable-thickness strokes | Drag across any vector stroke to widen or taper specific segments along the path. |
| **Shape Builder (`Shift+M`)** | Combining overlapping shapes visually | Select two or more overlapping shapes, activate Shape Builder, and drag across regions to merge or punch out areas. |
| **Scissors (`C`) & Knife (`K`)** | Splitting paths and slicing vector shapes | Use **Scissors** to cut a path open at an anchor/segment, or **Knife** to slice straight across a shape into separate pieces. |
| **Parametric Shapes (`R`)** | Instant geometric primitives | Choose from **9 built-in primitives**: Rectangle, Circle, Triangle, Polygon, Star, Cog, Cloud, Donut, and Isometric Cube. |
| **Eyedropper (`I`)** | Sampling colors from anywhere on the canvas | Tap any shape, gradient, or photo pixel to copy its exact color to the active fill or stroke target. |

#### Non-Destructive Live Pathfinder Booleans & Weaves
- **Live Pathfinder Groups**: Select 2+ layers in the Layers panel -> open **More Tools** -> choose **Unite**, **Minus Front**, **Intersect**, or **Exclude (XOR)**. Because the operation is live, you can still move or edit child shapes inside the group at any time.
- **Destructive Booleans**: Use the **Union / Int / Diff / Xor** buttons in multi-select mode to bake paths immediately.
- **Live Intertwine (Overlap Weave)**: Select overlapping artwork and open **Intertwine** from the Quick Bar (or `Ctrl+K` -> *Live Intertwine*) to weave one path cleanly over and under another using Tap or Freehand Lasso zones.
- **Vector Pattern Brushes**: Style any vector path with repeatable motifs: *Chain Link*, *Laurel Leaf*, *Neon Tube*, *Halftone*, *Stitching*, *Ribbon*, *Arrows*, *Sparkles*, or a *Custom Layer* motif.
- **Expand / Bake Appearance**: Convert live booleans, envelope warps, puppet pins, or pattern brushes into pure editable Bézier nodes via `Ctrl+K` -> *Expand / Bake Appearance*.

---

### 2. Typography & Custom Fonts

1. **Add & Edit Text**: Select the **Text Tool (`T`)**, tap the canvas, and type your headline or copy.
2. **Style Quickly**: With a text layer selected, the Quick Bar surfaces **Styles**, **Color**, **Gradient**, **Position**, **Font**, and **Size** immediately, with stroke, shadow, inner glow, letter/line spacing, text case modes, and curved text behind **More**.
3. **Import Custom `.TTF` / `.OTF` Fonts**:
   - Open **Studio Settings** -> **Section 5: Custom TTF Font Importer** -> tap **Add .TTF** (or use `Ctrl+K` -> *Import Custom .TTF / .OTF Font*).
   - Imported fonts are stored locally and appear immediately in the Font picker for all projects.
4. **Type on a Path**: Select a text layer and a vector path, then trigger **Attach Text to Selected Path** (`Ctrl+K`) to flow typography smoothly along curves and circles.
5. **Convert Text to Outlines**: Ready to customize individual letterforms? Use **Convert Text to Editable Vector Outlines** to turn live text into editable Bézier paths.

---

### 3. Photo Editing, Vectorizer & Retouching

PixelVect Studio handles hybrid raster + vector projects seamlessly—without requesting broad gallery permissions (it uses Android's built-in **Photo Picker**).

#### Photo Quick Bar Workflow
When an image layer is selected, the Quick Bar prioritizes the 6 most-used photo actions:
1. **Crop**: Non-destructive aspect and bounds cropping right on the canvas.
2. **Adjust**: Exposure, contrast, highlights, shadows, levels, vignette, and RGB tone curves.
3. **BG Remove**: Isolate subjects cleanly from photo backgrounds.
4. **Filters**: Apply 10 creative filters (*Invert*, *Sepia*, *Black & White*, *Posterize*, *Threshold*, *Duotone*, *Halftone*, *Pixelate*, *Crystallize*, and *Chromatic Aberration*) plus Hue/Saturation/Brightness/Contrast controls.
5. **Mask**: Paint non-destructive brush masks, invert masks, or draw sharp **Poly / Bézier Masks** (`More` -> *Poly Mask*).
6. **Position**: Fine-tune pixel coordinates, alignment, and relative sizing.

#### Retouching Brushes & Image Trace
- **Pixel Retouching Tools**: Use **Clone Stamp (`S`)**, **Liquify (`Q`)**, **Dodge**, **Burn**, **Smudge**, **Eraser (`E`)**, **Magic Wand (`W`)**, and **Lasso (`L`)** directly on image layers.
- **Multi-Color Image Trace (Vectorizer)**: Open **Trace Photo** from the Project Browser or `More` -> **Trace SVG** on any image layer to convert photographs and sketches into clean, multi-color editable vector layers.
- **Before / After Split Wipe**: Toggle **Before / After Split Wipe** from the Studio Menu (`⋮`) or `Ctrl+K` to scrub a live comparison divider across your color grading and adjustments.

---

### 4. True 3D Studio Engine, Warps & Gradients

- **True 3D Studio Engine (Vector Shapes, Paths & Typography)**:
  - **Full 360° XYZ Rotation (`-180°` to `+180°`)**: Orbit any 3D shape or text layer smoothly in 3D space with an **On-Canvas Interactive 3D Trackball Gizmo** (X/Y sphere orbit + outer blue Z-roll ring + live degree HUD), precision XYZ sliders, perspective camera FOV, and **8 Illustrator-matched camera presets** (*Front*, *Iso Top*, *Iso Left*, *Iso Right*, *Off-Axis Left/Right*, *Bottom Up*, *Back 180°*).
  - **3D Extrude & Bevel**: True 3D vertex projection, Z-sorted side-wall mesh, cross-product surface normals, front & back caps, cast ground shadows, and selectable bevel profiles (*Flat*, *Classic*, *Round*, *Chisel*).
  - **True SDF Volumetric Balloon Inflate**: Exact 2-pass Euclidean Signed Distance Field (SDF) height-map dome with per-pixel 3D surface normals, PBR highlights/rim shading, volumetric pillow depth, and *Inflate Both Sides* support—works cleanly on stars, polygons, icons, and text glyphs alike.
  - **True 360° Lathe Revolve**: Spin any 2D vector profile around its *Left Edge*, *Center*, or *Right Edge* axis with offset and sweep controls (`30°–360°`).
  - **Physically Based Materials & Lighting**: 6 materials (*Glossy Plastic*, *Matte Clay*, *Metallic Chrome*, *Brushed Gold*, *Frosted Glass*, *Neon Emissive*) with Roughness, Metallic, Light Azimuth, Light Elevation/Height, and Ambient Light controls.
- **Envelope Warps (14 Presets)**: Bend text or shapes non-destructively using *Arc*, *Arc Lower*, *Arc Upper*, *Arch*, *Bulge*, *Shell*, *Flag*, *Wave*, *Fish*, *Rise*, *Fisheye*, *Inflate*, *Squeeze*, or *Twist*.
- **Live On-Canvas Deformations**:
  - **4-Corner Perspective Pin**: Drag the four corner pins directly on the canvas to skew artwork into custom perspective quads.
  - **Puppet Warp Pin Rig**: Drop articulation pins onto any vector or image layer and drag them to pose and deform organically.
- **Freeform Multi-Point Diffusion Gradients**: Place draggable color pins anywhere inside a shape's bounds to create lush, organic mesh-style color blends.

---

### 5. Layers, Multi-Artboards & Precision Grids

#### Layers Panel Guide
- **Reorder & Group**: Drag any layer by its left **Drag Handle** to reorder stacking order—or drop a layer directly onto a Group row to nest it inside.
- **Color-Coded Tags**: Open a layer's `⋮` menu to assign a color stripe tag for fast visual scanning in complex scenes.
- **Search & Type Filters**: Tap the magnifying glass icon in the Layers header to search by name or filter by `All`, `Text`, `Shapes`, `Images`, or `FX/Adj`.
- **Adjustment Layers**: Tap the tune icon (`+`) in the Layers header to add a non-destructive Adjustment Layer affecting everything beneath it.
- **Clipping Masks**: Use `Multi` select -> **Make Clipping Mask** (or toggle *Clip to Below* in a layer's menu) to mask artwork cleanly inside the shape beneath it.
- **Arrange, Align & Distribute**: Use the bottom bar to move layers to Front/Back, align along horizontal/vertical edges, distribute spacing evenly (3+ layers), or flip horizontally.

#### Multi-Artboards, Guides & Grids
- **Multi-Artboard Strip**: Toggle the Artboard Strip from the Studio Menu (`⋮`) to manage multiple pages, carousel slides, or animation frames inside one project.
- **Artboard Backgrounds**: Configure solid colors, linear gradients (with angle control), background images, or transparent checkerboards.
- **Precision Grids & Snapping**:
  - Switch between **Square**, **Dots**, and **Isometric 30°** grids, plus **1-Point** and **2-Point Perspective Grids** with magnetic snapping.
  - Toggle **Rulers & Guides** to position horizontal and vertical guide lines, or enable **Wireframe Outline Mode** to inspect vector geometry cleanly.

---

### 6. Vector Generators, Stickers & Palettes

- **QR Code & Vector Callout Generator**: Generate crisp, scalable vector QR codes, speech bubbles, arrows, and badges via `Ctrl+K` -> *Generate QR Code or Vector Callout*.
- **Vector Sticker Library**: Drop ready-to-recolor vector stickers directly onto your canvas.
- **Custom Color Palettes & Offline Brand Kits**: Create, edit, and reuse curated palettes, global swatches, and offline Brand Kits (colors, fonts, and logos) alongside recent color history.
- **Keyframe Motion Timeline**: Animate layer transforms and opacity over keyframes and export directly to animated GIF.

---

### 7. Custom Brush Studio & Seamless Pattern Maker

Access both dedicated studios directly from the **Quick Bar** (*Brush* / *Pattern*), the **Studio Menu (`⋮`)**, **Inspector status cards**, or **`Ctrl + K`**.

#### Custom Brush Studio
- **Reusable Presets Across All Projects**: Save unlimited custom brushes locally in Room SQLite; duplicate presets with one tap to iterate safely.
- **Custom PNG Stamp Tip Import**: Import any transparent `.PNG` image via Android's zero-permission Photo Picker to stamp along vector strokes with optional **Tint with Stroke Color**.
- **Full Brush Dynamics**:
  - **Base Width**, **Spacing**, **Size Jitter**, **Position Scatter**, **Rotation Jitter**, **Start Taper**, and **End Taper**.
  - **Stylus Pressure Dynamics**: Independent **Pressure -> Size** and **Pressure -> Opacity** sliders react to hardware stylus pressure along every freehand stroke.
- **Live Canvas Stroke Preview & Active Brush HUD**: Arming any brush switches to the Pencil tool, honors the brush's base width on new strokes, displays a live **Brush Tip Pressure Reticle** under your finger/stylus, and surfaces a floating **Active Brush HUD Pill** at the top-right of the canvas for 1-tap **Edit** or **Disarm (`×`)**.
- **Shareable `.pvbrush.json` Packs**: Export your entire custom brush library (including base64-embedded PNG stamp tips) or import packs from teammates via Android SAF.

#### Seamless Pattern Maker
- **4 Seamless Repeat Layouts**: Switch live between **Grid**, **Brick** (horizontal offset), **Half-Drop** (vertical offset), and **Hex** (honeycomb) tiling with real-time Scale, Rotation, and Offset controls.
- **Two Ways to Build Tiles**:
  - **From Selected Layers**: Select any shapes, text, or icons on your canvas and tap **Capture Selection** to turn them into a repeatable seamless tile.
  - **Direct Tile Composer**: Add quick vector motifs (`+ Star`, `+ Dot`, `+ Poly`), **Flip H**, or **Rot 45°** right inside Pattern Maker without leaving the sheet.
- **Apply & Export**: Apply as a non-destructive fill on any vector layer or across the full artboard background, export standalone seamless tile **PNG** or **SVG** files directly to `Downloads/PixelVectStudio`, or share reusable **`.pvpat.json`** pattern packs.

---

### 8. Project Library, Bulk Actions & Crash Recovery

- **Multi-Select Bulk Project Management**: Tap **Select** in the Project Browser header (or **long-press** any project card) to enter multi-select mode, then **Select All**, **Move to Folder**, **Duplicate**, or **Delete Selected** (with confirmation) in one batch.
- **Atomic Crash Recovery Autosave**: PixelVect Studio writes an atomic crash-recovery checkpoint automatically during edits and whenever the app pauses (`ON_PAUSE`). If the app is interrupted unexpectedly, an **Unsaved Session Found** banner appears at the top of the Project Browser on relaunch with one-tap **Restore** or **Discard**.

---

## Export Complete Experience

Exports execute immediately without artificial progress delays. As soon as your file is saved, **Export Studio** transitions into the **Export Complete** card featuring:
- A rendered preview thumbnail of your exported artwork
- A concise 3-part summary (**Format**, **Output / Resolution**, and **Saved Folder**)
- A prominent **Share Artwork** button wired to Android's native share sheet (`FileProvider`)
- **Export Another** (return to format options without leaving the dialog) and **Done**

---

## UI/UX Design Principles & Studio Settings

### Built Around 8 Foundational UX Laws

| UX Principle | How PixelVect Studio Applies It |
| :--- | :--- |
| **Jakob's Law** | Familiar creative studio layout (left Layers rail/drawer, floating tool dock, bottom contextual bar, right/bottom Inspector) and standard industry shortcuts (`V`, `P`, `T`, `Ctrl+Z`, `Ctrl+K`). |
| **Hick's Law** | Progressive disclosure keeps screens calm: the Quick Bar surfaces the **top 6** layer-relevant actions first behind a clean **More (+N)** toggle; advanced layer tools stay neatly folded until needed. |
| **Miller's Law** | Related controls are grouped into compact visual chunks (top-6 Quick Bar strip, 3-pill export summary, 6 clearly labeled Studio Settings cards). |
| **Fitts's Law** | Primary buttons, Quick Bar chips, and layer actions use generous **48 dp** minimum touch targets and comfortable `52 dp` layer rows for accurate thumb and stylus taps. |
| **Von Restorff Effect** | The single primary action in each context—**New Canvas**, active Quick Bar chip, **Export**, and **Share Artwork**—uses solid Material 3 `primary` container contrast so your eye finds it instantly. |
| **Doherty Threshold** | Zero artificial delays during export, snappy `160–180 ms` drawer and sheet transitions, and subtle instant haptic feedback on tool switches, layer toggles, and completions. |
| **Aesthetic-Usability Effect** | Cohesive Material 3 tonal surfaces, custom display + monospace numeric typography, and balanced spacing keep dense studio controls calm and scannable. |
| **Peak-End Rule** | Finishing an export rewards creators with the celebratory **Export Complete** artwork preview card, success haptic pulse, and effortless one-tap sharing. |

### Studio Settings (6 Sections)

Open **Settings** from the Project Browser or the Editor Studio Menu (`⋮`):

1. **Scalable UI & Density**: Scale the entire workspace UI smoothly from **`80%`** to **`130%`** to match your screen size or comfort preference.
2. **Theme, Palette & Contrast**: Choose **System**, **Light**, or **Dark** theme, toggle Material You **Dynamic Color**, select **Default / Medium / High Contrast**, and enable **Maximize Text Contrast**.
3. **Hardware Render Pipeline**: Toggle GPU hardware acceleration or force CPU fallback if troubleshooting device-specific GPU drivers.
4. **Grid, Snapping & Zoom Step**: Adjust default grid size, snapping behavior, and zoom step granularity.
5. **Custom TTF Font Importer**: Import local `.TTF` / `.OTF` fonts directly into your offline typography library.
6. **About**: View the **PixelVect Studio** app icon, app version, and studio overview (the exclusive in-app home for the app icon, keeping the creative canvas completely distraction-free).

---

[← Back to README](../README.md)
