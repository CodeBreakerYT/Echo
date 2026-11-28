package com.example.echo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.echo.audio.Analyzer
import com.example.echo.ui.theme.Rose
import kotlin.math.*
import kotlin.random.Random

/**
 * Full-screen cosmic effects drawn above the 3D room: twinkling starfield, aurora edges and a
 * pairing-style "scan portal" under the companion (expanding rings, radar sweep, orbiting dust,
 * radial spectrum). Driven by [Analyzer] every frame; touches pass through to the 3D scene.
 */
@Composable
fun CosmicLayer(analyzer: Analyzer, mode: Int, a: Color, b: Color, modifier: Modifier = Modifier) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { t = it / 1e9f } }
    val stars = remember { val r = Random(7); List(120) { floatArrayOf(r.nextFloat(), r.nextFloat(), .6f + r.nextFloat() * 1.8f, r.nextFloat() * 6.28f, .2f + r.nextFloat()) } }
    Canvas(modifier) {
        val tt = t
        val w = size.width; val h = size.height
        val hot = if (mode == 2) Rose else a
        val energy = if (mode == 0) 0f else analyzer.rms.coerceIn(0f, 1f)
        val bass = if (mode == 0) 0f else analyzer.bass

        // aurora edges
        drawRect(Brush.verticalGradient(listOf(a.copy(.30f + .2f * bass), Color.Transparent), 0f, h * .28f), size = Size(w, h * .3f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, b.copy(.28f + .25f * bass)), h * .7f, h), topLeft = Offset(0f, h * .7f), size = Size(w, h * .3f))

        // stars
        for (s in stars) {
            val x = ((s[0] * w + tt * s[4] * 5f) % w + w) % w
            val tw = .35f + .65f * (.5f + .5f * sin(tt * (1f + s[4] * 2f) + s[3]))
            val c = if (s[3] > 3.5f) b else Color.White
            drawCircle(c.copy(alpha = tw * .8f), s[2], Offset(x, s[1] * h))
            if (s[2] > 2f) { drawLine(c.copy(alpha = tw * .5f), Offset(x - s[2] * 3, s[1] * h), Offset(x + s[2] * 3, s[1] * h), 1f); drawLine(c.copy(alpha = tw * .5f), Offset(x, s[1] * h - s[2] * 3), Offset(x, s[1] * h + s[2] * 3), 1f) }
        }

        // scan portal under the character (squashed circle = floor plane)
        val cx = w / 2f; val cy = h * .735f; val R = w * .5f
        withTransform({ scale(1f, .28f, Offset(cx, cy)) }) {
            drawCircle(Brush.radialGradient(listOf(hot.copy(.30f + .3f * bass), Color.Transparent), Offset(cx, cy), R), R, Offset(cx, cy))
            val speed = if (mode == 0) .22f else if (mode == 1) .45f else .7f
            for (i in 0..3) {
                val ph = (tt * speed + i / 4f) % 1f
                drawCircle(hot.copy((1f - ph) * .7f), R * (.2f + ph * .85f), Offset(cx, cy), style = Stroke(w * .006f + w * .01f * (1 - ph) * (.3f + energy)))
            }
            drawCircle(b.copy(.55f), R * .62f, Offset(cx, cy), style = Stroke(w * .004f))
            // radar sweep with fading tail
            val ang = (tt * (if (mode == 2) 220f else 120f)) % 360f
            for (k in 0 until 26) drawArc(hot.copy((1f - k / 26f) * .38f), ang - k * 3f, 3.4f, true, Offset(cx - R * .8f, cy - R * .8f), Size(R * 1.6f, R * 1.6f))
            // orbiting dust (pairing-scan dots)
            for (i in 0 until 36) {
                val th = i / 36f * 6.283f + tt * (.5f + .3f * (i % 3))
                val rr = R * (.55f + .3f * (.5f + .5f * sin(tt * 1.3f + i)) + .12f * bass)
                drawCircle((if (i % 2 == 0) hot else b).copy(.85f), 2.5f + 3f * energy, Offset(cx + cos(th) * rr, cy + sin(th) * rr))
            }
            // radial spectrum
            val n = 64
            for (i in 0 until n) {
                val th = i.toFloat() / n * 6.283f
                val band = analyzer.bands[(if (i < n / 2) i else n - 1 - i) / 2 % 16]
                val len = w * (.012f + .11f * (if (mode == 0) .04f else band))
                val r0 = R * .66f
                drawLine(Brush.linearGradient(listOf(hot, b), Offset(cx + cos(th) * r0, cy + sin(th) * r0), Offset(cx + cos(th) * (r0 + len), cy + sin(th) * (r0 + len))),
                    Offset(cx + cos(th) * r0, cy + sin(th) * r0), Offset(cx + cos(th) * (r0 + len), cy + sin(th) * (r0 + len)), w * .008f)
            }
        }
    }
}

@Composable
fun LevelChip(level: Int, progress: Float, xp: Int, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color(0xCC15153A)).border(1.dp, GlowBrush, RoundedCornerShape(50)).padding(end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).drawBehind {
            drawCircle(Color(0x33FFFFFF), size.minDimension / 2.4f, style = Stroke(5f))
            drawArc(GlowBrush, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(size.width * .1f, size.height * .1f), Size(size.width * .8f, size.height * .8f), style = Stroke(6f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }, contentAlignment = Alignment.Center) { Text("$level", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) }
        Spacer(Modifier.width(8.dp))
        Column { Text("Cosmic Lv $level", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold); Text("$xp XP", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9FA0C8)) }
    }
}

@Composable
fun DockButton(kind: K, label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).background(if (active) Color(0xFF3A2C7A) else Color(0xCC15153A))
            .border(1.dp, if (active) GlowBrush else Brush.linearGradient(listOf(Color(0x55B388FF), Color(0x554DE8FF))), CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Ic(kind, label, Modifier.size(26.dp), tint = Color.White) }
}

/** Big centre record button with pulsing halo. */
@Composable
fun RecordOrb(recording: Boolean, level: Float, onClick: () -> Unit) {
    val pulse = (if (recording) 1f + .25f * level else 1f)
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Brush.radialGradient(listOf((if (recording) Rose else Color(0xFFB388FF)).copy(.55f), Color.Transparent)), size.minDimension / 2f * pulse)
        }
        Box(
            Modifier.size(76.dp).clip(CircleShape)
                .background(if (recording) Brush.linearGradient(listOf(Rose, Color(0xFFB388FF))) else Brush.linearGradient(listOf(Color(0xFFB388FF), Color(0xFF4DE8FF))))
                .border(2.dp, Color.White.copy(.6f), CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Ic(if (recording) K.Stop else K.Mic, if (recording) "Stop and save" else "Start recording", Modifier.size(36.dp), tint = Color(0xFF12082E)) }
    }
}
