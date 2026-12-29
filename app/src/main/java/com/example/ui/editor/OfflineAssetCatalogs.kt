package com.example.ui.editor

import com.example.data.model.*
import java.util.UUID

// ─────────────────────────────────────────────────────────────────────────────
// 1. Offline Starter Templates (Multi-Layer Editable Vector Projects)
// ─────────────────────────────────────────────────────────────────────────────

data class StudioTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val width: Float,
    val height: Float,
    val artboardColor: Int,
    val accentColor: Int,
    val buildLayers: () -> List<DesignLayer>
)

fun offlineStarterTemplates(): List<StudioTemplate> = listOf(
    StudioTemplate(
        id = "tpl_pixelvect_brand_svg",
        title = "PixelVect Icon (1:1 SVG)",
        subtitle = "1280 × 1280",
        width = 1280f,
        height = 1280f,
        artboardColor = 0xFFFFFFFF.toInt(),
        accentColor = 0xFF0035EA.toInt(),
        buildLayers = { buildOfficialPixelVectLogoLayers() }
    ),
    StudioTemplate(
        id = "tpl_social_poster",
        title = "Social Story",
        subtitle = "1080 × 1350",
        width = 1080f,
        height = 1350f,
        artboardColor = 0xFF111526.toInt(),
        accentColor = 0xFF3D5AFE.toInt(),
        buildLayers = {
            listOf(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Gradient Orb",
                    type = LayerType.CIRCLE,
                    x = 540f,
                    y = 90f,
                    width = 480f,
                    height = 480f,
                    fillType = FillType.LINEAR_GRADIENT,
                    fillColor = 0xFF3D5AFE.toInt(),
                    fillColorEnd = 0xFF00E5FF.toInt(),
                    fillGradientAngle = 45f,
                    opacity = 0.9f
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Accent Pill",
                    type = LayerType.RECTANGLE,
                    x = 90f,
                    y = 140f,
                    width = 320f,
                    height = 68f,
                    cornerRadius = 34f,
                    cornerStyle = CornerStyle.ROUNDED,
                    fillColor = 0xFFF50057.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Badge Label",
                    type = LayerType.TEXT,
                    x = 90f,
                    y = 146f,
                    width = 320f,
                    height = 56f,
                    text = "NEW RELEASE",
                    textSize = 26f,
                    isBold = true,
                    letterSpacing = 0.14f,
                    textAlignment = TextAlignment.CENTER,
                    fillColor = 0xFFFFFFFF.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Main Headline",
                    type = LayerType.TEXT,
                    x = 90f,
                    y = 480f,
                    width = 900f,
                    height = 280f,
                    text = "DESIGN\nWITHOUT\nLIMITS",
                    textSize = 112f,
                    isBold = true,
                    textAlignment = TextAlignment.LEFT,
                    fillColor = 0xFFFFFFFF.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Bottom Card",
                    type = LayerType.RECTANGLE,
                    x = 90f,
                    y = 1040f,
                    width = 900f,
                    height = 190f,
                    cornerRadius = 32f,
                    cornerStyle = CornerStyle.ROUNDED,
                    fillColor = 0xFF1E243B.toInt(),
                    strokeColor = 0xFF3D5AFE.toInt(),
                    strokeWidth = 4f
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Footer Subtext",
                    type = LayerType.TEXT,
                    x = 130f,
                    y = 1095f,
                    width = 820f,
                    height = 80f,
                    text = "100% Vector • Crafted in PixelVect",
                    textSize = 36f,
                    textAlignment = TextAlignment.LEFT,
                    fillColor = 0xFFD6DEFF.toInt()
                )
            )
        }
    ),
    StudioTemplate(
        id = "tpl_logo_badge",
        title = "Logo Badge",
        subtitle = "1000 × 1000",
        width = 1000f,
        height = 1000f,
        artboardColor = 0xFFFAF6F0.toInt(),
        accentColor = 0xFFC8553D.toInt(),
        buildLayers = {
            listOf(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Outer Ring",
                    type = LayerType.DONUT,
                    x = 150f,
                    y = 150f,
                    width = 700f,
                    height = 700f,
                    holeRadiusRatio = 0.82f,
                    fillColor = 0xFF1D2233.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Inner Crest",
                    type = LayerType.CIRCLE,
                    x = 240f,
                    y = 240f,
                    width = 520f,
                    height = 520f,
                    fillColor = 0xFFC8553D.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Crest Star",
                    type = LayerType.STAR,
                    x = 390f,
                    y = 310f,
                    width = 220f,
                    height = 220f,
                    polygonSides = 6,
                    innerRadiusRatio = 0.45f,
                    fillColor = 0xFFFAF6F0.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Brand Monogram",
                    type = LayerType.TEXT,
                    x = 200f,
                    y = 560f,
                    width = 600f,
                    height = 100f,
                    text = "ATELIER",
                    textSize = 64f,
                    isBold = true,
                    letterSpacing = 0.22f,
                    textAlignment = TextAlignment.CENTER,
                    fillColor = 0xFFFAF6F0.toInt()
                )
            )
        }
    ),
    StudioTemplate(
        id = "tpl_app_icon",
        title = "App Icon",
        subtitle = "1024 × 1024",
        width = 1024f,
        height = 1024f,
        artboardColor = 0xFFFFFFFF.toInt(),
        accentColor = 0xFF00BFA5.toInt(),
        buildLayers = {
            listOf(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Squircle Base",
                    type = LayerType.RECTANGLE,
                    x = 72f,
                    y = 72f,
                    width = 880f,
                    height = 880f,
                    cornerRadius = 210f,
                    cornerStyle = CornerStyle.ROUNDED,
                    fillType = FillType.LINEAR_GRADIENT,
                    fillColor = 0xFF0D47A1.toInt(),
                    fillColorEnd = 0xFF00BFA5.toInt(),
                    fillGradientAngle = 135f
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Isometric Gem",
                    type = LayerType.ISOMETRIC_CUBE,
                    x = 262f,
                    y = 242f,
                    width = 500f,
                    height = 540f,
                    fillColor = 0xFFFFFFFF.toInt(),
                    strokeColor = 0xFF0D47A1.toInt(),
                    strokeWidth = 6f
                )
            )
        }
    ),
    StudioTemplate(
        id = "tpl_business_card",
        title = "Business Card",
        subtitle = "1050 × 600",
        width = 1050f,
        height = 600f,
        artboardColor = 0xFF141824.toInt(),
        accentColor = 0xFFF28F3B.toInt(),
        buildLayers = {
            listOf(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Accent Stripe",
                    type = LayerType.RECTANGLE,
                    x = 0f,
                    y = 0f,
                    width = 36f,
                    height = 600f,
                    fillColor = 0xFFF28F3B.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Geo Emblem",
                    type = LayerType.POLYGON,
                    x = 810f,
                    y = 90f,
                    width = 150f,
                    height = 150f,
                    polygonSides = 6,
                    fillColor = 0xFFF28F3B.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Person Name",
                    type = LayerType.TEXT,
                    x = 100f,
                    y = 140f,
                    width = 660f,
                    height = 90f,
                    text = "ALEX RIVERA",
                    textSize = 58f,
                    isBold = true,
                    letterSpacing = 0.08f,
                    textAlignment = TextAlignment.LEFT,
                    fillColor = 0xFFFFFFFF.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Role Subtitle",
                    type = LayerType.TEXT,
                    x = 100f,
                    y = 225f,
                    width = 600f,
                    height = 60f,
                    text = "Lead Vector Designer",
                    textSize = 30f,
                    textAlignment = TextAlignment.LEFT,
                    fillColor = 0xFFF28F3B.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Contact Block",
                    type = LayerType.TEXT,
                    x = 100f,
                    y = 400f,
                    width = 760f,
                    height = 120f,
                    text = "hello@studio.design\n+1 (555) 019-2834",
                    textSize = 26f,
                    textAlignment = TextAlignment.LEFT,
                    fillColor = 0xFFB8C0D9.toInt()
                )
            )
        }
    ),
    StudioTemplate(
        id = "tpl_isometric_card",
        title = "Isometric Deck",
        subtitle = "1280 × 720",
        width = 1280f,
        height = 720f,
        artboardColor = 0xFFF2F5FF.toInt(),
        accentColor = 0xFF6200EA.toInt(),
        buildLayers = {
            listOf(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Cube Back",
                    type = LayerType.ISOMETRIC_CUBE,
                    x = 820f,
                    y = 150f,
                    width = 240f,
                    height = 260f,
                    fillColor = 0xFF7C4DFF.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Cube Front",
                    type = LayerType.ISOMETRIC_CUBE,
                    x = 920f,
                    y = 310f,
                    width = 240f,
                    height = 260f,
                    fillColor = 0xFF263CD9.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Deck Title",
                    type = LayerType.TEXT,
                    x = 90f,
                    y = 180f,
                    width = 680f,
                    height = 220f,
                    text = "ISOMETRIC\nSYSTEMS",
                    textSize = 86f,
                    isBold = true,
                    textAlignment = TextAlignment.LEFT,
                    fillColor = 0xFF15192B.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Deck Caption",
                    type = LayerType.TEXT,
                    x = 90f,
                    y = 430f,
                    width = 640f,
                    height = 90f,
                    text = "Editable modular shapes ready for pitch decks.",
                    textSize = 30f,
                    textAlignment = TextAlignment.LEFT,
                    fillColor = 0xFF4A5270.toInt()
                )
            )
        }
    ),
    StudioTemplate(
        id = "tpl_quote_card",
        title = "Editorial Quote",
        subtitle = "1080 × 1080",
        width = 1080f,
        height = 1080f,
        artboardColor = 0xFFFFF8EC.toInt(),
        accentColor = 0xFF2E7D32.toInt(),
        buildLayers = {
            listOf(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Frame Border",
                    type = LayerType.RECTANGLE,
                    x = 64f,
                    y = 64f,
                    width = 952f,
                    height = 952f,
                    cornerRadius = 28f,
                    cornerStyle = CornerStyle.ROUNDED,
                    fillColor = 0x00000000,
                    strokeColor = 0xFF2E7D32.toInt(),
                    strokeWidth = 6f
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Quote Text",
                    type = LayerType.TEXT,
                    x = 130f,
                    y = 260f,
                    width = 820f,
                    height = 420f,
                    text = "\"Simplicity is\nabout subtracting\nthe obvious.\"",
                    textSize = 72f,
                    isBold = true,
                    isItalic = true,
                    textAlignment = TextAlignment.CENTER,
                    fillColor = 0xFF1B241E.toInt()
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Author Line",
                    type = LayerType.TEXT,
                    x = 240f,
                    y = 760f,
                    width = 600f,
                    height = 70f,
                    text = "— STUDIO NOTES",
                    textSize = 30f,
                    isBold = true,
                    letterSpacing = 0.18f,
                    textAlignment = TextAlignment.CENTER,
                    fillColor = 0xFF2E7D32.toInt()
                )
            )
        }
    ),
    StudioTemplate(
        id = "tpl_intertwine_weave_monogram",
        title = "Intertwine Weave Monogram",
        subtitle = "1080 × 1080",
        width = 1080f,
        height = 1080f,
        artboardColor = 0xFF0B0F1A.toInt(),
        accentColor = 0xFF00E5FF.toInt(),
        buildLayers = {
            val ringAId = UUID.randomUUID().toString()
            val ringBId = UUID.randomUUID().toString()
            listOf(
                DesignLayer(
                    id = ringAId,
                    name = "Cyan Weave Ring",
                    type = LayerType.DONUT,
                    x = 200f,
                    y = 220f,
                    width = 480f,
                    height = 480f,
                    holeRadiusRatio = 0.64f,
                    fillType = FillType.LINEAR_GRADIENT,
                    fillColor = 0xFF00E5FF.toInt(),
                    fillColorEnd = 0xFF2979FF.toInt(),
                    fillGradientAngle = 45f
                ).updateProStyle {
                    copy(
                        intertwineContactShadow = 0.65f,
                        intertwineZones = listOf(
                            IntertwineWeaveZone(
                                id = UUID.randomUUID().toString(),
                                centerX = 620f,
                                centerY = 360f,
                                radius = 78f,
                                targetOverLayerId = ringBId
                            )
                        )
                    )
                },
                DesignLayer(
                    id = ringBId,
                    name = "Magenta Interlock Ring",
                    type = LayerType.DONUT,
                    x = 400f,
                    y = 220f,
                    width = 480f,
                    height = 480f,
                    holeRadiusRatio = 0.64f,
                    fillType = FillType.LINEAR_GRADIENT,
                    fillColor = 0xFFFF2A85.toInt(),
                    fillColorEnd = 0xFFFFB300.toInt(),
                    fillGradientAngle = 135f
                ),
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Monogram Title",
                    type = LayerType.TEXT,
                    x = 140f,
                    y = 790f,
                    width = 800f,
                    height = 120f,
                    text = "LIVE INTERTWINE WEAVE",
                    textSize = 46f,
                    isBold = true,
                    letterSpacing = 0.14f,
                    textAlignment = TextAlignment.CENTER,
                    fillColor = 0xFFFFFFFF.toInt()
                )
            )
        }
    ),
    StudioTemplate(
        id = "tpl_3d_balloon_lathe_poster",
        title = "3D Balloon & Gold Lathe",
        subtitle = "1080 × 1350",
        width = 1080f,
        height = 1350f,
        artboardColor = 0xFF101322.toInt(),
        accentColor = 0xFFFFD54F.toInt(),
        buildLayers = {
            listOf(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Gold Balloon Star",
                    type = LayerType.STAR,
                    x = 270f,
                    y = 180f,
                    width = 540f,
                    height = 540f,
                    polygonSides = 5,
                    innerRadiusRatio = 0.52f,
                    vertexRounding = 0.22f,
                    fillColor = 0xFFFFD54F.toInt(),
                    is3DEnabled = true,
                    depth3D = 26f
                ).updateProStyle {
                    copy(
                        mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                        inflateVolume = 0.85f,
                        material3DType = Pro3DMaterialPreset.BRUSHED_GOLD,
                        innerGlowEnabled = true,
                        innerGlowColor = 0xFFFFFFFF.toInt(),
                        innerGlowOpacity = 0.45f,
                        innerGlowRadius = 28f
                    )
                },
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Chrome 360° Lathe Ring",
                    type = LayerType.CIRCLE,
                    x = 410f,
                    y = 660f,
                    width = 260f,
                    height = 260f,
                    fillColor = 0xFF38BDF8.toInt(),
                    is3DEnabled = true,
                    depth3D = 24f
                ).updateProStyle {
                    copy(
                        mode3DType = Pro3DGeometryMode.REVOLVE_LATHE,
                        revolveSweepDeg = 360f,
                        material3DType = Pro3DMaterialPreset.METALLIC_CHROME
                    )
                },
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "3D Studio Headline",
                    type = LayerType.TEXT,
                    x = 100f,
                    y = 990f,
                    width = 880f,
                    height = 180f,
                    text = "3D INFLATE & LATHE",
                    textSize = 72f,
                    isBold = true,
                    textAlignment = TextAlignment.CENTER,
                    fillColor = 0xFFFFFFFF.toInt()
                )
            )
        }
    ),
    StudioTemplate(
        id = "tpl_true_3d_balloon_poster",
        title = "True 3D Balloon Studio",
        subtitle = "1080 × 1080",
        width = 1080f,
        height = 1080f,
        artboardColor = 0xFF141824.toInt(),
        accentColor = 0xFFFF2A85.toInt(),
        buildLayers = {
            listOf(
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "3D Balloon Star Emblem",
                    type = LayerType.STAR,
                    x = 290f,
                    y = 240f,
                    width = 500f,
                    height = 500f,
                    fillColor = 0xFFFF2A85.toInt(),
                    strokeColor = 0xFFFFD600.toInt(),
                    strokeWidth = 0f,
                    is3DEnabled = true,
                    depth3D = 42f,
                    rotation3dX = 18f,
                    rotation3dY = -24f,
                    rotation3dZ = 8f,
                    shadow3DEnabled = true
                ).updateProStyle {
                    copy(
                        mode3DType = Pro3DGeometryMode.INFLATE_BALLOON,
                        inflateVolume = 0.85f,
                        inflateBothSides = true,
                        material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC,
                        materialRoughness = 0.16f,
                        materialMetallic = 0.28f
                    )
                },
                DesignLayer(
                    id = UUID.randomUUID().toString(),
                    name = "3D Studio Title",
                    type = LayerType.TEXT,
                    text = "3D STUDIO",
                    x = 180f,
                    y = 770f,
                    width = 720f,
                    height = 170f,
                    textSize = 112f,
                    isBold = true,
                    textAlignment = TextAlignment.CENTER,
                    fillColor = 0xFF00E5FF.toInt(),
                    is3DEnabled = true,
                    depth3D = 32f,
                    rotation3dX = 14f,
                    rotation3dY = -18f,
                    rotation3dZ = 0f
                ).updateProStyle {
                    copy(
                        mode3DType = Pro3DGeometryMode.EXTRUDE,
                        bevel3DStyle = Pro3DBevelStyle.ROUND,
                        bevel3DSize = 7f,
                        material3DType = Pro3DMaterialPreset.GLOSSY_PLASTIC
                    )
                }
            )
        }
    )
)

