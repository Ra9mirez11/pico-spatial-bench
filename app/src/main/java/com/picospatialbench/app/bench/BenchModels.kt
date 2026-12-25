package com.picospatialbench.app.bench

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

enum class DistancePreset(
    val shortLabel: String,
    val distanceMeters: Float,
    val specimenDiameterMeters: Float,
    val summary: String,
) {
    TABLETOP(
        shortLabel = "0.65m",
        distanceMeters = 0.65f,
        specimenDiameterMeters = 0.18f,
        summary = "Shared Space tabletop ergonomics (board games, close hand interaction)",
    ),
    COCKPIT(
        shortLabel = "1.25m",
        distanceMeters = 1.25f,
        specimenDiameterMeters = 0.30f,
        summary = "Comfortable mixed-reality workspace reach & UI reading distance",
    ),
    WALL(
        shortLabel = "2.20m",
        distanceMeters = 2.20f,
        specimenDiameterMeters = 0.52f,
        summary = "Room-scale wall panels & large architectural visualization",
    ),
    HORIZON(
        shortLabel = "4.80m",
        distanceMeters = 4.80f,
        specimenDiameterMeters = 1.05f,
        summary = "Far-depth check near the ~5.5m PICO Emulator boundary",
    ),
}

enum class SpecimenShape(val label: String, val isGlbAsset: Boolean = false) {
    SHADER_BALL("Ball", isGlbAsset = true),
    SPHERE("Sphere"),
    GEM("Gem"),
    TORUS("Torus"),
    CUBE("Cube"),
}

enum class BenchBlendMode(val sdkName: String) {
    OPAQUE("BlendingMode.OPAQUE"),
    TRANSPARENT("BlendingMode.TRANSPARENT"),
    ADD("BlendingMode.ADD"),
}

enum class BenchCullMode(val label: String, val sdkName: String) {
    BACK("Cull: BACK", "MaterialCullingMode.BACK"),
    NONE("Cull: NONE", "MaterialCullingMode.NONE"),
    FRONT("Cull: FRONT", "MaterialCullingMode.FRONT"),
}

data class SdkPitfallEntry(
    val id: String,
    val shortTitle: String,
    val symptom: String,
    val rootCause: String,
    val exactFix: String,
)

object SdkPitfallCatalog {
    val all: List<SdkPitfallEntry> = listOf(
        SdkPitfallEntry(
            id = "ibl",
            shortTitle = "Dark PBR",
            symptom = "Metallic or glass PBR meshes look black/flat plastic in StageStyle.Mixed.",
            rootCause = "StageStyle.Mixed disables default skybox IBL so passthrough lighting doesn't clash.",
            exactFix = "Attach a local ImageBasedLightComponent (.hdr) + set EnvironmentLightingSettingsComponent(0f) + ImageBasedLightReceiverComponent(iblEntity) recursively.",
        ),
        SdkPitfallEntry(
            id = "gestures",
            shortTitle = "Gestures",
            symptom = "Tap, air-drag, or pinch-scale never fires in emulator or headset.",
            rootCause = "Missing InteractableComponent + CollisionComponent, or calling multiple detectSpatial*Gesture functions inside one Modifier.pointerInput block (they are mutually exclusive).",
            exactFix = "Add InteractableComponent + CollisionComponent(ShapeResource) and chain separate Modifier.pointerInput blocks for Tap, Drag, and Scale. Close Zoom/OBS before emulator webcam tracking.",
        ),
        SdkPitfallEntry(
            id = "cull",
            shortTitle = "5.5m / Cull",
            symptom = "360° panorama sphere is invisible from inside or clips out in the emulator.",
            rootCause = "Default MaterialCullingMode.BACK hides inner sphere faces, and PICO Emulator clips far geometry beyond ~5.5 meters.",
            exactFix = "Set MaterialCullingMode.NONE (or FRONT for inward spheres) and keep panorama radius <= 5.0m (red ticks on the 3D ruler).",
        ),
        SdkPitfallEntry(
            id = "stutter",
            shortTitle = "Stutter",
            symptom = "Micro-stutters or FrmLate spikes even when average FPS reads 90 FPS.",
            rootCause = "Driving 3D transforms via Compose state every frame causes recomposition + GC spikes; recreating MeshResource/Material leaks GPU memory.",
            exactFix = "Drive 3D motion in a native ECS System (registerSystem), throttle HUD state polling to 4 Hz, and call .toGlobal() on reused resources.",
        ),
        SdkPitfallEntry(
            id = "tests",
            shortTitle = "Tests/API",
            symptom = "JVM unit tests throw NoClassDefFoundError or backgroundMaterial fails to compile.",
            rootCause = "Spatial SDK Component/Vector3 classes load native Android runtime hooks unavailable on host JVM; backgroundMaterial requires explicit enable & style args.",
            exactFix = "Keep testable physics/math in primitive-only pure Kotlin objects, and use Modifier.backgroundMaterial(enable = true, style = Material.Regular).",
        ),
    )
}

