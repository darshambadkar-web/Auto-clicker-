package app.autoclicker.service

import android.view.MotionEvent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val RecordRed = Color(0xFFE53935)

/** Dragging this part of a panel moves the whole floating window. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.dragsPanel(panel: OverlayPanel): Modifier = pointerInteropFilter { e ->
    when (e.actionMasked) {
        MotionEvent.ACTION_DOWN -> panel.startDrag(e.rawX, e.rawY)
        MotionEvent.ACTION_MOVE -> panel.dragTo(e.rawX, e.rawY)
    }
    true
}

@Composable
private fun PanelSurface(content: @Composable RowScope.() -> Unit) {
    Surface(
        modifier = Modifier.padding(10.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
private fun DragGrip(dragModifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = dragModifier.padding(vertical = 8.dp).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.DragIndicator,
            contentDescription = "Move",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Composable
private fun PulsingDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "alpha",
    )
    Spacer(
        Modifier
            .padding(start = 4.dp, end = 8.dp)
            .size(12.dp)
            .graphicsLayer { this.alpha = alpha }
            .background(color, CircleShape)
    )
}

@Composable
internal fun RecordingPanel(
    dragModifier: Modifier,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onPauseToggle: () -> Unit,
    onStop: () -> Unit,
    onDiscard: () -> Unit,
) {
    val status by AutoClickerService.status.collectAsState()
    val s = status as? AutoClickerService.Status.Recording
    val count = s?.stepCount ?: 0
    val paused = s?.paused == true
    PanelSurface {
        DragGrip(dragModifier) {
            if (paused) {
                Spacer(
                    Modifier
                        .padding(start = 4.dp, end = 8.dp)
                        .size(12.dp)
                        .background(MaterialTheme.colorScheme.outline, CircleShape)
                )
            } else {
                PulsingDot(RecordRed)
            }
            Column {
                Text(
                    if (paused) "Paused" else "Recording",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (count == 1) "1 step" else "$count steps",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Compact buttons so the bar fits on narrow phones.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            val small = Modifier.size(40.dp)
            IconButton(onClick = onBack, modifier = small) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Press Back and record it")
            }
            IconButton(onClick = onHome, modifier = small) {
                Icon(Icons.Rounded.Home, contentDescription = "Go Home and record it")
            }
            Spacer(Modifier.width(2.dp))
            FilledTonalIconButton(onClick = onPauseToggle, modifier = small) {
                if (paused) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume recording")
                } else {
                    Icon(Icons.Rounded.Pause, contentDescription = "Pause recording")
                }
            }
            Spacer(Modifier.width(4.dp))
            FilledIconButton(
                onClick = onStop,
                modifier = small,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = "Stop and save")
            }
            IconButton(onClick = onDiscard, modifier = small) {
                Icon(Icons.Rounded.Close, contentDescription = "Discard recording")
            }
        }
    }
}

@Composable
internal fun PlayingPanel(
    dragModifier: Modifier,
    onPauseToggle: () -> Unit,
    onStop: () -> Unit,
) {
    val status by AutoClickerService.status.collectAsState()
    val s = status as? AutoClickerService.Status.Playing
    PanelSurface {
        DragGrip(dragModifier) {
            Column(Modifier.width(136.dp).padding(start = 4.dp)) {
                Text(
                    s?.macroName ?: "Playing",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (s != null) {
                    val runs = if (s.totalRuns == 0) "∞" else s.totalRuns.toString()
                    Text(
                        if (s.paused) "Paused · step ${s.stepIndex + 1}/${s.stepCount}"
                        else "Step ${s.stepIndex + 1}/${s.stepCount} · run ${s.run}/$runs",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { (s.stepIndex + 1f) / s.stepCount.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        FilledTonalIconButton(onClick = onPauseToggle) {
            if (s?.paused == true) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume")
            } else {
                Icon(Icons.Rounded.Pause, contentDescription = "Pause")
            }
        }
        FilledIconButton(
            onClick = onStop,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) {
            Icon(Icons.Rounded.Stop, contentDescription = "Stop")
        }
    }
}

@Composable
internal fun PickerPanel(
    dragModifier: Modifier,
    swipe: Boolean,
    onPick: () -> Unit,
    onCancel: () -> Unit,
) {
    val status by AutoClickerService.status.collectAsState()
    val capturing = (status as? AutoClickerService.Status.Picking)?.capturing == true
    PanelSurface {
        DragGrip(dragModifier) {
            Column(Modifier.widthIn(max = 180.dp).padding(start = 4.dp)) {
                Text(
                    when {
                        capturing && swipe -> "Do the gesture"
                        capturing -> "Tap the spot"
                        else -> "Open the right screen"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    when {
                        capturing && swipe -> "Swipe, drag or pinch. It's saved exactly"
                        capturing -> "Drag to adjust, lift to choose"
                        else -> "Then press Pick"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!capturing) {
            Button(onClick = onPick, contentPadding = PaddingValues(horizontal = 14.dp)) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pick")
            }
        }
        IconButton(onClick = onCancel) {
            Icon(Icons.Rounded.Close, contentDescription = "Cancel")
        }
    }
}
