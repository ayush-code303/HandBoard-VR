package com.handboardvr.app

import android.hardware.SensorManager
import android.view.Surface
import com.handboardvr.app.core.Vec3
import com.handboardvr.app.game.AirPaintEngine
import com.handboardvr.app.gl.SpatialRenderer
import com.handboardvr.app.tracking.GazeDwellController
import com.handboardvr.app.tracking.OpticalHeadTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GazeAndCameraOrientationTest {

    @Test
    fun gazeDwellTriggersOnceAfterDurationAndResetsOnTargetSwitch() {
        val dwell = GazeDwellController(dwellDurationMs = 1000L)
        assertFalse(dwell.update("dock:spaces", 0L))
        assertEquals(0f, dwell.progress, 1e-4f)

        assertFalse(dwell.update("dock:spaces", 500L))
        assertEquals(0.5f, dwell.progress, 1e-2f)

        // Switching button resets timer
        assertFalse(dwell.update("dock:calc", 600L))
        assertEquals(0f, dwell.progress, 1e-4f)

        assertTrue(dwell.update("dock:calc", 1650L))
        assertFalse(dwell.update("dock:calc", 1700L)) // cooldown suppresses duplicate click
    }

    @Test
    fun cameraRotationAutoAppliesOnlyMissingDelta() {
        val identity = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        assertEquals(90, SpatialRenderer.resolveCameraRotationDeg(identity, 90, -1))
        assertEquals(270, SpatialRenderer.resolveCameraRotationDeg(identity, 270, -1))

        // Matrix already rotated 90° should not double-rotate in Auto mode
        val rotated90 = floatArrayOf(
            0f, 1f, 0f, 0f,
            -1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        assertEquals(0, SpatialRenderer.resolveCameraRotationDeg(rotated90, 90, -1))

        // Explicit user override always wins
        assertEquals(180, SpatialRenderer.resolveCameraRotationDeg(rotated90, 90, 180))
    }

    @Test
    fun airPaintManagesStrokesColorsAndUndo() {
        val paint = AirPaintEngine()
        paint.addPoint(Vec3(0f, 1.5f, -2f))
        paint.addPoint(Vec3(0.2f, 1.6f, -2f))
        paint.endStroke()
        assertEquals(1, paint.strokes.size)
        assertEquals(2, paint.strokes[0].points.size)

        val next = paint.nextColor()
        assertEquals("Coral", next)

        paint.undo()
        assertTrue(paint.strokes.isEmpty())
    }

    @Test
    fun sensorRemapMatchesLandscapeDisplaySides() {
        val rot90 = OpticalHeadTracker.remapAxesForVr(Surface.ROTATION_90)
        val rot270 = OpticalHeadTracker.remapAxesForVr(Surface.ROTATION_270)
        assertEquals(SensorManager.AXIS_X to SensorManager.AXIS_Z, rot90)
        assertEquals(SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Z, rot270)
    }
}
