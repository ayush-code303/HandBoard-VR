package com.handboardvr.app

import com.handboardvr.app.tracking.GestureType
import com.handboardvr.app.tracking.HandGestureEngine
import com.handboardvr.app.tracking.HandLandmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandGestureEngineTest {

    private fun makeHand(
        thumbTipX: Float,
        thumbTipY: Float,
        indexTipX: Float,
        indexTipY: Float,
        wristX: Float = 0.50f,
        wristY: Float = 0.72f
    ): List<HandLandmark> {
        val list = MutableList(21) { HandLandmark(0.50f, 0.50f, 0f) }
        list[0] = HandLandmark(wristX, wristY, 0f)          // wrist
        list[4] = HandLandmark(thumbTipX, thumbTipY, 0f)    // thumb tip
        list[5] = HandLandmark(0.46f, 0.56f, 0f)            // index mcp
        list[6] = HandLandmark(0.46f, 0.49f, 0f)            // index pip
        list[8] = HandLandmark(indexTipX, indexTipY, 0f)    // index tip
        list[9] = HandLandmark(0.50f, 0.54f, 0f)            // middle mcp (palmSpan = 0.18)
        list[10] = HandLandmark(0.50f, 0.48f, 0f)           // middle pip
        list[12] = HandLandmark(0.50f, 0.40f, 0f)           // middle tip
        list[14] = HandLandmark(0.54f, 0.49f, 0f)
        list[16] = HandLandmark(0.54f, 0.42f, 0f)
        list[17] = HandLandmark(0.58f, 0.57f, 0f)           // pinky mcp
        list[18] = HandLandmark(0.58f, 0.51f, 0f)
        list[20] = HandLandmark(0.58f, 0.45f, 0f)
        return list
    }

    @Test
    fun detectsPinchDownHoldAndReleaseWithHysteresis() {
        val engine = HandGestureEngine()
        val pinched = makeHand(thumbTipX = 0.46f, thumbTipY = 0.43f, indexTipX = 0.47f, indexTipY = 0.44f)
        val s1 = engine.processLandmarks(pinched, 100L)
        assertTrue(s1.isPinching)
        assertEquals(GestureType.PINCH_DOWN, s1.gesture)

        val held = makeHand(thumbTipX = 0.44f, thumbTipY = 0.43f, indexTipX = 0.52f, indexTipY = 0.45f)
        val s2 = engine.processLandmarks(held, 140L)
        assertTrue(s2.isPinching) // hysteresis keeps it latched
        assertEquals(GestureType.PINCH_HOLD, s2.gesture)

        val released = makeHand(thumbTipX = 0.35f, thumbTipY = 0.50f, indexTipX = 0.52f, indexTipY = 0.40f)
        val s3 = engine.processLandmarks(released, 180L)
        assertFalse(s3.isPinching)
        assertEquals(GestureType.PINCH_UP, s3.gesture)
    }

    @Test
    fun rejectsEdgeClippedGhostHand() {
        val engine = HandGestureEngine()
        val clipped = makeHand(thumbTipX = 0.01f, thumbTipY = 0.50f, indexTipX = 0.015f, indexTipY = 0.50f)
        val state = engine.processLandmarks(clipped, 100L)
        assertFalse(state.confidenceValid)
        assertFalse(state.isPinching)
    }
}
