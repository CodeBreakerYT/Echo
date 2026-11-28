package com.example.echo.audio

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.example.echo.data.EchoDao
import com.example.echo.data.TrackEntity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class PlayerUi(
    val uri: String = "",
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val posMs: Long = 0,
    val durMs: Long = 0,
    val index: Int = 0,
    val count: Int = 0,
    val isRecordingPlayback: Boolean = false,
    val isBackground: Boolean = false,
) { val hasMedia get() = uri.isNotEmpty() }

@OptIn(UnstableApi::class)
private class TapProcessor(val analyzer: Analyzer) : BaseAudioProcessor() {
    private var pcm16 = false
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        pcm16 = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT
        return inputAudioFormat
    }
    override fun queueInput(inputBuffer: ByteBuffer) {
        val rem = inputBuffer.remaining()
        if (rem == 0) return
        if (pcm16) {
            val d = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            analyzer.feed(d.asShortBuffer(), inputAudioFormat.channelCount, inputAudioFormat.sampleRate)
        }
        val out = replaceOutputBuffer(rem)
        out.put(inputBuffer); out.flip()
    }
}

/** Media3 player wrapper: queue handling, PCM tap for analysis and listening-history bookkeeping. */
@OptIn(UnstableApi::class)
class PlayerController(private val ctx: Context, private val dao: EchoDao, analyzer: Analyzer) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val tap = TapProcessor(analyzer)

    val player: ExoPlayer = ExoPlayer.Builder(ctx, object : DefaultRenderersFactory(ctx) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf<AudioProcessor>(tap))
                // large AudioTrack buffer: keeps sound smooth while the 3D scene is busy rendering
                .setAudioTrackBufferSizeProvider(
                    androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                        .setMinPcmBufferDurationUs(800_000).setMaxPcmBufferDurationUs(2_000_000).setPcmBufferMultiplicationFactor(8).build())
                .build()
    }).build()

    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui

    var bgEnabled = true
    private var curUri: String? = null   // music track tracked for history (null for recordings)
    private var playStart = 0L
    private var counted = false

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) { playStart = System.currentTimeMillis(); countPlay() } else flush()
                publish()
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                flush()
                val ex = mediaItem?.mediaMetadata?.extras
                curUri = if (ex?.getBoolean("rec") == true || ex?.getBoolean("bg") == true) null else mediaItem?.mediaId
                counted = false
                if (player.isPlaying) { playStart = System.currentTimeMillis(); countPlay() }
                publish()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                // when the queue or a recording finishes, fall back to the calm background loop
                if (playbackState == Player.STATE_ENDED && bgEnabled) playBackground()
                publish()
            }
            override fun onPlayerError(error: PlaybackException) { publish() }
        })
        scope.launch { while (true) { if (player.isPlaying) publish(); delay(200) } }
    }

    private fun countPlay() {
        val u = curUri ?: return
        if (!counted) { counted = true; scope.launch(Dispatchers.IO) { dao.registerPlay(u, System.currentTimeMillis()) } }
    }

    private fun flush() {
        val u = curUri ?: return
        if (playStart == 0L) return
        val startedAt = playStart
        val ms = System.currentTimeMillis() - playStart
        playStart = 0L
        if (ms > 0) scope.launch(Dispatchers.IO) {
            dao.addListened(u, ms)
            if (ms >= 1000) dao.insertEvent(com.example.echo.data.PlayEvent(trackUri = u, playedAt = startedAt, listenedMs = ms))
        }
    }

    private fun publish() {
        val item = player.currentMediaItem
        _ui.value = if (item == null) PlayerUi() else PlayerUi(
            uri = item.mediaId,
            title = item.mediaMetadata.title?.toString() ?: "Unknown",
            artist = item.mediaMetadata.artist?.toString() ?: "",
            isPlaying = player.isPlaying,
            posMs = player.currentPosition.coerceAtLeast(0),
            durMs = player.duration.takeIf { it > 0 } ?: 0,
            index = player.currentMediaItemIndex,
            count = player.mediaItemCount,
            isRecordingPlayback = item.mediaMetadata.extras?.getBoolean("rec") == true,
            isBackground = item.mediaMetadata.extras?.getBoolean("bg") == true,
        )
    }

    private fun item(t: TrackEntity) = MediaItem.Builder().setMediaId(t.uri).setUri(Uri.parse(t.uri))
        .setMediaMetadata(MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).build()).build()

    fun playTracks(list: List<TrackEntity>, index: Int) {
        if (list.isEmpty()) return
        player.repeatMode = Player.REPEAT_MODE_OFF; player.volume = 1f
        player.setMediaItems(list.map(::item), index.coerceIn(list.indices), 0)
        player.prepare(); player.play()
    }

    fun playRecording(path: String, title: String) {
        val extras = android.os.Bundle().apply { putBoolean("rec", true) }
        val mi = MediaItem.Builder().setMediaId(path).setUri(Uri.fromFile(java.io.File(path)))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist("My recording").setExtras(extras).build()).build()
        player.repeatMode = Player.REPEAT_MODE_OFF; player.volume = 1f
        player.setMediaItem(mi); player.prepare(); player.play()
    }

    /** Soothing bundled ambient loop; plays until the user picks something else. */
    fun playBackground() {
        val extras = android.os.Bundle().apply { putBoolean("bg", true) }
        val mi = MediaItem.Builder().setMediaId("bg_ambient").setUri(Uri.parse("android.resource://${ctx.packageName}/${com.example.echo.R.raw.ambient_calm}"))
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Calm Cosmos").setArtist("EchoSoul ambient").setExtras(extras).build()).build()
        player.repeatMode = Player.REPEAT_MODE_ALL; player.volume = .7f
        player.setMediaItem(mi); player.prepare(); player.play()
    }

    fun stopBackground() { if (ui.value.isBackground) { player.stop(); player.clearMediaItems(); publish() } }

    fun toggle() {
        if (player.mediaItemCount == 0) return
        if (player.isPlaying) player.pause() else { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.play() }
    }
    fun pauseNow() = player.pause()
    fun next() { if (player.hasNextMediaItem()) player.seekToNextMediaItem() }
    fun prev() { if (player.currentPosition > 3000 || !player.hasPreviousMediaItem()) player.seekTo(0) else player.seekToPreviousMediaItem() }
    fun seek(ms: Long) { player.seekTo(ms); publish() }
    fun stopIfPlaying(path: String) { if (player.currentMediaItem?.mediaId == path) { player.stop(); player.clearMediaItems(); publish() } }
}
