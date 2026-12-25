package com.picospatialbench.app.content

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.picospatialbench.app.bench.BenchConfig
import com.picospatialbench.app.bench.BenchCullMode
import com.picospatialbench.app.bench.DistancePreset
import com.picospatialbench.app.bench.FramePacingSnapshot
import com.picospatialbench.app.bench.GestureTelemetry
import com.picospatialbench.app.bench.KotlinSnippetGenerator
import com.picospatialbench.app.bench.MaterialPreset
import com.picospatialbench.app.bench.SdkPitfallCatalog
import com.picospatialbench.app.bench.SpatialBenchMath
import com.picospatialbench.app.bench.SpecimenShape
import com.picospatialbench.app.scene.BenchRuntimeMetrics
import com.picospatialbench.app.scene.BenchSceneController
import com.picospatialbench.app.scene.FramePacingSystem
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.dsl.registerSystem
import com.pico.spatial.ui.foundation.dsl.unregisterSystem
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialScaleGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.Material
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private enum class InspectorTab(val label: String) {
    GESTURES("Gestures"),
    PACING("Pacing"),
    SNIPPET("Kotlin"),
    FIXES("Fix Guide"),
}

private object BenchPalette {
    val panelGradient = Brush.linearGradient(
        0.0f to Color(0xE6070F1B),
        0.55f to Color(0xDF0D182A),
        1.0f to Color(0xE4060D18),
    )
    val cardFill = Color(0xD4050B14)
    val borderGlow = Color(0x7838BDF8)
    val cardBorder = Color(0x4C64748B)
    val inactiveBtn = Color(0xFF1A2538)
    val inactiveBtnText = Color(0xFFE2E8F0)
    val textPrimary = Color(0xFFF8FAFC)
    val textSecondary = Color(0xFF94A3B8)
    val cyanAccent = Color(0xFF0EA5E9)
    val emeraldAccent = Color(0xFF10B981)
    val amberAccent = Color(0xFFF59E0B)
    val roseAccent = Color(0xFFFB7185)
}

