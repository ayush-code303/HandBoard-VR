package com.handboardvr.app

import com.handboardvr.app.apps.CinemaLayoutDetector
import com.handboardvr.app.apps.VideoProjectionMode
import com.handboardvr.app.core.Math3D
import com.handboardvr.app.core.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SpatialMathAndCinemaTest {

    @Test
    fun rayHitsCenteredQuad() {
        val hit = Math3D.intersectRayQuad(
            rayOrigin = Vec3(0f, 1.6f, 0f),
            rayDir = Vec3(0f, 0f, -1f),
            center = Vec3(0f, 1.6f, -2.5f),
            normal = Vec3(0f, 0f, 1f),
            right = Vec3(1f, 0f, 0f),
            up = Vec3(0f, 1f, 0f),
            width = 2.0f,
            height = 1.0f
        )
        assertNotNull(hit)
        assertEquals(2.5f, hit!!.distance, 1e-4f)
        assertEquals(0.5f, hit.u, 1e-4f)
        assertEquals(0.5f, hit.v, 1e-4f)
    }

    @Test
    fun rayMissesOutsideQuad() {
        val hit = Math3D.intersectRayQuad(
            rayOrigin = Vec3(0f, 1.6f, 0f),
            rayDir = Vec3(0.9f, 0f, -0.4f).normalized(),
            center = Vec3(0f, 1.6f, -2.5f),
            normal = Vec3(0f, 0f, 1f),
            right = Vec3(1f, 0f, 0f),
            up = Vec3(0f, 1f, 0f),
            width = 1.0f,
            height = 1.0f
        )
        assertNull(hit)
    }

    @Test
    fun barrelDistortionMonotonic() {
        val center = Math3D.barrelScale(0.0f, 0.22f, 0.06f)
        val edge = Math3D.barrelScale(0.25f, 0.22f, 0.06f)
        assertEquals(1.0f, center, 1e-5f)
        assertEquals(1.05875f, edge, 1e-5f)
    }

    @Test
    fun cinemaLayoutDetectorRecognizesFormats() {
        assertEquals(VideoProjectionMode.EQUIRECTANGULAR_360, CinemaLayoutDetector.detectFromName("mountain_360_vr.mp4"))
        assertEquals(VideoProjectionMode.SBS_3D, CinemaLayoutDetector.detectFromName("demo_HSBS_movie.mkv"))
        assertEquals(VideoProjectionMode.TOP_BOTTOM_3D, CinemaLayoutDetector.detectFromName("clip_OU3D.mp4"))
        assertEquals(VideoProjectionMode.FLAT_2D, CinemaLayoutDetector.detectFromName("vacation.mp4"))
    }
}
