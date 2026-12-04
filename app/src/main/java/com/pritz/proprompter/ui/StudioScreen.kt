package com.pritz.proprompter.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pritz.proprompter.App
import com.pritz.proprompter.camera.StudioCamera
import com.pritz.proprompter.camera.formatBytes
import com.pritz.proprompter.camera.formatDuration
import com.pritz.proprompter.camera.qualityLabel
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
import kotlin.math.min
import kotlin.math.sqrt

@SuppressLint("ClickableViewAccessibility")
@Composable
fun StudioScreen(script: Script?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val p = App.prefs
    val cam = remember { StudioCamera(ctx) }
    val ps = remember { PrompterState() }
    var showPro by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableIntStateOf(0) }
    var focusPt by remember { mutableStateOf<Offset?>(null) }
    val portrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE

    val previewView = remember {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }

    ImmersiveMode()
    DisposableEffect(Unit) {
        cam.bind(owner, previewView)
        CommandBus.active = true
        onDispose { cam.release(); CommandBus.active = false }
    }
    LaunchedEffect(portrait) {
        delay(150)
        previewView.display?.rotation?.let { cam.setRotation(it) }
    }

    // Gestures on the live preview: pinch to zoom, tap to focus.
    DisposableEffect(previewView) {
        val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean { cam.setZoomRatio(cam.zoom * d.scaleFactor); return true }
        })
        previewView.setOnTouchListener { v, e ->
            scaler.onTouchEvent(e)
            if (e.actionMasked == MotionEvent.ACTION_UP && !scaler.isInProgress && e.eventTime - e.downTime < 250) {
                cam.focusAt(previewView, e.x, e.y); focusPt = Offset(e.x, e.y); v.performClick()
            }
            true
        }
        onDispose { previewView.setOnTouchListener(null) }
    }

    fun beginRecording() {
        if (cam.startRecording() && p.autoScroll) ps.playing = true
    }
    fun recordPressed() {
        when {
            countdown > 0 -> countdown = 0
            cam.recording -> { cam.stopRecording(); ps.playing = false }
            p.countdown > 0 -> countdown = p.countdown
            else -> beginRecording()
        }
    }
    val recordAction by rememberUpdatedState(::recordPressed)

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            if (countdown == 1) { countdown = 0; beginRecording() } else countdown -= 1
        }
    }
    LaunchedEffect(Unit) {
        CommandBus.flow.collect { c -> if (!ps.handle(c) && c == Cmd.Record) recordAction() }
    }
    RemoteServerEffect(p.remote, ps) { cam.recording }

    LaunchedEffect(cam.message) { if (cam.message != null) { delay(3200); cam.message = null } }
    LaunchedEffect(focusPt) { if (focusPt != null) { delay(1200); focusPt = null } }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        GuidesOverlay(portrait, p.quality == "SD")
        focusPt?.let { FocusRing(it) }

        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            TopBar(cam, onBack = { if (cam.recording) cam.stopRecording(); onBack() }, onPro = { showPro = !showPro }, proOpen = showPro)

            // Prompter overlay sits right under the lens for natural eye contact.
            if (script != null && p.overlayHeight > 0.01f) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    PrompterView(
                        text = script.body,
                        state = ps,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(p.overlayWidth)
                            .fillMaxHeight(p.overlayHeight)
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(18.dp)),
                        background = Color.Black.copy(alpha = p.overlayOpacity),
                    )
                }
            } else Spacer(Modifier.weight(1f))

            ScriptProgress(ps)
            BottomBar(cam, ps, onRecord = { recordPressed() }, onPro = { showPro = !showPro })
        }

        AnimatedVisibility(
            visible = showPro,
            modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 108.dp),
            enter = slideInVertically { it / 3 } + fadeIn(),
            exit = slideOutVertically { it / 3 } + fadeOut(),
        ) {
            ProPanel(cam, tab, onTab = { tab = it }, onClose = { showPro = false })
        }

        if (countdown > 0) CountdownOverlay(countdown) { countdown = 0 }

        cam.message?.let { msg ->
            Glass(Modifier.align(Alignment.Center).padding(24.dp), corner = 16.dp) {
                Text(msg, color = Pp.Text, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp), fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun TopBar(cam: StudioCamera, onBack: () -> Unit, onPro: () -> Unit, proOpen: Boolean) {
    val p = App.prefs
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", size = 40.dp, onClick = onBack)
        Spacer(Modifier.width(10.dp))
        Glass(corner = 50.dp) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                if (cam.recording) {
                    val blink by rememberInfiniteTransition(label = "rec").animateFloat(
                        1f, 0.2f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "blink",
                    )
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Pp.Rec.copy(alpha = if (cam.paused) 0.4f else blink)))
                    Spacer(Modifier.width(8.dp))
                    Text(formatDuration(cam.durationNs), color = Pp.Text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(formatBytes(cam.bytes), color = Pp.Dim, fontSize = 11.sp)
                } else {
                    Text("STBY", color = Pp.Dim, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.width(8.dp))
                    Text("${qualityLabel(p.quality)} · ${p.fps}p", color = Pp.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        if (p.audio) AudioMeter(cam.audioLevel, cam.recording)
        Spacer(Modifier.weight(1f))
        if (cam.cam?.external == true) {
            Icon(Icons.Rounded.Usb, "External camera", tint = Pp.Cyan, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        }
        if (cam.caps.hasFlash) {
            RoundIcon(if (cam.torch) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, "Torch", size = 40.dp, active = cam.torch) { cam.toggleTorch() }
            Spacer(Modifier.width(8.dp))
        }
        RoundIcon(Icons.Rounded.Tune, "Pro controls", size = 40.dp, active = proOpen, onClick = onPro)
    }
}

@Composable
private fun AudioMeter(level: Float, live: Boolean) {
    val lv = if (live) sqrt(level.coerceIn(0f, 1f)) else 0f
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(18.dp)) {
        for (i in 0 until 10) {
            val on = lv * 10 > i
            val c = when { i >= 8 -> Pp.Rec; i >= 6 -> Color(0xFFFFC53D); else -> Pp.Ok }
            Box(Modifier.width(3.dp).fillMaxHeight(0.35f + i * 0.065f).clip(RoundedCornerShape(2.dp)).background(if (on) c else Color(0x33FFFFFF)))
        }
    }
}

@Composable
private fun ScriptProgress(ps: PrompterState) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth(ps.progress.coerceIn(0f, 1f)).fillMaxHeight().background(Pp.Brand))
        }
        Spacer(Modifier.width(10.dp))
        Text("−" + formatClock(ps.remainingSec.toInt()), color = Pp.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun BottomBar(cam: StudioCamera, ps: PrompterState, onRecord: () -> Unit, onPro: () -> Unit) {
    val p = App.prefs
    val ctx = LocalContext.current
    Box(Modifier.fillMaxWidth().height(100.dp).padding(horizontal = 16.dp)) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(if (ps.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Scroll", size = 46.dp, active = ps.playing) {
                ps.playing = !ps.playing
            }
            Spacer(Modifier.width(8.dp))
            Glass(corner = 50.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Remove, "Slower", tint = Pp.Text, modifier = Modifier.clip(CircleShape).clickable { ps.handle(Cmd.Slower) }.padding(10.dp).size(18.dp))
                    Text(String.format(Locale.US, "%.1f", p.speed), color = Pp.Text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Rounded.Add, "Faster", tint = Pp.Text, modifier = Modifier.clip(CircleShape).clickable { ps.handle(Cmd.Faster) }.padding(10.dp).size(18.dp))
                }
            }
        }

        RecordButton(cam.recording, Modifier.align(Alignment.Center), onRecord)

        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            if (cam.recording) {
                RoundIcon(if (cam.paused) Icons.Rounded.FiberManualRecord else Icons.Rounded.Pause, "Pause recording", size = 46.dp, tint = Pp.Rec) {
                    if (cam.paused) cam.resumeRecording() else cam.pauseRecording()
                }
            } else {
                val uri = cam.lastUri
                if (uri != null) {
                    RoundIcon(Icons.Rounded.VideoLibrary, "Last take", size = 46.dp) {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                RoundIcon(Icons.Rounded.Cameraswitch, "Switch camera", size = 46.dp, enabled = cam.cameras.size > 1) { cam.cycleCamera() }
            }
        }
    }
}

