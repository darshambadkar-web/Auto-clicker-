package app.autoclicker.model

import org.json.JSONArray
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A point on a finger's path: screen pixels, and milliseconds since the gesture started. */
data class TouchPoint(val x: Int, val y: Int, val t: Long)

/** One finger, from the moment it touches the screen until it lifts, in time order. */
data class Stroke(val points: List<TouchPoint>) {
    init {
        require(points.isNotEmpty()) { "A stroke needs at least one point" }
    }

    val start: TouchPoint get() = points.first()
    val end: TouchPoint get() = points.last()
    val startMs: Long get() = start.t
    val endMs: Long get() = end.t
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1L)

    /** Furthest the finger got from where it landed. */
    fun reach(): Float = points.maxOf { dist(it, start) }

    fun moved(slopPx: Float): Boolean = reach() > slopPx

    /**
     * How long the finger stayed where it landed before it started to move away. Many
     * touchscreens report nothing while a finger rests perfectly still, so a long gap before
     * the first far point means the finger was resting until just before it.
     */
    fun holdBeforeMoveMs(slopPx: Float): Long {
        val firstFar = points.indexOfFirst { dist(it, start) > slopPx }
        if (firstFar < 0) return durationMs
        val lastNear = points[(firstFar - 1).coerceAtLeast(0)].t
        val leftAt = maxOf(lastNear, points[firstFar].t - Gestures.MOVE_REPORT_GAP_MS)
        return (leftAt - startMs).coerceAtLeast(0L)
    }

    /** Path length in pixels. */
    fun length(): Float = points.zipWithNext { a, b -> dist(a, b) }.sum()

    fun map(transform: (TouchPoint) -> TouchPoint) = Stroke(points.map(transform))

    fun toJson(): JSONArray = JSONArray().apply {
        points.forEach { put(it.x); put(it.y); put(it.t) }
    }

    companion object {
        fun fromJson(a: JSONArray): Stroke? {
            val points = (0 until a.length() / 3).map { i ->
                TouchPoint(a.optInt(i * 3), a.optInt(i * 3 + 1), a.optLong(i * 3 + 2))
            }
            return if (points.isEmpty()) null else Stroke(points)
        }
    }
}

internal fun dist(a: TouchPoint, b: TouchPoint): Float = hypot((a.x - b.x).toFloat(), (a.y - b.y).toFloat())

/** Turning recorded touches into steps, and steps back into the exact touches to play. */
object Gestures {
    /** A touch held at least this long without moving counts as a long press. */
    const val LONG_PRESS_MS = 450L

    /** Hold-then-move gestures (like dragging an icon) wait this long when made by hand. */
    const val DRAG_HOLD_MS = 600L

    /** A moving finger is reported at least this often, so a longer silence means it rested. */
    const val MOVE_REPORT_GAP_MS = 50L

    /**
     * Makes a step from what the fingers did. [strokes] can be in any order with any time base.
     * Taps and long presses keep their spot and exact touch time; everything else keeps
     * every finger's exact path and timing so it plays back the same way.
     */
    fun fromRecording(strokes: List<Stroke>, slopPx: Float): Step {
        require(strokes.isNotEmpty())
        val t0 = strokes.minOf { it.startMs }
        val s = strokes.map { st -> st.map { it.copy(t = it.t - t0) } }.sortedBy { it.startMs }
        val first = s.first()
        val total = s.maxOf { it.endMs }.coerceAtLeast(1L)
        val type = when {
            s.size == 1 -> when {
                first.moved(slopPx) ->
                    if (first.holdBeforeMoveMs(slopPx) >= LONG_PRESS_MS) StepType.DRAG else StepType.SWIPE
                first.durationMs >= LONG_PRESS_MS -> StepType.LONG_PRESS
                else -> StepType.TAP
            }
            !overlaps(s) && s.all { !it.moved(slopPx) && it.durationMs < LONG_PRESS_MS } &&
                s.all { dist(it.start, first.start) <= slopPx * 3 } -> StepType.DOUBLE_TAP
            else -> StepType.GESTURE
        }
        val keepPath = type != StepType.TAP && type != StepType.LONG_PRESS
        return Step(
            type = type,
            x = first.start.x,
            y = first.start.y,
            x2 = first.end.x,
            y2 = first.end.y,
            durationMs = if (keepPath) total else first.durationMs,
            strokes = if (keepPath) s else emptyList(),
        )
    }

