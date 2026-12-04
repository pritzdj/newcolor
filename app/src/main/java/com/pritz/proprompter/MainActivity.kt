package com.pritz.proprompter

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.pritz.proprompter.prompter.CommandBus
import com.pritz.proprompter.prompter.keyToCmd
import com.pritz.proprompter.prompter.Cmd
import com.pritz.proprompter.ui.EditorScreen
import com.pritz.proprompter.ui.HomeScreen
import com.pritz.proprompter.ui.PrompterScreen
import com.pritz.proprompter.ui.StudioScreen
import com.pritz.proprompter.ui.theme.ProPrompterTheme

sealed interface Screen {
    data object Home : Screen
    data class Editor(val id: String) : Screen
    data class Studio(val id: String) : Screen
    data class Prompter(val id: String) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShare(intent)
        setContent { ProPrompterTheme { AppRoot() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Text shared from Notes, Docs, a browser… becomes a new script. */
    private fun handleShare(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND || i.type?.startsWith("text/") != true) return
        val text = i.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (text.isEmpty()) return
        val title = i.getStringExtra(Intent.EXTRA_SUBJECT) ?: text.lineSequence().first().take(40)
        val s = App.scripts.create(title, text)
        App.prefs.selectedScript = s.id
        Toast.makeText(this, "Script added", Toast.LENGTH_SHORT).show()
    }

    /** Keyboards, presentation clickers, foot pedals and BT camera remotes. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (CommandBus.active) {
            val c = keyToCmd(event.keyCode, App.prefs.volumeKeys)
            if (c != null) {
                val repeatable = c == Cmd.Faster || c == Cmd.Slower
                if (event.action == KeyEvent.ACTION_DOWN && (event.repeatCount == 0 || repeatable)) CommandBus.send(c)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
private fun AppRoot() {
    val ctx = LocalContext.current
    val p = App.prefs
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var pendingStudio by remember { mutableStateOf<String?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val id = pendingStudio
        pendingStudio = null
        if (res[Manifest.permission.CAMERA] == true && id != null) screen = Screen.Studio(id)
        else Toast.makeText(ctx, "Camera permission is needed to record", Toast.LENGTH_LONG).show()
    }

    fun openStudio(id: String) {
        val cam = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val mic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (cam && mic) screen = Screen.Studio(id)
        else {
            pendingStudio = id
            permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    // Orientation lock (only inside the recording / prompting screens).
    val activeScreen = screen
    LaunchedEffect(activeScreen, p.orientation) {
        val act = ctx.findActivity() ?: return@LaunchedEffect
        act.requestedOrientation = if (activeScreen is Screen.Studio || activeScreen is Screen.Prompter) {
            when (p.orientation) {
                1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            }
        } else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    BackHandler(enabled = screen != Screen.Home) { screen = Screen.Home }

    AnimatedContent(
        targetState = screen,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "nav",
    ) { s ->
        when (s) {
            Screen.Home -> HomeScreen(
                onEdit = { screen = Screen.Editor(it) },
                onStudio = { openStudio(it) },
                onPrompter = { screen = Screen.Prompter(it) },
            )
            is Screen.Editor -> EditorScreen(
                scriptId = s.id,
                onBack = { screen = Screen.Home },
                onStudio = { openStudio(s.id) },
                onPrompter = { screen = Screen.Prompter(s.id) },
            )
            is Screen.Studio -> StudioScreen(
                script = App.scripts.get(s.id),
                onBack = { screen = Screen.Home },
            )
            is Screen.Prompter -> PrompterScreen(
                script = App.scripts.get(s.id),
                onBack = { screen = Screen.Home },
                onEdit = { screen = Screen.Editor(s.id) },
            )
        }
    }
}
