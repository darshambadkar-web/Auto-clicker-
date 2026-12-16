package app.autoclicker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdsClick
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Pinch
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.autoclicker.model.Gestures
import app.autoclicker.model.Step
import app.autoclicker.model.StepType
import app.autoclicker.util.Apps
import app.autoclicker.util.formatMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

val StepType.icon: ImageVector
    get() = when (this) {
        StepType.TAP -> Icons.Rounded.TouchApp
        StepType.DOUBLE_TAP -> Icons.Rounded.AdsClick
        StepType.LONG_PRESS -> Icons.Rounded.PanTool
        StepType.SWIPE -> Icons.Rounded.Swipe
        StepType.DRAG -> Icons.Rounded.OpenWith
        StepType.GESTURE -> Icons.Rounded.Pinch
        StepType.OPEN_APP -> Icons.Rounded.Apps
        StepType.HOME -> Icons.Rounded.Home
        StepType.BACK -> Icons.AutoMirrored.Rounded.ArrowBack
        StepType.WAIT -> Icons.Rounded.HourglassTop
    }

val StepType.label: String
    get() = when (this) {
        StepType.TAP -> "Click"
        StepType.DOUBLE_TAP -> "Double tap"
        StepType.LONG_PRESS -> "Long press"
        StepType.SWIPE -> "Swipe"
        StepType.DRAG -> "Hold and drag"
        StepType.GESTURE -> "Multi-finger gesture"
        StepType.OPEN_APP -> "Open app"
        StepType.HOME -> "Go to Home screen"
        StepType.BACK -> "Press Back"
        StepType.WAIT -> "Wait"
    }

val StepType.hint: String
    get() = when (this) {
        StepType.TAP -> "Tap one spot on the screen"
        StepType.DOUBLE_TAP -> "Tap the same spot twice, quickly"
        StepType.LONG_PRESS -> "Touch and hold one spot"
        StepType.SWIPE -> "Drag from one spot to another"
        StepType.DRAG -> "Hold, then move, like dragging an icon"
        StepType.GESTURE -> "Pinch, zoom or use several fingers"
        StepType.OPEN_APP -> "Launch any installed app"
        StepType.HOME -> "Like pressing the Home button"
        StepType.BACK -> "Like pressing the Back button"
        StepType.WAIT -> "Pause before the next step"
    }

val Step.title: String
    get() = when (type) {
        StepType.OPEN_APP -> if (packageName == null) "Open app" else "Open ${appLabel ?: packageName}"
        StepType.TAP -> "Click here"
        StepType.DOUBLE_TAP -> when (val n = tapCount) {
            2 -> "Double tap"
            3 -> "Triple tap"
            else -> "$n taps"
        }
        StepType.GESTURE -> if (isExact) Gestures.describe(strokes) else type.label
        else -> type.label
    }

private val Step.tapCount: Int get() = if (type == StepType.DOUBLE_TAP && isExact) strokes.size else 2

private val Step.exactNote: String get() = if (isExact) " · exact" else ""

val Step.detail: String
    get() = when (type) {
        StepType.TAP -> "Tap at ($x, $y) · ${formatMs(durationMs)}"
        StepType.DOUBLE_TAP -> "$tapCount taps at ($x, $y) in ${formatMs(durationMs)}$exactNote"
        StepType.LONG_PRESS -> "Hold ${formatMs(durationMs)} at ($x, $y)"
        StepType.SWIPE -> "($x, $y) → ($x2, $y2) in ${formatMs(durationMs)}$exactNote"
        StepType.DRAG -> {
            val hold = Gestures.strokesFor(this).firstOrNull()?.holdBeforeMoveMs(24f) ?: 0L
            "Hold ${formatMs(hold)} at ($x, $y), drag to ($x2, $y2)$exactNote"
        }
        StepType.GESTURE -> {
            val n = Gestures.maxFingersDown(Gestures.strokesFor(this))
            "${if (n == 1) "1 finger" else "$n fingers"} from ($x, $y) · ${formatMs(durationMs)}$exactNote"
        }
        StepType.OPEN_APP -> when {
            packageName == null -> "No app chosen yet. Tap to choose one"
            freshStart -> "Fresh start · $packageName"
            else -> packageName
        }
        StepType.HOME -> "System Home action"
        StepType.BACK -> "System Back action"
        StepType.WAIT -> "Pause for ${formatMs(durationMs)}"
    }

