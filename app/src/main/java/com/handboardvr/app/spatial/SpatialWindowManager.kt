package com.handboardvr.app.spatial

import com.handboardvr.app.core.Math3D
import com.handboardvr.app.core.RayHit
import com.handboardvr.app.core.Vec3
import kotlin.math.cos
import kotlin.math.sin

/**
 * Manages the entire stereoscopic 3D workspace:
 * - Centered Hub window directly in front of the user on launch
 * - Side Browser & Notes companion panels
 * - Floating 3D Stereoscopic Dock (replaces unusable single-screen 2D dock in VR mode!)
 * - Gaze ray picking against BOTH windows and individual buttons inside them
 */
class SpatialWindowManager {
    private val windows = mutableListOf<SpatialWindow>()

    fun initializeDefaultWorkspace() {
        windows.clear()

        // Left companion panel
        windows.add(
            SpatialWindow(
                id = "browser",
                appType = SpatialAppType.BROWSER,
                title = "Spatial Browser",
                position = Vec3(-1.62f, 1.66f, -2.55f),
                yawDeg = 28f,
                width = 1.38f,
                height = 0.88f,
                curved = true,
                focused = false
            ).apply {
                bodyLines = listOf(
                    "> Web & YouTube Ready",
                    "Gaze a button or pinch to select",
                    "Switch to 2D Edit for full keyboard",
                    "Supports curved anti-glare screen"
                )
                buttons = listOf(
                    SpatialPanelButton("win:open_browser_2d", "Open 2D Web", 0.06f, 0.70f, 0.48f, 0.86f, true),
                    SpatialPanelButton("win:toggle_pin:browser", "Pin / Follow", 0.52f, 0.70f, 0.94f, 0.86f)
                )
            }
        )

        // Center primary interactive VR Hub (dead-center on launch!)
        windows.add(
            SpatialWindow(
                id = "hub",
                appType = SpatialAppType.LAUNCHER,
                title = "HandBoard VR Hub",
                position = Vec3(0f, 1.68f, -2.35f),
                yawDeg = 0f,
                width = 1.56f,
                height = 0.96f,
                curved = false,
                focused = true
            ).apply {
                showHubContent("Stereo VR Ready • No Controller Needed")
            }
        )

        // Right companion panel
        windows.add(
            SpatialWindow(
                id = "notes",
                appType = SpatialAppType.NOTES,
                title = "Notes & OCR",
                position = Vec3(1.62f, 1.66f, -2.55f),
                yawDeg = -28f,
                width = 1.38f,
                height = 0.88f,
                curved = true,
                focused = false
            ).apply {
                bodyLines = listOf(
                    "> Phonetic Bangla & Hindi Ready",
                    "Write \"ami valo asi\" → আমি ভালো আছি",
                    "Live ML Kit OCR scans camera view",
                    "Auto-saved locally on device"
                )
                buttons = listOf(
                    SpatialPanelButton("win:open_ocr", "Scan OCR", 0.06f, 0.70f, 0.48f, 0.86f, true),
                    SpatialPanelButton("win:open_notes_2d", "Edit Notes", 0.52f, 0.70f, 0.94f, 0.86f)
                )
            }
        )

        // TRUE STEREOSCOPIC 3D FLOATING DOCK (rendered in BOTH eyes inside OpenGL ES!)
        windows.add(
            SpatialWindow(
                id = "dock",
                appType = SpatialAppType.DOCK,
                title = "Dock",
                position = Vec3(0f, 1.00f, -2.18f),
                yawDeg = 0f,
                width = 1.88f,
                height = 0.42f,
                curved = false,
                worldLocked = true,
                focused = true,
                bitmapWidth = 1024,
                bitmapHeight = 228
            ).apply {
                compactDockStyle = true
                buttons = makeDockButtons()
            }
        )
    }

