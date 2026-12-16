@file:OptIn(ExperimentalMaterial3Api::class)

package app.autoclicker.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.autoclicker.data.MacroStore
import app.autoclicker.model.Macro
import app.autoclicker.model.Step
import app.autoclicker.model.StepType
import app.autoclicker.util.formatMs

private const val NEW_STEP = "new"

@Composable
fun EditorScreen(
    macro: Macro,
    onBack: () -> Unit,
    onPlay: (Macro) -> Unit,
    onPickSpot: (Macro, Step) -> Unit,
    onPinShortcut: (Macro) -> Unit,
) {
    val context = LocalContext.current
    var editingStepId by remember { mutableStateOf<String?>(null) }
    var showAddStep by remember { mutableStateOf(false) }
    var appPickFor by remember { mutableStateOf<String?>(null) }
    var delayStepId by remember { mutableStateOf<String?>(null) }
    var showDelayAll by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showRepeatCount by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    fun update(transform: (Macro) -> Macro) = MacroStore.update(macro.id, transform)
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    BackHandler(onBack = onBack)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column(Modifier.clickable { showRename = true }) {
                        Text(macro.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            macroSummary(macro),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showRename = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename")
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("Add to Home screen") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, contentDescription = null) },
                                onClick = { menu = false; onPinShortcut(macro) },
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicate") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    menu = false
                                    MacroStore.duplicate(macro.id)?.let { toast("Saved “${it.name}”") }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete") },
                                leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                                onClick = { menu = false; showDelete = true },
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onPlay(macro) },
                icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                text = { Text("Play") },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            RunSettingsCard(
                macro = macro,
                onRepeatChange = { count -> update { it.copy(repeatCount = count) } },
                onRepeatCountClick = { showRepeatCount = true },
                onDelayAll = {
                    if (macro.steps.isEmpty()) toast("Add a step first") else showDelayAll = true
                },
                onStartFromHome = { on -> update { it.copy(startFromHome = on) } },
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text("Flowchart", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    "Tap a step or delay to change it",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Flowchart(
                macro = macro,
                onStepClick = { editingStepId = it.id },
                onDelayClick = { delayStepId = it.id },
                onAddStep = { showAddStep = true },
            )
            Spacer(Modifier.height(112.dp))
        }
    }

    // ---- Sheets and dialogs ----------------------------------------------------------

    editingStepId?.let { id ->
        val step = macro.steps.firstOrNull { it.id == id }
        if (step != null) {
            StepEditorSheet(
                macro = macro,
                step = step,
                onDismiss = { editingStepId = null },
                onPickSpot = { onPickSpot(macro, it) },
                onChooseApp = { appPickFor = it.id },
            )
        }
    }

    if (showAddStep) {
        AddStepSheet(
            onDismiss = { showAddStep = false },
            onSelect = { type ->
                showAddStep = false
                if (type == StepType.OPEN_APP) {
                    appPickFor = NEW_STEP
                } else {
                    val step = Step.create(type, macro.screenWidth, macro.screenHeight)
                    update { it.copy(steps = it.steps + step) }
                    if (type.isGesture || type == StepType.WAIT) editingStepId = step.id
                }
            },
        )
    }

    appPickFor?.let { target ->
        AppPickerSheet(
            onDismiss = { appPickFor = null },
            onPicked = { app ->
                appPickFor = null
                if (target == NEW_STEP) {
                    val step = Step(
                        type = StepType.OPEN_APP,
                        packageName = app.packageName,
                        appLabel = app.label,
                        delayAfterMs = 2_000L,
                    )
                    update { it.copy(steps = it.steps + step) }
                } else {
                    update { m ->
                        m.updateStep(target) { it.copy(packageName = app.packageName, appLabel = app.label) }
                    }
                }
            },
        )
    }

    delayStepId?.let { id ->
        val index = macro.steps.indexOfFirst { it.id == id }
        if (index >= 0) {
            val last = index == macro.steps.lastIndex
            DelayDialog(
                title = "Delay after step ${index + 1}",
                message = if (last) {
                    "How long to wait after the last step, before the macro ends or starts its next run."
                } else {
                    "How long to wait after step ${index + 1} before step ${index + 2} starts."
                },
                initialMs = macro.steps[index].delayAfterMs,
                onDismiss = { delayStepId = null },
                onConfirm = { ms ->
                    update { m -> m.updateStep(id) { it.copy(delayAfterMs = ms) } }
                    delayStepId = null
                },
            )
        }
    }

    if (showDelayAll) {
        val common = macro.steps.map { it.delayAfterMs }.distinct().singleOrNull() ?: 500L
        DelayDialog(
            title = "Delay for every step",
            message = "Sets the same wait after all ${macro.steps.size} steps at once. " +
                "You can still change single steps later by tapping their delay.",
            initialMs = common,
            onDismiss = { showDelayAll = false },
            onConfirm = { ms ->
                update { it.setAllDelays(ms) }
                showDelayAll = false
                toast("Delay set to ${formatMs(ms)} for all ${macro.steps.size} steps")
            },
        )
    }

    if (showRename) {
        RenameDialog(
            initial = macro.name,
            onDismiss = { showRename = false },
            onConfirm = { name -> update { it.copy(name = name) }; showRename = false },
        )
    }

    if (showRepeatCount) {
        RepeatCountDialog(
            initial = macro.repeatCount.coerceAtLeast(1),
            onDismiss = { showRepeatCount = false },
            onConfirm = { n -> update { it.copy(repeatCount = n) }; showRepeatCount = false },
        )
    }

    if (showDelete) {
        DeleteDialog(
            name = macro.name,
            onDismiss = { showDelete = false },
            onConfirm = {
                showDelete = false
                onBack()
                MacroStore.delete(macro.id)
            },
        )
    }
}

