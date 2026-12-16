package app.autoclicker.service

import androidx.compose.ui.Modifier
import app.autoclicker.data.MacroStore
import app.autoclicker.model.Gestures
import app.autoclicker.model.Step
import app.autoclicker.model.edited
import app.autoclicker.util.screenSize

/**
 * Lets the user choose where a step should touch: they go to the right screen,
 * press Pick, then tap the spot (or do the swipe, drag or pinch, which is saved exactly).
 * The step is updated and saved.
 */
internal class SpotPicker(
    private val svc: AutoClickerService,
    private val macroId: String,
    private val stepId: String,
    private val swipe: Boolean,
) : AutoClickerService.Session {
    private var panel: OverlayPanel? = null
    private var capture: TouchCaptureView? = null
    private var done = false

    fun start() {
        svc.setStatus(AutoClickerService.Status.Picking(swipe, capturing = false))
        // Give Auto Clicker a moment to move to the background first.
        svc.mainHandler.postDelayed({ if (!done) showPanel() }, 350)
    }

    private fun showPanel() {
        try {
            panel = OverlayPanel(svc, initialY = (svc.screenSize().y * 0.1f).toInt()) { p ->
                PickerPanel(dragModifier = Modifier.dragsPanel(p), swipe = swipe, onPick = { svc.mainHandler.post(::beginCapture) }, onCancel = { svc.mainHandler.post { finish(null) } })
            }.also { it.show() }
        } catch (e: Exception) {
            svc.toast("Couldn't show the picker: ${e.message}")
            cancel()
        }
    }

    private fun beginCapture() {
        if (done || capture != null) return
        val mode = if (swipe) TouchCaptureView.Mode.PICK_GESTURE else TouchCaptureView.Mode.PICK_TAP
        lateinit var view: TouchCaptureView
        view = TouchCaptureView(svc, mode) { g ->
            if (swipe && g.strokes.none { it.moved(view.slopPx) }) {
                svc.toast("Move your finger: swipe, drag or pinch")
            } else {
                svc.mainHandler.post { finish(g, view.slopPx) }
            }
        }
        svc.windowManager.addView(view, Overlays.fullScreen(touchable = true))
        capture = view
        panel?.bringToFront()
        svc.setStatus(AutoClickerService.Status.Picking(swipe, capturing = true))
    }

    private fun finish(g: CapturedGesture?, slopPx: Float = 0f) {
        if (done) return
        done = true
        removeOverlays()
        svc.endSession(this)
        if (g != null) {
            MacroStore.update(macroId) { m -> m.updateStep(stepId) { s -> applyTo(s, g, slopPx) } }
            svc.toast(if (swipe) "Gesture saved exactly" else "Spot saved")
        }
        svc.openMainApp(macroId)
    }

    private fun applyTo(step: Step, g: CapturedGesture, slopPx: Float): Step = if (swipe) {
        // Becomes whatever was done (swipe, hold-and-drag or multi-finger), saved exactly.
        Gestures.fromRecording(g.strokes, slopPx).copy(id = step.id, delayAfterMs = step.delayAfterMs)
    } else {
        // Where the finger was lifted, so the user can drag to fine-tune. A recorded double
        // tap moves along with it.
        val up = g.lastUp
        step.edited(up.x, up.y, step.x2 + up.x - step.x, step.y2 + up.y - step.y, step.durationMs)
    }

    override fun cancel() {
        if (done) return
        done = true
        removeOverlays()
        svc.endSession(this)
    }

    private fun removeOverlays() {
        panel?.remove()
        panel = null
        Overlays.remove(svc.windowManager, capture)
        capture = null
    }
}
