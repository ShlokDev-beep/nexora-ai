package com.nexora.quickai.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.math.roundToInt
import com.nexora.quickai.NexoraVoiceInputActivity
import com.nexora.quickai.R
import com.nexora.quickai.ui.NexoraOverlayViewModel
import io.noties.markwon.Markwon
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NexoraOverlayService : Service(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val orange = Color.rgb(255, 109, 0)
    private val white = Color.rgb(245, 245, 245)
    private val gray = Color.rgb(180, 180, 180)
    private val darkBg = Color.rgb(8, 8, 8)
    private val inputBg = Color.rgb(25, 25, 25)
    private val messageUserBg = Color.rgb(30, 30, 30)
    private val messageAssistantBg = Color.rgb(18, 18, 18)

    private lateinit var wm: WindowManager
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var root: FrameLayout
    private lateinit var pillContainer: LinearLayout
    private lateinit var dragHandle: TextView
    private lateinit var expandedContainer: LinearLayout
    private lateinit var input: EditText
    private lateinit var sendBtn: ImageButton
    private lateinit var voiceBtn: ImageButton
    private lateinit var settingsBtn: ImageButton
    private lateinit var closeBtn: ImageButton
    private lateinit var scrollView: ScrollView
    private lateinit var messagesContainer: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var thinkingIndicator: TextView

    private var viewModel: NexoraOverlayViewModel? = null
    private val markdown by lazy {
        Markwon.builder(this)
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TablePlugin.create(this))
            .build()
    }

    @Volatile private var alive = true
    private var isExpanded = false
    private var dragStartY = 0f
    private var dragStartX = 0f
    private var initialLpY = 0
    private var initialLpX = 0
    private val handler = android.os.Handler(Looper.getMainLooper())

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun sp(n: Float) = n

    private fun bg(color: Int, radius: Int = 18) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    override fun onCreate() {
        super.onCreate()

        // Foreground service notification
        val channel = "nexora_overlay"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(channel, "NEXORA AI", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, channel)
            .setContentTitle("NEXORA AI")
            .setContentText("Floating assistant active")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
        startForeground(101, notification)

        // ViewModel
        viewModel = ViewModelProvider(this, ViewModelProvider.AndroidViewModelFactory.getInstance(application))[NexoraOverlayViewModel::class.java]

        // WindowManager setup
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        // LayoutParams for overlay
        val screenWidth = resources.displayMetrics.widthPixels
        val pillWidth = (screenWidth * 0.85).roundToInt().coerceAtMost(dp(600)).coerceAtLeast(minOf(dp(280), screenWidth))
        
        lp = WindowManager.LayoutParams(
            pillWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(48)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        // Root container
        root = FrameLayout(this)

        // Build pill UI (collapsed state)
        buildPillUI()

        // Build expanded UI (hidden initially)
        buildExpandedUI()

        root.addView(pillContainer)
        root.addView(expandedContainer)

        // Drag handling on pill
        setupDragHandling()

        // Observe ViewModel state
        wm.addView(root, lp)
        observeViewModel()
    }

    private fun buildPillUI() {
        pillContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = resources.getDrawable(R.drawable.overlay_pill_background, theme)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
            isClickable = true
        }

        // Title
        val title = TextView(this).apply {
            text = "NEXORA"
            setTextColor(orange)
            textSize = sp(11f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(12), 0)
        }
        dragHandle = title
        pillContainer.addView(title, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // Input field in pill
        input = EditText(this).apply {
            hint = "Ask NEXORA AI…"
            setHintTextColor(gray)
            setTextColor(white)
            textSize = sp(14f)
            background = resources.getDrawable(R.drawable.bg_input, theme)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minLines = 1
            maxLines = 1
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
        }
        pillContainer.addView(input)

        // Voice button
        voiceBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setColorFilter(orange)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Voice input"
            setOnClickListener { launchVoiceInput() }
        }
        pillContainer.addView(voiceBtn, LinearLayout.LayoutParams(dp(36), dp(36)))

        // Send button
        sendBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_send)
            setColorFilter(orange)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Send"
            setOnClickListener { submitFromPill() }
        }
        pillContainer.addView(sendBtn, LinearLayout.LayoutParams(dp(36), dp(36)))
        val gear = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_preferences)
            setColorFilter(white)
            background = null
            contentDescription = "Settings"
            setOnClickListener { openSettings() }
        }
        pillContainer.addView(gear, LinearLayout.LayoutParams(dp(36), dp(36)))
        val close = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setColorFilter(white)
            background = null
            contentDescription = "Close assistant"
            setOnClickListener { dismissOverlay() }
        }
        pillContainer.addView(close, LinearLayout.LayoutParams(dp(36), dp(36)))
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                submitFromPill()
                true
            } else false
        }
        title.setOnClickListener { viewModel?.expand() }
    }

    private fun buildExpandedUI() {
        expandedContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = resources.getDrawable(R.drawable.overlay_pill_background, theme)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Header bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        val title = TextView(this).apply {
            text = "NEXORA AI"
            setTextColor(orange)
            textSize = sp(15f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(40), 1f))

        // Settings button
        settingsBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_preferences)
            setColorFilter(white)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Settings"
            setOnClickListener { openSettings() }
        }
        header.addView(settingsBtn)

        val minimize = ImageButton(this).apply {
            setImageResource(android.R.drawable.arrow_up_float)
            setColorFilter(white)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Collapse to pill"
            setOnClickListener { viewModel?.collapse() }
        }
        header.addView(minimize)

        // Close button
        closeBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setColorFilter(white)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Close"
            setOnClickListener { dismissOverlay() }
        }
        header.addView(closeBtn)

        expandedContainer.addView(header)

        // Status / thinking indicator
        thinkingIndicator = TextView(this).apply {
            text = "Local model working…"
            setTextColor(orange)
            textSize = sp(12f)
            visibility = View.GONE
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        expandedContainer.addView(thinkingIndicator)

        // Status text
        statusText = TextView(this).apply {
            setTextColor(gray)
            textSize = sp(11f)
            visibility = View.GONE
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        expandedContainer.addView(statusText)

        // Scrollable messages
        scrollView = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        messagesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        scrollView.addView(messagesContainer)

        expandedContainer.addView(scrollView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        // Input row at bottom
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }

        val expandedInput = EditText(this).apply {
            hint = "Continue conversation…"
            setHintTextColor(gray)
            setTextColor(white)
            textSize = sp(14f)
            background = resources.getDrawable(R.drawable.bg_input, theme)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minLines = 1
            maxLines = 4
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        inputRow.addView(expandedInput)

        val expandedVoiceBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            setColorFilter(orange)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Voice input"
            setOnClickListener { launchVoiceInput() }
        }
        inputRow.addView(expandedVoiceBtn)

        val expandedSendBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_send)
            setColorFilter(orange)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "Send"
            setOnClickListener { submitFromExpanded(expandedInput) }
        }
        inputRow.addView(expandedSendBtn)

        expandedContainer.addView(inputRow)

        // Keep reference to expanded input for submission
        // We'll swap the input reference when expanded
    }

    private fun setupDragHandling() {
        dragHandle.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartY = event.rawY
                    dragStartX = event.rawX
                    initialLpY = lp.y
                    initialLpX = lp.x
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaY = (event.rawY - dragStartY).toInt()
                    val deltaX = (event.rawX - dragStartX).toInt()
                    lp.y = (initialLpY + deltaY).coerceIn(0, resources.displayMetrics.heightPixels / 2)
                    lp.x = (initialLpX + deltaX).coerceIn(-resources.displayMetrics.widthPixels / 2, resources.displayMetrics.widthPixels / 2)
                    wm.updateViewLayout(root, lp)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (kotlin.math.abs(event.rawX - dragStartX) < dp(6) && kotlin.math.abs(event.rawY - dragStartY) < dp(6)) view.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    private fun observeViewModel() {
        serviceScope.launch {
            viewModel?.state?.collect { state ->
                if (alive) renderState(state)
            }
        }
    }

    private fun renderState(state: com.nexora.quickai.ui.OverlayState) {
        when (state) {
            is com.nexora.quickai.ui.OverlayState.Collapsed -> {
                input.hint = "Ask NEXORA AI…"
                if (isExpanded) collapseOverlay()
                pillContainer.visibility = View.VISIBLE
                expandedContainer.visibility = View.GONE
                // Update LP to pill width
                val screenWidth = resources.displayMetrics.widthPixels
                val pillWidth = (screenWidth * 0.85).roundToInt().coerceAtMost(dp(600)).coerceAtLeast(minOf(dp(280), screenWidth))
                lp.width = pillWidth
                wm.updateViewLayout(root, lp)
            }
            is com.nexora.quickai.ui.OverlayState.Expanded -> {
                if (!isExpanded) expandOverlay()
                renderMessages(state.messages, state.streamingContent, state.isStreaming, state.status)
            }
            is com.nexora.quickai.ui.OverlayState.Configuring -> {
                input.hint = "Open Settings to connect"
                showStatus(state.message ?: "Configure NEXORA AI")
            }
            is com.nexora.quickai.ui.OverlayState.Error -> {
                showStatus("Error: ${state.message}")
            }
        }
    }

    private fun expandOverlay() {
        isExpanded = true
        pillContainer.visibility = View.GONE
        expandedContainer.visibility = View.VISIBLE

        // Expand to full width
        val screenWidth = resources.displayMetrics.widthPixels
        val expandedWidth = (screenWidth * 0.9).roundToInt().coerceAtMost(dp(700)).coerceAtLeast(minOf(dp(300), screenWidth))
        lp.width = expandedWidth
        wm.updateViewLayout(root, lp)

        // Animate height expansion
        animateExpansion()
    }

    private fun collapseOverlay() {
        isExpanded = false
        expandedContainer.visibility = View.GONE
        pillContainer.visibility = View.VISIBLE

        // Collapse to pill width
        val screenWidth = resources.displayMetrics.widthPixels
        val pillWidth = (screenWidth * 0.85).roundToInt().coerceAtMost(dp(600)).coerceAtLeast(minOf(dp(280), screenWidth))
        lp.width = pillWidth
        wm.updateViewLayout(root, lp)

    }

    private fun animateExpansion() {
        // Calculate target height based on content
        val maxHeight = (resources.displayMetrics.heightPixels * 0.72).toInt()
        val targetHeight = (messagesContainer.height + dp(300)).coerceAtMost(maxHeight)
        
        expandedContainer.layoutParams = FrameLayout.LayoutParams(
            lp.width,
            targetHeight
        )
        wm.updateViewLayout(root, lp)
    }

    private fun renderMessages(
        messages: List<com.nexora.quickai.db.Message>,
        streamingContent: String?,
        isStreaming: Boolean,
        status: String?
    ) {
        messagesContainer.removeAllViews()

        val startIndex = 0

        for (i in startIndex until messages.size) {
            val msg = messages[i]
            val isUser = msg.role == "user"
            addMessageBubble(msg.content, isUser, msg.isStreaming)
        }

        // Add streaming indicator
        if (isStreaming && streamingContent != null) {
            thinkingIndicator.visibility = View.VISIBLE
            addMessageBubble(streamingContent, false, true)
        } else {
            thinkingIndicator.visibility = View.GONE
        }

        // Status
        status?.let {
            statusText.text = it
            statusText.visibility = View.VISIBLE
        } ?: run {
            statusText.visibility = View.GONE
        }

        // Auto-scroll to bottom
        scrollView.post {
            scrollView.fullScroll(View.FOCUS_DOWN)
        }

        // Update max height constraint
        constrainHeight()
    }

    private fun addMessageBubble(content: String, isUser: Boolean, isStreaming: Boolean) {
        val bubble = TextView(this).apply {
            val bgRes = if (isUser) R.drawable.bg_user_message else R.drawable.bg_assistant_message
            background = resources.getDrawable(bgRes, theme)
            setTextColor(if (isUser) gray else white)
            textSize = sp(14f)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setTextIsSelectable(true)
            setMaxLines(if (isStreaming) Int.MAX_VALUE else 100)
        }

        if (isUser) {
            bubble.text = content
        } else {
            markdown.setMarkdown(bubble, content)
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            if (isUser) {
                rightMargin = dp(24)
            } else {
                leftMargin = dp(24)
            }
            bottomMargin = dp(8)
        }
        bubble.layoutParams = params
        messagesContainer.addView(bubble)
    }

    private fun constrainHeight() {
        val maxHeight = (resources.displayMetrics.heightPixels * 0.72).toInt()
        val currentHeight = expandedContainer.height
        if (currentHeight > maxHeight) {
            expandedContainer.layoutParams = FrameLayout.LayoutParams(lp.width, maxHeight)
            wm.updateViewLayout(root, lp)
        }
    }

    private fun showStatus(message: String) {
        statusText.text = message
        statusText.visibility = View.VISIBLE
    }

    private fun submitFromPill() {
        val text = input.text.toString().trim()
        if (text.isNotBlank()) {
            if (viewModel?.isConfigured?.value != true) { openSettings(); return }
            if ((viewModel?.state?.value as? com.nexora.quickai.ui.OverlayState.Expanded)?.isStreaming == true) return
            input.text.clear()
            viewModel?.sendMessage(text)
        }
    }

    private fun submitFromExpanded(expandedInput: EditText) {
        val text = expandedInput.text.toString().trim()
        if (text.isNotBlank()) {
            if (viewModel?.isConfigured?.value != true) { openSettings(); return }
            if ((viewModel?.state?.value as? com.nexora.quickai.ui.OverlayState.Expanded)?.isStreaming == true) return
            expandedInput.text.clear()
            viewModel?.sendMessage(text)
        }
    }

    private fun dismissOverlay() {
        try {
            NexoraVoiceInteractionSession.finishActive()
        } finally {
            stopSelf()
        }
    }

    private fun launchVoiceInput() {
        try {
            startActivity(Intent(this, NexoraVoiceInputActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            showStatus("Voice input unavailable")
        }
    }

    private fun openSettings() {
        try {
            startActivity(Intent(this, com.nexora.quickai.SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            stopSelf()
        } catch (e: Exception) {
            showStatus("Settings unavailable")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra("voice_text")?.let { text ->
            handler.post {
                if (viewModel?.isConfigured?.value != true) { openSettings(); return@post }
                if (isExpanded) {
                    // Find expanded input and set text
                    // For now, just send directly
                    viewModel?.sendMessage(text)
                } else {
                    input.setText(text)
                    input.setSelection(text.length)
                    viewModel?.sendMessage(text)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        alive = false
        serviceScope.cancel()
        viewModelStore.clear()
        handler.removeCallbacksAndMessages(null)
        if (::root.isInitialized) {
            try {
                wm.removeView(root)
            } catch (e: Exception) {
                // Ignore
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}