    /** One step made from part of a recording, with when it started and ended (ms from the start). */
    data class Part(val step: Step, val startMs: Long, val endMs: Long)

    /**
     * Like [fromRecording], but quick taps on different spots (tapped faster than the
     * double-tap window) become separate Click / Double tap steps with their real timing,
     * instead of one combined gesture.
     */
    fun partsFromRecording(strokes: List<Stroke>, slopPx: Float): List<Part> {
        val t0 = strokes.minOf { it.startMs }
        val s = strokes.map { st -> st.map { it.copy(t = it.t - t0) } }.sortedBy { it.startMs }
        val allTaps = s.size > 1 && !overlaps(s) && s.all { !it.moved(slopPx) && it.durationMs < LONG_PRESS_MS }
        if (!allTaps) return listOf(Part(fromRecording(s, slopPx), 0, s.maxOf { it.endMs }))
        val groups = mutableListOf(mutableListOf(s.first()))
        for (st in s.drop(1)) {
            if (dist(st.start, groups.last().first().start) <= slopPx * 3) groups.last() += st
            else groups += mutableListOf(st)
        }
        return groups.map { g ->
            val step = fromRecording(g, slopPx)
            Part(step, g.first().startMs, g.last().endMs)
        }
    }

    private fun overlaps(sorted: List<Stroke>): Boolean {
        var lastEnd = Long.MIN_VALUE
        for (st in sorted) {
            if (st.startMs < lastEnd) return true
            lastEnd = max(lastEnd, st.endMs)
        }
        return false
    }

    /** The touches a step makes: the recorded ones, or simple ones built from its settings. */
    fun strokesFor(step: Step): List<Stroke> {
        if (step.strokes.isNotEmpty()) return step.strokes
        val d = step.durationMs.coerceAtLeast(1L)
        fun p(x: Int, y: Int, t: Long) = TouchPoint(x, y, t)
        return when (step.type) {
            StepType.TAP, StepType.LONG_PRESS ->
                listOf(Stroke(listOf(p(step.x, step.y, 0), p(step.x, step.y, d))))
            StepType.DOUBLE_TAP -> {
                val tap = (d / 4).coerceAtLeast(1L)
                listOf(
                    Stroke(listOf(p(step.x, step.y, 0), p(step.x, step.y, tap))),
                    Stroke(listOf(p(step.x, step.y, d - tap), p(step.x, step.y, d))),
                )
            }
            StepType.SWIPE, StepType.GESTURE ->
                listOf(Stroke(listOf(p(step.x, step.y, 0), p(step.x2, step.y2, d))))
            StepType.DRAG -> {
                val hold = minOf(DRAG_HOLD_MS, d * 2 / 3)
                listOf(Stroke(listOf(p(step.x, step.y, 0), p(step.x, step.y, hold), p(step.x2, step.y2, d))))
            }
            else -> emptyList()
        }
    }

    /** A short name for a multi-finger or mixed gesture, such as "Pinch out". */
    fun describe(strokes: List<Stroke>, slopPx: Float = 24f): String {
        val fingers = maxFingersDown(strokes)
        if (fingers <= 1) return if (strokes.size > 1) "${strokes.size}-part gesture" else "Gesture"
        if (fingers == 2 && strokes.size == 2) {
            val (a, b) = strokes
            val before = dist(a.start, b.start)
            val after = dist(a.end, b.end)
            when {
                after - before > slopPx * 2 -> return "Pinch out (zoom in)"
                before - after > slopPx * 2 -> return "Pinch in (zoom out)"
                a.moved(slopPx) && b.moved(slopPx) -> return "Two-finger swipe"
            }
        }
        return "$fingers-finger gesture"
    }

    fun maxFingersDown(strokes: List<Stroke>): Int {
        val events = strokes.flatMap { listOf(it.startMs to 1, it.endMs to -1) }
            .sortedWith(compareBy({ it.first }, { it.second }))
        var down = 0
        var best = 0
        for ((_, d) in events) {
            down += d
            best = max(best, down)
        }
        return best.coerceAtLeast(1)
    }

