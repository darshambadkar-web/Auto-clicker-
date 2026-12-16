package app.autoclicker.service

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.ui.Modifier
import app.autoclicker.data.MacroStore
import app.autoclicker.model.Gestures
import app.autoclicker.model.Macro
import app.autoclicker.model.Step
import app.autoclicker.model.StepType
import app.autoclicker.model.Stroke
import app.autoclicker.model.TouchPoint
import app.autoclicker.util.Apps
import app.autoclicker.util.screenSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Records what the user does, exactly: every finger, its path, speed and hold time.
 * A transparent layer catches each touch and hands it to the app underneath as soon as the
 * fingers lift. Tapping an app icon on the Home screen becomes an "Open app" step, which keeps
 * working if icons move. Quick taps in a row on one spot become one double or triple tap.
 */
internal class Recorder(private val svc: AutoClickerService) : AutoClickerService.Session {

    private val steps = mutableListOf<Step>()
    private val screen = svc.screenSize()
    private val slopPx = 20 * svc.resources.displayMetrics.density
    private val tapWindowMs = ViewConfiguration.getDoubleTapTimeout().toLong()

    private var panel: OverlayPanel? = null
    private var capture: TouchCaptureView? = null
    private var captureParams: WindowManager.LayoutParams? = null

    private val replayLock = Mutex()
    private var replaysRunning = 0
    private var ownTouchCaught = false

    private var currentPkg: String? = null
    private var lastEndTime = 0L
    private var lastStepAt = 0L
    private var lastStepPkg: String? = null
    private var paused = false
    private var pausedAt = 0L
    private var finished = false

    // Quick taps in a row, kept so the next one can be joined to them.
    private var tapRun: MutableList<Stroke>? = null
    private var tapRunFirstStep = 0
    private var tapRunEndBefore = 0L

    fun start() {
        publish()
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        svc.mainHandler.postDelayed({ if (!finished) showOverlays() }, 500)
    }

    private fun showOverlays() {
        currentPkg = svc.foregroundPackage
        try {
            panel = OverlayPanel(svc, initialY = (screen.y * 0.1f).toInt()) { p ->
                RecordingPanel(
                    dragModifier = Modifier.dragsPanel(p),
                    onBack = { svc.mainHandler.post { systemAction(StepType.BACK) } },
                    onHome = { svc.mainHandler.post { systemAction(StepType.HOME) } },
                    onPauseToggle = { svc.mainHandler.post { setPaused(!paused) } },
                    onStop = { svc.mainHandler.post { finish(save = true) } },
                    onDiscard = { svc.mainHandler.post { finish(save = false) } },
                )
            }.also { it.show() }
            startCapture()
        } catch (e: Exception) {
            svc.toast("Couldn't start recording: ${e.message}")
            cancel()
        }
    }

    // ---- Catching touches ------------------------------------------------------------

    private fun startCapture() {
        val view = TouchCaptureView(svc, TouchCaptureView.Mode.RECORD, ::onCaptured)
        view.onOwnTouchCaught = { ownTouchCaught = true }
        val params = Overlays.fullScreen(touchable = true)
        svc.windowManager.addView(view, params)
        capture = view
        captureParams = params
        panel?.bringToFront()
    }

    private fun setCaptureTouchable(touchable: Boolean) {
        val view = capture ?: return
        val params = captureParams ?: return
        Overlays.setTouchable(svc.windowManager, view, params, touchable)
    }

    private fun setPaused(pause: Boolean) {
        if (finished || pause == paused) return
        paused = pause
        tapRun = null
        if (pause) {
            pausedAt = SystemClock.uptimeMillis()
            capture?.paused = true
            setCaptureTouchable(false)
        } else {
            // The paused time doesn't count as a wait between steps.
            lastEndTime += SystemClock.uptimeMillis() - pausedAt
            capture?.paused = false
            if (replaysRunning == 0) setCaptureTouchable(true)
        }
        publish()
    }

    private fun onCaptured(g: CapturedGesture) {
        if (finished || paused || replaysRunning > 0) return
        record(g)
        passThrough(g.strokes)
    }

    /**
     * Plays the caught touch on the app underneath. Quick taps are played short, so the app
     * reacts sooner; the recorded step keeps the real time.
     */
    private fun passThrough(strokes: List<Stroke>) {
        val quickTap = strokes.size == 1 && strokes[0].let { !it.moved(slopPx) && it.durationMs < Gestures.LONG_PRESS_MS }
        val played = if (quickTap) {
            val p = strokes[0].start
            listOf(Stroke(listOf(TouchPoint(p.x, p.y, 0), TouchPoint(p.x, p.y, minOf(strokes[0].durationMs, QUICK_TAP_MS)))))
        } else {
            strokes
        }
        val touch = Step(type = StepType.GESTURE, strokes = played)
        replaysRunning++
        capture?.replaying = true
        setCaptureTouchable(false)
        svc.scope.launch {
            try {
                replayLock.withLock {
                    var wait = FIRST_WAIT_MS
                    for (attempt in 1..3) {
                        // Give the layer a moment to stop catching touches.
                        delay(wait)
                        if (finished) break
                        ownTouchCaught = false
                        svc.performStepGesture(touch)
                        // It landed on the layer, not the app: wait a little longer and retry.
                        if (!ownTouchCaught) break
                        wait = RETRY_WAIT_MS
                    }
                }
            } finally {
                replaysRunning--
                if (replaysRunning == 0) {
                    capture?.replaying = false
                    if (!finished && !paused) setCaptureTouchable(true)
                }
            }
        }
    }

