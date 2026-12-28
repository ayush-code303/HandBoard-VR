# Changelog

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
