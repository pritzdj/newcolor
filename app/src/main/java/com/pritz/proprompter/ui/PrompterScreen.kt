package com.pritz.proprompter.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pritz.proprompter.App
import com.pritz.proprompter.data.Script
import com.pritz.proprompter.data.formatClock
import com.pritz.proprompter.prompter.Cmd
import com.pritz.proprompter.prompter.CommandBus
import com.pritz.proprompter.prompter.PrompterState
import com.pritz.proprompter.prompter.PrompterView
import com.pritz.proprompter.remote.RemoteServerEffect
import com.pritz.proprompter.ui.theme.Pp
import kotlinx.coroutines.delay
import java.util.Locale

/** Full-screen prompter for beam-splitter rigs in front of a DSLR / cinema camera. */
@Composable
fun PrompterScreen(script: Script?, onBack: () -> Unit, onEdit: () -> Unit) {
    val p = App.prefs
    val ps = remember { PrompterState() }
    var showUi by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }

    ImmersiveMode()
    MaxBrightness(p.maxBrightness)
    DisposableEffect(Unit) { CommandBus.active = true; onDispose { CommandBus.active = false } }

    fun playPause() {
        when {
            countdown > 0 -> countdown = 0
            ps.playing -> ps.playing = false
            p.countdown > 0 && ps.progress < 0.002f -> countdown = p.countdown
            else -> ps.playing = true
        }
    }
    val toggle by rememberUpdatedState(::playPause)

    LaunchedEffect(Unit) {
        CommandBus.flow.collect { c -> if (c == Cmd.Toggle) toggle() else ps.handle(c) }
    }
    RemoteServerEffect(p.remote, ps) { false }
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            if (countdown == 1) { countdown = 0; ps.playing = true } else countdown -= 1
        }
    }
    LaunchedEffect(ps.playing, showSettings) {
        if (ps.playing && !showSettings) { delay(2200); showUi = false } else showUi = true
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PrompterView(
            text = script?.body ?: "No script selected.",
            state = ps,
            modifier = Modifier.fillMaxSize(),
            background = Color.Black,
            mirrorH = p.mirrorH,
            mirrorV = p.mirrorV,
            onTap = { if (ps.playing) { ps.playing = false } else if (!showUi) showUi = true else playPause() },
        )

        AnimatedVisibility(showUi, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", size = 42.dp, onClick = onBack)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(script?.title ?: "", color = Pp.Text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("−" + formatClock(ps.remainingSec.toInt()) + "  ·  " + (ps.progress * 100).toInt() + "%", color = Pp.Dim, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                RoundIcon(Icons.Rounded.Edit, "Edit", size = 42.dp, onClick = onEdit)
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Rounded.Tune, "Settings", size = 42.dp, active = showSettings) { showSettings = !showSettings }
            }
        }

        AnimatedVisibility(showUi && !showSettings, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Glass(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp), corner = 40.dp) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundIcon(Icons.Rounded.Replay, "Restart", size = 44.dp) { ps.handle(Cmd.Restart) }
                    Spacer(Modifier.width(6.dp))
                    RoundIcon(Icons.Rounded.FastRewind, "Back", size = 44.dp) { ps.handle(Cmd.Back) }
                    Spacer(Modifier.width(6.dp))
                    RoundIcon(Icons.Rounded.Remove, "Slower", size = 44.dp) { ps.handle(Cmd.Slower) }
                    Text(
                        String.format(Locale.US, "%.1f", p.speed), color = Pp.Text, fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold, modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    RoundIcon(Icons.Rounded.Add, "Faster", size = 44.dp) { ps.handle(Cmd.Faster) }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.size(58.dp).clip(CircleShape).background(Pp.Brand).clickable { playPause() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (ps.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
            }
        }

        AnimatedVisibility(
            showSettings,
            enter = slideInVertically { it / 3 } + fadeIn(),
            exit = slideOutVertically { it / 3 } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val maxH = (LocalConfiguration.current.screenHeightDp * 0.62f).dp
            Glass(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(10.dp).heightIn(max = maxH), alpha = 0.92f) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Prompter settings", color = Pp.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        RoundIcon(Icons.Rounded.Close, "Close", size = 34.dp) { showSettings = false }
                    }
                    PrompterSettingsPanel(studio = false)
                    RemotePanel()
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        if (countdown > 0) CountdownOverlay(countdown) { countdown = 0 }
    }
}