@Composable
private fun RecordButton(recording: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val inner by animateDpAsState(if (recording) 26.dp else 58.dp, label = "rec-size")
    val corner by animateDpAsState(if (recording) 7.dp else 29.dp, label = "rec-corner")
    Box(
        modifier.size(76.dp).clip(CircleShape).border(4.dp, Color.White, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(inner).clip(RoundedCornerShape(corner)).background(Pp.Rec))
    }
}

@Composable
private fun ProPanel(cam: StudioCamera, tab: Int, onTab: (Int) -> Unit, onClose: () -> Unit) {
    val tabs = listOf("Exposure", "Focus", "Colour", "Video", "Prompter", "Guides", "Remote")
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
    Glass(Modifier.fillMaxWidth().padding(horizontal = 10.dp).heightIn(max = maxH), corner = 24.dp, alpha = 0.86f) {
        Column(Modifier.padding(top = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    tabs.forEachIndexed { i, t ->
                        val sel = i == tab
                        Column(
                            Modifier.clip(RoundedCornerShape(10.dp)).clickable { onTab(i) }.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(t, color = if (sel) Pp.Text else Pp.Dim, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp)
                            Spacer(Modifier.height(4.dp))
                            Box(Modifier.width(18.dp).height(3.dp).clip(RoundedCornerShape(3.dp)).background(if (sel) Pp.Brand else androidx.compose.ui.graphics.SolidColor(Color.Transparent)))
                        }
                    }
                }
                RoundIcon(Icons.Rounded.Close, "Close", size = 34.dp, onClick = onClose)
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 18.dp)) {
                when (tab) {
                    0 -> ExposureTab(cam)
                    1 -> FocusTab(cam)
                    2 -> ColorTab(cam)
                    3 -> VideoTab(cam)
                    4 -> PrompterSettingsPanel(studio = true)
                    5 -> GuidesTab()
                    else -> RemotePanel()
                }
            }
        }
    }
}

