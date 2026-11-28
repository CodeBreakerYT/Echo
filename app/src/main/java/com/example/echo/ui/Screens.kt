package com.example.echo.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.echo.EchoApp
import com.example.echo.audio.RecState
import com.example.echo.data.RecordingEntity
import com.example.echo.data.Settings
import com.example.echo.data.TrackEntity
import com.example.echo.scene.RoomThemes
import com.example.echo.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SeekBar(pos: Long, dur: Long, onSeek: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    Column {
        Slider(
            value = drag ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
            onValueChange = { drag = it },
            onValueChangeFinished = { drag?.let { onSeek((it * dur).toLong()) }; drag = null },
            enabled = dur > 0,
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmt(drag?.let { (it * dur).toLong() } ?: pos), style = MaterialTheme.typography.labelMedium)
            Text(fmt(dur), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun TransportRow(app: EchoApp, isPlaying: Boolean, big: Boolean = true) {
    val s = if (big) 56.dp else 44.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { app.player.prev() }) { Ic(K.Prev, "Previous", Modifier.size(32.dp)) }
        FilledIconButton(onClick = { app.player.toggle() }, Modifier.size(s)) {
            Ic(if (isPlaying) K.Pause else K.Play, if (isPlaying) "Pause" else "Play", Modifier.size(34.dp))
        }
        IconButton(onClick = { app.player.next() }) { Ic(K.Next, "Next", Modifier.size(32.dp)) }
    }
}

// ───────────────────────── Music ─────────────────────────
@Composable
fun MusicScreen(app: EchoApp, tracks: List<TrackEntity>, onImport: () -> Unit, onExtract: () -> Unit) {
    val pl by app.player.ui.collectAsState()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Music", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Glass(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(pl.uri, 84.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(if (pl.hasMedia) pl.title else "Nothing playing", style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (pl.hasMedia) pl.artist.ifBlank { "Unknown artist" } else "Import a track to begin", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SeekBar(pl.posMs, pl.durMs) { app.player.seek(it) }
            TransportRow(app, pl.isPlaying)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Your tracks (${tracks.size})", style = MaterialTheme.typography.titleMedium)
            FilledTonalButton(onClick = onImport) { Ic(K.Add, null); Spacer(Modifier.width(6.dp)); Text("Import audio") }
        }
        TextButton(onClick = onExtract) { Ic(K.Mic, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Extract song from a video") }
        Spacer(Modifier.height(8.dp))
        if (tracks.isEmpty()) {
            Glass(Modifier.fillMaxWidth()) { Text("No tracks yet. Tap “Import audio” and pick files from the device — EchoSoul only tracks music played inside the app.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tracks.size) { i ->
                val t = tracks[i]
                Glass(Modifier.fillMaxWidth().clickable { app.player.playTracks(tracks, i) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Artwork(t.uri, 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text("${t.artist.ifBlank { "Unknown artist" }} · ${fmt(t.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (pl.uri == t.uri) Ic(if (pl.isPlaying) K.Eq else K.Pause, null, tint = Cyan)
                    }
                }
            }
        }
    }
}

// ───────────────────────── Record ─────────────────────────
@Composable
fun RecordScreen(app: EchoApp, onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rec by app.recorder.ui.collectAsState()
    val recordings by app.db.dao().recordings().collectAsState(emptyList())
    var denied by remember { mutableStateOf(false) }

    fun begin() {
        if (app.player.player.isPlaying) app.player.player.pause()
        if (!app.recorder.start()) onMessage("Could not open the microphone.")
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) { denied = false; begin() } else denied = true }

    fun stop() {
        val r = app.recorder.stop() ?: return
        scope.launch {
            val fmt = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            app.db.dao().insertRecording(RecordingEntity(title = "Recording $fmt", path = r.file.absolutePath, createdAt = System.currentTimeMillis(), durationMs = r.durationMs))
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Recording", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Glass(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (rec.state == RecState.Recording) Dot(Rose) else Dot(MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(when (rec.state) { RecState.Idle -> "Ready"; RecState.Recording -> "Recording"; RecState.Paused -> "Paused" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(fmt(rec.ms), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Waveform(rec.wave, Modifier.fillMaxWidth().height(110.dp))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                when (rec.state) {
                    RecState.Idle -> FilledIconButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
                            else perm.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        Modifier.size(72.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Rose),
                    ) { Ic(K.Mic, "Start recording", Modifier.size(36.dp)) }
                    else -> {
                        FilledTonalIconButton(onClick = { if (rec.state == RecState.Recording) app.recorder.pause() else app.recorder.resume() }, Modifier.size(56.dp)) {
                            Ic(if (rec.state == RecState.Recording) K.Pause else K.Play, "Pause or resume")
                        }
                        FilledIconButton(onClick = { stop() }, Modifier.size(72.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Rose)) {
                            Ic(K.Stop, "Stop and save", Modifier.size(36.dp))
                        }
                    }
                }
            }
            if (denied) Text("Microphone permission is required to record. Enable it in system settings.", color = Rose, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text("Recordings are saved privately on this device and appear in your Library (${recordings.size} saved).", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun Waveform(samples: List<Float>, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val n = 90; val w = size.width / n
        for (i in 0 until n) {
            val idx = samples.size - n + i
            val v = if (idx >= 0) samples[idx] else 0f
            val h = (size.height * (0.04f + v.coerceAtMost(1f) * 0.96f))
            drawRoundRect(
                brush = GlowBrush, topLeft = Offset(i * w + w * .15f, (size.height - h) / 2f),
                size = Size(w * .7f, h), cornerRadius = CornerRadius(w / 2f),
            )
        }
    }
}

// ───────────────────────── Library ─────────────────────────
@Composable
fun LibraryScreen(app: EchoApp, tracks: List<TrackEntity>) {
    val scope = rememberCoroutineScope()
    val recordings by app.db.dao().recordings().collectAsState(emptyList())
    val events by app.db.dao().events().collectAsState(emptyList())
    val pl by app.player.ui.collectAsState()
    var section by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableIntStateOf(0) }   // 0 newest, 1 title, 2 plays/duration
    var range by remember { mutableIntStateOf(0) }  // 0 all, 1 today, 2 week
    var detailTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var detailRec by remember { mutableStateOf<RecordingEntity?>(null) }
    val now = System.currentTimeMillis()
    val cutoff = when (range) { 1 -> now - 86_400_000L; 2 -> now - 7 * 86_400_000L; else -> 0L }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Memory", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Listening history", "My recordings").forEachIndexed { i, l ->
                SegmentedButton(selected = section == i, onClick = { section = i }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
            }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
            placeholder = { Text("Search") }, leadingIcon = { Ic(K.Search, null) })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Newest", "Title", if (section == 0) "Most played" else "Longest").forEachIndexed { i, l -> FilterChip(sort == i, { sort = i }, { Text(l) }) }
            Spacer(Modifier.width(8.dp))
            listOf("All time", "Today", "7 days").forEachIndexed { i, l -> FilterChip(range == i, { range = i }, { Text(l) }) }
        }
        if (section == 0) {
            val list = tracks.filter { it.plays > 0 && it.lastPlayedAt >= cutoff && (query.isBlank() || it.title.contains(query, true) || it.artist.contains(query, true)) }
                .let { l -> when (sort) { 1 -> l.sortedBy { it.title.lowercase() }; 2 -> l.sortedByDescending { it.plays }; else -> l.sortedByDescending { it.lastPlayedAt } } }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { ListeningInsights(tracks, events) }
                if (list.isEmpty()) item { Glass(Modifier.fillMaxWidth()) { Text("Nothing here yet. Tracks you play inside EchoSoul show up in this history.", color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                items(list.size) { i ->
                    val t = list[i]
                    Glass(Modifier.fillMaxWidth().clickable { detailTrack = t }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Artwork(t.uri, 52.dp); Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text("${fmtDate(t.lastPlayedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${t.plays} ${if (t.plays == 1) "play" else "plays"} · ${fmt(t.totalListenedMs)} listened", style = MaterialTheme.typography.bodySmall, color = Cyan)
                            }
                            IconButton(onClick = { app.player.playTracks(tracks, tracks.indexOf(t)) }) { Ic(K.Play, "Play") }
                        }
                    }
                }
            }
        } else {
            val list = recordings.filter { it.createdAt >= cutoff && (query.isBlank() || it.title.contains(query, true) || it.tags.contains(query, true) || it.notes.contains(query, true)) }
                .let { l -> when (sort) { 1 -> l.sortedBy { it.title.lowercase() }; 2 -> l.sortedByDescending { it.durationMs }; else -> l.sortedByDescending { it.createdAt } } }
            if (list.isEmpty()) Glass(Modifier.fillMaxWidth()) { Text("No recordings match. Use the Record tab to capture a sound.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list.size) { i ->
                    val r = list[i]
                    val playing = pl.uri == r.path && pl.isPlaying
                    Glass(Modifier.fillMaxWidth().clickable { detailRec = r }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text("${fmtDate(r.createdAt)} · ${fmt(r.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (r.tags.isNotBlank()) Text(r.tags.split(",").filter { it.isNotBlank() }.joinToString("  ") { "#" + it.trim() }, style = MaterialTheme.typography.bodySmall, color = Violet)
                                if (r.notes.isNotBlank()) Text(r.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { if (playing) app.player.toggle() else app.player.playRecording(r.path, r.title) }) {
                                Ic(if (playing) K.Pause else K.Play, "Play recording")
                            }
                        }
                    }
                }
            }
        }
    }

    detailTrack?.let { t ->
        AlertDialog(onDismissRequest = { detailTrack = null }, confirmButton = { TextButton({ detailTrack = null }) { Text("Close") } },
            dismissButton = { TextButton({ scope.launch { app.db.dao().deleteTrack(t.uri) }; detailTrack = null }) { Text("Remove from library", color = Rose) } },
            title = { Text(t.title) },
            text = { Column { Text("Artist: ${t.artist.ifBlank { "Unknown" }}"); Text("Length: ${fmt(t.durationMs)}"); Text("Plays: ${t.plays}"); Text("Listened: ${fmt(t.totalListenedMs)}")
                Text("Last played: ${if (t.lastPlayedAt > 0) fmtDate(t.lastPlayedAt) else "never"}"); Text("Added: ${fmtDate(t.addedAt)}") } })
    }
    detailRec?.let { r ->
        var title by remember(r.id) { mutableStateOf(r.title) }
        var tags by remember(r.id) { mutableStateOf(r.tags) }
        var notes by remember(r.id) { mutableStateOf(r.notes) }
        AlertDialog(onDismissRequest = { detailRec = null },
            title = { Text("Recording details") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${fmtDate(r.createdAt)} · ${fmt(r.durationMs)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
                    OutlinedTextField(notes, { notes = it }, label = { Text("Notes") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ app.player.playRecording(r.path, title) }) { Ic(K.Play, null); Text("Play") }
                        TextButton({ app.player.stopIfPlaying(r.path); scope.launch { File(r.path).delete(); app.db.dao().deleteRecording(r) }; detailRec = null }) { Text("Delete", color = Rose) }
                    }
                }
            },
            confirmButton = { TextButton({ scope.launch { app.db.dao().updateRecording(r.copy(title = title.ifBlank { r.title }, tags = tags, notes = notes)) }; detailRec = null }) { Text("Save") } },
            dismissButton = { TextButton({ detailRec = null }) { Text("Cancel") } })
    }
}