enum class MaterialPreset(
    val label: String,
    val metallic: Float,
    val roughness: Float,
    val opacity: Float,
    val blending: BenchBlendMode,
    val wireframe: Boolean,
    val unlit: Boolean,
    val colorHex: String,
) {
    CHROME(
        label = "Metal",
        metallic = 0.94f,
        roughness = 0.08f,
        opacity = 1.0f,
        blending = BenchBlendMode.OPAQUE,
        wireframe = false,
        unlit = false,
        colorHex = "#D6E4F0",
    ),
    GLASS(
        label = "Glass",
        metallic = 0.16f,
        roughness = 0.05f,
        opacity = 0.36f,
        blending = BenchBlendMode.TRANSPARENT,
        wireframe = false,
        unlit = false,
        colorHex = "#38BDF8",
    ),
    HOLO_ADD(
        label = "Holo",
        metallic = 0.0f,
        roughness = 0.20f,
        opacity = 1.0f,
        blending = BenchBlendMode.ADD,
        wireframe = false,
        unlit = true,
        colorHex = "#22D3EE",
    ),
    WIREFRAME(
        label = "Wire",
        metallic = 0.0f,
        roughness = 0.40f,
        opacity = 1.0f,
        blending = BenchBlendMode.ADD,
        wireframe = true,
        unlit = true,
        colorHex = "#34D399",
    ),
    MATTE(
        label = "Matte",
        metallic = 0.0f,
        roughness = 0.86f,
        opacity = 1.0f,
        blending = BenchBlendMode.OPAQUE,
        wireframe = false,
        unlit = false,
        colorHex = "#F59E0B",
    ),
}

data class BenchConfig(
    val distancePreset: DistancePreset = DistancePreset.COCKPIT,
    val specimenShape: SpecimenShape = SpecimenShape.SHADER_BALL,
    val materialPreset: MaterialPreset = MaterialPreset.CHROME,
    val metallic: Float = MaterialPreset.CHROME.metallic,
    val roughness: Float = MaterialPreset.CHROME.roughness,
    val opacity: Float = MaterialPreset.CHROME.opacity,
    val localIblEnabled: Boolean = true,
    val iblIntensityExponent: Float = 8.5f,
    val cullMode: BenchCullMode = BenchCullMode.BACK,
    val rulerEnabled: Boolean = true,
    val autoSpin: Boolean = true,
    val userScale: Float = 1.0f,
    val yawDeg: Float = 24f,
    val pitchDeg: Float = 10f,
)

data class FramePacingSnapshot(
    val fps: Float = 0f,
    val lastFrameMs: Float = 0f,
    val avgFrameMs: Float = 0f,
    val maxSpikeMs: Float = 0f,
    val late90HzCount: Int = 0,
    val late60HzCount: Int = 0,
    val totalFrames: Long = 0L,
)

data class GestureTelemetry(
    val tapCount: Int = 0,
    val dragEvents: Int = 0,
    val scaleEvents: Int = 0,
    val lastEventLabel: String = "Ready — tap, air-drag, or two-hand pinch specimen",
    val lastDragDeltaCm: String = "0.0, 0.0 cm",
    val currentScalePercent: Int = 100,
)

/**
 * Pure-Kotlin rolling ECS frame-pacing & stutter diagnostics tracker (JVM-testable).
 */
class FramePacingTracker(
    private val windowSize: Int = 90,
    private val warmupFrames: Int = 0,
) {
    private val samplesMs = FloatArray(windowSize)
    private var cursor = 0
    private var count = 0
    private var skippedWarmup = 0
    private var lastFrameMs = 0f
    private var maxSpikeMs = 0f
    private var late90Hz = 0
    private var late60Hz = 0
    private var totalFrames = 0L

    @Synchronized
    fun recordDeltaSeconds(dtSeconds: Float) {
        if (!dtSeconds.isFinite() || dtSeconds <= 0f) return
        if (skippedWarmup < warmupFrames) {
            skippedWarmup++
            return
        }
        val ms = (dtSeconds * 1000f).coerceIn(0.1f, 500f)
        samplesMs[cursor] = ms
        cursor = (cursor + 1) % windowSize
        if (count < windowSize) count++

        lastFrameMs = ms
        totalFrames++
        if (ms > maxSpikeMs) maxSpikeMs = ms
        if (ms > 11.6f) late90Hz++
        if (ms > 17.2f) late60Hz++
    }

    @Synchronized
    fun snapshot(): FramePacingSnapshot {
        if (count == 0) return FramePacingSnapshot()
        var sum = 0f
        for (i in 0 until count) sum += samplesMs[i]
        val avg = sum / count
        val fps = if (avg > 0.01f) 1000f / avg else 0f
        return FramePacingSnapshot(
            fps = fps,
            lastFrameMs = lastFrameMs,
            avgFrameMs = avg,
            maxSpikeMs = maxSpikeMs,
            late90HzCount = late90Hz,
            late60HzCount = late60Hz,
            totalFrames = totalFrames,
        )
    }

    @Synchronized
    fun reset() {
        cursor = 0
        count = 0
        lastFrameMs = 0f
        maxSpikeMs = 0f
        late90Hz = 0
        late60Hz = 0
        totalFrames = 0L
    }
}

