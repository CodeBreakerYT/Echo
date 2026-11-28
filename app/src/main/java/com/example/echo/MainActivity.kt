package com.example.echo

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.echo.audio.RecState
import com.example.echo.data.RecordingEntity
import com.example.echo.data.Settings
import com.example.echo.scene.RoomActivity
import com.example.echo.scene.RoomScene
import com.example.echo.scene.RoomThemes
import com.example.echo.ui.*
import com.example.echo.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EchoApp
        setContent { EchoTheme { EchoRoot(app) } }
    }

    override fun onStop() {
        super.onStop()
        // never keep recording while the app is in the background
        (application as EchoApp).recorder.let { r -> if (r.ui.value.state == RecState.Recording) r.pause() }
    }
}

private enum class Sheet { Music, Memory, Profile }

@Composable
fun EchoRoot(app: EchoApp) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by app.prefs.settings.collectAsState(initial = Settings())
    val pl by app.player.ui.collectAsState()
    val rec by app.recorder.ui.collectAsState()
    val tracks by app.db.dao().tracks().collectAsState(emptyList())
    val recordings by app.db.dao().recordings().collectAsState(emptyList())
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    val cur = panel?.let { Sheet.valueOf(it) }
    val snack = remember { SnackbarHostState() }
    var bubble by remember { mutableStateOf<String?>(null) }
    var bubbleKey by remember { mutableIntStateOf(0) }
    var tapCount by remember { mutableIntStateOf(0) }
    var micDenied by remember { mutableStateOf(false) }
    fun say(m: String) { bubble = m; bubbleKey++ }
    fun toast(m: String) { scope.launch { snack.showSnackbar(m) } }
    val theme = RoomThemes[settings.theme.coerceIn(0, RoomThemes.lastIndex)]

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val n = importTracks(ctx, app.db.dao(), uris)
            toast(if (n > 0) "Imported $n track(s)" else "Already in your library")
            if (n > 0) say("New music! Press play and I'll dance.")
        }
    }

    var extracting by remember { mutableStateOf<Float?>(null) }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val name = ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i)?.substringBeforeLast('.') else null
            } ?: "Video"
            val out = java.io.File(ctx.filesDir, "extracted/${name.replace(Regex("[^A-Za-z0-9 _-]"), "_")}_${System.currentTimeMillis()}.wav")
            extracting = 0f
            try {
                val dur = com.example.echo.audio.AudioExtractor.extractToWav(ctx, uri, out) { p -> extracting = p }
                app.db.dao().insertTrack(com.example.echo.data.TrackEntity(android.net.Uri.fromFile(out).toString(), "$name (from video)", "Extracted from video", dur, System.currentTimeMillis()))
                toast("Song extracted — find it in your tracks")
                say("Got it! I pulled the song out of that video.")
            } catch (e: Exception) { toast("Could not extract audio: ${e.message}") }
            extracting = null
        }
    }

    fun beginRec() {
        if (pl.isPlaying) app.player.pauseNow()
        if (!app.recorder.start()) toast("Could not open the microphone.")
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) { micDenied = false; beginRec() } else { micDenied = true; toast("Microphone permission is needed to record.") } }
    fun toggleRec() {
        if (rec.state == RecState.Idle) {
            panel = null
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) beginRec() else micPerm.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            val r = app.recorder.stop() ?: return
            scope.launch {
                val stamp = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                app.db.dao().insertRecording(RecordingEntity(title = "Recording $stamp", path = r.file.absolutePath, createdAt = System.currentTimeMillis(), durationMs = r.durationMs))
            }
        }
    }

    // ---- gamification: XP from listening, plays and recordings ----
    val xp = (tracks.sumOf { it.totalListenedMs } / 60_000L * 10 + tracks.sumOf { it.plays } * 5 + recordings.size * 25).toInt()
    val level = (sqrt(xp / 20f)).toInt() + 1
    val base = 20 * (level - 1) * (level - 1); val next = 20 * level * level
    var lastLevel by remember { mutableIntStateOf(-1) }
    LaunchedEffect(level) { if (lastLevel in 1 until level) say("Level up! You reached Cosmic Lv $level ✦"); lastLevel = level }

    // Companion dialogue is tied to real activity, never random.
    // soothing background music on launch (unless disabled, or something is already loaded)
    LaunchedEffect(Unit) {
        val s0 = app.prefs.settings.first()
        app.player.bgEnabled = s0.bgMusic
        if (s0.bgMusic && !app.player.ui.value.hasMedia && app.recorder.ui.value.state == RecState.Idle) app.player.playBackground()
    }
    var lastUri by remember { mutableStateOf("") }
    LaunchedEffect(pl.uri, pl.isPlaying) {
        if (pl.isPlaying && pl.uri != lastUri && !pl.isBackground) { lastUri = pl.uri; say(if (pl.isRecordingPlayback) "Playing your recording: ${pl.title}" else "Now playing: ${pl.title}") }
    }
    var wasRec by remember { mutableStateOf(false) }
    LaunchedEffect(rec.state) {
        if (rec.state == RecState.Recording && !wasRec) say("Recording started — I'm listening.")
        if (rec.state == RecState.Idle && wasRec) say("Saved to your Memory!")
        wasRec = rec.state != RecState.Idle
    }
    LaunchedEffect(bubbleKey) { if (bubble != null) { delay(3500); bubble = null } }
    val idleLines = listOf("Welcome back to your cosmos.", "Import a track and I'll dance for you.", "Tap the speakers to play or pause.", "Drag to look around, pinch to zoom.")
    val playLines = listOf("Feel that groove?", "This is a good one.", "Turn it up!")
    fun onCharTap() {
        tapCount++
        say(when {
            rec.state != RecState.Idle -> "Shh… I'm listening."
            pl.isPlaying -> playLines[tapCount % playLines.size]
            else -> idleLines[tapCount % idleLines.size]
        })
    }
    BackHandler(enabled = cur != null) { panel = null }

    Box(Modifier.fillMaxSize().background(Navy)) {
        RoomScene(
            analyzer = app.analyzer, settings = settings,
            activity = RoomActivity(pl.isPlaying, rec.state == RecState.Recording),
            tapSignal = tapCount,
            onCharacterTap = { onCharTap() },
            onSpeakerTap = { if (pl.hasMedia) app.player.toggle() else if (tracks.isNotEmpty()) app.player.playTracks(tracks, 0) else say("No music yet — open the music panel to import."); tapCount++ },
            modifier = Modifier.fillMaxSize(),
        )
        CosmicLayer(app.analyzer, if (rec.state != RecState.Idle) 2 else if (pl.isPlaying) 1 else 0, theme.a, theme.b, Modifier.fillMaxSize())

        Box(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
            // ---- top: level (left) · rec timer (centre) · profile (right) ----
            Row(Modifier.align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically) {
                LevelChip(level, (xp - base).toFloat() / (next - base), xp)
            }
            Box(Modifier.align(Alignment.TopEnd)) { DockButton(K.Person, "Profile", cur == Sheet.Profile) { panel = if (cur == Sheet.Profile) null else Sheet.Profile.name } }
            extracting?.let { p ->
                Glass(Modifier.align(Alignment.Center).widthIn(max = 280.dp)) {
                    Text("Extracting audio…  ${(p * 100).toInt()}%", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp)); LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth())
                }
            }
            Column(Modifier.align(Alignment.TopCenter).padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rec.state != RecState.Idle) {
                    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xDD15153A)).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(if (rec.state == RecState.Recording) Rose else Color.Gray); Spacer(Modifier.width(8.dp))
                        Text((if (rec.state == RecState.Recording) "REC " else "PAUSED ") + fmt(rec.ms), fontWeight = FontWeight.Bold)
                    }
                }
                if (bubble != null) Glass(Modifier.widthIn(max = 300.dp)) { Text(bubble!!, fontWeight = FontWeight.Medium) }
            }

            // ---- bottom: floating mini player + dock ----
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cur == null && rec.state != RecState.Idle) {
                    FilledTonalButton(onClick = { if (rec.state == RecState.Recording) app.recorder.pause() else app.recorder.resume() }) {
                        Ic(if (rec.state == RecState.Recording) K.Pause else K.Play, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(if (rec.state == RecState.Recording) "Pause" else "Resume")
                    }
                }
                if (cur == null && pl.hasMedia && rec.state == RecState.Idle) {
                    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xDD15153A)).border(1.dp, GlowBrush, RoundedCornerShape(50)).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(pl.title, Modifier.widthIn(max = 130.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        IconButton({ app.player.prev() }) { Ic(K.Prev, "Previous") }
                        IconButton({ app.player.toggle() }) { Ic(if (pl.isPlaying) K.Pause else K.Play, if (pl.isPlaying) "Pause" else "Play") }
                        IconButton({ app.player.next() }) { Ic(K.Next, "Next") }
                    }
                }
                Row(
                    Modifier.clip(RoundedCornerShape(40.dp)).background(Color(0x99090920)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(40.dp)).padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    DockButton(K.Note, "Music", cur == Sheet.Music) { panel = if (cur == Sheet.Music) null else Sheet.Music.name }
                    RecordOrb(rec.state != RecState.Idle, app.analyzer.rms) { toggleRec() }
                    DockButton(K.Memory, "Memory", cur == Sheet.Memory) { panel = if (cur == Sheet.Memory) null else Sheet.Memory.name }
                }
            }
        }

        // ---- floating panels ----
        AnimatedVisibility(cur != null, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0x66000010)).clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { panel = null })
        }
        AnimatedVisibility(
            cur != null, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it / 2 } + fadeIn(), exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            Box(
                Modifier.systemBarsPadding().padding(start = 10.dp, end = 10.dp, bottom = 128.dp).fillMaxWidth().fillMaxHeight(.66f)
                    .clip(RoundedCornerShape(30.dp)).background(Color(0xF00D0D2B)).border(1.dp, GlowBrush, RoundedCornerShape(30.dp)),
            ) {
                when (cur) {
                    Sheet.Music -> MusicScreen(app, tracks, { importer.launch(arrayOf("audio/*")) }, { videoPicker.launch(arrayOf("video/*")) })
                    Sheet.Memory -> LibraryScreen(app, tracks)
                    Sheet.Profile -> ProfileScreen(app, settings, { s ->
                        scope.launch { app.prefs.save(s) }
                        if (s.bgMusic != settings.bgMusic) {
                            app.player.bgEnabled = s.bgMusic
                            if (s.bgMusic && !pl.hasMedia && rec.state == RecState.Idle) app.player.playBackground() else if (!s.bgMusic) app.player.stopBackground()
                        }
                    }) { toast(it) }
                    null -> {}
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(top = 70.dp))
    }
}
