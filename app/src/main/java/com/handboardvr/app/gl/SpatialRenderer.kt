package com.handboardvr.app.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.handboardvr.app.core.DisplayMode
import com.handboardvr.app.core.SpaceEnvironment
import com.handboardvr.app.core.Vec3
import com.handboardvr.app.game.AirPaintEngine
import com.handboardvr.app.game.BladeFlowEngine
import com.handboardvr.app.spatial.SpatialWindow
import com.handboardvr.app.tracking.HandState
import com.handboardvr.app.tracking.HeadPose
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicInteger
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dual-mode OpenGL ES 3.0 spatial VR renderer:
 * - Stereoscopic side-by-side VR with IPD offset, Brown-Conrady barrel distortion & RCAS sharpening
 * - Upright, aspect-correct back-camera passthrough with automatic + manual 90° rotation fix
 * - Mixed Reality immersion blend (0% room -> 50% MR blend -> 100% virtual Space)
 * - Floating 3D stereoscopic windows & dock rendered in BOTH eyes
 * - Glowing radial Gaze-Dwell progress ring around the reticle (works with zero controller!)
 * - 3D Air Paint glowing neon ribbons + BladeFlow riverside katana game
 */
class SpatialRenderer(
    private val headPoseProvider: () -> HeadPose,
    private val handStateProvider: () -> HandState,
    private val windowsProvider: () -> List<SpatialWindow>,
    private val bladeFlowProvider: () -> BladeFlowEngine,
    private val airPaintProvider: () -> AirPaintEngine,
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit,
    private val onFrameStats: (fps: Float) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var displayMode: DisplayMode = DisplayMode.VR_STEREO
    @Volatile var environment: SpaceEnvironment = SpaceEnvironment.PASSTHROUGH
    @Volatile var immersionBlend: Float = 0.0f
    @Volatile var ipdOffset: Float = 0.0f
    @Volatile var distortionK1: Float = 0.22f
    @Volatile var distortionK2: Float = 0.06f
    @Volatile var sharpeningEnabled: Boolean = true
    @Volatile var bladeFlowActive: Boolean = false
    @Volatile var airPaintActive: Boolean = false
    @Volatile var calibrationMode: Boolean = false
    @Volatile var gazeActive: Boolean = true
    @Volatile var reticleHighlight: Boolean = false
    @Volatile var gazeDwellProgress: Float = 0f

    // Camera orientation & aspect correction
    @Volatile var cameraRelativeRotationDeg: Int = 0
    @Volatile var cameraRotationOverrideDeg: Int = -1 // -1 = Auto
    @Volatile var displayRotation: Int = android.view.Surface.ROTATION_90
    @Volatile var cameraBufferWidth: Int = 1280
    @Volatile var cameraBufferHeight: Int = 720
    @Volatile var lastAppliedCameraDeg: Int = 270
        private set

    private var surfaceWidth = 1280
    private var surfaceHeight = 720

    private lateinit var oesShader: ShaderProgram
    private lateinit var skyShader: ShaderProgram
    private lateinit var quadShader: ShaderProgram
    private lateinit var colorShader: ShaderProgram
    private lateinit var hudShader: ShaderProgram

    private lateinit var fullQuadBuf: FloatBuffer
    private lateinit var unitQuadBuf: FloatBuffer
    private lateinit var lineBuf: FloatBuffer

    private var cameraTexId = 0
    private var cameraTexture: SurfaceTexture? = null
    private val stMatrix = FloatArray(16)
    private var frameAvailable = false

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)

    private val windowTexIds = mutableMapOf<String, Int>()
    private val windowTexDirty = mutableSetOf<String>()

    private var startTimeNs = System.nanoTime()
    private val frameCounter = AtomicInteger(0)
    private var lastFpsCheckNs = System.nanoTime()

    private var hudOverlayTexId = 0
    private val hudBitmap = Bitmap.createBitmap(640, 128, Bitmap.Config.ARGB_8888)
    private val hudCanvas = Canvas(hudBitmap)
    private val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hudDirty = true
    private var hudStatusText = "HandBoard VR Ready"

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.043f, 0.067f, 0.125f, 1.0f)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        Matrix.setIdentityM(stMatrix, 0)

        fullQuadBuf = createFloatBuffer(
            floatArrayOf(
                -1f, -1f, 0f, 0f,
                 1f, -1f, 1f, 0f,
                -1f,  1f, 0f, 1f,
                 1f,  1f, 1f, 1f
            )
        )
        unitQuadBuf = createFloatBuffer(
            floatArrayOf(
                -0.5f, -0.5f, 0f, 0f, 1f,
                 0.5f, -0.5f, 0f, 1f, 1f,
                -0.5f,  0.5f, 0f, 0f, 0f,
                 0.5f,  0.5f, 0f, 1f, 0f
            )
        )
        lineBuf = ByteBuffer.allocateDirect(512 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        initShaders()
        initCameraTexture()
        hudOverlayTexId = createBitmapTexture(hudBitmap)
        startTimeNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
    }

    fun markWindowDirty(id: String) {
        synchronized(windowTexDirty) { windowTexDirty.add(id) }
    }

    fun updateHudText(text: String) {
        hudStatusText = text
        hudDirty = true
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowNs = System.nanoTime()
        val elapsedSec = (nowNs - startTimeNs) / 1_000_000_000f

        frameCounter.incrementAndGet()
        if (nowNs - lastFpsCheckNs >= 1_000_000_000L) {
            val fps = frameCounter.getAndSet(0) * 1_000_000_000f / (nowNs - lastFpsCheckNs)
            lastFpsCheckNs = nowNs
            onFrameStats(fps)
        }

        synchronized(this) {
            if (frameAvailable) {
                cameraTexture?.updateTexImage()
                cameraTexture?.getTransformMatrix(stMatrix)
                frameAvailable = false
            }
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val pose = headPoseProvider()
        val hand = handStateProvider()

        if (bladeFlowActive) {
            bladeFlowProvider().step(0.016f, hand)
        }

        val isStereo = displayMode == DisplayMode.VR_STEREO
        val eyeCount = if (isStereo) 2 else 1
        val eyeWidth = if (isStereo) surfaceWidth / 2 else surfaceWidth

        for (eye in 0 until eyeCount) {
            val xOffset = if (isStereo) eye * eyeWidth else 0
            GLES30.glViewport(xOffset, 0, eyeWidth, surfaceHeight)
            val eyeSign = if (isStereo) (if (eye == 0) -1f else 1f) else 0f
            val aspect = eyeWidth.toFloat() / surfaceHeight.toFloat()
            val ipdShift = eyeSign * (0.032f + ipdOffset * 0.08f)

            renderEye(
                eyeSign = eyeSign,
                eyeWidth = eyeWidth,
                ipdShift = ipdShift,
                aspect = aspect,
                pose = pose,
                hand = hand,
                timeSec = elapsedSec,
                applyBarrel = isStereo
            )
        }
    }

    private fun renderEye(
        eyeSign: Float,
        eyeWidth: Int,
        ipdShift: Float,
        aspect: Float,
        pose: HeadPose,
        hand: HandState,
        timeSec: Float,
        applyBarrel: Boolean
    ) {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)

        if (bladeFlowActive) {
            drawProceduralSpace(SpaceEnvironment.SUNRISE_LAKE.ordinal, pose.yawRad, pose.pitchRad, timeSec, applyBarrel, 1.0f)
        } else {
            val blend = if (environment == SpaceEnvironment.PASSTHROUGH) 0f else immersionBlend.coerceIn(0f, 1f)
            if (blend < 0.99f) {
                drawCameraBackground(eyeSign, eyeWidth, applyBarrel)
            }
            if (environment != SpaceEnvironment.PASSTHROUGH && blend > 0.01f) {
                drawProceduralSpace(environment.ordinal, pose.yawRad, pose.pitchRad, timeSec, applyBarrel, blend)
            }
        }

        Matrix.perspectiveM(projMatrix, 0, 74f, aspect, 0.1f, 80f)
        Matrix.setIdentityM(viewMatrix, 0)
        Matrix.rotateM(viewMatrix, 0, -Math.toDegrees(pose.pitchRad.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(viewMatrix, 0, -Math.toDegrees(pose.yawRad.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.translateM(viewMatrix, 0, -ipdShift, -1.6f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        if (bladeFlowActive) {
            drawBladeFlowScene(bladeFlowProvider(), hand, timeSec)
        } else {
            if (environment != SpaceEnvironment.PASSTHROUGH && immersionBlend > 0.15f) {
                drawStandingFloorGrid(vpMatrix, timeSec, immersionBlend)
            }
            drawAirPaintStrokes(airPaintProvider())
            drawSpatialWindows(windowsProvider())
        }

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)

        if (hand.detected && hand.confidenceValid) {
            drawHandSkeleton(hand, eyeSign)
        }

        if (calibrationMode) {
            drawCalibrationCrosshairs(eyeSign, timeSec)
        } else if (gazeActive) {
            drawReticle(eyeSign, aspect, reticleHighlight || hand.isPinching, gazeDwellProgress)
        }

        if (hudDirty) {
            redrawHudOverlay()
            hudDirty = false
        }
        drawHudChip(eyeSign)
    }

    private fun drawCameraBackground(eyeSign: Float, eyeWidth: Int, applyBarrel: Boolean) {
        val rotDeg = resolveCameraRotationDeg(displayRotation, cameraRelativeRotationDeg, cameraRotationOverrideDeg)
        lastAppliedCameraDeg = rotDeg
        val rotRad = (rotDeg * PI / 180.0).toFloat()

        // Aspect-ratio cover crop so objects keep realistic proportions in both stereo and mono
        val isSwapped = rotDeg == 90 || rotDeg == 270
        val camW = (if (isSwapped) cameraBufferHeight else cameraBufferWidth).toFloat().coerceAtLeast(1f)
        val camH = (if (isSwapped) cameraBufferWidth else cameraBufferHeight).toFloat().coerceAtLeast(1f)
        val camAspect = camW / camH
        val eyeAspect = eyeWidth.toFloat() / surfaceHeight.toFloat().coerceAtLeast(1f)
        val scaleX: Float
        val scaleY: Float
        if (eyeAspect > camAspect) {
            scaleX = 1.0f
            scaleY = camAspect / eyeAspect
        } else {
            scaleX = eyeAspect / camAspect
            scaleY = 1.0f
        }

        oesShader.use()
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES30.glUniform1i(oesShader.uniform("uTex"), 0)
        GLES30.glUniformMatrix4fv(oesShader.uniform("uStMatrix"), 1, false, stMatrix, 0)
        GLES30.glUniform1f(oesShader.uniform("uK1"), if (applyBarrel) distortionK1 else 0f)
        GLES30.glUniform1f(oesShader.uniform("uK2"), if (applyBarrel) distortionK2 else 0f)
        GLES30.glUniform1f(oesShader.uniform("uSharpen"), if (sharpeningEnabled) 0.42f else 0f)
        GLES30.glUniform1f(oesShader.uniform("uEyeOffset"), eyeSign * ipdOffset * 0.16f)
        GLES30.glUniform1f(oesShader.uniform("uExtraRotRad"), rotRad)
        GLES30.glUniform2f(oesShader.uniform("uAspectScale"), scaleX, scaleY)

        fullQuadBuf.position(0)
        val aPos = GLES30.glGetAttribLocation(oesShader.id, "aPos")
        val aUv = GLES30.glGetAttribLocation(oesShader.id, "aUv")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glEnableVertexAttribArray(aUv)
        GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 16, fullQuadBuf)
        fullQuadBuf.position(2)
        GLES30.glVertexAttribPointer(aUv, 2, GLES30.GL_FLOAT, false, 16, fullQuadBuf)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glDisableVertexAttribArray(aUv)
    }

    private fun drawProceduralSpace(
        envIndex: Int,
        yaw: Float,
        pitch: Float,
        timeSec: Float,
        applyBarrel: Boolean,
        alpha: Float
    ) {
        skyShader.use()
        GLES30.glUniform1i(skyShader.uniform("uEnv"), envIndex)
        GLES30.glUniform1f(skyShader.uniform("uYaw"), yaw)
        GLES30.glUniform1f(skyShader.uniform("uPitch"), pitch)
        GLES30.glUniform1f(skyShader.uniform("uTime"), timeSec)
        GLES30.glUniform1f(skyShader.uniform("uK1"), if (applyBarrel) distortionK1 * 0.5f else 0f)
        GLES30.glUniform1f(skyShader.uniform("uAlpha"), alpha.coerceIn(0f, 1f))

        fullQuadBuf.position(0)
        val aPos = GLES30.glGetAttribLocation(skyShader.id, "aPos")
        val aUv = GLES30.glGetAttribLocation(skyShader.id, "aUv")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glEnableVertexAttribArray(aUv)
        GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 16, fullQuadBuf)
        fullQuadBuf.position(2)
        GLES30.glVertexAttribPointer(aUv, 2, GLES30.GL_FLOAT, false, 16, fullQuadBuf)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glDisableVertexAttribArray(aUv)
    }

    private fun drawStandingFloorGrid(vp: FloatArray, timeSec: Float, blend: Float) {
        colorShader.use()
        GLES30.glUniformMatrix4fv(colorShader.uniform("uMvp"), 1, false, vp, 0)
        val alpha = (0.18f + 0.03f * sin(timeSec * 0.8f)) * blend
        GLES30.glUniform4f(colorShader.uniform("uColor"), 0.22f, 0.74f, 0.97f, alpha)

        val coords = ArrayList<Float>()
        val half = 12f
        for (i in -6..6) {
            val v = i * 2f
            coords.addAll(listOf(-half, 0f, v, half, 0f, v))
            coords.addAll(listOf(v, 0f, -half, v, 0f, half))
        }
        val arr = coords.toFloatArray()
        val fb = createFloatBuffer(arr)
        val aPos = GLES30.glGetAttribLocation(colorShader.id, "aPos")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 12, fb)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, arr.size / 3)
        GLES30.glDisableVertexAttribArray(aPos)
    }

    private fun drawAirPaintStrokes(engine: AirPaintEngine) {
        val snapshot = synchronized(engine.strokes) { engine.strokes.toList() }
        if (snapshot.isEmpty()) return
        colorShader.use()
        val uMvp = colorShader.uniform("uMvp")
        val uColor = colorShader.uniform("uColor")
        GLES30.glUniformMatrix4fv(uMvp, 1, false, vpMatrix, 0)
        val aPos = GLES30.glGetAttribLocation(colorShader.id, "aPos")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glLineWidth(8f)
        for (stroke in snapshot) {
            if (stroke.points.size < 2) continue
            val verts = FloatArray(stroke.points.size * 3)
            stroke.points.forEachIndexed { idx, p ->
                verts[idx * 3] = p.x
                verts[idx * 3 + 1] = p.y
                verts[idx * 3 + 2] = p.z
            }
            val fb = createFloatBuffer(verts)
            GLES30.glUniform4f(uColor, stroke.colorRgb[0], stroke.colorRgb[1], stroke.colorRgb[2], 0.96f)
            GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 12, fb)
            GLES30.glDrawArrays(GLES30.GL_LINE_STRIP, 0, stroke.points.size)
        }
        GLES30.glDisableVertexAttribArray(aPos)
    }

    private fun drawSpatialWindows(windows: List<SpatialWindow>) {
        quadShader.use()
        val uMvp = quadShader.uniform("uMvp")
        val uAlpha = quadShader.uniform("uAlpha")
        val uCurved = quadShader.uniform("uCurved")
        val uBorder = quadShader.uniform("uFocused")

        for (win in windows) {
            if (!win.visible) continue
            val texId = ensureWindowTexture(win)
            if (texId == 0) continue

            drawWindowQuad(
                win.position + Vec3(0f, -0.04f, -0.045f), win.yawDeg,
                win.width * 1.03f, win.height * 1.05f, texId, 0.22f, win.curved, false,
                uMvp, uAlpha, uCurved, uBorder
            )
            drawWindowQuad(
                win.position + Vec3(0f, 0f, -0.02f), win.yawDeg,
                win.width + 0.025f, win.height + 0.025f, texId, 0.55f, win.curved, win.focused,
                uMvp, uAlpha, uCurved, uBorder
            )
            drawWindowQuad(
                win.position, win.yawDeg,
                win.width, win.height, texId, 0.97f, win.curved, win.focused,
                uMvp, uAlpha, uCurved, uBorder
            )
        }
    }

    private fun drawWindowQuad(
        position: Vec3, yawDeg: Float, width: Float, height: Float,
        texId: Int, alpha: Float, curved: Boolean, focused: Boolean,
        uMvp: Int, uAlpha: Int, uCurved: Int, uBorder: Int
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, position.x, position.y, position.z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, width, height, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniform1f(uAlpha, alpha)
        GLES30.glUniform1f(uCurved, if (curved) 1f else 0f)
        GLES30.glUniform1f(uBorder, if (focused) 1f else 0f)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glUniform1i(quadShader.uniform("uTex"), 0)

        val aPos = GLES30.glGetAttribLocation(quadShader.id, "aPos")
        val aUv = GLES30.glGetAttribLocation(quadShader.id, "aUv")
        unitQuadBuf.position(0)
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glEnableVertexAttribArray(aUv)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 20, unitQuadBuf)
        unitQuadBuf.position(3)
        GLES30.glVertexAttribPointer(aUv, 2, GLES30.GL_FLOAT, false, 20, unitQuadBuf)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glDisableVertexAttribArray(aUv)
    }

    private fun drawBladeFlowScene(engine: BladeFlowEngine, hand: HandState, timeSec: Float) {
        colorShader.use()
        val uMvp = colorShader.uniform("uMvp")
        val uColor = colorShader.uniform("uColor")

        drawWireBox(Vec3(-1.35f, 1.55f, -3.5f), 0.14f, 2.5f, 0.14f, floatArrayOf(0.45f, 0.28f, 0.16f, 0.9f), uMvp, uColor)
        drawWireBox(Vec3(1.35f, 1.55f, -3.5f), 0.14f, 2.5f, 0.14f, floatArrayOf(0.45f, 0.28f, 0.16f, 0.9f), uMvp, uColor)
        drawWireBox(Vec3(0f, 2.85f, -3.5f), 3.1f, 0.18f, 0.18f, floatArrayOf(0.55f, 0.34f, 0.18f, 0.9f), uMvp, uColor)

        for (block in engine.blocks) {
            val col = if (block.isCyan) floatArrayOf(0.22f, 0.74f, 0.97f, 0.92f) else floatArrayOf(0.98f, 0.44f, 0.52f, 0.92f)
            drawWireBox(block.position, block.size, block.size, block.size, col, uMvp, uColor)
        }
        for (part in engine.splitParticles) {
            val col = if (part.isCyan) floatArrayOf(0.45f, 0.90f, 1.0f, part.life) else floatArrayOf(1.0f, 0.62f, 0.68f, part.life)
            drawWireBox(part.position, 0.22f, 0.22f, 0.22f, col, uMvp, uColor)
        }

        val bx = (hand.pointerX - 0.5f) * 2.2f
        val by = 1.45f - (hand.pointerY - 0.5f) * 1.4f
        val glow = if (hand.isFist || hand.isPinching) 1.0f else 0.72f
        drawWireBox(Vec3(bx, by + 0.35f, -1.35f), 0.035f, 0.85f, 0.035f, floatArrayOf(0.22f, 0.92f, 1.0f, glow), uMvp, uColor)

        if (engine.bladeTrail.size >= 2) {
            val trailVerts = FloatArray(engine.bladeTrail.size * 3)
            engine.bladeTrail.forEachIndexed { idx, p ->
                trailVerts[idx * 3] = p.x
                trailVerts[idx * 3 + 1] = p.y
                trailVerts[idx * 3 + 2] = p.z
            }
            val fb = createFloatBuffer(trailVerts)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, vpMatrix, 0)
            GLES30.glUniform4f(uColor, 0.38f, 0.95f, 1.0f, 0.75f + 0.2f * sin(timeSec * 8f))
            val aPos = GLES30.glGetAttribLocation(colorShader.id, "aPos")
            GLES30.glEnableVertexAttribArray(aPos)
            GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 12, fb)
            GLES30.glLineWidth(6f)
            GLES30.glDrawArrays(GLES30.GL_LINE_STRIP, 0, engine.bladeTrail.size)
            GLES30.glDisableVertexAttribArray(aPos)
        }
    }

    private fun drawWireBox(
        pos: Vec3, sx: Float, sy: Float, sz: Float,
        color: FloatArray, uMvp: Int, uColor: Int
    ) {
        val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
        val v = floatArrayOf(
            -hx,-hy, hz,  hx,-hy, hz,  hx,-hy, hz,  hx, hy, hz,
             hx, hy, hz, -hx, hy, hz, -hx, hy, hz, -hx,-hy, hz,
            -hx,-hy,-hz,  hx,-hy,-hz,  hx,-hy,-hz,  hx, hy,-hz,
             hx, hy,-hz, -hx, hy,-hz, -hx, hy,-hz, -hx,-hy,-hz,
            -hx,-hy, hz, -hx,-hy,-hz,  hx,-hy, hz,  hx,-hy,-hz,
             hx, hy, hz,  hx, hy,-hz, -hx, hy, hz, -hx, hy,-hz
        )
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, pos.x, pos.y, pos.z)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniform4f(uColor, color[0], color[1], color[2], color[3])
        val fb = createFloatBuffer(v)
        val aPos = GLES30.glGetAttribLocation(colorShader.id, "aPos")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 12, fb)
        GLES30.glLineWidth(4f)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, v.size / 3)
        GLES30.glDisableVertexAttribArray(aPos)
    }

    private fun drawHandSkeleton(hand: HandState, eyeSign: Float) {
        if (hand.landmarks.size < 21) return
        val bones = intArrayOf(
            0,1, 1,2, 2,3, 3,4,
            0,5, 5,6, 6,7, 7,8,
            5,9, 9,10, 10,11, 11,12,
            9,13, 13,14, 14,15, 15,16,
            13,17, 17,18, 18,19, 19,20, 0,17
        )
        lineBuf.clear()
        for (idx in bones) {
            val pt = hand.landmarks[idx]
            val nx = (pt.x * 2f - 1f) + eyeSign * ipdOffset * 0.1f
            val ny = 1f - pt.y * 2f
            lineBuf.put(nx).put(ny).put(0f)
        }
        lineBuf.flip()
        colorShader.use()
        val identity = FloatArray(16)
        Matrix.setIdentityM(identity, 0)
        GLES30.glUniformMatrix4fv(colorShader.uniform("uMvp"), 1, false, identity, 0)
        if (hand.isPinching) {
            GLES30.glUniform4f(colorShader.uniform("uColor"), 0.2f, 0.96f, 0.72f, 0.95f)
        } else {
            GLES30.glUniform4f(colorShader.uniform("uColor"), 0.22f, 0.74f, 0.97f, 0.78f)
        }
        val aPos = GLES30.glGetAttribLocation(colorShader.id, "aPos")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 12, lineBuf)
        GLES30.glLineWidth(3f)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, bones.size)
        GLES30.glDisableVertexAttribArray(aPos)
    }

    private fun drawReticle(eyeSign: Float, aspect: Float, active: Boolean, dwellProgress: Float) {
        val segs = 28
        val rx = if (active) 0.026f else 0.020f
        val ry = rx * aspect
        val shiftX = eyeSign * ipdOffset * 0.12f

        colorShader.use()
        val id = FloatArray(16)
        Matrix.setIdentityM(id, 0)
        GLES30.glUniformMatrix4fv(colorShader.uniform("uMvp"), 1, false, id, 0)

        // Base reticle ring
        lineBuf.clear()
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * 2f * PI.toFloat()
            lineBuf.put(cos(a) * rx + shiftX).put(sin(a) * ry).put(0f)
        }
        lineBuf.flip()
        if (active) {
            GLES30.glUniform4f(colorShader.uniform("uColor"), 0.20f, 0.95f, 0.65f, 0.95f)
        } else {
            GLES30.glUniform4f(colorShader.uniform("uColor"), 0.22f, 0.74f, 0.97f, 0.85f)
        }
        val aPos = GLES30.glGetAttribLocation(colorShader.id, "aPos")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 12, lineBuf)
        GLES30.glLineWidth(3.5f)
        GLES30.glDrawArrays(GLES30.GL_LINE_STRIP, 0, segs + 1)

        // Glowing Gaze-Dwell progress arc (hands-free click indicator in BOTH eyes!)
        if (dwellProgress > 0.02f) {
            val arcSegs = (segs * dwellProgress.coerceIn(0f, 1f)).toInt().coerceAtLeast(1)
            val arx = rx * 1.65f
            val ary = ry * 1.65f
            lineBuf.clear()
            for (i in 0..arcSegs) {
                val a = (PI / 2.0).toFloat() - (i.toFloat() / segs) * 2f * PI.toFloat()
                lineBuf.put(cos(a) * arx + shiftX).put(sin(a) * ary).put(0f)
            }
            lineBuf.flip()
            GLES30.glUniform4f(colorShader.uniform("uColor"), 0.20f, 0.96f, 0.72f, 1.0f)
            GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 12, lineBuf)
            GLES30.glLineWidth(6.5f)
            GLES30.glDrawArrays(GLES30.GL_LINE_STRIP, 0, arcSegs + 1)
        }
        GLES30.glDisableVertexAttribArray(aPos)
    }

    private fun drawCalibrationCrosshairs(eyeSign: Float, timeSec: Float) {
        val drift = sin(timeSec * 1.4f) * 0.08f * eyeSign
        val cx = drift + eyeSign * ipdOffset * 0.5f
        val cross = floatArrayOf(
            cx - 0.12f, 0f, 0f,  cx + 0.12f, 0f, 0f,
            cx, -0.18f, 0f,      cx, 0.18f, 0f
        )
        val fb = createFloatBuffer(cross)
        colorShader.use()
        val id = FloatArray(16)
        Matrix.setIdentityM(id, 0)
        GLES30.glUniformMatrix4fv(colorShader.uniform("uMvp"), 1, false, id, 0)
        GLES30.glUniform4f(colorShader.uniform("uColor"), 0.22f, 0.95f, 0.75f, 0.95f)
        val aPos = GLES30.glGetAttribLocation(colorShader.id, "aPos")
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glVertexAttribPointer(aPos, 3, GLES30.GL_FLOAT, false, 12, fb)
        GLES30.glLineWidth(5f)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, 4)
        GLES30.glDisableVertexAttribArray(aPos)
    }

    private fun redrawHudOverlay() {
        hudBitmap.eraseColor(Color.TRANSPARENT)
        hudPaint.color = Color.argb(200, 11, 17, 32)
        hudCanvas.drawRoundRect(RectF(10f, 18f, 630f, 110f), 42f, 42f, hudPaint)
        hudPaint.style = Paint.Style.STROKE
        hudPaint.strokeWidth = 3f
        hudPaint.color = Color.argb(175, 56, 189, 248)
        hudCanvas.drawRoundRect(RectF(10f, 18f, 630f, 110f), 42f, 42f, hudPaint)
        hudPaint.style = Paint.Style.FILL
        hudPaint.color = Color.rgb(248, 250, 252)
        hudPaint.textSize = 24f
        hudPaint.textAlign = Paint.Align.CENTER
        hudCanvas.drawText(hudStatusText.take(44), 320f, 72f, hudPaint)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hudOverlayTexId)
        GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, hudBitmap)
    }

    private fun drawHudChip(eyeSign: Float) {
        hudShader.use()
        GLES30.glUniform1f(hudShader.uniform("uShiftX"), eyeSign * ipdOffset * 0.1f)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, hudOverlayTexId)
        GLES30.glUniform1i(hudShader.uniform("uTex"), 0)
        val aPos = GLES30.glGetAttribLocation(hudShader.id, "aPos")
        val aUv = GLES30.glGetAttribLocation(hudShader.id, "aUv")
        fullQuadBuf.position(0)
        GLES30.glEnableVertexAttribArray(aPos)
        GLES30.glEnableVertexAttribArray(aUv)
        GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 16, fullQuadBuf)
        fullQuadBuf.position(2)
        GLES30.glVertexAttribPointer(aUv, 2, GLES30.GL_FLOAT, false, 16, fullQuadBuf)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(aPos)
        GLES30.glDisableVertexAttribArray(aUv)
    }

    private fun ensureWindowTexture(win: SpatialWindow): Int {
        val bmp = win.renderSnapshot()
        var texId = windowTexIds[win.id] ?: 0
        if (texId == 0) {
            texId = createBitmapTexture(bmp)
            windowTexIds[win.id] = texId
            return texId
        }
        val dirty = synchronized(windowTexDirty) { windowTexDirty.remove(win.id) }
        if (dirty || win.consumeDirtyFlag()) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        }
        return texId
    }

    private fun createBitmapTexture(bmp: Bitmap): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        return ids[0]
    }

    private fun initCameraTexture() {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        cameraTexId = ids[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        val st = SurfaceTexture(cameraTexId)
        st.setOnFrameAvailableListener {
            synchronized(this) { frameAvailable = true }
        }
        cameraTexture = st
        onSurfaceTextureReady(st)
    }

    private fun initShaders() {
        oesShader = ShaderProgram(
            """
            #version 300 es
            in vec2 aPos;
            in vec2 aUv;
            out vec2 vUv;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vUv = aUv;
            }
            """.trimIndent(),
            """
            #version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision mediump float;
            uniform samplerExternalOES uTex;
            uniform mat4 uStMatrix;
            uniform float uK1;
            uniform float uK2;
            uniform float uSharpen;
            uniform float uEyeOffset;
            uniform float uExtraRotRad;
            uniform vec2 uAspectScale;
            in vec2 vUv;
            out vec4 fragColor;
            void main() {
                vec2 p = vUv - vec2(0.5 + uEyeOffset, 0.5);
                float r2 = dot(p, p);
                vec2 warped = p * (1.0 + uK1 * r2 + uK2 * r2 * r2);

                // Aspect-ratio cover scaling + upright camera rotation around center
                vec2 scaled = warped * uAspectScale;
                float cs = cos(uExtraRotRad);
                float sn = sin(uExtraRotRad);
                vec2 rot = vec2(
                    scaled.x * cs - scaled.y * sn,
                    scaled.x * sn + scaled.y * cs
                ) + 0.5;

                if (rot.x < 0.0 || rot.x > 1.0 || rot.y < 0.0 || rot.y > 1.0) {
                    fragColor = vec4(0.03, 0.05, 0.09, 1.0);
                    return;
                }
                vec2 uv = (uStMatrix * vec4(rot, 0.0, 1.0)).xy;
                vec3 c = texture(uTex, uv).rgb;
                if (uSharpen > 0.01) {
                    vec2 texel = vec2(1.0 / 960.0, 1.0 / 540.0);
                    vec3 blur = (
                        texture(uTex, uv + vec2(texel.x, 0.0)).rgb +
                        texture(uTex, uv - vec2(texel.x, 0.0)).rgb +
                        texture(uTex, uv + vec2(0.0, texel.y)).rgb +
                        texture(uTex, uv - vec2(0.0, texel.y)).rgb
                    ) * 0.25;
                    c = clamp(c + (c - blur) * uSharpen, 0.0, 1.0);
                }
                fragColor = vec4(c, 1.0);
            }
            """.trimIndent()
        )

        skyShader = ShaderProgram(
            """
            #version 300 es
            in vec2 aPos;
            in vec2 aUv;
            out vec2 vUv;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vUv = aUv;
            }
            """.trimIndent(),
            """
            #version 300 es
            precision mediump float;
            uniform int uEnv;
            uniform float uYaw;
            uniform float uPitch;
            uniform float uTime;
            uniform float uK1;
            uniform float uAlpha;
            in vec2 vUv;
            out vec4 fragColor;

            float hash(vec2 p) {
                return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
            }

            void main() {
                vec2 p = vUv - 0.5;
                float r2 = dot(p, p);
                vec2 uv = p * (1.0 + uK1 * r2) + 0.5;
                float y = clamp(uv.y + uPitch * 0.35, 0.0, 1.0);
                vec3 col;
                if (uEnv == 1) {
                    col = mix(vec3(0.04, 0.08, 0.18), vec3(0.01, 0.02, 0.06), smoothstep(0.35, 1.0, y));
                    vec2 starCell = floor((uv + vec2(uYaw * 0.18, 0.0)) * 90.0);
                    float s = hash(starCell);
                    if (s > 0.985 && y > 0.38) {
                        float twinkle = 0.5 + 0.5 * sin(uTime * 3.0 + s * 60.0);
                        col += vec3(0.75, 0.88, 1.0) * twinkle * 0.85;
                    }
                } else if (uEnv == 2) {
                    vec3 water = mix(vec3(0.08, 0.18, 0.26), vec3(0.42, 0.34, 0.32), smoothstep(0.0, 0.48, y));
                    vec3 sky = mix(vec3(0.98, 0.68, 0.42), vec3(0.24, 0.44, 0.68), smoothstep(0.48, 1.0, y));
                    col = y < 0.48 ? water : sky;
                } else if (uEnv == 3) {
                    col = mix(vec3(0.78, 0.85, 0.92), vec3(0.14, 0.20, 0.34), smoothstep(0.42, 1.0, y));
                    vec2 flake = floor(vec2(uv.x * 48.0 + sin(uTime + uv.y * 4.0) * 1.5, uv.y * 48.0 + uTime * 3.5));
                    if (hash(flake) > 0.992) col += vec3(0.7);
                } else if (uEnv == 4) {
                    vec3 sand = mix(vec3(0.28, 0.14, 0.14), vec3(0.72, 0.36, 0.24), smoothstep(0.0, 0.46, y));
                    vec3 sky = mix(vec3(0.96, 0.46, 0.36), vec3(0.22, 0.12, 0.32), smoothstep(0.46, 1.0, y));
                    col = y < 0.46 ? sand : sky;
                } else if (uEnv == 5) {
                    float v = 1.0 - smoothstep(0.0, 0.85, length(p * 1.3));
                    col = mix(vec3(0.015, 0.02, 0.035), vec3(0.06, 0.08, 0.13), v);
                } else {
                    col = mix(vec3(0.07, 0.11, 0.20), vec3(0.12, 0.18, 0.30), y);
                }
                fragColor = vec4(col, uAlpha);
            }
            """.trimIndent()
        )

        quadShader = ShaderProgram(
            """
            #version 300 es
            uniform mat4 uMvp;
            uniform float uCurved;
            in vec3 aPos;
            in vec2 aUv;
            out vec2 vUv;
            void main() {
                vec3 p = aPos;
                if (uCurved > 0.5) {
                    p.z += (p.x * p.x) * 0.26;
                }
                gl_Position = uMvp * vec4(p, 1.0);
                vUv = aUv;
            }
            """.trimIndent(),
            """
            #version 300 es
            precision mediump float;
            uniform sampler2D uTex;
            uniform float uAlpha;
            uniform float uFocused;
            in vec2 vUv;
            out vec4 fragColor;
            void main() {
                vec2 q = abs(vUv - 0.5) - vec2(0.46, 0.44);
                float d = length(max(q, 0.0));
                if (d > 0.04) discard;
                vec4 c = texture(uTex, vUv);
                float edge = smoothstep(0.025, 0.04, d);
                vec3 borderCol = uFocused > 0.5 ? vec3(0.22, 0.74, 0.97) : vec3(0.25, 0.35, 0.52);
                vec3 rgb = mix(c.rgb, borderCol, edge * 0.85);
                fragColor = vec4(rgb, c.a * uAlpha);
            }
            """.trimIndent()
        )

        colorShader = ShaderProgram(
            """
            #version 300 es
            uniform mat4 uMvp;
            in vec3 aPos;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
            """.trimIndent(),
            """
            #version 300 es
            precision mediump float;
            uniform vec4 uColor;
            out vec4 fragColor;
            void main() {
                fragColor = uColor;
            }
            """.trimIndent()
        )

        hudShader = ShaderProgram(
            """
            #version 300 es
            uniform float uShiftX;
            in vec2 aPos;
            in vec2 aUv;
            out vec2 vUv;
            void main() {
                vec2 pos = vec2(aPos.x * 0.56 + uShiftX, aPos.y * 0.075 + 0.80);
                gl_Position = vec4(pos, 0.0, 1.0);
                vUv = vec2(aUv.x, 1.0 - aUv.y);
            }
            """.trimIndent(),
            """
            #version 300 es
            precision mediump float;
            uniform sampler2D uTex;
            in vec2 vUv;
            out vec4 fragColor;
            void main() {
                fragColor = texture(uTex, vUv);
            }
            """.trimIndent()
        )
    }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }

    companion object {
        /**
         * Resolves the UV rotation (degrees) needed so rear-camera CameraX SurfaceTexture frames
         * render upright on a landscape VR display.
         * - Explicit user override (0, 90, 180, 270) always wins.
         * - In Auto mode (-1), applies 270° (-90° CW -> upright) for standard landscape (ROTATION_90)
         *   and 90° for reverse landscape (ROTATION_270).
         */
        fun resolveCameraRotationDeg(
            displayRotation: Int,
            relativeRotationDeg: Int,
            overrideDeg: Int
        ): Int {
            if (overrideDeg in listOf(0, 90, 180, 270)) return overrideDeg
            return when (displayRotation) {
                android.view.Surface.ROTATION_90 -> 270
                android.view.Surface.ROTATION_270 -> 90
                android.view.Surface.ROTATION_180 -> 180
                else -> ((relativeRotationDeg % 360) + 360) % 360
            }
        }
    }
}
