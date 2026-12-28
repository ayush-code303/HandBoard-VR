package com.handboardvr.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.handboardvr.app.HandBoardApp
import com.handboardvr.app.apps.CalculatorEvaluator
import com.handboardvr.app.apps.CinemaLayoutDetector
import com.handboardvr.app.apps.SmartOcrReader
import com.handboardvr.app.apps.VideoProjectionMode
import com.handboardvr.app.audio.SpatialAudioEngine
import com.handboardvr.app.core.DisplayMode
import com.handboardvr.app.core.Math3D
import com.handboardvr.app.core.SpaceEnvironment
import com.handboardvr.app.core.ThermalLevel
import com.handboardvr.app.core.Vec3
import com.handboardvr.app.core.ViewerPresets
import com.handboardvr.app.game.AirPaintEngine
import com.handboardvr.app.game.BladeFlowEngine
import com.handboardvr.app.gl.SpatialRenderer
import com.handboardvr.app.i18n.AppStrings
import com.handboardvr.app.input.ExternalInputManager
import com.handboardvr.app.keyboard.AirKeyboardView
import com.handboardvr.app.net.StubDesktopStreamClient
import com.handboardvr.app.recording.ScreenRecorder
import com.handboardvr.app.spatial.SpatialPanelButton
import com.handboardvr.app.spatial.SpatialWindow
import com.handboardvr.app.spatial.SpatialWindowManager
import com.handboardvr.app.tracking.CameraPipeline
import com.handboardvr.app.tracking.GazeDwellController
import com.handboardvr.app.tracking.GestureType
import com.handboardvr.app.tracking.HandState
import com.handboardvr.app.tracking.HandTrackerManager
import com.handboardvr.app.tracking.OpticalHeadTracker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Full-screen immersive Spatial VR / Handheld workspace.
 * - VR_STEREO mode: ALL docks, menus, and interactive controls render inside OpenGL ES 3.0
 *   for BOTH eyes! Controlled hands-free via Gaze-Dwell ring, Bare-Hand Pinch, Screen Tap,
 *   or Volume Keys (Vol+ = Select, Vol- = Home/Menu). Zero single-screen 2D dock clutter!
 * - HANDHELD_MONO mode: Full touchable 2D dock + interactive WebView/EditText/VideoView drawers.
 */
class SpatialActivity : AppCompatActivity() {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: SpatialRenderer
    private lateinit var headTracker: OpticalHeadTracker
    private lateinit var handTracker: HandTrackerManager
    private lateinit var cameraPipeline: CameraPipeline
    private lateinit var windowManager: SpatialWindowManager
    private lateinit var audioEngine: SpatialAudioEngine
    private lateinit var bladeFlow: BladeFlowEngine
    private lateinit var airPaint: AirPaintEngine
    private lateinit var gazeDwell: GazeDwellController
    private lateinit var ocrReader: SmartOcrReader
    private lateinit var screenRecorder: ScreenRecorder
    private lateinit var externalInput: ExternalInputManager
    private val desktopClient = StubDesktopStreamClient()

    private lateinit var rootFrame: FrameLayout
    private lateinit var appDrawer: FrameLayout
    private lateinit var monoDockScroll: View
    private var keyboardOverlay: AirKeyboardView? = null
    private var activeInputTarget: EditText? = null
    private var tts: TextToSpeech? = null
    private var selectedPhotoView: ImageView? = null
    private var activeCinemaView: VideoView? = null

