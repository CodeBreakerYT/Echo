package com.example.echo.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.echo.data.EchoDao
import com.example.echo.data.TrackEntity
import com.example.echo.ui.theme.Cyan
import com.example.echo.ui.theme.Violet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

fun fmt(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }
fun fmtDate(t: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(t))

val GlowBrush = Brush.linearGradient(listOf(Violet, Cyan))

@Composable
fun Glass(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = .82f))
            .border(1.dp, Brush.linearGradient(listOf(Violet.copy(.55f), Cyan.copy(.35f))), RoundedCornerShape(22.dp))
            .padding(14.dp),
        content = content,
    )
}

private val artCache = HashMap<String, android.graphics.Bitmap?>()

@Composable
fun Artwork(uri: String, size: Dp, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(artCache[uri], uri) {
        if (uri.startsWith("/") || uri.isEmpty()) return@produceState
        if (artCache.containsKey(uri)) { value = artCache[uri]; return@produceState }
        value = withContext(Dispatchers.IO) {
            try {
                val r = MediaMetadataRetriever(); r.setDataSource(ctx, Uri.parse(uri))
                val b = r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                r.release(); b
            } catch (e: Exception) { null }
        }.also { artCache[uri] = it }
    }
    Box(
        modifier.size(size).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Violet.copy(.5f), Cyan.copy(.5f)))),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Ic(K.Note, null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(size / 2))
    }
}

suspend fun importTracks(ctx: Context, dao: EchoDao, uris: List<Uri>): Int = withContext(Dispatchers.IO) {
    var added = 0
    for (u in uris) {
        try {
            ctx.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        var title: String? = null; var artist = ""; var dur = 0L
        try {
            val r = MediaMetadataRetriever(); r.setDataSource(ctx, u)
            title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
            dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            r.release()
        } catch (_: Exception) {}
        if (title.isNullOrBlank()) {
            title = ctx.contentResolver.query(u, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i)?.substringBeforeLast('.') else null
            } ?: "Untitled"
        }
        if (dao.insertTrack(TrackEntity(u.toString(), title, artist, dur, System.currentTimeMillis())) != -1L) added++
    }
    added
}

@Composable
fun Dot(color: androidx.compose.ui.graphics.Color, size: Dp = 10.dp) =
    Box(Modifier.size(size).clip(CircleShape).background(color))
