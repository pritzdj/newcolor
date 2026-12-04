package com.pritz.proprompter.prompter

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.core.content.ContextCompat
import com.pritz.proprompter.App
import com.pritz.proprompter.ui.theme.Pp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.min

private val NOTE = Regex("""\[[^\]]*\]""")

fun buildScript(text: String, note: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    NOTE.findAll(text).forEach { m ->
        addStyle(
            SpanStyle(color = note, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Normal, fontSize = 0.6.em),
            m.range.first, m.range.last + 1,
        )
    }
}

/**
 * The scrolling teleprompter surface. Speed is in "reading units" scaled by font size so
 * changing the font doesn't change your reading pace.
 */
@Composable
fun PrompterView(
    text: String,
    state: PrompterState,
    modifier: Modifier = Modifier,
    background: Color = Color.Black,
    mirrorH: Boolean = false,
    mirrorV: Boolean = false,
    onTap: () -> Unit = { state.playing = !state.playing },
) {
    val p = App.prefs
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val scroll = rememberScrollState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val words = remember(text) { tokenize(text) }
    var voiceIndex by remember(text) { mutableIntStateOf(0) }
    var voiceTarget by remember(text) { mutableStateOf<Float?>(null) }

    val textColor = Pp.TextColors.getOrElse(p.textColor) { Pp.TextColors[0] }.second
    val annotated = remember(text) { buildScript(text, Pp.Accent) }

    val pxPerSec = p.speed * 6f * density.density * (p.fontSize / 40f)
    val speedNow by rememberUpdatedState(pxPerSec)
    val voiceNow by rememberUpdatedState(p.voiceFollow)

    // ---- Voice follow ----
    val micOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val voiceOn = p.voiceFollow && state.playing && micOk
    DisposableEffect(voiceOn, words) {
        val vf = if (voiceOn) VoiceFollower(ctx) { heard ->
            val idx = matchWords(words, voiceIndex, heard)
            val l = layout
            if (idx >= 0 && l != null) {
                voiceIndex = idx
                val off = words[idx].start.coerceIn(0, (l.layoutInput.text.length - 1).coerceAtLeast(0))
                val line = l.getLineForOffset(off)
                voiceTarget = l.getLineTop(line)
            }
        }.also { it.start() } else null
        onDispose { vf?.stop() }
    }

    // ---- Jumps (back / forward / restart) ----
    LaunchedEffect(scroll) {
        state.jumps.collect { j ->
            val lineH = with(density) { (p.fontSize * p.lineSpacing).sp.toPx() }
            val target = when (j) {
                Cmd.Back -> scroll.value - lineH * 3
                Cmd.Forward -> scroll.value + lineH * 3
                else -> 0f
            }
            if (j == Cmd.Restart) { voiceIndex = 0; voiceTarget = null }
            scroll.animateScrollTo(target.toInt().coerceIn(0, scroll.maxValue))
        }
    }

    // ---- Frame-accurate scroll engine ----
    LaunchedEffect(scroll) {
        var pos = scroll.value.toFloat()
        var last = 0L
        while (isActive) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            val max = scroll.maxValue.toFloat()
            if (scroll.isScrollInProgress) { pos = scroll.value.toFloat(); continue }
            if (abs(scroll.value - pos) > 2f) pos = scroll.value.toFloat()

            val vt = voiceTarget
            if (state.playing) {
                pos += if (voiceNow && vt != null) (vt - pos) * min(1f, dt * 2.5f) else if (voiceNow) 0f else speedNow * dt
            }
            pos = pos.coerceIn(0f, max)
            if (state.playing && !voiceNow && max > 0f && pos >= max) state.playing = false

            state.progress = if (max > 0f) pos / max else 0f
            state.remainingSec = if (speedNow > 0f) (max - pos) / speedNow else 0f

            if (pos.toInt() != scroll.value) {
                try { scroll.scrollTo(pos.toInt()) } catch (e: CancellationException) { if (!isActive) throw e }
            }
        }
    }

    BoxWithConstraints(
        modifier
            .background(background)
            .clipToBounds()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) },
    ) {
        val h = constraints.maxHeight.toFloat()
        val w = constraints.maxWidth.toFloat()
        val guideDp = with(density) { (h * p.guidePos).toDp() }
        val bottomDp = with(density) { (h * (1f - p.guidePos)).toDp() }
        val marginDp = with(density) { (w * p.margin).toDp() }
        val lineHsp = p.fontSize * p.lineSpacing
        val lineHdp = with(density) { lineHsp.sp.toDp() }

        Box(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = if (mirrorH) -1f else 1f
                scaleY = if (mirrorV) -1f else 1f
            },
        ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = marginDp + 12.dp),
            ) {
                Spacer(Modifier.height(guideDp))
                BasicText(
                    text = annotated,
                    modifier = Modifier.fillMaxWidth(),
                    style = TextStyle(
                        color = textColor,
                        fontSize = p.fontSize.sp,
                        lineHeight = lineHsp.sp,
                        fontWeight = if (p.bold) FontWeight.Bold else FontWeight.Normal,
                        textAlign = if (p.align == 1) TextAlign.Center else TextAlign.Start,
                        letterSpacing = 0.01.em,
                    ),
                    onTextLayout = { layout = it },
                )
                Spacer(Modifier.height(bottomDp))
            }

            // Fade lines already read
            Box(
                Modifier.fillMaxWidth().height(guideDp).background(
                    Brush.verticalGradient(listOf(background.copy(alpha = 0.9f), background.copy(alpha = 0.25f))),
                ),
            )

            // Reading guide (eye-line)
            if (p.showGuide) {
                Box(
                    Modifier
                        .offset(y = guideDp - 2.dp)
                        .fillMaxWidth()
                        .height(lineHdp + 4.dp)
                        .background(Color.White.copy(alpha = 0.05f)),
                ) {
                    Box(Modifier.align(Alignment.CenterStart).width(6.dp).fillMaxHeight(0.7f).background(Pp.Accent))
                    Box(Modifier.align(Alignment.CenterEnd).width(6.dp).fillMaxHeight(0.7f).background(Pp.Accent))
                }
            }
        }
    }
}
