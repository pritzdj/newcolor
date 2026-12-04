package com.pritz.proprompter.data

import android.content.Context
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Persistent settings that are also Compose state, so the UI reacts instantly. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("proprompter", Context.MODE_PRIVATE)

    private inner class F(private val key: String, def: Float) : ReadWriteProperty<Any?, Float> {
        private val s = mutableFloatStateOf(sp.getFloat(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>): Float = s.floatValue
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Float) {
            s.floatValue = value; sp.edit().putFloat(key, value).apply()
        }
    }

    private inner class I(private val key: String, def: Int) : ReadWriteProperty<Any?, Int> {
        private val s = mutableIntStateOf(sp.getInt(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>): Int = s.intValue
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            s.intValue = value; sp.edit().putInt(key, value).apply()
        }
    }

    private inner class B(private val key: String, def: Boolean) : ReadWriteProperty<Any?, Boolean> {
        private val s = mutableStateOf(sp.getBoolean(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>): Boolean = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            s.value = value; sp.edit().putBoolean(key, value).apply()
        }
    }

    private inner class S(private val key: String, def: String) : ReadWriteProperty<Any?, String> {
        private val s = mutableStateOf(sp.getString(key, def) ?: def)
        override fun getValue(thisRef: Any?, property: KProperty<*>): String = s.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) {
            s.value = value; sp.edit().putString(key, value).apply()
        }
    }

    // ---- Prompter ----
    var speed by F("speed", 5f)
    var fontSize by F("fontSize", 40f)
    var lineSpacing by F("lineSpacing", 1.35f)
    var margin by F("margin", 0.06f)
    var textColor by I("textColor", 0)
    var bold by B("bold", true)
    var align by I("align", 0)               // 0 left, 1 center
    var guidePos by F("guidePos", 0.28f)
    var showGuide by B("showGuide", true)
    var mirrorH by B("mirrorH", false)
    var mirrorV by B("mirrorV", false)
    var countdown by I("countdown", 3)
    var autoScroll by B("autoScroll", true)
    var voiceFollow by B("voiceFollow", false)
    var volumeKeys by B("volumeKeys", true)
    var overlayOpacity by F("overlayOpacity", 0.55f)
    var overlayHeight by F("overlayHeight", 0.42f)
    var overlayWidth by F("overlayWidth", 1f)
    var maxBrightness by B("maxBrightness", true)
    var remote by B("remote", false)

    // ---- Camera ----
    var cameraId by S("cameraId", "")
    var quality by S("quality", "FHD")
    var fps by I("fps", 30)
    var bitrate by I("bitrate", 0)          // Mbps, 0 = auto
    var stabilization by B("stabilization", true)
    var audio by B("audio", true)
    var grid by B("grid", true)
    var frameGuide by I("frameGuide", 0)
    var centerMark by B("centerMark", false)
    var antibanding by I("antibanding", 0)  // 0 auto, 1 50Hz, 2 60Hz, 3 off
    var orientation by I("orientation", 0)  // 0 auto, 1 portrait, 2 landscape

    var selectedScript by S("selectedScript", "")
}