    // ---- Steps -----------------------------------------------------------------------

    private fun record(g: CapturedGesture) {
        val strokes = g.strokes.map { s -> s.map { it.copy(t = it.t + g.downTime) } }
        val quickTaps = strokes.all { !it.moved(slopPx) && it.durationMs < Gestures.LONG_PRESS_MS }
        val run = tapRun
        if (quickTaps && run != null && steps.size >= tapRunFirstStep &&
            strokes.minOf { it.startMs } - run.maxOf { it.endMs } <= tapWindowMs &&
            run.size + strokes.size <= MAX_TAPS_JOINED
        ) {
            // Another quick tap straight after: record the taps again, together.
            while (steps.size > tapRunFirstStep) steps.removeAt(steps.lastIndex)
            lastEndTime = tapRunEndBefore
            run += strokes
        } else {
            tapRun = if (quickTaps) strokes.toMutableList() else null
            tapRunFirstStep = steps.size
            tapRunEndBefore = lastEndTime
        }
        val all = tapRun ?: strokes
        val t0 = all.minOf { it.startMs }
        val rel = all.map { s -> s.map { it.copy(t = it.t - t0) } }
        for (part in Gestures.partsFromRecording(rel, slopPx)) {
            addStep(part.step, t0 + part.startMs, t0 + part.endMs)
        }
    }

    private fun addStep(step: Step, startTime: Long, endTime: Long) {
        if (steps.isNotEmpty()) {
            val gap = startTime - lastEndTime
            steps[steps.lastIndex] = steps.last().copy(delayAfterMs = roundDelay(gap))
        }
        steps += step
        lastEndTime = endTime
        lastStepAt = SystemClock.uptimeMillis()
        lastStepPkg = currentPkg
        publish()
    }

    /** Presses Back or Home; records it unless paused. */
    private fun systemAction(type: StepType) {
        if (finished) return
        if (!paused) {
            tapRun = null
            val now = SystemClock.uptimeMillis()
            addStep(Step(type = type), now, now)
        }
        svc.performGlobalAction(
            if (type == StepType.HOME) AccessibilityService.GLOBAL_ACTION_HOME
            else AccessibilityService.GLOBAL_ACTION_BACK
        )
    }

    override fun onForegroundChanged(pkg: String) {
        val previous = currentPkg
        currentPkg = pkg
        if (finished || paused || previous == null || previous == pkg || steps.isEmpty()) return
        val sinceLastStep = SystemClock.uptimeMillis() - lastStepAt
        val last = steps.last()
        if (svc.isLauncher(previous) && !svc.isLauncher(pkg)) {
            // A tap on the Home screen opened an app: save it as "Open app".
            if (last.type == StepType.TAP && svc.isLauncher(lastStepPkg) &&
                sinceLastStep < 5_000 && Apps.isInstalled(svc, pkg)
            ) {
                tapRun = null
                steps[steps.lastIndex] = last.copy(
                    type = StepType.OPEN_APP,
                    packageName = pkg,
                    appLabel = Apps.label(svc, pkg),
                    x = 0, y = 0,
                    durationMs = 0,
                    strokes = emptyList(),
                )
                publish()
            }
        } else if (!svc.isLauncher(previous) && svc.isLauncher(pkg)) {
            // The Home screen appeared without a recorded step causing it:
            // the user used the system Home gesture or button.
            if (sinceLastStep > 1_500 && last.type != StepType.HOME) {
                tapRun = null
                val now = SystemClock.uptimeMillis()
                addStep(Step(type = StepType.HOME), now, now)
            }
        }
    }

    private fun publish() {
        svc.setStatus(AutoClickerService.Status.Recording(steps.size, paused))
    }

    // ---- Ending ----------------------------------------------------------------------

    private fun finish(save: Boolean) {
        if (finished) return
        finished = true
        removeOverlays()
        svc.endSession(this)
        if (save && steps.isNotEmpty()) {
            steps[steps.lastIndex] = steps.last().copy(delayAfterMs = 1_000)
            val macro = Macro(
                name = MacroStore.nextName(),
                steps = steps.toList(),
                screenWidth = screen.x,
                screenHeight = screen.y,
            )
            MacroStore.add(macro)
            svc.toast("Saved “${macro.name}” with ${steps.size} steps")
            svc.openMainApp(macro.id)
        } else {
            svc.toast(if (save) "Nothing was recorded" else "Recording discarded")
            svc.openMainApp(null)
        }
    }

    override fun cancel() {
        if (finished) return
        finished = true
        removeOverlays()
        svc.endSession(this)
    }

    private fun removeOverlays() {
        panel?.remove()
        panel = null
        Overlays.remove(svc.windowManager, capture)
        capture = null
    }

    /** The real gap between two actions, to the millisecond. */
    private fun roundDelay(ms: Long): Long = ms.coerceIn(0L, 3_600_000L)

    private companion object {
        /** How long a quick tap is played on the app while recording. */
        const val QUICK_TAP_MS = 40L

        /** Time for the layer to stop catching touches before a touch is played under it. */
        const val FIRST_WAIT_MS = 40L
        const val RETRY_WAIT_MS = 60L

        /** At most this many quick taps in a row are joined into one step. */
        const val MAX_TAPS_JOINED = 10
    }
}
