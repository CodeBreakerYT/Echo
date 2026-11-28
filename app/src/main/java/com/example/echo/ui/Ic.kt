package com.example.echo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

enum class K { Play, Pause, Next, Prev, Mic, Stop, Note, Eq, Add, Search, Person, Memory }

/** Self-drawn icons so the app has no dependency on the Material icon artifacts. */
@Composable
fun Ic(kind: K, contentDescription: String? = null, modifier: Modifier = Modifier.size(24.dp), tint: Color = LocalContentColor.current) {
    val m = if (contentDescription != null) modifier.semantics { this.contentDescription = contentDescription } else modifier
    Canvas(m) { draw(kind, tint) }
}

private fun DrawScope.draw(kind: K, c: Color) {
    val w = size.width; val h = size.height
    val st = Stroke(width = w * .09f, cap = StrokeCap.Round)
    fun tri(x0: Float, x1: Float, flip: Boolean) {
        val p = Path()
        if (!flip) { p.moveTo(x0 * w, .2f * h); p.lineTo(x1 * w, .5f * h); p.lineTo(x0 * w, .8f * h) }
        else { p.moveTo(x1 * w, .2f * h); p.lineTo(x0 * w, .5f * h); p.lineTo(x1 * w, .8f * h) }
        p.close(); drawPath(p, c)
    }
    when (kind) {
        K.Play -> tri(.28f, .8f, false)
        K.Pause -> { drawRoundRect(c, Offset(.27f * w, .2f * h), Size(.17f * w, .6f * h), CornerRadius(w * .04f)); drawRoundRect(c, Offset(.56f * w, .2f * h), Size(.17f * w, .6f * h), CornerRadius(w * .04f)) }
        K.Next -> { tri(.18f, .68f, false); drawRect(c, Offset(.72f * w, .2f * h), Size(.1f * w, .6f * h)) }
        K.Prev -> { tri(.32f, .82f, true); drawRect(c, Offset(.18f * w, .2f * h), Size(.1f * w, .6f * h)) }
        K.Stop -> drawRoundRect(c, Offset(.22f * w, .22f * h), Size(.56f * w, .56f * h), CornerRadius(w * .1f))
        K.Mic -> {
            drawRoundRect(c, Offset(.37f * w, .1f * h), Size(.26f * w, .46f * h), CornerRadius(w * .13f))
            drawArc(c, 0f, 180f, false, Offset(.25f * w, .28f * h), Size(.5f * w, .4f * h), style = st)
            drawLine(c, Offset(.5f * w, .68f * h), Offset(.5f * w, .86f * h), st.width, StrokeCap.Round)
        }
        K.Note -> {
            drawCircle(c, w * .15f, Offset(.34f * w, .72f * h))
            drawLine(c, Offset(.48f * w, .72f * h), Offset(.48f * w, .16f * h), st.width, StrokeCap.Round)
            drawLine(c, Offset(.48f * w, .16f * h), Offset(.78f * w, .3f * h), st.width, StrokeCap.Round)
        }
        K.Eq -> for (i in 0..2) drawRoundRect(c, Offset((.2f + i * .22f) * w, (.5f - (if (i == 1) .3f else .15f)) * h), Size(.14f * w, (if (i == 1) .6f else .3f) * h), CornerRadius(w * .05f))
        K.Add -> { drawLine(c, Offset(.2f * w, .5f * h), Offset(.8f * w, .5f * h), st.width, StrokeCap.Round); drawLine(c, Offset(.5f * w, .2f * h), Offset(.5f * w, .8f * h), st.width, StrokeCap.Round) }
        K.Search -> { drawCircle(c, w * .24f, Offset(.44f * w, .44f * h), style = st); drawLine(c, Offset(.62f * w, .62f * h), Offset(.82f * w, .82f * h), st.width, StrokeCap.Round) }
        K.Person -> { drawCircle(c, w * .17f, Offset(.5f * w, .34f * h)); drawArc(c, 180f, 180f, true, Offset(.22f * w, .56f * h), Size(.56f * w, .5f * h)) }
        K.Memory -> {  // orbit: ring + planet + moon
            drawCircle(c, w * .34f, Offset(.5f * w, .5f * h), style = Stroke(w * .07f))
            drawCircle(c, w * .13f, Offset(.5f * w, .5f * h))
            drawCircle(c, w * .08f, Offset(.78f * w, .3f * h))
        }
    }
}
