package com.samuelo.qacapture.capture

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

internal class CaptureFloatingControls(
  context: Context,
  private val onMarkIssue: () -> Unit,
  private val onTogglePause: () -> Unit,
  private val onStop: () -> Unit
) {
  private val appContext = context.applicationContext
  private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private val controls = LinearLayout(appContext).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(8), dp(6), dp(8), dp(6))
    background = rounded(Color.argb(242, 27, 39, 45), dp(28).toFloat())
    elevation = dp(12).toFloat()
  }
  private val markButton = actionButton("Mark", Color.rgb(50, 98, 115), Color.WHITE)
  private val pauseButton = actionButton("Pause", Color.rgb(224, 164, 88), Color.rgb(31, 41, 51))
  private var layoutParams: WindowManager.LayoutParams? = null
  private var isAttached = false

  init {
    val dragHandle = TextView(appContext).apply {
      text = "● REC"
      setTextColor(Color.WHITE)
      textSize = 12f
      setTypeface(typeface, android.graphics.Typeface.BOLD)
      gravity = Gravity.CENTER
      setPadding(dp(8), dp(7), dp(8), dp(7))
      setOnTouchListener(createDragListener())
    }

    controls.addView(dragHandle, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)))
    markButton.setOnClickListener { onMarkIssue() }
    controls.addView(markButton, actionLayoutParams())
    pauseButton.setOnClickListener { onTogglePause() }
    controls.addView(pauseButton, actionLayoutParams())
    controls.addView(actionButton("Stop", Color.rgb(155, 34, 38), Color.WHITE).apply {
      setOnClickListener { onStop() }
    }, actionLayoutParams())
  }

  fun show(isPaused: Boolean) {
    if (isAttached && controls.isAttachedToWindow) {
      updatePaused(isPaused)
      return
    }
    isAttached = false

    val params = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      getWindowType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_SECURE,
      PixelFormat.TRANSLUCENT
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = dp(12)
      y = dp(92)
    }

    windowManager.addView(controls, params)
    layoutParams = params
    isAttached = true
    updatePaused(isPaused)
  }

  fun updatePaused(isPaused: Boolean) {
    markButton.isEnabled = !isPaused
    markButton.alpha = if (isPaused) 0.5f else 1f
    pauseButton.text = if (isPaused) "Resume" else "Pause"
    pauseButton.background = rounded(
      if (isPaused) Color.rgb(50, 98, 115) else Color.rgb(224, 164, 88),
      dp(18).toFloat()
    )
    pauseButton.setTextColor(if (isPaused) Color.WHITE else Color.rgb(31, 41, 51))
  }

  fun dismiss() {
    if (!isAttached) return
    runCatching { windowManager.removeView(controls) }
    isAttached = false
    layoutParams = null
  }

  private fun createDragListener() = View.OnTouchListener { _, event ->
    val params = layoutParams ?: return@OnTouchListener false
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        dragStartX = params.x
        dragStartY = params.y
        touchStartX = event.rawX
        touchStartY = event.rawY
        true
      }
      MotionEvent.ACTION_MOVE -> {
        val displayMetrics = appContext.resources.displayMetrics
        params.x = (dragStartX + (event.rawX - touchStartX).roundToInt())
          .coerceIn(0, (displayMetrics.widthPixels - controls.width).coerceAtLeast(0))
        params.y = (dragStartY + (event.rawY - touchStartY).roundToInt())
          .coerceIn(0, (displayMetrics.heightPixels - controls.height).coerceAtLeast(0))
        runCatching { windowManager.updateViewLayout(controls, params) }
        true
      }
      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
      else -> false
    }
  }

  private fun actionLayoutParams() = LinearLayout.LayoutParams(
    LinearLayout.LayoutParams.WRAP_CONTENT,
    dp(40)
  ).apply {
    leftMargin = dp(4)
  }

  private fun actionButton(label: String, backgroundColor: Int, textColor: Int) = TextView(appContext).apply {
    text = label
    textSize = 12f
    setTypeface(typeface, android.graphics.Typeface.BOLD)
    gravity = Gravity.CENTER
    setPadding(dp(10), dp(6), dp(10), dp(6))
    setTextColor(textColor)
    background = rounded(backgroundColor, dp(18).toFloat())
    isClickable = true
    isFocusable = false
  }

  private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
  }

  private fun dp(value: Int) = (value * appContext.resources.displayMetrics.density).roundToInt()

  @Suppress("DEPRECATION")
  private fun getWindowType() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
  } else {
    WindowManager.LayoutParams.TYPE_PHONE
  }

  private var dragStartX = 0
  private var dragStartY = 0
  private var touchStartX = 0f
  private var touchStartY = 0f
}
