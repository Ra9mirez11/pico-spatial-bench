package com.picospatialbench.app.scene

import com.picospatialbench.app.bench.FramePacingSnapshot
import com.picospatialbench.app.bench.FramePacingTracker
import com.picospatialbench.app.bench.SpatialBenchMath
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3

/**
 * Shared singleton telemetry bridge between the native ECS FramePacingSystem and SpatialUI HUD.
 */
object BenchRuntimeMetrics {
    private val tracker = FramePacingTracker(windowSize = 90, warmupFrames = 8)

    fun recordDeltaSeconds(dt: Float) {
        tracker.recordDeltaSeconds(dt)
    }

    fun snapshot(): FramePacingSnapshot = tracker.snapshot()

    fun reset() {
        tracker.reset()
    }
}

/**
 * ECS component storing damped specimen rotation, scale, and distance-Z positioning.
 */
class BenchSpecimenMotionComponent(
    var autoSpin: Boolean = true,
    var spinSpeedDegPerSec: Float = 24f,
    var targetYawDeg: Float = 24f,
    var currentYawDeg: Float = 24f,
    var targetPitchDeg: Float = 10f,
    var currentPitchDeg: Float = 10f,
    var targetScale: Float = 0.30f,
    var currentScale: Float = 0.30f,
    var targetPosZ: Float = -1.25f,
    var currentPosZ: Float = -1.25f,
    var baseY: Float = 1.44f,
) : Component() {
    override fun clone(): Component = BenchSpecimenMotionComponent(
        autoSpin = autoSpin,
        spinSpeedDegPerSec = spinSpeedDegPerSec,
        targetYawDeg = targetYawDeg,
        currentYawDeg = currentYawDeg,
        targetPitchDeg = targetPitchDeg,
        currentPitchDeg = currentPitchDeg,
        targetScale = targetScale,
        currentScale = currentScale,
        targetPosZ = targetPosZ,
        currentPosZ = currentPosZ,
        baseY = baseY,
    )
}

/**
 * Native PICO Spatial SDK ECS System:
 * 1. Measures exact per-frame deltaTime (ms), FPS, worst spike, and 90Hz/60Hz late frames.
 * 2. Smoothly interpolates specimen distance, scale, and rotation at full refresh rate.
 */
class FramePacingSystem : System() {
    override fun update(context: SceneUpdateContext) {
        BenchRuntimeMetrics.recordDeltaSeconds(context.deltaTime)

        val dt = context.deltaTime.coerceIn(0f, 0.05f)
        val query = EntityQueryCondition.hasComponent(BenchSpecimenMotionComponent::class.java)
        val entities = context.scene.queryEntity(query)

        entities.forEach { entity ->
            if (!entity.enabledInHierarchy) return@forEach
            val motion = entity.components[BenchSpecimenMotionComponent::class.java] ?: return@forEach
            val transform = entity.components[TransformComponent::class.java] ?: return@forEach

            if (motion.autoSpin) {
                motion.targetYawDeg = (motion.targetYawDeg + motion.spinSpeedDegPerSec * dt) % 360f
            }
            motion.currentYawDeg = SpatialBenchMath.stepDamped(motion.currentYawDeg, motion.targetYawDeg, dt, 9.0f)
            motion.currentPitchDeg = SpatialBenchMath.stepDamped(motion.currentPitchDeg, motion.targetPitchDeg, dt, 9.0f)
            motion.currentScale = SpatialBenchMath.stepDamped(motion.currentScale, motion.targetScale, dt, 7.5f)
            motion.currentPosZ = SpatialBenchMath.stepDamped(motion.currentPosZ, motion.targetPosZ, dt, 6.5f)

            transform.setPosition(Vector3(0f, motion.baseY, motion.currentPosZ))
            transform.setEulerAngles(EulerAngles(motion.currentPitchDeg, motion.currentYawDeg, 0f))
            transform.setScaleVector(Vector3(motion.currentScale, motion.currentScale, motion.currentScale))
        }
    }
}
