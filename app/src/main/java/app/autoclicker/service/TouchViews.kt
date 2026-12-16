package app.autoclicker.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.TypedValue
import android.view.KeyCharacterMap
import android.view.MotionEvent
import android.view.View
import app.autoclicker.model.Gestures
import app.autoclicker.model.Step
import app.autoclicker.model.Stroke
import app.autoclicker.model.TouchPoint
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Everything the fingers did in one go, in screen pixels. Stroke times are milliseconds
 * from [downTime]. [downTime] and [upTime] are uptime clock values.
 */
internal data class CapturedGesture(
    val strokes: List<Stroke>,
    val downTime: Long,
    val upTime: Long,
) {
    /** Where the last finger lifted. */
    val lastUp: TouchPoint get() = strokes.maxBy { it.endMs }.end
}

/**
 * Builds one finger's path from its touch points (screen pixels, uptime timestamps).
 * Points closer together than [minStepPx] are dropped, but a pause before the finger moves
 * on is kept, because when it started moving again matters.
 */
internal class StrokeBuilder(private val minStepPx: Float) {
    val points = mutableListOf<TouchPoint>()
    private var skipped: TouchPoint? = null

    /** Returns true if the point became part of the path. */
    fun add(p: TouchPoint): Boolean {
        if (points.isEmpty()) {
            points += p
            return true
        }
        val last = points.last()
        if (hypot((p.x - last.x).toFloat(), (p.y - last.y).toFloat()) < minStepPx) {
            skipped = p
            return false
        }
        skipped?.let { if (it.t - last.t > REST_MS) points += it }
        skipped = null
        points += p
        return true
    }

    /** Where and when the finger lifted. */
    fun finish(p: TouchPoint) {
        val last = points.last()
        skipped?.let { if (it.t - last.t > REST_MS && it.t < p.t) points += it }
        skipped = null
        if (points.size > 1 && points.last().t == p.t) points[points.lastIndex] = p else points += p
    }

    private companion object {
        /** A pause longer than this before moving on is kept as a hold. */
        const val REST_MS = 30L
    }
}

/** Draws a short message in a dark rounded box near the top of an overlay. */
internal class Pill(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val box = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xE6303030.toInt()
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, context.resources.displayMetrics)
        textAlign = Paint.Align.CENTER
    }

    fun draw(canvas: Canvas, message: String, width: Float) {
        val tw = text.measureText(message)
        val padH = 14 * density
        val top = 40 * density
        val rect = RectF(width / 2 - tw / 2 - padH, top, width / 2 + tw / 2 + padH, top + 32 * density)
        canvas.drawRoundRect(rect, 16 * density, 16 * density, box)
        canvas.drawText(message, width / 2, rect.centerY() - (text.descent() + text.ascent()) / 2, text)
    }
}

/**
 * Full-screen transparent layer that records touches exactly: every finger (up to the
 * system's limit), every movement with its time, and how long each finger stayed down.
 *
 * Each touch is handed over as soon as the last finger lifts. RECORD draws a red frame; the
 * PICK modes dim the screen, and PICK_TAP shows a crosshair.
 */