@Composable
fun HomeStage() {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lengthConverter = LocalPhysicalLengthConverter.current
    val scope = rememberCoroutineScope()

    var config by remember { mutableStateOf(BenchConfig()) }
    var activeTab by remember { mutableStateOf(InspectorTab.GESTURES) }
    var selectedPitfallId by remember { mutableStateOf(SdkPitfallCatalog.all.first().id) }
    var metrics by remember { mutableStateOf(FramePacingSnapshot()) }
    var gestures by remember { mutableStateOf(GestureTelemetry()) }
    var copyFeedback by remember { mutableStateOf<String?>(null) }

    val controller = remember { BenchSceneController() }
    val rootHolder = remember { arrayOfNulls<Entity>(1) }

    // Poll live ECS frame pacing at 4 Hz without recomposing per display frame
    LaunchedEffect(Unit) {
        while (true) {
            metrics = BenchRuntimeMetrics.snapshot()
            delay(250L)
        }
    }

    DisposableEffect(Unit) {
        registerSystem<FramePacingSystem>()
        onDispose {
            unregisterSystem<FramePacingSystem>()
            controller.close()
            rootHolder[0]?.destroy(false)
            rootHolder[0] = null
        }
    }

    val leftPanelSize = panelSize(472.dp, Dp.Unspecified)
    val rightPanelSize = panelSize(486.dp, Dp.Unspecified)
    val hudPanelSize = panelSize(590.dp, Dp.Unspecified)

    SpatialView(
        modifier = Modifier
            // 1. Direct 3D spatial tap detection (tests webcam hand pinch-tap & controller trigger)
            .pointerInput(context, controller) {
                detectSpatialTapGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any { controller.isSpecimenHit(it) },
                ) {
                    val nextTaps = gestures.tapCount + 1
                    gestures = gestures.copy(
                        tapCount = nextTaps,
                        lastEventLabel = "TAP #$nextTaps on ${config.specimenShape.label} (${config.distancePreset.shortLabel})",
                    )
                    config = config.copy(autoSpin = !config.autoSpin)
                }
            }
            // 2. Direct single-hand 3D drag detection (logs exact delta in centimeters)
            .pointerInput(context, controller, density, lengthConverter) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any { controller.isSpecimenHit(it) },
                    onDragStart = { _, _ ->
                        gestures = gestures.copy(lastEventLabel = "DRAG started (3D space)")
                    },
                    onDragEnd = { _ ->
                        gestures = gestures.copy(lastEventLabel = "DRAG ended (${gestures.lastDragDeltaCm})")
                    },
                ) { dragValue ->
                    val dxMeters = with(density) {
                        lengthConverter.dpToLength(dragValue.dragAmount.x.toDp(), LengthUnit.Meters)
                    }
                    val dyMeters = with(density) {
                        lengthConverter.dpToLength(dragValue.dragAmount.y.toDp(), LengthUnit.Meters)
                    }
                    val (nextYaw, nextPitch) = controller.applyDirectDragDelta(dxMeters, dyMeters)
                    config = config.copy(autoSpin = false, yawDeg = nextYaw, pitchDeg = nextPitch)
                    val deltaStr = String.format(Locale.US, "%+.1f, %+.1f cm", dxMeters * 100f, dyMeters * 100f)
                    gestures = gestures.copy(
                        dragEvents = gestures.dragEvents + 1,
                        lastDragDeltaCm = deltaStr,
                        lastEventLabel = "DRAG yaw=${nextYaw.roundToInt()} deg pitch=${nextPitch.roundToInt()} deg",
                    )
                }
            }
            // 3. Direct two-hand pinch-to-scale detection
            .pointerInput(context, controller) {
                detectSpatialScaleGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any { controller.isSpecimenHit(it) },
                ) { scaleValue ->
                    val updated = controller.applyDirectScaleFactor(scaleValue.scaleValue)
                    val pct = (updated * 100f).roundToInt()
                    config = config.copy(userScale = updated)
                    gestures = gestures.copy(
                        scaleEvents = gestures.scaleEvents + 1,
                        currentScalePercent = pct,
                        lastEventLabel = "PINCH SCALE -> $pct%",
                    )
                }
            },
        attachments = {
            AttachmentPanel(
                id = "bench_controls_left",
                size = leftPanelSize,
                alignment = AttachmentPanelComponent.Alignment.CENTER,
            ) {
                BenchControlPanel(
                    config = config,
                    onUpdateConfig = { next ->
                        config = next
                        copyFeedback = null
                    },
                    onResetPose = {
                        config = config.copy(
                            userScale = 1.0f,
                            yawDeg = 24f,
                            pitchDeg = 10f,
                            autoSpin = true,
                        )
                        gestures = gestures.copy(
                            currentScalePercent = 100,
                            lastEventLabel = "Pose reset to 100% (${config.distancePreset.shortLabel})",
                        )
                    },
                )
            }

            AttachmentPanel(
                id = "bench_inspector_right",
                size = rightPanelSize,
                alignment = AttachmentPanelComponent.Alignment.CENTER,
            ) {
                BenchInspectorPanel(
                    config = config,
                    activeTab = activeTab,
                    selectedPitfallId = selectedPitfallId,
                    metrics = metrics,
                    gestures = gestures,
                    copyFeedback = copyFeedback,
                    onSelectTab = { activeTab = it },
                    onSelectPitfall = { selectedPitfallId = it },
                    onResetMetrics = {
                        BenchRuntimeMetrics.reset()
                        metrics = FramePacingSnapshot()
                    },
                    onCopySnippet = { snippet ->
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("PICO Spatial SDK 6.3.4", snippet))
                        Log.i("PicoSpatialBench", "\n$snippet")
                        copyFeedback = "Copied to clipboard + logged to adb logcat -s PicoSpatialBench"
                    },
                )
            }

            AttachmentPanel(
                id = "bench_hud_top",
                size = hudPanelSize,
                alignment = AttachmentPanelComponent.Alignment.CENTER,
            ) {
                BenchTelemetryHud(config = config, metrics = metrics)
            }
        },
        initial = { content, attachments ->
            val root = Entity().apply { setName("pico_spatial_bench_root") }
            rootHolder[0] = root
            content.addEntity(root)

            controller.attachToScene(root, scope, config)

            attachments.entity("bench_controls_left")?.let { panel ->
                panel.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(-0.62f, 1.44f, -1.34f))
                    setEulerAngles(EulerAngles(0f, 18f, 0f))
                }
                root.addChild(panel)
            }

            attachments.entity("bench_inspector_right")?.let { panel ->
                panel.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0.64f, 1.44f, -1.34f))
                    setEulerAngles(EulerAngles(0f, -18f, 0f))
                }
                root.addChild(panel)
            }

            attachments.entity("bench_hud_top")?.let { panel ->
                panel.components[TransformComponent::class.java]?.apply {
                    setPosition(Vector3(0f, 1.88f, -1.28f))
                    setEulerAngles(EulerAngles(8f, 0f, 0f))
                }
                root.addChild(panel)
            }
        },
        update = { _, _ ->
            controller.applyConfig(config)
        },
    )
}

