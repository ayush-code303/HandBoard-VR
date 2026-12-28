<p align="center">
  <img src="docs/images/banner.jpg" alt="HandBoard VR — Open-Source Spatial Mobile VR" width="100%">
</p>

<p align="center">
  <a href="https://github.com/ayush-code303/HandBoard-VR/releases/latest"><b>⬇ Download Latest APK</b></a> ·
  <a href="#-installation">Install</a> ·
  <a href="#-features">Features</a> ·
  <a href="#-gesture-controls">Controls</a> ·
  <a href="#-build-from-source">Build</a> ·
  <a href="https://github.com/ayush-code303/HandBoard-VR/issues/new?template=device-report.yml">Report Device</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android%208.0%2B-38BDF8?style=flat-square&logo=android" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/License-MIT-34D399?style=flat-square" alt="MIT License">
  <img src="https://img.shields.io/badge/OpenGL-ES%203.0-818CF8?style=flat-square" alt="OpenGL ES 3.0">
  <img src="https://img.shields.io/badge/Hand%20Tracking-MediaPipe%20On--Device-FBBF24?style=flat-square" alt="MediaPipe">
  <img src="https://img.shields.io/github/v/release/ayush-code303/HandBoard-VR?style=flat-square&color=38BDF8&label=Release" alt="Latest Release">
</p>

**HandBoard VR** is a free, open-source spatial VR & mixed-reality platform that turns any ordinary Android phone into a bare-hand-controlled headset. Float browser windows, watch 360°/3D cinema, type in the air, draw in 3D with Air Paint, scan text live with on-device OCR, and play **BladeFlow** — **with zero controllers and even without a gyroscope**.

<p align="center">
  <img src="docs/images/spatial-menu.jpg" alt="HandBoard VR floating spatial windows and Air Keyboard in mixed reality" width="92%">
</p>

---

## ✨ Features

- **Bare-Hand Tracking (On-Device)** — Powered by Google MediaPipe Hand Landmarker running locally on your back camera. Includes hysteresis pinch detection and an **edge-clip ghost-hand rejection filter** so half-visible hands never trigger accidental clicks.
- **Gyro-Free Head Tracking + Sensor Fusion** — Works on budget phones with **no gyroscope** using perimeter block-matching optical flow (so hand movement in the center never drags your view). Automatically fuses with `GAME_ROTATION_VECTOR` / gyroscope remapped for upright landscape VR.
- **Dual Display Modes** — Full stereoscopic VR (IPD offset, Brown-Conrady barrel distortion, RCAS-style image sharpening) **plus** single-screen **Handheld Mode** for testing without a headset.
- **Floating 3D Spatial Windows & Stereoscopic Dock** — Dark-glass panels with slab thickness, drop shadows, curved anti-glare view, depth positioning (**0.7 m – 30 m**), and **World-Locked vs. Head-Follow** pinning. All VR menus and the floating dock render in **both eyes**.
- **8 Built-in Spatial Apps:**
  - 🌐 **Spatial Browser** — Full WebView with YouTube quick launch, URL bar, and desktop view
  - 🎬 **Cinema Player** — Local videos & streams with **auto 2D / 360° Equirectangular / SBS 3D / OU 3D** layout detection
  - 📝 **Notes** — Persistent auto-saving notes with voice input
  - 🧮 **Scientific Calculator** — Full recursive-descent evaluator (`+ - * / ^ %`, `sqrt`, `sin`, `cos`, `tan`, `π`)
  - 🖼 **Photo Frame** — Load local gallery photos into floating glass frames
  - ⏰ **Clock & Pomodoro** — Ambient floating clock and focus timer
  - 📜 **Teleprompter** — Auto-scrolling script reader with font scaling and mirror mode
  - 👁 **Smart OCR Reader** — On-device Google **ML Kit** English text recognition, TTS read-aloud, and send-to-Notes