    private fun makeDockButtons(): List<SpatialPanelButton> {
        val row1 = listOf(
            "dock:menu" to "Menu",
            "dock:spaces" to "Spaces",
            "dock:paint" to "Air Paint",
            "dock:bladeflow" to "BladeFlow",
            "dock:calc" to "Calc",
            "dock:clock" to "Clock"
        )
        val row2 = listOf(
            "dock:ocr" to "OCR",
            "dock:cam_rot" to "Cam ↻90°",
            "dock:blend" to "MR Blend",
            "dock:recenter" to "Recenter",
            "dock:mono" to "2D Mode",
            "dock:exit" to "Exit"
        )
        val list = mutableListOf<SpatialPanelButton>()
        val cols = 6
        val padX = 0.02f
        val gapX = 0.012f
        val cellW = (1f - padX * 2f - gapX * (cols - 1)) / cols
        row1.forEachIndexed { i, (id, label) ->
            val u0 = padX + i * (cellW + gapX)
            list.add(SpatialPanelButton(id, label, u0, 0.08f, u0 + cellW, 0.46f, accent = (i == 0)))
        }
        row2.forEachIndexed { i, (id, label) ->
            val u0 = padX + i * (cellW + gapX)
            list.add(SpatialPanelButton(id, label, u0, 0.54f, u0 + cellW, 0.92f, accent = (id == "dock:exit")))
        }
        return list
    }

    fun SpatialWindow.showHubContent(statusLine: String) {
        title = "HandBoard VR Hub"
        bodyLines = listOf(
            "> $statusLine",
            "Aim with your head • Hold gaze to click",
            "Or pinch thumb+index / tap / Vol+"
        )
        buttons = listOf(
            SpatialPanelButton("hub:spaces", "Spaces", 0.04f, 0.48f, 0.32f, 0.66f, true),
            SpatialPanelButton("hub:bladeflow", "BladeFlow", 0.36f, 0.48f, 0.64f, 0.66f, true),
            SpatialPanelButton("hub:paint", "Air Paint", 0.68f, 0.48f, 0.96f, 0.66f, true),
            SpatialPanelButton("hub:calc", "Calculator", 0.04f, 0.70f, 0.32f, 0.88f),
            SpatialPanelButton("hub:settings", "VR Settings", 0.36f, 0.70f, 0.64f, 0.88f),
            SpatialPanelButton("hub:cam_rot", "Rotate Cam", 0.68f, 0.70f, 0.96f, 0.88f)
        )
        markDirty()
    }

    fun showHubPanel(statusLine: String) {
        getById("hub")?.showHubContent(statusLine)
    }

    fun getAll(): List<SpatialWindow> = synchronized(windows) { windows.toList() }

    fun getById(id: String): SpatialWindow? = synchronized(windows) { windows.find { it.id == id } }

    fun setSidePanelsVisible(visible: Boolean) {
        getById("browser")?.apply { this.visible = visible; markDirty() }
        getById("notes")?.apply { this.visible = visible; markDirty() }
    }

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

    fun updateHoveredButton(windowId: String?, buttonId: String?) {
        synchronized(windows) {
            for (win in windows) {
                val target = if (win.id == windowId) buttonId else null
                win.hoveredButtonId = target
            }
        }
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
        synchronized(windows) {
            val dock = windows.find { it.id == "dock" }
            val hub = windows.find { it.id == "hub" }
            val browser = windows.find { it.id == "browser" }
            val notes = windows.find { it.id == "notes" }

            fun place(win: SpatialWindow?, offsetDeg: Float, dist: Float, heightY: Float) {
                win ?: return
                val angle = headYawRad + Math.toRadians(offsetDeg.toDouble()).toFloat()
                win.position = Vec3(sin(angle) * dist, heightY, -cos(angle) * dist)
                win.yawDeg = -Math.toDegrees(angle.toDouble()).toFloat()
                win.markDirty()
            }

            place(hub, 0f, 2.35f, 1.68f)
            place(dock, 0f, 2.18f, 1.00f)
            place(browser, -36f, 2.55f, 1.66f)
            place(notes, 36f, 2.55f, 1.66f)
        }
    }

    fun recoverAllSurfaces() {
        synchronized(windows) {
            for (win in windows) win.markDirty()
        }
    }
}
