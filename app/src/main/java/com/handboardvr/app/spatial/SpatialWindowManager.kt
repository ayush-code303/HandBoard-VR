package com.handboardvr.app.spatial

import com.handboardvr.app.core.Math3D
import com.handboardvr.app.core.RayHit
import com.handboardvr.app.core.Vec3
import kotlin.math.cos
import kotlin.math.sin

/**
 * Manages floating 3D windows: spawning, focus, ray-picking, grab-and-move,
 * depth push/pull (0.7m – 30m), world-locked vs head-follow anchoring,
 * and blank-surface auto-recovery on resume.
 */
class SpatialWindowManager {
    private val windows = mutableListOf<SpatialWindow>()
    var grabbedWindowId: String? = null
        private set

    fun initializeDefaultWorkspace() {
        windows.clear()
        windows.add(
            SpatialWindow(
                id = "browser",
                appType = SpatialAppType.BROWSER,
                title = "Spatial Browser",
                position = Vec3(-1.35f, 1.62f, -2.5f),
                yawDeg = 18f,
                curved = true,
                focused = false
            ).apply {
                bodyLines = listOf(
                    "> Ready for Web & YouTube",
                    "Tap toolbar to open full Browser",
                    "Supports desktop & curved view",
                    "Scroll with pinch & vertical drag"
                )
            }
        )
        windows.add(
            SpatialWindow(
                id = "hub",
                appType = SpatialAppType.LAUNCHER,
                title = "HandBoard VR Hub",
                position = Vec3(0f, 1.62f, -2.2f),
                yawDeg = 0f,
                curved = false,
                focused = true
            ).apply {
                bodyLines = listOf(
                    "> Gyro-Free Head Tracking Active",
                    "Look to aim • Pinch to click",
                    "Hold bottom bar to move or push",
                    "Switch Spaces, Play BladeFlow,",
                    "or open live OCR & Air Keyboard"
                )
            }
        )
        windows.add(
            SpatialWindow(
                id = "notes",
                appType = SpatialAppType.NOTES,
                title = "Notes & Clock",
                position = Vec3(1.35f, 1.62f, -2.5f),
                yawDeg = -18f,
                curved = true,
                focused = false
            ).apply {
                bodyLines = listOf(
                    "> Phonetic Bangla Typing Ready",
                    "Write \"ami valo asi\" -> আমি ভালো আছি",
                    "Auto-saved on device",
                    "Pin to room or follow you"
                )
            }
        )
    }

    fun getAll(): List<SpatialWindow> = synchronized(windows) { windows.toList() }

    fun getById(id: String): SpatialWindow? = synchronized(windows) { windows.find { it.id == id } }

    fun updateFollowWindows(headYawRad: Float, headPitchRad: Float) {
        val dir = Math3D.directionFromAngles(headYawRad, headPitchRad)
        synchronized(windows) {
            for (win in windows) {
                if (!win.worldLocked && win.visible) {
                    val dist = (-win.position.z).coerceIn(1.2f, 6.0f)
                    win.position = Vec3(
                        x = dir.x * dist,
                        y = (1.6f + dir.y * dist).coerceIn(0.8f, 2.8f),
                        z = dir.z * dist
                    )
                    win.yawDeg = -Math.toDegrees(headYawRad.toDouble()).toFloat()
                }
            }
        }
    }

    fun pickWindow(headYawRad: Float, headPitchRad: Float): Pair<SpatialWindow, RayHit>? {
        val origin = Vec3(0f, 1.6f, 0f)
        val rayDir = Math3D.directionFromAngles(headYawRad, headPitchRad)
        var bestWin: SpatialWindow? = null
        var bestHit: RayHit? = null

        synchronized(windows) {
            for (win in windows) {
                if (!win.visible) continue
                val yaw = Math.toRadians(win.yawDeg.toDouble()).toFloat()
                val normal = Vec3(sin(yaw), 0f, cos(yaw)).normalized()
                val right = Vec3(cos(yaw), 0f, -sin(yaw)).normalized()
                val up = Vec3(0f, 1f, 0f)
                val hit = Math3D.intersectRayQuad(
                    rayOrigin = origin,
                    rayDir = rayDir,
                    center = win.position,
                    normal = normal,
                    right = right,
                    up = up,
                    width = win.width,
                    height = win.height
                )
                if (hit != null && (bestHit == null || hit.distance < bestHit!!.distance)) {
                    bestWin = win
                    bestHit = hit
                }
            }
        }
        return if (bestWin != null && bestHit != null) bestWin!! to bestHit!! else null
    }

    fun focusWindow(id: String) {
        synchronized(windows) {
            for (win in windows) {
                val shouldFocus = win.id == id
                if (win.focused != shouldFocus) {
                    win.focused = shouldFocus
                    win.markDirty()
                }
            }
        }
    }

    fun toggleWorldLock(id: String): Boolean {
        val win = getById(id) ?: return false
        win.worldLocked = !win.worldLocked
        win.markDirty()
        return win.worldLocked
    }

    fun toggleCurved(id: String): Boolean {
        val win = getById(id) ?: return false
        win.curved = !win.curved
        win.markDirty()
        return win.curved
    }

    fun moveWindowDepth(id: String, deltaMeters: Float) {
        val win = getById(id) ?: return
        val newZ = (win.position.z - deltaMeters).coerceIn(-30.0f, -0.7f)
        win.position = Vec3(win.position.x, win.position.y, newZ)
    }

    fun recenterAroundUser(headYawRad: Float) {
        val baseDist = 2.4f
        val offsets = listOf(-32f, 0f, 32f)
        synchronized(windows) {
            windows.forEachIndexed { idx, win ->
                val spreadDeg = offsets.getOrElse(idx) { 0f }
                val angle = headYawRad + Math.toRadians(spreadDeg.toDouble()).toFloat()
                win.position = Vec3(
                    x = sin(angle) * baseDist,
                    y = 1.62f,
                    z = -cos(angle) * baseDist
                )
                win.yawDeg = -Math.toDegrees(angle.toDouble()).toFloat()
                win.markDirty()
            }
        }
    }

    /**
     * Marks all window snapshots dirty after activity resume to prevent blank GL textures.
     */
    fun recoverAllSurfaces() {
        synchronized(windows) {
            for (win in windows) win.markDirty()
        }
    }
}
