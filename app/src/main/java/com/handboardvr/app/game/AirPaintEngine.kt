package com.handboardvr.app.game

import com.handboardvr.app.core.Vec3

data class PaintStroke(
    val colorRgb: FloatArray,
    val points: MutableList<Vec3> = mutableListOf()
)

/**
 * Spatial 3D Air Paint engine: lets users draw glowing neon ribbons directly in mid-air
 * inside their passthrough room or virtual Space using pinch, gaze, or touch.
 */
class AirPaintEngine {
    val palette: List<Pair<String, FloatArray>> = listOf(
        "Cyan" to floatArrayOf(0.22f, 0.74f, 0.97f),
        "Coral" to floatArrayOf(0.98f, 0.44f, 0.52f),
        "Emerald" to floatArrayOf(0.20f, 0.83f, 0.60f),
        "Amber" to floatArrayOf(0.98f, 0.75f, 0.14f)
    )

    var colorIndex: Int = 0
        private set

    val strokes = mutableListOf<PaintStroke>()
    private var activeStroke: PaintStroke? = null

    val currentColorName: String get() = palette[colorIndex].first

    fun nextColor(): String {
        colorIndex = (colorIndex + 1) % palette.size
        return currentColorName
    }

    fun addPoint(point: Vec3) {
        synchronized(strokes) {
            val current = activeStroke ?: PaintStroke(palette[colorIndex].second.copyOf()).also {
                strokes.add(it)
                activeStroke = it
            }
            val last = current.points.lastOrNull()
            if (last == null || (point - last).length() >= 0.025f) {
                if (current.points.size < 180) current.points.add(point)
            }
        }
    }

    fun endStroke() {
        activeStroke = null
    }

    fun undo() {
        synchronized(strokes) {
            activeStroke = null
            if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
        }
    }

    fun clear() {
        synchronized(strokes) {
            activeStroke = null
            strokes.clear()
        }
    }
}