@Composable
private fun BenchTelemetryHud(
    config: BenchConfig,
    metrics: FramePacingSnapshot,
) {
    val diameterCm = (config.distancePreset.specimenDiameterMeters * config.userScale * 100f).roundToInt()
    val fovDeg = SpatialBenchMath.angularSizeDegrees(
        diameterMeters = config.distancePreset.specimenDiameterMeters * config.userScale,
        distanceMeters = config.distancePreset.distanceMeters,
    )
    val pacingHealthy = metrics.maxSpikeMs <= 16.7f || metrics.totalFrames < 10L
    val statusColor = if (pacingHealthy) BenchPalette.emeraldAccent else BenchPalette.amberAccent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .background(BenchPalette.panelGradient)
            .border(1.dp, BenchPalette.borderGlow, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "PICO Spatial Bench · SDK 6.3.4",
                    style = PicoTheme.typography.titleMedium,
                    color = BenchPalette.textPrimary,
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "Z: %.2fm · Size: %dcm (%.1f° FOV) · IBL: %s",
                        config.distancePreset.distanceMeters,
                        diameterCm,
                        fovDeg,
                        if (config.localIblEnabled) "ON" else "OFF",
                    ),
                    style = PicoTheme.typography.bodySmall,
                    color = BenchPalette.textSecondary,
                )
            }
        }

        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = String.format(Locale.US, "%.0f FPS · %.1f ms", metrics.fps, metrics.avgFrameMs),
                style = PicoTheme.typography.titleMedium,
                color = statusColor,
            )
            Text(
                text = String.format(
                    Locale.US,
                    "Spike %.1f ms · Late90: %d",
                    metrics.maxSpikeMs,
                    metrics.late90HzCount,
                ),
                style = PicoTheme.typography.bodySmall,
                color = BenchPalette.textSecondary,
            )
        }
    }
}

