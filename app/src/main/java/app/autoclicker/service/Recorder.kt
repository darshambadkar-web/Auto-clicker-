package app.autoclicker.service

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.Modifier
import app.autoclicker.data.MacroStore
import app.autoclicker.model.Gestures
import app.autoclicker.model.Macro
import app.autoclicker.model.Step
import app.autoclicker.model.StepType
import app.autoclicker.util.Apps
import app.autoclicker.util.screenSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Records what the user does. A transparent layer catches each touch exactly (every finger,
 * its path, speed and hold time), saves it as steps, then replays it underneath so the app on
 * screen still reacts. Tapping an app icon on the Home screen becomes an "Open app" step,
 * which keeps working if icons move.
 */
internal class Recorder(private val svc: AutoClickerService) : AutoClickerService.Session {
    private val steps = mutableListOf<Step>()
    private val screen = svc.screenSize()

    private var capture: TouchCaptureView? = null
    private var captureParams: WindowManager.LayoutParams? = null
    private var panel: OverlayPanel? = null

    private var currentPkg: String? = null
    private var lastEndTime = 0L
    private var lastStepAt = 0L
    private var lastStepPkg: String? = null
    private var passingThrough = false
    private var finished = false

    fun start() {
        svc.setStatus(AutoClickerService.Status.Recording(0))
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        svc.mainHandler.postDelayed({ if (!finished) showOverlays() }, 500)
    }

    private fun showOverlays() {
        currentPkg = svc.foregroundPackage
        try {
            val view = TouchCaptureView(svc, TouchCaptureView.Mode.RECORD, ::onGesture)
            val params = Overlays.fullScreen(touchable = true)
            svc.windowManager.addView(view, params)
            capture = view
            captureParams = params
            panel = OverlayPanel(svc, initialY = (screen.y * 0.1f).toInt()) { p ->
                RecordingPanel(
                    dragModifier = Modifier.dragsPanel(p),
                    onBack = { recordSystemAction(StepType.BACK) },
                    onHome = { recordSystemAction(StepType.HOME) },
                    onSave = { svc.mainHandler.post { finish(save = true) } },
                    onDiscard = { svc.mainHandler.post { finish(save = false) } },
                )
            }.also { it.show() }
        } catch (e: Exception) {
            svc.toast("Couldn't start recording: ${e.message}")
            cancel()
        }
    }

    private fun onGesture(g: CapturedGesture) {
        if (finished || passingThrough) return
        val slopPx = capture?.slopPx ?: (20 * svc.resources.displayMetrics.density)
        for (part in Gestures.partsFromRecording(g.strokes, slopPx)) {
            addStep(part.step, g.downTime + part.startMs, g.downTime + part.endMs)
        }
        passThrough(Step(type = StepType.GESTURE, strokes = g.strokes))
    }

    /** Replays the caught touch on the app underneath, with its exact timing. */
    private fun passThrough(touch: Step) {
        passingThrough = true
        capture?.replaying = true
        setCaptureTouchable(false)
        svc.scope.launch {
            try {
                delay(80) // let the layer stop catching touches first
                if (!finished) svc.performStepGesture(touch)
                delay(80)
            } finally {
                passingThrough = false
                capture?.replaying = false
                if (!finished) setCaptureTouchable(true)
            }
        }
    }

    private fun setCaptureTouchable(touchable: Boolean) {
        val view = capture ?: return
        val params = captureParams ?: return
        Overlays.setTouchable(svc.windowManager, view, params, touchable)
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
        svc.setStatus(AutoClickerService.Status.Recording(steps.size))
    }

    private fun recordSystemAction(type: StepType) {
        if (finished) return
        capture?.flushPending()
        val now = SystemClock.uptimeMillis()
        addStep(Step(type = type), now, now)
        svc.performGlobalAction(
            if (type == StepType.HOME) AccessibilityService.GLOBAL_ACTION_HOME
            else AccessibilityService.GLOBAL_ACTION_BACK
        )
    }

    override fun onForegroundChanged(pkg: String) {
        val previous = currentPkg
        currentPkg = pkg
        if (finished || previous == null || previous == pkg || steps.isEmpty()) return
        val sinceLastStep = SystemClock.uptimeMillis() - lastStepAt
        val last = steps.last()
        if (svc.isLauncher(previous) && !svc.isLauncher(pkg)) {
            // A tap on the Home screen opened an app: save it as "Open app".
            if (last.type == StepType.TAP && svc.isLauncher(lastStepPkg) &&
                sinceLastStep < 5_000 && Apps.isInstalled(svc, pkg)
            ) {
                steps[steps.lastIndex] = last.copy(
                    type = StepType.OPEN_APP,
                    packageName = pkg,
                    appLabel = Apps.label(svc, pkg),
                    x = 0, y = 0,
                    durationMs = 0,
                    strokes = emptyList(),
                )
                svc.setStatus(AutoClickerService.Status.Recording(steps.size))
            }
        } else if (!svc.isLauncher(previous) && svc.isLauncher(pkg)) {
            // The Home screen appeared without a recorded step causing it:
            // the user used the system Home gesture or button.
            if (sinceLastStep > 1_500 && last.type != StepType.HOME) {
                val now = SystemClock.uptimeMillis()
                addStep(Step(type = StepType.HOME), now, now)
            }
        }
    }

    private fun finish(save: Boolean) {
        if (finished) return
        if (save) capture?.flushPending()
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
}