@SuppressLint("ViewConstructor")
internal class TouchCaptureView(
    context: Context,
    private val mode: Mode,
    private val onGesture: (CapturedGesture) -> Unit,
) : View(context) {

    enum class Mode { RECORD, PICK_TAP, PICK_GESTURE }

    private val density = resources.displayMetrics.density
    val slopPx = 20 * density
    private val minStepPx = 1.5f * density
    private val maxStrokes = android.accessibilityservice.GestureDescription.getMaxStrokeCount()

    /** One finger being recorded, with its trail drawn on screen. */
    private inner class Track {
        val path = StrokeBuilder(minStepPx)
        val points get() = path.points
        val trail = Path()

        fun add(p: TouchPoint, viewX: Float, viewY: Float) {
            val first = path.points.isEmpty()
            if (!path.add(p)) return
            if (first) trail.moveTo(viewX, viewY) else trail.lineTo(viewX, viewY)
        }

        fun finish(p: TouchPoint, viewX: Float, viewY: Float) {
            path.finish(p)
            trail.lineTo(viewX, viewY)
        }
    }

    private val open = LinkedHashMap<Int, Track>()
    private val done = mutableListOf<Track>()
    private var groupStart = 0L
    private val loc = IntArray(2)
    private var fingerX = -1f
    private var fingerY = -1f
    private var flashX = 0f
    private var flashY = 0f
    private var flashStart = 0L
    private val pill = Pill(context)

    /** True while the recorder is playing the caught touch on the app underneath. */
    var replaying = false
        set(value) {
            field = value
            invalidate()
        }

    /**
     * Called when one of Auto Clicker's own replayed touches lands on this layer instead of
     * the app (the layer hadn't stopped catching touches yet), so it can be played again.
     */
    var onOwnTouchCaught: (() -> Unit)? = null

    private var ignoringOwnTouch = false

    /** True while recording is paused: the layer lets touches through and shows that. */
    var paused = false
        set(value) {
            field = value
            invalidate()
        }

    private val accent = if (mode == Mode.RECORD) 0xFFE53935.toInt() else 0xFF5C6BC0.toInt()

    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4 * density
        color = accent
        alpha = 200
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6 * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = accent
        alpha = 150
    }
    private val crossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0xFFFFFFFF.toInt()
        setShadowLayer(3 * density, 0f, 0f, 0xAA000000.toInt())
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3 * density
        color = accent
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = accent
    }

    init {
        // Shadows on lines need a software layer before Android 9.
        if (mode == Mode.PICK_TAP && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        }
    }

    private fun point(e: MotionEvent, index: Int, time: Long, history: Int = -1): Pair<TouchPoint, FloatArray> {
        val vx = if (history < 0) e.getX(index) else e.getHistoricalX(index, history)
        val vy = if (history < 0) e.getY(index) else e.getHistoricalY(index, history)
        val p = TouchPoint((vx + loc[0]).roundToInt(), (vy + loc[1]).roundToInt(), time)
        return p to floatArrayOf(vx, vy)
    }

    private fun startFinger(e: MotionEvent, index: Int) {
        if (open.size + done.size >= maxStrokes) return
        val (p, v) = point(e, index, e.eventTime)
        open[e.getPointerId(index)] = Track().also { it.add(p, v[0], v[1]) }
    }

    private fun endFinger(e: MotionEvent, index: Int) {
        val track = open.remove(e.getPointerId(index)) ?: return
        val (p, v) = point(e, index, e.eventTime)
        track.finish(p, v[0], v[1])
        done += track
        flashX = v[0]
        flashY = v[1]
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) ignoringOwnTouch = isReplayed(e)
        if (ignoringOwnTouch) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) onOwnTouchCaught?.invoke()
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                ignoringOwnTouch = false
            }
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                getLocationOnScreen(loc)
                if (done.isEmpty()) groupStart = e.eventTime
                open.clear()
                startFinger(e, 0)
                fingerX = e.x
                fingerY = e.y
            }
            MotionEvent.ACTION_POINTER_DOWN -> startFinger(e, e.actionIndex)
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val track = open[e.getPointerId(i)] ?: continue
                    for (h in 0 until e.historySize) {
                        val (p, v) = point(e, i, e.getHistoricalEventTime(h), h)
                        track.add(p, v[0], v[1])
                    }
                    val (p, v) = point(e, i, e.eventTime)
                    track.add(p, v[0], v[1])
                }
                fingerX = e.getX(0)
                fingerY = e.getY(0)
            }
            MotionEvent.ACTION_POINTER_UP -> endFinger(e, e.actionIndex)
            MotionEvent.ACTION_UP -> {
                endFinger(e, e.actionIndex)
                open.clear()
                fingerX = -1f
                allFingersUp()
            }
            MotionEvent.ACTION_CANCEL -> {
                open.clear()
                fingerX = -1f
                if (done.isNotEmpty()) allFingersUp()
            }
        }
        invalidate()
        return true
    }

    /** Touches played by an accessibility service have no real finger or device behind them. */
    private fun isReplayed(e: MotionEvent): Boolean =
        e.deviceId == KeyCharacterMap.VIRTUAL_KEYBOARD || e.getToolType(0) == MotionEvent.TOOL_TYPE_UNKNOWN

    private fun allFingersUp() {
        if (done.isNotEmpty()) emit()
    }

    private fun isQuickTap(t: Track): Boolean {
        val s = Stroke(t.points)
        return !s.moved(slopPx) && s.durationMs < Gestures.LONG_PRESS_MS
    }

    private fun emit() {
        if (done.isEmpty()) return
        val strokes = done.map { t -> Stroke(t.points.map { it.copy(t = it.t - groupStart) }) }
        val gesture = CapturedGesture(strokes, groupStart, groupStart + strokes.maxOf { it.endMs })
        done.clear()
        flashStart = SystemClock.uptimeMillis()
        invalidate()
        onGesture(gesture)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (mode == Mode.RECORD) {
            val inset = framePaint.strokeWidth / 2
            val grey = replaying || paused
            framePaint.color = if (grey) 0xFF9E9E9E.toInt() else accent
            framePaint.alpha = if (grey) 140 else 200
            canvas.drawRect(inset, inset, w - inset, h - inset, framePaint)
            when {
                paused -> pill.draw(canvas, "Paused · touches aren't recorded", w)
                replaying -> pill.draw(canvas, "Playing your touch… wait", w)
            }
        } else {
            canvas.drawColor(0x40000000)
        }
        if (mode != Mode.PICK_TAP) {
            for (t in done) drawTrack(canvas, t)
            for (t in open.values) drawTrack(canvas, t)
        }
        if (fingerX >= 0 && mode == Mode.PICK_TAP) {
            canvas.drawLine(0f, fingerY, w, fingerY, crossPaint)
            canvas.drawLine(fingerX, 0f, fingerX, h, crossPaint)
            canvas.drawCircle(fingerX, fingerY, 22 * density, ringPaint)
            canvas.drawCircle(fingerX, fingerY, 4 * density, dotPaint)
        }
        val age = SystemClock.uptimeMillis() - flashStart
        if (flashStart > 0 && age < FLASH_MS) {
            val t = age / FLASH_MS.toFloat()
            ringPaint.alpha = ((1 - t) * 255).roundToInt()
            canvas.drawCircle(flashX, flashY, (14 + 26 * t) * density, ringPaint)
            ringPaint.alpha = 255
            postInvalidateOnAnimation()
        }
    }

    private fun drawTrack(canvas: Canvas, t: Track) {
        if (t.points.size > 1 && !isQuickTap(t)) canvas.drawPath(t.trail, trailPaint)
        val p = t.points.first()
        canvas.drawCircle(p.x - loc[0].toFloat(), p.y - loc[1].toFloat(), 8 * density, dotPaint)
    }

    private companion object {
        const val FLASH_MS = 350L
    }
}

