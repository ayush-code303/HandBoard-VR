package com.handboardvr.app.core

import android.content.Context
import android.content.SharedPreferences

enum class DisplayMode { VR_STEREO, HANDHELD_MONO }
enum class TrackingMode { AUTO, OPTICAL_FLOW, GYROSCOPE, TOUCH_ONLY }
enum class AppLanguage { ENGLISH, BANGLISH, BANGLA }
enum class SpaceEnvironment(val displayName: String) {
    PASSTHROUGH("Passthrough Room"),
    STARRY_OBSERVATORY("Starry Observatory"),
    SUNRISE_LAKE("Sunrise Lake"),
    SNOWY_PINES("Snowy Pines"),
    SUNSET_DUNES("Sunset Dunes"),
    DARK_CINEMA("Dark Cinema Hall"),
    FOCUS_STUDIO("Minimal Focus Studio")
}

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences("handboard_vr_prefs", Context.MODE_PRIVATE)

    var displayMode: DisplayMode
        get() = DisplayMode.entries.getOrElse(sp.getInt("display_mode", 0)) { DisplayMode.VR_STEREO }
        set(value) = sp.edit().putInt("display_mode", value.ordinal).apply()

    var trackingMode: TrackingMode
        get() = TrackingMode.entries.getOrElse(sp.getInt("tracking_mode", 0)) { TrackingMode.AUTO }
        set(value) = sp.edit().putInt("tracking_mode", value.ordinal).apply()

    var language: AppLanguage
        get() = AppLanguage.entries.getOrElse(sp.getInt("language", 0)) { AppLanguage.ENGLISH }
        set(value) = sp.edit().putInt("language", value.ordinal).apply()

    var spaceEnvironment: SpaceEnvironment
        get() = SpaceEnvironment.entries.getOrElse(sp.getInt("space_env", 0)) { SpaceEnvironment.PASSTHROUGH }
        set(value) = sp.edit().putInt("space_env", value.ordinal).apply()

    // Optical lens calibration
    var ipdOffset: Float
        get() = sp.getFloat("ipd_offset", 0.0f).coerceIn(-0.25f, 0.25f)
        set(value) = sp.edit().putFloat("ipd_offset", value.coerceIn(-0.25f, 0.25f)).apply()

    var distortionK1: Float
        get() = sp.getFloat("distortion_k1", 0.22f).coerceIn(0.0f, 0.65f)
        set(value) = sp.edit().putFloat("distortion_k1", value.coerceIn(0.0f, 0.65f)).apply()

    var distortionK2: Float
        get() = sp.getFloat("distortion_k2", 0.06f).coerceIn(0.0f, 0.35f)
        set(value) = sp.edit().putFloat("distortion_k2", value.coerceIn(0.0f, 0.35f)).apply()

    var sharpeningEnabled: Boolean
        get() = sp.getBoolean("sharpening_enabled", true)
        set(value) = sp.edit().putBoolean("sharpening_enabled", value).apply()

    var handTrackingEnabled: Boolean
        get() = sp.getBoolean("hand_tracking_enabled", true)
        set(value) = sp.edit().putBoolean("hand_tracking_enabled", value).apply()

    var pauseHandOnExternalInput: Boolean
        get() = sp.getBoolean("pause_hand_ext", true)
        set(value) = sp.edit().putBoolean("pause_hand_ext", value).apply()

    var verticalRecording: Boolean
        get() = sp.getBoolean("vertical_recording", true)
        set(value) = sp.edit().putBoolean("vertical_recording", value).apply()

    var thermalProtectionEnabled: Boolean
        get() = sp.getBoolean("thermal_protection", true)
        set(value) = sp.edit().putBoolean("thermal_protection", value).apply()

    var hapticsEnabled: Boolean
        get() = sp.getBoolean("haptics_enabled", true)
        set(value) = sp.edit().putBoolean("haptics_enabled", value).apply()

    var soundEffectsEnabled: Boolean
        get() = sp.getBoolean("sound_effects", true)
        set(value) = sp.edit().putBoolean("sound_effects", value).apply()

    var headSensitivity: Float
        get() = sp.getFloat("head_sensitivity", 1.0f).coerceIn(0.3f, 2.5f)
        set(value) = sp.edit().putFloat("head_sensitivity", value.coerceIn(0.3f, 2.5f)).apply()

    var defaultWindowDepth: Float
        get() = sp.getFloat("default_window_depth", 2.4f).coerceIn(0.7f, 30.0f)
        set(value) = sp.edit().putFloat("default_window_depth", value.coerceIn(0.7f, 30.0f)).apply()

    // -1 = Auto, otherwise explicit clockwise rotation override (0, 90, 180, 270)
    var cameraRotationOverrideDeg: Int
        get() = sp.getInt("camera_rotation_override_deg", -1)
        set(value) = sp.edit().putInt("camera_rotation_override_deg", value).apply()

    var gazeDwellEnabled: Boolean
        get() = sp.getBoolean("gaze_dwell_enabled", true)
        set(value) = sp.edit().putBoolean("gaze_dwell_enabled", value).apply()

    var gazeDwellSeconds: Float
        get() = sp.getFloat("gaze_dwell_seconds", 1.1f).coerceIn(0.5f, 2.5f)
        set(value) = sp.edit().putFloat("gaze_dwell_seconds", value.coerceIn(0.5f, 2.5f)).apply()

    var volumeKeyControlsEnabled: Boolean
        get() = sp.getBoolean("volume_key_controls", true)
        set(value) = sp.edit().putBoolean("volume_key_controls", value).apply()

    // 0.0 = pure passthrough, 0.5 = mixed reality blend, 1.0 = full virtual space
    var immersionBlend: Float
        get() = sp.getFloat("immersion_blend", 0.0f).coerceIn(0.0f, 1.0f)
        set(value) = sp.edit().putFloat("immersion_blend", value.coerceIn(0.0f, 1.0f)).apply()

    var viewerPreset: String
        get() = sp.getString("viewer_preset", "Generic VR Box") ?: "Generic VR Box"
        set(value) = sp.edit().putString("viewer_preset", value).apply()

    var tutorialCompleted: Boolean
        get() = sp.getBoolean("tutorial_completed", false)
        set(value) = sp.edit().putBoolean("tutorial_completed", value).apply()

    var bladeFlowTutorialDone: Boolean
        get() = sp.getBoolean("bladeflow_tutorial_done", false)
        set(value) = sp.edit().putBoolean("bladeflow_tutorial_done", value).apply()

    var bladeFlowHighScore: Int
        get() = sp.getInt("bladeflow_high_score", 0)
        set(value) = sp.edit().putInt("bladeflow_high_score", value).apply()

    var savedNotes: String
        get() = sp.getString("saved_notes", "Welcome to HandBoard VR!\n\nTry pinching buttons or typing with the Air Keyboard.") ?: ""
        set(value) = sp.edit().putString("saved_notes", value).apply()

    var teleprompterScript: String
        get() = sp.getString(
            "teleprompter_script",
            "Welcome to HandBoard VR.\n\nThis teleprompter floats right in front of your eyes.\n\nPinch and move up or down to scroll, or press Play for smooth auto-scroll.\n\nEverything runs privately right on your Android phone."
        ) ?: ""
        set(value) = sp.edit().putString("teleprompter_script", value).apply()

    var lastBrowserUrl: String
        get() = sp.getString("last_browser_url", "https://en.m.wikipedia.org") ?: "https://en.m.wikipedia.org"
        set(value) = sp.edit().putString("last_browser_url", value).apply()
}