    @Volatile private var currentHand: HandState = HandState()
    @Volatile private var hoveredWindowId: String? = null
    @Volatile private var hoveredButtonId: String? = null
    @Volatile private var airPaintDrawing: Boolean = false

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var touchMoved = false
    private var lastFps = 0f
    private val uiHandler = Handler(Looper.getMainLooper())
    private var tickRunnable: Runnable? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var lastDisplayRotation = Surface.ROTATION_90
    private var lastClockTickMs = 0L
    private var quickCalcExpr = "12 * 8"

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) activeInputTarget?.append("$spoken ")
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            activeCinemaView?.setVideoURI(it)
            activeCinemaView?.start()
            toast("Playing video (${CinemaLayoutDetector.detectFromName(it.toString()).label})")
        }
    }

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { selectedPhotoView?.setImageURI(it) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()

        val prefs = HandBoardApp.instance.prefs
        val strings = AppStrings.get(prefs.language)
        lastDisplayRotation = currentDisplayRotation()

        headTracker = OpticalHeadTracker(this).apply {
            mode = prefs.trackingMode
            sensitivity = prefs.headSensitivity
            displayRotation = lastDisplayRotation
        }
        windowManager = SpatialWindowManager().apply { initializeDefaultWorkspace() }
        audioEngine = SpatialAudioEngine().apply { enabled = prefs.soundEffectsEnabled }
        airPaint = AirPaintEngine()
        gazeDwell = GazeDwellController((prefs.gazeDwellSeconds * 1000f).toLong()).apply {
            enabled = prefs.gazeDwellEnabled
        }
        ocrReader = SmartOcrReader()
        screenRecorder = ScreenRecorder(this)
        tts = TextToSpeech(this) { }

        bladeFlow = BladeFlowEngine(
            onSlice = { score, combo ->
                audioEngine.playSliceSound(combo)
                if (score > prefs.bladeFlowHighScore) prefs.bladeFlowHighScore = score
                renderer.updateHudText("BladeFlow  Score: $score  •  ${combo}x")
            },
            onMiss = {
                renderer.updateHudText("BladeFlow  Score: ${bladeFlow.score}  •  Keep slicing!")
            }
        )

        handTracker = HandTrackerManager(this) { state ->
            currentHand = state
            if (state.confidenceValid) {
                runOnUiThread { handleHandGesture(state) }
            }
        }
        if (prefs.handTrackingEnabled) handTracker.init()

        externalInput = ExternalInputManager(
            onExternalInputDetected = { dev ->
                if (prefs.pauseHandOnExternalInput) {
                    handTracker.isPaused = true
                    renderer.updateHudText("$dev active • hand paused")
                }
            },
            onCursorMove = { dx, dy -> headTracker.applyTouchDelta(dx, dy) },
            onPrimaryClick = { triggerHoveredAction() },
            onSecondaryClick = {
                if (appDrawer.visibility == View.VISIBLE) closeAppDrawer()
                else showVrHubPanel()
            },
            onScroll = { dy ->
                hoveredWindowId?.let { windowManager.moveWindowDepth(it, dy * 2f) }
            },
            onRecenter = { recenterAll() }
        )

        cameraPipeline = CameraPipeline(
            context = this,
            lifecycleOwner = this,
            onLumaFrame = { y, w, h, stride ->
                headTracker.updateFromLumaFrame(y, w, h, stride)
            },
            onHandBitmap = { bmp, ts ->
                if (prefs.handTrackingEnabled && !handTracker.isPaused) {
                    handTracker.detectAsync(bmp, ts)
                }
            },
            minAnalysisIntervalMsProvider = {
                val pose = headTracker.getCurrentPose()
                val tg = HandBoardApp.instance.thermalGuardian
                val base = tg.level.analysisIntervalMs
                if (tg.isHeadStill(pose.deltaYaw, pose.deltaPitch)) base * tg.level.idleSkipFactor else base
            },
            onOrientationInfo = { rotDeg, bufW, bufH ->
                renderer.cameraRelativeRotationDeg = rotDeg
                renderer.cameraBufferWidth = bufW
                renderer.cameraBufferHeight = bufH
            }
        )

        // Track phone flips between ROTATION_90 and ROTATION_270 inside headsets
        val dm = getSystemService(DISPLAY_SERVICE) as DisplayManager
        displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                val rot = currentDisplayRotation()
                if (rot != lastDisplayRotation) {
                    lastDisplayRotation = rot
                    headTracker.displayRotation = rot
                    cameraPipeline.updateDisplayRotation(rot)
                }
            }
        }
        dm.registerDisplayListener(displayListener, uiHandler)

        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0B1120"))
        }

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            renderer = SpatialRenderer(
                headPoseProvider = {
                    val pose = headTracker.getCurrentPose()
                    windowManager.updateFollowWindows(pose.yawRad, pose.pitchRad)
                    pose
                },
                handStateProvider = { currentHand },
                windowsProvider = { windowManager.getAll() },
                bladeFlowProvider = { bladeFlow },
                airPaintProvider = { airPaint },
                onSurfaceTextureReady = { st: SurfaceTexture ->
                    runOnUiThread {
                        if (ContextCompat.checkSelfPermission(this@SpatialActivity, Manifest.permission.CAMERA)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            cameraPipeline.start(st, currentDisplayRotation())
                        }
                    }
                },
                onFrameStats = { fps -> lastFps = fps }
            )
            applyRendererPrefs()
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

            setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        lastTouchX = ev.x
                        lastTouchY = ev.y
                        touchMoved = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.x - lastTouchX
                        val dy = ev.y - lastTouchY
                        if (abs(dx) > 6f || abs(dy) > 6f) touchMoved = true
                        lastTouchX = ev.x
                        lastTouchY = ev.y
                        headTracker.applyTouchDelta(dx * 0.0045f, -dy * 0.0045f)
                    }
                    MotionEvent.ACTION_UP -> {
                        // Quick tap anywhere works like a Cardboard trigger button in VR mode!
                        if (!touchMoved) {
                            if (renderer.airPaintActive && hoveredButtonId == null) {
                                airPaintDrawing = !airPaintDrawing
                                if (!airPaintDrawing) airPaint.endStroke()
                                renderer.updateHudText(if (airPaintDrawing) "Air Paint: DRAWING (${airPaint.currentColorName})" else "Air Paint: Paused")
                            } else {
                                triggerHoveredAction()
                            }
                        }
                    }
                }
                true
            }
        }
        rootFrame.addView(glView)

        appDrawer = FrameLayout(this).apply {
            visibility = View.GONE
            setPadding(36, 28, 36, 98)
        }
        rootFrame.addView(appDrawer)

        monoDockScroll = buildMonoDock(strings)
        rootFrame.addView(monoDockScroll)
        syncUiVisibilityForDisplayMode()

        // Thermal Guardian listener
        HandBoardApp.instance.thermalGuardian.setListener { level ->
            runOnUiThread {
                when (level) {
                    ThermalLevel.WARM, ThermalLevel.HOT -> renderer.updateHudText(strings.thermalWarm)
                    ThermalLevel.CRITICAL -> {
                        if (prefs.thermalProtectionEnabled) {
                            toast(strings.thermalCritical)
                            finish()
                        }
                    }
                    else -> Unit
                }
            }
        }

        if (intent.getBooleanExtra("start_bladeflow", false)) {
            toggleBladeFlow(true)
        }

        // High-frequency gaze raycast + dwell timer loop (20 Hz, silky smooth ring!)
        tickRunnable = object : Runnable {
            override fun run() {
                updateGazeAndDwell()
                val now = System.currentTimeMillis()
                if (now - lastClockTickMs >= 950L) {
                    lastClockTickMs = now
                    if (!renderer.bladeFlowActive) {
                        val pose = headTracker.getCurrentPose()
                        val modeText = if (prefs.displayMode == DisplayMode.VR_STEREO) "VR" else "2D"
                        val rotText = if (prefs.cameraRotationOverrideDeg >= 0) "${prefs.cameraRotationOverrideDeg}°" else "Auto"
                        val rec = if (screenRecorder.isRecording) " • ●REC" else ""
                        renderer.updateHudText("$modeText • ${pose.sourceLabel} • Cam:$rotText • ${String.format("%.0f", lastFps)}fps$rec")
                    }
                }
                uiHandler.postDelayed(this, 50L)
            }
        }
        uiHandler.post(tickRunnable!!)

        setContentView(rootFrame)
    }

    private fun updateGazeAndDwell() {
        val prefs = HandBoardApp.instance.prefs
        if (prefs.displayMode == DisplayMode.HANDHELD_MONO && appDrawer.visibility == View.VISIBLE) {
            renderer.gazeDwellProgress = 0f
            return
        }
        if (renderer.bladeFlowActive) {
            renderer.gazeDwellProgress = 0f
            return
        }

        val pose = headTracker.getCurrentPose()

        // If Air Paint is actively drawing, stream 3D stroke points in front of gaze
        if (renderer.airPaintActive && (airPaintDrawing || currentHand.isPinching)) {
            val dir = Math3D.directionFromAngles(pose.yawRad, pose.pitchRad)
            val paintPt = Vec3(dir.x * 1.9f, 1.6f + dir.y * 1.9f, dir.z * 1.9f)
            airPaint.addPoint(paintPt)
        }

        val picked = windowManager.pickWindow(pose.yawRad, pose.pitchRad)
        if (picked == null) {
            hoveredWindowId = null
            hoveredButtonId = null
            renderer.reticleHighlight = false
            windowManager.updateHoveredButton(null, null)
            gazeDwell.update(null, System.currentTimeMillis())
            renderer.gazeDwellProgress = 0f
            return
        }

        val (win, hit) = picked
        val btn = win.hitButton(hit.u, hit.v)
        hoveredWindowId = win.id
        hoveredButtonId = btn?.id
        renderer.reticleHighlight = btn != null
        windowManager.updateHoveredButton(win.id, btn?.id)

        // Update dwell progress ring ONLY when hovering an actual interactive 3D button
        val triggered = gazeDwell.update(btn?.id, System.currentTimeMillis())
        renderer.gazeDwellProgress = if (btn != null) gazeDwell.progress else 0f
        if (triggered && btn != null) {
            audioEngine.playKeyClick()
            handleVrButtonAction(btn.id)
        }
    }

    private fun triggerHoveredAction() {
        val btnId = hoveredButtonId
        if (btnId != null) {
            audioEngine.playKeyClick()
            handleVrButtonAction(btnId)
            gazeDwell.reset()
            return
        }
        // Fallback: clicking empty window focuses it
        hoveredWindowId?.let { id ->
            windowManager.focusWindow(id)
            renderer.markWindowDirty(id)
        }
    }

    /**
     * Central router for ALL stereoscopic 3D dock & panel buttons (works with zero controller!).
     */
    private fun handleVrButtonAction(actionId: String) {
        val prefs = HandBoardApp.instance.prefs
        when {
            actionId == "dock:menu" || actionId == "hub:home" -> showVrHubPanel()
            actionId == "dock:spaces" || actionId == "hub:spaces" -> showVrSpacesPanel()
            actionId == "dock:paint" || actionId == "hub:paint" -> toggleAirPaintPanel(true)
            actionId == "dock:bladeflow" || actionId == "hub:bladeflow" -> toggleBladeFlow(!renderer.bladeFlowActive)
            actionId == "dock:calc" || actionId == "hub:calc" -> showVrCalculatorPanel()
            actionId == "dock:clock" -> showVrClockPanel()
            actionId == "dock:ocr" || actionId == "win:open_ocr" -> runVrOcrScan()
            actionId == "dock:cam_rot" || actionId == "hub:cam_rot" -> cycleCameraRotation()
            actionId == "dock:blend" -> cycleImmersionBlend()
            actionId == "dock:recenter" -> recenterAll()
            actionId == "dock:mono" -> switchDisplayMode(DisplayMode.HANDHELD_MONO)
            actionId == "dock:exit" -> finish()
            actionId == "hub:settings" -> showVrSettingsPanel()
            actionId == "win:open_browser_2d" -> {
                switchDisplayMode(DisplayMode.HANDHELD_MONO)
                openBrowserApp()
            }
            actionId == "win:open_notes_2d" -> {
                switchDisplayMode(DisplayMode.HANDHELD_MONO)
                openNotesApp()
            }
            actionId.startsWith("win:toggle_pin:") -> {
                val winId = actionId.removePrefix("win:toggle_pin:")
                val locked = windowManager.toggleWorldLock(winId)
                windowManager.toggleCurved(winId)
                renderer.markWindowDirty(winId)
                renderer.updateHudText(if (locked) "Pinned in room" else "Follows head")
            }
            actionId.startsWith("space:") -> {
                val envName = actionId.removePrefix("space:")
                val env = SpaceEnvironment.entries.find { it.name == envName } ?: return
                prefs.spaceEnvironment = env
                if (env != SpaceEnvironment.PASSTHROUGH && prefs.immersionBlend < 0.4f) {
                    prefs.immersionBlend = 1.0f
                }
                applyRendererPrefs()
                showVrSpacesPanel()
            }
            actionId.startsWith("blend:") -> {
                prefs.immersionBlend = actionId.removePrefix("blend:").toFloatOrNull() ?: 0f
                applyRendererPrefs()
                showVrSpacesPanel()
            }
            actionId == "paint:toggle_draw" -> {
                airPaintDrawing = !airPaintDrawing
                if (!airPaintDrawing) airPaint.endStroke()
                toggleAirPaintPanel(true)
            }
            actionId == "paint:color" -> {
                airPaint.nextColor()
                toggleAirPaintPanel(true)
            }
            actionId == "paint:undo" -> {
                airPaint.undo()
                toggleAirPaintPanel(true)
            }
            actionId == "paint:clear" -> {
                airPaint.clear()
                toggleAirPaintPanel(true)
            }
            actionId == "paint:exit" -> {
                renderer.airPaintActive = false
                airPaintDrawing = false
                airPaint.endStroke()
                showVrHubPanel()
            }
            actionId == "set:toggle_dwell" -> {
                prefs.gazeDwellEnabled = !prefs.gazeDwellEnabled
                gazeDwell.enabled = prefs.gazeDwellEnabled
                showVrSettingsPanel()
            }
            actionId == "set:toggle_sharpen" -> {
                prefs.sharpeningEnabled = !prefs.sharpeningEnabled
                applyRendererPrefs()
                showVrSettingsPanel()
            }
            actionId == "set:viewer_preset" -> {
                val all = ViewerPresets.all
                val idx = all.indexOfFirst { it.name == prefs.viewerPreset }
                val next = all[(idx + 1) % all.size]
                prefs.viewerPreset = next.name
                prefs.ipdOffset = next.ipdOffset
                prefs.distortionK1 = next.distortionK1
                prefs.distortionK2 = next.distortionK2
                applyRendererPrefs()
                showVrSettingsPanel()
            }
            actionId == "set:cam_rot" -> {
                cycleCameraRotation()
                showVrSettingsPanel()
            }
            actionId == "set:full_2d_settings" -> {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
            actionId.startsWith("calc:") -> {
                val tok = actionId.removePrefix("calc:")
                when (tok) {
                    "clr" -> quickCalcExpr = ""
                    "=" -> {
                        quickCalcExpr = CalculatorEvaluator.evaluate(quickCalcExpr).fold(
                            onSuccess = { CalculatorEvaluator.formatResult(it) },
                            onFailure = { "Error" }
                        )
                    }
                    else -> quickCalcExpr += tok
                }
                showVrCalculatorPanel()
            }
        }
    }

    private fun showVrHubPanel() {
        renderer.airPaintActive = false
        airPaintDrawing = false
        windowManager.setSidePanelsVisible(true)
        windowManager.showHubPanel("Stereo VR Ready • Gaze-Dwell ${if (gazeDwell.enabled) "ON" else "OFF"}")
        renderer.markWindowDirty("hub")
    }

    private fun showVrSpacesPanel() {
        val hub = windowManager.getById("hub") ?: return
        val prefs = HandBoardApp.instance.prefs
        hub.title = "Virtual Spaces & MR Blend"
        hub.bodyLines = listOf(
            "> Current: ${prefs.spaceEnvironment.displayName}",
            "Immersion Blend: ${(prefs.immersionBlend * 100).toInt()}%"
        )
        hub.buttons = listOf(
            SpatialPanelButton("space:PASSTHROUGH", "Room", 0.04f, 0.36f, 0.32f, 0.51f, prefs.spaceEnvironment == SpaceEnvironment.PASSTHROUGH),
            SpatialPanelButton("space:STARRY_OBSERVATORY", "Starry Sky", 0.36f, 0.36f, 0.64f, 0.51f, prefs.spaceEnvironment == SpaceEnvironment.STARRY_OBSERVATORY),
            SpatialPanelButton("space:SUNRISE_LAKE", "Lake", 0.68f, 0.36f, 0.96f, 0.51f, prefs.spaceEnvironment == SpaceEnvironment.SUNRISE_LAKE),
            SpatialPanelButton("space:SNOWY_PINES", "Snow", 0.04f, 0.54f, 0.32f, 0.69f, prefs.spaceEnvironment == SpaceEnvironment.SNOWY_PINES),
            SpatialPanelButton("space:DARK_CINEMA", "Cinema", 0.36f, 0.54f, 0.64f, 0.69f, prefs.spaceEnvironment == SpaceEnvironment.DARK_CINEMA),
            SpatialPanelButton("space:FOCUS_STUDIO", "Studio", 0.68f, 0.54f, 0.96f, 0.69f, prefs.spaceEnvironment == SpaceEnvironment.FOCUS_STUDIO),
            SpatialPanelButton("blend:0.0", "0% Room", 0.04f, 0.72f, 0.27f, 0.87f),
            SpatialPanelButton("blend:0.5", "50% MR", 0.30f, 0.72f, 0.53f, 0.87f),
            SpatialPanelButton("blend:1.0", "100% VR", 0.56f, 0.72f, 0.79f, 0.87f),
            SpatialPanelButton("hub:home", "Back", 0.82f, 0.72f, 0.96f, 0.87f, true)
        )
        hub.markDirty()
    }

    private fun toggleAirPaintPanel(active: Boolean) {
        renderer.airPaintActive = active
        val hub = windowManager.getById("hub") ?: return
        hub.title = "3D Air Paint"
        hub.bodyLines = listOf(
            "> Brush: ${airPaint.currentColorName}  •  Strokes: ${airPaint.strokes.size}",
            "Status: ${if (airPaintDrawing) "DRAWING (move head/hand!)" else "Paused — Tap or select Draw"}",
            "Pinch anywhere in mid-air to paint glowing ribbons"
        )
        hub.buttons = listOf(
            SpatialPanelButton("paint:toggle_draw", if (airPaintDrawing) "Pause" else "Start Draw", 0.04f, 0.54f, 0.34f, 0.70f, true),
            SpatialPanelButton("paint:color", "Color: ${airPaint.currentColorName}", 0.36f, 0.54f, 0.66f, 0.70f),
            SpatialPanelButton("paint:undo", "Undo", 0.68f, 0.54f, 0.96f, 0.70f),
            SpatialPanelButton("paint:clear", "Clear All", 0.04f, 0.73f, 0.48f, 0.88f),
            SpatialPanelButton("paint:exit", "Done / Home", 0.52f, 0.73f, 0.96f, 0.88f, true)
        )
        hub.markDirty()
    }

    private fun showVrSettingsPanel() {
        val hub = windowManager.getById("hub") ?: return
        val prefs = HandBoardApp.instance.prefs
        val rotLabel = if (prefs.cameraRotationOverrideDeg >= 0) "${prefs.cameraRotationOverrideDeg}°" else "Auto"
        hub.title = "VR Settings"
        hub.bodyLines = listOf(
            "> Camera Rotation: $rotLabel",
            "Viewer Preset: ${prefs.viewerPreset}",
            "Gaze-Dwell Auto Click: ${if (prefs.gazeDwellEnabled) "ON" else "OFF"}"
        )
        hub.buttons = listOf(
            SpatialPanelButton("set:cam_rot", "Cam Rot: $rotLabel", 0.04f, 0.48f, 0.48f, 0.66f, true),
            SpatialPanelButton("set:viewer_preset", "Lens: ${prefs.viewerPreset.take(10)}", 0.52f, 0.48f, 0.96f, 0.66f),
            SpatialPanelButton("set:toggle_dwell", "Dwell: ${if (prefs.gazeDwellEnabled) "ON" else "OFF"}", 0.04f, 0.69f, 0.34f, 0.87f),
            SpatialPanelButton("set:toggle_sharpen", "Sharp: ${if (prefs.sharpeningEnabled) "ON" else "OFF"}", 0.36f, 0.69f, 0.66f, 0.87f),
            SpatialPanelButton("hub:home", "Done", 0.68f, 0.69f, 0.96f, 0.87f, true)
        )
        hub.markDirty()
    }

    private fun showVrCalculatorPanel() {
        val hub = windowManager.getById("hub") ?: return
        hub.title = "Spatial Calculator"
        hub.bodyLines = listOf("> $quickCalcExpr")
        hub.buttons = listOf(
            SpatialPanelButton("calc:7", "7", 0.04f, 0.30f, 0.25f, 0.44f),
            SpatialPanelButton("calc:8", "8", 0.27f, 0.30f, 0.48f, 0.44f),
            SpatialPanelButton("calc:9", "9", 0.50f, 0.30f, 0.71f, 0.44f),
            SpatialPanelButton("calc:+", "+", 0.73f, 0.30f, 0.96f, 0.44f, true),
            SpatialPanelButton("calc:4", "4", 0.04f, 0.47f, 0.25f, 0.61f),
            SpatialPanelButton("calc:5", "5", 0.27f, 0.47f, 0.48f, 0.61f),
            SpatialPanelButton("calc:6", "6", 0.50f, 0.47f, 0.71f, 0.61f),
            SpatialPanelButton("calc:-", "-", 0.73f, 0.47f, 0.96f, 0.61f, true),
            SpatialPanelButton("calc:1", "1", 0.04f, 0.64f, 0.25f, 0.78f),
            SpatialPanelButton("calc:2", "2", 0.27f, 0.64f, 0.48f, 0.78f),
            SpatialPanelButton("calc:3", "3", 0.50f, 0.64f, 0.71f, 0.78f),
            SpatialPanelButton("calc:*", "×", 0.73f, 0.64f, 0.96f, 0.78f, true),
            SpatialPanelButton("calc:clr", "CLR", 0.04f, 0.80f, 0.30f, 0.93f),
            SpatialPanelButton("calc:0", "0", 0.33f, 0.80f, 0.52f, 0.93f),
            SpatialPanelButton("calc:=", "=", 0.55f, 0.80f, 0.75f, 0.93f, true),
            SpatialPanelButton("hub:home", "Back", 0.78f, 0.80f, 0.96f, 0.93f)
        )
        hub.markDirty()
    }

    private fun showVrClockPanel() {
        val hub = windowManager.getById("hub") ?: return
        hub.title = "Clock & Focus Timer"
        hub.bodyLines = listOf(
            "> ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())}",
            SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date()),
            "Pomodoro Focus Ready (25:00)",
            "Battery: ${HandBoardApp.instance.thermalGuardian.batteryPercent}% • ${String.format("%.1f", HandBoardApp.instance.thermalGuardian.temperatureCelsius)}°C"
        )
        hub.buttons = listOf(
            SpatialPanelButton("dock:recenter", "Recenter", 0.06f, 0.70f, 0.48f, 0.86f),
            SpatialPanelButton("hub:home", "Back", 0.52f, 0.70f, 0.94f, 0.86f, true)
        )
        hub.markDirty()
    }

    private fun runVrOcrScan() {
        val hub = windowManager.getById("hub") ?: return
        hub.title = "Smart OCR Reader (On-Device)"
        hub.bodyLines = listOf("> Capturing live camera frame...", "Looking for English text...")
        hub.buttons = listOf(
            SpatialPanelButton("dock:ocr", "Scan Again", 0.06f, 0.70f, 0.48f, 0.86f, true),
            SpatialPanelButton("hub:home", "Back", 0.52f, 0.70f, 0.94f, 0.86f)
        )
        hub.markDirty()
        cameraPipeline.onOcrBitmapReady = { bmp ->
            ocrReader.recognizeText(
                bmp,
                onResult = { txt ->
                    val bn = ocrReader.translateOffline(txt, SmartOcrReader.TargetLang.BANGLA)
                    runOnUiThread {
                        hub.bodyLines = listOf(
                            "> ${txt.take(44)}",
                            "BN: ${bn.take(44)}",
                            "HI: ${ocrReader.translateOffline(txt, SmartOcrReader.TargetLang.HINDI).take(44)}"
                        )
                        hub.markDirty()
                    }
                },
                onError = { err ->
                    runOnUiThread {
                        hub.bodyLines = listOf("> OCR: $err")
                        hub.markDirty()
                    }
                }
            )
        }
        cameraPipeline.captureOcrBitmap = true
    }

    private fun cycleCameraRotation() {
        val prefs = HandBoardApp.instance.prefs
        val sequence = listOf(-1, 0, 90, 180, 270)
        val idx = sequence.indexOf(prefs.cameraRotationOverrideDeg)
        val next = sequence[(idx + 1) % sequence.size]
        prefs.cameraRotationOverrideDeg = next
        renderer.cameraRotationOverrideDeg = next
        val label = if (next < 0) "Auto" else "${next}°"
        renderer.updateHudText("Camera Rotation → $label")
    }

    private fun cycleImmersionBlend() {
        val prefs = HandBoardApp.instance.prefs
        if (prefs.spaceEnvironment == SpaceEnvironment.PASSTHROUGH) {
            prefs.spaceEnvironment = SpaceEnvironment.STARRY_OBSERVATORY
            prefs.immersionBlend = 0.5f
        } else {
            prefs.immersionBlend = when {
                prefs.immersionBlend < 0.35f -> 0.5f
                prefs.immersionBlend < 0.85f -> 1.0f
                else -> 0.0f
            }
        }
        applyRendererPrefs()
        renderer.updateHudText("${prefs.spaceEnvironment.displayName} • ${(prefs.immersionBlend * 100).toInt()}% MR")
    }

    private fun switchDisplayMode(mode: DisplayMode) {
        val prefs = HandBoardApp.instance.prefs
        prefs.displayMode = mode
        if (mode == DisplayMode.VR_STEREO) closeAppDrawer()
        applyRendererPrefs()
        syncUiVisibilityForDisplayMode()
        recenterAll()
    }

    private fun syncUiVisibilityForDisplayMode() {
        val isStereo = HandBoardApp.instance.prefs.displayMode == DisplayMode.VR_STEREO
        // CRITICAL VR FIX: hide single-screen 2D dock completely in stereoscopic VR mode!
        monoDockScroll.visibility = if (isStereo) View.GONE else View.VISIBLE
        windowManager.getById("dock")?.apply {
            visible = isStereo
            markDirty()
        }
        if (isStereo) {
            appDrawer.visibility = View.GONE
            keyboardOverlay?.let { rootFrame.removeView(it); keyboardOverlay = null }
        }
    }

    private fun applyRendererPrefs() {
        val prefs = HandBoardApp.instance.prefs
        renderer.displayMode = prefs.displayMode
        renderer.environment = prefs.spaceEnvironment
        renderer.immersionBlend = prefs.immersionBlend
        renderer.ipdOffset = prefs.ipdOffset
        renderer.distortionK1 = prefs.distortionK1
        renderer.distortionK2 = prefs.distortionK2
        renderer.sharpeningEnabled = prefs.sharpeningEnabled
        renderer.cameraRotationOverrideDeg = prefs.cameraRotationOverrideDeg
        gazeDwell.enabled = prefs.gazeDwellEnabled
        gazeDwell.dwellDurationMs = (prefs.gazeDwellSeconds * 1000f).toLong()
    }

    private fun handleHandGesture(state: HandState) {
        if (renderer.bladeFlowActive) return
        when (state.gesture) {
            GestureType.PINCH_DOWN -> {
                if (renderer.airPaintActive && hoveredButtonId == null) {
                    airPaintDrawing = true
                } else {
                    triggerHoveredAction()
                }
            }
            GestureType.PINCH_UP -> {
                if (renderer.airPaintActive) {
                    airPaintDrawing = false
                    airPaint.endStroke()
                }
            }
            GestureType.PINCH_HOLD -> {
                if (!renderer.airPaintActive) {
                    hoveredWindowId?.let { id ->
                        if (id != "dock" && abs(state.depthDelta) > 0.02f) {
                            windowManager.moveWindowDepth(id, state.depthDelta)
                        }
                    }
                }
            }
            GestureType.OPEN_PALM_MENU -> {
                if (HandBoardApp.instance.prefs.displayMode == DisplayMode.VR_STEREO) {
                    showVrHubPanel()
                } else {
                    if (appDrawer.visibility == View.VISIBLE) closeAppDrawer()
                    else showAppGridMenu()
                }
            }
            else -> Unit
        }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (externalInput.handleGenericMotion(ev)) return true
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val prefs = HandBoardApp.instance.prefs
        if (prefs.volumeKeyControlsEnabled && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    // Instant headset-friendly select button!
                    triggerHoveredAction()
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    // Quick back / summon hub menu!
                    if (renderer.bladeFlowActive) toggleBladeFlow(false)
                    else if (renderer.airPaintActive) toggleAirPaintPanel(false)
                    else showVrHubPanel()
                    return true
                }
            }
        }
        if (externalInput.handleKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun buildMonoDock(strings: com.handboardvr.app.i18n.LocalizedStrings): View {
        val dockScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = 18
                leftMargin = 16
                rightMargin = 16
            }
        }
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(16, 10, 16, 10)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(Color.argb(225, 11, 17, 32))
                setStroke(2, Color.argb(140, 56, 189, 248))
            }
        }
        fun addChip(label: String, accent: Boolean = false, onClick: () -> Unit) {
            dock.addView(TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(if (accent) Color.parseColor("#0B1120") else Color.WHITE)
                setPadding(22, 12, 22, 12)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 999f
                    setColor(if (accent) Color.parseColor("#38BDF8") else Color.parseColor("#1B2945"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 8 }
                setOnClickListener { onClick() }
            })
        }
        addChip("← Exit") { finish() }
        addChip("VR Stereo", true) { switchDisplayMode(DisplayMode.VR_STEREO) }
        addChip("Cam ↻90°") { cycleCameraRotation() }
        addChip("⊞ ${strings.more}") { showAppGridMenu() }
        addChip(strings.browser) { openBrowserApp() }
        addChip(strings.cinema) { openCinemaApp() }
        addChip(strings.notes) { openNotesApp() }
        addChip(strings.calculator) { openCalculatorApp() }
        addChip(strings.smartReader) { openOcrApp() }
        addChip("Paint") { toggleAirPaintPanel(true) }
        addChip("⚔ BladeFlow") { toggleBladeFlow(!renderer.bladeFlowActive) }
        addChip("⌨ ${strings.keyboard}") { toggleAirKeyboard(activeInputTarget) }
        addChip(strings.recenter) { recenterAll() }
        addChip("● ${strings.record}") { toggleRecording() }
        dockScroll.addView(dock)
        return dockScroll
    }

    private fun showAppDrawer(content: View) {
        if (HandBoardApp.instance.prefs.displayMode == DisplayMode.VR_STEREO) {
            // Keep VR experience stereoscopic!
            showVrHubPanel()
            return
        }
        appDrawer.removeAllViews()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 22)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 26f
                setColor(Color.argb(242, 11, 17, 32))
                setStroke(2, Color.argb(180, 56, 189, 248))
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val closeBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        closeBar.addView(TextView(this).apply {
            text = "✕ Close"
            setTextColor(Color.parseColor("#FB7185"))
            textSize = 14f
            setPadding(12, 4, 8, 10)
            setOnClickListener { closeAppDrawer() }
        })
        card.addView(closeBar)
        card.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        appDrawer.addView(card)
        appDrawer.visibility = View.VISIBLE
    }

    private fun closeAppDrawer() {
        appDrawer.visibility = View.GONE
        activeCinemaView?.pause()
    }

    private fun showAppGridMenu() {
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("HandBoard VR Apps (2D Mode)"))
        val apps = listOf(
            "🥽 Switch Back to Stereoscopic VR Mode" to { switchDisplayMode(DisplayMode.VR_STEREO) },
            "🌐 Spatial Browser (Web & YouTube)" to { openBrowserApp() },
            "🎬 Cinema Player (2D / 360° / 3D SBS)" to { openCinemaApp() },
            "📝 Notes (Auto-save + Phonetic Typing)" to { openNotesApp() },
            "🧮 Scientific Calculator" to { openCalculatorApp() },
            "🖼 Photo Gallery Frame" to { openPhotosApp() },
            "⏰ Clock & Pomodoro Timer" to { openClockApp() },
            "📜 Teleprompter (Auto-scroll & Mirror)" to { openTeleprompterApp() },
            "👁 Smart OCR Reader (ML Kit + Offline Translate)" to { openOcrApp() },
            "🌌 Virtual Spaces (7 Environments)" to { openSpacesPicker() },
            "🎨 3D Air Paint" to { closeAppDrawer(); toggleAirPaintPanel(true) },
            "⚔ BladeFlow (Riverside Katana Game)" to { closeAppDrawer(); toggleBladeFlow(true) },
            "🖥 PC Desktop Link (Beta Protocol)" to { toast(desktopClient.statusDescription) },
            "⚙ Settings & Lens Calibration" to { startActivity(Intent(this, SettingsActivity::class.java)) }
        )
        for ((title, action) in apps) {
            col.addView(Button(this).apply {
                text = title
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(Color.WHITE)
                setPadding(24, 18, 24, 18)
                background = roundedBg("#18243E", "#263554", 18f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
                setOnClickListener { action() }
            })
        }
        scroll.addView(col)
        showAppDrawer(scroll)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openBrowserApp() {
        val prefs = HandBoardApp.instance.prefs
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val urlBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val urlInput = EditText(this).apply {
            setText(prefs.lastBrowserUrl)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            hint = "https://..."
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnFocusChangeListener { _, has -> if (has) activeInputTarget = this }
        }
        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = WebViewClient()
            loadUrl(prefs.lastBrowserUrl)
        }
        urlBar.addView(urlInput)
        urlBar.addView(smallBtn("Go") {
            val raw = urlInput.text.toString().trim()
            val url = if (raw.startsWith("http")) raw else "https://$raw"
            prefs.lastBrowserUrl = url
            webView.loadUrl(url)
        })
        urlBar.addView(smallBtn("YouTube") {
            val yt = "https://m.youtube.com"
            urlInput.setText(yt)
            prefs.lastBrowserUrl = yt
            webView.loadUrl(yt)
        })
        urlBar.addView(smallBtn("⌨") { toggleAirKeyboard(urlInput) })
        col.addView(urlBar)
        col.addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        showAppDrawer(col)
    }

    private fun openCinemaApp() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Cinema Hall • Auto 360° & 3D Detector"))
        val statusTxt = TextView(this).apply {
            text = "Mode: ${VideoProjectionMode.FLAT_2D.label} • Pick any local video"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            setPadding(0, 0, 0, 8)
        }
        val videoView = VideoView(this)
        activeCinemaView = videoView
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(smallBtn("Pick Local Video") { pickVideoLauncher.launch("video/*") })
        controls.addView(smallBtn("Dark Cinema") {
            HandBoardApp.instance.prefs.spaceEnvironment = SpaceEnvironment.DARK_CINEMA
            HandBoardApp.instance.prefs.immersionBlend = 1.0f
            applyRendererPrefs()
        })
        controls.addView(smallBtn("Play / Pause") {
            if (videoView.isPlaying) videoView.pause() else videoView.start()
        })
        col.addView(statusTxt)
        col.addView(controls)
        col.addView(videoView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        showAppDrawer(col)
    }

    private fun openNotesApp() {
        val prefs = HandBoardApp.instance.prefs
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Spatial Notes • Phonetic Bangla/Hindi"))
        val editor = EditText(this).apply {
            setText(prefs.savedNotes)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(22, 22, 22, 22)
            gravity = Gravity.TOP or Gravity.START
            activeInputTarget = this
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(smallBtn("Save Note") {
            prefs.savedNotes = editor.text.toString()
            windowManager.getById("notes")?.let { w ->
                w.bodyLines = editor.text.toString().lines().take(5)
                renderer.markWindowDirty(w.id)
            }
            toast("Saved")
        })
        bar.addView(smallBtn("⌨ Air Keyboard") { toggleAirKeyboard(editor) })
        bar.addView(smallBtn("🎤 Voice") { launchVoiceTyping(editor) })
        bar.addView(smallBtn("Clear") { editor.setText("") })
        col.addView(editor, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        col.addView(bar)
        showAppDrawer(col)
    }

    private fun openCalculatorApp() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Scientific Calculator"))
        val input = EditText(this).apply {
            hint = "e.g. (12 + 8) * sqrt(16) + sin(30)"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            textSize = 20f
            activeInputTarget = this
        }
        val output = TextView(this).apply {
            text = "= 0"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 28f
            setPadding(8, 12, 8, 16)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(smallBtn("Calculate =") {
            val res = CalculatorEvaluator.evaluate(input.text.toString())
            output.text = res.fold(
                onSuccess = { "= ${CalculatorEvaluator.formatResult(it)}" },
                onFailure = { "Error: ${it.message}" }
            )
        })
        row.addView(smallBtn("sqrt(") { input.append("sqrt(") })
        row.addView(smallBtn("sin(") { input.append("sin(") })
        row.addView(smallBtn("π") { input.append("π") })
        row.addView(smallBtn("Clear") { input.setText(""); output.text = "= 0" })
        col.addView(input)
        col.addView(output)
        col.addView(row)
        showAppDrawer(col)
    }

    private fun openPhotosApp() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Spatial Photo Frame"))
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.parseColor("#0F172A"))
        }
        selectedPhotoView = img
        col.addView(smallBtn("Choose Photo") { pickPhotoLauncher.launch("image/*") })
        col.addView(img, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        showAppDrawer(col)
    }

    private fun openClockApp() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        col.addView(TextView(this).apply {
            text = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 54f
        })
        col.addView(TextView(this).apply {
            text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 18f
            setPadding(0, 8, 0, 28)
        })
        col.addView(TextView(this).apply {
            text = "Pomodoro Focus: 25:00"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 22f
        })
        showAppDrawer(col)
    }

    private fun openTeleprompterApp() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Creator Teleprompter"))
        val scroll = ScrollView(this)
        val scriptView = TextView(this).apply {
            text = HandBoardApp.instance.prefs.teleprompterScript
            setTextColor(Color.WHITE)
            textSize = 28f
            setLineSpacing(14f, 1f)
            setPadding(24, 24, 24, 200)
        }
        scroll.addView(scriptView)
        var scrolling = false
        val scrollRunnable = object : Runnable {
            override fun run() {
                if (scrolling) {
                    scroll.smoothScrollBy(0, 3)
                    uiHandler.postDelayed(this, 35L)
                }
            }
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(smallBtn("Play / Pause") { scrolling = !scrolling; if (scrolling) uiHandler.post(scrollRunnable) })
        bar.addView(smallBtn("Mirror") { scriptView.scaleX = if (scriptView.scaleX < 0f) 1f else -1f })
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        col.addView(bar)
        showAppDrawer(col)
    }

    private fun openOcrApp() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Smart OCR Reader (ML Kit + Offline Translate)"))
        val resultView = TextView(this).apply {
            text = "Point the back camera at English text and press Scan."
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(16, 16, 16, 16)
            setBackgroundColor(Color.parseColor("#0F172A"))
        }
        val translatedView = TextView(this).apply {
            setTextColor(Color.parseColor("#34D399"))
            textSize = 20f
            setPadding(16, 12, 16, 12)
        }
        var lastText = ""
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(smallBtn("Scan View") {
            cameraPipeline.onOcrBitmapReady = { bmp ->
                ocrReader.recognizeText(
                    bmp,
                    onResult = { txt ->
                        lastText = txt
                        runOnUiThread {
                            resultView.text = txt
                            translatedView.text = "BN: ${ocrReader.translateOffline(txt, SmartOcrReader.TargetLang.BANGLA)}"
                        }
                    },
                    onError = { err -> runOnUiThread { resultView.text = err } }
                )
            }
            cameraPipeline.captureOcrBitmap = true
        })
        bar.addView(smallBtn("HI Translate") {
            if (lastText.isNotEmpty()) translatedView.text = "HI: ${ocrReader.translateOffline(lastText, SmartOcrReader.TargetLang.HINDI)}"
        })
        bar.addView(smallBtn("Speak") {
            if (lastText.isNotEmpty()) tts?.speak(lastText, TextToSpeech.QUEUE_FLUSH, null, "ocr")
        })
        col.addView(bar)
        col.addView(resultView)
        col.addView(translatedView)
        showAppDrawer(col)
    }

    private fun openSpacesPicker() {
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Virtual Spaces"))
        for (env in SpaceEnvironment.entries) {
            col.addView(Button(this).apply {
                text = env.displayName
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = roundedBg("#18243E", "#38BDF8", 18f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
                setOnClickListener {
                    HandBoardApp.instance.prefs.spaceEnvironment = env
                    HandBoardApp.instance.prefs.immersionBlend = if (env == SpaceEnvironment.PASSTHROUGH) 0f else 1f
                    applyRendererPrefs()
                    closeAppDrawer()
                }
            })
        }
        scroll.addView(col)
        showAppDrawer(scroll)
    }

    private fun toggleBladeFlow(active: Boolean) {
        val prefs = HandBoardApp.instance.prefs
        renderer.bladeFlowActive = active
        cameraPipeline.setExposureLocked(active)
        if (active) {
            closeAppDrawer()
            bladeFlow.reset(showTutorial = !prefs.bladeFlowTutorialDone)
            prefs.bladeFlowTutorialDone = true
            audioEngine.startAmbientNature()
            renderer.updateHudText("BladeFlow — Hold fist or swing to slice!")
        } else {
            audioEngine.stopAmbientNature()
            uiHandler.postDelayed({ cameraPipeline.setExposureLocked(false) }, 300L)
            showVrHubPanel()
        }
    }

    private fun toggleAirKeyboard(target: EditText?) {
        activeInputTarget = target
        val existing = keyboardOverlay
        if (existing != null) {
            rootFrame.removeView(existing)
            keyboardOverlay = null
            return
        }
        val kb = AirKeyboardView(
            context = this,
            audioEngine = audioEngine,
            onTextCommit = { txt -> activeInputTarget?.append(txt) },
            onBackspace = {
                val ed = activeInputTarget ?: return@AirKeyboardView
                if (ed.text.isNotEmpty()) ed.text.delete(ed.text.length - 1, ed.text.length)
            },
            onEnter = { activeInputTarget?.append("\n") },
            onVoiceClick = { launchVoiceTyping(activeInputTarget) },
            onClose = {
                keyboardOverlay?.let { rootFrame.removeView(it) }
                keyboardOverlay = null
            }
        ).apply {
            hapticsEnabled = HandBoardApp.instance.prefs.hapticsEnabled
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                bottomMargin = 92
                leftMargin = 24
                rightMargin = 24
            }
        }
        keyboardOverlay = kb
        rootFrame.addView(kb)
    }

    private fun launchVoiceTyping(target: EditText?) {
        activeInputTarget = target
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to type in HandBoard VR")
            }
            voiceLauncher.launch(intent)
        } catch (_: Exception) {
            toast("Voice typing service unavailable")
        }
    }

    private fun toggleRecording() {
        val prefs = HandBoardApp.instance.prefs
        val msg = if (!screenRecorder.isRecording) screenRecorder.startRecording(prefs.verticalRecording)
        else screenRecorder.stopRecording()
        toast(msg)
    }

    private fun recenterAll() {
        headTracker.recenter()
        windowManager.recenterAroundUser(0f)
        renderer.updateHudText("View recentered")
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayRotation(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display?.rotation ?: Surface.ROTATION_90
        else (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.rotation

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveFullscreen()
    }

    private fun headerText(label: String): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor("#38BDF8"))
        textSize = 18f
        setPadding(0, 0, 0, 14)
    }

    private fun smallBtn(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        setTextColor(Color.WHITE)
        background = roundedBg("#1E293B", "#38BDF8", 14f)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = 8; bottomMargin = 8; topMargin = 4 }
        setOnClickListener { onClick() }
    }

    private fun roundedBg(fill: String, stroke: String, radius: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius
        setColor(Color.parseColor(fill))
        setStroke(2, Color.parseColor(stroke))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
        glView.onResume()
        headTracker.displayRotation = currentDisplayRotation()
        headTracker.start()
        windowManager.recoverAllSurfaces()
    }

    override fun onPause() {
        headTracker.stop()
        audioEngine.stopAmbientNature()
        glView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        tickRunnable?.let { uiHandler.removeCallbacks(it) }
        displayListener?.let {
            (getSystemService(DISPLAY_SERVICE) as DisplayManager).unregisterDisplayListener(it)
        }
        audioEngine.stopAmbientNature()
        cameraPipeline.release()
        handTracker.close()
        ocrReader.close()
        tts?.shutdown()
        HandBoardApp.instance.thermalGuardian.setListener(null)
        super.onDestroy()
    }
}
