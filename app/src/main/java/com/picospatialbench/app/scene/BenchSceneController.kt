package com.picospatialbench.app.scene

import com.picospatialbench.app.bench.BenchBlendMode
import com.picospatialbench.app.bench.BenchConfig
import com.picospatialbench.app.bench.BenchCullMode
import com.picospatialbench.app.bench.SpatialBenchMath
import com.picospatialbench.app.bench.SpecimenShape
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.ImageBasedLightReceiverComponent
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.ImageBasedLightingGenerationOption
import com.pico.spatial.core.ecs.resource.ImageBasedLightingSampleQuality
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PolygonFillMode
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 3D Scene Controller for PICO Spatial Bench:
 * - Interactive 3D calibration specimen (Sphere, Faceted Gem, Torus, Metric Cube)
 * - Live PBR / Unlit / Wireframe / BlendingMode switching & live HDRI Studio IBL ON/OFF
 * - Real-world 3D metric calibration depth ruler (0.5 m -> 5.0 m) for Shared Space ergonomics
 */
class BenchSceneController {
    private var stageRoot: Entity? = null
    private var specimenRoot: Entity? = null
    private var specimenModelEntity: Entity? = null
    private var shaderBallEntity: Entity? = null
    private var specimenHighlightRing: Entity? = null
    private var rulerRoot: Entity? = null
    private var iblSourceEntity: Entity? = null
    private var keyLightEntity: Entity? = null
    private var rimLightEntity: Entity? = null
    private var fillLightEntity: Entity? = null

    private val specimenMeshes = mutableMapOf<SpecimenShape, MeshResource>()
    private var activeRingMesh: MeshResource? = null
    private var railMesh: MeshResource? = null
    private var tickMajorMesh: MeshResource? = null
    private var tickMinorMesh: MeshResource? = null

    private var studioIblTexture: TextureResource? = null
    private var activeSpecimenMaterial: Material? = null
    private var activeRingMaterial: UnlitMaterial? = null
    private var railMaterial: UnlitMaterial? = null
    private var tickMajorMaterial: UnlitMaterial? = null
    private var tickLimitMaterial: UnlitMaterial? = null

    private var setupJob: Job? = null
    private var latestConfig: BenchConfig = BenchConfig()
    private var lastMaterialKey: String = ""
    private var lastShape: SpecimenShape? = null
    private var lastIblExponent: Float = -1f