// ───────────────────────── Profile ─────────────────────────
@Composable
fun ProfileScreen(app: EchoApp, settings: Settings, onChange: (Settings) -> Unit, onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val dir = File(ctx.filesDir, "characters").apply { mkdirs() }
                val out = File(dir, "custom_${System.currentTimeMillis()}.glb")
                ctx.contentResolver.openInputStream(uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
                dir.listFiles()?.filter { it != out }?.forEach { it.delete() }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onChange(settings.copy(customModel = out.absolutePath)); onMessage("Character model imported.") }
            } catch (e: Exception) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onMessage("Could not import that model.") } }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Profile & settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Glass(Modifier.fillMaxWidth()) {
            Text("Companion", style = MaterialTheme.typography.titleMedium)
            Text(if (settings.customModel.isEmpty()) "Current: Shroomper (bundled pink GLB with headphones)" else "Current: custom GLB", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ picker.launch(arrayOf("*/*")) }) { Text("Choose model (.glb)") }
                if (settings.customModel.isNotEmpty()) TextButton({ onChange(settings.copy(customModel = "")) }) { Text("Use default") }
            }
            Spacer(Modifier.height(8.dp))
            Text("Animation intensity: ${(settings.animIntensity * 100).toInt()}%")
            Slider(settings.animIntensity, { onChange(settings.copy(animIntensity = it)) }, valueRange = 0f..2f)
            SettingSwitch("Idle animation", settings.idleAnim) { onChange(settings.copy(idleAnim = it)) }
            SettingSwitch("React to music", settings.musicReactions) { onChange(settings.copy(musicReactions = it)) }
            SettingSwitch("Calm background music", settings.bgMusic) { onChange(settings.copy(bgMusic = it)) }
        }
        Glass(Modifier.fillMaxWidth()) {
            Text("Room theme", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoomThemes.forEachIndexed { i, t -> FilterChip(settings.theme == i, { onChange(settings.copy(theme = i)) }, { Text(t.name) }) }
            }
        }
        Glass(Modifier.fillMaxWidth()) {
            Text("About", style = MaterialTheme.typography.titleMedium)
            Text("EchoSoul works fully offline. Audio analysis runs on-device, recording only starts when you press the mic button, and only music played inside EchoSoul is tracked.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingSwitch(label: String, v: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(v, onChange)
    }
}


