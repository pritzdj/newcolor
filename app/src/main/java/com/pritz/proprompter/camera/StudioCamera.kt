package com.pritz.proprompter.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.RggbChannelVector
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.util.Range
import android.util.SizeF
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.pritz.proprompter.App
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

val QUALITY_KEYS = listOf("SD", "HD", "FHD", "UHD")
fun qualityOf(key: String): Quality = when (key) {
    "SD" -> Quality.SD; "HD" -> Quality.HD; "UHD" -> Quality.UHD; else -> Quality.FHD
}
fun qualityLabel(key: String) = when (key) { "SD" -> "480p"; "HD" -> "720p"; "UHD" -> "4K"; else -> "1080p" }

val WB_MODES = listOf("Auto", "Daylight", "Cloudy", "Shade", "Tungsten", "Fluorescent", "Kelvin")
val ISO_STOPS = listOf(25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800)
val SHUTTER_DENOMS = listOf(24, 25, 30, 40, 48, 50, 60, 80, 96, 100, 120, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 3200, 4000, 8000)

@OptIn(ExperimentalCamera2Interop::class)
class StudioCamera(private val context: Context) {

    data class Cam(val id: String, val facing: Int, val label: String) {
        val external get() = facing == CameraMetadata.LENS_FACING_EXTERNAL
    }

    data class Caps(
        val isoRange: Range<Int>? = null,
        val expRange: Range<Long>? = null,
        val minFocus: Float = 0f,
        val manualSensor: Boolean = false,
        val manualWb: Boolean = false,
        val evRange: Range<Int> = Range(0, 0),
        val evStep: Float = 0f,
        val hasFlash: Boolean = false,
        val fpsOptions: List<Int> = listOf(30),
        val qualities: List<String> = listOf("FHD"),
        val ois: Boolean = false,
        val eis: Boolean = false,
        val hardware: String = "",
    )

    val cameras = mutableStateListOf<Cam>()
    var cam by mutableStateOf<Cam?>(null); private set
    var caps by mutableStateOf(Caps()); private set
    var zoom by mutableFloatStateOf(1f); private set
    var minZoom by mutableFloatStateOf(1f); private set
    var maxZoom by mutableFloatStateOf(1f); private set
    var recording by mutableStateOf(false); private set
    var paused by mutableStateOf(false); private set
    var durationNs by mutableLongStateOf(0L); private set
    var bytes by mutableLongStateOf(0L); private set
    var audioLevel by mutableFloatStateOf(0f); private set
    var lastUri by mutableStateOf<Uri?>(null); private set
    var unsupportedExternal by mutableIntStateOf(0); private set
    var message by mutableStateOf<String?>(null)

