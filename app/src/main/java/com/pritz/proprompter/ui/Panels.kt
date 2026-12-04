package com.pritz.proprompter.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.pritz.proprompter.App
import com.pritz.proprompter.camera.ISO_STOPS
import com.pritz.proprompter.camera.SHUTTER_DENOMS
import com.pritz.proprompter.camera.StudioCamera
import com.pritz.proprompter.camera.WB_MODES
import com.pritz.proprompter.camera.qualityLabel
import com.pritz.proprompter.camera.shutterLabel
import com.pritz.proprompter.remote.RemoteServer
import com.pritz.proprompter.ui.theme.Pp
import java.util.Locale
import kotlin.math.roundToInt

val FRAME_GUIDES = listOf("Off" to 0f, "16:9" to 16f / 9f, "9:16" to 9f / 16f, "1:1" to 1f, "4:5" to 0.8f, "4:3" to 4f / 3f, "2.39:1" to 2.39f)

private fun f1(v: Float) = String.format(Locale.US, "%.1f", v)

// ===================================================================== Prompter

@Composable
fun PrompterSettingsPanel(studio: Boolean) {
    val p = App.prefs
    val ctx = LocalContext.current
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) p.voiceFollow = true
    }

    SectionLabel("Scroll")
    ProSlider("Speed", p.speed, 0.5f..20f, f1(p.speed)) { p.speed = (it * 2).roundToInt() / 2f }
    ToggleRow(
        "Voice follow", p.voiceFollow,
        sub = "Scrolls as you speak instead of at a fixed speed. Some phones can't listen while the camera records audio.",
    ) { on ->
        if (!on) p.voiceFollow = false
        else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) p.voiceFollow = true
        else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
    SectionLabel("Countdown")
    ChipRow(listOf(0, 3, 5, 10), p.countdown, { if (it == 0) "Off" else "${it}s" }) { p.countdown = it }
    if (studio) ToggleRow("Auto-scroll when recording starts", p.autoScroll) { p.autoScroll = it }

    SectionLabel("Text")
    ProSlider("Font size", p.fontSize, 18f..120f, "${p.fontSize.roundToInt()} sp") { p.fontSize = it.roundToInt().toFloat() }
    ProSlider("Line spacing", p.lineSpacing, 1f..2.2f, f1(p.lineSpacing) + "×") { p.lineSpacing = it }
    ProSlider("Side margins", p.margin, 0f..0.3f, "${(p.margin * 100).roundToInt()}%") { p.margin = it }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Pp.TextColors.forEachIndexed { i, (_, c) ->
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(c)
                    .border(3.dp, if (p.textColor == i) Pp.Accent else Color.Transparent, CircleShape)
                    .clickable { p.textColor = i },
            )
        }
    }
    ChipRow(listOf(0, 1), p.align, { if (it == 0) "Align left" else "Centre" }) { p.align = it }
    ToggleRow("Bold", p.bold) { p.bold = it }

    SectionLabel("Eye-line")
    ToggleRow("Reading guide", p.showGuide) { p.showGuide = it }
    ProSlider("Guide position", p.guidePos, 0.08f..0.7f, "${(p.guidePos * 100).roundToInt()}%") { p.guidePos = it }

    if (studio) {
        SectionLabel("Overlay")
        ProSlider("Background", p.overlayOpacity, 0f..1f, "${(p.overlayOpacity * 100).roundToInt()}%") { p.overlayOpacity = it }
        ProSlider("Height", p.overlayHeight, 0.2f..1f, "${(p.overlayHeight * 100).roundToInt()}%") { p.overlayHeight = it }
        ProSlider("Width", p.overlayWidth, 0.4f..1f, "${(p.overlayWidth * 100).roundToInt()}%") { p.overlayWidth = it }
    } else {
        SectionLabel("Rig")
        ToggleRow("Mirror horizontally", p.mirrorH, sub = "For beam-splitter glass in front of a DSLR") { p.mirrorH = it }
        ToggleRow("Flip vertically", p.mirrorV, sub = "For rigs where the screen faces up") { p.mirrorV = it }
        ToggleRow("Full brightness", p.maxBrightness) { p.maxBrightness = it }
    }

    SectionLabel("Controls")
    ToggleRow("Volume keys change speed", p.volumeKeys, sub = "Also works with Bluetooth camera remotes") { p.volumeKeys = it }
}