// ─────────────────────────────────────────────────────────────────────────────
// 2. Offline Editable Vector Sticker & Icon Pack (18 Pure Vector Paths)
// ─────────────────────────────────────────────────────────────────────────────

data class VectorSticker(
    val id: String,
    val name: String,
    val category: String,
    val defaultColor: Int,
    val buildNodes: () -> List<PathShapeNode>
)

fun offlineVectorStickers(): List<VectorSticker> = listOf(
    VectorSticker("stk_arrow", "Bold Arrow", "Arrows", 0xFF263CD9.toInt()) {
        polygonNodes(
            listOf(
                20f to 75f, 120f to 75f, 120f to 30f, 200f to 110f,
                120f to 190f, 120f to 145f, 20f to 145f
            )
        )
    },
    VectorSticker("stk_bolt", "Lightning", "Flair", 0xFFFFB300.toInt()) {
        polygonNodes(
            listOf(
                122f to 12f, 44f to 120f, 104f to 120f, 88f to 208f,
                176f to 96f, 114f to 96f
            )
        )
    },
    VectorSticker("stk_heart", "Heart", "Flair", 0xFFE91E63.toInt()) {
        listOf(
            PathShapeNode(110f, 195f, 110f, 195f, 45f, 150f, isSmooth = true, isMoveTo = true),
            PathShapeNode(25f, 82f, 20f, 120f, 25f, 38f, isSmooth = true),
            PathShapeNode(70f, 34f, 42f, 30f, 94f, 36f, isSmooth = true),
            PathShapeNode(110f, 66f, 102f, 48f, 118f, 48f, isSmooth = true),
            PathShapeNode(150f, 34f, 126f, 36f, 178f, 30f, isSmooth = true),
            PathShapeNode(195f, 82f, 195f, 38f, 200f, 120f, isSmooth = true),
            PathShapeNode(110f, 195f, 175f, 150f, 110f, 195f, isSmooth = true)
        )
    },
    VectorSticker("stk_sparkle", "Sparkle", "Flair", 0xFF7C4DFF.toInt()) {
        listOf(
            PathShapeNode(110f, 12f, 110f, 12f, 118f, 86f, isSmooth = true, isMoveTo = true),
            PathShapeNode(208f, 110f, 134f, 102f, 134f, 118f, isSmooth = true),
            PathShapeNode(110f, 208f, 118f, 134f, 102f, 134f, isSmooth = true),
            PathShapeNode(12f, 110f, 86f, 118f, 86f, 102f, isSmooth = true)
        )
    },
    VectorSticker("stk_speech", "Speech Bubble", "UI & Badges", 0xFF00ACC1.toInt()) {
        polygonNodes(
            listOf(
                26f to 36f, 194f to 36f, 194f to 152f, 94f to 152f,
                50f to 194f, 62f to 152f, 26f to 152f
            )
        )
    },
    VectorSticker("stk_shield", "Shield", "UI & Badges", 0xFF2E7D32.toInt()) {
        polygonNodes(
            listOf(
                110f to 16f, 190f to 48f, 184f to 124f, 110f to 204f,
                36f to 124f, 30f to 48f
            )
        )
    },
    VectorSticker("stk_crown", "Crown", "UI & Badges", 0xFFFF9800.toInt()) {
        polygonNodes(
            listOf(
                24f to 176f, 24f to 64f, 70f to 112f, 110f to 44f,
                150f to 112f, 196f to 64f, 196f to 176f
            )
        )
    },
    VectorSticker("stk_bookmark", "Bookmark", "UI & Badges", 0xFF3949AB.toInt()) {
        polygonNodes(
            listOf(
                52f to 20f, 168f to 20f, 168f to 200f, 110f to 156f, 52f to 200f
            )
        )
    },
    VectorSticker("stk_seal", "Badge Seal", "UI & Badges", 0xFFD81B60.toInt()) {
        radialStarNodes(110f, 110f, 96f, 76f, 12)
    },
    VectorSticker("stk_sunburst", "Sunburst", "Nature", 0xFFFF6D00.toInt()) {
        radialStarNodes(110f, 110f, 98f, 58f, 8)
    },
    VectorSticker("stk_play", "Play Triangle", "UI & Badges", 0xFF00897B.toInt()) {
        polygonNodes(listOf(54f to 26f, 188f to 110f, 54f to 194f))
    },
    VectorSticker("stk_cursor", "Pointer", "Arrows", 0xFF1E2235.toInt()) {
        polygonNodes(
            listOf(
                44f to 22f, 178f to 114f, 118f to 126f, 146f to 188f,
                118f to 200f, 90f to 138f, 44f to 176f
            )
        )
    },
    VectorSticker("stk_leaf", "Leaf", "Nature", 0xFF43A047.toInt()) {
        listOf(
            PathShapeNode(34f, 186f, 34f, 186f, 32f, 64f, isSmooth = true, isMoveTo = true),
            PathShapeNode(186f, 34f, 96f, 26f, 192f, 122f, isSmooth = true),
            PathShapeNode(34f, 186f, 152f, 190f, 34f, 186f, isSmooth = true)
        )
    },
    VectorSticker("stk_ribbon", "Banner Ribbon", "UI & Badges", 0xFF8E24AA.toInt()) {
        polygonNodes(
            listOf(
                18f to 62f, 202f to 62f, 178f to 110f, 202f to 158f,
                18f to 158f, 42f to 110f
            )
        )
    },
    VectorSticker("stk_tag", "Price Tag", "UI & Badges", 0xFF546E7A.toInt()) {
        polygonNodes(
            listOf(
                24f to 110f, 86f to 42f, 196f to 42f, 196f to 178f, 86f to 178f
            )
        )
    },
    VectorSticker("stk_diamond", "Gem Cut", "Flair", 0xFF00BCD4.toInt()) {
        polygonNodes(
            listOf(
                54f to 38f, 166f to 38f, 202f to 92f, 110f to 192f, 18f to 92f
            )
        )
    },
    VectorSticker("stk_compass", "Compass Rose", "Nature", 0xFF1565C0.toInt()) {
        radialStarNodes(110f, 110f, 98f, 28f, 4)
    },
    VectorSticker("stk_double_arrow", "Swap Arrows", "Arrows", 0xFF5E35B1.toInt()) {
        polygonNodes(
            listOf(
                18f to 110f, 76f to 52f, 76f to 86f, 144f to 86f,
                144f to 52f, 202f to 110f, 144f to 168f, 144f to 134f,
                76f to 134f, 76f to 168f
            )
        )
    }
)

fun VectorSticker.toDesignLayer(centerX: Float, centerY: Float, size: Float = 200f): DesignLayer {
    val scale = size / 220f
    val nodes = buildNodes().map { n ->
        n.copy(
            x = n.x * scale,
            y = n.y * scale,
            cp1x = n.cp1x * scale,
            cp1y = n.cp1y * scale,
            cp2x = n.cp2x * scale,
            cp2y = n.cp2y * scale
        )
    }
    return DesignLayer(
        id = UUID.randomUUID().toString(),
        name = name,
        type = LayerType.PATH,
        x = centerX - size / 2f,
        y = centerY - size / 2f,
        width = size,
        height = size,
        fillColor = defaultColor,
        strokeColor = 0x00000000,
        strokeWidth = 0f,
        pathNodes = nodes,
        pathClosed = true
    )
}
