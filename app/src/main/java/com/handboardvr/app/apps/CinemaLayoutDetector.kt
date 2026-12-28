package com.handboardvr.app.apps

/**
 * Cinema 360° & 3D video projection layout detector.
 * Automatically infers whether a video URL/filename is 2D Flat, 360° Equirectangular,
 * Side-by-Side (SBS) 3D, or Top-Bottom (OU) 3D.
 */
enum class VideoProjectionMode(val label: String) {
    FLAT_2D("2D Cinema Screen"),
    EQUIRECTANGULAR_360("360° Sphere"),
    SBS_3D("3D Side-by-Side"),
    TOP_BOTTOM_3D("3D Over-Under")
}

object CinemaLayoutDetector {
    fun detectFromName(nameOrUrl: String): VideoProjectionMode {
        val lower = nameOrUrl.lowercase()
        return when {
            lower.contains("360") || lower.contains("vr360") || lower.contains("equirect") ->
                VideoProjectionMode.EQUIRECTANGULAR_360
            lower.contains("sbs") || lower.contains("sidebyside") || lower.contains("lr3d") || lower.contains("hsbs") ->
                VideoProjectionMode.SBS_3D
            lower.contains("ou3d") || lower.contains("tab") || lower.contains("topbottom") ->
                VideoProjectionMode.TOP_BOTTOM_3D
            else -> VideoProjectionMode.FLAT_2D
        }
    }
}
