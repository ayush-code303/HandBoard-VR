package com.handboardvr.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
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
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.handboardvr.app.HandBoardApp
import com.handboardvr.app.apps.CalculatorEvaluator
import com.handboardvr.app.apps.CinemaLayoutDetector
import com.handboardvr.app.apps.SmartOcrReader
import com.handboardvr.app.apps.VideoProjectionMode
import com.handboardvr.app.audio.SpatialAudioEngine
import com.handboardvr.app.core.DisplayMode
import com.handboardvr.app.core.SpaceEnvironment
import com.handboardvr.app.core.ThermalLevel
import com.handboardvr.app.game.BladeFlowEngine
import com.handboardvr.app.gl.SpatialRenderer
import com.handboardvr.app.i18n.AppStrings
import com.handboardvr.app.input.ExternalInputManager
import com.handboardvr.app.keyboard.AirKeyboardView
import com.handboardvr.app.net.StubDesktopStreamClient
import com.handboardvr.app.recording.ScreenRecorder
import com.handboardvr.app.spatial.SpatialWindowManager
import com.handboardvr.app.tracking.CameraPipeline
import com.handboardvr.app.tracking.GestureType
import com.handboardvr.app.tracking.HandState
import com.handboardvr.app.tracking.HandTrackerManager
import com.handboardvr.app.tracking.OpticalHeadTracker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen Spatial VR / Handheld workspace hosting:
 * - OpenGL ES 3.0 dual-eye stereo / monoscopic SpatialRenderer
 * - Gyro-free OpticalHeadTracker + hardware sensor fusion
 * - Bare-hand MediaPipe HandTrackerManager with ghost-hand rejection & gesture dispatch
 * - SpatialWindowManager (world-locked vs follow, curved glass, 0.7m-30m depth)
 * - BladeFlow riverside sunrise katana mini-game with ambient audio synth
 * - Built-in interactive spatial apps: Browser, 360°/3D Cinema, Notes, Calculator,
 *   Photos, Clock/Pomodoro, Teleprompter, Smart OCR + Offline Translator, and Spaces
 * - Floating Air Keyboard (EN / Banglish->Bangla / Hindi Phonetic / Voice Typing)
 * - External Mouse, Keyboard & Gamepad support
 * - 9:16 Vertical / 16:9 Screen Recording & Thermal Guardian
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
    private lateinit var ocrReader: SmartOcrReader
    private lateinit var screenRecorder: ScreenRecorder
    private lateinit var externalInput: ExternalInputManager
    private val desktopClient = StubDesktopStreamClient()

    private lateinit var rootFrame: FrameLayout
    private lateinit var appDrawer: FrameLayout
    private var keyboardOverlay: AirKeyboardView? = null
    private var activeInputTarget: EditText? = null
    private var tts: TextToSpeech? = null
    private var selectedPhotoView: ImageView? = null
    private var activeCinemaView: VideoView? = null

    @Volatile private var currentHand: HandState = HandState()
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var lastFps = 0f
    private val uiHandler = Handler(Looper.getMainLooper())
    private var hudUpdateRunnable: Runnable? = null

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val matches = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        val spoken = matches?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            activeInputTarget?.append("$spoken ")
        }
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            activeCinemaView?.setVideoURI(it)
            activeCinemaView?.start()
            val mode = CinemaLayoutDetector.detectFromName(it.toString())
            toast("Playing video (${mode.label})")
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

        val prefs = HandBoardApp.instance.prefs
        val strings = AppStrings.get(prefs.language)

        headTracker = OpticalHeadTracker(this).apply {
            mode = prefs.trackingMode
            sensitivity = prefs.headSensitivity
        }
        windowManager = SpatialWindowManager().apply { initializeDefaultWorkspace() }
        audioEngine = SpatialAudioEngine().apply { enabled = prefs.soundEffectsEnabled }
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
        if (prefs.handTrackingEnabled) {
            handTracker.init()
        }

        externalInput = ExternalInputManager(
            onExternalInputDetected = { dev ->
                if (prefs.pauseHandOnExternalInput) {
                    handTracker.isPaused = true
                    toast("$dev connected — hand tracking paused to save battery")
                }
            },
            onCursorMove = { dx, dy -> headTracker.applyTouchDelta(dx, dy) },
            onPrimaryClick = { performGazeClick() },
            onSecondaryClick = { closeAppDrawer() },
            onScroll = { dy ->
                val picked = windowManager.pickWindow(headTracker.getCurrentPose().yawRad, headTracker.getCurrentPose().pitchRad)
                picked?.let { windowManager.moveWindowDepth(it.first.id, dy * 2f) }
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
            }
        )

        // Build full-screen spatial container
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
                onSurfaceTextureReady = { st: SurfaceTexture ->
                    runOnUiThread {
                        if (ContextCompat.checkSelfPermission(this@SpatialActivity, Manifest.permission.CAMERA)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            cameraPipeline.start(st)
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
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.x - lastTouchX
                        val dy = ev.y - lastTouchY
                        lastTouchX = ev.x
                        lastTouchY = ev.y
                        headTracker.applyTouchDelta(dx * 0.0045f, -dy * 0.0045f)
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

        // Compact floating spatial dock
        rootFrame.addView(buildFloatingDock(strings))

        // Thermal Guardian listener
        HandBoardApp.instance.thermalGuardian.setListener { level ->
            runOnUiThread {
                when (level) {
                    ThermalLevel.WARM, ThermalLevel.HOT -> toast(strings.thermalWarm)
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

        // Start in BladeFlow if launched from game button
        if (intent.getBooleanExtra("start_bladeflow", false)) {
            toggleBladeFlow(true)
        }

        // Periodic status HUD update
        hudUpdateRunnable = object : Runnable {
            override fun run() {
                if (!renderer.bladeFlowActive) {
                    val pose = headTracker.getCurrentPose()
                    val modeText = if (prefs.displayMode == DisplayMode.VR_STEREO) "VR" else "MONO"
                    val rec = if (screenRecorder.isRecording) " • ● REC" else ""
                    renderer.updateHudText("$modeText • ${pose.sourceLabel} • ${String.format("%.0f", lastFps)} fps$rec")
                }
                uiHandler.postDelayed(this, 900L)
            }
        }
        uiHandler.post(hudUpdateRunnable!!)

        setContentView(rootFrame)
    }

    private fun applyRendererPrefs() {
        val prefs = HandBoardApp.instance.prefs
        renderer.displayMode = prefs.displayMode
        renderer.environment = prefs.spaceEnvironment
        renderer.ipdOffset = prefs.ipdOffset
        renderer.distortionK1 = prefs.distortionK1
        renderer.distortionK2 = prefs.distortionK2
        renderer.sharpeningEnabled = prefs.sharpeningEnabled
    }

    private fun handleHandGesture(state: HandState) {
        if (renderer.bladeFlowActive) return
        val pose = headTracker.getCurrentPose()
        val picked = windowManager.pickWindow(pose.yawRad, pose.pitchRad)
        renderer.reticleHighlight = picked != null

        when (state.gesture) {
            GestureType.PINCH_DOWN -> {
                picked?.let { (win, _) ->
                    windowManager.focusWindow(win.id)
                    renderer.markWindowDirty(win.id)
                }
            }
            GestureType.PINCH_HOLD -> {
                picked?.let { (win, _) ->
                    if (kotlin.math.abs(state.depthDelta) > 0.02f) {
                        windowManager.moveWindowDepth(win.id, state.depthDelta)
                    }
                }
            }
            GestureType.OPEN_PALM_MENU -> {
                if (appDrawer.visibility == View.VISIBLE) closeAppDrawer()
                else showAppGridMenu()
            }
            else -> Unit
        }
    }

    private fun performGazeClick() {
        val pose = headTracker.getCurrentPose()
        val picked = windowManager.pickWindow(pose.yawRad, pose.pitchRad) ?: return
        val win = picked.first
        windowManager.focusWindow(win.id)
        renderer.markWindowDirty(win.id)
        when (win.appType) {
            com.handboardvr.app.spatial.SpatialAppType.BROWSER -> openBrowserApp()
            com.handboardvr.app.spatial.SpatialAppType.NOTES -> openNotesApp()
            else -> showAppGridMenu()
        }
    }

    private fun buildFloatingDock(strings: com.handboardvr.app.i18n.LocalizedStrings): View {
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
                setColor(Color.argb(215, 11, 17, 32))
                setStroke(2, Color.argb(130, 56, 189, 248))
            }
        }

        fun addChip(label: String, accent: Boolean = false, onClick: () -> Unit) {
            val btn = TextView(this).apply {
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
            }
            dock.addView(btn)
        }

        addChip("← Exit") { finish() }
        addChip("⊞ ${strings.more}", true) { showAppGridMenu() }
        addChip(strings.browser) { openBrowserApp() }
        addChip(strings.cinema) { openCinemaApp() }
        addChip(strings.notes) { openNotesApp() }
        addChip(strings.calculator) { openCalculatorApp() }
        addChip(strings.smartReader) { openOcrApp() }
        addChip(strings.spaces) { openSpacesPicker() }
        addChip("⚔ BladeFlow") { toggleBladeFlow(!renderer.bladeFlowActive) }
        addChip("⌨ ${strings.keyboard}") { toggleAirKeyboard(activeInputTarget) }
        addChip(strings.recenter) { recenterAll() }
        addChip("● ${strings.record}") { toggleRecording() }
        addChip(if (HandBoardApp.instance.prefs.displayMode == DisplayMode.VR_STEREO) "Mono" else "VR") {
            val prefs = HandBoardApp.instance.prefs
            prefs.displayMode = if (prefs.displayMode == DisplayMode.VR_STEREO) DisplayMode.HANDHELD_MONO else DisplayMode.VR_STEREO
            applyRendererPrefs()
            toast("Switched to ${prefs.displayMode.name}")
        }

        dockScroll.addView(dock)
        return dockScroll
    }

    private fun showAppDrawer(content: View) {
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
        val pinBtn = TextView(this).apply {
            text = "📌 Toggle Pin  •  Curved"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 13f
            setPadding(16, 4, 24, 10)
            setOnClickListener {
                val locked = windowManager.toggleWorldLock("hub")
                windowManager.toggleCurved("hub")
                renderer.markWindowDirty("hub")
                toast(if (locked) "Workspace pinned in room" else "Workspace follows you")
            }
        }
        val closeBtn = TextView(this).apply {
            text = "✕ Close"
            setTextColor(Color.parseColor("#FB7185"))
            textSize = 14f
            setPadding(12, 4, 8, 10)
            setOnClickListener { closeAppDrawer() }
        }
        closeBar.addView(pinBtn)
        closeBar.addView(closeBtn)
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
        col.addView(headerText("HandBoard VR Spatial Apps"))
        val apps = listOf(
            "🌐 Spatial Browser (Web & YouTube)" to { openBrowserApp() },
            "🎬 Cinema Player (2D / 360° / 3D SBS)" to { openCinemaApp() },
            "📝 Notes (Auto-save + Phonetic Typing)" to { openNotesApp() },
            "🧮 Scientific Calculator" to { openCalculatorApp() },
            "🖼 Photo Gallery Frame" to { openPhotosApp() },
            "⏰ Clock & Pomodoro Timer" to { openClockApp() },
            "📜 Teleprompter (Auto-scroll & Mirror)" to { openTeleprompterApp() },
            "👁 Smart OCR Reader (ML Kit + Offline Translate)" to { openOcrApp() },
            "🌌 Virtual Spaces (7 Environments)" to { openSpacesPicker() },
            "⚔ BladeFlow (Riverside Katana Game)" to { closeAppDrawer(); toggleBladeFlow(true) },
            "🖥 PC Desktop Link (Beta Protocol)" to { toast(desktopClient.statusDescription) },
            "⚙ Settings & Calibration" to { startActivity(Intent(this, SettingsActivity::class.java)) }
        )
        for ((title, action) in apps) {
            val btn = Button(this).apply {
                text = title
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(Color.WHITE)
                setPadding(24, 18, 24, 18)
                background = roundedBg("#18243E", "#263554", 18f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
                setOnClickListener { action() }
            }
            col.addView(btn)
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
        val goBtn = smallBtn("Go") {
            val raw = urlInput.text.toString().trim()
            val url = if (raw.startsWith("http")) raw else "https://$raw"
            prefs.lastBrowserUrl = url
            webView.loadUrl(url)
        }
        val ytBtn = smallBtn("YouTube") {
            val yt = "https://m.youtube.com"
            urlInput.setText(yt)
            prefs.lastBrowserUrl = yt
            webView.loadUrl(yt)
        }
        val kbBtn = smallBtn("⌨") { toggleAirKeyboard(urlInput) }
        urlBar.addView(urlInput)
        urlBar.addView(goBtn)
        urlBar.addView(ytBtn)
        urlBar.addView(kbBtn)
        col.addView(urlBar)
        col.addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        showAppDrawer(col)
    }

    private fun openCinemaApp() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Cinema Hall • Auto 360° & 3D Detector"))
        val statusTxt = TextView(this).apply {
            text = "Mode: ${VideoProjectionMode.FLAT_2D.label} • Pick any local video or paste stream URL"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            setPadding(0, 0, 0, 8)
        }
        val videoView = VideoView(this)
        activeCinemaView = videoView

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(smallBtn("Pick Local Video") { pickVideoLauncher.launch("video/*") })
        controls.addView(smallBtn("Auto 360°/3D") {
            statusTxt.text = "Auto-layout enabled: detects 360° equirectangular, SBS 3D & OU 3D"
            HandBoardApp.instance.prefs.spaceEnvironment = SpaceEnvironment.DARK_CINEMA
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
        col.addView(headerText("Spatial Notes • Phonetic Bangla/Hindi Supported"))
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
                w.bodyLines = editor.text.toString().lines().take(8)
                renderer.markWindowDirty(w.id)
            }
            toast("Saved to device")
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
        col.addView(headerText("Spatial Scientific Calculator"))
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
        val btn = smallBtn("Choose Photo from Device") { pickPhotoLauncher.launch("image/*") }
        col.addView(btn)
        col.addView(img, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        showAppDrawer(col)
    }

    private fun openClockApp() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val timeText = TextView(this).apply {
            text = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 54f
        }
        val dateText = TextView(this).apply {
            text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 18f
            setPadding(0, 8, 0, 28)
        }
        val pomoText = TextView(this).apply {
            text = "Pomodoro Focus: 25:00"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 22f
        }
        col.addView(timeText)
        col.addView(dateText)
        col.addView(pomoText)
        showAppDrawer(col)
    }

    private fun openTeleprompterApp() {
        val prefs = HandBoardApp.instance.prefs
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(headerText("Creator Teleprompter"))
        val scroll = ScrollView(this)
        val scriptView = TextView(this).apply {
            text = prefs.teleprompterScript
            setTextColor(Color.WHITE)
            textSize = 28f
            setLineSpacing(14f, 1f)
            setPadding(24, 24, 24, 200)
        }
        scroll.addView(scriptView)
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        var scrolling = false
        val scrollRunnable = object : Runnable {
            override fun run() {
                if (scrolling) {
                    scroll.smoothScrollBy(0, 3)
                    uiHandler.postDelayed(this, 35L)
                }
            }
        }
        bar.addView(smallBtn("Play / Pause") {
            scrolling = !scrolling
            if (scrolling) uiHandler.post(scrollRunnable)
        })
        bar.addView(smallBtn("Mirror Text") {
            scriptView.scaleX = if (scriptView.scaleX < 0f) 1f else -1f
        })
        bar.addView(smallBtn("Size +") { scriptView.textSize = (scriptView.textSize / resources.displayMetrics.scaledDensity + 3f).coerceAtMost(48f) })
        bar.addView(smallBtn("Size -") { scriptView.textSize = (scriptView.textSize / resources.displayMetrics.scaledDensity - 3f).coerceAtLeast(16f) })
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
            text = ""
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
            toast("Capturing camera frame for on-device OCR…")
        })
        bar.addView(smallBtn("HI Translate") {
            if (lastText.isNotEmpty()) translatedView.text = "HI: ${ocrReader.translateOffline(lastText, SmartOcrReader.TargetLang.HINDI)}"
        })
        bar.addView(smallBtn("Speak") {
            if (lastText.isNotEmpty()) tts?.speak(lastText, TextToSpeech.QUEUE_FLUSH, null, "ocr")
        })
        bar.addView(smallBtn("→ Notes") {
            if (lastText.isNotEmpty()) {
                HandBoardApp.instance.prefs.savedNotes += "\n\n$lastText"
                toast("Appended to Notes")
            }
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
            val selected = HandBoardApp.instance.prefs.spaceEnvironment == env
            val btn = Button(this).apply {
                text = (if (selected) "✓ " else "") + env.displayName
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = roundedBg(if (selected) "#0284C7" else "#18243E", "#38BDF8", 18f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
                setOnClickListener {
                    HandBoardApp.instance.prefs.spaceEnvironment = env
                    applyRendererPrefs()
                    toast("Environment: ${env.displayName}")
                    closeAppDrawer()
                }
            }
            col.addView(btn)
        }
        scroll.addView(col)
        showAppDrawer(scroll)
    }

    private fun toggleBladeFlow(active: Boolean) {
        val prefs = HandBoardApp.instance.prefs
        renderer.bladeFlowActive = active
        // Lock camera auto-exposure during transitions to prevent brightness flash
        cameraPipeline.setExposureLocked(active)
        if (active) {
            closeAppDrawer()
            bladeFlow.reset(showTutorial = !prefs.bladeFlowTutorialDone)
            prefs.bladeFlowTutorialDone = true
            audioEngine.startAmbientNature()
            renderer.updateHudText("BladeFlow — Hold fist or swing to slice blocks!")
            toast("Entered BladeFlow through the riverside gate")
        } else {
            audioEngine.stopAmbientNature()
            uiHandler.postDelayed({ cameraPipeline.setExposureLocked(false) }, 300L)
            toast("Returned to Spatial Workspace")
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
                val len = ed.text.length
                if (len > 0) ed.text.delete(len - 1, len)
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
            toast("Voice typing service unavailable on this device")
        }
    }

    private fun toggleRecording() {
        val prefs = HandBoardApp.instance.prefs
        val msg = if (!screenRecorder.isRecording) {
            screenRecorder.startRecording(prefs.verticalRecording)
        } else {
            screenRecorder.stopRecording()
        }
        toast(msg)
    }

    private fun recenterAll() {
        headTracker.recenter()
        windowManager.recenterAroundUser(0f)
        toast("View recentered")
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (externalInput.handleGenericMotion(ev)) return true
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (externalInput.handleKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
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
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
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
        glView.onResume()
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
        hudUpdateRunnable?.let { uiHandler.removeCallbacks(it) }
        audioEngine.stopAmbientNature()
        cameraPipeline.release()
        handTracker.close()
        ocrReader.close()
        tts?.shutdown()
        HandBoardApp.instance.thermalGuardian.setListener(null)
        super.onDestroy()
    }
}
