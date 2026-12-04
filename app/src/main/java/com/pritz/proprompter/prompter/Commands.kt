package com.pritz.proprompter.prompter

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pritz.proprompter.App
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.Locale

enum class Cmd {
    Toggle, Faster, Slower, Back, Forward, Restart, Record;

    companion object {
        fun parse(s: String): Cmd? = entries.firstOrNull { it.name.equals(s, ignoreCase = true) }
    }
}

/** One bus for keyboards, clickers, foot pedals, volume keys and the Wi-Fi remote. */
object CommandBus {
    val flow = MutableSharedFlow<Cmd>(extraBufferCapacity = 64)
    @Volatile var active = false
    fun send(c: Cmd) { flow.tryEmit(c) }
}

fun keyToCmd(code: Int, volumeKeys: Boolean): Cmd? = when (code) {
    KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY,
    KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_PAGE_DOWN,
    KeyEvent.KEYCODE_BUTTON_A -> Cmd.Toggle

    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PLUS,
    KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> Cmd.Faster

    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MINUS,
    KeyEvent.KEYCODE_NUMPAD_SUBTRACT, KeyEvent.KEYCODE_MEDIA_REWIND -> Cmd.Slower

    KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Cmd.Back
    KeyEvent.KEYCODE_MEDIA_NEXT -> Cmd.Forward
    KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_MOVE_HOME -> Cmd.Restart
    KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_MEDIA_RECORD, KeyEvent.KEYCODE_CAMERA -> Cmd.Record
    KeyEvent.KEYCODE_VOLUME_UP -> if (volumeKeys) Cmd.Faster else null
    KeyEvent.KEYCODE_VOLUME_DOWN -> if (volumeKeys) Cmd.Slower else null
    else -> null
}

class PrompterState {
    var playing by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var remainingSec by mutableFloatStateOf(0f)
    val jumps = MutableSharedFlow<Cmd>(extraBufferCapacity = 16)

    /** Returns false when the command is not a prompter command (e.g. Record). */
    fun handle(c: Cmd): Boolean {
        val p = App.prefs
        when (c) {
            Cmd.Toggle -> playing = !playing
            Cmd.Faster -> p.speed = (p.speed + 0.5f).coerceAtMost(20f)
            Cmd.Slower -> p.speed = (p.speed - 0.5f).coerceAtLeast(0.5f)
            Cmd.Back, Cmd.Forward, Cmd.Restart -> jumps.tryEmit(c)
            Cmd.Record -> return false
        }
        return true
    }

    fun statusJson(recording: Boolean): String =
        String.format(
            Locale.US,
            """{"playing":%b,"speed":%.1f,"progress":%.4f,"remaining":%d,"recording":%b}""",
            playing, App.prefs.speed, progress, remainingSec.toInt(), recording,
        )
}
