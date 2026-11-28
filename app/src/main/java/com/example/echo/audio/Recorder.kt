package com.example.echo.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class RecState { Idle, Recording, Paused }
data class RecUi(val state: RecState = RecState.Idle, val ms: Long = 0, val wave: List<Float> = emptyList())
data class RecResult(val file: File, val durationMs: Long)

/** Records WAV (16-bit mono) via AudioRecord. Only ever starts from an explicit user action. */
class Recorder(private val dir: File, private val analyzer: Analyzer) {
    private val _ui = MutableStateFlow(RecUi())
    val ui: StateFlow<RecUi> = _ui
    @Volatile private var state = RecState.Idle
    private var thread: Thread? = null
    private var file: File? = null
    @Volatile private var bytes = 0L
    private val rate = 44100

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (state != RecState.Idle) return false
        dir.mkdirs()
        val f = File(dir, "rec_${System.currentTimeMillis()}.wav"); file = f
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192) * 2)
        } catch (e: Exception) { return false }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        bytes = 0; state = RecState.Recording
        _ui.value = RecUi(RecState.Recording)
        thread = Thread {
            val raf = RandomAccessFile(f, "rw"); raf.setLength(0); raf.write(ByteArray(44))
            val buf = ShortArray(2048); val wave = ArrayDeque<Float>()
            rec.startRecording()
            while (state != RecState.Idle) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                analyzer.feed(buf, n, rate)
                if (state == RecState.Recording) {
                    val bb = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                    var pk = 0f
                    for (i in 0 until n) { bb.putShort(buf[i]); pk = maxOf(pk, Math.abs(buf[i].toInt()) / 32768f) }
                    raf.write(bb.array()); bytes += n * 2
                    wave.addLast(pk); while (wave.size > 90) wave.removeFirst()
                    _ui.value = RecUi(state, bytes * 1000 / (rate * 2), wave.toList())
                }
            }
            rec.stop(); rec.release()
            val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            hdr.put("RIFF".toByteArray()).putInt((36 + bytes).toInt()).put("WAVEfmt ".toByteArray()).putInt(16)
                .putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
                .put("data".toByteArray()).putInt(bytes.toInt())
            raf.seek(0); raf.write(hdr.array()); raf.close()
        }.also { it.start() }
        return true
    }

    fun pause() { if (state == RecState.Recording) { state = RecState.Paused; _ui.value = _ui.value.copy(state = RecState.Paused) } }
    fun resume() { if (state == RecState.Paused) { state = RecState.Recording; _ui.value = _ui.value.copy(state = RecState.Recording) } }

    fun stop(): RecResult? {
        if (state == RecState.Idle) return null
        state = RecState.Idle
        thread?.join(2000); thread = null
        val d = bytes * 1000 / (rate * 2)
        _ui.value = RecUi()
        return file?.let { RecResult(it, d) }
    }
}
