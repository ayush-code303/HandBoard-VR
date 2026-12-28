package com.handboardvr.app.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3) = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 0f, -1f)
    }
}

data class RayHit(
    val distance: Float,
    val point: Vec3,
    val u: Float,
    val v: Float
)

object Math3D {
    /**
     * Converts yaw (around Y, radians, 0 looking at -Z) and pitch (around X, radians)
     * into a normalized forward direction vector.
     */
    fun directionFromAngles(yawRad: Float, pitchRad: Float): Vec3 {
        val cosP = cos(pitchRad)
        return Vec3(
            x = sin(yawRad) * cosP,
            y = sin(pitchRad),
            z = -cos(yawRad) * cosP
        ).normalized()
    }

    /**
     * Intersects a ray with an oriented finite quad centered at [center] with width [width],
     * height [height], facing opposite [normal], using basis vectors [right] and [up].
     * Returns UV in [0..1] (top-left origin: u=0 left, v=0 top) or null on miss.
     */
    fun intersectRayQuad(
        rayOrigin: Vec3,
        rayDir: Vec3,
        center: Vec3,
        normal: Vec3,
        right: Vec3,
        up: Vec3,
        width: Float,
        height: Float
    ): RayHit? {
        val denom = rayDir.dot(normal)
        if (abs(denom) < 1e-5f) return null
        val t = (center - rayOrigin).dot(normal) / denom
        if (t <= 0.05f || t > 60f) return null
        val hit = rayOrigin + rayDir * t
        val rel = hit - center
        val localX = rel.dot(right)
        val localY = rel.dot(up)
        val halfW = width * 0.5f
        val halfH = height * 0.5f
        if (abs(localX) > halfW || abs(localY) > halfH) return null
        val u = (localX / width) + 0.5f
        val v = 0.5f - (localY / height)
        return RayHit(t, hit, u.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
    }

    /**
     * Computes Brown-Conrady barrel distortion radial scale factor.
     */
    fun barrelScale(radiusSq: Float, k1: Float, k2: Float): Float {
        return 1.0f + k1 * radiusSq + k2 * radiusSq * radiusSq
    }

    /**
     * Exponential smoothing factor for variable frame deltas.
     */
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

    fun clampAngle(angle: Float, limit: Float): Float = angle.coerceIn(-limit, limit)
}
