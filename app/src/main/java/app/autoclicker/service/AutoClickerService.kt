package app.autoclicker.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import app.autoclicker.App
import app.autoclicker.model.Gestures
import app.autoclicker.model.Macro
import app.autoclicker.model.Step
import app.autoclicker.model.Stroke
import app.autoclicker.model.TouchPoint
import app.autoclicker.ui.MainActivity
import app.autoclicker.util.screenSize
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * The accessibility service that does the real work: it records touches through a
 * transparent overlay, replays them with dispatchGesture, presses Back/Home and opens apps.
 * Only one session (recording, playing or picking a spot) runs at a time.
 */
class AutoClickerService : AccessibilityService() {

    sealed interface Status {
        data object Idle : Status
        data class Recording(val stepCount: Int) : Status
        data class Playing(
            val macroId: String,
            val macroName: String,
            val stepIndex: Int,
            val stepCount: Int,
            val run: Int,
            val totalRuns: Int,
            val paused: Boolean,
        ) : Status
        data class Picking(val swipe: Boolean, val capturing: Boolean) : Status
    }

    internal interface Session {
        fun cancel()
        fun onForegroundChanged(pkg: String) {}
    }

    companion object {
        private const val TAG = "AutoClicker"
        private const val HOME_MIN_WAIT_MS = 250L
        private const val HOME_MAX_WAIT_MS = 6_000L
        private const val HOME_SETTLE_MS = 450L
        private const val POLL_MS = 50L
        private const val APP_MAX_WAIT_MS = 10_000L
        private const val APP_SETTLE_MS = 300L
        private val _instance = MutableStateFlow<AutoClickerService?>(null)

        /** The running service, or null while it is turned off in Accessibility settings. */
        val instance: StateFlow<AutoClickerService?> = _instance.asStateFlow()

        private val _status = MutableStateFlow<Status>(Status.Idle)
        val status: StateFlow<Status> = _status.asStateFlow()
    }

    internal val mainHandler = Handler(Looper.getMainLooper())
    internal val scope = MainScope()
    internal lateinit var windowManager: WindowManager
        private set

    /** Package of the app on screen, ignoring keyboards, the status bar and this app. */
    internal var foregroundPackage: String? = null
        private set

    /** When a Home screen app last came to the front, in [SystemClock.uptimeMillis]. */
    private var launcherShownAt = 0L

    /** When each app last showed a new window, in [SystemClock.uptimeMillis]. */
    private val shownAt = HashMap<String, Long>()

