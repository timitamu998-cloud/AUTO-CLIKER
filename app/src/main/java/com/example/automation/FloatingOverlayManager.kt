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
import com.example.data.model.EnginePhase
import com.example.data.model.EngineRuntimeState
import kotlin.math.roundToInt

class FloatingOverlayManager(
    private val context: Context,
    private val onPlayPauseClicked: () -> Unit,
    private val onStopClicked: () -> Unit,
    private val onStepPointPicked: (stepId: Int, xNorm: Float, yNorm: Float) -> Unit,
    private val onStepPickCancelled: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeTapMarkers = mutableListOf<View>()

    private var controllerView: View? = null
    private var controllerParams: WindowManager.LayoutParams? = null
    private var pickerCrosshairView: View? = null
    private var pickerControlsView: View? = null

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
            setOnClickListener { bringAppToForeground() }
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
        val stepTag = if (state.totalSteps > 0 && state.currentStepIndex > 0) {
            "S${state.currentStepIndex}/${state.totalSteps}"
        } else {
            "C${state.currentRepeatCycle}/${state.totalRepeatCycles}"
        }
        val label = when {
            state.isPaused -> "Paused • $stepTag"
            state.isRunning && state.adCountdownRemainingSec > 0 ->
                "Ad ${state.adCountdownRemainingSec}s • $stepTag"
            state.isRunning -> "$stepTag • ${shortPhaseLabel(state.phase)}"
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

    fun isPointOverController(screenX: Float, screenY: Float): Boolean {
        val view = controllerView ?: return false
        if (view.width <= 0 || view.height <= 0) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val pad = dp(8)
        return screenX >= (loc[0] - pad) &&
            screenX <= (loc[0] + view.width + pad) &&
            screenY >= (loc[1] - pad) &&
            screenY <= (loc[1] + view.height + pad)
    }

    fun setControllerTouchable(touchable: Boolean) {
        val view = controllerView ?: return
        val params = controllerParams ?: return
        val apply = Runnable {
            val newFlags = if (touchable) {
                params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            } else {
                params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
            if (params.flags != newFlags) {
                params.flags = newFlags
                try {
                    windowManager.updateViewLayout(view, params)
                } catch (_: Exception) {
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run()
        } else {
            mainHandler.post(apply)
        }
    }

    /**
     * Shows a draggable crosshair reticle + compact Set/Cancel bar so the user can open ANY app,
     * navigate to the exact popup or text box, drag the crosshair onto it, and tap Set Here.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun showStepTargetPickerOverlay(
        stepId: Int,
        stepTitle: String,
        initialXNorm: Float,
        initialYNorm: Float
    ) {
        hideStepTargetPickerOverlay()

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val screenW = metrics.widthPixels.coerceAtLeast(1)
        val screenH = metrics.heightPixels.coerceAtLeast(1)

        val reticleSizePx = dp(56)
        val innerDotPx = dp(12)

        val crosshairContainer = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }
        val outerRing = View(context).apply {
            layoutParams = FrameLayout.LayoutParams(reticleSizePx, reticleSizePx, Gravity.CENTER)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#4400E5FF"))
                setStroke(dp(3), Color.parseColor("#00E5FF"))
            }
        }
        val centerDot = View(context).apply {
            layoutParams = FrameLayout.LayoutParams(innerDotPx, innerDotPx, Gravity.CENTER)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FFEB3B"))
                setStroke(dp(2), Color.parseColor("#0B0F17"))
            }
        }
        crosshairContainer.addView(outerRing)
        crosshairContainer.addView(centerDot)

        val reticleParams = WindowManager.LayoutParams(
            reticleSizePx,
            reticleSizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (initialXNorm.coerceIn(0.02f, 0.98f) * screenW - reticleSizePx / 2f).roundToInt()
            y = (initialYNorm.coerceIn(0.02f, 0.98f) * screenH - reticleSizePx / 2f).roundToInt()
        }

        val barRoot = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5131A26"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#00E5FF"))
            }
            elevation = dp(10).toFloat()
        }

        val infoLabel = TextView(context).apply {
            setTextColor(Color.parseColor("#F1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            text = "${stepTitle.take(18)} • ${(initialXNorm * 100).roundToInt()}%, ${(initialYNorm * 100).roundToInt()}%"
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(10)
            }
        }

        fun currentNormalizedPoint(): Pair<Float, Float> {
            val loc = IntArray(2)
            crosshairContainer.getLocationOnScreen(loc)
            val cx = loc[0] + reticleSizePx / 2f
            val cy = loc[1] + reticleSizePx / 2f
            val xNorm = (cx / screenW.toFloat()).coerceIn(0.02f, 0.98f)
            val yNorm = (cy / screenH.toFloat()).coerceIn(0.02f, 0.98f)
            return xNorm to yNorm
        }

        val saveBtn = TextView(context).apply {
            text = "✓ Set"
            setTextColor(Color.parseColor("#002026"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#00E5FF"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                val (xNorm, yNorm) = currentNormalizedPoint()
                hideStepTargetPickerOverlay()
                onStepPointPicked(stepId, xNorm, yNorm)
                bringAppToForeground()
            }
        }

        val cancelBtn = TextView(context).apply {
            text = "✕"
            setTextColor(Color.parseColor("#FFDADE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#66FF5C72"))
            }
            setOnClickListener {
                hideStepTargetPickerOverlay()
                onStepPickCancelled()
                bringAppToForeground()
            }
        }

        barRoot.addView(infoLabel)
        barRoot.addView(saveBtn)
        barRoot.addView(cancelBtn)

        val barParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(44)
        }

        attachDragListener(crosshairContainer, reticleParams) {
            val (xNorm, yNorm) = currentNormalizedPoint()
            infoLabel.text = "${stepTitle.take(18)} • ${(xNorm * 100).roundToInt()}%, ${(yNorm * 100).roundToInt()}%"
        }
        attachDragListener(barRoot, barParams)

        try {
            windowManager.addView(crosshairContainer, reticleParams)
            windowManager.addView(barRoot, barParams)
            pickerCrosshairView = crosshairContainer
            pickerControlsView = barRoot
        } catch (_: Exception) {
            hideStepTargetPickerOverlay()
        }
    }

    fun hideStepTargetPickerOverlay() {
        pickerCrosshairView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        pickerControlsView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        pickerCrosshairView = null
        pickerControlsView = null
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

    private fun bringAppToForeground() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(
        targetView: View,
        params: WindowManager.LayoutParams,
        onMoved: (() -> Unit)? = null
    ) {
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
                    if (kotlin.math.abs(dx) > 6 || kotlin.math.abs(dy) > 6) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        try {
                            windowManager.updateViewLayout(targetView, params)
                            onMoved?.invoke()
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
        EnginePhase.OPENING_CLONE -> "Last Clone"
        EnginePhase.EXECUTING_STEP -> "Step Run"
        EnginePhase.WATCHING_AD -> "Ad Wait"
        EnginePhase.SKIPPING_AD -> "Skip Ad"
        EnginePhase.EXITING_APP -> "Exit"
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
