package com.pritz.proprompter.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Script(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

private val NOTE = Regex("""\[[^\]]*\]""")
private val WORD = Regex("""[\p{L}\p{N}']+""")

fun Script.wordCount(): Int = WORD.findAll(NOTE.replace(body, " ")).count()

/** Estimated read time in seconds at a natural 150 words per minute. */
fun Script.readSeconds(wpm: Int = 150): Int = (wordCount() * 60f / wpm).toInt()

fun formatClock(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60)
    else "%d:%02d".format(s / 60, s % 60)
}

class ScriptRepository(context: Context) {
    private val file = File(context.filesDir, "scripts.json")
    val scripts = mutableStateListOf<Script>()

    init {
        load()
        if (scripts.isEmpty()) {
            scripts.add(Script(title = "Welcome to ProPrompter", body = WELCOME))
            save()
        }
    }

    fun get(id: String?): Script? = scripts.firstOrNull { it.id == id }

    fun create(title: String = "Untitled script", body: String = ""): Script {
        val s = Script(title = title, body = body)
        scripts.add(0, s); save(); return s
    }

    fun update(s: Script) {
        val i = scripts.indexOfFirst { it.id == s.id }
        val n = s.copy(updatedAt = System.currentTimeMillis())
        if (i >= 0) scripts.removeAt(i)
        scripts.add(0, n); save()
    }

    fun duplicate(id: String) {
        val s = get(id) ?: return
        scripts.add(0, Script(title = s.title + " (copy)", body = s.body)); save()
    }

    fun delete(id: String) {
        scripts.removeAll { it.id == id }; save()
    }

    private fun load() {
        runCatching {
            if (!file.exists()) return
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                scripts.add(Script(o.getString("id"), o.getString("title"), o.getString("body"), o.optLong("updatedAt")))
            }
        }
    }

    private fun save() {
        runCatching {
            val arr = JSONArray()
            scripts.forEach {
                arr.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body).put("updatedAt", it.updatedAt))
            }
            val tmp = File(file.path + ".tmp")
            tmp.writeText(arr.toString()); tmp.renameTo(file)
        }
    }

    companion object {
        val WELCOME = """
Welcome to ProPrompter. [SMILE]

This is your teleprompter. Text in square brackets is a stage note — it shows smaller and in colour, and it is never read by voice follow.

Tap the text to start or pause scrolling. Drag it up or down to scrub. [PAUSE]

Use plus and minus to change the speed, or press the volume keys. A Bluetooth keyboard, presentation clicker or foot pedal works too: space plays and pauses, arrows change the speed, page up jumps back.

In Studio you record straight from the phone camera, or from your DSLR through an HDMI capture card. Open the Pro panel for ISO, shutter, white balance in Kelvin, manual focus, frame rate, bitrate and framing guides. [BREATHE]

Prompter mode turns the phone into a full-screen, mirrored display for a beam-splitter rig in front of your DSLR. Switch on the Wi-Fi remote and a second phone can drive the scroll from a browser.

That's it. Go make something beautiful. [LOOK AT CAMERA]
""".trim()
    }
}
