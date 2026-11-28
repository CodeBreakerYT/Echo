package com.example.echo.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Pulls the audio track out of a video (or any media file) and decodes it to a 16-bit WAV, fully on-device. */
object AudioExtractor {
    /** @return duration of the extracted audio in ms. Throws if the file has no decodable audio track. */
    suspend fun extractToWav(ctx: Context, src: Uri, out: File, onProgress: (Float) -> Unit): Long = withContext(Dispatchers.IO) {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, src, null)
        var idx = -1; var fmt: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { idx = i; fmt = f; break }
        }
        require(idx >= 0 && fmt != null) { "No audio track found in this file" }
        ex.selectTrack(idx)
        val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0); codec.start()
        out.parentFile?.mkdirs()
        val raf = RandomAccessFile(out, "rw"); raf.setLength(0); raf.write(ByteArray(44))
        var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val info = MediaCodec.BufferInfo()
        var inDone = false; var outDone = false; var bytes = 0L
        try {
            while (!outDone) {
                if (!inDone) {
                    val ib = codec.dequeueInputBuffer(10_000)
                    if (ib >= 0) {
                        val buf = codec.getInputBuffer(ib)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) { codec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { codec.queueInputBuffer(ib, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val ob = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    ob >= 0 -> {
                        if (info.size > 0) {
                            val o = codec.getOutputBuffer(ob)!!
                            val arr = ByteArray(info.size); o.position(info.offset); o.get(arr, 0, info.size)
                            raf.write(arr); bytes += info.size
                            if (durUs > 0) onProgress((info.presentationTimeUs.toFloat() / durUs).coerceIn(0f, 1f))
                        }
                        codec.releaseOutputBuffer(ob, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                    }
                    ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val nf = codec.outputFormat; sr = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                }
            }
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()).putInt((36 + bytes).toInt()).put("WAVEfmt ".toByteArray()).putInt(16)
                .putShort(1).putShort(ch.toShort()).putInt(sr).putInt(sr * ch * 2).putShort((ch * 2).toShort()).putShort(16)
                .put("data".toByteArray()).putInt(bytes.toInt())
            raf.seek(0); raf.write(h.array())
        } finally {
            raf.close(); codec.stop(); codec.release(); ex.release()
        }
        onProgress(1f)
        bytes * 1000 / (sr.toLong() * ch * 2)
    }
}
