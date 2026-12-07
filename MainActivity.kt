package com.zgu.oguchecker

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Bundle
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFF09090D)
private val Panel = Color(0xFF14141C)
private val Muted = Color(0xFF9292A3)
private val Rainbow = Brush.horizontalGradient(listOf(Color(0xFFFF4D6D), Color(0xFFFFB84D), Color(0xFFB8F05A), Color(0xFF40D9C3), Color(0xFF6B8CFF), Color(0xFFC56BFF)))

data class Entry(val username: String, val status: String, val checkedAt: String = "")

class ResultDb(context: Context) : SQLiteOpenHelper(context, "ogu_history.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE results (username TEXT PRIMARY KEY, status TEXT NOT NULL, checked_at TEXT NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun save(e: Entry) {
        val values = ContentValues().apply { put("username", e.username); put("status", e.status); put("checked_at", e.checkedAt) }
        writableDatabase.insertWithOnConflict("results", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun all(): List<Entry> {
        val out = mutableListOf<Entry>()
        readableDatabase.rawQuery("SELECT username,status,checked_at FROM results ORDER BY username COLLATE NOCASE", null).use { c ->
            while (c.moveToNext()) out.add(Entry(c.getString(0), c.getString(1), c.getString(2)))
        }
        return out
    }
    fun clear() { writableDatabase.delete("results", null, null) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { OguApp() } }
}

@Composable
fun OguApp() {
    val context = LocalContext.current
    val db = remember { ResultDb(context) }
    var input by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(db.all()) }
    var filter by remember { mutableStateOf("ALL") }
    var search by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    var index by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf("Ready. Discord availability cannot be verified through a documented public lookup API.") }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            runCatching { context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() } ?: "" }
                .onSuccess { text -> input = (input.lines().map { line -> line.trim().trim('"') }.filter { it.isNotBlank() }.distinct()).joinToString("\n"); notice = "Imported ${input.lines().size} unique entries." }
                .onFailure { notice = "Could not read that file." }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) writeExport(context, uri, results, true)
    }
    val exportTxtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) writeExport(context, uri, results, false)
    }

    LaunchedEffect(running, paused, index, queue) {
        if (running && !paused && index < queue.size) {
            val name = queue[index]
            val status = if (isValidDiscordUsername(name)) "UNKNOWN" else "INVALID"
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val entry = Entry(name, status, stamp)
            db.save(entry)
            results = db.all()
            index += 1
            delay(30)
        } else if (running && index >= queue.size && queue.isNotEmpty()) {
            running = false
            notice = "List processed. Valid-format usernames are UNKNOWN because Discord availability was not verified."
        }
    }

    val filtered = results.filter { (filter == "ALL" || it.status == filter) && it.username.contains(search, true) }
    val available = results.count { it.status == "AVAILABLE" }
    val taken = results.count { it.status == "TAKEN" }
    val unknown = results.count { it.status == "UNKNOWN" }
    val invalid = results.count { it.status == "INVALID" }
    val processed = if (queue.isEmpty()) 0 else index.coerceAtMost(queue.size)

    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Color(0xFFB98AFF))) {
        Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Rainbow), contentAlignment = Alignment.Center) {
                    Text("OGU", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 14.sp)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("OGU Discord Checker", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("DISCORD USERNAME SCANNER", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
                }
                Text("ANDROID", color = Color(0xFFB98AFF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(8.dp)).background(Rainbow))
            Spacer(Modifier.height(14.dp))
            Text("USERNAME INPUT", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp)).background(Panel).border(1.dp, Color(0xFF343442), RoundedCornerShape(16.dp)).padding(13.dp)) {
                if (input.isEmpty()) Text("Paste usernames here — one per line", color = Muted, fontSize = 14.sp)
                BasicTextField(value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxSize(), textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp), cursorBrush = Brush.verticalGradient(listOf(Color(0xFFFF4D6D), Color(0xFF6B8CFF))))
            }
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("IMPORT TXT / CSV") { importLauncher.launch(arrayOf("text/*", "application/*")) }
                SmallAction("REMOVE DUPLICATES") { input = input.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n") }
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                val names = input.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                if (names.isEmpty()) notice = "Paste or import usernames first."
                else { queue = names; index = 0; running = true; paused = false; notice = "Processing ${names.size} entries for format validity only — no Discord availability lookup is being made." }
            }, enabled = !running, modifier = Modifier.fillMaxWidth().height(49.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = Color(0xFF292933)), contentPadding = PaddingValues(1.dp), shape = RoundedCornerShape(14.dp)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(13.dp)).background(Rainbow), contentAlignment = Alignment.Center) { Text("▶  START CHECK", color = Color(0xFF101014), fontWeight = FontWeight.Black, letterSpacing = 1.sp) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                SmallAction("PAUSE") { if (running) paused = true }
                SmallAction("RESUME") { if (running) paused = false }
                SmallAction("STOP") { running = false; paused = false; notice = "Processing stopped." }
                SmallAction("CLEAR") { input = ""; queue = emptyList(); index = 0; running = false; paused = false; db.clear(); results = emptyList(); notice = "Input and saved results cleared." }
            }
            Spacer(Modifier.height(10.dp))
            Text(notice, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
            Spacer(Modifier.height(12.dp))
            Text("DASHBOARD", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Stat("TOTAL", results.size.toString(), Color.White, Modifier.weight(1f))
                Stat("AVAILABLE", available.toString(), Color(0xFF55E69B), Modifier.weight(1f))
                Stat("TAKEN", taken.toString(), Color(0xFFFF6578), Modifier.weight(1f))
                Stat("UNKNOWN", unknown.toString(), Color(0xFFB5B5C5), Modifier.weight(1f))
            }
            Spacer(Modifier.height(7.dp))
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("INVALID  $invalid", color = Color(0xFFFFB45C), fontSize = 11.sp)
                Text("PROCESSED  $processed / ${queue.size}", color = Muted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(5.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF292934))) {
                Box(Modifier.fillMaxWidth(if (queue.isEmpty()) 0f else processed.toFloat() / queue.size).fillMaxHeight().background(Rainbow))
            }
            Spacer(Modifier.height(13.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("RESULTS", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                SmallAction("COPY AVAILABLE") { copy(context, results.filter { it.status == "AVAILABLE" }.joinToString("\n") { it.username }) }
            }
            Spacer(Modifier.height(8.dp))
            BasicTextField(search, { search = it }, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).padding(11.dp), textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp), decorationBox = { inner -> if (search.isEmpty()) Text("Search usernames...", color = Muted, fontSize = 13.sp); inner() })
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("ALL", "TAKEN", "AVAILABLE", "UNKNOWN", "INVALID").forEach { f ->
                    val selected = filter == f
                    Text(f, color = if (selected) Color.Black else Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (selected) Color(0xFFB98AFF) else Panel).clickable { filter = f }.padding(horizontal = 8.dp, vertical = 8.dp))
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SmallAction("COPY TAKEN") { copy(context, results.filter { it.status == "TAKEN" }.joinToString("\n") { it.username }) }
                SmallAction("COPY ALL") { copy(context, results.joinToString("\n") { "${it.username},${it.status}" }) }
                SmallAction("EXPORT CSV") { exportLauncher.launch("ogu-results.csv") }
                SmallAction("EXPORT TXT") { exportTxtLauncher.launch("ogu-results.txt") }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filtered, key = { it.username }) { entry ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).padding(horizontal = 11.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.username, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(entry.status, color = statusColor(entry.status), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (filtered.isEmpty()) item { Text("No results yet.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp)) }
            }
            Text("Made by Zgu  •  Local history is not an availability database", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp))
        }
    }
}

