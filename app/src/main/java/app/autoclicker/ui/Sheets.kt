@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.autoclicker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.autoclicker.data.MacroStore
import app.autoclicker.model.Macro
import app.autoclicker.model.Step
import app.autoclicker.model.Gestures
import app.autoclicker.model.StepType
import app.autoclicker.model.drawsPath
import app.autoclicker.model.edited
import app.autoclicker.util.AppInfo
import app.autoclicker.util.Apps
import app.autoclicker.util.formatMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lets the user choose what kind of step to add. */
@Composable
fun AddStepSheet(onDismiss: () -> Unit, onSelect: (StepType) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            "Add a step",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            StepType.entries.forEach { type ->
                ListItem(
                    headlineContent = { Text(type.label) },
                    supportingContent = { Text(type.hint) },
                    leadingContent = { StepTypeBadge(type, 40.dp) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onSelect(type) }.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

/** Searchable list of installed apps. */
@Composable
fun AppPickerSheet(onDismiss: () -> Unit, onPicked: (AppInfo) -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<AppInfo>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { Apps.launchable(context) }
    }
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.9f)) {
            Text(
                "Choose an app",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            )
            val list = apps
            if (list == null) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                val filtered = list.filter {
                    query.isBlank() || it.label.contains(query, ignoreCase = true) ||
                        it.packageName.contains(query, ignoreCase = true)
                }
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(filtered, key = { it.packageName }) { app ->
                        ListItem(
                            headlineContent = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(app.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingContent = { AppIcon(app.packageName, 40.dp) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.clickable { onPicked(app) }.padding(horizontal = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Edit one step: its spot or app, timing, and the delay after it. */
@Composable
fun StepEditorSheet(
    macro: Macro,
    step: Step,
    onDismiss: () -> Unit,
    onPickSpot: (Step) -> Unit,
    onChooseApp: (Step) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val index = macro.steps.indexOfFirst { it.id == step.id }

    var x by remember(step) { mutableStateOf(step.x.toString()) }
    var y by remember(step) { mutableStateOf(step.y.toString()) }
    var x2 by remember(step) { mutableStateOf(step.x2.toString()) }
    var y2 by remember(step) { mutableStateOf(step.y2.toString()) }
    var duration by remember(step) { mutableStateOf(step.durationMs.toString()) }
    var delay by remember(step) { mutableStateOf(step.delayAfterMs.toString()) }

    fun edited(): Step = step.edited(
        x = x.toIntOrNull() ?: step.x,
        y = y.toIntOrNull() ?: step.y,
        x2 = x2.toIntOrNull() ?: step.x2,
        y2 = y2.toIntOrNull() ?: step.y2,
        durationMs = (duration.toLongOrNull() ?: step.durationMs).coerceIn(1L, 59_000L),
    ).copy(delayAfterMs = (delay.toLongOrNull() ?: step.delayAfterMs).coerceIn(0L, 3_600_000L))

    fun save() = MacroStore.update(macro.id) { m -> m.updateStep(step.id) { edited() } }

    fun close(then: () -> Unit = {}) {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (step.type == StepType.OPEN_APP && step.packageName != null) {
                    AppIcon(step.packageName, 48.dp)
                } else {
                    StepTypeBadge(step.type, 48.dp)
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        "Step ${index + 1} of ${macro.steps.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(step.title, style = MaterialTheme.typography.titleLarge)
                }
            }

            when (step.type) {
                StepType.TAP, StepType.DOUBLE_TAP, StepType.LONG_PRESS,
                StepType.SWIPE, StepType.DRAG, StepType.GESTURE -> {
                    val path = step.type.drawsPath
                    val fingers = Gestures.maxFingersDown(Gestures.strokesFor(step))
                    Button(
                        onClick = { save(); close { onPickSpot(step) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(if (path) Icons.Rounded.Gesture else Icons.Rounded.MyLocation, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (path) "Do the gesture on screen" else "Pick the spot on screen")
                    }
                    if (step.isExact) {
                        Text(
                            "Recorded exactly: " +
                                (if (fingers == 1) "1 finger" else "$fingers fingers") +
                                ", ${step.strokes.sumOf { it.points.size }} points. It plays back with the same " +
                                "path, speed and timing. Changing the numbers below moves, turns or stretches it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField(if (path) "Start X" else "X", x, { x = it }, Modifier.weight(1f))
                        NumberField(if (path) "Start Y" else "Y", y, { y = it }, Modifier.weight(1f))
                    }
                    if (path && fingers == 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            NumberField("End X", x2, { x2 = it }, Modifier.weight(1f))
                            NumberField("End Y", y2, { y2 = it }, Modifier.weight(1f))
                        }
                    }
                    NumberField(
                        when (step.type) {
                            StepType.TAP -> "Touch time"
                            StepType.LONG_PRESS -> "Hold time"
                            StepType.SWIPE -> "Swipe time"
                            else -> "Total time"
                        },
                        duration, { duration = it }, Modifier.fillMaxWidth(), suffix = "ms",
                    )
                    Text(
                        "Spots are in screen pixels. This screen is ${macro.screenWidth} × ${macro.screenHeight}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StepType.OPEN_APP -> {
                    OutlinedButton(onClick = { close { onChooseApp(step) } }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (step.packageName == null) "Choose app" else "Change app")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Fresh start", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Close what the app had open and start from its main screen, so taps always land on the same screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = step.freshStart,
                            onCheckedChange = { on ->
                                MacroStore.update(macro.id) { m -> m.updateStep(step.id) { it.copy(freshStart = on) } }
                            },
                        )
                    }
                }
                StepType.WAIT -> {
                    NumberField("Wait time", duration, { duration = it }, Modifier.fillMaxWidth(), suffix = "ms")
                }
                StepType.HOME, StepType.BACK -> {
                    Text(step.type.hint + ".", style = MaterialTheme.typography.bodyMedium)
                }
            }

            HorizontalDivider()
            Text("Delay after this step", style = MaterialTheme.typography.titleSmall)
            NumberField("Delay", delay, { delay = it }, Modifier.fillMaxWidth(), suffix = "ms")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(100L, 250L, 500L, 1_000L, 2_000L, 5_000L).forEach { preset ->
                    FilterChip(
                        selected = delay.toLongOrNull() == preset,
                        onClick = { delay = preset.toString() },
                        label = { Text(formatMs(preset)) },
                    )
                }
            }

            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = index > 0, onClick = {
                    save(); MacroStore.update(macro.id) { it.moveStep(step.id, -1) }
                }) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Up")
                }
                TextButton(enabled = index < macro.steps.lastIndex, onClick = {
                    save(); MacroStore.update(macro.id) { it.moveStep(step.id, 1) }
                }) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Down")
                }
                TextButton(onClick = { save(); MacroStore.update(macro.id) { it.duplicateStep(step.id) }; close() }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy")
                }
                TextButton(onClick = { close { MacroStore.update(macro.id) { it.removeStep(step.id) } } }) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
            FilledTonalButton(onClick = { save(); close() }, modifier = Modifier.fillMaxWidth()) {
                Text("Save")
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    suffix: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { new -> onChange(new.filter { it.isDigit() }.take(7)) },
        label = { Text(label) },
        suffix = suffix?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}
