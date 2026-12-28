package com.handboardvr.app.tracking

/**
 * Hands-free Gaze-Dwell click controller for VR headsets without external controllers.
 * Tracks how long the user's reticle rests on the same 3D button target and emits
 * a single click when progress reaches 1.0, followed by a brief cooldown.
 */
class GazeDwellController(var dwellDurationMs: Long = 1100L) {
    private var hoveredTargetId: String? = null
    private var hoverStartMs: Long = 0L
    private var clickedThisHover: Boolean = false
    private var lastClickMs: Long = 0L

    var progress: Float = 0f
        private set

    var enabled: Boolean = true

    /**
     * Updates dwell timer for [targetId] at [nowMs].
     * Returns true on the single frame when dwell completes and a click should fire.
     */
    fun update(targetId: String?, nowMs: Long): Boolean {
        if (!enabled || targetId == null) {
            hoveredTargetId = null
            progress = 0f
            clickedThisHover = false
            return false
        }

        if (targetId != hoveredTargetId) {
            hoveredTargetId = targetId
            hoverStartMs = nowMs
            progress = 0f
            clickedThisHover = false
            return false
        }

        if (clickedThisHover) {
            progress = 1f
            // Allow repeating after holding for a longer re-trigger cooldown (1.4s)
            if (nowMs - lastClickMs > 1400L) {
                hoverStartMs = nowMs
                clickedThisHover = false
                progress = 0f
            }
            return false
        }

        val elapsed = (nowMs - hoverStartMs).coerceAtLeast(0L)
        val duration = dwellDurationMs.coerceAtLeast(350L)
        progress = (elapsed.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        if (elapsed >= duration) {
            clickedThisHover = true
            lastClickMs = nowMs
            return true
        }
        return false
    }

    fun reset() {
        hoveredTargetId = null
        progress = 0f
        clickedThisHover = false
    }
}
