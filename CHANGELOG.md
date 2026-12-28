# Changelog

## 1.1.1 (28 December 2026)

### Fixed
- **Camera Upright Rotation in Landscape (`270°` / `90°` Auto Default):** Fixed `SpatialRenderer.resolveCameraRotationDeg` so standard landscape (`ROTATION_90`) defaults to `270°` (-90° CW → upright) and reverse landscape (`ROTATION_270`) defaults to `90°` when `SurfaceTexture` delivers a portrait-oriented rear-camera feed, plus displays the exact applied angle (`Cam:270°`) right on the VR HUD.
- **Launch Center Framing:** Added a one-time 400 ms auto-recenter after startup so `HandBoard VR Hub` and the floating 3D dock spawn centered straight ahead at eye level.

### Simplified
- **English-Only App:** Removed Banglish, Bengali, and Hindi language selectors, phonetic transliteration, and offline translation clutter for a cleaner, simpler English-only experience.

## 1.1.0 (28 December 2026)

Major real-device VR UX upgrade based on live headset testing!

### Fixed
- **Camera Passthrough 90° Rotation & Aspect Ratio:** CameraX `Preview` & `ImageAnalysis` now set `targetRotation`, read `TransformationInfo.rotationDegrees`, rotate analysis bitmaps upright for MediaPipe/OCR, inspect `SurfaceTexture` transform rotation to avoid double-rotation, apply aspect-correct cover cropping, and provide a live **Cam ↻90°** button (`Auto / 0° / 90° / 180° / 270°`) right inside the 3D VR dock & Settings.
- **True Stereoscopic 3D VR Dock & Menus:** Removed the single-screen 2D bottom dock and 2D modal overlays from `VR_STEREO` mode! Every menu (`Hub`, `Spaces`, `VR Settings`, `Air Paint`, `Calculator`, `Clock`, `OCR`) and the floating dock now render stereoscopically inside OpenGL ES 3.0 for **both eyes**.
- **Landscape Head Tracking Remap & Center Framing:** Added `SensorManager.remapCoordinateSystem` for upright landscape VR viewing (`ROTATION_90` / `ROTATION_270` with live `DisplayListener`) and `TYPE_GAME_ROTATION_VECTOR` support so windows frame cleanly right in front of your eyes without drifting off-screen.
- **Immersive Sticky Fullscreen:** Hides the Android status bar, notification icons, and bottom navigation gesture pill during VR sessions.

### Added
- **Hands-Free Gaze-Dwell Progress Ring:** Look at any 3D button in VR for ~1.1 s to fill the glowing cyan progress arc around the reticle and click automatically — zero controller or hand visibility required.
- **Headset Volume Key Controls:** `Volume Up` clicks the hovered VR target; `Volume Down` returns to the Hub menu or exits mini-games.
- **3D Air Paint Mode:** Draw glowing neon strokes directly in mid-air inside your room or virtual Space (`Cyan`, `Coral`, `Emerald`, `Amber`, Undo & Clear).
- **Mixed Reality Immersion Blend:** Smoothly blend your real camera room into any virtual Space (`0% Room` → `50% MR` → `100% VR`).
- **VR Viewer Presets:** Quick profiles for Generic VR Box, Shinecon G10, Cardboard v1, Cardboard v2, and Low Distortion.

## 1.0.0 (28 December 2026)

Initial public open-source release of **HandBoard VR**.

### Highlights
- **Dual Display Engine:** Stereoscopic side-by-side VR (with IPD, Brown-Conrady barrel distortion & RCAS-style sharpening) plus single-screen Handheld Mode for testing without a headset.
- **Gyro-Free Head Tracking + Sensor Fusion:** Real-time perimeter block-matching optical flow for phones without a gyroscope, with seamless `ROTATION_VECTOR` / gyroscope fusion when hardware sensors exist.
- **Bare-Hand Tracking & Gesture Engine:** On-device MediaPipe Hand Landmarker with hysteresis pinch detection, edge-clip/ghost-hand rejection, fist katana grip, open-palm quick menu, and smooth pointer filtering.
- **Spatial Window Manager:** Rounded dark-glass 3D windows with slab thickness, shadows, curved anti-glare view, depth positioning (0.7 m – 30 m), world-locked vs head-follow anchoring, and auto surface recovery on resume.
- **Built-in Spatial Apps:** Web Browser (with YouTube quick launch), Cinema Player (auto-detects 2D / 360° / SBS 3D / OU 3D), Notes, Scientific Calculator, Photo Gallery Frame, Clock & Pomodoro Timer, Teleprompter, and Smart OCR Reader (ML Kit + offline EN→BN/HI/ES translation + TTS).
- **Floating Air Keyboard:** Raised keycap animations, key preview banner, haptic vibration, synthesized click audio, Voice Typing, and offline Romanized Bangla & Hindi phonetic typing.
- **BladeFlow Mini-Game:** Serene riverside sunrise block-cutting game with energy katana trail, split-half physics, combos, beginner tutorial, exposure-locked transitions, and procedural ambient nature audio (stream, breeze, birdsong).
- **7 Virtual Environments (Spaces):** Passthrough Room, Starry Observatory, Sunrise Lake, Snowy Pines, Sunset Dunes, Dark Cinema Hall, and Minimal Focus Studio.
- **External Input & Power Management:** Bluetooth/USB mouse, keyboard, and gamepad support with automatic hand-tracking pause to save battery; Thermal Guardian with steady-resolution adaptive throttling.
- **Multilingual UI & Onboarding:** English, Banglish, and বাংলা (Bangla) menus, guided Auto-Align Lens Setup wizard, interactive tutorial, 9:16/16:9 session recording helper, and 1-tap Markdown Device Diagnostics report.
- **CI/CD Automation:** GitHub Actions tests and builds `arm64-v8a`, `armeabi-v7a`, and `universal` APKs with SHA-256 checksums and publishes them automatically to GitHub Releases.