    // Manual controls
    var manualExposure by mutableStateOf(false)
    var iso by mutableIntStateOf(400)
    var shutterNs by mutableLongStateOf(1_000_000_000L / 60)
    var aeLock by mutableStateOf(false)
    var ev by mutableIntStateOf(0); private set
    var wbMode by mutableIntStateOf(0)
    var kelvin by mutableIntStateOf(5600)
    var tint by mutableFloatStateOf(0f)
    var awbLock by mutableStateOf(false)
    var manualFocus by mutableStateOf(false)
    var focusDiopters by mutableFloatStateOf(0f)
    var afLock by mutableStateOf(false)
    var torch by mutableStateOf(false); private set

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var owner: LifecycleOwner? = null
    private var previewView: PreviewView? = null
    private var rotation: Int = 0
    private var rebindAfterStop = false
    private val seenExternal = mutableSetOf<String>()
    private val mainExec = ContextCompat.getMainExecutor(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cm = context.getSystemService(CameraManager::class.java)

    private val availability = object : CameraManager.AvailabilityCallback() {
        override fun onCameraAvailable(cameraId: String) {
            mainHandler.post {
                if (provider == null || cameras.any { it.id == cameraId }) return@post
                val ext = runCatching {
                    cm.getCameraCharacteristics(cameraId).get(CameraCharacteristics.LENS_FACING) ==
                        CameraMetadata.LENS_FACING_EXTERNAL
                }.getOrDefault(false)
                if (ext && seenExternal.add(cameraId)) {
                    message = "USB / HDMI camera detected"
                    if (!recording) rescan()
                }
            }
        }

        override fun onCameraUnavailable(cameraId: String) {
            mainHandler.post {
                val gone = runCatching { cm.cameraIdList.none { it == cameraId } }.getOrDefault(false)
                if (gone && cameras.any { it.id == cameraId }) {
                    message = "External camera disconnected"
                    seenExternal.remove(cameraId)
                    if (recording) stopRecording()
                    rescan()
                }
            }
        }
    }
    private var callbackRegistered = false

    // ------------------------------------------------------------------ lifecycle

    fun bind(owner: LifecycleOwner, pv: PreviewView) {
        this.owner = owner
        this.previewView = pv
        withProvider {
            refreshList()
            rebind()
            if (!callbackRegistered) {
                cm.registerAvailabilityCallback(availability, mainHandler); callbackRegistered = true
            }
        }
    }

    fun release() {
        if (callbackRegistered) { cm.unregisterAvailabilityCallback(availability); callbackRegistered = false }
        activeRecording?.stop(); activeRecording = null
        provider?.unbindAll()
        camera = null
    }

    private fun withProvider(block: (ProcessCameraProvider) -> Unit) {
        provider?.let { block(it); return }
        val f = ProcessCameraProvider.getInstance(context)
        f.addListener({
            try {
                val p = f.get(); provider = p; block(p)
            } catch (e: Exception) {
                message = "Camera unavailable: ${e.message}"
            }
        }, mainExec)
    }

    /** Re-initialises CameraX so newly plugged UVC / HDMI-capture cameras are picked up. */
    @SuppressLint("VisibleForTests", "RestrictedApi")
    fun rescan() {
        if (recording) return
        val p = provider ?: return
        p.unbindAll()
        camera = null
        provider = null
        p.shutdownAsync().addListener({ withProvider { refreshList(); rebind() } }, mainExec)
    }

    private fun refreshList() {
        val p = provider ?: return
        val list = p.availableCameraInfos.mapNotNull { info ->
            runCatching {
                val c2 = Camera2CameraInfo.from(info)
                val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING) ?: CameraMetadata.LENS_FACING_BACK
                Cam(c2.cameraId, facing, labelFor(c2, facing))
            }.getOrNull()
        }.distinctBy { it.id }.sortedBy {
            when (it.facing) { CameraMetadata.LENS_FACING_BACK -> 0; CameraMetadata.LENS_FACING_FRONT -> 1; else -> 2 }
        }
        cameras.clear(); cameras.addAll(list)

        val sysExternal = runCatching {
            cm.cameraIdList.filter {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraMetadata.LENS_FACING_EXTERNAL
            }
        }.getOrDefault(emptyList())
        sysExternal.forEach { seenExternal.add(it) }
        unsupportedExternal = sysExternal.count { id -> list.none { it.id == id } }
        val c = cam
        if (c != null && list.none { it.id == c.id }) cam = null
    }

    private fun labelFor(c2: Camera2CameraInfo, facing: Int): String {
        val side = when (facing) {
            CameraMetadata.LENS_FACING_FRONT -> "Front"
            CameraMetadata.LENS_FACING_EXTERNAL -> return "External · USB/HDMI ${c2.cameraId}"
            else -> "Back"
        }
        val f = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
        val s: SizeF? = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        return if (f != null && s != null) {
            val diag = sqrt(s.width * s.width + s.height * s.height)
            val eq = (f * 43.27f / diag).roundToInt()
            "$side · ${eq}mm"
        } else "$side · ${c2.cameraId}"
    }

    fun selectCamera(c: Cam) {
        if (recording) return
        cam = c; App.prefs.cameraId = c.id
        manualExposure = false; manualFocus = false; wbMode = 0; ev = 0
        rebind()
    }

    fun cycleCamera() {
        if (cameras.size < 2) return
        val i = cameras.indexOfFirst { it.id == cam?.id }
        selectCamera(cameras[(i + 1) % cameras.size])
    }

    fun setRotation(r: Int) {
        rotation = r
        if (!recording) videoCapture?.targetRotation = r
        preview?.targetRotation = r
    }