- **Floating Air Keyboard** — Raised keycap animation, oversized key preview, haptic vibration, synthesized mechanical click audio, symbols mode, and Voice Typing.
- **🎨 3D Air Paint** — Draw glowing neon ribbons right in mid-air inside your room or virtual Space (`Cyan`, `Coral`, `Emerald`, `Amber`, Undo & Clear).
- **⚔ BladeFlow Mini-Game** — Slice glowing directional cubes with a cyan energy katana beside a golden sunrise river. Features split-half physics, combos, beginner tutorial, **exposure-locked transitions**, and **100% procedural ambient nature audio**.
- **7 Virtual Environments + Mixed Reality Blend** — Switch or smoothly blend (`0% / 50% / 100%`) between Passthrough Room, Starry Observatory, Sunrise Lake, Snowy Pines, Sunset Dunes, Dark Cinema Hall, and Minimal Focus Studio.
- **External Mouse, Keyboard & Gamepad** — Full Bluetooth/USB support with automatic hand-tracking pause to save battery and reduce heat.
- **Thermal & Battery Guardian** — Monitors device temperature and OS thermal state, smoothly lowering background sensor rate instead of jumping viewport resolution, plus idle-head power saving.
- **9:16 Vertical & 16:9 Recording** — Save session clips in upright social format or widescreen MP4 (`Movies/HandBoardVR`).
- **Simple English UI & Diagnostics** — Clean English-only interface with Auto-Align Lens Calibration, VR viewer presets, interactive tutorial, and 1-tap Markdown **Device Diagnostics** export.

---

## ⚔ BladeFlow

<p align="center">
  <img src="docs/images/bladeflow.jpg" alt="BladeFlow riverside sunrise VR block-cutting game" width="92%">
</p>

Grip your hand into a fist or pinch to wield the glowing energy blade. Step through the wooden portal gate into a serene sunrise river scene with calm procedural water, breeze, and birdsong — no harsh music loops or copyrighted tracks.

---

## 🌌 Virtual Spaces

<p align="center">
  <img src="docs/images/spaces-gallery.jpg" alt="HandBoard VR virtual 360 environments gallery" width="92%">
</p>

Swap your physical room for **Starry Observatory**, **Sunrise Lake**, **Snowy Pines**, **Sunset Dunes**, **Dark Cinema Hall**, or **Minimal Focus Studio** with a single tap — all rendered procedurally with lightweight GLES 3.0 shaders for fast performance and small APK size.

---

## 🖐 Gesture Controls

<p align="center">
  <img src="docs/images/gestures.jpg" alt="Bare-hand VR gesture controls guide" width="92%">
</p>

| Action | Hands-Free / Gaze | Hand Gesture | Headset / External |
| :--- | :--- | :--- | :--- |
| **Aim** | Turn your head | Look at target | Mouse / Left Analog Stick |
| **Click / Select** | Hold gaze on any 3D button (`1.1 s` progress ring) | Touch thumb & index together | Screen Tap / `Vol+` / `A` / `Enter` |
| **Home / Back Menu** | Select `Menu` on 3D VR dock | Hold open palm briefly | `Vol-` / `B` / `Esc` |
| **Scroll / Depth** | Select dock controls | Hold pinch & move hand in/out | Mouse Wheel / Right Stick |
| **Rotate Camera 90°** | Select `Cam ↻90°` on 3D VR dock | Pinch `Cam ↻90°` | Settings → Camera Rotation |
| **Air Paint Draw** | Toggle `Start Draw` & move head | Pinch in mid-air | Tap screen to start/pause |
| **Slice in BladeFlow** | Move reticle across blocks | Hold fist or swing hand | Move pointer & swipe |

> **Tip:** Inside **VR Stereo Mode**, all menus and the floating dock render stereoscopically in **both eyes** — no single-screen 2D overlays blocking your headset view! If your phone's camera starts rotated, tap or gaze-dwell `Cam ↻90°` on the floating 3D dock to cycle `Auto / 0° / 90° / 180° / 270°`.

---

## 📥 Installation