/**
 * Pure-Kotlin spatial ergonomics & gesture clamping math (JVM-testable).
 */
object SpatialBenchMath {
    const val MIN_SCALE = 0.50f
    const val MAX_SCALE = 2.00f
    const val MIN_PITCH_DEG = -45f
    const val MAX_PITCH_DEG = 45f

    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    fun clampPitch(pitchDeg: Float): Float = pitchDeg.coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)

    fun stepDamped(current: Float, target: Float, dt: Float, speed: Float = 8.0f): Float {
        val alpha = min(1f, max(0f, dt.coerceIn(0f, 0.05f) * speed))
        return current + (target - current) * alpha
    }

    /**
     * Computes horizontal/vertical angular span (degrees) of an object of diameter D at distance Z.
     */
    fun angularSizeDegrees(diameterMeters: Float, distanceMeters: Float): Float {
        if (diameterMeters <= 0f || distanceMeters <= 0.05f) return 0f
        val halfAngleRad = atan2(diameterMeters * 0.5, distanceMeters.toDouble())
        return (2.0 * halfAngleRad * 180.0 / PI).toFloat()
    }
}

/**
 * Generates ready-to-paste PICO Spatial SDK 6.3.4 Kotlin material & Mixed-Stage IBL setup snippets.
 */
object KotlinSnippetGenerator {
    fun generate(config: BenchConfig): String {
        val sb = StringBuilder()
        if (config.specimenShape.isGlbAsset) {
            sb.appendLine("// PICO Spatial SDK 6.3.4 — GLB PBR + Recursive Mixed-Stage IBL (${config.distancePreset.shortLabel})")
            sb.appendLine("val glb = Entity.loadSuspend(\"asset://models/studio_shader_ball.glb\")")
            sb.appendLine("fun bindIblTree(e: Entity, ibl: Entity) {")
            if (config.localIblEnabled) {
                sb.appendLine("    e.components.set(EnvironmentLightingSettingsComponent(0.0f))")
                sb.appendLine("    e.components.set(ImageBasedLightReceiverComponent(ibl))")
            } else {
                sb.appendLine("    e.components.remove(ImageBasedLightReceiverComponent::class.java)")
                sb.appendLine("    e.components.set(EnvironmentLightingSettingsComponent(1.0f))")
            }
            sb.appendLine("    e.getChildren().forEach { bindIblTree(it, ibl) }")
            sb.appendLine("}")
            if (config.localIblEnabled) {
                sb.appendLine("iblEnt.components.set(ImageBasedLightComponent(ImageBasedLightSource.Single(hdr), ${fmt(config.iblIntensityExponent)}f))")
            }
            sb.appendLine("bindIblTree(glb, iblEnt)")
            return sb.toString().trimEnd()
        }

        val preset = config.materialPreset
        sb.appendLine("// PICO Spatial SDK 6.3.4 — ${preset.label} (${config.distancePreset.shortLabel})")
        if (preset.unlit) {
            sb.appendLine("val material = UnlitMaterial.create(${preset.blending.sdkName}).apply {")
            sb.appendLine("    setBaseColor(Color4.fromSRGBHex(\"${preset.colorHex}\"))")
            if (preset.wireframe) {
                sb.appendLine("    setPolygonFillMode(PolygonFillMode.LINE)")
            }
            sb.appendLine("    setCullingMode(${config.cullMode.sdkName})")
            sb.appendLine("    setDepthWrite(false)")
            sb.appendLine("    setApplyToneMapping(false)")
            sb.appendLine("}")
        } else {
            sb.appendLine("val material = PhysicallyBasedMaterial.create(${preset.blending.sdkName}).apply {")
            sb.appendLine("    setBaseColor(Color4.fromSRGBHex(\"${preset.colorHex}\"))")
            sb.appendLine("    setMetallic(${fmt(config.metallic)}f)")
            sb.appendLine("    setRoughness(${fmt(config.roughness)}f)")
            if (preset.blending == BenchBlendMode.TRANSPARENT) {
                sb.appendLine("    setOpacity(${fmt(config.opacity)}f)")
                sb.appendLine("    setDepthWrite(false)")
            }
            sb.appendLine("    setCullingMode(${config.cullMode.sdkName})")
            sb.appendLine("}")
        }
        sb.appendLine()
        if (config.localIblEnabled && !preset.unlit) {
            sb.appendLine("// Required in StageStyle.Mixed for crisp metallic/glass reflections:")
            sb.appendLine("iblEntity.components.set(ImageBasedLightComponent(ImageBasedLightSource.Single(hdrTex), ${fmt(config.iblIntensityExponent)}f))")
            sb.appendLine("targetEntity.components.set(EnvironmentLightingSettingsComponent(0.0f))")
            sb.appendLine("targetEntity.components.set(ImageBasedLightReceiverComponent(iblEntity))")
        } else {
            sb.appendLine("// Local HDRI IBL disabled (or Unlit material active)")
            sb.appendLine("targetEntity.components.set(EnvironmentLightingSettingsComponent(1.0f))")
        }
        return sb.toString().trimEnd()
    }

    private fun fmt(v: Float): String = String.format(java.util.Locale.US, "%.2f", v)
}
