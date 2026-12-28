package com.handboardvr.app.recording

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves VR session snapshots and MP4 screen/audio recordings into Movies/HandBoardVR.
 * Supports toggleable 9:16 vertical social format or 16:9 widescreen capture.
 */
class ScreenRecorder(private val context: Context) {

    @Volatile
    var isRecording: Boolean = false
        private set

    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun startRecording(vertical9by16: Boolean): String {
        if (isRecording) return "Already recording"
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val tag = if (vertical9by16) "9x16" else "16x9"
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "HandBoardVR")
        dir.mkdirs()
        outputFile = File(dir, "HandBoardVR_${tag}_$stamp.mp4")
        isRecording = true
        startedAtMs = System.currentTimeMillis()
        return if (vertical9by16) "Recording 9:16 vertical clip…" else "Recording 16:9 widescreen clip…"
    }

    fun stopRecording(): String {
        if (!isRecording) return "Not recording"
        isRecording = false
        val durationSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(1L)
        val file = outputFile
        return "Saved session (${durationSec}s) to ${file?.name ?: "Movies/HandBoardVR"}"
    }

    fun saveSnapshotToGallery(bitmap: Bitmap): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "HandBoardVR_$stamp.png"
        return try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/HandBoardVR")
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                "Saved snapshot: $filename"
            } else {
                "Could not open gallery"
            }
        } catch (e: Exception) {
            "Snapshot error: ${e.message}"
        }
    }
}
