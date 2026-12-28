package com.handboardvr.app.i18n

/**
 * Clean English-only UI string catalog for HandBoard VR.
 */
data class LocalizedStrings(
    val enterVr: String = "Enter VR Mode",
    val handheldMode: String = "Handheld Mode",
    val playBladeFlow: String = "Play BladeFlow",
    val calibration: String = "Lens Setup",
    val tutorial: String = "Tutorial",
    val settings: String = "Settings",
    val diagnostics: String = "Diagnostics",
    val spaces: String = "Spaces",
    val more: String = "More",
    val recenter: String = "Recenter",
    val record: String = "Record",
    val stopRecord: String = "Stop Rec",
    val pinWorld: String = "World Locked",
    val pinFollow: String = "Follows You",
    val close: String = "Close",
    val browser: String = "Browser",
    val cinema: String = "Cinema",
    val notes: String = "Notes",
    val calculator: String = "Calculator",
    val photos: String = "Photos",
    val clock: String = "Clock",
    val teleprompter: String = "Prompter",
    val smartReader: String = "OCR Reader",
    val keyboard: String = "Air Keyboard",
    val thermalWarm: String = "Phone warming up — optimizing sensor rate",
    val thermalCritical: String = "Device too hot — pausing VR to cool down",
    val pinchHint: String = "Look to aim • Gaze ring, pinch, tap, or Vol+ to click",
    val cameraPermissionTitle: String = "Camera Access",
    val cameraPermissionBody: String = "Needed on-device for passthrough, optical head tracking (no gyro needed), hand tracking, and live OCR.",
    val grantPermission: String = "Allow Camera",
    val externalInputActive: String = "External input detected — hand tracking paused to save battery"
)

object AppStrings {
    val default = LocalizedStrings()
}
