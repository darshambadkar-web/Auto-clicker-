package app.autoclicker.service

import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.autoclicker.model.Step
import app.autoclicker.model.Gestures
import app.autoclicker.ui.theme.AutoClickerTheme
import app.autoclicker.util.screenSize
import kotlin.math.roundToInt

/** Window settings for overlays. Accessibility overlays need no "draw over apps" permission. */
internal object Overlays {
    fun params(width: Int, height: Int, touchable: Boolean, fullScreen: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (fullScreen) flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    fun fullScreen(touchable: Boolean) = params(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        touchable,
        fullScreen = true,
    )

    fun setTouchable(wm: WindowManager, view: View, params: WindowManager.LayoutParams, touchable: Boolean) {
        val newFlags = if (touchable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (newFlags == params.flags) return
        params.flags = newFlags
        if (view.isAttachedToWindow) {
            runCatching { wm.updateViewLayout(view, params) }
        }
    }

    fun remove(wm: WindowManager, view: View?) {
        if (view != null && view.isAttachedToWindow) {
            runCatching { wm.removeViewImmediate(view) }
        }
    }
}

/** Gives a ComposeView outside an activity the lifecycle it needs. */
internal class OverlayLifecycleOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun start() {
        if (registry.currentState != Lifecycle.State.INITIALIZED) return
        savedState.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }
}

/** A small floating Material panel that can be dragged around the screen. */
internal class OverlayPanel(
    private val service: AutoClickerService,
    initialY: Int,
    content: @Composable (OverlayPanel) -> Unit,
) {
    private val wm get() = service.windowManager
    private val owner = OverlayLifecycleOwner()
    private val density = service.resources.displayMetrics.density
    private val params = Overlays.params(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        touchable = true,
        fullScreen = false,
    ).apply {
        x = (8 * density).roundToInt()
        y = initialY
    }

    private val view = ComposeView(service).apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(owner))
        setContent { AutoClickerTheme { content(this@OverlayPanel) } }
    }

    private var shown = false
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartX = 0
    private var dragStartY = 0

    fun show() {
        if (shown) return
        owner.start()
        wm.addView(view, params)
        shown = true
    }

    /** Re-adds the panel so it sits above overlays added after it. */
    fun bringToFront() {
        if (!shown) return
        Overlays.remove(wm, view)
        runCatching { wm.addView(view, params) }
    }

    fun remove() {
        if (!shown) return
        shown = false
        Overlays.remove(wm, view)
        owner.destroy()
    }

    fun setTouchable(touchable: Boolean) {
        if (shown) Overlays.setTouchable(wm, view, params, touchable)
    }

    fun startDrag(rawX: Float, rawY: Float) {
        dragStartRawX = rawX
        dragStartRawY = rawY
        dragStartX = params.x
        dragStartY = params.y
    }

    fun dragTo(rawX: Float, rawY: Float) {
        if (!shown) return
        val screen = service.screenSize()
        params.x = (dragStartX + (rawX - dragStartRawX)).roundToInt()
            .coerceIn(0, (screen.x - view.width).coerceAtLeast(0))
        params.y = (dragStartY + (rawY - dragStartRawY)).roundToInt()
            .coerceIn(0, (screen.y - view.height).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(view, params) }
    }

    /** True if a gesture for [step] would start on top of this panel. */
    fun overlaps(step: Step): Boolean {
        if (!shown || !view.isAttachedToWindow || !step.type.isGesture) return false
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val pad = (12 * density).roundToInt()
        val rect = Rect(loc[0] - pad, loc[1] - pad, loc[0] + view.width + pad, loc[1] + view.height + pad)
        // A touch goes to the window under its first point, but check the whole path too.
        return Gestures.strokesFor(step).any { stroke ->
            stroke.points.zipWithNext().any { (a, b) ->
                (0..4).any { i ->
                    val t = i / 4f
                    rect.contains((a.x + (b.x - a.x) * t).roundToInt(), (a.y + (b.y - a.y) * t).roundToInt())
                }
            } || rect.contains(stroke.start.x, stroke.start.y)
        }
    }
}