@Composable
fun RemotePanel() {
    val p = App.prefs
    SectionLabel("Wi-Fi remote")
    ToggleRow("Enable remote control", p.remote, sub = "Another phone or laptop on the same Wi-Fi can drive the prompter from a browser.") { p.remote = it }
    if (p.remote) {
        val url = RemoteServer.localUrl()
        Glass(Modifier.fillMaxWidth().padding(vertical = 6.dp), corner = 14.dp) {
            Column(Modifier.padding(14.dp)) {
                Text("Open on the other device", color = Pp.Dim, fontSize = 12.sp)
                Text(url ?: "Connect to Wi-Fi first", color = Pp.Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
        }
    }
    SectionLabel("Keyboard · clicker · foot pedal")
    Text(
        "Space / Enter / Page Down — play or pause\n" +
            "↑ → + — faster     ↓ ← − — slower\n" +
            "Page Up — jump back     0 / Home — restart\n" +
            "R or the camera key — start / stop recording",
        color = Pp.Dim, fontSize = 13.sp, lineHeight = 20.sp,
    )
}

// ===================================================================== Camera tabs

@Composable
fun ExposureTab(cam: StudioCamera) {
    val k = cam.caps
    SectionLabel("Mode")
    ChipRow(listOf(false, true), cam.manualExposure, { if (it) "Manual (ISO + shutter)" else "Auto" }) {
        if (it && !k.manualSensor) cam.message = "This camera doesn't expose manual sensor control"
        else cam.update { manualExposure = it }
    }
    if (!cam.manualExposure) {
        val r = k.evRange
        if (r.upper > r.lower) {
            ProSlider("Exposure comp.", cam.ev.toFloat(), r.lower.toFloat()..r.upper.toFloat(),
                (if (cam.ev >= 0) "+" else "") + f1(cam.ev * k.evStep) + " EV",
                steps = (r.upper - r.lower - 1).coerceAtLeast(0)) { cam.setEvIndex(it.roundToInt()) }
        }
        ToggleRow("AE lock", cam.aeLock, sub = "Freeze exposure so it doesn't pump while you move") { cam.update { aeLock = it } }
        SectionLabel("Anti-flicker")
        val p = App.prefs
        ChipRow(listOf(0, 1, 2, 3), p.antibanding, { listOf("Auto", "50 Hz", "60 Hz", "Off")[it] }) {
            p.antibanding = it; cam.applyControls()
        }
    } else {
        val ir = k.isoRange; val er = k.expRange
        if (ir != null && er != null) {
            SectionLabel("ISO")
            val isos = ISO_STOPS.filter { it in ir.lower..ir.upper }
            ChipRow(isos, isos.minByOrNull { kotlin.math.abs(it - cam.iso) }, { it.toString() }) { v -> cam.update { iso = v } }
            SectionLabel("Shutter")
            val fps = App.prefs.fps
            val maxNs = 1_000_000_000L / fps
            val sh = SHUTTER_DENOMS.map { 1_000_000_000L / it }.filter { it in er.lower..er.upper && it <= maxNs }
            ChipRow(sh, sh.minByOrNull { kotlin.math.abs(it - cam.shutterNs) }, { shutterLabel(it) }) { v -> cam.update { shutterNs = v } }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("180° rule at ${fps}fps → 1/${fps * 2}", color = Pp.Dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(
                    "SET", color = Pp.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                        cam.update { shutterNs = 1_000_000_000L / (fps * 2) }
                    }.padding(8.dp),
                )
            }
        }
    }
}

@Composable
fun FocusTab(cam: StudioCamera) {
    val k = cam.caps
    SectionLabel("Focus")
    ChipRow(listOf(false, true), cam.manualFocus, { if (it) "Manual" else "Continuous AF" }) {
        if (it && k.minFocus <= 0f) cam.message = "This lens is fixed-focus"
        else cam.update { manualFocus = it }
    }
    if (cam.manualFocus && k.minFocus > 0f) {
        val d = cam.focusDiopters
        ProSlider("Distance", d, 0f..k.minFocus, if (d < 0.01f) "∞" else String.format(Locale.US, "%.2f m", 1f / d)) {
            cam.update { focusDiopters = it }
        }
    } else {
        ToggleRow("Lock focus on tap", cam.afLock, sub = "Tap the preview to focus; locked until you tap again") { cam.afLock = it }
    }
    SectionLabel("Zoom")
    if (cam.maxZoom > cam.minZoom) {
        ProSlider("Zoom", cam.zoom, cam.minZoom..cam.maxZoom, f1(cam.zoom) + "×") { cam.setZoomRatio(it) }
        val presets = listOf(0.5f, 0.6f, 1f, 2f, 3f, 5f, 10f).filter { it >= cam.minZoom - 0.01f && it <= cam.maxZoom }
        ChipRow(presets, presets.minByOrNull { kotlin.math.abs(it - cam.zoom) }, { (if (it < 1f) f1(it) else it.roundToInt().toString()) + "×" }) {
            cam.setZoomRatio(it)
        }
    } else Text("Zoom not available on this camera", color = Pp.Dim, fontSize = 13.sp)
    if (k.hasFlash) ToggleRow("Torch / fill light", cam.torch) { cam.toggleTorch() }
}

@Composable
fun ColorTab(cam: StudioCamera) {
    val k = cam.caps
    SectionLabel("White balance")
    ChipRow(WB_MODES.indices.toList(), cam.wbMode, { WB_MODES[it] }) {
        if (it == 6 && !k.manualWb) cam.message = "Kelvin control isn't supported by this camera"
        else cam.update { wbMode = it }
    }
    if (cam.wbMode == 6) {
        ProSlider("Temperature", cam.kelvin.toFloat(), 2000f..10000f, "${cam.kelvin} K") { v ->
            cam.update { kelvin = ((v / 50).roundToInt() * 50) }
        }
        ProSlider("Tint", cam.tint, -1f..1f, (if (cam.tint >= 0) "M " else "G ") + (kotlin.math.abs(cam.tint) * 100).roundToInt()) {
            cam.update { tint = it }
        }
        ChipRow(listOf(3200, 4300, 5600, 6500), cam.kelvin, { "${it}K" }) { v -> cam.update { kelvin = v } }
    }
    if (cam.wbMode == 0) ToggleRow("AWB lock", cam.awbLock) { cam.update { awbLock = it } }
}

@Composable
fun VideoTab(cam: StudioCamera) {
    val p = App.prefs
    val k = cam.caps
    val locked = cam.recording

    SectionLabel("Camera source")
    cam.cameras.forEach { c ->
        val sel = c.id == cam.cam?.id
        Row(
            Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
                .background(if (sel) Pp.Accent.copy(alpha = 0.16f) else Color(0x0FFFFFFF))
                .clickable(enabled = !locked) { cam.selectCamera(c) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (c.external) Icon(Icons.Rounded.Usb, null, tint = Pp.Cyan, modifier = Modifier.padding(end = 8.dp).size(18.dp))
            Text(c.label, color = if (sel) Pp.Text else Pp.Dim, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (sel) Text("LIVE", color = Pp.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
    }
    if (cam.cameras.none { it.external }) {
        Text(
            "DSLR / mirrorless: connect its clean HDMI out through an HDMI→USB-C capture card (UVC), or use the camera's USB webcam mode. " +
                "It appears here as an External camera on phones with USB camera support (most Android 14+ flagships).",
            color = Pp.Dim, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp),
        )
    }
    if (cam.unsupportedExternal > 0) {
        Text(
            "${cam.unsupportedExternal} external camera(s) seen by Android but not usable for recording on this phone.",
            color = Pp.Accent, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
        )
    }
    Text(
        "RESCAN USB", color = Pp.Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = !locked) { cam.rescan() }.padding(8.dp),
    )

    SectionLabel("Resolution")
    ChipRow(k.qualities, p.quality.takeIf { it in k.qualities } ?: k.qualities.lastOrNull(), { qualityLabel(it) }, enabled = !locked) {
        p.quality = it; cam.rebind()
    }
    SectionLabel("Frame rate")
    ChipRow(k.fpsOptions, if (p.fps in k.fpsOptions) p.fps else 30, { "$it fps" }, enabled = !locked) {
        p.fps = it; cam.applyControls()
    }
    SectionLabel("Bitrate")
    ChipRow(listOf(0, 10, 20, 40, 60, 100), p.bitrate, { if (it == 0) "Auto" else "$it Mbps" }, enabled = !locked) {
        p.bitrate = it; cam.rebind()
    }
    ToggleRow(
        "Stabilisation", p.stabilization, enabled = k.eis || k.ois,
        sub = listOfNotNull("OIS".takeIf { k.ois }, "EIS".takeIf { k.eis }).joinToString(" + ").ifEmpty { "Not available" },
    ) { p.stabilization = it; cam.applyControls() }
    ToggleRow("Record audio", p.audio, sub = cam.micLabel(), enabled = !locked) { p.audio = it }

    SectionLabel("Orientation")
    ChipRow(listOf(0, 1, 2), p.orientation, { listOf("Auto", "Portrait", "Landscape")[it] }, enabled = !locked) { p.orientation = it }

    Text(
        "Camera HW level: ${k.hardware} · Manual sensor: ${if (k.manualSensor) "yes" else "no"} · Free: ${f1(cam.freeSpaceGb())} GB",
        color = Pp.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 14.dp),
    )
}

@Composable
fun GuidesTab() {
    val p = App.prefs
    ToggleRow("Rule-of-thirds grid", p.grid) { p.grid = it }
    ToggleRow("Centre mark", p.centerMark) { p.centerMark = it }
    SectionLabel("Framing guide (social crops)")
    ChipRow(FRAME_GUIDES.indices.toList(), p.frameGuide, { FRAME_GUIDES[it].first }) { p.frameGuide = it }
}
