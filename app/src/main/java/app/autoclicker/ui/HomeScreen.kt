@file:OptIn(ExperimentalMaterial3Api::class)

package app.autoclicker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.AdsClick
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.autoclicker.data.MacroStore
import app.autoclicker.model.Macro
import app.autoclicker.model.StepType
import app.autoclicker.service.AutoClickerService
import app.autoclicker.util.formatMs

val RecordRed = Color(0xFFE53935)

@Composable
fun HomeScreen(
    macros: List<Macro>,
    serviceOn: Boolean,
    status: AutoClickerService.Status,
    onOpen: (Macro) -> Unit,
    onPlay: (Macro) -> Unit,
    onRecord: () -> Unit,
    onCreateEmpty: () -> Unit,
    onCreateQuick: () -> Unit,
    onPinShortcut: (Macro) -> Unit,
    onStopActive: () -> Unit,
    onEnableService: () -> Unit,
    onAppInfo: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showNewSheet by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Macro?>(null) }
    var deleting by remember { mutableStateOf<Macro?>(null) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Auto Clicker") },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SmallFloatingActionButton(onClick = { showNewSheet = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "New macro")
                }
                ExtendedFloatingActionButton(
                    onClick = onRecord,
                    icon = { Icon(Icons.Rounded.FiberManualRecord, contentDescription = null, tint = RecordRed) },
                    text = { Text("Record") },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 170.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "service") { ServiceCard(serviceOn, onEnableService, onAppInfo) }
            if (status !is AutoClickerService.Status.Idle) {
                item(key = "active") { ActiveSessionCard(status, onStopActive) }
            }
            if (macros.isEmpty()) {
                item(key = "empty") { EmptyState() }
            } else {
                item(key = "header") {
                    Text(
                        "Saved macros",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                }
                items(macros, key = { it.id }) { macro ->
                    MacroCard(
                        macro = macro,
                        onOpen = { onOpen(macro) },
                        onPlay = { onPlay(macro) },
                        onRename = { renaming = macro },
                        onDuplicate = { MacroStore.duplicate(macro.id) },
                        onPin = { onPinShortcut(macro) },
                        onDelete = { deleting = macro },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }

    if (showNewSheet) {
        NewMacroSheet(
            onDismiss = { showNewSheet = false },
            onRecord = { showNewSheet = false; onRecord() },
            onEmpty = { showNewSheet = false; onCreateEmpty() },
            onQuick = { showNewSheet = false; onCreateQuick() },
        )
    }
    renaming?.let { m ->
        RenameDialog(
            initial = m.name,
            onDismiss = { renaming = null },
            onConfirm = { name -> MacroStore.update(m.id) { it.copy(name = name) }; renaming = null },
        )
    }
    deleting?.let { m ->
        DeleteDialog(
            name = m.name,
            onDismiss = { deleting = null },
            onConfirm = { MacroStore.delete(m.id); deleting = null },
        )
    }
}

@Composable
private fun ServiceCard(serviceOn: Boolean, onEnable: () -> Unit, onAppInfo: () -> Unit) {
    if (serviceOn) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Ready", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Accessibility service is on. Record a macro or play a saved one.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    } else {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AccessibilityNew, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text("Turn on Auto Clicker", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    "Auto Clicker needs its Accessibility service to tap, swipe and open apps. " +
                        "In Settings, open Accessibility → Auto Clicker and switch it on.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Switch greyed out? Open App info → ⋮ → Allow restricted settings, then try again.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onEnable) { Text("Open settings") }
                    TextButton(onClick = onAppInfo) { Text("App info") }
                }
            }
        }
    }
}

@Composable
private fun ActiveSessionCard(status: AutoClickerService.Status, onStop: () -> Unit) {
    val text = when (status) {
        is AutoClickerService.Status.Playing -> "Playing “${status.macroName}” · step ${status.stepIndex + 1}/${status.stepCount}"
        is AutoClickerService.Status.Recording ->
            "${if (status.paused) "Recording paused" else "Recording"} · ${status.stepCount} steps so far"
        is AutoClickerService.Status.Picking -> "Picking a spot"
        AutoClickerService.Status.Idle -> return
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onStop) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Stop")
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.TouchApp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(48.dp),
            )
        }
        Spacer(Modifier.size(16.dp))
        Text("No macros yet", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.size(8.dp))
        Text(
            "Press Record and use your phone as usual. Every tap, double tap, hold, swipe, drag and pinch is saved " +
                "exactly, with its real path and timing, and every app you open becomes a step. " +
                "Then change steps and delays in the flowchart and play it as often as you like.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MacroCard(
    macro: Macro,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    ElevatedCard(onClick = onOpen, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(macro.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        macroSummary(macro),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = { menu = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                            onClick = { menu = false; onDuplicate() },
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Home screen") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, contentDescription = null) },
                            onClick = { menu = false; onPin() },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
            Spacer(Modifier.size(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepStrip(macro, Modifier.weight(1f))
                FilledTonalButton(onClick = onPlay, contentPadding = PaddingValues(start = 12.dp, end = 16.dp)) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play")
                }
            }
        }
    }
}

/** A mini preview of the first steps: icon › icon › icon … */
@Composable
private fun StepStrip(macro: Macro, modifier: Modifier = Modifier) {
    val shown = macro.steps.take(5)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (shown.isEmpty()) {
            Text("No steps yet", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        shown.forEachIndexed { i, step ->
            if (i > 0) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(14.dp),
                )
            }
            if (step.type == StepType.OPEN_APP && step.packageName != null) {
                AppIcon(step.packageName, 26.dp)
            } else {
                StepTypeBadge(step.type, 26.dp)
            }
        }
        if (macro.steps.size > shown.size) {
            Spacer(Modifier.width(6.dp))
            Text(
                "+${macro.steps.size - shown.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

fun macroSummary(macro: Macro): String {
    val steps = if (macro.steps.size == 1) "1 step" else "${macro.steps.size} steps"
    val runs = when {
        macro.repeatsForever -> "repeats forever"
        macro.repeatCount == 1 -> "runs once"
        else -> "${macro.repeatCount} runs"
    }
    return "$steps · $runs · about ${formatMs(macro.estimatedRunMs)} per run"
}

@Composable
private fun NewMacroSheet(onDismiss: () -> Unit, onRecord: () -> Unit, onEmpty: () -> Unit, onQuick: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            "New macro",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        Column(Modifier.padding(bottom = 24.dp)) {
            NewOption(
                Icons.Rounded.FiberManualRecord, RecordRed, "Record actions",
                "Saves every tap, hold, swipe, drag, pinch and app you open, exactly as you do it",
                onRecord,
            )
            NewOption(
                Icons.Rounded.AccountTree, MaterialTheme.colorScheme.primary, "Build step by step",
                "Start empty and add clicks, swipes, drags, apps and waits yourself",
                onEmpty,
            )
            NewOption(
                Icons.Rounded.AdsClick, MaterialTheme.colorScheme.tertiary, "Quick repeat clicker",
                "One spot, clicked every 100 ms in the app you're using until you stop it",
                onQuick,
            )
        }
    }
}

@Composable
private fun NewOption(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, text: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(text) },
        leadingContent = { Icon(icon, contentDescription = null, tint = tint) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp),
    )
}
