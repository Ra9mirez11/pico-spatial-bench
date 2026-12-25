package com.picospatialbench.app

import com.picospatialbench.app.bench.BenchConfig
import com.picospatialbench.app.bench.BenchCullMode
import com.picospatialbench.app.bench.DistancePreset
import com.picospatialbench.app.bench.FramePacingTracker
import com.picospatialbench.app.bench.KotlinSnippetGenerator
import com.picospatialbench.app.bench.MaterialPreset
import com.picospatialbench.app.bench.SdkPitfallCatalog
import com.picospatialbench.app.bench.SpatialBenchMath
import com.picospatialbench.app.bench.SpecimenShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchDiagnosticsTest {

    @Test
    fun framePacingTracker_computesRollingFpsAndLateFrameSpikes() {
        val tracker = FramePacingTracker(windowSize = 10)
        repeat(9) { tracker.recordDeltaSeconds(1f / 90f) } // ~11.11ms (healthy 90Hz)
        tracker.recordDeltaSeconds(0.025f) // 25.0ms stutter spike (>11.6ms and >17.2ms)

        val snap = tracker.snapshot()
        assertEquals(10L, snap.totalFrames)
        assertEquals(1, snap.late90HzCount)
        assertEquals(1, snap.late60HzCount)
        assertEquals(25.0f, snap.maxSpikeMs, 0.1f)
        assertTrue("Rolling FPS should reflect the spike (~80 FPS)", snap.fps in 75f..85f)
    }

    @Test
    fun framePacingTracker_resetClearsAllCounters() {
        val tracker = FramePacingTracker(windowSize = 16)
        tracker.recordDeltaSeconds(0.030f)
        tracker.reset()

        val snap = tracker.snapshot()
        assertEquals(0L, snap.totalFrames)
        assertEquals(0, snap.late90HzCount)
        assertEquals(0f, snap.maxSpikeMs, 0.001f)
    }

    @Test
    fun spatialBenchMath_clampsScaleAndPitchSafely() {
        assertEquals(SpatialBenchMath.MIN_SCALE, SpatialBenchMath.clampScale(0.1f), 0.001f)
        assertEquals(SpatialBenchMath.MAX_SCALE, SpatialBenchMath.clampScale(4.0f), 0.001f)
        assertEquals(SpatialBenchMath.MIN_PITCH_DEG, SpatialBenchMath.clampPitch(-90f), 0.001f)
        assertEquals(SpatialBenchMath.MAX_PITCH_DEG, SpatialBenchMath.clampPitch(90f), 0.001f)
    }

    @Test
    fun angularSizeDegrees_matchesExpectedFieldOfViewGeometry() {
        // 1.0 m object at 1.0 m distance -> 2 * atan(0.5) ~= 53.13 degrees
        val deg = SpatialBenchMath.angularSizeDegrees(diameterMeters = 1.0f, distanceMeters = 1.0f)
        assertEquals(53.13f, deg, 0.15f)
    }

    @Test
    fun kotlinSnippetGenerator_includesLocalIblSetupForMixedStagePbr() {
        val snippet = KotlinSnippetGenerator.generate(
            BenchConfig(
                distancePreset = DistancePreset.COCKPIT,
                specimenShape = SpecimenShape.GEM,
                materialPreset = MaterialPreset.CHROME,
                localIblEnabled = true,
                iblIntensityExponent = 9.0f,
            ),
        )
        assertTrue(snippet.contains("PhysicallyBasedMaterial.create(BlendingMode.OPAQUE)"))
        assertTrue(snippet.contains("ImageBasedLightComponent"))
        assertTrue(snippet.contains("EnvironmentLightingSettingsComponent(0.0f)"))
        assertTrue(snippet.contains("ImageBasedLightReceiverComponent"))
    }

    @Test
    fun kotlinSnippetGenerator_generatesWireframeUnlitSnippetWhenSelected() {
        val snippet = KotlinSnippetGenerator.generate(
            BenchConfig(
                specimenShape = SpecimenShape.TORUS,
                materialPreset = MaterialPreset.WIREFRAME,
                cullMode = BenchCullMode.FRONT,
                localIblEnabled = false,
            ),
        )
        assertTrue(snippet.contains("UnlitMaterial.create(BlendingMode.ADD)"))
        assertTrue(snippet.contains("PolygonFillMode.LINE"))
        assertTrue(snippet.contains("MaterialCullingMode.FRONT"))
    }

    @Test
    fun kotlinSnippetGenerator_emitsRecursiveGlbIblHelperForShaderBall() {
        val snippet = KotlinSnippetGenerator.generate(
            BenchConfig(
                specimenShape = SpecimenShape.SHADER_BALL,
                localIblEnabled = true,
                iblIntensityExponent = 8.5f,
            ),
        )
        assertTrue(snippet.contains("Entity.loadSuspend(\"asset://models/studio_shader_ball.glb\")"))
        assertTrue(snippet.contains("e.getChildren().forEach { bindIblTree(it, ibl) }"))
        assertTrue(snippet.contains("ImageBasedLightReceiverComponent(ibl)"))
    }

    @Test
    fun specimenShape_distinguishesGlbAssetFromProceduralMeshes() {
        assertTrue(SpecimenShape.SHADER_BALL.isGlbAsset)
        assertFalse(SpecimenShape.SPHERE.isGlbAsset)
        assertFalse(SpecimenShape.GEM.isGlbAsset)
    }

    @Test
    fun framePacingTracker_skipsColdStartupWarmupFrames() {
        val tracker = FramePacingTracker(windowSize = 10, warmupFrames = 3)
        repeat(3) { tracker.recordDeltaSeconds(0.450f) } // Cold launch spikes ignored
        repeat(4) { tracker.recordDeltaSeconds(1f / 90f) }

        val snap = tracker.snapshot()
        assertEquals(4L, snap.totalFrames)
        assertEquals(0, snap.late90HzCount)
        assertTrue("Steady-state spike should exclude warmup", snap.maxSpikeMs < 12f)
    }

    @Test
    fun sdkPitfallCatalog_containsAllCoreDiagnosticEntries() {
        assertTrue(SdkPitfallCatalog.all.size >= 5)
        assertTrue(SdkPitfallCatalog.all.all { it.symptom.isNotBlank() && it.rootCause.isNotBlank() && it.exactFix.isNotBlank() })
    }
}