/** Container and content colours used for a step type everywhere in the app. */
@Composable
fun StepType.colors(): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (this) {
        StepType.TAP, StepType.DOUBLE_TAP, StepType.LONG_PRESS,
        StepType.SWIPE, StepType.DRAG, StepType.GESTURE -> c.primaryContainer to c.onPrimaryContainer
        StepType.OPEN_APP -> c.tertiaryContainer to c.onTertiaryContainer
        StepType.HOME, StepType.BACK -> c.secondaryContainer to c.onSecondaryContainer
        StepType.WAIT -> c.surfaceContainerHighest to c.onSurfaceVariant
    }
}

@Composable
fun StepTypeBadge(type: StepType, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val (container, content) = type.colors()
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(type.icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
fun AppIcon(pkg: String?, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, pkg) {
        value = if (pkg == null) null else withContext(Dispatchers.IO) { Apps.icon(context, pkg) }
    }
    val image = bitmap
    if (image != null) {
        Image(image, contentDescription = null, modifier = modifier.size(size))
    } else {
        StepTypeBadge(StepType.OPEN_APP, size, modifier)
    }
}

/** A tiny phone outline with a dot (or arrow) showing where a gesture step touches. */
@Composable
fun ScreenThumb(step: Step, screenWidth: Int, screenHeight: Int, modifier: Modifier = Modifier) {
    val w = screenWidth.coerceAtLeast(1)
    val h = screenHeight.coerceAtLeast(1)
    val ratio = h.toFloat() / w
    var thumbW = 30.dp
    var thumbH = thumbW * ratio
    if (thumbH > 60.dp) {
        thumbH = 60.dp
        thumbW = thumbH / ratio
    }
    val frame = MaterialTheme.colorScheme.outline
    val screen = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(thumbW, thumbH)) {
        val corner = CornerRadius(4.dp.toPx())
        drawRoundRect(screen, cornerRadius = corner)
        drawRoundRect(frame, cornerRadius = corner, style = Stroke(1.dp.toPx()))
        fun map(x: Int, y: Int) = Offset(
            (x.toFloat() / w).coerceIn(0f, 1f) * size.width,
            (y.toFloat() / h).coerceIn(0f, 1f) * size.height,
        )
        for (stroke in Gestures.strokesFor(step)) {
            val pts = stroke.points.map { map(it.x, it.y) }
            val start = pts.first()
            val end = pts.last()
            val moves = pts.any { (it - start).getDistance() > 1.5.dp.toPx() }
            if (moves) {
                val line = Path().apply {
                    moveTo(start.x, start.y)
                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(line, accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(accent, radius = 2.5.dp.toPx(), center = start)
                // Arrow head along the last bit of the path.
                val from = pts.lastOrNull { (end - it).getDistance() > 4.dp.toPx() } ?: start
                val angle = atan2(end.y - from.y, end.x - from.x)
                val len = 5.dp.toPx()
                val head = Path().apply {
                    moveTo(end.x, end.y)
                    lineTo(end.x - len * cos(angle - 0.5f), end.y - len * sin(angle - 0.5f))
                    lineTo(end.x - len * cos(angle + 0.5f), end.y - len * sin(angle + 0.5f))
                    close()
                }
                drawPath(head, accent)
            } else {
                drawCircle(accent.copy(alpha = 0.3f), radius = 6.dp.toPx(), center = start)
                drawCircle(accent, radius = 3.dp.toPx(), center = start)
            }
        }
    }
}
