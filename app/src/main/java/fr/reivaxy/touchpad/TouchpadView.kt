package fr.reivaxy.touchpad

import android.content.Context
import android.content.res.Configuration
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Picture
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.util.TypedValue
import android.text.TextUtils

/** Native input surface preserves pointer IDs, historical samples, and ACTION_CANCEL. */
@SuppressLint("ViewConstructor") // Created programmatically by AndroidView, never inflated from XML.
class TouchpadView(context: Context, private val gestures: TouchpadGestures) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var backgroundPicture: Picture? = null
    private val labels = mutableMapOf<String, String>()
    private var activePoint: TouchPoint? = null
    private var trackingGesture = false
    private val hold = Runnable { if (isEnabled) gestures.hold() }
    private val commitTap = Runnable { if (isEnabled) gestures.flushPendingTap() }
    var connectionText: String = ""
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var fullscreen: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Touchpad. Move one finger to move the pointer. Tap to click. Two fingers to scroll or right click. Double tap and hold to drag."
    }

    override fun setEnabled(enabled: Boolean) {
        if (enabled != isEnabled) {
            removeCallbacks(hold)
            removeCallbacks(commitTap)
            gestures.cancel()
            trackingGesture = false
            activePoint = null
        }
        super.setEnabled(enabled)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val background = backgroundPicture ?: Picture().also { picture ->
            val recording = picture.beginRecording(width.coerceAtLeast(1), height.coerceAtLeast(1))
            drawBackground(recording)
            picture.endRecording()
            backgroundPicture = picture
        }
        canvas.drawPicture(background)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        activePoint?.let {
            paint.color = Color.rgb(106, 179, 255)
            canvas.drawCircle(it.x * density, it.y * density, 20 * density, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = if (isEnabled) Color.rgb(168, 190, 218) else Color.rgb(115, 134, 158)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
        val hint = when {
            fullscreen -> "Tap to click · Two fingers to scroll / right click · Back to disconnect"
            isEnabled -> "Move freely. Tap to click."
            else -> "Connect your laptop to begin"
        }
        drawOverlayText(canvas, hint, height - 24 * density)
        if (fullscreen && connectionText.isNotEmpty()) {
            paint.color = Color.rgb(103, 221, 176)
            drawOverlayText(canvas, connectionText, 36 * density)
        }
    }

    private fun drawBackground(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(41, 54, 75)
        val spacing = 24f * density
        var x = spacing
        while (x < width) {
            var y = spacing
            while (y < height) {
                canvas.drawCircle(x, y, density, paint)
                y += spacing
            }
            x += spacing
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = Color.rgb(54, 73, 103)
        canvas.drawCircle(width / 2f, height / 2f, 44 * density, paint)
        canvas.drawCircle(width / 2f, height / 2f, 65 * density, paint)
        paint.style = Paint.Style.FILL
    }

    /** Text is painted into the input view, so touching/swiping over it still controls the mouse. */
    private fun drawOverlayText(canvas: Canvas, text: String, baseline: Float) {
        val availableWidth = (width - 64 * density).coerceAtLeast(0f)
        val label = labels.getOrPut(text) {
            textPaint.set(paint)
            TextUtils.ellipsize(text, textPaint, availableWidth, TextUtils.TruncateAt.END).toString()
        }
        canvas.drawText(label, width / 2f, baseline, paint)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        backgroundPicture = null
        labels.clear()
        cancelInput()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        backgroundPicture = null
        labels.clear()
        cancelInput()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) cancelInput()
    }

    private fun cancelInput() {
        // Rotation, resizing, or losing focus must not leave a held mouse button behind.
        removeCallbacks(hold)
        removeCallbacks(commitTap)
        gestures.cancel()
        trackingGesture = false
        activePoint = null
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (event.actionMasked != MotionEvent.ACTION_DOWN && !trackingGesture) return true
        fun contacts(history: Int? = null, exclude: Int = -1): Map<Int, TouchPoint> = buildMap {
            for (i in 0 until event.pointerCount) {
                if (i == exclude) continue
                put(event.getPointerId(i), TouchPoint(
                    (if (history == null) event.getX(i) else event.getHistoricalX(i, history)) / density,
                    (if (history == null) event.getY(i) else event.getHistoricalY(i, history)) / density
                ))
            }
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(commitTap)
                requestUnbufferedDispatch(event)
                trackingGesture = true
                parent?.requestDisallowInterceptTouchEvent(true)
                gestures.begin(contacts(), event.eventTime)
                removeCallbacks(hold)
                postDelayed(hold, 150)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                removeCallbacks(hold)
                gestures.changeContacts(contacts())
            }
            MotionEvent.ACTION_MOVE -> {
                gestures.batch {
                    for (sample in 0 until event.historySize) gestures.move(contacts(sample))
                    gestures.move(contacts())
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                gestures.move(contacts())
                gestures.changeContacts(contacts(exclude = event.actionIndex))
            }
            MotionEvent.ACTION_UP -> {
                trackingGesture = false
                removeCallbacks(hold)
                gestures.move(contacts())
                gestures.finish(event.eventTime)
                postDelayed(commitTap, gestures.tapCommitDelay + 1)
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(commitTap)
                trackingGesture = false
                removeCallbacks(hold)
                gestures.cancel()
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        activePoint = if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL) null else contacts().values.firstOrNull()
        postInvalidateOnAnimation()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        removeCallbacks(commitTap)
        gestures.cancel()
        trackingGesture = false
        super.onDetachedFromWindow()
    }

    companion object {
        fun touchSlopDp(context: Context): Float =
            ViewConfiguration.get(context).scaledTouchSlop / context.resources.displayMetrics.density

        fun doubleTapSlopDp(context: Context): Float =
            ViewConfiguration.get(context).scaledDoubleTapSlop / context.resources.displayMetrics.density
    }
}