Automated GitHub Actions builds publish fresh APKs directly to the [Releases page](https://github.com/ayush-code303/HandBoard-VR/releases/latest) on every version release.

| APK File | Recommended For |
| :--- | :--- |
| `HandBoardVR-arm64.apk` | Most modern 64-bit Android phones (`arm64-v8a`) |
| `HandBoardVR-32bit.apk` | Older 32-bit Android phones (`armeabi-v7a`) |
| `HandBoardVR-universal.apk` | Combined installer supporting both ABIs |
| `SHA256SUMS.txt` | Checksum verification file |

### Requirements
- Android 8.0 (API 26) or newer — Android 10+ recommended for OS thermal status monitoring
- Working back camera (optional for touch/gyro testing)
- Any cardboard/mobile VR viewer that leaves the back camera uncovered (or use **Handheld Mode** without a headset)

### Steps
1. Download the right APK from [Latest Release](https://github.com/ayush-code303/HandBoard-VR/releases/latest).
2. Tap the downloaded APK and allow **Install unknown apps** for your browser if prompted.
3. Open **HandBoard VR**, grant Camera permission, and run **Lens Setup** if using a VR headset.

---

## 🏗 Architecture

```
HandBoard-VR/
├── .github/workflows/build-release.yml   # CI: tests, ABI splits, SHA-256 & auto Release
├── docs/images/                          # Original README showcase visuals
└── app/src/main/java/com/handboardvr/app/
    ├── core/          # Prefs, Math3D ray/distortion math, ThermalGuardian
    ├── tracking/      # OpticalHeadTracker, HandGestureEngine, HandTrackerManager, CameraPipeline
    ├── gl/            # ShaderProgram, SpatialRenderer (GLES 3.0 stereo + spaces + BladeFlow)
    ├── spatial/       # SpatialWindow & SpatialWindowManager (world-lock, depth, recovery)
    ├── apps/          # CalculatorEvaluator, SmartOcrReader, CinemaLayoutDetector
    ├── keyboard/      # AirKeyboardView (English + symbols + voice typing)
    ├── game/          # BladeFlowEngine & AirPaintEngine
    ├── audio/         # SpatialAudioEngine (procedural nature & FX synth)
    ├── recording/     # ScreenRecorder (9:16 & 16:9 session capture)
    ├── input/         # ExternalInputManager (mouse, keyboard, gamepad)
    ├── net/           # DesktopStreamClient (modular future companion interface)
    ├── diagnostics/   # DeviceDiagnostics Markdown exporter
    ├── i18n/          # Clean English UI strings
    └── ui/            # Launcher, Spatial, Calibration, Tutorial, Settings & Diagnostics Activities
```

---

## 🔧 Build from Source

```bash
git clone https://github.com/ayush-code303/HandBoard-VR.git
cd HandBoard-VR

# Run unit tests
./gradlew testDebugUnitTest

# Build arm64-v8a, armeabi-v7a, and universal release APKs
./gradlew assembleRelease
```

Gradle automatically downloads Google's official Apache 2.0 `hand_landmarker.task` model into `app/src/main/assets/` during `preBuild`. Even if built completely offline without the model, the app degrades gracefully to gaze, touch, mouse, keyboard, and gamepad input.

### Automated Release Signing (Optional)
GitHub Actions automatically signs release APKs with a debug keystore if no secrets are configured. To sign with your own release keystore, add these repository secrets:
- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

---

## 🔒 Privacy

- **Camera frames, hand tracking, head tracking, and OCR run strictly on-device.**
- Network access is used only when you explicitly browse websites/YouTube in the Spatial Browser or invoke system voice typing.
- Google ML Kit Text Recognition operates locally on-device; see [ML Kit Terms](https://developers.google.com/ml-kit/terms) for Google's standard usage telemetry notice.

---

## 🤝 Contributing

Contributions, bug reports, and phone compatibility logs are welcome!
- Run **Device Diagnostics → Copy Markdown Report** inside the app and submit a [Device Report](https://github.com/ayush-code303/HandBoard-VR/issues/new?template=device-report.yml).
- Pull requests are automatically tested and compiled by GitHub Actions.

---

## 📄 License

Released under the [MIT License](LICENSE). See [CREDITS.md](CREDITS.md) for open-source library attributions.

HandBoard VR is an independent open-source project and is not affiliated with Google or Meta.