    /** Rebuild the pipeline (camera, resolution, fps, bitrate changes). */
    fun rebind() {
        if (recording) { rebindAfterStop = true; return }
        val p = provider ?: return
        val o = owner ?: return
        val pv = previewView ?: return
        val prefs = App.prefs
        val target = cam ?: cameras.firstOrNull { it.id == prefs.cameraId } ?: cameras.firstOrNull()
        if (target == null) { message = "No camera found"; return }
        cam = target; prefs.cameraId = target.id

        val info = p.availableCameraInfos.firstOrNull { Camera2CameraInfo.from(it).cameraId == target.id } ?: return
        computeCaps(info)

        val qKey = if (prefs.quality in caps.qualities) prefs.quality else caps.qualities.lastOrNull() ?: "FHD"
        val q = qualityOf(qKey)
        val rb = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(q)))
        if (prefs.bitrate > 0) rb.setTargetVideoEncodingBitRate(prefs.bitrate * 1_000_000)
        val vc = VideoCapture.withOutput(rb.build())

        val aspect = if (qKey == "SD") AspectRatio.RATIO_4_3 else AspectRatio.RATIO_16_9
        val pr = Preview.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy(aspect, AspectRatioStrategy.FALLBACK_RULE_AUTO))
                    .build(),
            ).build()
        pr.setSurfaceProvider(pv.surfaceProvider)

        val selector = CameraSelector.Builder()
            .addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == target.id } }
            .build()

        camera?.cameraInfo?.zoomState?.removeObservers(o)
        p.unbindAll()
        try {
            val c = p.bindToLifecycle(o, selector, pr, vc)
            camera = c; preview = pr; videoCapture = vc
            vc.targetRotation = rotation; pr.targetRotation = rotation
            c.cameraInfo.zoomState.observe(o) { zs ->
                zoom = zs.zoomRatio; minZoom = zs.minZoomRatio; maxZoom = zs.maxZoomRatio
            }
            torch = false
            applyControls()
        } catch (e: Exception) {
            message = "Camera error: ${e.message}"
        }
    }

    private fun computeCaps(info: CameraInfo) {
        val c2 = Camera2CameraInfo.from(info)
        val capArr = c2.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val fpsRanges = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
        val fixed = fpsRanges.filter { it.lower == it.upper && it.upper <= 60 }.map { it.upper }.distinct().sorted()
        val quals = runCatching {
            val supported = Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR)
            QUALITY_KEYS.filter { k -> supported.contains(qualityOf(k)) }
        }.getOrDefault(emptyList())
        val ois = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            ?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
        val eis = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            ?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true
        val hw = when (c2.getCameraCharacteristic(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "Legacy"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "Limited"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "Full"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "Level 3"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "External"
            else -> "Unknown"
        }
        caps = Caps(
            isoRange = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE),
            expRange = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE),
            minFocus = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
            manualSensor = capArr.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR),
            manualWb = capArr.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING),
            evRange = info.exposureState.exposureCompensationRange,
            evStep = info.exposureState.exposureCompensationStep.toFloat(),
            hasFlash = info.hasFlashUnit(),
            fpsOptions = fixed.ifEmpty { listOf(30) },
            qualities = quals.ifEmpty { listOf("HD", "FHD") },
            ois = ois, eis = eis, hardware = hw,
        )
    }

    // ------------------------------------------------------------------ controls

    fun update(block: StudioCamera.() -> Unit) { block(); applyControls() }

    fun applyControls() {
        val c = camera ?: return
        val k = caps
        val prefs = App.prefs
        val fps = if (prefs.fps in k.fpsOptions) prefs.fps else k.fpsOptions.firstOrNull { it == 30 } ?: k.fpsOptions.last()
        val b = CaptureRequestOptions.Builder()

        val manualOk = manualExposure && k.manualSensor && k.isoRange != null && k.expRange != null
        if (manualOk) {
            val ir = k.isoRange!!; val er = k.expRange!!
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso.coerceIn(ir.lower, ir.upper))
            b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs.coerceIn(er.lower, er.upper))
            b.setCaptureRequestOption(CaptureRequest.SENSOR_FRAME_DURATION, 1_000_000_000L / fps)
        } else {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, aeLock)
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(fps, fps))
            val ab = when (prefs.antibanding) {
                1 -> CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ
                2 -> CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ
                3 -> CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_OFF
                else -> CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO
            }
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, ab)
        }

        when (wbMode) {
            0 -> {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, awbLock)
            }
            6 -> if (k.manualWb) {
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
                b.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
                b.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToGains(kelvin, tint))
            }
            else -> {
                val m = when (wbMode) {
                    1 -> CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT
                    2 -> CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                    3 -> CaptureRequest.CONTROL_AWB_MODE_SHADE
                    4 -> CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT
                    else -> CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT
                }
                b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, m)
            }
        }

        if (manualFocus && k.minFocus > 0f) {
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDiopters.coerceIn(0f, k.minFocus))
        }

        if (k.eis) {
            b.setCaptureRequestOption(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                if (prefs.stabilization) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF,
            )
        }
        if (k.ois) {
            b.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (prefs.stabilization) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF,
            )
        }

        Camera2CameraControl.from(c.cameraControl).setCaptureRequestOptions(b.build())
    }

    fun setEvIndex(i: Int) {
        val r = caps.evRange
        ev = i.coerceIn(r.lower, r.upper)
        camera?.cameraControl?.setExposureCompensationIndex(ev)
    }

    fun setZoomRatio(r: Float) {
        camera?.cameraControl?.setZoomRatio(r.coerceIn(minZoom, maxZoom))
    }

    fun toggleTorch() {
        if (!caps.hasFlash) return
        torch = !torch
        camera?.cameraControl?.enableTorch(torch)
    }

    fun focusAt(pv: PreviewView, x: Float, y: Float) {
        val c = camera ?: return
        if (manualFocus) return
        val pt = pv.meteringPointFactory.createPoint(x, y)
        val flags = if (manualExposure) FocusMeteringAction.FLAG_AF else FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        val action = FocusMeteringAction.Builder(pt, flags).apply {
            if (afLock) disableAutoCancel() else setAutoCancelDuration(5, TimeUnit.SECONDS)
        }.build()
        c.cameraControl.startFocusAndMetering(action)
    }

    // ------------------------------------------------------------------ recording

    @SuppressLint("MissingPermission")
    fun startRecording(): Boolean {
        val vc = videoCapture ?: return false
        if (recording) return false
        val name = "PP_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/ProPrompter")
        }
        val opts = MediaStoreOutputOptions.Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(cv).build()
        var pending = vc.output.prepareRecording(context, opts)
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (App.prefs.audio && micOk) pending = pending.withAudioEnabled()
        return try {
            activeRecording = pending.start(mainExec) { e ->
                when (e) {
                    is VideoRecordEvent.Start -> { recording = true; paused = false; durationNs = 0; bytes = 0 }
                    is VideoRecordEvent.Pause -> paused = true
                    is VideoRecordEvent.Resume -> paused = false
                    is VideoRecordEvent.Status -> {
                        durationNs = e.recordingStats.recordedDurationNanos
                        bytes = e.recordingStats.numBytesRecorded
                        audioLevel = e.recordingStats.audioStats.audioAmplitude.toFloat()
                    }
                    is VideoRecordEvent.Finalize -> {
                        recording = false; paused = false; audioLevel = 0f; activeRecording = null
                        if (e.hasError() && e.error != VideoRecordEvent.Finalize.ERROR_NONE) {
                            message = "Recording issue (code ${e.error})"
                        } else {
                            lastUri = e.outputResults.outputUri
                            message = "Saved to Movies/ProPrompter"
                        }
                        videoCapture?.targetRotation = rotation
                        if (rebindAfterStop) { rebindAfterStop = false; rebind() }
                    }
                    else -> {}
                }
            }
            recording = true
            true
        } catch (e: Exception) {
            message = "Could not start: ${e.message}"; false
        }
    }

    fun stopRecording() { activeRecording?.stop() }
    fun pauseRecording() { activeRecording?.pause() }
    fun resumeRecording() { activeRecording?.resume() }

    // ------------------------------------------------------------------ info

    fun freeSpaceGb(): Float = runCatching {
        StatFs(Environment.getExternalStorageDirectory().path).availableBytes / 1_073_741_824f
    }.getOrDefault(0f)

    fun micLabel(): String = runCatching {
        val am = context.getSystemService(AudioManager::class.java)
        val ext = am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        if (ext != null) "External mic · ${ext.productName}" else "Built-in mic"
    }.getOrDefault("Built-in mic")
}

