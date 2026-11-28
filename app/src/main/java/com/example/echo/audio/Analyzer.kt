package com.example.echo.audio

import java.nio.ShortBuffer
import kotlin.math.*

/** Local FFT based analysis shared by playback (PCM tap) and recording. Values are 0..1. */
class Analyzer {
    @Volatile var rms = 0f
    @Volatile var bass = 0f
    @Volatile var mid = 0f
    @Volatile var treble = 0f
    @Volatile var beat = 0f
    @Volatile var peak = 0f
    /** Estimated tempo from recent beat intervals (0 = unknown). */
    @Volatile var bpm = 0f
    private val beatTimes = ArrayDeque<Long>()
    val bands = FloatArray(16)
    @Volatile private var lastFeed = 0L

    private val buf = FloatArray(N)
    private var n = 0
    private var bassAvg = 0f
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val win = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }

    fun feed(s: ShortBuffer, channels: Int, sampleRate: Int) {
        lastFeed = System.nanoTime()
        val ch = max(1, channels)
        while (s.remaining() >= ch) {
            var sum = 0f
            repeat(ch) { sum += s.get() }
            buf[n++] = sum / ch / 32768f
            if (n == N) { process(sampleRate); n = 0 }
        }
    }

    fun feed(a: ShortArray, len: Int, sampleRate: Int) = feed(ShortBuffer.wrap(a, 0, len), 1, sampleRate)

    /** Called every UI frame: when no audio arrives the levels fall back to calm. */
    fun tick() {
        if (System.nanoTime() - lastFeed > 150_000_000L) {
            if (System.nanoTime() - lastFeed > 1_500_000_000L) { bpm = 0f; beatTimes.clear() }
            rms *= .9f; bass *= .9f; mid *= .9f; treble *= .9f; beat *= .8f; peak *= .9f
            for (i in bands.indices) bands[i] *= .9f
        }
    }

    private fun process(sr: Int) {
        var sq = 0f; var pk = 0f
        for (i in 0 until N) { val v = buf[i]; sq += v * v; pk = max(pk, abs(v)); re[i] = v * win[i]; im[i] = 0f }
        fft()
        val hz = sr.toFloat() / N
        var b = 0f; var bc = 0; var m = 0f; var mc = 0; var t = 0f; var tc = 0
        for (k in 1 until N / 2) {
            val f = k * hz
            val mag = sqrt(re[k] * re[k] + im[k] * im[k]) / 40f
            when { f < 250 -> { b += mag; bc++ }; f < 4000 -> { m += mag; mc++ }; f < 12000 -> { t += mag; tc++ } }
        }
        fun norm(x: Float) = x.pow(0.55f).coerceIn(0f, 1f)
        val nb = norm(b / max(1, bc) * 3f); val nm = norm(m / max(1, mc) * 4f); val nt = norm(t / max(1, tc) * 8f)
        bass = smooth(bass, nb); mid = smooth(mid, nm); treble = smooth(treble, nt)
        rms = smooth(rms, (sqrt(sq / N) * 2.2f).coerceIn(0f, 1f)); peak = smooth(peak, pk)
        val hit = nb > bassAvg * 1.35f && nb > .15f
        if (hit && beat < .5f) {
            val now = System.nanoTime()
            if (beatTimes.isEmpty() || now - beatTimes.last() > 250_000_000L) {
                beatTimes.addLast(now); while (beatTimes.size > 9) beatTimes.removeFirst()
                if (beatTimes.size >= 4) {
                    val iv = beatTimes.zipWithNext { a, b -> (b - a) / 1e9f }.filter { it in .25f..1.6f }.sorted()
                    if (iv.size >= 3) { var b = 60f / iv[iv.size / 2]; while (b < 60f) b *= 2f; while (b > 190f) b /= 2f; bpm = if (bpm == 0f) b else bpm * .7f + b * .3f }
                }
            }
        }
        beat = if (hit) 1f else beat * .85f
        bassAvg = bassAvg * .95f + nb * .05f
        for (i in bands.indices) {
            val lo = 2.0.pow(i * 0.5).toInt().coerceAtLeast(1)
            val hi = 2.0.pow((i + 1) * 0.5).toInt().coerceAtLeast(lo + 1).coerceAtMost(N / 2)
            var s = 0f
            for (k in lo until hi) s += sqrt(re[k] * re[k] + im[k] * im[k]) / 40f
            bands[i] = smooth(bands[i], norm(s / (hi - lo) * 3f))
        }
    }

    private fun smooth(old: Float, new: Float) = if (new > old) old * .4f + new * .6f else old * .88f + new * .12f

    private fun fft() {
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val c = im[i]; im[i] = im[j]; im[j] = c }
        }
        var len = 2
        while (len <= N) {
            val ang = -2 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < N) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    companion object { const val N = 1024 }
}
