package app.autoclicker.service

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.AndroidUiDispatcher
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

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

/**
 * A short message that looks like a toast but is drawn as an accessibility overlay, so Android
 * shows it even while Auto Clicker is in the background. Touches pass straight through it.
 */
internal class OverlayMessage(private val service: AutoClickerService) {
    private var view: TextView? = null
    private val hide = Runnable { remove() }

    /** Call on the main thread. */
    fun show(message: String) {
        service.mainHandler.removeCallbacks(hide)
        remove()
        val density = service.resources.displayMetrics.density
        val screen = service.screenSize()
        val text = TextView(service).apply {
            this.text = message
            textSize = 14f
            setTextColor(0xFFF4EFF4.toInt())
            gravity = Gravity.CENTER
            maxWidth = (screen.x - 64 * density).roundToInt()
            val padH = (20 * density).roundToInt()
            val padV = (12 * density).roundToInt()
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                cornerRadius = 24 * density
                setColor(0xF2313033.toInt())
            }
            elevation = 6 * density
        }
        val params = Overlays.params(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            touchable = false,
            fullScreen = false,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (96 * density).roundToInt()
            windowAnimations = android.R.style.Animation_Toast
        }
        try {
            service.windowManager.addView(text, params)
            view = text
        } catch (e: Exception) {
            runCatching { Toast.makeText(service, message, Toast.LENGTH_SHORT).show() }
            return
        }
        service.mainHandler.postDelayed(hide, if (message.length > 32) LONG_MS else SHORT_MS)
    }

    fun remove() {
        service.mainHandler.removeCallbacks(hide)
        val v = view ?: return
        view = null
        Overlays.remove(service.windowManager, v)
    }

    private companion object {
        const val SHORT_MS = 2_500L
        const val LONG_MS = 3_500L
    }
}

/** Remembers whether a finger is on it right now. */
private class TouchWatchingFrame(context: Context) : FrameLayout(context) {
    var touched = false
        private set

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> touched = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touched = false
        }
        return super.dispatchTouchEvent(ev)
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

    // The panel's own recomposer. Compose's default one belongs to the window and stops for good
    // when the window is removed, so after bringToFront re-added the panel it stopped updating.
    private val uiContext = AndroidUiDispatcher.Main
    private val recomposer = Recomposer(uiContext)
    private val recomposeScope = CoroutineScope(uiContext)
    private var recomposing = false

    private val view = TouchWatchingFrame(service).apply {
        // Compose looks for these on the window's root view, which is this frame.
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        addView(
            ComposeView(service).apply {
                setParentCompositionContext(recomposer)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(owner))
                setContent { AutoClickerTheme { content(this@OverlayPanel) } }
            }
        )
    }

    /** True while a finger is on the panel. */
    val isTouched: Boolean get() = shown && view.touched

    private var shown = false
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragStartX = 0
    private var dragStartY = 0

    fun show() {
        if (shown) return
        owner.start()
        if (!recomposing) {
            recomposing = true
            recomposeScope.launch { recomposer.runRecomposeAndApplyChanges() }
        }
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
        recomposer.cancel()
        recomposeScope.cancel()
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
