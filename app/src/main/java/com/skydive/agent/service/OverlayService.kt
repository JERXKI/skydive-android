package com.skydive.agent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.skydive.agent.MainActivity
import com.skydive.agent.R
import com.skydive.agent.SkydiveApplication
import com.skydive.agent.agent.AgentPhase
import com.skydive.agent.agent.AgentUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Foreground overlay service providing:
 * 1) Draggable floating assistant bubble (single-tap to listen/cancel, double-tap to close)
 * 2) Always-accessible Stop pill & session countdown timer
 * 3) Non-touchable highlight/circle annotation layer
 * 4) Floating safety confirmation card for high-stakes actions while in other apps
 */
class OverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager

    private var bubbleView: LinearLayout? = null
    private var bubbleDot: TextView? = null
    private var bubbleLabel: TextView? = null
    private var stopPill: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var annotationView: AnnotationOverlayView? = null
    private var confirmCard: LinearLayout? = null
    private var confirmTitle: TextView? = null
    private var confirmReason: TextView? = null

    private var lastTapMs = 0L
    private var sessionStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Skydive bubble active"))

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val app = application as SkydiveApplication
        scope.launch {
            val settings = app.settingsRepository.settingsFlow.first()
            app.orchestrator.setOverlayRunning(true, settings.sessionMinutes)
            sessionStarted = true
        }

        attachAnnotationLayer()
        attachFloatingBubble()
        attachConfirmationCard()

        scope.launch {
            app.orchestrator.uiState.collect { state ->
                renderState(state)
                if (sessionStarted && !state.overlayRunning && state.sessionRemainingSec == 0 && !state.isBusy) {
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                (application as SkydiveApplication).orchestrator.stopImmediately()
                stopSelf()
            }
            ACTION_STOP_TASK -> {
                (application as SkydiveApplication).orchestrator.stopImmediately()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        val app = application as SkydiveApplication
        app.orchestrator.setOverlayRunning(false)
        removeViewSafe(bubbleView)
        removeViewSafe(annotationView)
        removeViewSafe(confirmCard)
        scope.cancel()
        super.onDestroy()
    }

    private fun renderState(state: AgentUiState) {
        val bubble = bubbleView ?: return
        val accentHex = when (state.phase) {
            AgentPhase.LISTENING -> "#10B981"
            AgentPhase.THINKING -> "#6366F1"
            AgentPhase.AWAITING_CONFIRMATION -> "#F59E0B"
            AgentPhase.EXECUTING -> "#38BDF8"
            AgentPhase.ERROR -> "#EF4444"
            else -> "#38BDF8"
        }

        val bg = GradientDrawable().apply {
            cornerRadius = 999f
            setColor(Color.parseColor("#E80B1020"))
            setStroke(4, Color.parseColor(accentHex))
        }
        bubble.background = bg
        bubbleDot?.setTextColor(Color.parseColor(accentHex))

        val timer = if (state.sessionRemainingSec > 0) {
            val m = state.sessionRemainingSec / 60
            val s = state.sessionRemainingSec % 60
            " %d:%02d".format(m, s)
        } else ""

        bubbleLabel?.text = when (state.phase) {
            AgentPhase.LISTENING -> "Listening…"
            AgentPhase.THINKING -> "Thinking…"
            AgentPhase.AWAITING_CONFIRMATION -> "Confirm"
            AgentPhase.EXECUTING -> "Acting…"
            AgentPhase.ERROR -> "Error"
            else -> "Skydive$timer"
        }

        stopPill?.visibility = if (state.isBusy || state.phase == AgentPhase.LISTENING) View.VISIBLE else View.GONE
        annotationView?.setAnnotation(state.activeHighlight)

        val pending = state.pendingConfirmation
        if (pending != null) {
            confirmTitle?.text = pending.action.label
            confirmReason?.text = pending.risk.reason
            confirmCard?.visibility = View.VISIBLE
        } else {
            confirmCard?.visibility = View.GONE
        }
    }

    private fun attachAnnotationLayer() {
        val view = AnnotationOverlayView(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        annotationView = view
        windowManager.addView(view, params)
    }

    private fun attachFloatingBubble() {
        val app = application as SkydiveApplication
        val density = resources.displayMetrics.density
        val padH = (14 * density).toInt()
        val padV = (9 * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, padV, padH, padV)
            elevation = 16f
        }

        val dot = TextView(this).apply {
            text = "●"
            textSize = 13f
            setPadding(0, 0, (8 * density).toInt(), 0)
        }
        val label = TextView(this).apply {
            text = "Skydive"
            setTextColor(Color.WHITE)
            textSize = 13f
            isAllCaps = false
        }
        val stop = TextView(this).apply {
            text = "STOP"
            setTextColor(Color.WHITE)
            textSize = 11f
            visibility = View.GONE
            setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(Color.parseColor("#EF4444"))
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = (10 * density).toInt()
            }
            layoutParams = lp
            setOnClickListener { app.orchestrator.stopImmediately() }
        }

        container.addView(dot)
        container.addView(label)
        container.addView(stop)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * density).toInt()
            y = (160 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapMs < 320L) {
                            app.orchestrator.stopImmediately()
                            stopSelf()
                        } else {
                            lastTapMs = now
                            val state = app.orchestrator.uiState.value
                            if (state.isBusy || state.phase == AgentPhase.LISTENING) {
                                app.orchestrator.stopImmediately()
                            } else {
                                app.orchestrator.startVoiceCommand()
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = container
        bubbleDot = dot
        bubbleLabel = label
        stopPill = stop
        bubbleParams = params
        windowManager.addView(container, params)
    }

    private fun attachConfirmationCard() {
        val app = application as SkydiveApplication
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
            background = GradientDrawable().apply {
                cornerRadius = 24f * density
                setColor(Color.parseColor("#F2121933"))
                setStroke(3, Color.parseColor("#F59E0B"))
            }
            elevation = 20f
        }

        val badge = TextView(this).apply {
            text = "CONFIRM ACTION"
            setTextColor(Color.parseColor("#FBBF24"))
            textSize = 11f
            setPadding(0, 0, 0, (4 * density).toInt())
        }
        val title = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 0, 0, (4 * density).toInt())
        }
        val reason = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            setPadding(0, 0, 0, (12 * density).toInt())
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val cancelBtn = Button(this).apply {
            text = "Cancel"
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = 16f * density
                setColor(Color.parseColor("#334155"))
            }
            setOnClickListener { app.orchestrator.cancelPendingAction() }
        }
        val allowBtn = Button(this).apply {
            text = "Allow Once"
            setTextColor(Color.parseColor("#0B1020"))
            background = GradientDrawable().apply {
                cornerRadius = 16f * density
                setColor(Color.parseColor("#FBBF24"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = (10 * density).toInt()
            }
            setOnClickListener { app.orchestrator.confirmPendingAction() }
        }
        row.addView(cancelBtn)
        row.addView(allowBtn)

        card.addView(badge)
        card.addView(title)
        card.addView(reason)
        card.addView(row)

        val params = WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - (32 * density).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (72 * density).toInt()
        }

        confirmCard = card
        confirmTitle = title
        confirmReason = reason
        windowManager.addView(card, params)
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun removeViewSafe(view: View?) {
        if (view != null) {
            runCatching { windowManager.removeView(view) }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.overlay_channel_description)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopTaskIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopServiceIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP_SERVICE),
            PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Skydive Assistant")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop Task", stopTaskIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close Bubble", stopServiceIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "skydive_overlay_channel"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_STOP_SERVICE = "com.skydive.agent.STOP_OVERLAY"
        const val ACTION_STOP_TASK = "com.skydive.agent.STOP_TASK"

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, OverlayService::class.java).setAction(ACTION_STOP_SERVICE)
            context.startService(intent)
        }
    }
}
