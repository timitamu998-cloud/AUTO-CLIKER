package com.example.automation

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.data.model.CalibrationTarget
import com.example.data.model.EnginePhase
import com.example.data.model.EngineRuntimeState

class FloatingOverlayManager(
    private val context: Context,
    private val onPlayPauseClicked: () -> Unit,
    private val onStopClicked: () -> Unit,
    private val onCalibrationPointPicked: (CalibrationTarget, Float, Float) -> Unit,
    private val onCalibrationCancelled: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeTapMarkers = mutableListOf<View>()
    private var controllerView: View? = null
    private var controllerParams: WindowManager.LayoutParams? = null
    private var calibrationView: View? = null

    private var statusDotView: View? = null
    private var statusTextView: TextView? = null
    private var playPauseButtonView: TextView? = null
    private var stopButtonView: TextView? = null

    fun showController(state: EngineRuntimeState) {
        if (controllerView != null) {
            updateController(state)
            return
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE131A26"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#5500E5FF"))
            }
            elevation = dp(8).toFloat()
        }

        val dot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                marginEnd = dp(8)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00E5FF"))
            }
        }
        statusDotView = dot

        val statusLabel = TextView(context).apply {
            setTextColor(Color.parseColor("#F1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            text = "TapFlow • Ready"
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(10)
            }
        }
        statusTextView = statusLabel

        val playPauseBtn = TextView(context).apply {
            text = "▶"
            setTextColor(Color.parseColor("#002026"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00E5FF"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { onPlayPauseClicked() }
        }
        playPauseButtonView = playPauseBtn

        val stopBtn = TextView(context).apply {
            text = "■"
            setTextColor(Color.parseColor("#FFDADE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#66FF5C72"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { onStopClicked() }
        }
        stopButtonView = stopBtn

        val appBtn = TextView(context).apply {
            text = "⚙"
            setTextColor(Color.parseColor("#F1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF243044"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            setOnClickListener {
                val intent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                context.startActivity(intent)
            }
        }

        root.addView(dot)
        root.addView(statusLabel)
        root.addView(playPauseBtn)
        root.addView(stopBtn)
        root.addView(appBtn)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(90)
        }

        attachDragListener(root, params)

        try {
            windowManager.addView(root, params)
            controllerView = root
            controllerParams = params
            updateController(state)
        } catch (_: Exception) {
        }
    }

    fun updateController(state: EngineRuntimeState) {
        val cloneLabel = if (state.notedCloneNumber > 0) "#${state.notedCloneNumber}" else "C${state.currentCloneIndex}/${state.totalClones}"
        val label = when {
            state.isPaused -> "Paused • $cloneLabel"
            state.isRunning && state.adCountdownRemainingSec > 0 ->
                "Ad ${state.adCountdownRemainingSec}s • $cloneLabel"
            state.isRunning -> "$cloneLabel • ${shortPhaseLabel(state.phase)}"
            else -> "TapFlow • Ready"
        }
        statusTextView?.text = label

        val dotColor = when {
            state.isPaused -> Color.parseColor("#FFB300")
            state.phase == EnginePhase.WATCHING_AD || state.phase == EnginePhase.SKIPPING_AD ->
                Color.parseColor("#FFB300")
            state.phase == EnginePhase.COMPLETED -> Color.parseColor("#10B981")
            state.phase == EnginePhase.ERROR -> Color.parseColor("#FF5C72")
            state.isRunning -> Color.parseColor("#00E5FF")
            else -> Color.parseColor("#94A3B8")
        }
        (statusDotView?.background as? GradientDrawable)?.setColor(dotColor)

        playPauseButtonView?.text = if (state.isRunning && !state.isPaused) "❚❚" else "▶"
        stopButtonView?.visibility = if (state.isRunning) View.VISIBLE else View.GONE
    }

    fun hideController() {
        controllerView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        controllerView = null
        controllerParams = null
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showCalibrationOverlay(target: CalibrationTarget) {
        hideCalibrationOverlay()

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val screenW = metrics.widthPixels.coerceAtLeast(1)
        val screenH = metrics.heightPixels.coerceAtLeast(1)

        val container = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#660B0F17"))
        }

        val banner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F0131A26"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#00E5FF"))
            }
        }

        val title = TextView(context).apply {
            text = "Tap exact spot for: ${target.label}"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(context).apply {
            text = "Tap anywhere on the screen below to save coordinates"
            setTextColor(Color.parseColor("#F1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
        }
        val cancelBtn = TextView(context).apply {
            text = "Cancel"
            setTextColor(Color.parseColor("#FFB300"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(16), dp(8), dp(16), dp(4))
            setOnClickListener {
                hideCalibrationOverlay()
                onCalibrationCancelled()
            }
        }

        banner.addView(title)
        banner.addView(subtitle)
        banner.addView(cancelBtn)

        val bannerParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply {
            topMargin = dp(48)
        }
        container.addView(banner, bannerParams)

        container.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val xNorm = (event.rawX / screenW.toFloat()).coerceIn(0.02f, 0.98f)
                val yNorm = (event.rawY / screenH.toFloat()).coerceIn(0.02f, 0.98f)
                hideCalibrationOverlay()
                onCalibrationPointPicked(target, xNorm, yNorm)
                true
            } else {
                true
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        try {
            windowManager.addView(container, params)
            calibrationView = container
        } catch (_: Exception) {
        }
    }

    fun hideCalibrationOverlay() {
        calibrationView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        calibrationView = null
    }

    fun showTapMarker(screenX: Float, screenY: Float) {
        val action = Runnable {
            val sizePx = dp(48)
            val dotSizePx = dp(12)

            val markerContainer = FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
                scaleX = 0.7f
                scaleY = 0.7f
                alpha = 1f
            }

            val outerRing = View(context).apply {
                layoutParams = FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#3300E5FF"))
                    setStroke(dp(3), Color.parseColor("#00E5FF"))
                }
            }

            val centerDot = View(context).apply {
                layoutParams = FrameLayout.LayoutParams(dotSizePx, dotSizePx, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#FFEB3B"))
                    setStroke(dp(2), Color.parseColor("#0B0F17"))
                }
            }

            markerContainer.addView(outerRing)
            markerContainer.addView(centerDot)

            val params = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (screenX - sizePx / 2f).toInt()
                y = (screenY - sizePx / 2f).toInt()
            }

            try {
                while (activeTapMarkers.size >= 6) {
                    val oldest = activeTapMarkers.removeAt(0)
                    try {
                        oldest.animate().cancel()
                        windowManager.removeView(oldest)
                    } catch (_: Exception) {
                    }
                }
                windowManager.addView(markerContainer, params)
                activeTapMarkers.add(markerContainer)
                markerContainer.animate()
                    .scaleX(1.35f)
                    .scaleY(1.35f)
                    .alpha(0f)
                    .setDuration(460L)
                    .withEndAction {
                        activeTapMarkers.remove(markerContainer)
                        try {
                            windowManager.removeView(markerContainer)
                        } catch (_: Exception) {
                        }
                    }
                    .start()
            } catch (_: Exception) {
            }
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            mainHandler.post(action)
        }
    }

    fun clearTapMarkers() {
        val action = Runnable {
            val copy = activeTapMarkers.toList()
            activeTapMarkers.clear()
            copy.forEach { view ->
                try {
                    view.animate().cancel()
                    windowManager.removeView(view)
                } catch (_: Exception) {
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            mainHandler.post(action)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(targetView: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        targetView.setOnTouchListener { _, event ->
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
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        try {
                            windowManager.updateViewLayout(targetView, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> !moved
                else -> false
            }
        }
    }

    private fun shortPhaseLabel(phase: EnginePhase): String = when (phase) {
        EnginePhase.IDLE -> "Idle"
        EnginePhase.LAUNCHING_APP -> "Opening"
        EnginePhase.CLONING_SETUP -> "Cloning"
        EnginePhase.OPENING_CLONE -> "Open Clone"
        EnginePhase.DISMISSING_POPUP -> "Close X"
        EnginePhase.GUEST_SIGNUP -> "Guest Sign"
        EnginePhase.WATCHING_AD -> "Ad Wait"
        EnginePhase.SKIPPING_AD -> "Skip Ad"
        EnginePhase.CLAIMING_BONUS -> "Claim"
        EnginePhase.REFRESHING_BALANCE -> "Refresh ₹"
        EnginePhase.VERIFYING_BONUS -> "Verify"
        EnginePhase.EXITING_APP -> "Exit App"
        EnginePhase.PAUSED -> "Paused"
        EnginePhase.COMPLETED -> "Done"
        EnginePhase.ERROR -> "Error"
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
}