    private var launcherPackages: Set<String> = emptySet()
    private var ignoredPackages: Set<String> = emptySet()
    private var session: Session? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        refreshPackageSets()
        _instance.value = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val now = SystemClock.uptimeMillis()
        shownAt[pkg] = now
        if (pkg in launcherPackages) launcherShownAt = now
        if (pkg in ignoredPackages || pkg == foregroundPackage) return
        foregroundPackage = pkg
        session?.onForegroundChanged(pkg)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        scope.cancel()
        super.onDestroy()
    }

    private fun shutdown() {
        session?.cancel()
        session = null
        messages.remove()
        _status.value = Status.Idle
        if (_instance.value === this) _instance.value = null
    }

    private fun refreshPackageSets() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        launcherPackages = packageManager.queryIntentActivities(home, 0)
            .map { it.activityInfo.packageName }
            .filter { it != "com.android.settings" && it != "android" }
            .toSet()
        val imes = runCatching {
            getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.map { it.packageName }
        }.getOrNull().orEmpty()
        ignoredPackages = setOf(packageName, "com.android.systemui", "android") + imes
    }

    internal fun isLauncher(pkg: String?): Boolean = pkg != null && pkg in launcherPackages

    /**
     * Presses Home and waits until the Home screen is really in front. A fixed wait was not
     * enough on a slow or busy phone: the first tap could land on Auto Clicker's closing screen.
     */
    internal suspend fun goHome() {
        val pressedAt = SystemClock.uptimeMillis()
        performGlobalAction(GLOBAL_ACTION_HOME)
        delay(HOME_MIN_WAIT_MS)
        withTimeoutOrNull(HOME_MAX_WAIT_MS) {
            while (App.visibleScreens > 0 || (launcherShownAt < pressedAt && !isLauncher(foregroundPackage))) {
                delay(POLL_MS)
            }
        }
        delay(HOME_SETTLE_MS) // let the Home screen finish its opening animation
    }

    /** Waits until no Auto Clicker screen is showing, so the first step reaches the app behind it. */
    internal suspend fun awaitOwnScreensGone() {
        delay(HOME_MIN_WAIT_MS)
        withTimeoutOrNull(HOME_MAX_WAIT_MS) {
            while (App.visibleScreens > 0) delay(POLL_MS)
        }
        delay(HOME_SETTLE_MS)
    }

    // ---- Sessions -------------------------------------------------------------------

    val isBusy: Boolean get() = session != null

    fun startRecording(): Boolean {
        if (session != null) return false
        refreshPackageSets()
        session = Recorder(this).also { it.start() }
        return true
    }

    fun play(macro: Macro): Boolean {
        if (session != null) return false
        if (macro.steps.isEmpty()) {
            toast("This macro has no steps yet")
            return false
        }
        session = Player(this, macro).also { it.start() }
        return true
    }

    /** Lets the user point at a spot (or draw a swipe) on any screen for one step. */
    fun pickSpot(macroId: String, stepId: String, swipe: Boolean): Boolean {
        if (session != null) return false
        session = SpotPicker(this, macroId, stepId, swipe).also { it.start() }
        return true
    }

    fun stopCurrent() {
        session?.cancel()
    }

    internal fun setStatus(status: Status) {
        _status.value = status
    }

    internal fun endSession(s: Session) {
        if (session === s) {
            session = null
            _status.value = Status.Idle
        }
    }

    // ---- Actions --------------------------------------------------------------------

    /** Chained gestures are turned off after they keep failing on this device. */
    private var chainFailures = 0

    /**
     * Performs a touch step exactly as it was recorded: where each finger lands, the path it
     * takes, how fast it moves, how long it stays down and when it lifts.
     * Returns false if the system refused or cancelled the gesture.
     */
    internal suspend fun performStepGesture(step: Step): Boolean {
        val strokes = fitToScreen(Gestures.strokesFor(step))
        if (strokes.isEmpty()) return false
        if (strokes.size == 1 && chainFailures < 3) {
            // One finger whose speed changes (a hold before dragging, a slow start then a
            // flick): play it as chained parts that each move at a steady speed, keeping
            // the finger down between parts.
            val parts = Gestures.timingParts(strokes[0])
            if (parts.size > 1) {
                when (dispatchChain(parts)) {
                    Chain.DONE -> {
                        chainFailures = 0
                        return true
                    }
                    Chain.LATER_FAILED -> chainFailures++
                    Chain.FIRST_FAILED -> Unit
                }
            }
        }
        return dispatchAwait(buildGesture(strokes))
    }

    private enum class Chain { DONE, FIRST_FAILED, LATER_FAILED }

    private suspend fun dispatchChain(parts: List<List<TouchPoint>>): Chain {
        var prev: GestureDescription.StrokeDescription? = null
        for ((i, part) in parts.withIndex()) {
            val more = i < parts.lastIndex
            val path = pathOf(part)
            val duration = (part.last().t - part.first().t).coerceIn(1L, GestureDescription.getMaxGestureDuration())
            val stroke = try {
                prev?.continueStroke(path, 0L, duration, more)
                    ?: GestureDescription.StrokeDescription(path, 0L, duration, more)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't build gesture part", e)
                return if (i == 0) Chain.FIRST_FAILED else Chain.LATER_FAILED
            }
            val ok = awaitGesture(GestureDescription.Builder().addStroke(stroke).build()) {
                // Stopped part-way: lift the finger once this part has finished.
                if (more) liftFinger(stroke, part.last())
            }
            if (!ok) return if (i == 0) Chain.FIRST_FAILED else Chain.LATER_FAILED
            prev = stroke
        }
        return Chain.DONE
    }

    private fun liftFinger(stroke: GestureDescription.StrokeDescription, at: TouchPoint) {
        try {
            val lift = stroke.continueStroke(pathOf(listOf(at)), 0L, 1L, false)
            dispatch(GestureDescription.Builder().addStroke(lift).build()) {}
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't lift the finger", e)
        }
    }

    private suspend fun dispatchAwait(gesture: GestureDescription?): Boolean =
        if (gesture == null) false else awaitGesture(gesture) {}

    /**
     * Dispatches [gesture] and waits for it. If the caller is cancelled while it runs,
     * [afterCancelled] is called when the gesture finishes.
     */
    private suspend fun awaitGesture(gesture: GestureDescription, afterCancelled: () -> Unit): Boolean =
        suspendCancellableCoroutine { cont ->
            dispatch(gesture) { ok ->
                if (cont.isActive) cont.resume(ok) else if (ok) afterCancelled()
            }
        }

    /** [onDone] is always called exactly once, on the main thread. */
    private fun dispatch(gesture: GestureDescription, onDone: (Boolean) -> Unit) {
        val accepted = try {
            dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = onDone(true)
                override fun onCancelled(gestureDescription: GestureDescription?) = onDone(false)
            }, null)
        } catch (e: Exception) {
            Log.w(TAG, "Gesture rejected", e)
            false
        }
        if (!accepted) mainHandler.post { onDone(false) }
    }

    /** Keeps every point on screen, starts the gesture at 0 and fits it in the system's time limit. */
    private fun fitToScreen(strokes: List<Stroke>): List<Stroke> {
        if (strokes.isEmpty()) return strokes
        val size = screenSize()
        val maxX = (size.x - 1).coerceAtLeast(0)
        val maxY = (size.y - 1).coerceAtLeast(0)
        val t0 = strokes.minOf { it.startMs }
        var s = strokes.take(GestureDescription.getMaxStrokeCount()).map { st ->
            st.map { TouchPoint(it.x.coerceIn(0, maxX), it.y.coerceIn(0, maxY), it.t - t0) }
        }
        val limit = GestureDescription.getMaxGestureDuration() - 1
        val end = s.maxOf { it.endMs }
        if (end > limit) {
            val f = limit.toDouble() / end
            s = s.map { st -> st.map { it.copy(t = (it.t * f).toLong()) } }
        }
        return s
    }

    private fun pathOf(points: List<TouchPoint>): Path = Path().apply {
        moveTo(points[0].x.toFloat(), points[0].y.toFloat())
        if (points.size == 1) lineTo(points[0].x.toFloat(), points[0].y.toFloat())
        for (i in 1 until points.size) lineTo(points[i].x.toFloat(), points[i].y.toFloat())
    }

    /** All fingers in one gesture, each with its own start time and steady speed. */
    private fun buildGesture(strokes: List<Stroke>): GestureDescription? = try {
        val limit = GestureDescription.getMaxGestureDuration()
        GestureDescription.Builder().apply {
            for (st in strokes) {
                val start = st.startMs.coerceIn(0L, limit - 1)
                val duration = st.durationMs.coerceIn(1L, limit - start)
                addStroke(GestureDescription.StrokeDescription(pathOf(st.points), start, duration))
            }
        }.build()
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't build gesture", e)
        null
    }

    /**
     * Opens an app and waits until its window is really in front (at most [APP_MAX_WAIT_MS]).
     * A fixed delay was not enough when an app was slow to start: the next tap landed on the
     * Home screen. Returns false if the app could not be opened.
     */
    internal suspend fun openApp(pkg: String, freshStart: Boolean): Boolean {
        // Already in front and kept as it is: Android shows no new window, so don't wait for one.
        val nothingToWaitFor = !freshStart && foregroundPackage == pkg
        val startedAt = SystemClock.uptimeMillis()
        if (!launchApp(pkg, freshStart)) return false
        if (nothingToWaitFor) return true
        val shown = withTimeoutOrNull(APP_MAX_WAIT_MS) {
            while ((shownAt[pkg] ?: 0L) < startedAt) delay(POLL_MS)
        } != null
        if (shown) delay(APP_SETTLE_MS) // let the app draw its first screen
        return true
    }

    internal fun launchApp(pkg: String, freshStart: Boolean): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                if (freshStart) Intent.FLAG_ACTIVITY_CLEAR_TASK else Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        )
        return try {
            startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not open $pkg", e)
            false
        }
    }

    /** Brings Auto Clicker back to the front, optionally opening one macro. */
    internal fun openMainApp(macroId: String?) {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        macroId?.let { intent.putExtra(MainActivity.EXTRA_MACRO_ID, it) }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not open the app", e)
        }
    }

    private val messages = OverlayMessage(this)

    /**
     * Shows a short message like a toast. Android 13 and later hide real toasts from an app in
     * the background unless it may post notifications, and this service always is in the
     * background, so the message is drawn in an accessibility overlay instead.
     */
    internal fun toast(message: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) messages.show(message) else mainHandler.post { messages.show(message) }
    }
}
