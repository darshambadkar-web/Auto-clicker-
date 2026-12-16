package app.autoclicker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import app.autoclicker.model.Macro
import app.autoclicker.model.Step
import app.autoclicker.model.StepType
import app.autoclicker.util.formatMs

private fun LayoutCoordinates.rectInRoot(): Rect = Rect(positionInRoot(), size.toSize())

/**
 * The macro drawn as a flowchart: Start → numbered steps joined by arrows that show
 * each delay → End, with a dashed loop arrow when the macro repeats.
 */
@Composable
fun Flowchart(
    macro: Macro,
    onStepClick: (Step) -> Unit,
    onDelayClick: (Step) -> Unit,
    onAddStep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var origin by remember { mutableStateOf(Offset.Zero) }
    var loopTarget by remember { mutableStateOf<Rect?>(null) }
    var endRect by remember { mutableStateOf<Rect?>(null) }
    val textMeasurer = rememberTextMeasurer()
    val loops = macro.repeatCount != 1 && macro.steps.isNotEmpty()
    val loopToStart = macro.startFromHome
    val loopLabel = if (macro.repeatsForever) "Repeat forever" else "Repeat ${macro.repeatCount}×"
    val labelStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)

    Box(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawBehind {
                if (!loops) return@drawBehind
                val t = loopTarget?.translate(-origin) ?: return@drawBehind
                val e = endRect?.translate(-origin) ?: return@drawBehind
                val lineX = size.width - 24.dp.toPx()
                val r = 14.dp.toPx()
                val path = Path().apply {
                    moveTo(e.right + 4.dp.toPx(), e.center.y)
                    lineTo(lineX - r, e.center.y)
                    quadraticTo(lineX, e.center.y, lineX, e.center.y - r)
                    lineTo(lineX, t.center.y + r)
                    quadraticTo(lineX, t.center.y, lineX - r, t.center.y)
                    lineTo(t.right + 8.dp.toPx(), t.center.y)
                }
                drawPath(
                    path,
                    colors.primary,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)),
                    ),
                )
                val ah = 9.dp.toPx()
                val tipX = t.right + 2.dp.toPx()
                drawPath(
                    Path().apply {
                        moveTo(tipX, t.center.y)
                        lineTo(tipX + ah, t.center.y - ah * 0.6f)
                        lineTo(tipX + ah, t.center.y + ah * 0.6f)
                        close()
                    },
                    colors.primary,
                )
                val layout = textMeasurer.measure(loopLabel, labelStyle)
                val midY = (t.center.y + e.center.y) / 2
                val tw = layout.size.width.toFloat()
                val th = layout.size.height.toFloat()
                rotate(degrees = -90f, pivot = Offset(lineX, midY)) {
                    val padH = 8.dp.toPx()
                    val padV = 3.dp.toPx()
                    drawRoundRect(
                        colors.primaryContainer,
                        topLeft = Offset(lineX - tw / 2 - padH, midY - th / 2 - padV),
                        size = Size(tw + 2 * padH, th + 2 * padV),
                        cornerRadius = CornerRadius(th),
                    )
                    drawText(layout, color = colors.onPrimaryContainer, topLeft = Offset(lineX - tw / 2, midY - th / 2))
                }
            }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TerminalNode(
                title = "Start",
                subtitle = if (macro.startFromHome) "From the Home screen" else "In the app you were using",
                icon = if (macro.startFromHome) Icons.Rounded.Home else Icons.Rounded.PlayArrow,
                container = colors.primary,
                content = colors.onPrimary,
                modifier = if (loopToStart) {
                    Modifier.onGloballyPositioned { loopTarget = it.rectInRoot() }
                } else {
                    Modifier
                },
            )
            ArrowLine(28.dp)
            macro.steps.forEachIndexed { index, step ->
                StepNode(
                    number = index + 1,
                    step = step,
                    macro = macro,
                    onClick = { onStepClick(step) },
                    modifier = if (index == 0 && !loopToStart) {
                        Modifier.onGloballyPositioned { loopTarget = it.rectInRoot() }
                    } else {
                        Modifier
                    },
                )
                DelayLink(step.delayAfterMs, isLast = index == macro.steps.lastIndex) { onDelayClick(step) }
            }
            OutlinedButton(onClick = onAddStep) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add step")
            }
            ArrowLine(28.dp)
            TerminalNode(
                title = "End",
                subtitle = when {
                    macro.steps.isEmpty() -> "Add steps above"
                    macro.repeatsForever -> "Then starts again, until you stop it"
                    macro.repeatCount > 1 -> "Then runs again, ${macro.repeatCount} runs in total"
                    else -> "Runs once"
                },
                icon = Icons.Rounded.Flag,
                container = colors.tertiaryContainer,
                content = colors.onTertiaryContainer,
                modifier = Modifier.onGloballyPositioned { endRect = it.rectInRoot() },
            )
        }
    }
}

@Composable
private fun TerminalNode(
    title: String,
    subtitle: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier, shape = CircleShape, color = container, contentColor = content, shadowElevation = 1.dp) {
        Row(
            Modifier.padding(start = 14.dp, end = 22.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = 0.8f))
            }
        }
    }
}

@Composable
private fun StepNode(number: Int, step: Step, macro: Macro, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ElevatedCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$number",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Spacer(Modifier.width(10.dp))
            if (step.type == StepType.OPEN_APP && step.packageName != null) {
                AppIcon(step.packageName, 40.dp)
            } else {
                StepTypeBadge(step.type, 40.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(
                    step.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    step.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (step.type.isGesture) {
                Spacer(Modifier.width(8.dp))
                ScreenThumb(step, macro.screenWidth, macro.screenHeight)
            }
        }
    }
}

/** Arrow between two steps, with the delay as a tappable chip in the middle. */
@Composable
private fun DelayLink(delayMs: Long, isLast: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PlainLine(10.dp)
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    if (isLast) "wait ${formatMs(delayMs)} at the end" else "wait ${formatMs(delayMs)}",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        ArrowLine(18.dp)
    }
}

@Composable
private fun PlainLine(height: Dp) {
    val color = MaterialTheme.colorScheme.outline
    Canvas(Modifier.size(width = 12.dp, height = height)) {
        drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), strokeWidth = 2.dp.toPx())
    }
}

@Composable
private fun ArrowLine(height: Dp) {
    val color = MaterialTheme.colorScheme.outline
    Canvas(Modifier.size(width = 14.dp, height = height)) {
        val cx = size.width / 2
        val head = 6.dp.toPx()
        drawLine(color, Offset(cx, 0f), Offset(cx, size.height - head), strokeWidth = 2.dp.toPx())
        drawPath(
            Path().apply {
                moveTo(cx, size.height)
                lineTo(cx - head * 0.8f, size.height - head)
                lineTo(cx + head * 0.8f, size.height - head)
                close()
            },
            color,
        )
    }
}