@Composable
private fun GuidesOverlay(portrait: Boolean, sd: Boolean) {
    val p = App.prefs
    if (!p.grid && p.frameGuide == 0 && !p.centerMark) return
    Canvas(Modifier.fillMaxSize()) {
        val ar = if (sd) 4f / 3f else 16f / 9f
        val videoAr = if (portrait) 1f / ar else ar
        var w = size.width
        var h = w / videoAr
        if (h > size.height) { h = size.height; w = h * videoAr }
        val left = (size.width - w) / 2f
        val top = (size.height - h) / 2f
        val line = Color.White.copy(alpha = 0.32f)
        val sw = 1.dp.toPx()

        if (p.grid) {
            for (i in 1..2) {
                drawLine(line, Offset(left + w * i / 3f, top), Offset(left + w * i / 3f, top + h), sw)
                drawLine(line, Offset(left, top + h * i / 3f), Offset(left + w, top + h * i / 3f), sw)
            }
        }
        if (p.centerMark) {
            val cx = left + w / 2; val cy = top + h / 2; val l = 14.dp.toPx()
            drawLine(Color.White.copy(alpha = 0.7f), Offset(cx - l, cy), Offset(cx + l, cy), sw * 1.5f)
            drawLine(Color.White.copy(alpha = 0.7f), Offset(cx, cy - l), Offset(cx, cy + l), sw * 1.5f)
        }
        val fa = FRAME_GUIDES.getOrNull(p.frameGuide)?.second ?: 0f
        if (fa > 0f) {
            var fw = w; var fh = fw / fa
            if (fh > h) { fh = h; fw = fh * fa }
            val fl = left + (w - fw) / 2f; val ft = top + (h - fh) / 2f
            val shade = Color.Black.copy(alpha = 0.45f)
            drawRect(shade, Offset(left, top), Size(w, ft - top))
            drawRect(shade, Offset(left, ft + fh), Size(w, top + h - ft - fh))
            drawRect(shade, Offset(left, ft), Size(fl - left, fh))
            drawRect(shade, Offset(fl + fw, ft), Size(left + w - fl - fw, fh))
            drawRect(Pp.Accent, Offset(fl, ft), Size(fw, fh), style = Stroke(sw * 1.5f))
        }
    }
}

@Composable
private fun FocusRing(pt: Offset) {
    val density = LocalDensity.current
    val scale by animateFloatAsState(1f, animationSpec = tween(250), label = "focus")
    val r = with(density) { 34.dp.toPx() } * min(scale, 1f)
    Canvas(Modifier.fillMaxSize()) {
        drawCircle(Color.White, radius = r, center = pt, style = Stroke(2.dp.toPx()))
        drawCircle(Pp.Accent, radius = 3.dp.toPx(), center = pt)
    }
}

@Composable
fun CountdownOverlay(n: Int, onCancel: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        val anim = remember(n) { Animatable(1.6f) }
        LaunchedEffect(n) { anim.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
        Text(
            "$n", fontSize = (150 * anim.value).sp, fontWeight = FontWeight.Black,
            style = androidx.compose.ui.text.TextStyle(brush = Pp.Brand),
        )
        Text("Tap to cancel", color = Pp.Dim, fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp))
    }
}
