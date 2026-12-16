package app.autoclicker.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class StepType {
    TAP, DOUBLE_TAP, LONG_PRESS, SWIPE, DRAG, GESTURE, OPEN_APP, HOME, BACK, WAIT;

    /** Steps that are performed as a touch gesture on the screen. */
    val isGesture: Boolean
        get() = this == TAP || this == DOUBLE_TAP || this == LONG_PRESS ||
            this == SWIPE || this == DRAG || this == GESTURE
}

/**
 * One action in a macro.
 *
 * [delayAfterMs] is how long to wait after this step before the next one starts.
 * [durationMs] is the touch time for a tap, the press time for a long press, the whole
 * gesture time for swipes, drags, double taps and multi-finger gestures, and the wait
 * time for a WAIT step.
 * [strokes] is the exact touch as it was recorded (every finger's path and timing).
 * When it is empty the touch is built from x/y, x2/y2 and [durationMs].
 */
data class Step(
    val id: String = newId(),
    val type: StepType,
    val x: Int = 0,
    val y: Int = 0,
    val x2: Int = 0,
    val y2: Int = 0,
    val durationMs: Long = defaultDuration(type),
    val packageName: String? = null,
    val appLabel: String? = null,
    val freshStart: Boolean = false,
    val delayAfterMs: Long = DEFAULT_DELAY_MS,
    val strokes: List<Stroke> = emptyList(),
) {
    /** True if this step replays a recorded touch exactly. */
    val isExact: Boolean get() = strokes.isNotEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type.name)
        put("x", x)
        put("y", y)
        put("x2", x2)
        put("y2", y2)
        put("duration", durationMs)
        packageName?.let { put("pkg", it) }
        appLabel?.let { put("label", it) }
        put("fresh", freshStart)
        put("delay", delayAfterMs)
        if (strokes.isNotEmpty()) put("strokes", JSONArray().apply { strokes.forEach { put(it.toJson()) } })
    }

    companion object {
        const val DEFAULT_DELAY_MS = 500L
        const val TAP_MS = 50L

        fun defaultDuration(type: StepType): Long = when (type) {
            StepType.TAP -> TAP_MS
            StepType.DOUBLE_TAP -> 200L
            StepType.LONG_PRESS -> 800L
            StepType.SWIPE, StepType.GESTURE -> 300L
            StepType.DRAG -> 1_100L
            StepType.WAIT -> 1000L
            else -> 0L
        }

        /** A new step of [type] placed in the middle of a [width] x [height] screen. */
        fun create(type: StepType, width: Int, height: Int): Step {
            val cx = width / 2
            val cy = height / 2
            return when (type) {
                StepType.SWIPE, StepType.DRAG, StepType.GESTURE ->
                    Step(type = type, x = cx, y = (height * 0.7f).toInt(), x2 = cx, y2 = (height * 0.3f).toInt())
                StepType.OPEN_APP -> Step(type = type, delayAfterMs = 2000L)
                else -> Step(type = type, x = cx, y = cy)
            }
        }

        fun fromJson(o: JSONObject): Step {
            val type = runCatching { StepType.valueOf(o.getString("type")) }.getOrDefault(StepType.WAIT)
            return Step(
                id = o.optString("id").ifEmpty { newId() },
                type = type,
                x = o.optInt("x"),
                y = o.optInt("y"),
                x2 = o.optInt("x2"),
                y2 = o.optInt("y2"),
                durationMs = o.optLong("duration", defaultDuration(type)),
                packageName = o.optString("pkg").ifEmpty { null },
                appLabel = o.optString("label").ifEmpty { null },
                freshStart = o.optBoolean("fresh", false),
                delayAfterMs = o.optLong("delay", DEFAULT_DELAY_MS),
                strokes = o.optJSONArray("strokes")?.let { a ->
                    (0 until a.length()).mapNotNull { i -> a.optJSONArray(i)?.let(Stroke::fromJson) }
                } ?: emptyList(),
            )
        }
    }
}

/**
 * A saved list of steps plus how to run them.
 *
 * [repeatCount] is how many times the whole list runs; 0 means forever.
 * [screenWidth]/[screenHeight] are the screen size the spots were recorded on.
 */
data class Macro(
    val id: String = newId(),
    val name: String,
    val steps: List<Step> = emptyList(),
    val repeatCount: Int = 1,
    val startFromHome: Boolean = true,
    val screenWidth: Int,
    val screenHeight: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val repeatsForever: Boolean get() = repeatCount == 0

    /** Rough time for one run, in milliseconds. */
    val estimatedRunMs: Long
        get() = steps.sumOf { step ->
            step.delayAfterMs + when (step.type) {
                StepType.WAIT -> step.durationMs
                else -> if (step.type.isGesture) step.durationMs else 0L
            }
        }

    fun updateStep(id: String, transform: (Step) -> Step) =
        copy(steps = steps.map { if (it.id == id) transform(it) else it })

    fun removeStep(id: String) = copy(steps = steps.filterNot { it.id == id })

    fun moveStep(id: String, by: Int): Macro {
        val from = steps.indexOfFirst { it.id == id }
        if (from < 0) return this
        val to = (from + by).coerceIn(0, steps.lastIndex)
        if (to == from) return this
        val list = steps.toMutableList()
        list.add(to, list.removeAt(from))
        return copy(steps = list)
    }

    fun duplicateStep(id: String): Macro {
        val index = steps.indexOfFirst { it.id == id }
        if (index < 0) return this
        val list = steps.toMutableList()
        list.add(index + 1, steps[index].copy(id = newId()))
        return copy(steps = list)
    }

    fun setAllDelays(ms: Long) = copy(steps = steps.map { it.copy(delayAfterMs = ms) })

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("steps", JSONArray().apply { steps.forEach { put(it.toJson()) } })
        put("repeat", repeatCount)
        put("startFromHome", startFromHome)
        put("screenW", screenWidth)
        put("screenH", screenHeight)
        put("created", createdAt)
        put("updated", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): Macro {
            val arr = o.optJSONArray("steps") ?: JSONArray()
            return Macro(
                id = o.optString("id").ifEmpty { newId() },
                name = o.optString("name").ifEmpty { "Macro" },
                steps = List(arr.length()) { Step.fromJson(arr.getJSONObject(it)) },
                repeatCount = o.optInt("repeat", 1).coerceAtLeast(0),
                startFromHome = o.optBoolean("startFromHome", true),
                screenWidth = o.optInt("screenW", 1080),
                screenHeight = o.optInt("screenH", 2400),
                createdAt = o.optLong("created", System.currentTimeMillis()),
                updatedAt = o.optLong("updated", System.currentTimeMillis()),
            )
        }
    }
}
