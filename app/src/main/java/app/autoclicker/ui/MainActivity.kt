package app.autoclicker.ui

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.autoclicker.R
import app.autoclicker.data.MacroStore
import app.autoclicker.model.Macro
import app.autoclicker.model.Step
import app.autoclicker.model.StepType
import app.autoclicker.model.drawsPath
import app.autoclicker.service.AutoClickerService
import app.autoclicker.ui.theme.AutoClickerTheme
import app.autoclicker.util.screenSize

interface AppActions {
    fun record()
    fun play(macro: Macro)
    fun pickSpot(macro: Macro, step: Step)
    fun stopCurrent()
    fun openAccessibilitySettings()
    fun openAppInfo()
    fun pinShortcut(macro: Macro)
}

class MainActivity : ComponentActivity(), AppActions {

    companion object {
        const val EXTRA_MACRO_ID = "app.autoclicker.MACRO_ID"
        private const val KEY_OPEN = "open_macro"
    }

    private val openMacroId = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        openMacroId.value = savedInstanceState?.getString(KEY_OPEN) ?: intent.getStringExtra(EXTRA_MACRO_ID)
        setContent {
            AutoClickerTheme {
                AppRoot(
                    openMacroId = openMacroId.value,
                    onOpenMacro = { openMacroId.value = it },
                    actions = this,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_MACRO_ID)?.let { openMacroId.value = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_OPEN, openMacroId.value)
    }

    private fun service(): AutoClickerService? {
        val s = AutoClickerService.instance.value
        if (s != null && s.isBusy) {
            toast("Auto Clicker is busy. Stop the current run first.")
            return null
        }
        return s
    }

    override fun record() {
        service()?.startRecording()
    }

    override fun play(macro: Macro) {
        if (macro.steps.isEmpty()) {
            toast("Add at least one step first")
            return
        }
        val s = service() ?: return
        // With "start from Home" off, step aside so the app used before Auto Clicker shows.
        if (!macro.startFromHome) moveTaskToBack(true)
        s.play(macro)
    }

    override fun pickSpot(macro: Macro, step: Step) {
        val s = service() ?: return
        if (s.pickSpot(macro.id, step.id, swipe = step.type.drawsPath)) {
            moveTaskToBack(true)
        }
    }

    override fun stopCurrent() {
        AutoClickerService.instance.value?.stopCurrent()
    }

    override fun openAccessibilitySettings() {
        val component = ComponentName(this, AutoClickerService::class.java).flattenToString()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            // Asks Settings to highlight this app's entry where supported.
            putExtra(":settings:fragment_args_key", component)
            putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", component) })
        }
        runCatching { startActivity(intent) }.onFailure { toast("Open Settings → Accessibility") }
    }

    override fun openAppInfo() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        runCatching { startActivity(intent) }
    }

    override fun pinShortcut(macro: Macro) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            toast("Your Home screen app doesn't support shortcuts")
            return
        }
        val launch = Intent(this, RunShortcutActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(EXTRA_MACRO_ID, macro.id)
        val info = ShortcutInfoCompat.Builder(this, "macro-${macro.id}")
            .setShortLabel(macro.name.take(25))
            .setLongLabel("Play ${macro.name}".take(45))
            .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_shortcut_play))
            .setIntent(launch)
            .build()
        ShortcutManagerCompat.requestPinShortcut(this, info, null)
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}

@Composable
private fun AppRoot(openMacroId: String?, onOpenMacro: (String?) -> Unit, actions: AppActions) {
    val macros by MacroStore.macros.collectAsStateWithLifecycle()
    val service by AutoClickerService.instance.collectAsStateWithLifecycle()
    val status by AutoClickerService.status.collectAsStateWithLifecycle()
    val serviceOn = service != null
    var askEnable by remember { mutableStateOf(false) }

    fun needsService(block: () -> Unit) {
        if (serviceOn) block() else askEnable = true
    }

    val openMacro = macros.firstOrNull { it.id == openMacroId }
    LaunchedEffect(openMacroId, openMacro == null) {
        if (openMacroId != null && openMacro == null) onOpenMacro(null)
    }

    AnimatedContent(
        targetState = openMacro?.id,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(tween(250)) { it / 5 } + fadeIn(tween(250))) togetherWith fadeOut(tween(150))
            } else {
                fadeIn(tween(250)) togetherWith fadeOut(tween(150))
            }
        },
        label = "screen",
    ) { id ->
        val macro = macros.firstOrNull { it.id == id }
        if (macro == null) {
            HomeScreen(
                macros = macros,
                serviceOn = serviceOn,
                status = status,
                onOpen = { onOpenMacro(it.id) },
                onPlay = { m -> needsService { actions.play(m) } },
                onRecord = { needsService { actions.record() } },
                onCreateEmpty = {
                    val size = actionsContextScreen(actions)
                    val m = Macro(name = MacroStore.nextName(), screenWidth = size.first, screenHeight = size.second)
                    MacroStore.add(m)
                    onOpenMacro(m.id)
                },
                onCreateQuick = {
                    val (w, h) = actionsContextScreen(actions)
                    val tap = Step.create(StepType.TAP, w, h).copy(delayAfterMs = 100L)
                    val m = Macro(
                        name = MacroStore.nextName("Quick clicker"),
                        steps = listOf(tap),
                        repeatCount = 0,
                        startFromHome = false,
                        screenWidth = w,
                        screenHeight = h,
                    )
                    MacroStore.add(m)
                    onOpenMacro(m.id)
                },
                onPinShortcut = actions::pinShortcut,
                onStopActive = actions::stopCurrent,
                onEnableService = actions::openAccessibilitySettings,
                onAppInfo = actions::openAppInfo,
            )
        } else {
            EditorScreen(
                macro = macro,
                onBack = { onOpenMacro(null) },
                onPlay = { m -> needsService { actions.play(m) } },
                onPickSpot = { m, step -> needsService { actions.pickSpot(m, step) } },
                onPinShortcut = actions::pinShortcut,
            )
        }
    }

    if (askEnable) {
        EnableServiceDialog(
            onDismiss = { askEnable = false },
            onOpenSettings = { askEnable = false; actions.openAccessibilitySettings() },
            onOpenAppInfo = { askEnable = false; actions.openAppInfo() },
        )
    }
}

private fun actionsContextScreen(actions: AppActions): Pair<Int, Int> {
    val activity = actions as ComponentActivity
    val size = activity.screenSize()
    return size.x to size.y
}