    /**
     * Splits one finger's path into parts that each move at a steady speed, so a gesture
     * player that moves at constant speed per part can follow holds, slow starts and fast
     * flicks. Neighbouring parts share their joining point. At most [maxParts] parts.
     */
    fun timingParts(stroke: Stroke, maxParts: Int = 12): List<List<TouchPoint>> {
        val pts = stroke.points.fold(mutableListOf<TouchPoint>()) { acc, p ->
            if (acc.isNotEmpty() && acc.last().t >= p.t) acc[acc.lastIndex] = p.copy(t = acc.last().t) else acc += p
            acc
        }
        if (pts.size < 3) return listOf(pts)
        val travelled = DoubleArray(pts.size)
        for (i in 1 until pts.size) travelled[i] = travelled[i - 1] + dist(pts[i - 1], pts[i])
        var tolerance = max(4.0, travelled.last() * 0.02)
        var cuts: List<Int>
        while (true) {
            cuts = simplify(pts, travelled, tolerance)
            if (cuts.size - 1 <= maxParts) break
            tolerance *= 1.5
        }
        return cuts.zipWithNext { a, b -> pts.subList(a, b + 1).toList() }
    }

    /** Ramer–Douglas–Peucker on distance-travelled over time. Returns the kept indices. */
    private fun simplify(pts: List<TouchPoint>, travelled: DoubleArray, tolerance: Double): List<Int> {
        val keep = BooleanArray(pts.size)
        keep[0] = true
        keep[pts.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to pts.lastIndex)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            if (b - a < 2) continue
            val ta = pts[a].t.toDouble()
            val span = (pts[b].t - pts[a].t).toDouble()
            var worst = -1
            var worstErr = tolerance
            for (i in a + 1 until b) {
                val expected = if (span <= 0) travelled[a]
                else travelled[a] + (travelled[b] - travelled[a]) * (pts[i].t - ta) / span
                val err = abs(travelled[i] - expected)
                if (err > worstErr) {
                    worstErr = err
                    worst = i
                }
            }
            if (worst > 0) {
                keep[worst] = true
                stack.addLast(a to worst)
                stack.addLast(worst to b)
            }
        }
        return keep.indices.filter { keep[it] }
    }
}

/** Gesture types that are played as a path the user draws, rather than at one spot. */
val StepType.drawsPath: Boolean
    get() = this == StepType.SWIPE || this == StepType.DRAG || this == StepType.GESTURE

/**
 * Applies edits from the step editor. Recorded paths move, turn and stretch with the
 * new start and end points, and speed up or slow down evenly with the new time.
 */
fun Step.edited(x: Int, y: Int, x2: Int, y2: Int, durationMs: Long): Step {
    if (strokes.isEmpty()) return copy(x = x, y = y, x2 = x2, y2 = y2, durationMs = durationMs)
    var s = strokes
    if (durationMs != this.durationMs && this.durationMs > 0) {
        val f = durationMs.toDouble() / this.durationMs
        s = s.map { st -> st.map { it.copy(t = (it.t * f).roundToLong()) } }
    }
    val startMoved = x != this.x || y != this.y
    val endMoved = type.drawsPath && (x2 != this.x2 || y2 != this.y2)
    if (endMoved) {
        // Similarity transform that takes the old start/end onto the new start/end.
        val ax = (this.x2 - this.x).toDouble()
        val ay = (this.y2 - this.y).toDouble()
        val bx = (x2 - x).toDouble()
        val by = (y2 - y).toDouble()
        val a2 = ax * ax + ay * ay
        if (a2 >= 1.0) {
            val re = (bx * ax + by * ay) / a2
            val im = (by * ax - bx * ay) / a2
            s = s.map { st ->
                st.map { p ->
                    val dx = p.x - this.x
                    val dy = p.y - this.y
                    p.copy(x = (x + re * dx - im * dy).roundToInt(), y = (y + im * dx + re * dy).roundToInt())
                }
            }
        } else {
            s = s.map { st -> st.map { it.copy(x = it.x + x - this.x, y = it.y + y - this.y) } }
        }
    } else if (startMoved) {
        s = s.map { st -> st.map { it.copy(x = it.x + x - this.x, y = it.y + y - this.y) } }
    }
    val first = s.first()
    return copy(
        strokes = s,
        x = first.start.x,
        y = first.start.y,
        x2 = first.end.x,
        y2 = first.end.y,
        durationMs = s.maxOf { it.endMs }.coerceAtLeast(1L),
    )
}
