package com.example.overlay_engine

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.accessibility_engine.SkydiveAccessibilityService
import com.example.animation_engine.LipSyncFrame
import com.example.animation_engine.RealTimeLipSyncBus
import com.example.anya_companion.AnyaBuddyBrain
import com.example.anya_companion.AnyaBuddyReaction
import com.example.anya_companion.AnyaDragBehavior
import com.example.anya_companion.AnyaHitZone
import com.example.anya_companion.AnyaPoseKey
import com.example.anya_companion.AnyaShakeMonitor
import com.example.anya_companion.AnyaTravelMode
import com.example.anya_companion.AnyaTravelPlan
import com.example.anya_companion.AnyaTravelPlanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Foreground Service managing the real system-wide WindowManager Anya overlay
 * with flying/hanging/clinging drag physics, hit-zone reactions, shake-to-faint,
 * animated tear/dizzy-star FX, live lip-sync bounce, and speech bubbles.
 */
class AnyaOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var prefsStore: OverlayPreferencesStore
    private lateinit var shakeMonitor: AnyaShakeMonitor
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var rootContainer: LinearLayout? = null
    private var topSpeechBubbleView: TextView? = null
    private var bottomSpeechBubbleView: TextView? = null
    private var bubbleFrame: FrameLayout? = null
    private var spriteView: ImageView? = null
    private var fxOverlayView: BuddyFxOverlayView? = null
    private var statusBadge: TextView? = null
    private var speakingHalo: View? = null
    private var quickActionBar: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var snapAnimator: ValueAnimator? = null
    private var velocityTracker: VelocityTracker? = null
    private var overlayReactionClearJob: Job? = null
    private var travelJob: Job? = null
    private var pausedTravelPlan: AnyaTravelPlan? = null
    private var renderedPoseKey: AnyaPoseKey? = null
    private var renderedCustomPath: String? = null
    private var customBitmap: Bitmap? = null
    private var currentMode: OverlayDisplayMode = OverlayDisplayMode.FLOATING
    private var lastAppliedScale: Float = 1.0f
    private var isUserDragging: Boolean = false
    private var lastHitZone: AnyaHitZone? = null
    private var lastHitTimeMs: Long = 0L
    private var recentHitCount: Int = 0
    private var lastDragBehavior: AnyaDragBehavior = AnyaDragBehavior.IDLE

    private var baseBubblePx: Int = 240
    private var edgeMarginPx: Int = 16
    private var peekThresholdPx: Int = 28

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefsStore = OverlayPreferencesStore(applicationContext)
        baseBubblePx = dp(104f)
        edgeMarginPx = dp(10f)
        peekThresholdPx = dp(16f)
        shakeMonitor = AnyaShakeMonitor(applicationContext) {
            handleOverlayHeavyShake()
            AnyaOverlayStateBus.emitBuddyEvent(OverlayBuddyEvent.HeavyShake)
        }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_EMERGENCY_STOP -> {
                SkydiveAccessibilityService.triggerEmergencyStop()
                AnyaOverlayStateBus.setEmergencyStopped(true)
                AnyaOverlayStateBus.setQuickMenuExpanded(false)
                refreshNotification()
                return START_STICKY
            }
            ACTION_SET_MODE -> {
                val raw = intent.getStringExtra(EXTRA_MODE)
                val target = OverlayDisplayMode.entries.firstOrNull { it.name == raw }
                    ?: OverlayDisplayMode.FLOATING
                if (target == OverlayDisplayMode.HIDDEN) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                AnyaOverlayStateBus.setMode(target)
                if (rootContainer != null) {
                    applyModeAndGeometry(target, animate = true)
                    refreshNotification()
                    return START_STICKY
                }
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            AnyaOverlayStateBus.setError("Grant \"Display over other apps\" permission first.")
            AnyaOverlayStateBus.setServiceRunning(false)
            stopSelf()
            return START_NOT_STICKY
        }

        val requestedMode = intent?.getStringExtra(EXTRA_MODE)?.let { raw ->
            OverlayDisplayMode.entries.firstOrNull { it.name == raw && it != OverlayDisplayMode.HIDDEN }
        }

        startForegroundSafely()
        shakeMonitor.start()

        if (rootContainer == null) {
            serviceScope.launch {
                val savedPrefs = prefsStore.prefsFlow.first()
                AnyaOverlayStateBus.updateAppearance(
                    scale = savedPrefs.scale,
                    opacity = savedPrefs.opacity,
                    edgeSnapEnabled = savedPrefs.edgeSnapEnabled,
                )
                val launchMode = requestedMode ?: savedPrefs.preferredLaunchMode
                currentMode = launchMode
                lastAppliedScale = savedPrefs.scale
                attachOverlayWindow(launchMode)
                AnyaOverlayStateBus.setServiceRunning(true, launchMode)
                observeOverlayBus()
                observeTravelRequests()
                observeLipSyncBus()
                refreshNotification()
            }
        } else if (requestedMode != null) {
            AnyaOverlayStateBus.setMode(requestedMode)
            applyModeAndGeometry(requestedMode, animate = true)
            refreshNotification()
        }

        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (rootContainer != null) {
            applyModeAndGeometry(currentMode, animate = false)
        }
    }

    override fun onDestroy() {
        shakeMonitor.stop()
        velocityTracker?.recycle()
        velocityTracker = null
        overlayReactionClearJob?.cancel()
        overlayReactionClearJob = null
        travelJob?.cancel()
        travelJob = null
        pausedTravelPlan = null
        snapAnimator?.cancel()
        snapAnimator = null
        serviceScope.cancel()
        detachOverlayWindow()
        recycleCustomBitmap()
        AnyaOverlayStateBus.setServiceRunning(false)
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayWindow(initialMode: OverlayDisplayMode) {
        val state = AnyaOverlayStateBus.state.value
        val bubblePx = OverlayGeometryMath.computeBubbleSizePx(baseBubblePx, state.scale, initialMode)
        val (screenW, screenH, topInset, bottomInset) = screenMetrics()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
        }

        fun createSpeechBubble(topMarginDp: Float, bottomMarginDp: Float): TextView = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.rgb(248, 250, 252))
            maxWidth = dp(170f)
            gravity = Gravity.CENTER
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(Color.argb(238, 13, 19, 34))
                setStroke(dp(1f), Color.argb(180, 255, 134, 181))
            }
            visibility = View.GONE
            isClickable = false
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(topMarginDp)
                bottomMargin = dp(bottomMarginDp)
            }
        }

        // Top speech bubble used in Floating / Compact mode
        val topSpeechBubble = createSpeechBubble(topMarginDp = 0f, bottomMarginDp = 4f)
        root.addView(topSpeechBubble)

        val frame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(bubblePx, bubblePx)
            clipChildren = false
            clipToPadding = false
            isClickable = true
        }

        val halo = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(60, 255, 134, 181))
                setStroke(dp(2f), Color.argb(210, 56, 189, 248))
            }
            alpha = 0f
            isClickable = false
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ).apply {
                val inset = dp(4f)
                setMargins(inset, inset, inset, inset)
            }
        }
        frame.addView(halo)

        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.cd_anya_portrait)
            isClickable = false
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        frame.addView(image)

        val fxView = BuddyFxOverlayView(this).apply {
            isClickable = false
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        frame.addView(fxView)

        val badge = TextView(this).apply {
            textSize = 10f
            setTextColor(Color.WHITE)
            setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
            background = GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(Color.argb(220, 220, 38, 38))
            }
            visibility = View.GONE
            isClickable = false
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END,
            )
        }
        frame.addView(badge)

        // Bottom speech bubble used in Camera Peek mode so Anya's face stays pinned right under the punch-hole!
        val bottomSpeechBubble = createSpeechBubble(topMarginDp = 4f, bottomMarginDp = 0f)

        val actionBar = buildQuickActionBar().apply {
            visibility = View.GONE
        }

        root.addView(frame)
        root.addView(bottomSpeechBubble)
        root.addView(actionBar)

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var downLocalX = 0f
        var downLocalY = 0f
        var startParamX = 0
        var startParamY = 0
        var dragging = false

        frame.setOnTouchListener { v, event ->
            val lp = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downLocalX = event.x
                    downLocalY = event.y
                    startParamX = lp.x
                    startParamY = lp.y
                    dragging = false
                    isUserDragging = false
                    lastDragBehavior = AnyaDragBehavior.IDLE
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        isUserDragging = true
                        if (AnyaOverlayStateBus.state.value.quickMenuExpanded) {
                            AnyaOverlayStateBus.setQuickMenuExpanded(false)
                        }
                    }
                    if (dragging) {
                        val bounds = screenMetrics()
                        val curBubblePx = frame.width.takeIf { it > 0 } ?: bubblePx
                        lp.x = startParamX + dx.roundToInt()
                        // Allow dragging all the way up near the camera top so "Hanging" triggers easily!
                        lp.y = OverlayGeometryMath.clampY(
                            rawY = startParamY + dy.roundToInt(),
                            screenHeightPx = bounds.height,
                            bubbleHeightPx = curBubblePx,
                            topInsetPx = 0,
                            bottomInsetPx = bounds.bottomInset,
                        )
                        velocityTracker?.computeCurrentVelocity(1000)
                        val vx = velocityTracker?.xVelocity ?: 0f
                        val vy = velocityTracker?.yVelocity ?: 0f
                        val behavior = AnyaBuddyBrain.classifyDragBehavior(
                            velocityX = vx,
                            velocityY = vy,
                            nearTop = lp.y <= bounds.cameraBottomPx + dp(18f),
                            nearLeftEdge = lp.x <= -dp(4f),
                            nearRightEdge = lp.x + curBubblePx >= bounds.width + dp(4f),
                        )
                        applyDragPhysicsVisuals(behavior, vx)
                        if (behavior != lastDragBehavior) {
                            lastDragBehavior = behavior
                            val bubble = when (behavior) {
                                AnyaDragBehavior.FLYING_LEFT, AnyaDragBehavior.FLYING_RIGHT ->
                                    AnyaBuddyBrain.reactToFlightStart(behavior == AnyaDragBehavior.FLYING_RIGHT).bubbleText
                                AnyaDragBehavior.HANGING -> AnyaBuddyBrain.reactToHanging().bubbleText
                                AnyaDragBehavior.CLINGING_LEFT, AnyaDragBehavior.CLINGING_RIGHT ->
                                    "Peek! Holding the edge~"
                                AnyaDragBehavior.IDLE -> null
                            }
                            AnyaOverlayStateBus.setDragBehavior(behavior, bubbleText = bubble)
                        }
                        safeUpdateViewLayout(root, lp)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.recycle()
                    velocityTracker = null
                    val wasDragging = dragging
                    dragging = false
                    isUserDragging = false
                    lastDragBehavior = AnyaDragBehavior.IDLE
                    AnyaOverlayStateBus.setDragBehavior(AnyaDragBehavior.IDLE)
                    resetDragTiltWithLandingBounce()
                    if (!wasDragging) {
                        val normX = (downLocalX / v.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val normY = (downLocalY / v.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        handleBubbleTap(normX, normY)
                    } else {
                        handleDragRelease(lp)
                    }
                    true
                }
                else -> false
            }
        }

        // Re-center horizontally whenever the speech bubble changes root width during Camera Peek
        root.addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (isUserDragging || currentMode != OverlayDisplayMode.PEEK_CAMERA) return@addOnLayoutChangeListener
            val newW = right - left
            val oldW = oldRight - oldLeft
            if (newW > 0 && newW != oldW) {
                val lp = layoutParams ?: return@addOnLayoutChangeListener
                val bounds = screenMetrics()
                val curBubbleH = frame.layoutParams.height.coerceAtLeast(baseBubblePx / 2)
                val (camX, camY) = OverlayGeometryMath.computeCameraPeekPositionForCutout(
                    screenWidthPx = bounds.width,
                    windowWidthPx = newW,
                    bubbleHeightPx = curBubbleH,
                    cutoutCenterXPx = bounds.cameraCenterX,
                    cutoutBottomPx = bounds.cameraBottomPx,
                )
                if (lp.x != camX || lp.y != camY) {
                    snapAnimator?.cancel()
                    lp.x = camX
                    lp.y = camY
                    safeUpdateViewLayout(view, lp)
                }
            }
        }

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val defaultY = OverlayGeometryMath.clampY(
            rawY = (screenH * 0.28f).roundToInt(),
            screenHeightPx = screenH,
            bubbleHeightPx = bubblePx,
            topInsetPx = topInset,
            bottomInsetPx = bottomInset,
        )

        val (startX, _) = OverlayGeometryMath.computeSnappedX(
            currentX = screenW,
            screenWidthPx = screenW,
            bubbleWidthPx = bubblePx,
            edgeMarginPx = edgeMarginPx,
            peekMode = if (initialMode == OverlayDisplayMode.PEEK_LEFT || initialMode == OverlayDisplayMode.PEEK_RIGHT) initialMode else null,
        )

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = defaultY
            // Critical: allow overlay window to enter the top round camera punch-hole cutout band!
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        root.alpha = state.opacity
        rootContainer = root
        topSpeechBubbleView = topSpeechBubble
        bottomSpeechBubbleView = bottomSpeechBubble
        bubbleFrame = frame
        spriteView = image
        fxOverlayView = fxView
        statusBadge = badge
        speakingHalo = halo
        quickActionBar = actionBar
        layoutParams = lp

        try {
            windowManager.addView(root, lp)
            renderSprite(state)
            applyModeAndGeometry(initialMode, animate = false)
        } catch (e: Exception) {
            AnyaOverlayStateBus.setError("Could not attach overlay: ${e.localizedMessage ?: "Permission denied"}")
            stopSelf()
        }
    }

    private fun applyDragPhysicsVisuals(behavior: AnyaDragBehavior, velocityX: Float) {
        val img = spriteView ?: return
        when (behavior) {
            AnyaDragBehavior.FLYING_LEFT, AnyaDragBehavior.FLYING_RIGHT -> {
                val targetTilt = (velocityX / 80f).coerceIn(-22f, 22f)
                img.rotation = targetTilt
                img.scaleX = if (behavior == AnyaDragBehavior.FLYING_LEFT) -1.04f else 1.04f
                img.scaleY = 0.96f
            }
            AnyaDragBehavior.HANGING -> {
                val sway = (sin(SystemClock.elapsedRealtime() / 160.0) * 11.0).toFloat()
                img.rotation = sway
                img.scaleY = 1.06f
                img.scaleX = 0.94f
            }
            AnyaDragBehavior.CLINGING_LEFT -> {
                img.rotation = 8f
                img.scaleX = -1f
                img.scaleY = 1f
            }
            AnyaDragBehavior.CLINGING_RIGHT -> {
                img.rotation = -8f
                img.scaleX = 1f
                img.scaleY = 1f
            }
            AnyaDragBehavior.IDLE -> {
                img.rotation = 0f
                img.scaleY = 1f
            }
        }
    }

    private fun resetDragTiltWithLandingBounce() {
        val img = spriteView ?: return
        val baseScaleX = if (currentMode == OverlayDisplayMode.PEEK_LEFT) -1f else 1f
        img.animate()
            .rotation(0f)
            .scaleX(baseScaleX * 1.15f)
            .scaleY(0.86f)
            .setDuration(90L)
            .withEndAction {
                img.animate()
                    .scaleX(baseScaleX)
                    .scaleY(1f)
                    .setDuration(140L)
                    .start()
            }
            .start()
    }

    private fun buildQuickActionBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            background = GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(Color.argb(238, 12, 17, 29))
                setStroke(dp(1f), Color.argb(120, 56, 189, 248))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(4f)
            }
        }

        fun chip(label: String, textColor: Int, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(textColor)
            gravity = Gravity.CENTER
            minWidth = dp(48f)
            minHeight = dp(48f)
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            setOnClickListener { onClick() }
        }

        bar.addView(chip("Peek", Color.rgb(125, 211, 252)) {
            AnyaOverlayStateBus.setMode(OverlayDisplayMode.PEEK_CAMERA)
        })
        bar.addView(chip("App", Color.rgb(248, 250, 252)) {
            AnyaOverlayStateBus.setQuickMenuExpanded(false)
            openMainApp()
        })
        bar.addView(chip("STOP", Color.rgb(248, 113, 113)) {
            SkydiveAccessibilityService.triggerEmergencyStop()
            AnyaOverlayStateBus.setEmergencyStopped(true)
            AnyaOverlayStateBus.setQuickMenuExpanded(false)
        })
        bar.addView(chip("Hide", Color.rgb(148, 163, 184)) {
            stopSelf()
        })
        return bar
    }

    private fun handleOverlayHeavyShake() {
        val reaction = AnyaBuddyBrain.reactToHeavyShake()
        applyOverlayReaction(reaction)
        playOverlayHitAnimation(AnyaHitZone.HEAD, hardHit = true, fainted = true)
    }

    private fun applyOverlayReaction(reaction: AnyaBuddyReaction) {
        overlayReactionClearJob?.cancel()
        AnyaOverlayStateBus.updateCompanion(
            emotion = reaction.emotion,
            pose = reaction.pose,
            speechBubbleText = reaction.bubbleText,
            isCrying = reaction.isCrying,
            isFainted = reaction.isFainted,
        )
        overlayReactionClearJob = serviceScope.launch {
            delay(reaction.durationMs)
            // Return gently to idle expression/bubble unless another reaction superseded this one
            AnyaOverlayStateBus.updateCompanion(
                emotion = AnyaOverlayStateBus.state.value.emotion,
                pose = AnyaOverlayStateBus.state.value.pose,
                speechBubbleText = "",
                isCrying = false,
                isFainted = false,
            )
        }
    }

    private fun playOverlayHitAnimation(zone: AnyaHitZone, hardHit: Boolean, fainted: Boolean = false) {
        val img = spriteView ?: return
        val baseScaleX = if (currentMode == OverlayDisplayMode.PEEK_LEFT) -1f else 1f
        img.animate().cancel()
        when {
            fainted -> {
                img.animate()
                    .rotation(-76f)
                    .translationY(dp(6f).toFloat())
                    .setDuration(140L)
                    .withEndAction {
                        img.animate()
                            .rotation(-62f)
                            .translationY(0f)
                            .setDuration(180L)
                            .withEndAction {
                                img.animate().rotation(-68f).setDuration(140L).start()
                            }
                            .start()
                    }
                    .start()
            }
            hardHit -> {
                img.animate()
                    .translationX(-dp(9f).toFloat())
                    .scaleY(0.86f)
                    .scaleX(baseScaleX * 1.12f)
                    .setDuration(60L)
                    .withEndAction {
                        img.animate()
                            .translationX(dp(9f).toFloat())
                            .setDuration(65L)
                            .withEndAction {
                                img.animate()
                                    .translationX(0f)
                                    .scaleY(1f)
                                    .scaleX(baseScaleX)
                                    .setDuration(130L)
                                    .start()
                            }
                            .start()
                    }
                    .start()
            }
            zone == AnyaHitZone.FEET -> {
                img.animate()
                    .translationY(-dp(16f).toFloat())
                    .rotation(12f)
                    .setDuration(110L)
                    .withEndAction {
                        img.animate()
                            .translationY(0f)
                            .rotation(0f)
                            .setDuration(150L)
                            .start()
                    }
                    .start()
            }
            zone == AnyaHitZone.CHEEK -> {
                img.animate()
                    .scaleX(baseScaleX * 1.18f)
                    .scaleY(0.88f)
                    .setDuration(90L)
                    .withEndAction {
                        img.animate()
                            .scaleX(baseScaleX)
                            .scaleY(1f)
                            .setDuration(130L)
                            .start()
                    }
                    .start()
            }
            else -> {
                img.animate()
                    .scaleX(baseScaleX * 0.92f)
                    .scaleY(1.12f)
                    .setDuration(90L)
                    .withEndAction {
                        img.animate()
                            .scaleX(baseScaleX)
                            .scaleY(1f)
                            .setDuration(130L)
                            .start()
                    }
                    .start()
            }
        }
    }

    private fun handleBubbleTap(normX: Float, normY: Float) {
        // Patting Anya after tripping on a rock or crashing her rocket cheers her up and retries!
        val paused = pausedTravelPlan
        if (paused != null) {
            pausedTravelPlan = null
            overlayReactionClearJob?.cancel()
            AnyaOverlayStateBus.emitBuddyEvent(OverlayBuddyEvent.TravelPatRetry(paused.mode, paused.targetLabel))
            AnyaOverlayStateBus.updateCompanion(
                emotion = com.example.voice_engine.AnyaEmotion.HAPPY,
                pose = AnyaPoseKey.HAPPY,
                speechBubbleText = "Yay! Thanks for patting me! Going again~",
                isCrying = false,
                isFainted = false,
            )
            val bounds = screenMetrics()
            val retryPlan = AnyaTravelPlanner.planJourney(
                id = paused.id,
                fromX = paused.fromX,
                fromY = paused.fromY,
                targetX = paused.targetX,
                targetY = paused.targetY,
                screenHeightPx = bounds.height.toFloat(),
                targetLabel = paused.targetLabel,
                modeRoll = Random.nextFloat(),
                hiccupRoll = 1.0f, // guaranteed clean retry!
                retryAfterPat = true,
                forcedMode = paused.mode,
                executeRealTapOnArrival = paused.executeRealTapOnArrival,
            )
            playOverlayHitAnimation(AnyaHitZone.HEAD, hardHit = false)
            serviceScope.launch {
                delay(420L)
                executeTravelPlan(retryPlan)
            }
            return
        }

        val state = AnyaOverlayStateBus.state.value
        if (state.mode == OverlayDisplayMode.PEEK_CAMERA ||
            state.mode == OverlayDisplayMode.PEEK_LEFT ||
            state.mode == OverlayDisplayMode.PEEK_RIGHT
        ) {
            AnyaOverlayStateBus.setMode(OverlayDisplayMode.FLOATING)
            AnyaOverlayStateBus.emitBuddyEvent(OverlayBuddyEvent.ExitCameraPeek)
            val reaction = AnyaBuddyBrain.reactToComeOut()
            applyOverlayReaction(reaction)
            bubbleFrame?.animate()
                ?.scaleX(1.12f)?.scaleY(1.12f)?.setDuration(110)
                ?.withEndAction {
                    bubbleFrame?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(130)?.start()
                }
                ?.start()
            return
        }

        val zone = AnyaBuddyBrain.classifyHitZone(normX, normY)
        val now = SystemClock.elapsedRealtime()
        if (zone == lastHitZone && now - lastHitTimeMs < 1600L) {
            recentHitCount++
        } else {
            lastHitZone = zone
            recentHitCount = 1
        }
        lastHitTimeMs = now

        // React IMMEDIATELY right on the floating overlay (works even when app is in background!)
        val reaction = AnyaBuddyBrain.reactToHit(zone, recentHitCount)
        applyOverlayReaction(reaction)
        playOverlayHitAnimation(zone, hardHit = reaction.isCrying, fainted = reaction.isFainted)

        // Also forward to MainActivity so Anya speaks out loud & syncs in-app sprite when open
        AnyaOverlayStateBus.emitBuddyEvent(OverlayBuddyEvent.Hit(zone, recentHitCount))

        // Only expand quick menu on calm single tap; rapid hits stay focused on crying/reaction!
        if (recentHitCount == 1) {
            AnyaOverlayStateBus.toggleQuickMenu()
        } else {
            AnyaOverlayStateBus.setQuickMenuExpanded(false)
        }
    }

    private fun handleDragRelease(lp: WindowManager.LayoutParams) {
        val state = AnyaOverlayStateBus.state.value
        val bubblePx = bubbleFrame?.layoutParams?.width ?: baseBubblePx
        val bounds = screenMetrics()

        val autoPeek = OverlayGeometryMath.shouldAutoPeekOnRelease(
            releasedX = lp.x,
            screenWidthPx = bounds.width,
            bubbleWidthPx = bubblePx,
            thresholdPx = peekThresholdPx,
        )
        if (autoPeek != null) {
            AnyaOverlayStateBus.setMode(autoPeek)
            return
        }

        if (state.mode == OverlayDisplayMode.PEEK_CAMERA ||
            state.mode == OverlayDisplayMode.PEEK_LEFT ||
            state.mode == OverlayDisplayMode.PEEK_RIGHT
        ) {
            if (state.mode == OverlayDisplayMode.PEEK_CAMERA) {
                AnyaOverlayStateBus.emitBuddyEvent(OverlayBuddyEvent.ExitCameraPeek)
            }
            AnyaOverlayStateBus.setMode(OverlayDisplayMode.FLOATING)
            return
        }

        // Clamp Y nicely below status bar once dropped (dragging up allows Hanging right by camera!)
        val targetY = OverlayGeometryMath.clampY(lp.y, bounds.height, bubblePx, bounds.topInset, bounds.bottomInset)
        val targetX = if (state.edgeSnapEnabled) {
            OverlayGeometryMath.computeSnappedX(
                currentX = lp.x,
                screenWidthPx = bounds.width,
                bubbleWidthPx = bubblePx,
                edgeMarginPx = edgeMarginPx,
                peekMode = null,
            ).first
        } else {
            OverlayGeometryMath.clampX(lp.x, bounds.width, bubblePx, edgeMarginPx)
        }
        animateWindowPosition(lp.x, lp.y, targetX, targetY)
    }

    private fun observeOverlayBus() {
        serviceScope.launch {
            AnyaOverlayStateBus.state.collect { state ->
                if (!state.isServiceRunning) return@collect
                if (state.mode == OverlayDisplayMode.HIDDEN) {
                    stopSelf()
                    return@collect
                }
                rootContainer?.alpha = state.opacity
                val isCameraBlanketPeek = state.mode == OverlayDisplayMode.PEEK_CAMERA
                val showBubble = state.speechBubbleText.isNotBlank() &&
                    state.mode != OverlayDisplayMode.PEEK_LEFT &&
                    state.mode != OverlayDisplayMode.PEEK_RIGHT

                // Put the speech bubble BELOW Anya in Camera Peek so her face stays tucked right under the round camera hole!
                topSpeechBubbleView?.apply {
                    if (showBubble && !isCameraBlanketPeek) {
                        text = state.speechBubbleText
                        visibility = View.VISIBLE
                    } else {
                        visibility = View.GONE
                    }
                }
                bottomSpeechBubbleView?.apply {
                    if (showBubble && isCameraBlanketPeek) {
                        text = state.speechBubbleText
                        visibility = View.VISIBLE
                    } else {
                        visibility = View.GONE
                    }
                }
                quickActionBar?.visibility = if (state.quickMenuExpanded &&
                    !isCameraBlanketPeek &&
                    state.mode != OverlayDisplayMode.PEEK_LEFT &&
                    state.mode != OverlayDisplayMode.PEEK_RIGHT
                ) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
                statusBadge?.apply {
                    if (state.isEmergencyStopped) {
                        text = "STOP"
                        visibility = View.VISIBLE
                    } else {
                        visibility = View.GONE
                    }
                }

                // Visual tilt for fainted state (only when not actively dragging, traveling, or paused after trip/crash)
                if (!isUserDragging && travelJob?.isActive != true && !state.pausedForPat) {
                    if (state.isFainted && state.dragBehavior == AnyaDragBehavior.IDLE) {
                        spriteView?.rotation = -68f
                    } else if (state.dragBehavior == AnyaDragBehavior.IDLE) {
                        spriteView?.rotation = 0f
                    }
                }

                fxOverlayView?.updateFx(
                    crying = state.isCrying,
                    fainted = state.isFainted,
                    blanketPeek = isCameraBlanketPeek,
                    travelMode = state.travelMode,
                )

                val modeChanged = currentMode != state.mode
                val scaleChanged = abs(lastAppliedScale - state.scale) > 0.005f
                currentMode = state.mode
                renderSprite(state)

                // CRITICAL: never snap the window back while dragging, traveling, or on speech-bubble/reaction/menu updates!
                if (!isUserDragging && travelJob?.isActive != true && (modeChanged || scaleChanged)) {
                    lastAppliedScale = state.scale
                    applyModeAndGeometry(state.mode, animate = modeChanged)
                }
                if (modeChanged) refreshNotification()
            }
        }
    }

    private fun observeTravelRequests() {
        serviceScope.launch {
            AnyaOverlayStateBus.travelRequests.collect { req ->
                val lp = layoutParams ?: return@collect
                val bounds = screenMetrics()
                val bubblePx = bubbleFrame?.width?.takeIf { it > 0 } ?: baseBubblePx
                val curCenterX = lp.x + bubblePx / 2f
                val curCenterY = lp.y + bubblePx / 2f
                val plan = AnyaTravelPlanner.planJourney(
                    id = req.id,
                    fromX = curCenterX,
                    fromY = curCenterY,
                    targetX = req.targetX,
                    targetY = req.targetY,
                    screenHeightPx = bounds.height.toFloat(),
                    targetLabel = req.targetLabel,
                    modeRoll = Random.nextFloat(),
                    hiccupRoll = when {
                        req.forceTripOnRock || req.forceRocketCrash -> 0.01f
                        else -> Random.nextFloat()
                    },
                    retryAfterPat = false,
                    forcedMode = req.forcedMode,
                    executeRealTapOnArrival = req.executeRealTapOnArrival,
                ).let { planned ->
                    when {
                        req.forceTripOnRock -> planned.copy(mode = AnyaTravelMode.WALKING, willTripOnRock = true)
                        req.forceRocketCrash -> planned.copy(mode = AnyaTravelMode.ROCKET_ASCENT, willRocketCrash = true)
                        else -> planned
                    }
                }
                executeTravelPlan(plan)
            }
        }
        serviceScope.launch {
            AnyaOverlayStateBus.flightCommands.collect { cmd ->
                when (cmd) {
                    com.example.anya_companion.AnyaFlightCommand.PREPARE_FLIGHT -> enterRocketReadyLaunchpad()
                    com.example.anya_companion.AnyaFlightCommand.LAUNCH_COUNTDOWN -> blastOffFromLaunchpad()
                    com.example.anya_companion.AnyaFlightCommand.PARACHUTE_DROP_IN -> parachuteDropIn()
                    com.example.anya_companion.AnyaFlightCommand.NONE -> Unit
                }
            }
        }
    }

    private fun enterRocketReadyLaunchpad() {
        val root = rootContainer ?: return
        val lp = layoutParams ?: return
        val img = spriteView ?: return
        val bounds = screenMetrics()
        val bubblePx = bubbleFrame?.width?.takeIf { it > 0 } ?: baseBubblePx

        travelJob?.cancel()
        pausedTravelPlan = null
        snapAnimator?.cancel()
        overlayReactionClearJob?.cancel()

        if (currentMode != OverlayDisplayMode.FLOATING) {
            AnyaOverlayStateBus.setMode(OverlayDisplayMode.FLOATING)
        }

        val padX = (bounds.width - bubblePx) / 2
        val padY = (bounds.height * 0.68f).roundToInt()
            .coerceIn(bounds.topInset, (bounds.height - bounds.bottomInset - bubblePx).coerceAtLeast(bounds.topInset))

        AnyaOverlayStateBus.updateCompanion(
            emotion = com.example.voice_engine.AnyaEmotion.EXCITED,
            pose = AnyaPoseKey.EXCITED,
            speechBubbleText = "Space suit ON! Sitting in rocket! Say \"3 2 1\"! 🚀",
            isCrying = false,
            isFainted = false,
        )
        AnyaOverlayStateBus.setTravelState(
            AnyaTravelMode.ROCKET_READY,
            pausedForPat = false,
            bubbleText = "Space suit ON! Sitting in rocket! Say \"3 2 1\"! 🚀",
        )

        travelJob = serviceScope.launch {
            val startX = lp.x.toFloat()
            val startY = lp.y.toFloat()
            val steps = 20
            for (i in 1..steps) {
                val f = i.toFloat() / steps
                lp.x = (startX + (padX - startX) * f).roundToInt()
                lp.y = (startY + (padY - startY) * f).roundToInt()
                safeUpdateViewLayout(root, lp)
                delay(16L)
            }
            // Gentle engine warm-up wiggle while waiting for "3 2 1"!
            while (AnyaOverlayStateBus.state.value.travelMode == AnyaTravelMode.ROCKET_READY) {
                val t = SystemClock.elapsedRealtime()
                img.translationX = sin(t / 70.0).toFloat() * dp(1.5f)
                img.rotation = sin(t / 120.0).toFloat() * 2.5f
                delay(32L)
            }
            img.translationX = 0f
            img.rotation = 0f
        }
    }

    private fun parachuteDropIn() {
        val root = rootContainer ?: return
        val lp = layoutParams ?: return
        val img = spriteView ?: return
        val bounds = screenMetrics()
        val bubblePx = bubbleFrame?.width?.takeIf { it > 0 } ?: baseBubblePx

        travelJob?.cancel()
        pausedTravelPlan = null
        snapAnimator?.cancel()
        overlayReactionClearJob?.cancel()

        if (currentMode != OverlayDisplayMode.FLOATING) {
            AnyaOverlayStateBus.setMode(OverlayDisplayMode.FLOATING)
        }

        val centerX = ((bounds.width - bubblePx) / 2).toFloat()
        val startY = bounds.cameraBottomPx.toFloat() - dp(40f)
        val landingY = (bounds.height * 0.42f)
            .coerceIn((bounds.topInset + dp(40f)).toFloat(), bounds.height - bounds.bottomInset - bubblePx.toFloat())

        val bubbleText = AnyaOverlayStateBus.state.value.speechBubbleText.ifBlank { "I'm here!! Parachute landing! 🪂" }
        AnyaOverlayStateBus.setTravelState(
            AnyaTravelMode.PARACHUTE_DESCENT,
            pausedForPat = false,
            bubbleText = bubbleText,
        )

        travelJob = serviceScope.launch {
            val dropMs = 1900L
            val startMs = SystemClock.elapsedRealtime()
            while (true) {
                val t = ((SystemClock.elapsedRealtime() - startMs).toFloat() / dropMs).coerceIn(0f, 1f)
                val eased = 1f - (1f - t) * (1f - t)
                val sway = sin(t * Math.PI * 5.0).toFloat() * dp(28f) * (1f - t * 0.35f)
                lp.x = (centerX + sway).roundToInt().coerceIn(edgeMarginPx, (bounds.width - bubblePx - edgeMarginPx).coerceAtLeast(edgeMarginPx))
                lp.y = (startY + (landingY - startY) * eased).roundToInt()
                safeUpdateViewLayout(root, lp)
                img.rotation = sin(t * Math.PI * 5.0).toFloat() * 15f * (1f - t * 0.4f)
                if (t >= 1f) break
                delay(16L)
            }
            // Soft squash-and-bounce landing!
            img.rotation = 0f
            img.animate().scaleX(1.12f).scaleY(0.88f).setDuration(90L)
                .withEndAction {
                    img.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
                }.start()
            AnyaOverlayStateBus.setTravelState(AnyaTravelMode.IDLE, pausedForPat = false, bubbleText = bubbleText)
        }
    }

    private fun blastOffFromLaunchpad() {
        val root = rootContainer ?: return
        val lp = layoutParams ?: return
        val img = spriteView ?: return
        val bounds = screenMetrics()
        val bubblePx = bubbleFrame?.width?.takeIf { it > 0 } ?: baseBubblePx

        travelJob?.cancel()
        pausedTravelPlan = null
        snapAnimator?.cancel()
        overlayReactionClearJob?.cancel()

        if (currentMode != OverlayDisplayMode.FLOATING) {
            AnyaOverlayStateBus.setMode(OverlayDisplayMode.FLOATING)
        }

        val startX = lp.x.toFloat()
        val startY = lp.y.toFloat()
        val topY = bounds.cameraBottomPx.toFloat() + dp(10f)
        val returnY = (bounds.height * 0.56f).coerceIn(topY + dp(80f), bounds.height - bounds.bottomInset - bubblePx.toFloat())

        travelJob = serviceScope.launch {
            AnyaOverlayStateBus.updateCompanion(
                emotion = com.example.voice_engine.AnyaEmotion.EXCITED,
                pose = AnyaPoseKey.EXCITED,
                speechBubbleText = "3... 2... 1... BLAST OFF!! 🚀",
                isCrying = false,
                isFainted = false,
            )
            AnyaOverlayStateBus.setTravelState(
                AnyaTravelMode.ROCKET_ASCENT,
                pausedForPat = false,
                bubbleText = "3... 2... 1... BLAST OFF!! 🚀",
            )
            // Quick ignition rumble before shooting upward!
            repeat(8) { idx ->
                img.translationX = if (idx % 2 == 0) dp(4f).toFloat() else -dp(4f).toFloat()
                delay(35L)
            }
            img.translationX = 0f

            // Shoot straight up to space!
            val ascentMs = 1150L
            val ascentStart = SystemClock.elapsedRealtime()
            while (true) {
                val t = ((SystemClock.elapsedRealtime() - ascentStart).toFloat() / ascentMs).coerceIn(0f, 1f)
                val eased = t * t * (3f - 2f * t)
                lp.x = startX.roundToInt()
                lp.y = (startY + (topY - startY) * eased).roundToInt()
                safeUpdateViewLayout(root, lp)
                img.rotation = sin(t * Math.PI * 10.0).toFloat() * 5f
                if (t >= 1f) break
                delay(16L)
            }

            AnyaOverlayStateBus.setTravelState(
                AnyaTravelMode.ROCKET_ASCENT,
                pausedForPat = false,
                bubbleText = "Weee!! Reached space! ✨",
            )
            delay(650L)

            // Gently parachute back down!
            AnyaOverlayStateBus.setTravelState(
                AnyaTravelMode.PARACHUTE_DESCENT,
                pausedForPat = false,
                bubbleText = "Parachuting back home~",
            )
            val chuteMs = 1900L
            val chuteStart = SystemClock.elapsedRealtime()
            while (true) {
                val t = ((SystemClock.elapsedRealtime() - chuteStart).toFloat() / chuteMs).coerceIn(0f, 1f)
                val sway = sin(t * Math.PI * 5.0).toFloat() * dp(24f)
                lp.x = (startX + sway).roundToInt().coerceIn(edgeMarginPx, (bounds.width - bubblePx - edgeMarginPx).coerceAtLeast(edgeMarginPx))
                lp.y = (topY + (returnY - topY) * t).roundToInt()
                safeUpdateViewLayout(root, lp)
                img.rotation = sin(t * Math.PI * 5.0).toFloat() * 14f
                if (t >= 1f) break
                delay(16L)
            }

            img.rotation = 0f
            img.translationX = 0f
            img.translationY = 0f
            AnyaOverlayStateBus.setTravelState(AnyaTravelMode.IDLE, pausedForPat = false, bubbleText = "")
            AnyaOverlayStateBus.updateCompanion(
                emotion = com.example.voice_engine.AnyaEmotion.HAPPY,
                pose = AnyaPoseKey.HAPPY,
                speechBubbleText = "",
                isCrying = false,
                isFainted = false,
            )
        }
    }

    private fun executeTravelPlan(plan: AnyaTravelPlan) {
        val root = rootContainer ?: return
        val lp = layoutParams ?: return
        val img = spriteView ?: return
        val bubblePx = bubbleFrame?.width?.takeIf { it > 0 } ?: baseBubblePx

        travelJob?.cancel()
        pausedTravelPlan = null
        snapAnimator?.cancel()
        overlayReactionClearJob?.cancel()

        // Make sure Anya leaves Peek mode before walking/rocketing across the screen
        if (currentMode != OverlayDisplayMode.FLOATING) {
            AnyaOverlayStateBus.setMode(OverlayDisplayMode.FLOATING)
        }

        val startX = lp.x.toFloat()
        val startY = lp.y.toFloat()
        val endX = plan.targetX - bubblePx / 2f
        val endY = plan.targetY - bubblePx / 2f
        val facingRight = endX >= startX

        val startBubble = when (plan.mode) {
            AnyaTravelMode.ROCKET_ASCENT -> "Space suit ON! Blast off to ${plan.targetLabel}!"
            AnyaTravelMode.PARACHUTE_DESCENT -> "Parachute open! Floating down~"
            AnyaTravelMode.SLIDE_DESCENT -> "Weeee! Sliding down!"
            else -> "Walking to ${plan.targetLabel}!"
        }
        val travelPose = when (plan.mode) {
            AnyaTravelMode.ROCKET_ASCENT -> AnyaPoseKey.EXCITED
            AnyaTravelMode.PARACHUTE_DESCENT -> AnyaPoseKey.HAPPY
            AnyaTravelMode.SLIDE_DESCENT -> AnyaPoseKey.EXCITED
            else -> AnyaPoseKey.WALK
        }
        AnyaOverlayStateBus.updateCompanion(
            emotion = com.example.voice_engine.AnyaEmotion.EXCITED,
            pose = travelPose,
            speechBubbleText = startBubble,
            isCrying = false,
            isFainted = false,
        )
        AnyaOverlayStateBus.setTravelState(plan.mode, pausedForPat = false, bubbleText = startBubble)

        travelJob = serviceScope.launch {
            val startTime = SystemClock.elapsedRealtime()
            val duration = plan.durationMs.coerceAtLeast(800L)
            while (true) {
                if (SkydiveAccessibilityService.emergencyStopRequested) {
                    AnyaOverlayStateBus.setTravelState(AnyaTravelMode.IDLE, pausedForPat = false, bubbleText = "")
                    return@launch
                }
                val elapsed = SystemClock.elapsedRealtime() - startTime
                val t = (elapsed.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

                // Check for playful rock trip while walking!
                if (plan.willTripOnRock && t >= plan.rockTripFraction) {
                    pausedTravelPlan = plan.copy(fromX = lp.x + bubblePx / 2f, fromY = lp.y + bubblePx / 2f)
                    img.rotation = -70f
                    img.translationY = 0f
                    AnyaOverlayStateBus.updateCompanion(
                        emotion = com.example.voice_engine.AnyaEmotion.SAD,
                        pose = AnyaPoseKey.SAD,
                        speechBubbleText = "Ow! Tripped on a rock! Pat me to try again~",
                        isCrying = true,
                        isFainted = false,
                    )
                    AnyaOverlayStateBus.setTravelState(
                        AnyaTravelMode.ROCK_TRIP_CRYING,
                        pausedForPat = true,
                        bubbleText = "Ow! Tripped on a rock! Pat me to try again~",
                    )
                    return@launch
                }

                // Check for rare comedic rocket crash mid-flight!
                if (plan.willRocketCrash && t >= plan.crashFraction) {
                    pausedTravelPlan = plan.copy(fromX = lp.x + bubblePx / 2f, fromY = lp.y + bubblePx / 2f)
                    img.rotation = -58f
                    img.translationY = 0f
                    AnyaOverlayStateBus.updateCompanion(
                        emotion = com.example.voice_engine.AnyaEmotion.SURPRISED,
                        pose = AnyaPoseKey.SURPRISED,
                        speechBubbleText = "Whoa! Rocket bonked a cloud! Pat me to retry~",
                        isCrying = false,
                        isFainted = true,
                    )
                    AnyaOverlayStateBus.setTravelState(
                        AnyaTravelMode.ROCKET_CRASH,
                        pausedForPat = true,
                        bubbleText = "Whoa! Rocket bonked a cloud! Pat me to retry~",
                    )
                    return@launch
                }

                val eased = when (plan.mode) {
                    AnyaTravelMode.ROCKET_ASCENT -> t * t * (3f - 2f * t)
                    AnyaTravelMode.SLIDE_DESCENT -> 1f - (1f - t) * (1f - t)
                    else -> t
                }
                val swayX = when (plan.mode) {
                    AnyaTravelMode.PARACHUTE_DESCENT -> sin(t * Math.PI * 5.0).toFloat() * dp(22f)
                    else -> 0f
                }

                lp.x = (startX + (endX - startX) * eased + swayX).roundToInt()
                lp.y = (startY + (endY - startY) * eased).roundToInt()
                safeUpdateViewLayout(root, lp)

                when (plan.mode) {
                    AnyaTravelMode.WALKING -> {
                        img.scaleX = if (facingRight) 1f else -1f
                        img.translationY = -abs(sin(t * Math.PI * 8.0)).toFloat() * dp(9f)
                        img.rotation = sin(t * Math.PI * 8.0).toFloat() * 5f
                    }
                    AnyaTravelMode.ROCKET_ASCENT -> {
                        img.scaleX = if (facingRight) 1f else -1f
                        img.translationY = sin(t * Math.PI * 16.0).toFloat() * dp(3f)
                        img.rotation = if (facingRight) 8f else -8f
                    }
                    AnyaTravelMode.PARACHUTE_DESCENT -> {
                        img.scaleX = 1f
                        img.translationY = 0f
                        img.rotation = sin(t * Math.PI * 5.0).toFloat() * 14f
                    }
                    AnyaTravelMode.SLIDE_DESCENT -> {
                        img.scaleX = if (facingRight) 1f else -1f
                        img.translationY = 0f
                        img.rotation = if (facingRight) 18f else -18f
                    }
                    else -> Unit
                }

                if (t >= 1f) break
                delay(16L)
            }

            // Arrival ripple + tap!
            img.rotation = 0f
            img.translationY = 0f
            AnyaOverlayStateBus.setTravelState(
                AnyaTravelMode.TAPPING,
                pausedForPat = false,
                bubbleText = "Tap! Got ${plan.targetLabel}!",
            )
            playOverlayHitAnimation(AnyaHitZone.HEAD, hardHit = false)
            if (plan.executeRealTapOnArrival) {
                AnyaOverlayStateBus.emitBuddyEvent(
                    OverlayBuddyEvent.TravelArrived(plan.id, plan.targetX, plan.targetY, plan.targetLabel)
                )
            }
            delay(520L)
            AnyaOverlayStateBus.setTravelState(AnyaTravelMode.IDLE, pausedForPat = false, bubbleText = "")
            AnyaOverlayStateBus.updateCompanion(
                emotion = com.example.voice_engine.AnyaEmotion.HAPPY,
                pose = AnyaPoseKey.HAPPY,
                speechBubbleText = "",
                isCrying = false,
                isFainted = false,
            )
        }
    }

    private fun observeLipSyncBus() {
        serviceScope.launch {
            RealTimeLipSyncBus.frame.collect { frame ->
                applyLipSyncFrame(frame)
            }
        }
    }

    private fun applyLipSyncFrame(frame: LipSyncFrame) {
        val img = spriteView ?: return
        val halo = speakingHalo ?: return
        if (AnyaOverlayStateBus.state.value.dragBehavior != AnyaDragBehavior.IDLE) return

        if (frame.isSpeaking) {
            val bounceY = -dp(7f) * frame.amplitude
            val stretch = 1f + (0.10f * frame.amplitude)
            img.translationY = bounceY
            img.scaleY = stretch
            img.scaleX = if (img.scaleX < 0f) -(1f - 0.03f * frame.amplitude) else (1f - 0.03f * frame.amplitude)
            halo.alpha = (0.35f + 0.65f * frame.amplitude).coerceIn(0f, 1f)
            halo.scaleX = 0.94f + 0.14f * frame.amplitude
            halo.scaleY = 0.94f + 0.14f * frame.amplitude
        } else {
            img.translationY = 0f
            img.scaleY = 1f
            img.scaleX = if (currentMode == OverlayDisplayMode.PEEK_LEFT) -1f else 1f
            halo.alpha = 0f
        }
    }

    private fun renderSprite(state: OverlaySnapshot) {
        val img = spriteView ?: return
        val targetPose = when {
            state.dragBehavior == AnyaDragBehavior.FLYING_LEFT || state.dragBehavior == AnyaDragBehavior.FLYING_RIGHT ->
                AnyaPoseKey.EXCITED
            state.dragBehavior == AnyaDragBehavior.HANGING -> AnyaPoseKey.SURPRISED
            state.dragBehavior == AnyaDragBehavior.CLINGING_LEFT || state.dragBehavior == AnyaDragBehavior.CLINGING_RIGHT ->
                AnyaPoseKey.PEEK_EDGE
            state.mode == OverlayDisplayMode.PEEK_CAMERA ||
                state.mode == OverlayDisplayMode.PEEK_LEFT ||
                state.mode == OverlayDisplayMode.PEEK_RIGHT ->
                AnyaPoseKey.PEEK_EDGE
            else -> state.pose
        }
        val customPath = state.customSpritePaths[targetPose]
        if (targetPose == renderedPoseKey && customPath == renderedCustomPath) {
            if (state.dragBehavior == AnyaDragBehavior.IDLE) {
                img.scaleX = if (state.mode == OverlayDisplayMode.PEEK_LEFT) -1f else 1f
            }
            return
        }
        renderedPoseKey = targetPose
        renderedCustomPath = customPath
        recycleCustomBitmap()

        if (!customPath.isNullOrBlank() && File(customPath).exists()) {
            val decoded = try {
                BitmapFactory.decodeFile(customPath)
            } catch (_: Exception) {
                null
            }
            if (decoded != null) {
                customBitmap = decoded
                img.setImageBitmap(decoded)
                img.scaleX = if (state.mode == OverlayDisplayMode.PEEK_LEFT) -1f else 1f
                return
            }
        }
        img.setImageResource(targetPose.defaultDrawableRes)
        img.scaleX = if (state.mode == OverlayDisplayMode.PEEK_LEFT) -1f else 1f
    }

    private fun applyModeAndGeometry(mode: OverlayDisplayMode, animate: Boolean) {
        val root = rootContainer ?: return
        val frame = bubbleFrame ?: return
        val lp = layoutParams ?: return
        val state = AnyaOverlayStateBus.state.value

        val targetSize = OverlayGeometryMath.computeBubbleSizePx(baseBubblePx, state.scale, mode)
        if (frame.layoutParams.width != targetSize || frame.layoutParams.height != targetSize) {
            frame.layoutParams = LinearLayout.LayoutParams(targetSize, targetSize)
        }

        val bounds = screenMetrics()
        val targetX: Int
        val targetY: Int
        if (mode == OverlayDisplayMode.PEEK_CAMERA) {
            val effectiveWindowW = root.width.takeIf { it > 0 } ?: targetSize
            val (camX, camY) = OverlayGeometryMath.computeCameraPeekPositionForCutout(
                screenWidthPx = bounds.width,
                windowWidthPx = effectiveWindowW,
                bubbleHeightPx = targetSize,
                cutoutCenterXPx = bounds.cameraCenterX,
                cutoutBottomPx = bounds.cameraBottomPx,
            )
            targetX = camX
            targetY = camY
        } else {
            val peekArg = if (mode == OverlayDisplayMode.PEEK_LEFT || mode == OverlayDisplayMode.PEEK_RIGHT) mode else null
            targetX = OverlayGeometryMath.computeSnappedX(
                currentX = lp.x,
                screenWidthPx = bounds.width,
                bubbleWidthPx = targetSize,
                edgeMarginPx = edgeMarginPx,
                peekMode = peekArg,
            ).first
            targetY = OverlayGeometryMath.clampY(lp.y, bounds.height, targetSize, bounds.topInset, bounds.bottomInset)
        }

        if (animate) {
            safeUpdateViewLayout(root, lp)
            animateWindowPosition(lp.x, lp.y, targetX, targetY)
        } else {
            snapAnimator?.cancel()
            lp.x = targetX
            lp.y = targetY
            safeUpdateViewLayout(root, lp)
        }
    }

    private fun animateWindowPosition(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        val root = rootContainer ?: return
        val lp = layoutParams ?: return
        snapAnimator?.cancel()
        if (fromX == toX && fromY == toY) {
            safeUpdateViewLayout(root, lp)
            return
        }
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                lp.x = (fromX + (toX - fromX) * f).roundToInt()
                lp.y = (fromY + (toY - fromY) * f).roundToInt()
                safeUpdateViewLayout(root, lp)
            }
            start()
        }
    }

    private fun animateWindowX(fromX: Int, toX: Int) {
        val root = rootContainer ?: return
        val lp = layoutParams ?: return
        snapAnimator?.cancel()
        if (fromX == toX) {
            safeUpdateViewLayout(root, lp)
            return
        }
        snapAnimator = ValueAnimator.ofInt(fromX, toX).apply {
            duration = 210L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                lp.x = anim.animatedValue as Int
                safeUpdateViewLayout(root, lp)
            }
            start()
        }
    }

    private fun safeUpdateViewLayout(view: View, lp: WindowManager.LayoutParams) {
        if (view.isAttachedToWindow) {
            try {
                windowManager.updateViewLayout(view, lp)
            } catch (_: Exception) {
                // Window detached mid-animation
            }
        }
    }

    private fun detachOverlayWindow() {
        val root = rootContainer ?: return
        try {
            windowManager.removeViewImmediate(root)
        } catch (_: Exception) {
            try {
                windowManager.removeView(root)
            } catch (_: Exception) {
                // Already removed
            }
        }
        rootContainer = null
        topSpeechBubbleView = null
        bottomSpeechBubbleView = null
        bubbleFrame = null
        spriteView = null
        fxOverlayView = null
        statusBadge = null
        speakingHalo = null
        quickActionBar = null
        layoutParams = null
    }

    private fun recycleCustomBitmap() {
        customBitmap?.takeIf { !it.isRecycled }?.recycle()
        customBitmap = null
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.overlay_channel_description)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val floatPending = serviceActionPendingIntent(1, ACTION_SET_MODE, OverlayDisplayMode.FLOATING)
        val peekPending = serviceActionPendingIntent(2, ACTION_SET_MODE, OverlayDisplayMode.PEEK_CAMERA)
        val stopPending = serviceActionPendingIntent(3, ACTION_STOP, null)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText("Mode: ${currentMode.label} · ${getString(R.string.overlay_notification_text)}")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent)
            .addAction(0, "Float", floatPending)
            .addAction(0, "Peek", peekPending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private fun refreshNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun serviceActionPendingIntent(
        reqCode: Int,
        action: String,
        mode: OverlayDisplayMode?,
    ): PendingIntent {
        val intent = Intent(this, AnyaOverlayService::class.java).apply {
            this.action = action
            if (mode != null) putExtra(EXTRA_MODE, mode.name)
        }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private data class ScreenBounds(
        val width: Int,
        val height: Int,
        val topInset: Int,
        val bottomInset: Int,
        val cameraCenterX: Int,
        val cameraBottomPx: Int,
    )

    private fun screenMetrics(): ScreenBounds {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val screenW = metrics.bounds.width()
            val screenH = metrics.bounds.height()
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()
            )
            val cutout = metrics.windowInsets.displayCutout
            // Pick the real top-most cutout rect closest to horizontal center (round punch-hole camera)
            val topCenterRect = cutout?.boundingRects
                ?.filter { it.top <= insets.top + dp(12f) && it.width() > 0 && it.height() > 0 }
                ?.minByOrNull { abs(it.centerX() - screenW / 2) }
            val camCenterX = topCenterRect?.centerX() ?: (screenW / 2)
            val camBottom = topCenterRect?.bottom ?: cutout?.safeInsetTop?.takeIf { it > 0 } ?: insets.top
            ScreenBounds(
                width = screenW,
                height = screenH,
                topInset = insets.top + dp(6f),
                bottomInset = insets.bottom + dp(8f),
                cameraCenterX = camCenterX,
                cameraBottomPx = camBottom.coerceAtLeast(dp(20f)),
            )
        } else {
            val dm = resources.displayMetrics
            ScreenBounds(
                width = dm.widthPixels,
                height = dm.heightPixels,
                topInset = dp(28f),
                bottomInset = dp(48f),
                cameraCenterX = dm.widthPixels / 2,
                cameraBottomPx = dp(32f),
            )
        }
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).roundToInt()

    /**
     * Lightweight Canvas view drawing animated falling teardrops when crying,
     * orbiting golden dizzy stars when fainted, blanket peek, and playful travel props:
     * tripping rock, space helmet + rocket flames, rocket crash smoke, billowing parachute,
     * neon slide rail, and expanding arrival tap ripple!
     */
    private class BuddyFxOverlayView(context: Context) : View(context) {
        private var isCrying = false
        private var isFainted = false
        private var isBlanketPeek = false
        private var travelMode: AnyaTravelMode = AnyaTravelMode.IDLE

        private val tearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 56, 189, 248)
            style = Paint.Style.FILL
        }
        private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(245, 251, 191, 36)
            style = Paint.Style.FILL
        }
        private val blanketFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(242, 30, 41, 78)
            style = Paint.Style.FILL
        }
        private val blanketFoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 56, 74, 130)
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
        }
        private val blanketTrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 255, 134, 181)
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
        }
        private val rockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 100, 116, 139)
            style = Paint.Style.FILL
        }
        private val rockStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 51, 65, 85)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val helmetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(55, 186, 230, 253)
            style = Paint.Style.FILL
        }
        private val helmetRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 224, 242, 254)
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        private val rocketBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(245, 241, 245, 249)
            style = Paint.Style.FILL
        }
        private val rocketAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(245, 255, 134, 181)
            style = Paint.Style.FILL
        }
        private val flamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(240, 251, 146, 60)
            style = Paint.Style.FILL
        }
        private val smokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 203, 213, 225)
            style = Paint.Style.FILL
        }
        private val cordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 248, 250, 252)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        private val chuteCyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 56, 189, 248)
            style = Paint.Style.FILL
        }
        private val slidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 56, 189, 248)
            style = Paint.Style.STROKE
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
        }
        private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 255, 134, 181)
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        private val blanketPath = android.graphics.Path()
        private val chuteRect = android.graphics.RectF()

        fun updateFx(
            crying: Boolean,
            fainted: Boolean,
            blanketPeek: Boolean,
            travelMode: AnyaTravelMode = AnyaTravelMode.IDLE,
        ) {
            val changed = crying != isCrying ||
                fainted != isFainted ||
                blanketPeek != isBlanketPeek ||
                travelMode != this.travelMode
            isCrying = crying
            isFainted = fainted
            isBlanketPeek = blanketPeek
            this.travelMode = travelMode
            if (changed) invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val needsAnim = isCrying || isFainted ||
                travelMode == AnyaTravelMode.ROCKET_READY ||
                travelMode == AnyaTravelMode.ROCKET_ASCENT ||
                travelMode == AnyaTravelMode.ROCKET_CRASH ||
                travelMode == AnyaTravelMode.TAPPING ||
                travelMode == AnyaTravelMode.SLIDE_DESCENT
            if (!needsAnim && !isBlanketPeek && travelMode == AnyaTravelMode.IDLE) return

            val w = width.toFloat()
            val h = height.toFloat()
            val t = (SystemClock.elapsedRealtime() % 1800L) / 1800f

            // Parachute canopy + suspension cords overhead
            if (travelMode == AnyaTravelMode.PARACHUTE_DESCENT) {
                chuteRect.set(w * 0.08f, h * 0.02f, w * 0.92f, h * 0.44f)
                canvas.drawArc(chuteRect, 180f, 180f, true, rocketAccentPaint)
                chuteRect.set(w * 0.28f, h * 0.02f, w * 0.72f, h * 0.44f)
                canvas.drawArc(chuteRect, 180f, 180f, true, chuteCyanPaint)
                canvas.drawLine(w * 0.14f, h * 0.23f, w * 0.40f, h * 0.54f, cordPaint)
                canvas.drawLine(w * 0.86f, h * 0.23f, w * 0.60f, h * 0.54f, cordPaint)
                canvas.drawLine(w * 0.50f, h * 0.23f, w * 0.50f, h * 0.52f, cordPaint)
            }

            // Glowing slanted slide rail beneath Anya
            if (travelMode == AnyaTravelMode.SLIDE_DESCENT) {
                canvas.drawLine(w * 0.04f, h * 0.56f, w * 0.96f, h * 0.96f, slidePaint)
                canvas.drawLine(w * 0.04f, h * 0.61f, w * 0.96f, h * 1.0f, blanketTrimPaint)
                val sparkleX = w * (0.12f + (t * 0.8f) % 0.8f)
                val sparkleY = h * (0.58f + (t * 0.4f) % 0.4f)
                canvas.drawCircle(sparkleX, sparkleY, w * 0.032f, starPaint)
            }

            // Space helmet bubble + retro rocket booster (ready on launchpad OR blasting off!)
            if (travelMode == AnyaTravelMode.ROCKET_READY || travelMode == AnyaTravelMode.ROCKET_ASCENT) {
                val isLaunching = travelMode == AnyaTravelMode.ROCKET_ASCENT
                // Helmet dome over head
                canvas.drawCircle(w * 0.5f, h * 0.36f, w * 0.34f, helmetPaint)
                canvas.drawCircle(w * 0.5f, h * 0.36f, w * 0.34f, helmetRimPaint)
                // Glossy curved visor shine
                canvas.drawCircle(w * 0.36f, h * 0.24f, w * 0.055f, rocketBodyPaint)

                // Cute rocket pod beneath feet
                blanketPath.reset()
                blanketPath.moveTo(w * 0.30f, h * 0.72f)
                blanketPath.lineTo(w * 0.70f, h * 0.72f)
                blanketPath.lineTo(w * 0.64f, h * 0.88f)
                blanketPath.lineTo(w * 0.36f, h * 0.88f)
                blanketPath.close()
                canvas.drawPath(blanketPath, rocketBodyPaint)
                canvas.drawCircle(w * 0.5f, h * 0.80f, w * 0.055f, rocketAccentPaint)

                if (isLaunching) {
                    // Full roaring flickering exhaust flame
                    val flicker = 0.08f + abs(sin(t * Math.PI * 14.0)).toFloat() * 0.14f
                    blanketPath.reset()
                    blanketPath.moveTo(w * 0.40f, h * 0.88f)
                    blanketPath.lineTo(w * 0.60f, h * 0.88f)
                    blanketPath.lineTo(w * 0.50f, h * (0.90f + flicker))
                    blanketPath.close()
                    canvas.drawPath(blanketPath, flamePaint)
                } else {
                    // Gentle white steam puffs curling off the launch pad waiting for "3 2 1"!
                    for (i in 0..2) {
                        val p = (t + i * 0.33f) % 1f
                        smokePaint.alpha = ((1f - p) * 165).toInt().coerceIn(0, 255)
                        val sx = w * (0.34f + i * 0.16f) + (if (i == 0) -p else p) * w * 0.08f
                        val sy = h * (0.90f - p * 0.08f)
                        canvas.drawCircle(sx, sy, w * (0.045f + p * 0.04f), smokePaint)
                    }
                }
            }

            // Comedic rocket crash smoke puffs
            if (travelMode == AnyaTravelMode.ROCKET_CRASH) {
                for (i in 0..3) {
                    val p = (t + i * 0.25f) % 1f
                    smokePaint.alpha = ((1f - p) * 200).toInt().coerceIn(0, 255)
                    val sx = w * (0.28f + i * 0.15f)
                    val sy = h * (0.76f - p * 0.28f)
                    canvas.drawCircle(sx, sy, w * (0.06f + p * 0.07f), smokePaint)
                }
            }

            // Jagged grey rock pebble beside Anya when she trips & cries!
            if (travelMode == AnyaTravelMode.ROCK_TRIP_CRYING) {
                blanketPath.reset()
                blanketPath.moveTo(w * 0.12f, h * 0.90f)
                blanketPath.lineTo(w * 0.18f, h * 0.74f)
                blanketPath.lineTo(w * 0.30f, h * 0.72f)
                blanketPath.lineTo(w * 0.38f, h * 0.84f)
                blanketPath.lineTo(w * 0.34f, h * 0.92f)
                blanketPath.close()
                canvas.drawPath(blanketPath, rockPaint)
                canvas.drawPath(blanketPath, rockStrokePaint)
            }

            // Expanding arrival tap ripple ring
            if (travelMode == AnyaTravelMode.TAPPING) {
                val p = (SystemClock.elapsedRealtime() % 520L) / 520f
                ripplePaint.alpha = ((1f - p) * 235).toInt().coerceIn(0, 255)
                canvas.drawCircle(w * 0.5f, h * 0.5f, w * (0.14f + p * 0.38f), ripplePaint)
            }

            // Cozy draped blanket pulled up across lower face/shoulders when peeking beside the camera
            if (isBlanketPeek) {
                blanketPath.reset()
                blanketPath.moveTo(0f, h * 0.62f)
                blanketPath.quadTo(w * 0.5f, h * 0.44f, w, h * 0.62f)
                blanketPath.lineTo(w, h)
                blanketPath.lineTo(0f, h)
                blanketPath.close()
                canvas.drawPath(blanketPath, blanketFillPaint)

                blanketPath.reset()
                blanketPath.moveTo(0f, h * 0.62f)
                blanketPath.quadTo(w * 0.5f, h * 0.44f, w, h * 0.62f)
                canvas.drawPath(blanketPath, blanketFoldPaint)

                blanketPath.reset()
                blanketPath.moveTo(w * 0.08f, h * 0.67f)
                blanketPath.quadTo(w * 0.5f, h * 0.52f, w * 0.92f, h * 0.67f)
                canvas.drawPath(blanketPath, blanketTrimPaint)

                canvas.drawCircle(w * 0.24f, h * 0.78f, w * 0.028f, starPaint)
                canvas.drawCircle(w * 0.76f, h * 0.78f, w * 0.028f, starPaint)
                canvas.drawCircle(w * 0.5f, h * 0.85f, w * 0.024f, tearPaint)
            }

            if (isCrying) {
                for (i in 0..3) {
                    val phase = (t + i * 0.25f) % 1f
                    val leftSide = i % 2 == 0
                    val x = w * (if (leftSide) 0.34f else 0.66f) + (if (leftSide) -phase else phase) * (w * 0.08f)
                    val y = h * 0.42f + phase * (h * 0.36f)
                    val r = (w * 0.045f) * (1f - phase * 0.35f)
                    tearPaint.alpha = ((1f - phase) * 235).toInt().coerceIn(0, 255)
                    canvas.drawCircle(x, y, r, tearPaint)
                }
            }

            if (isFainted) {
                val cx = w * 0.5f
                val cy = h * 0.22f
                val rx = w * 0.28f
                val ry = h * 0.07f
                for (i in 0..2) {
                    val angle = (t * Math.PI * 2.0) + (i * Math.PI * 2.0 / 3.0)
                    val sx = cx + (cos(angle) * rx).toFloat()
                    val sy = cy + (sin(angle) * ry).toFloat()
                    canvas.drawCircle(sx, sy, w * 0.045f, starPaint)
                }
            }

            if (needsAnim) {
                postInvalidateOnAnimation()
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "anya_overlay_channel"
        const val NOTIFICATION_ID = 6001
        const val ACTION_SET_MODE = "com.example.overlay.ACTION_SET_MODE"
        const val ACTION_STOP = "com.example.overlay.ACTION_STOP"
        const val ACTION_EMERGENCY_STOP = "com.example.overlay.ACTION_EMERGENCY_STOP"
        const val EXTRA_MODE = "extra_overlay_mode"

        fun startOverlay(context: Context, mode: OverlayDisplayMode = OverlayDisplayMode.FLOATING) {
            if (!Settings.canDrawOverlays(context)) {
                AnyaOverlayStateBus.setError("Grant \"Display over other apps\" permission first.")
                return
            }
            val intent = Intent(context, AnyaOverlayService::class.java).apply {
                action = ACTION_SET_MODE
                putExtra(EXTRA_MODE, mode.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun setOverlayMode(context: Context, mode: OverlayDisplayMode) {
            if (!AnyaOverlayStateBus.state.value.isServiceRunning) {
                if (mode != OverlayDisplayMode.HIDDEN) {
                    startOverlay(context, mode)
                }
                return
            }
            AnyaOverlayStateBus.setMode(mode)
        }

        fun stopOverlay(context: Context) {
            context.stopService(Intent(context, AnyaOverlayService::class.java))
            AnyaOverlayStateBus.setServiceRunning(false)
        }
    }
}
