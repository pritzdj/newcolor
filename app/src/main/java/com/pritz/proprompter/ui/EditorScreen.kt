package com.pritz.proprompter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pritz.proprompter.App
import com.pritz.proprompter.data.Script
import com.pritz.proprompter.data.formatClock
import com.pritz.proprompter.data.readSeconds
import com.pritz.proprompter.data.wordCount
import com.pritz.proprompter.ui.theme.Pp

private val CUES = listOf("[PAUSE]", "[BREATHE]", "[SMILE]", "[SLOW]", "[EMPHASIS]", "[LOOK AT CAMERA]", "[B-ROLL]", "[CUT]")

@Composable
fun EditorScreen(scriptId: String, onBack: () -> Unit, onStudio: () -> Unit, onPrompter: () -> Unit) {
    val repo = App.scripts
    val original = remember(scriptId) { repo.get(scriptId) ?: Script(id = scriptId, title = "Untitled", body = "") }
    var title by remember { mutableStateOf(original.title) }
    var body by remember { mutableStateOf(TextFieldValue(original.body)) }

    fun save() {
        if (title != original.title || body.text != original.body || repo.get(scriptId) == null) {
            repo.update(original.copy(title = title.ifBlank { "Untitled" }, body = body.text))
        }
    }
    DisposableEffect(Unit) { onDispose { save() } }

    val draft = Script(id = scriptId, title = title, body = body.text)

    Column(Modifier.fillMaxSize().background(Pp.Bg).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", size = 40.dp) { save(); onBack() }
            Spacer(Modifier.width(12.dp))
            Text("${draft.wordCount()} words · ~${formatClock(draft.readSeconds())}", color = Pp.Dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
            RoundIcon(Icons.Rounded.TextFields, "Prompter", size = 40.dp) { save(); onPrompter() }
            Spacer(Modifier.width(8.dp))
            RoundIcon(Icons.Rounded.Videocam, "Studio", size = 40.dp) { save(); onStudio() }
        }

        BasicTextField(
            value = title,
            onValueChange = { title = it },
            singleLine = true,
            cursorBrush = SolidColor(Pp.Accent),
            textStyle = TextStyle(color = Pp.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            decorationBox = { inner ->
                Box {
                    if (title.isEmpty()) Text("Title", color = Pp.Faint, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    inner()
                }
            },
        )

        BasicTextField(
            value = body,
            onValueChange = { body = it },
            cursorBrush = SolidColor(Pp.Accent),
            textStyle = TextStyle(color = Pp.Text, fontSize = 18.sp, lineHeight = 28.sp),
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp, vertical = 8.dp),
            decorationBox = { inner ->
                Box {
                    if (body.text.isEmpty()) Text("Write or paste your script…\nUse [brackets] for stage notes.", color = Pp.Faint, fontSize = 18.sp, lineHeight = 28.sp)
                    inner()
                }
            },
        )

        Row(
            Modifier.fillMaxWidth().background(Pp.Surface).horizontalScroll(rememberScrollState()).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CUES.forEach { cue ->
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0x14FFFFFF)).clickable {
                        val sel = body.selection
                        val ins = " $cue "
                        val t = body.text.replaceRange(sel.min, sel.max, ins)
                        body = TextFieldValue(t, TextRange(sel.min + ins.length))
                    }.padding(horizontal = 12.dp, vertical = 8.dp),
                ) { Text(cue, color = Pp.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
