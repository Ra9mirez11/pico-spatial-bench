# PICO Spatial Bench

**Open-source spatial calibration, hand-gesture, PBR/IBL lighting, and ECS frame-pacing workbench for PICO OS 6 (Kotlin Spatial SDK `6.3.4`).**

Built to help PICO Spatial SDK developers diagnose the most common real-world mixed-reality challenges directly inside the **PICO Emulator (`6.3.1+`)** or on PICO hardware — without slow edit-compile-reinstall loops.

## Live Emulator Previews (PICO Emulator 6.3.1 — 1920x1080 Spatial Captures)

| 2K PBR Lookdev Shader Ball GLB + Recursive Mixed-Stage IBL | Calibration Ruler + Procedural Chrome PBR | Frame-Pacing Telemetry & Kotlin SDK 6.3.4 Export |
|---|---|---|
| ![2K PBR Lookdev Shader Ball](docs/screenshots/bench_03_lookdev_shader_ball.png) | ![Calibration Ruler & Chrome PBR](docs/screenshots/bench_01_calibration_ibl.png) | ![Frame Pacing & Kotlin Export](docs/screenshots/bench_02_pacing_snippet.png) |

## Developer Problems Solved

1. **Shared Space Scale, Viewing Distance & Emulator ~5.5 m Depth Limit:**
   - Renders a live 3D metric calibration depth ruler from **0.5 m to 5.0 m** in `StageStyle.Mixed` (red markers at 4.5 m – 5.0 m highlight proximity to the emulator's ~5.5 m boundary).
   - One-tap ergonomics presets (**Table 0.65 m**, **Cockpit 1.25 m**, **Wall 2.20 m**, **Limit 4.80 m**) with real-time physical diameter (cm) and angular field-of-view (°) readouts.

2. **Hand Tracking & Spatial Gesture Verification (`Tap` / `Drag` / `Pinch-Scale`):**
   - Wires three independent chained `Modifier.pointerInput` pipelines (`detectSpatialTapGesture`, `detectSpatialDragGesture`, `detectSpatialScaleGesture`) onto the 3D specimen.
   - Displays live event counters, exact 3D drag displacement in centimeters (`LocalPhysicalLengthConverter`), and pinch scale percentage — ideal for verifying emulator webcam hand tracking in seconds.

3. **Dark Metallic / Flat PBR Meshes & Invisible Inside-Out Meshes in `StageStyle.Mixed`:**
   - Includes a studio-grade multi-material **2K PBR Lookdev Shader Ball** (`assets/models/studio_shader_ball.glb` — matte ceramic cutaway shell, dark titanium collar, brushed copper core, cyan calibration ring) loaded via `Entity.loadSuspend("asset://models/studio_shader_ball.glb")` with live recursive `ImageBasedLightReceiverComponent` tree binding (`IBL: ON / OFF`).
   - Also cycle **Backface Culling (`Cull: BACK / NONE / FRONT`)** live across 4 procedural geometries (`Sphere`, `Gem`, `Torus`, `Cube`) and 5 material presets (`Metal`, `Glass`, `Holo`, `Wire`, `Matte`) with live metallic, roughness, and IBL steppers.

4. **Spotting Micro-Stutter Hidden Behind a 90 FPS Average:**
   - Registers a native ECS `FramePacingSystem` (`registerSystem<FramePacingSystem>()`) with cold-launch warmup filtering that tracks rolling FPS, average `dt` (ms), worst steady-state spike (`max ms`), and late-frame counts (`> 11.6 ms` for 90 Hz, `> 17.2 ms` for 60 Hz).

5. **Interactive In-App `Fix Guide` + Instant Kotlin SDK `6.3.4` Code Generator:**
   - Built-in **Fix Guide** tab explains symptom -> root cause -> exact SDK `6.3.4` fix for the top 5 spatial pitfalls directly inside the headset/emulator, backed by the full [PICO Spatial SDK 6.3.4 Troubleshooting Guide](docs/TROUBLESHOOTING.md).
   - Generates copy-ready Kotlin code matching your currently tuned material, culling mode, and Mixed-Stage IBL setup — copying to clipboard and printing to `adb logcat -s PicoSpatialBench` for AI coding agents.

## Architecture (`app/src/main/java/com/picospatialbench/app/`)
- `bench/BenchModels.kt` — Presets, pure-Kotlin `FramePacingTracker`, `SpatialBenchMath`, and `KotlinSnippetGenerator`.
- `scene/ProceduralBenchGeometry.kt` — Procedural `MeshResource` builders (faceted gem, torus, UV sphere, metric cube/ruler bars).
- `scene/FramePacingSystem.kt` — Custom PICO Spatial SDK ECS `System` & `BenchSpecimenMotionComponent`.
- `scene/BenchSceneController.kt` — Mixed-stage lighting, local HDRI IBL cubemap loader, 3D metric ruler, and interactive specimen controller.
- `content/HomeStage.kt` — Multi-window SpatialUI (`PicoTheme`, zero Material/Material3) workbench panels and chained 3D gesture harness.

## Build, Test & Run

### Prerequisites
- Android Studio / JDK 21, Android SDK Platform 35
- `@picoxr/pico-cli` (`1.0.0+`) and PICO Emulator (`6.3.1+`)

### Run Unit Tests & Build Debug APK
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

### Install & Launch on PICO Emulator
```powershell
pico-cli emulator start --avd <your-avd>
pico-cli app install app\build\outputs\apk\debug\app-debug.apk --replace
pico-cli app launch com.picospatialbench.app
```

### Capture Exported Kotlin Snippets from Logcat
```powershell
adb logcat -s PicoSpatialBench
```

## License
Released under the [MIT License](LICENSE).