    fun attachToScene(parent: Entity, scope: CoroutineScope, initialConfig: BenchConfig) {
        stageRoot = parent
        latestConfig = initialConfig

        ensureStaticResources()
        setupStudioLights(parent)
        buildMetricCalibrationRuler(parent)
        buildInteractiveSpecimen(parent, initialConfig)

        setupJob?.cancel()
        setupJob = scope.launch {
            try {
                val iblTex = withContext(Dispatchers.IO) {
                    runCatching {
                        TextureResource.load(
                            path = "textures/studio_ibl.hdr",
                            loadType = LoadType.FROM_ASSETS,
                            option = ImageBasedLightingGenerationOption().apply {
                                sampleQuality = ImageBasedLightingSampleQuality.NORMAL
                                desiredCubemapFaceSize = 128L
                            },
                        )
                    }.getOrNull()
                }
                studioIblTexture = iblTex?.apply { toGlobal() }
                studioIblTexture?.let { cubemap ->
                    val iblEnt = Entity().apply {
                        setName("bench_studio_ibl_source")
                        components.set(
                            ImageBasedLightComponent(
                                source = ImageBasedLightSource.Single(cubemap),
                                intensityExponent = latestConfig.iblIntensityExponent,
                            ),
                        )
                    }
                    parent.addChild(iblEnt)
                    iblSourceEntity = iblEnt
                    lastIblExponent = latestConfig.iblIntensityExponent
                    applyIblState(latestConfig)
                }

                val loadedShaderBall = runCatching {
                    Entity.loadSuspend("asset://models/studio_shader_ball.glb")
                }.getOrNull()
                if (loadedShaderBall != null) {
                    loadedShaderBall.setName("bench_studio_shader_ball_glb")
                    // Center base-resting GLB (Y in 0..1) around local specimenRoot origin [0, 0, 0]
                    loadedShaderBall.components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(0f, -0.50f, 0f))
                        setScaleVector(Vector3(1.08f, 1.08f, 1.08f))
                    }
                    specimenRoot?.addChild(loadedShaderBall)
                    shaderBallEntity = loadedShaderBall
                    syncActiveSpecimenVisibility(latestConfig)
                    applyIblState(latestConfig)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep bench usable even if optional HDRI asset fails to decode.
            }
        }
    }

    fun applyConfig(config: BenchConfig) {
        latestConfig = config
        rulerRoot?.enabled = config.rulerEnabled

        // Update ECS damped position, scale, and spin targets
        val diameter = config.distancePreset.specimenDiameterMeters * SpatialBenchMath.clampScale(config.userScale)
        specimenRoot?.components?.get(BenchSpecimenMotionComponent::class.java)?.apply {
            autoSpin = config.autoSpin
            targetPosZ = -config.distancePreset.distanceMeters
            targetScale = diameter
            if (!config.autoSpin) {
                targetYawDeg = config.yawDeg
            }
            targetPitchDeg = SpatialBenchMath.clampPitch(config.pitchDeg)
        }

        // Move subtle active depth marker ring on the ruler floor to match specimen Z distance
        specimenHighlightRing?.components?.get(TransformComponent::class.java)?.apply {
            setPosition(Vector3(0f, 1.06f, -config.distancePreset.distanceMeters))
            val ringScale = (diameter * 0.85f).coerceIn(0.18f, 0.95f)
            setScaleVector(Vector3(ringScale, 1f, ringScale))
        }

        // Update specimen mesh & live PBR / Unlit material when changed
        val matKey = buildMaterialKey(config)
        if (matKey != lastMaterialKey || lastShape != config.specimenShape) {
            lastMaterialKey = matKey
            lastShape = config.specimenShape
            if (!config.specimenShape.isGlbAsset) {
                val mesh = specimenMeshes[config.specimenShape]
                if (mesh != null) {
                    val newMat = createSpecimenMaterial(config)
                    specimenModelEntity?.components?.set(ModelComponent(mesh, newMat))
                    activeSpecimenMaterial?.close()
                    activeSpecimenMaterial = newMat
                }
            }
        }

        syncActiveSpecimenVisibility(config)
        applyIblState(config)
    }

    fun applyDirectDragDelta(dxMeters: Float, dyMeters: Float): Pair<Float, Float> {
        val comp = specimenRoot?.components?.get(BenchSpecimenMotionComponent::class.java)
        val nextYaw = (comp?.targetYawDeg ?: latestConfig.yawDeg) + dxMeters * 280f
        val nextPitch = SpatialBenchMath.clampPitch((comp?.targetPitchDeg ?: latestConfig.pitchDeg) - dyMeters * 160f)
        comp?.apply {
            autoSpin = false
            targetYawDeg = nextYaw
            targetPitchDeg = nextPitch
        }
        return nextYaw to nextPitch
    }

    fun applyDirectScaleFactor(scaleFactor: Float): Float {
        if (!scaleFactor.isFinite() || scaleFactor <= 0.1f) return latestConfig.userScale
        val nextUserScale = SpatialBenchMath.clampScale(latestConfig.userScale * scaleFactor)
        latestConfig = latestConfig.copy(userScale = nextUserScale)
        val diameter = latestConfig.distancePreset.specimenDiameterMeters * nextUserScale
        specimenRoot?.components?.get(BenchSpecimenMotionComponent::class.java)?.targetScale = diameter
        return nextUserScale
    }

    fun isSpecimenHit(hitEntity: Entity?): Boolean {
        val rootId = specimenRoot?.id ?: return false
        var current = hitEntity
        while (current != null) {
            if (current.id == rootId) return true
            current = current.getParent()
        }
        return false
    }

    fun close() {
        setupJob?.cancel()
        setupJob = null

        specimenModelEntity?.destroy(false); specimenModelEntity = null
        shaderBallEntity?.destroy(true); shaderBallEntity = null
        specimenRoot?.destroy(false); specimenRoot = null
        specimenHighlightRing?.destroy(false); specimenHighlightRing = null
        rulerRoot?.destroy(true); rulerRoot = null
        iblSourceEntity?.destroy(false); iblSourceEntity = null
        keyLightEntity?.destroy(false); keyLightEntity = null
        rimLightEntity?.destroy(false); rimLightEntity = null
        fillLightEntity?.destroy(false); fillLightEntity = null
        stageRoot = null

        specimenMeshes.values.forEach { it.close() }
        specimenMeshes.clear()
        activeRingMesh?.close(); activeRingMesh = null
        railMesh?.close(); railMesh = null
        tickMajorMesh?.close(); tickMajorMesh = null
        tickLimitMeshClean()

        activeSpecimenMaterial?.close(); activeSpecimenMaterial = null
        activeRingMaterial?.close(); activeRingMaterial = null
        railMaterial?.close(); railMaterial = null
        tickMajorMaterial?.close(); tickMajorMaterial = null
        tickLimitMaterial?.close(); tickLimitMaterial = null
        studioIblTexture?.close(); studioIblTexture = null
    }

    private fun tickLimitMeshClean() {
        tickMinorMesh?.close()
        tickMinorMesh = null
    }

    private fun ensureStaticResources() {
        if (specimenMeshes.isNotEmpty()) return

        specimenMeshes[SpecimenShape.SPHERE] = ProceduralBenchGeometry.createUvSphereMesh(
            radius = 0.48f, name = "bench_sphere",
        ).apply { toGlobal() }
        specimenMeshes[SpecimenShape.GEM] = ProceduralBenchGeometry.createFacetedGemMesh(
            sides = 8, radius = 0.50f, height = 1.00f, name = "bench_gem",
        ).apply { toGlobal() }
        specimenMeshes[SpecimenShape.TORUS] = ProceduralBenchGeometry.createTorusMesh(
            majorRadius = 0.36f, minorRadius = 0.13f, name = "bench_torus",
        ).apply { toGlobal() }
        specimenMeshes[SpecimenShape.CUBE] = ProceduralBenchGeometry.createBoxMesh(
            width = 0.74f, height = 0.74f, depth = 0.74f, name = "bench_cube",
        ).apply { toGlobal() }

        activeRingMesh = ProceduralBenchGeometry.createTorusMesh(
            majorRadius = 0.50f, minorRadius = 0.012f, majorSegments = 64, minorSegments = 8, name = "bench_depth_ring",
        ).apply { toGlobal() }

        railMesh = ProceduralBenchGeometry.createBoxMesh(0.008f, 0.004f, 4.70f, "bench_rail").apply { toGlobal() }
        tickMajorMesh = ProceduralBenchGeometry.createBoxMesh(0.68f, 0.005f, 0.010f, "bench_tick_major").apply { toGlobal() }
        tickMinorMesh = ProceduralBenchGeometry.createBoxMesh(0.36f, 0.004f, 0.007f, "bench_tick_minor").apply { toGlobal() }

        activeRingMaterial = UnlitMaterial.create(BlendingMode.ADD).apply {
            setBaseColor(Color4(0.35f, 0.94f, 1.0f, 1f))
            setDepthWrite(false)
            setApplyToneMapping(false)
            toGlobal()
        }
        railMaterial = UnlitMaterial.create(BlendingMode.ADD).apply {
            setBaseColor(Color4(0.14f, 0.56f, 0.80f, 1f))
            setDepthWrite(false)
            setApplyToneMapping(false)
            toGlobal()
        }
        tickMajorMaterial = UnlitMaterial.create(BlendingMode.ADD).apply {
            setBaseColor(Color4(0.32f, 0.88f, 0.96f, 1f))
            setDepthWrite(false)
            setApplyToneMapping(false)
            toGlobal()
        }
        tickLimitMaterial = UnlitMaterial.create(BlendingMode.ADD).apply {
            setBaseColor(Color4(1.0f, 0.42f, 0.32f, 1f))
            setDepthWrite(false)
            setApplyToneMapping(false)
            toGlobal()
        }
    }

    private fun setupStudioLights(parent: Entity) {
        keyLightEntity = Entity().apply {
            setName("bench_key_light")
            components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(-1.2f, 2.5f, 0.4f))
                setEulerAngles(EulerAngles(-38f, -28f, 0f))
            }
            components.set(DirectionalLightComponent(Color4(1.0f, 0.98f, 0.95f, 1f), 2200f))
            parent.addChild(this)
        }
        rimLightEntity = Entity().apply {
            setName("bench_rim_light")
            components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(1.2f, 2.1f, -2.8f))
                setEulerAngles(EulerAngles(-24f, 145f, 0f))
            }
            components.set(DirectionalLightComponent(Color4(0.38f, 0.84f, 1.0f, 1f), 1500f))
            parent.addChild(this)
        }
        fillLightEntity = Entity().apply {
            setName("bench_fill_point")
            components[TransformComponent::class.java]?.setPosition(Vector3(0.45f, 1.85f, -0.8f))
            components.set(PointLightComponent(Color4(0.70f, 0.90f, 1.0f, 1f), 180f, 3.0f))
            parent.addChild(this)
        }
    }

    private fun buildMetricCalibrationRuler(parent: Entity) {
        val root = Entity().apply { setName("bench_metric_ruler") }
        val rMesh = railMesh
        val rMat = railMaterial
        val majorMesh = tickMajorMesh
        val minorMesh = tickMinorMesh
        val majorMat = tickMajorMaterial
        val limitMat = tickLimitMaterial

        val floorY = 1.05f
        // Two longitudinal rails spanning -0.45m to -5.15m (4.70m span)
        if (rMesh != null && rMat != null) {
            listOf(-0.26f, 0.26f).forEachIndexed { idx, xOffset ->
                root.addChild(
                    ModelEntity(rMesh, rMat).apply {
                        setName("bench_rail_$idx")
                        components[TransformComponent::class.java]?.setPosition(Vector3(xOffset, floorY, -2.80f))
                    },
                )
            }
        }

        // Crossbars every 0.5m from 0.5m out to 5.0m (highlighting 5.0m red near emulator ~5.5m limit)
        if (majorMesh != null && minorMesh != null && majorMat != null && limitMat != null) {
            val marksMeters = listOf(0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f, 4.5f, 5.0f)
            marksMeters.forEach { dist ->
                val isWholeMeter = (dist % 1.0f) < 0.01f
                val isFarLimit = dist >= 4.5f
                val mesh = if (isWholeMeter) majorMesh else minorMesh
                val mat = if (isFarLimit) limitMat else majorMat
                root.addChild(
                    ModelEntity(mesh, mat).apply {
                        setName("bench_tick_${(dist * 10).toInt()}")
                        components[TransformComponent::class.java]?.setPosition(Vector3(0f, floorY, -dist))
                    },
                )
            }
        }

        // Active specimen depth footprint ring on the ruler plane
        val ringMesh = activeRingMesh
        val ringMat = activeRingMaterial
        if (ringMesh != null && ringMat != null) {
            val ringEnt = ModelEntity(ringMesh, ringMat).apply {
                setName("bench_active_depth_ring")
                components[TransformComponent::class.java]?.setPosition(Vector3(0f, floorY + 0.01f, -1.25f))
            }
            root.addChild(ringEnt)
            specimenHighlightRing = ringEnt
        }

        parent.addChild(root)
        rulerRoot = root
    }

    private fun buildInteractiveSpecimen(parent: Entity, config: BenchConfig) {
        val diameter = config.distancePreset.specimenDiameterMeters * config.userScale
        val root = Entity().apply {
            setName("bench_specimen_root")
            components[TransformComponent::class.java]?.apply {
                setPosition(Vector3(0f, 1.44f, -config.distancePreset.distanceMeters))
                setScaleVector(Vector3(diameter, diameter, diameter))
            }
            components.set(
                BenchSpecimenMotionComponent(
                    autoSpin = config.autoSpin,
                    targetYawDeg = config.yawDeg,
                    currentYawDeg = config.yawDeg,
                    targetPitchDeg = config.pitchDeg,
                    currentPitchDeg = config.pitchDeg,
                    targetScale = diameter,
                    currentScale = diameter,
                    targetPosZ = -config.distancePreset.distanceMeters,
                    currentPosZ = -config.distancePreset.distanceMeters,
                ),
            )
            components.set(InteractableComponent())
            components.set(
                CollisionComponent(
                    collisionShape = listOf(ShapeResource.createSphere(0.54f)),
                    physicsMaterial = PhysicsMaterialResource(),
                ),
            )
        }

        val initialMesh = specimenMeshes[config.specimenShape] ?: specimenMeshes[SpecimenShape.GEM] ?: return
        val mat = createSpecimenMaterial(config)
        activeSpecimenMaterial = mat
        lastMaterialKey = buildMaterialKey(config)
        lastShape = config.specimenShape

        val modelEnt = ModelEntity(initialMesh, mat).apply {
            setName("bench_specimen_mesh")
        }
        root.addChild(modelEnt)
        parent.addChild(root)

        specimenRoot = root
        specimenModelEntity = modelEnt
        syncActiveSpecimenVisibility(config)
    }

    private fun syncActiveSpecimenVisibility(config: BenchConfig) {
        val showGlb = config.specimenShape.isGlbAsset && shaderBallEntity != null
        shaderBallEntity?.enabled = showGlb
        specimenModelEntity?.enabled = !showGlb
    }

    private fun applyIblTree(entity: Entity, iblEnt: Entity?, enableIbl: Boolean) {
        if (enableIbl && iblEnt != null) {
            entity.components.set(EnvironmentLightingSettingsComponent(0.0f))
            entity.components.set(ImageBasedLightReceiverComponent(iblEnt))
        } else {
            entity.components.remove(ImageBasedLightReceiverComponent::class.java)
            entity.components.set(EnvironmentLightingSettingsComponent(1.0f))
        }
        entity.getChildren().forEach { child -> applyIblTree(child, iblEnt, enableIbl) }
    }

    private fun applyIblState(config: BenchConfig) {
        val parent = stageRoot
        val cubemap = studioIblTexture

        // Recreate IBL source only when intensityExponent actually changes (avoids Spatial SDK 0->N caching issue)
        if (parent != null && cubemap != null && (iblSourceEntity == null || lastIblExponent != config.iblIntensityExponent)) {
            iblSourceEntity?.destroy(false)
            val freshIbl = Entity().apply {
                setName("bench_studio_ibl_source")
                components.set(
                    ImageBasedLightComponent(
                        source = ImageBasedLightSource.Single(cubemap),
                        intensityExponent = config.iblIntensityExponent,
                    ),
                )
            }
            parent.addChild(freshIbl)
            iblSourceEntity = freshIbl
            lastIblExponent = config.iblIntensityExponent
        }

        val iblEnt = iblSourceEntity
        val enableProceduralIbl = config.localIblEnabled && iblEnt != null && !config.materialPreset.unlit
        specimenModelEntity?.let { applyIblTree(it, iblEnt, enableProceduralIbl) }
        val enableGlbIbl = config.localIblEnabled && iblEnt != null
        shaderBallEntity?.let { applyIblTree(it, iblEnt, enableGlbIbl) }
    }

    private fun createSpecimenMaterial(config: BenchConfig): Material {
        val preset = config.materialPreset
        val blend = when (preset.blending) {
            BenchBlendMode.OPAQUE -> BlendingMode.OPAQUE
            BenchBlendMode.TRANSPARENT -> BlendingMode.TRANSPARENT
            BenchBlendMode.ADD -> BlendingMode.ADD
        }
        val cull = when (config.cullMode) {
            BenchCullMode.BACK -> MaterialCullingMode.BACK
            BenchCullMode.NONE -> MaterialCullingMode.NONE
            BenchCullMode.FRONT -> MaterialCullingMode.FRONT
        }
        val color = Color4.fromSRGBHex(preset.colorHex)
        return if (preset.unlit) {
            UnlitMaterial.create(blend).apply {
                setBaseColor(color)
                if (preset.wireframe) {
                    setPolygonFillMode(PolygonFillMode.LINE)
                }
                setCullingMode(cull)
                setDepthWrite(false)
                setApplyToneMapping(false)
                toGlobal()
            }
        } else {
            PhysicallyBasedMaterial.create(blend).apply {
                setBaseColor(color)
                setMetallic(config.metallic.coerceIn(0f, 1f))
                setRoughness(config.roughness.coerceIn(0.02f, 1f))
                setCullingMode(cull)
                if (blend == BlendingMode.TRANSPARENT) {
                    setOpacity(config.opacity.coerceIn(0.12f, 1f))
                    setDepthWrite(false)
                }
                toGlobal()
            }
        }
    }

    private fun buildMaterialKey(config: BenchConfig): String =
        "${config.materialPreset.name}|${config.cullMode.name}|${(config.metallic * 100).toInt()}|${(config.roughness * 100).toInt()}|${(config.opacity * 100).toInt()}"
}