/** Non-touchable layer that briefly shows each replayed touch: dots for taps, paths for swipes. */
internal class TouchIndicatorView(context: Context) : View(context) {
    private class Marker(val strokes: List<Stroke>, val start: Long, val life: Long)

    private val density = resources.displayMetrics.density
    private val markers = mutableListOf<Marker>()
    private val loc = IntArray(2)
    private val path = Path()
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3 * density
        color = 0xFF5C6BC0.toInt()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF5C6BC0.toInt()
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5 * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFF5C6BC0.toInt()
    }

    fun show(step: Step) {
        getLocationOnScreen(loc)
        markers += Marker(
            strokes = Gestures.strokesFor(step),
            start = SystemClock.uptimeMillis(),
            life = (step.durationMs + 350L).coerceIn(400L, 3_000L),
        )
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.uptimeMillis()
        markers.removeAll { now - it.start > it.life }
        val ox = loc[0].toFloat()
        val oy = loc[1].toFloat()
        for (m in markers) {
            val t = ((now - m.start) / m.life.toFloat()).coerceIn(0f, 1f)
            val alpha = ((1 - t) * 220).roundToInt()
            ring.alpha = alpha
            fill.alpha = alpha
            line.alpha = alpha / 2
            for (s in m.strokes) {
                val a = s.start
                if (s.points.any { it.x != a.x || it.y != a.y }) {
                    path.reset()
                    path.moveTo(a.x - ox, a.y - oy)
                    for (p in s.points) path.lineTo(p.x - ox, p.y - oy)
                    canvas.drawPath(path, line)
                    canvas.drawCircle(a.x - ox, a.y - oy, 6 * density, fill)
                    canvas.drawCircle(s.end.x - ox, s.end.y - oy, 12 * density, ring)
                } else {
                    canvas.drawCircle(a.x - ox, a.y - oy, (12 + 18 * t) * density, ring)
                    canvas.drawCircle(a.x - ox, a.y - oy, 6 * density, fill)
                }
            }
        }
        if (markers.isNotEmpty()) postInvalidateOnAnimation()
    }
}
