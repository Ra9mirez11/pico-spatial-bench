# PICO Spatial SDK 6.3.4 & Emulator Field Troubleshooting Guide

Every issue below was reproduced and verified directly on **PICO Spatial SDK `6.3.4`**, **PICO Emulator `6.3.1`**, and **`@picoxr/pico-cli@1.0.0`**. Each fix is also interactively testable inside the **PICO Spatial Bench** app (`Fix Guide` tab).

---

## 1. Black, Flat, or Muddy Metallic/Glass Meshes in `StageStyle.Mixed`

- **Symptom:** Metallic PBR materials (`metallic > 0.7`) or translucent glass look nearly black or dull gray in `StageStyle.Mixed`, even when directional lights are added.
- **Why it happens:** `StageStyle.Mixed` disables default skybox environment lighting so virtual meshes don't clash with camera passthrough. Without an image-based light (IBL) reflection probe, metallic surfaces have nothing to reflect.
- **Exact Fix (SDK 6.3.4):**
  ```kotlin
  // 1. Load a 32-bit Radiance .hdr cubemap off the main thread
  val iblTex = withContext(Dispatchers.IO) {
      TextureResource.load(
          path = "textures/studio_ibl.hdr",
          loadType = LoadType.FROM_ASSETS,
          option = ImageBasedLightingGenerationOption().apply {
              sampleQuality = ImageBasedLightingSampleQuality.NORMAL
              desiredCubemapFaceSize = 128L
          },
      )
  }.apply { toGlobal() }

  // 2. Mount a local IBL source entity
  val iblEntity = Entity().apply {
      components.set(ImageBasedLightComponent(ImageBasedLightSource.Single(iblTex), intensityExponent = 8.5f))
  }
  stageRoot.addChild(iblEntity)

  // 3. Bind recursively on every metallic/glass ModelEntity (crucial for loaded GLBs!)
  fun bindLocalIblTree(entity: Entity, ibl: Entity) {
      entity.components.set(EnvironmentLightingSettingsComponent(0.0f))
      entity.components.set(ImageBasedLightReceiverComponent(ibl))
      entity.getChildren().forEach { bindLocalIblTree(it, ibl) }
  }
  ```

---

## 2. 3D Gestures (`Tap`, `Drag`, `Pinch-Scale`) Never Fire

- **Symptom:** Pinching or dragging a 3D mesh does nothing, or `detectSpatialDragGesture` stops `detectSpatialTapGesture` from firing.
- **Why it happens:**
  1. Target `Entity` is missing `InteractableComponent()` and/or `CollisionComponent(collisionShape = listOf(ShapeResource.createSphere(...)))`.
  2. Calling multiple `detectSpatial*Gesture` suspend functions inside the **same** `Modifier.pointerInput` block fails because each detector suspends indefinitely and blocks the next one.
  3. On desktop emulator webcam hand tracking, another app (Zoom, Teams, OBS, Discord video) holds an exclusive camera lock.
- **Exact Fix (SDK 6.3.4):**
  Chain **separate** `Modifier.pointerInput` blocks on `SpatialView`:
  ```kotlin
  SpatialView(
      modifier = Modifier
          .pointerInput(context) {
              detectSpatialTapGesture(context = context, targetedToEntity = ...) { event -> /* tap */ }
          }
          .pointerInput(context) {
              detectSpatialDragGesture(
                  context = context,
                  targetedToEntity = ...,
                  onDragStart = { _, _ -> },
                  onDragEnd = { _ -> },
              ) { dragValue -> /* drag */ }
          }
          .pointerInput(context) {
              detectSpatialScaleGesture(context = context, targetedToEntity = ...) { scaleValue -> /* pinch */ }
          },
      ...
  )
  ```

---

## 3. 360° Panorama Sphere Invisible from Inside or Clipped Past ~5.5 m

- **Symptom:** A 360° skybox sphere renders invisibly when the user stands inside it, or distant meshes suddenly disappear in the PICO Emulator.
- **Why it happens:** Default `MaterialCullingMode.BACK` culls back-facing triangles (the entire interior of an outward-normal sphere), and the PICO Emulator far clip plane sits near **~5.5 meters**.
- **Exact Fix (SDK 6.3.4):**
  - Use `setCullingMode(MaterialCullingMode.NONE)` or `MaterialCullingMode.FRONT` for inward-facing spheres.
  - Keep panorama sphere radius and far geometry `<= 5.0 m` (verify live with PICO Spatial Bench's **4.80 m** preset and red 4.5 m – 5.0 m ruler marks).

---

## 4. Micro-Stutter / `FrmLate` Spikes Even When Average FPS Reads 90

- **Symptom:** Average FPS looks healthy, yet animations hitch or feel jittery.
- **Why it happens:** Driving per-frame 3D transforms through Jetpack Compose `mutableStateOf` forces recomposition and GC allocations every frame. Creating new `MeshResource` / `Material` instances inside `update = { ... }` leaks GPU memory.
- **Exact Fix (SDK 6.3.4):**
  - Register a native ECS `System` (`registerSystem<MyMotionSystem>()`) and mutate `TransformComponent` directly inside `update(context: SceneUpdateContext)`.
  - Call `.toGlobal()` on shared `MeshResource`, `TextureResource`, and `Material` instances and close them in `DisposableEffect.onDispose`.
  - Throttle telemetry/HUD UI state reads to ~4 Hz (`delay(250L)`).
  - Use `entity.enabledInHierarchy` instead of deprecated `entity.enabled` inside ECS queries.

---

## 5. SpatialUI `backgroundMaterial` & `SpatialView` Compile Errors

- **Symptom:** `Modifier.backgroundMaterial(Material.Regular)` fails with `Argument type mismatch: Boolean expected`, or `SpatialView` lambda fails to infer `attachments`.
- **Exact Fix (SDK 6.3.4):**
  - Pass named parameters: `Modifier.backgroundMaterial(enable = true, style = Material.Regular)`.
  - Use `initial = { content, attachments -> content.addEntity(root); attachments.entity("panel_id") }` and `update = { _, _ -> ... }`.

---

## 6. `NoClassDefFoundError` in Local JVM Unit Tests

- **Symptom:** Running `.\gradlew.bat testDebugUnitTest` crashes when testing classes that instantiate Spatial SDK `Component` or `Vector3`.
- **Why it happens:** Spatial SDK ECS classes reference native Android/JNI hooks absent from the host JVM.
- **Exact Fix:** Isolate testable math, physics, frame-pacing, and code-generation logic into pure-Kotlin objects/classes using primitive types (`Float`, `Triple`, `Pair`), and keep ECS wrapper classes thin.

---

## 7. Common `@picoxr/pico-cli@1.0.0` Command Pitfalls

- **Install APK:** Pass the APK path positionally (there is no `--apk` flag):
  ```powershell
  pico-cli app install app\build\outputs\apk\debug\app-debug.apk --replace --device emulator-5554
  ```
- **Click SpatialUI button in automated tests:** Use `--text` + `--action click`:
  ```powershell
  pico-cli interact act --package com.picospatialbench.app --text "Torus" --action click --device emulator-5554 --format json
  ```
- **Start / Stop emulator:** `--watch` cannot be combined with `--format json`; `emulator stop` does not accept `--device`:
  ```powershell
  pico-cli emulator start --avd <avd-name> --watch --watch-interval 10
  pico-cli emulator stop --format json
  ```