/** Colour-temperature → white-balance gains (Tanner Helland approximation). */
fun kelvinToGains(kelvin: Int, tint: Float): RggbChannelVector {
    val t = kelvin / 100.0
    val r = if (t <= 66) 255.0 else 329.698727446 * (t - 60).pow(-0.1332047592)
    val g = if (t <= 66) 99.4708025861 * ln(t) - 161.1195681661 else 288.1221695283 * (t - 60).pow(-0.0755148492)
    val b = when { t >= 66 -> 255.0; t <= 19 -> 1.0; else -> 138.5177312231 * ln(t - 10) - 305.0447927307 }
    val rr = r.coerceIn(1.0, 255.0); val gg = g.coerceIn(1.0, 255.0); val bb = b.coerceIn(1.0, 255.0)
    var gr = (gg / rr).toFloat()
    var gG = (1.0 - tint * 0.25).toFloat()
    var gb = (gg / bb).toFloat()
    val m = minOf(gr, gG, gb)
    gr /= m; gG /= m; gb /= m
    return RggbChannelVector(gr, gG, gG, gb)
}

fun shutterLabel(ns: Long): String {
    val d = 1_000_000_000.0 / ns
    return if (d >= 1) "1/${d.roundToInt()}" else "%.1fs".format(ns / 1e9)
}

fun formatDuration(ns: Long): String {
    val s = ns / 1_000_000_000L
    return "%02d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
}

fun formatBytes(b: Long): String = when {
    b >= 1_073_741_824L -> "%.2f GB".format(b / 1_073_741_824f)
    else -> "%.0f MB".format(b / 1_048_576f)
}