@Composable
private fun RunSettingsCard(
    macro: Macro,
    onRepeatChange: (Int) -> Unit,
    onRepeatCountClick: () -> Unit,
    onDelayAll: () -> Unit,
    onStartFromHome: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Repeat
            SettingHeader(Icons.Rounded.Repeat, "Repeat")
            val mode = when {
                macro.repeatCount == 0 -> 2
                macro.repeatCount == 1 -> 0
                else -> 1
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Once", "Times", "Forever").forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = mode == i,
                        onClick = {
                            onRepeatChange(
                                when (i) {
                                    0 -> 1
                                    1 -> if (macro.repeatCount > 1) macro.repeatCount else 5
                                    else -> 0
                                }
                            )
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = 3),
                    ) { Text(label) }
                }
            }
            if (mode == 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Number of runs", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    FilledTonalIconButton(
                        onClick = { onRepeatChange((macro.repeatCount - 1).coerceAtLeast(2)) },
                        enabled = macro.repeatCount > 2,
                    ) { Icon(Icons.Rounded.Remove, contentDescription = "Fewer runs") }
                    TextButton(onClick = onRepeatCountClick) {
                        Text("${macro.repeatCount}×", style = MaterialTheme.typography.titleMedium)
                    }
                    FilledTonalIconButton(onClick = { onRepeatChange(macro.repeatCount + 1) }) {
                        Icon(Icons.Rounded.Add, contentDescription = "More runs")
                    }
                }
            } else if (mode == 2) {
                Text(
                    "Keeps playing until you press Stop on the floating panel.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider()

            // Delay for every step at once
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SettingHeader(Icons.Rounded.Timer, "Delay between steps")
                    Spacer(Modifier.height(2.dp))
                    Text(
                        delaySummary(macro),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 32.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = onDelayAll) { Text("Set for all") }
            }

            HorizontalDivider()

            // Where to start
            Row(
                Modifier.toggleable(
                    value = macro.startFromHome,
                    onValueChange = onStartFromHome,
                    role = Role.Switch,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    SettingHeader(Icons.Rounded.Home, "Start from Home screen")
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (macro.startFromHome) {
                            "Goes to the Home screen before each run, like when it was recorded"
                        } else {
                            "Starts in the app you were using before you pressed Play"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 32.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(checked = macro.startFromHome, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun SettingHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
    }
}

private fun delaySummary(macro: Macro): String {
    if (macro.steps.isEmpty()) return "Add steps to set their delays"
    val delays = macro.steps.map { it.delayAfterMs }
    val distinct = delays.distinct()
    return if (distinct.size == 1) {
        "${formatMs(distinct[0])} after every step"
    } else {
        "Varies: ${formatMs(delays.min())} – ${formatMs(delays.max())}"
    }
}