@Composable private fun SmallAction(label: String, onClick: () -> Unit) {
    Text(label, color = Color(0xFFD4C6F5), fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF211D2B)).clickable { onClick() }.padding(horizontal = 9.dp, vertical = 9.dp))
}

@Composable private fun Stat(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(11.dp)).background(Panel).padding(9.dp)) {
        Text(label, color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        Text(value, color = color, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
    }
}

private fun statusColor(status: String) = when (status) {
    "AVAILABLE" -> Color(0xFF55E69B)
    "TAKEN" -> Color(0xFFFF6578)
    "INVALID" -> Color(0xFFFFB45C)
    else -> Color(0xFFB5B5C5)
}

// Format screening only. This function does not query Discord or establish availability.
private fun isValidDiscordUsername(value: String): Boolean {
    if (value.length !in 2..32) return false
    if (!value.matches(Regex("[a-z0-9_.]+"))) return false
    if (value.startsWith('.') || value.endsWith('.') || ".." in value) return false
    return true
}

private fun copy(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("OGU results", text))
    Toast.makeText(context, if (text.isBlank()) "No matching usernames." else "Copied to clipboard.", Toast.LENGTH_SHORT).show()
}

private fun writeExport(context: Context, uri: Uri, entries: List<Entry>, csv: Boolean) {
    runCatching {
        context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { out ->
            if (csv) out.appendLine("username,status,verified_at")
            entries.forEach { e -> if (csv) out.appendLine("\"${e.username.replace("\"", "\"\"")}\",${e.status},${e.checkedAt}") else out.appendLine("${e.username}\t${e.status}\t${e.checkedAt}") }
        }
    }.onSuccess { Toast.makeText(context, "Export saved.", Toast.LENGTH_SHORT).show() }
        .onFailure { Toast.makeText(context, "Export failed.", Toast.LENGTH_SHORT).show() }
}
