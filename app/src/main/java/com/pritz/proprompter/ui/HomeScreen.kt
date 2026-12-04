package com.pritz.proprompter.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pritz.proprompter.App
import com.pritz.proprompter.data.Script
import com.pritz.proprompter.data.formatClock
import com.pritz.proprompter.data.readSeconds
import com.pritz.proprompter.data.wordCount
import com.pritz.proprompter.ui.theme.Pp

@Composable
fun HomeScreen(
    onEdit: (String) -> Unit,
    onStudio: (String) -> Unit,
    onPrompter: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val repo = App.scripts
    val p = App.prefs
    val selected = repo.get(p.selectedScript) ?: repo.scripts.firstOrNull()
    var confirmDelete by remember { mutableStateOf<Script?>(null) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            var name = "Imported script"
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0).substringBeforeLast('.')
            }
            val s = repo.create(name, text.replace("\r\n", "\n"))
            p.selectedScript = s.id
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Pp.Bg),
        contentPadding = WindowInsets.safeDrawing.asPaddingValues().let {
            PaddingValues(start = 20.dp, end = 20.dp, top = it.calculateTopPadding() + 18.dp, bottom = it.calculateBottomPadding() + 32.dp)
        },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 10.dp)) {
                Text("ProPrompter", style = TextStyle(brush = Pp.Brand, fontSize = 38.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp))
                Text("Teleprompter · Camera · DSLR rig", color = Pp.Dim, fontSize = 14.sp)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ModeCard(
                    Modifier.weight(1f), Icons.Rounded.Videocam, "Studio",
                    "Record with phone or USB / HDMI camera",
                    Brush.linearGradient(listOf(Pp.Accent, Pp.Accent2)),
                ) { selected?.let { onStudio(it.id) } }
                ModeCard(
                    Modifier.weight(1f), Icons.Rounded.TextFields, "Prompter",
                    "Mirrored display for DSLR beam-splitter rigs",
                    Brush.linearGradient(listOf(Pp.Violet, Pp.Cyan)),
                ) { selected?.let { onPrompter(it.id) } }
            }
        }

        item {
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Scripts", color = Pp.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                RoundIcon(Icons.Rounded.FileOpen, "Import .txt", size = 40.dp) { importer.launch(arrayOf("text/*")) }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Pp.Text).clickable {
                        val s = repo.create(); p.selectedScript = s.id; onEdit(s.id)
                    }.padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Add, null, tint = Pp.Bg, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New", color = Pp.Bg, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }

        items(repo.scripts, key = { it.id }) { s ->
            ScriptCard(
                s, selected = s.id == selected?.id,
                onSelect = { p.selectedScript = s.id },
                onEdit = { p.selectedScript = s.id; onEdit(s.id) },
                onCopy = { repo.duplicate(s.id) },
                onDelete = { confirmDelete = s },
            )
        }

        item {
            Glass(Modifier.fillMaxWidth().padding(top = 8.dp), corner = 18.dp) {
                Column(Modifier.padding(16.dp)) {
                    Text("Using a DSLR?", color = Pp.Text, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Record into the phone: plug the camera's clean HDMI into a USB-C capture card and open Studio — it shows up as an External camera.\n" +
                            "Record on the DSLR: use Prompter mode behind beam-splitter glass, mirror on, and drive it from a clicker or the Wi-Fi remote.",
                        color = Pp.Dim, fontSize = 13.sp, lineHeight = 19.sp,
                    )
                }
            }
        }
    }

    confirmDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete “${s.title}”?") },
            text = { Text("This can't be undone.") },
            confirmButton = { TextButton({ App.scripts.delete(s.id); confirmDelete = null }) { Text("Delete", color = Pp.Rec) } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Cancel") } },
            containerColor = Pp.Surface2,
        )
    }
}

@Composable
private fun ModeCard(modifier: Modifier, icon: ImageVector, title: String, sub: String, brush: Brush, onClick: () -> Unit) {
    Box(
        modifier.height(178.dp).clip(RoundedCornerShape(26.dp)).background(Pp.Surface)
            .border(1.dp, Pp.Stroke, RoundedCornerShape(26.dp)).clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.3f)))))
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(brush), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(title, color = Pp.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = Pp.Dim, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun ScriptCard(
    s: Script, selected: Boolean,
    onSelect: () -> Unit, onEdit: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) Pp.Surface2 else Pp.Surface)
            .border(1.dp, if (selected) Pp.Accent.copy(alpha = 0.7f) else Pp.Stroke, shape)
            .clickable(onClick = onSelect)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Pp.Accent)); Spacer(Modifier.width(8.dp))
                }
                Text(s.title.ifBlank { "Untitled" }, color = Pp.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text(s.body.lineSequence().firstOrNull { it.isNotBlank() } ?: "Empty", color = Pp.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text("${s.wordCount()} words · ~${formatClock(s.readSeconds())}", color = Pp.Faint, fontSize = 12.sp)
        }
        Icon(Icons.Rounded.Edit, "Edit", tint = Pp.Dim, modifier = Modifier.clip(CircleShape).clickable(onClick = onEdit).padding(8.dp).size(20.dp))
        Icon(Icons.Rounded.ContentCopy, "Duplicate", tint = Pp.Dim, modifier = Modifier.clip(CircleShape).clickable(onClick = onCopy).padding(8.dp).size(20.dp))
        Icon(Icons.Rounded.Delete, "Delete", tint = Pp.Dim, modifier = Modifier.clip(CircleShape).clickable(onClick = onDelete).padding(8.dp).size(20.dp))
    }
}
