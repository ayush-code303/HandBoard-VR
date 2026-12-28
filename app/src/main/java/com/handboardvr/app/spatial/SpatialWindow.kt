package com.handboardvr.app.spatial

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.handboardvr.app.core.Vec3

enum class SpatialAppType(val title: String) {
    LAUNCHER("Menu"),
    BROWSER("Browser"),
    CINEMA("Cinema"),
    NOTES("Notes"),
    CALCULATOR("Calculator"),
    PHOTOS("Photos"),
    CLOCK("Clock"),
    TELEPROMPTER("Prompter"),
    OCR_READER("OCR Reader"),
    SPACES("Spaces")
}

/**
 * Represents a floating 3D spatial window in HandBoard VR.
 * Renders crisp dark-glass UI content into an offscreen bitmap snapshot for OpenGL ES,
 * supporting world-locked vs head-follow anchoring, curved cinema mode, and 0.7m–30m depth.
 */
class SpatialWindow(
    val id: String,
    val appType: SpatialAppType,
    var title: String,
    var position: Vec3 = Vec3(0f, 1.6f, -2.4f),
    var yawDeg: Float = 0f,
    var width: Float = 1.65f,
    var height: Float = 1.05f,
    var curved: Boolean = false,
    var worldLocked: Boolean = true,
    var visible: Boolean = true,
    var focused: Boolean = false
) {
    private val bitmapWidth = 640
    private val bitmapHeight = 408
    private val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var dirty = true

    @Volatile
    var bodyLines: List<String> = emptyList()
        set(value) {
            field = value
            dirty = true
        }

    @Volatile
    var footerLabel: String = "Pinch bottom bar to move • Pin icon to lock"
        set(value) {
            field = value
            dirty = true
        }

    fun markDirty() {
        dirty = true
    }

    fun consumeDirtyFlag(): Boolean {
        val was = dirty
        dirty = false
        return was
    }

    fun renderSnapshot(): Bitmap {
        if (!dirty) return bitmap
        bitmap.eraseColor(Color.TRANSPARENT)

        // Outer glass background
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(240, 11, 18, 34)
        canvas.drawRoundRect(RectF(6f, 6f, bitmapWidth - 6f, bitmapHeight - 6f), 28f, 28f, paint)

        // Title bar gradient accent
        paint.color = Color.argb(255, 22, 34, 58)
        canvas.drawRoundRect(RectF(6f, 6f, bitmapWidth - 6f, 68f), 28f, 28f, paint)

        // Accent status dot
        paint.color = if (focused) Color.rgb(56, 189, 248) else Color.rgb(129, 140, 248)
        canvas.drawCircle(34f, 38f, 9f, paint)

        // Title text
        paint.color = Color.rgb(248, 250, 252)
        paint.textSize = 26f
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(title, 56f, 47f, paint)

        // World-lock badge
        paint.textSize = 18f
        paint.color = if (worldLocked) Color.rgb(52, 211, 153) else Color.rgb(251, 191, 36)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(if (worldLocked) "PINNED" else "FOLLOW", bitmapWidth - 28f, 45f, paint)

        // Body content lines
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 22f
        var y = 114f
        for (line in bodyLines.take(9)) {
            paint.color = if (line.startsWith(">")) Color.rgb(56, 189, 248) else Color.rgb(226, 232, 240)
            canvas.drawText(line.take(44), 32f, y, paint)
            y += 30f
        }

        // Bottom grab handle bar
        paint.color = Color.argb(210, 30, 41, 59)
        canvas.drawRoundRect(RectF(140f, bitmapHeight - 36f, bitmapWidth - 140f, bitmapHeight - 16f), 10f, 10f, paint)
        paint.color = Color.rgb(148, 163, 184)
        paint.textSize = 14f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(footerLabel, bitmapWidth / 2f, bitmapHeight - 44f, paint)

        return bitmap
    }
}