@Composable
private fun BenchControlPanel(
    config: BenchConfig,
    onUpdateConfig: (BenchConfig) -> Unit,
    onResetPose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .background(BenchPalette.panelGradient)
            .border(1.2.dp, BenchPalette.borderGlow, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "Spatial Calibration & PBR Lab",
                    style = PicoTheme.typography.titleLarge,
                    color = BenchPalette.textPrimary,
                )
                Text(
                    text = "Shared Space scale, Mixed-Stage IBL & gesture harness",
                    style = PicoTheme.typography.bodySmall,
                    color = BenchPalette.textSecondary,
                )
            }
            BenchPillButton(
                label = "Reset",
                selected = false,
                onClick = onResetPose,
            )
        }

        // 1. Distance & Scale Calibration Presets (0.65m .. 4.80m)
        Text(
            text = "1. Distance & Emulator Limit (0.65m – 4.80m)",
            style = PicoTheme.typography.labelLarge,
            color = BenchPalette.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DistancePreset.entries.forEach { preset ->
                BenchPillButton(
                    label = preset.shortLabel,
                    selected = config.distancePreset == preset,
                    accent = BenchPalette.cyanAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { onUpdateConfig(config.copy(distancePreset = preset)) },
                )
            }
        }

        // 2. Specimen Mesh Selector (2K PBR Lookdev GLB + 4 Procedural Meshes)
        Text(
            text = if (config.specimenShape.isGlbAsset) {
                "2. Specimen · 2K PBR Lookdev Shader Ball (GLB)"
            } else {
                "2. Calibration Specimen Geometry (live shader)"
            },
            style = PicoTheme.typography.labelLarge,
            color = BenchPalette.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SpecimenShape.entries.forEach { shape ->
                BenchPillButton(
                    label = shape.label,
                    selected = config.specimenShape == shape,
                    accent = BenchPalette.emeraldAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { onUpdateConfig(config.copy(specimenShape = shape)) },
                )
            }
        }

        // 3. PBR & Unlit Material Presets
        Text(
            text = "3. Material Preset & Mixed-Stage IBL",
            style = PicoTheme.typography.labelLarge,
            color = BenchPalette.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MaterialPreset.entries.forEach { preset ->
                BenchPillButton(
                    label = preset.label,
                    selected = config.materialPreset == preset,
                    accent = BenchPalette.cyanAccent,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onUpdateConfig(
                            config.copy(
                                materialPreset = preset,
                                metallic = preset.metallic,
                                roughness = preset.roughness,
                                opacity = preset.opacity,
                            ),
                        )
                    },
                )
            }
        }

        // 4. Live Local Studio HDRI IBL + Culling Mode + 3D Ruler + Auto Spin
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BenchPillButton(
                label = if (config.localIblEnabled) "IBL: ON" else "IBL: OFF",
                selected = config.localIblEnabled,
                accent = BenchPalette.emeraldAccent,
                modifier = Modifier.weight(1f),
                onClick = { onUpdateConfig(config.copy(localIblEnabled = !config.localIblEnabled)) },
            )
            BenchPillButton(
                label = config.cullMode.label,
                selected = config.cullMode != BenchCullMode.BACK,
                accent = BenchPalette.amberAccent,
                modifier = Modifier.weight(1.1f),
                onClick = {
                    val values = BenchCullMode.entries
                    val next = values[(values.indexOf(config.cullMode) + 1) % values.size]
                    onUpdateConfig(config.copy(cullMode = next))
                },
            )
            BenchPillButton(
                label = if (config.rulerEnabled) "Ruler: ON" else "Ruler: OFF",
                selected = config.rulerEnabled,
                accent = BenchPalette.cyanAccent,
                modifier = Modifier.weight(1f),
                onClick = { onUpdateConfig(config.copy(rulerEnabled = !config.rulerEnabled)) },
            )
            BenchPillButton(
                label = if (config.autoSpin) "Spin" else "Paused",
                selected = config.autoSpin,
                accent = BenchPalette.cyanAccent,
                modifier = Modifier.weight(0.8f),
                onClick = { onUpdateConfig(config.copy(autoSpin = !config.autoSpin)) },
            )
        }

        // 5. Fine PBR & IBL Tuning Steppers
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(BenchPalette.cardFill)
                .border(1.dp, BenchPalette.cardBorder, RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StepperRow(
                label = String.format(Locale.US, "Metallic: %.2f", config.metallic),
                onMinus = { onUpdateConfig(config.copy(metallic = (config.metallic - 0.15f).coerceIn(0f, 1f))) },
                onPlus = { onUpdateConfig(config.copy(metallic = (config.metallic + 0.15f).coerceIn(0f, 1f))) },
            )
            StepperRow(
                label = String.format(Locale.US, "Roughness: %.2f", config.roughness),
                onMinus = { onUpdateConfig(config.copy(roughness = (config.roughness - 0.12f).coerceIn(0.02f, 1f))) },
                onPlus = { onUpdateConfig(config.copy(roughness = (config.roughness + 0.12f).coerceIn(0.02f, 1f))) },
            )
            StepperRow(
                label = String.format(Locale.US, "IBL Exponent: %.1f", config.iblIntensityExponent),
                onMinus = {
                    onUpdateConfig(config.copy(iblIntensityExponent = (config.iblIntensityExponent - 1.5f).coerceIn(1f, 12f)))
                },
                onPlus = {
                    onUpdateConfig(config.copy(iblIntensityExponent = (config.iblIntensityExponent + 1.5f).coerceIn(1f, 12f)))
                },
            )
        }
    }
}

