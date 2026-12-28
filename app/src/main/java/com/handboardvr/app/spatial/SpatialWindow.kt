package com.handboardvr.app.spatial

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.handboardvr.app.core.Vec3

enum class SpatialAppType(val title: String) {
    LAUNCHER("Menu"),
    DOCK("Dock"),
    BROWSER("Browser"),
    CINEMA("Cinema"),
    NOTES("Notes"),
    CALCULATOR("Calculator"),
    PHOTOS("Photos"),
    CLOCK("Clock"),
    TELEPROMPTER("Prompter"),
    OCR_READER("OCR Reader"),
    SPACES("Spaces"),
    VR_SETTINGS("VR Settings"),
    AIR_PAINT("Air Paint")
}

/**
 * A gaze-dwell / pinch clickable button inside any 3D stereoscopic SpatialWindow.
 * Bounds are in normalized panel UV coordinates [0..1] (top-left origin).
 */
data class SpatialPanelButton(
    val id: String,
    val label: String,
    val u0: Float,
    val v0: Float,
    val u1: Float,
    val v1: Float,
    val accent: Boolean = false
)

/**
 * Represents a floating 3D stereoscopic window rendered inside OpenGL ES 3.0.
 * Both left and right eyes see the exact same panel in true 3D space with interactive buttons,
 * hover highlighting, world-locked vs head-follow anchoring, and curved anti-glare shading.
 */
class SpatialWindow(
    val id: String,
    val appType: SpatialAppType,
    var title: String,
    var position: Vec3 = Vec3(0f, 1.6f, -2.4f),
    var yawDeg: Float = 0f,
    var width: Float = 1.55f,
    var height: Float = 0.98f,
    var curved: Boolean = false,
    var worldLocked: Boolean = true,
    var visible: Boolean = true,
    var focused: Boolean = false,
    val bitmapWidth: Int = 720,
    val bitmapHeight: Int = 460
) {
    private val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    @Volatile private var dirty = true

    @Volatile
    var bodyLines: List<String> = emptyList()
        set(value) {
            field = value
            dirty = true
        }

    @Volatile
    var buttons: List<SpatialPanelButton> = emptyList()
        set(value) {
            field = value
            dirty = true
        }

    @Volatile
    var hoveredButtonId: String? = null
        set(value) {
            if (field != value) {
                field = value
                dirty = true
            }
        }

    @Volatile
    var footerLabel: String = "Gaze to fill ring • Pinch or Tap to click"
        set(value) {
            field = value
            dirty = true
        }

    @Volatile
    var compactDockStyle: Boolean = false

    fun markDirty() {
        dirty = true
    }

    fun consumeDirtyFlag(): Boolean {
        val was = dirty
        dirty = false
        return was
    }

    fun hitButton(u: Float, v: Float): SpatialPanelButton? =
        buttons.firstOrNull { u in it.u0..it.u1 && v in it.v0..it.v1 }

    fun renderSnapshot(): Bitmap {
        if (!dirty) return bitmap
        bitmap.eraseColor(Color.TRANSPARENT)

        if (compactDockStyle) {
            renderDockSnapshot()
            return bitmap
        }

        // Outer midnight glass card
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(242, 11, 18, 34)
        canvas.drawRoundRect(RectF(6f, 6f, bitmapWidth - 6f, bitmapHeight - 6f), 28f, 28f, paint)

        // Header bar
        paint.color = Color.argb(255, 22, 34, 58)
        canvas.drawRoundRect(RectF(6f, 6f, bitmapWidth - 6f, 66f), 28f, 28f, paint)

        // Status dot
        paint.color = if (focused) Color.rgb(56, 189, 248) else Color.rgb(129, 140, 248)
        canvas.drawCircle(34f, 36f, 9f, paint)

        // Title
        paint.color = Color.rgb(248, 250, 252)
        paint.textSize = 25f
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(title, 56f, 45f, paint)

        // Pin badge
        paint.textSize = 16f
        paint.color = if (worldLocked) Color.rgb(52, 211, 153) else Color.rgb(251, 191, 36)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(if (worldLocked) "PINNED" else "FOLLOW", bitmapWidth - 26f, 43f, paint)

        // Body text lines
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 22f
        val maxLines = if (buttons.isEmpty()) 9 else 5
        var y = 108f
        for (line in bodyLines.take(maxLines)) {
            paint.color = if (line.startsWith(">")) Color.rgb(56, 189, 248) else Color.rgb(226, 232, 240)
            canvas.drawText(line.take(48), 30f, y, paint)
            y += 30f
        }

        // Interactive 3D buttons (clickable via gaze-dwell, pinch, tap, or volume-up!)
        drawButtons()

        // Footer hint
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(148, 163, 184)
        paint.textSize = 14f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(footerLabel, bitmapWidth / 2f, bitmapHeight - 18f, paint)

        return bitmap
    }

    private fun renderDockSnapshot() {
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(232, 10, 16, 30)
        canvas.drawRoundRect(RectF(6f, 6f, bitmapWidth - 6f, bitmapHeight - 6f), 36f, 36f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.argb(180, 56, 189, 248)
        canvas.drawRoundRect(RectF(6f, 6f, bitmapWidth - 6f, bitmapHeight - 6f), 36f, 36f, paint)
        drawButtons()
    }

    private fun drawButtons() {
        for (btn in buttons) {
            val isHovered = btn.id == hoveredButtonId
            val rect = RectF(
                btn.u0 * bitmapWidth,
                btn.v0 * bitmapHeight,
                btn.u1 * bitmapWidth,
                btn.v1 * bitmapHeight
            )
            paint.style = Paint.Style.FILL
            paint.color = when {
                isHovered -> Color.rgb(56, 189, 248)
                btn.accent -> Color.rgb(29, 78, 137)
                else -> Color.rgb(26, 38, 64)
            }
            canvas.drawRoundRect(rect, 18f, 18f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (isHovered) 4f else 2f
            paint.color = if (isHovered) Color.WHITE else Color.argb(160, 56, 189, 248)
            canvas.drawRoundRect(rect, 18f, 18f, paint)

            paint.style = Paint.Style.FILL
            paint.color = if (isHovered) Color.rgb(11, 17, 32) else Color.WHITE
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = if (compactDockStyle) 22f else 20f
            val textY = rect.centerY() - ((paint.descent() + paint.ascent()) / 2f)
            canvas.drawText(btn.label, rect.centerX(), textY, paint)
        }
    }
}
