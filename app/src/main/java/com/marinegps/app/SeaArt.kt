package com.marinegps.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp

internal enum class SeaIcon {
    FISH, WIND, CURRENT, BOAT, TEMP, PRESSURE, WEIGHT, WAVES, MOON, SUN, PIN, TIDE, HISTORY, CLOCK, DETAILS, REFRESH
}

// All symbols use the same 24-unit drawing space. Bearings use geographic north even in RTL.
@Composable internal fun SeaSymbol(
    icon: SeaIcon, color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier.size(23.dp)
) {
    Canvas(modifier) {
        val scale = size.minDimension / 24f
        val pen = Stroke(1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            fun path(draw: Path.() -> Unit) = drawPath(Path().apply(draw), color, style = pen)
            fun line(x: Int, y: Int, u: Int, v: Int) = drawLine(color, Offset(x.toFloat(), y.toFloat()),
                Offset(u.toFloat(), v.toFloat()), pen.width, StrokeCap.Round)
            fun wave(y: Float) = path {
                moveTo(2f,y); quadraticTo(5f,y-3f,8f,y)
                quadraticTo(11f,y+3f,14f,y); quadraticTo(18f,y-3f,22f,y)
            }
            fun ring(x: Float, y: Float, r: Float) = drawCircle(color, r, Offset(x,y), style = pen)
            when (icon) {
                SeaIcon.FISH -> {
                    path {
                        moveTo(7f,12f); cubicTo(12f,4f,18f,5f,22f,12f)
                        cubicTo(18f,19f,12f,20f,7f,12f); lineTo(2f,16f)
                        lineTo(2f,8f); close()
                    }
                    path { moveTo(15f,7f); quadraticTo(11f,12f,15f,17f) }
                    drawCircle(color, 1.15f, Offset(18f,11f))
                }
                SeaIcon.WIND -> {
                    path { moveTo(3f,8f); lineTo(11f,8f); cubicTo(16f,8f,13f,1f,10f,5f) }
                    path { moveTo(2f,12f); lineTo(19f,12f); cubicTo(24f,11f,21f,5f,18f,8f) }
                    path { moveTo(5f,16f); lineTo(14f,16f); cubicTo(19f,16f,16f,23f,13f,19f) }
                }
                SeaIcon.CURRENT -> { line(3,7,20,7);line(16,3,20,7);line(16,11,20,7);wave(15f);wave(20f) }
                SeaIcon.BOAT -> {
                    path { moveTo(6f,16f); lineTo(3f,11f);lineTo(12f,8f);lineTo(21f,11f);lineTo(18f,16f) }
                    line(12,8,12,16);line(7,9,7,5);line(7,5,17,5);line(17,5,17,9);line(12,5,12,2)
                    wave(19f)
                }
                SeaIcon.TEMP -> {
                    path {
                        moveTo(7f,13f);lineTo(7f,5f);cubicTo(7f,1f,12f,1f,12f,5f);lineTo(12f,13f)
                        cubicTo(18f,21f,2f,25f,6f,14f);close()
                    }
                    line(16,5,20,5);line(16,9,18,9);line(10,10,10,17)
                    drawCircle(color, 1.7f, Offset(10f,17f))
                }
                SeaIcon.PRESSURE -> {
                    ring(12f,12f,9.5f)
                    line(12,5,12,7);line(5,12,7,12);line(17,12,19,12);line(7,7,8,8)
                    line(12,13,17,7);line(9,17,15,17)
                    drawCircle(color, 1.6f, Offset(12f,13f))
                }
                SeaIcon.WEIGHT -> {
                    ring(12f,5.5f,3f)
                    path { moveTo(6f,9f);lineTo(18f,9f);lineTo(21f,21f);lineTo(3f,21f);close() }
                    line(9,15,15,15)
                }
                SeaIcon.WAVES -> { wave(6f);wave(12f);wave(18f) }
                SeaIcon.MOON -> path {
                    moveTo(19f,16f);cubicTo(7f,17f,8f,6f,11f,3f)
                    cubicTo(-2f,6f,5f,28f,19f,16f);close()
                }
                SeaIcon.SUN -> {
                    ring(12f,12f,5f)
                    repeat(8) { rotate(it*45f,Offset(12f,12f)){ line(12,2,12,4) } }
                }
                SeaIcon.PIN -> {
                    path { moveTo(12f,22f);cubicTo(-13f,-4f,37f,-4f,12f,22f);close() }
                    ring(12f,9f,2.5f)
                }
                SeaIcon.TIDE -> { wave(17f);wave(21f);line(12,2,12,13);line(8,6,12,2);line(16,6,12,2) }
                SeaIcon.CLOCK, SeaIcon.HISTORY -> {
                    ring(12f,12f,9.5f);line(12,6,12,12);line(12,12,16,14)
                }
                SeaIcon.DETAILS -> {
                    for (i in 0..2) {
                        val y = 5+i*7
                        val x = if (i == 1) 16 else 8
                        line(3,y,x-3,y);ring(x.toFloat(),y.toFloat(),2.5f);line(x+3,y,21,y)
                    }
                }
                SeaIcon.REFRESH -> {
                    drawArc(color, -45f, 295f, false, Offset(4f,4f), Size(16f,16f), style=pen)
                    line(18,2,18,7);line(18,7,13,7)
                }
            }
        }
    }
}

@Composable internal fun SeaBadge(icon: SeaIcon, color: Color = MaterialTheme.colorScheme.primary) {
    Box(Modifier.size(38.dp).background(color.copy(alpha = 0.13f), CircleShape), Alignment.Center) {
        SeaSymbol(icon, color)
    }
}

@Composable internal fun BearingArrow(degrees: Double, ink: Color) {
    Canvas(Modifier.size(30.dp)) {
        drawCircle(ink.copy(alpha = .13f))
        rotate(degrees.toFloat()) {
            val side = size.minDimension
            drawPath(Path().apply {
                moveTo(side*.5f,side*.12f);lineTo(side*.77f,side*.78f)
                lineTo(side*.5f,side*.63f);lineTo(side*.23f,side*.78f);close()
            }, ink)
        }
    }
}