@Composable
private fun BenchInspectorPanel(
    config: BenchConfig,
    activeTab: InspectorTab,
    selectedPitfallId: String,
    metrics: FramePacingSnapshot,
    gestures: GestureTelemetry,
    copyFeedback: String?,
    onSelectTab: (InspectorTab) -> Unit,
    onSelectPitfall: (String) -> Unit,
    onResetMetrics: () -> Unit,
    onCopySnippet: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .background(BenchPalette.panelGradient)
            .border(1.2.dp, BenchPalette.borderGlow, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Diagnostics & Kotlin SDK Export",
            style = PicoTheme.typography.titleLarge,
            color = BenchPalette.textPrimary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            InspectorTab.entries.forEach { tab ->
                BenchPillButton(
                    label = tab.label,
                    selected = activeTab == tab,
                    accent = BenchPalette.cyanAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectTab(tab) },
                )
            }
        }

        when (activeTab) {
            InspectorTab.GESTURES -> {
                val diameterCm = (config.distancePreset.specimenDiameterMeters * config.userScale * 100f).roundToInt()
                val fovDeg = SpatialBenchMath.angularSizeDegrees(
                    config.distancePreset.specimenDiameterMeters * config.userScale,
                    config.distancePreset.distanceMeters,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BenchPalette.cardFill)
                        .border(1.dp, BenchPalette.cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Hand Tracking & Gesture Verification Pad",
                        style = PicoTheme.typography.titleMedium,
                        color = BenchPalette.cyanAccent,
                    )
                    Text(
                        text = "[${if (gestures.tapCount > 0) "PASS" else "WAIT"}] Tap: ${gestures.tapCount}  ·  [${if (gestures.dragEvents > 0) "PASS" else "WAIT"}] Drag: ${gestures.dragEvents}  ·  [${if (gestures.scaleEvents > 0) "PASS" else "WAIT"}] Pinch: ${gestures.scaleEvents}",
                        style = PicoTheme.typography.bodyMedium,
                        color = BenchPalette.textPrimary,
                    )
                    Text(
                        text = "Last event: ${gestures.lastEventLabel}",
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.emeraldAccent,
                    )
                    Text(
                        text = "Last 3D drag delta: ${gestures.lastDragDeltaCm} · Scale: ${gestures.currentScalePercent}% · Tip: chain separate Modifier.pointerInput blocks per gesture.",
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.textSecondary,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BenchPalette.cardFill)
                        .border(1.dp, BenchPalette.cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = "Ergonomics · ${config.distancePreset.shortLabel}",
                        style = PicoTheme.typography.titleMedium,
                        color = BenchPalette.textPrimary,
                    )
                    Text(
                        text = config.distancePreset.summary,
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.textSecondary,
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "Physical diameter: %d cm · Angular size: %.1f° · Red ruler bar marks 4.5–5.0m near emulator ~5.5m limit.",
                            diameterCm,
                            fovDeg,
                        ),
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.textPrimary,
                    )
                }
            }

            InspectorTab.PACING -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BenchPalette.cardFill)
                        .border(1.dp, BenchPalette.cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Native ECS Frame-Pacing Telemetry",
                            style = PicoTheme.typography.titleMedium,
                            color = BenchPalette.emeraldAccent,
                        )
                        BenchPillButton(
                            label = "Reset Stats",
                            selected = false,
                            onClick = onResetMetrics,
                        )
                    }
                    Text(
                        text = String.format(
                            Locale.US,
                            "Rolling FPS: %.1f   ·   Avg dt: %.2f ms   ·   Last dt: %.2f ms",
                            metrics.fps,
                            metrics.avgFrameMs,
                            metrics.lastFrameMs,
                        ),
                        style = PicoTheme.typography.bodyMedium,
                        color = BenchPalette.textPrimary,
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "Worst spike: %.2f ms   ·   Late >11.6ms (90Hz): %d   ·   Late >17.2ms (60Hz): %d",
                            metrics.maxSpikeMs,
                            metrics.late90HzCount,
                            metrics.late60HzCount,
                        ),
                        style = PicoTheme.typography.bodySmall,
                        color = if (metrics.late60HzCount > 0) BenchPalette.roseAccent else BenchPalette.textSecondary,
                    )
                    Text(
                        text = "Total ECS frames sampled: ${metrics.totalFrames}. Watch max spike & late-frame counters to spot stutter hidden behind a steady 90 FPS average.",
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.textSecondary,
                    )
                }
            }

            InspectorTab.SNIPPET -> {
                val snippet = remember(config) { KotlinSnippetGenerator.generate(config) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BenchPalette.cardFill)
                        .border(1.dp, BenchPalette.cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = snippet,
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.textPrimary,
                    )
                    BenchPillButton(
                        label = "Copy Kotlin + Print to Logcat",
                        selected = true,
                        accent = BenchPalette.cyanAccent,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onCopySnippet(snippet) },
                    )
                    if (copyFeedback != null) {
                        Text(
                            text = copyFeedback,
                            style = PicoTheme.typography.bodySmall,
                            color = BenchPalette.emeraldAccent,
                        )
                    }
                }
            }

            InspectorTab.FIXES -> {
                val entry = SdkPitfallCatalog.all.firstOrNull { it.id == selectedPitfallId }
                    ?: SdkPitfallCatalog.all.first()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SdkPitfallCatalog.all.forEach { item ->
                        BenchPillButton(
                            label = item.shortTitle,
                            selected = item.id == entry.id,
                            accent = BenchPalette.amberAccent,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectPitfall(item.id) },
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BenchPalette.cardFill)
                        .border(1.dp, BenchPalette.cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Symptom: ${entry.symptom}",
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.roseAccent,
                    )
                    Text(
                        text = "Why it happens: ${entry.rootCause}",
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.textSecondary,
                    )
                    Text(
                        text = "SDK 6.3.4 Fix: ${entry.exactFix}",
                        style = PicoTheme.typography.bodySmall,
                        color = BenchPalette.emeraldAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = PicoTheme.typography.bodyMedium,
            color = BenchPalette.textPrimary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BenchPillButton(label = "-", selected = false, onClick = onMinus)
            BenchPillButton(label = "+", selected = false, onClick = onPlus)
        }
    }
}

@Composable
private fun BenchPillButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    accent: Color = BenchPalette.cyanAccent,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) accent else BenchPalette.inactiveBtn,
            contentColor = if (selected) Color(0xFF04101C) else BenchPalette.inactiveBtnText,
        ),
    ) {
        Text(
            text = label,
            style = PicoTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}