private fun fmtLong(ms: Long): String {
    val m = ms / 60000; val sec = (ms / 1000) % 60
    return if (m >= 60) "${m / 60}h ${m % 60}m" else if (m > 0) "${m}m ${sec}s" else "${sec}s"
}

@Composable
private fun StatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, color = Cyan)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Everything EchoSoul knows about what the user listened to (only audio played inside the app). */
@Composable
fun ListeningInsights(tracks: List<TrackEntity>, events: List<com.example.echo.data.PlayEvent>) {
    val cal = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
    val todayStart = cal.timeInMillis; val day = 86_400_000L
    val total = events.sumOf { it.listenedMs }
    val today = events.filter { it.playedAt >= todayStart }.sumOf { it.listenedMs }
    val perDay = (6 downTo 0).map { d -> val st = todayStart - d * day; events.filter { it.playedAt >= st && it.playedAt < st + day }.sumOf { it.listenedMs } }
    val labels = (6 downTo 0).map { d -> java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()).format(java.util.Date(todayStart - d * day)).take(2) }
    val byTrack = events.groupBy { it.trackUri }.mapValues { e -> e.value.sumOf { it.listenedMs } }
    val top = byTrack.maxByOrNull { it.value }
    val titleOf = { uri: String -> tracks.firstOrNull { it.uri == uri }?.title ?: "Removed track" }
    Glass(Modifier.fillMaxWidth()) {
        Text("Your listening", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatChip("Total", fmtLong(total), Modifier.weight(1f)); StatChip("Today", fmtLong(today), Modifier.weight(1f))
            StatChip("Sessions", events.size.toString(), Modifier.weight(1f)); StatChip("Tracks", byTrack.size.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        val mx = (perDay.maxOrNull() ?: 0L).coerceAtLeast(1L)
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val w = size.width / 7f
            perDay.forEachIndexed { i, v ->
                val h = size.height * (0.06f + 0.94f * v / mx)
                drawRoundRect(brush = GlowBrush, topLeft = Offset(i * w + w * .2f, size.height - h), size = Size(w * .6f, h), cornerRadius = CornerRadius(w * .15f))
            }
        }
        Row(Modifier.fillMaxWidth()) { labels.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        top?.let { Spacer(Modifier.height(6.dp)); Text("Most listened: ${titleOf(it.key)} · ${fmtLong(it.value)}", style = MaterialTheme.typography.bodySmall, color = Violet) }
    }
    if (events.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Glass(Modifier.fillMaxWidth()) {
            Text("Recent listens", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            events.take(6).forEach { e ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(titleOf(e.trackUri), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(fmtDate(e.playedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(fmtLong(e.listenedMs), style = MaterialTheme.typography.labelLarge, color = Cyan)
                }
            }
        }
    }
}
