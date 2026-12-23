package app.autoclicker.service

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import androidx.compose.ui.Modifier
import app.autoclicker.model.Macro
import app.autoclicker.model.Step
import app.autoclicker.model.StepType
import app.autoclicker.util.screenSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Plays a macro: every step in order, waiting each step's delay, for the set number of runs. */
internal class Player(
    private val svc: AutoClickerService,
    private val macro: Macro,
) : AutoClickerService.Session {
    private val paused = MutableStateFlow(false)
    private var panel: OverlayPanel? = null
    private var indicator: TouchIndicatorView? = null
    private var job: Job? = null
    private var stepIndex = 0
    private var run = 1
    private var ended = false
    private var stoppedByUser = false

    fun start() {
        val screen = svc.screenSize()
        indicator = try {
            TouchIndicatorView(svc).also { svc.windowManager.addView(it, Overlays.fullScreen(touchable = false)) }
        } catch (e: Exception) {
            null
        }
        panel = try {
            OverlayPanel(svc, initialY = (screen.y * 0.1f).toInt()) { p ->
                PlayingPanel(dragModifier = Modifier.dragsPanel(p), onPauseToggle = ::togglePause, onStop = { svc.mainHandler.post(::stop) })
            }.also { it.show() }
        } catch (e: Exception) {
            null
        }
        publish()
        job = svc.scope.launch {
            var completed = false
            try {
                runMacro()
                completed = true
            } finally {
                cleanup()
                when {
                    completed -> svc.toast("Finished “${macro.name}”")
                    stoppedByUser -> svc.toast("Stopped")
                }
            }
        }
    }

    private suspend fun runMacro() {
        run = 0
        while (macro.repeatCount == 0 || run < macro.repeatCount) {
            run++
            if (macro.startFromHome) {
                svc.goHome()
            } else if (run == 1) {
                svc.awaitOwnScreensGone()
            }
            for ((i, step) in macro.steps.withIndex()) {
                stepIndex = i
                publish()
                waitWhileBarTouched()
                if (paused.value) paused.first { !it }
                val began = SystemClock.uptimeMillis()
                execute(step)
                // Opening an app waits until the app is in front. That time counts toward the
                // step's delay, so a recorded macro keeps its timing when the app opens quickly.
                val spent = if (step.type == StepType.OPEN_APP) SystemClock.uptimeMillis() - began else 0L
                delay((step.delayAfterMs - spent).coerceAtLeast(MIN_GAP_MS))
            }
        }
    }

    private suspend fun execute(step: Step) {
        when (step.type) {
            StepType.TAP, StepType.DOUBLE_TAP, StepType.LONG_PRESS,
            StepType.SWIPE, StepType.DRAG, StepType.GESTURE -> {
                indicator?.show(step)
                val p = panel
                val moveOutOfTheWay = p != null && p.overlaps(step)
                if (moveOutOfTheWay) {
                    p!!.setTouchable(false)
                    delay(100)
                }
                try {
                    svc.performStepGesture(step)
                } finally {
                    if (moveOutOfTheWay) p!!.setTouchable(true)
                }
            }
            StepType.OPEN_APP -> {
                val pkg = step.packageName
                if (pkg == null || !svc.openApp(pkg, step.freshStart)) {
                    svc.toast("Couldn't open ${step.appLabel ?: pkg ?: "the app"}")
                }
            }
            StepType.HOME -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            StepType.BACK -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            StepType.WAIT -> delay(step.durationMs)
        }
    }

    /**
     * Android cancels a real touch when a service sends a gesture, so a gesture sent while a
     * finger is on the control bar would swallow that Pause, Stop or drag. Fast macros made the
     * bar almost impossible to use. Wait until the finger lifts.
     */
    private suspend fun waitWhileBarTouched() {
        val p = panel ?: return
        if (!p.isTouched) return
        withTimeoutOrNull(MAX_HOLD_MS) {
            while (p.isTouched) delay(16)
        }
    }

    private fun togglePause() {
        paused.value = !paused.value
        publish()
    }

    private fun stop() {
        stoppedByUser = true
        cancel()
    }

    private fun publish() {
        if (ended) return
        svc.setStatus(
            AutoClickerService.Status.Playing(
                macroId = macro.id,
                macroName = macro.name,
                stepIndex = stepIndex,
                stepCount = macro.steps.size,
                run = run.coerceAtLeast(1),
                totalRuns = macro.repeatCount,
                paused = paused.value,
            )
        )
    }

    override fun cancel() {
        val j = job
        if (j != null && j.isActive) j.cancel() else cleanup()
    }

    private fun cleanup() {
        if (ended) return
        ended = true
        panel?.remove()
        panel = null
        Overlays.remove(svc.windowManager, indicator)
        indicator = null
        svc.endSession(this)
    }

    private companion object {
        const val MIN_GAP_MS = 10L
        const val MAX_HOLD_MS = 15_000L
    }
}
