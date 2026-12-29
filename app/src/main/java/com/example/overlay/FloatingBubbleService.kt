package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.VesperApp
import com.example.data.local.ChatMessageEntity
import com.example.data.model.AssistantStatus
import com.example.voice.VoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * System-wide draggable, collapsible floating assistant bubble.
 * Syncs with the main app's active chat session via SessionBridge & VesperRepository.
 */
class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var app: VesperApp
    private lateinit var voiceManager: VoiceManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var rootView: FrameLayout? = null
    private var collapsedOrb: FrameLayout? = null
    private var orbStatusRing: View? = null
    private var orbLabel: TextView? = null
    private var expandedPanel: LinearLayout? = null
    private var statusBadge: TextView? = null
    private var transcriptContainer: LinearLayout? = null
    private var transcriptScroll: ScrollView? = null
    private var inputField: EditText? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var isExpanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as VesperApp
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        voiceManager = VoiceManager(this)

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        setupOverlayView()
        observeSharedState()
        SessionBridge.setBubbleRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun setupOverlayView() {
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(180)
        }
        layoutParams = params

        val root = FrameLayout(this)

        // --- Collapsed Floating Orb ---
        val orbSize = dp(60)
        val orb = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(orbSize, orbSize)
        }

        val ring = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E6061321"))
                setStroke(dp(3), Color.parseColor("#00E5FF"))
            }
            layoutParams = FrameLayout.LayoutParams(orbSize, orbSize)
        }
        orbStatusRing = ring

        val core = TextView(this).apply {
            text = "V"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        orbLabel = core

        orb.addView(ring)
        orb.addView(core)
        attachDragAndTapListener(orb) { expandPanel() }
        collapsedOrb = orb

        // --- Expanded Compact Transcript Panel ---
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor("#F008111D"))
                setStroke(dp(1), Color.parseColor("#2A5B73"))
            }
            layoutParams = FrameLayout.LayoutParams(dp(300), FrameLayout.LayoutParams.WRAP_CONTENT)
        }

        // Header Row
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val title = TextView(this).apply {
            text = "VESPER"
            setTextColor(Color.parseColor("#EBF6FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.14f
        }
        val badge = TextView(this).apply {
            text = "READY"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#0C2C38"))
                setStroke(dp(1), Color.parseColor("#1E697D"))
            }
        }
        statusBadge = badge

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        val openAppBtn = TextView(this).apply {
            text = "OPEN"
            setTextColor(Color.parseColor("#93AEBF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener {
                val launch = Intent(this@FloatingBubbleService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(launch)
                collapsePanel()
            }
        }
        val collapseBtn = TextView(this).apply {
            text = "—"
            setTextColor(Color.parseColor("#EBF6FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(dp(10), dp(4), dp(8), dp(4))
            setOnClickListener { collapsePanel() }
        }
        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FF5E73"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener { stopSelf() }
        }
        header.addView(title)
        header.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        header.addView(badge)
        header.addView(spacer)
        header.addView(openAppBtn)
        header.addView(collapseBtn)
        header.addView(closeBtn)
        attachDragAndTapListener(header) {}

        // Transcript area
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(170),
            )
        }
        val messagesCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }
        scroll.addView(messagesCol)
        transcriptScroll = scroll
        transcriptContainer = messagesCol

        // Controls row
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        val edit = EditText(this).apply {
            hint = "Ask Vesper…"
            setHintTextColor(Color.parseColor("#5E7A8D"))
            setTextColor(Color.parseColor("#EBF6FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 2
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#112133"))
                setStroke(dp(1), Color.parseColor("#214156"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { makeFocusable(true) }
        }
        inputField = edit

        val micBtn = TextView(this).apply {
            text = "MIC"
            setTextColor(Color.parseColor("#050911"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#00E5FF"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(6) }
            setOnClickListener { triggerBubbleVoice() }
        }

        val sendBtn = TextView(this).apply {
            text = "➤"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(4) }
            setOnClickListener {
                val query = edit.text?.toString()?.trim().orEmpty()
                if (query.isNotEmpty()) {
                    edit.setText("")
                    makeFocusable(false)
                    sendOverlayMessage(query, isVoice = false)
                }
            }
        }

        inputRow.addView(edit)
        inputRow.addView(micBtn)
        inputRow.addView(sendBtn)

        panel.addView(header)
        panel.addView(scroll)
        panel.addView(inputRow)
        expandedPanel = panel

        root.addView(orb)
        root.addView(panel)
        rootView = root

        runCatching { windowManager.addView(root, params) }
    }

    private fun observeSharedState() {
        serviceScope.launch {
            SessionBridge.status.collectLatest { st ->
                statusBadge?.text = st.label
                val ringColor = when (st) {
                    AssistantStatus.READY -> "#00E5FF"
                    AssistantStatus.LISTENING -> "#10E88F"
                    AssistantStatus.THINKING -> "#FFB547"
                    AssistantStatus.SPEAKING -> "#A88BFF"
                }
                (orbStatusRing?.background as? GradientDrawable)?.setStroke(dp(3), Color.parseColor(ringColor))
                orbLabel?.setTextColor(Color.parseColor(ringColor))
                statusBadge?.setTextColor(Color.parseColor(ringColor))
            }
        }

        serviceScope.launch {
            SessionBridge.recentMessages.collectLatest { msgs ->
                renderTranscript(msgs)
            }
        }
    }

    private fun renderTranscript(messages: List<ChatMessageEntity>) {
        val container = transcriptContainer ?: return
        container.removeAllViews()
        if (messages.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Tap MIC for Live Voice or type below — synced with your active Vesper chat."
                setTextColor(Color.parseColor("#93AEBF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(4), dp(12), dp(4), dp(12))
            }
            container.addView(empty)
            return
        }
        messages.takeLast(8).forEach { msg ->
            val isUser = msg.role == "user"
            val row = TextView(this).apply {
                text = msg.content
                setTextColor(
                    when {
                        msg.isError -> Color.parseColor("#FF5E73")
                        isUser -> Color.parseColor("#050911")
                        else -> Color.parseColor("#EBF6FA")
                    }
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(
                        when {
                            msg.isError -> Color.parseColor("#38131B")
                            isUser -> Color.parseColor("#00E5FF")
                            else -> Color.parseColor("#132234")
                        }
                    )
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(6)
                    if (isUser) marginStart = dp(28) else marginEnd = dp(18)
                }
            }
            container.addView(row)
        }
        transcriptScroll?.post { transcriptScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun triggerBubbleVoice() {
        if (voiceManager.isListening.value) {
            voiceManager.stopListening()
            return
        }
        if (voiceManager.isSpeaking.value || voiceManager.isTranscribing.value) {
            voiceManager.cancelListening()
            voiceManager.stopSpeaking()
            SessionBridge.setStatus(AssistantStatus.READY)
            return
        }
        serviceScope.launch {
            val voiceCtx = app.repository.resolveVoiceContext()
            SessionBridge.setStatus(AssistantStatus.LISTENING)
            voiceManager.startListeningTurn(
                voiceContext = voiceCtx,
                onTranscriptReady = { transcript ->
                    sendOverlayMessage(transcript, isVoice = true)
                },
                onLiveTurnComplete = { userText, assistantText, providerName, modelId ->
                    serviceScope.launch {
                        val sid = SessionBridge.activeSessionId.value
                            ?: app.repository.createSession().also { SessionBridge.setActiveSessionId(it.id) }.id
                        if (!userText.isNullOrBlank()) {
                            app.repository.addMessage(sid, "user", userText, isVoice = true)
                        }
                        if (assistantText.isNotBlank()) {
                            app.repository.addMessage(sid, "assistant", assistantText, modelId, providerName, isVoice = true)
                        }
                        SessionBridge.setRecentMessages(app.repository.getMessages(sid))
                        SessionBridge.setStatus(AssistantStatus.READY)
                    }
                },
                onError = { msg ->
                    SessionBridge.setStatus(AssistantStatus.READY)
                    Toast.makeText(this@FloatingBubbleService, msg, Toast.LENGTH_SHORT).show()
                },
            )
        }
    }

    private fun sendOverlayMessage(text: String, isVoice: Boolean) {
        serviceScope.launch {
            SessionBridge.setStatus(AssistantStatus.THINKING)
            val sessionId = SessionBridge.activeSessionId.value
                ?: app.repository.createSession().also { SessionBridge.setActiveSessionId(it.id) }.id

            val res = app.repository.sendToAssistant(sessionId, text, isVoice = isVoice)
            val updated = app.repository.getMessages(sessionId)
            SessionBridge.setRecentMessages(updated)

            if (res.isSuccess) {
                val reply = res.getOrThrow().reply
                val prefs = app.repository.preferences.first()
                if (isVoice && prefs.voiceAutoSpeak) {
                    val voiceCtx = app.repository.resolveVoiceContext()
                    SessionBridge.setStatus(AssistantStatus.SPEAKING)
                    voiceManager.speakWithProvider(
                        text = reply,
                        voiceContext = voiceCtx,
                        onError = { err -> Toast.makeText(this@FloatingBubbleService, err, Toast.LENGTH_SHORT).show() },
                        onFinished = { SessionBridge.setStatus(AssistantStatus.READY) },
                    )
                } else {
                    SessionBridge.setStatus(AssistantStatus.READY)
                }
            } else {
                SessionBridge.setStatus(AssistantStatus.READY)
            }
        }
    }

    private fun expandPanel() {
        isExpanded = true
        collapsedOrb?.visibility = View.GONE
        expandedPanel?.visibility = View.VISIBLE
        layoutParams?.let { params ->
            runCatching { windowManager.updateViewLayout(rootView, params) }
        }
    }

    private fun collapsePanel() {
        isExpanded = false
        makeFocusable(false)
        expandedPanel?.visibility = View.GONE
        collapsedOrb?.visibility = View.VISIBLE
        layoutParams?.let { params ->
            runCatching { windowManager.updateViewLayout(rootView, params) }
        }
    }

    private fun makeFocusable(focusable: Boolean) {
        val params = layoutParams ?: return
        params.flags = if (focusable) {
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
        runCatching { windowManager.updateViewLayout(rootView, params) }
    }

    private fun attachDragAndTapListener(view: View, onTap: () -> Unit) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { windowManager.updateViewLayout(rootView, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        view.performClick()
                        onTap()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.bubble_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingBubbleService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.bubble_notification_title))
            .setContentText(getString(R.string.bubble_notification_text))
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.bubble_action_stop), stopIntent)
            .setOngoing(true)
            .build()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    override fun onDestroy() {
        SessionBridge.setBubbleRunning(false)
        voiceManager.release()
        serviceScope.cancel()
        rootView?.let { runCatching { windowManager.removeView(it) } }
        rootView = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "vesper_bubble_channel"
        private const val NOTIFICATION_ID = 4041
        private const val ACTION_STOP = "com.example.vesper.STOP_BUBBLE"

        fun start(context: Context) {
            val intent = Intent(context, FloatingBubbleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingBubbleService::class.java))
        }
    }
}
