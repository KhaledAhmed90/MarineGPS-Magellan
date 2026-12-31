package com.marinegps.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class MarkKind { LOW, HIGH, SINGLE, CONSTANT }
internal data class ChartMark(val index: Int, val kind: MarkKind, val x: Float)

// Keep all reversals in time order, including repeated highs or lows at the same level.
// The tide curve, its selected hour and these marks all use Aden's 24 hourly slots.
internal fun TideDay.turnMarks(ar: Boolean) = turns.map { (sample, high) ->
    val hour = sample.epoch.localHour()
    ChartMark(hour, if (high) MarkKind.HIGH else MarkKind.LOW, hourFraction(hour + .5f, ar))
}

// Use the plotted samples, not the axis limits. A tie keeps its first hour,
// independently of reading direction or the current selection.
internal fun chartMarks(values: List<Number?>, x: (Int)->Float): List<ChartMark> {
    var low=-1
    var high=-1
    var count=0
    values.forEachIndexed { i, number ->
        val v=number?.toDouble()?.takeIf { it.isFinite() } ?: return@forEachIndexed
        if (low<0 || v<values[low]!!.toDouble()) low=i
        if (high<0 || v>values[high]!!.toDouble()) high=i
        count++
    }
    fun mark(i: Int, kind: MarkKind) = ChartMark(i,kind,x(i))
    return when {
        count==0 -> emptyList()
        count==1 -> listOf(mark(low,MarkKind.SINGLE))
        low==high -> listOf(ChartMark(low,MarkKind.CONSTANT,.5f))
        else -> listOf(mark(low,MarkKind.LOW),mark(high,MarkKind.HIGH))
    }
}

internal fun MarkKind.ink(plots: PlotInks) = when (this) {
    MarkKind.LOW -> plots.minimum
    MarkKind.HIGH -> plots.maximum
    else -> plots.fish
}

// Retain a visible selection ring even when the hour is also a high or low.
internal fun DrawScope.drawMarks(
    marks: List<ChartMark>, plots: PlotInks, surface: Color, ink: Color, selected: Int,
    point: (Int)->Offset?
) {
    val dots=marks.filter { it.kind!=MarkKind.CONSTANT }
        .mapNotNull { m -> point(m.index)?.let { m to it } }
    val nearest=dots.zipWithNext { a,b -> (a.second-b.second).getDistance() }.minOrNull() ?: Float.MAX_VALUE
    val radius=minOf(3.8.dp.toPx(),nearest*.41f)
    for ((mark,p) in dots) {
        val color=mark.kind.ink(plots)
        drawLine(color.copy(alpha=.55f),p,Offset(p.x,size.height),1.dp.toPx())
        if (mark.index==selected) drawCircle(ink,radius+2.dp.toPx(),p,style=Stroke(1.5.dp.toPx()))
        drawCircle(surface,radius+1.3.dp.toPx(),p)
    }
    for ((mark,p) in dots) drawCircle(mark.kind.ink(plots),radius,p)
}

// Coordinates are physical fractions, already mirrored by the chart itself.
// Keep captions inside both edges. Separate close captions around their midpoint.
internal fun captionCenters(xs: List<Float>, fraction: Float): List<Float> {
    val half=fraction/2f
    val centers=xs.map { it.coerceIn(half,1f-half) }
    if (xs.size!=2 || kotlin.math.abs(centers[0]-centers[1])>=fraction) return centers
    val mid=((xs[0]+xs[1])/2).coerceIn(fraction,1f-fraction)
    val step=if(xs[0]<=xs[1]) half else -half
    return listOf(mid-step,mid+step)
}

private val shortDate=DateTimeFormatter.ofPattern("d MMM",Locale.US)

internal fun markTime(epoch: Long, multipleDays: Boolean, ar: Boolean): String {
    val time=ltrValue(epoch.clock())
    if (!multipleDays) return time
    val date=epoch.adenDate()
    val day=if(ar) ltrValue("${date.dayOfMonth}/${date.monthValue}") else ltrValue(date.format(shortDate))
    return time+" · "+day
}

@Composable internal fun MarkCaptions(
    marks: List<ChartMark>, low: String, high: String, modifier: Modifier=Modifier,
    value: (Int)->String = { "" }, time: ((Int)->Long)?=null, multipleDays: Boolean=false,
    choose: ((Long)->Unit)?=null
) {
    if(marks.isEmpty()) return
    val ar=LocalArabic.current
    val scheme=MaterialTheme.colorScheme
    val style=MaterialTheme.typography.labelSmall
    val fontScale=LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth(),contentAlignment=AbsoluteAlignment.TopLeft) {
        if (maxWidth<=0.dp) return@BoxWithConstraints
        val width=if(marks.size==1) minOf(maxWidth,180.dp*fontScale)
            else minOf(maxWidth/2,126.dp*fontScale)
        val centers=captionCenters(marks.map { it.x },width/maxWidth)
        val guideHeight=if(marks.singleOrNull()?.kind==MarkKind.CONSTANT) 0.dp else 9.dp
        if(guideHeight>0.dp) Canvas(Modifier.fillMaxWidth().height(guideHeight)) {
            marks.forEachIndexed { i,m ->
                drawLine(m.kind.ink(scheme.plots).copy(alpha=.65f),Offset(m.x*size.width,0f),
                    Offset(centers[i]*size.width,size.height),1.dp.toPx())
            }
        }
        marks.forEachIndexed { i,m ->
            val name=when(m.kind) {
                MarkKind.LOW -> low
                MarkKind.HIGH -> high
                MarkKind.SINGLE -> if(ar) "قراءة واحدة" else "One reading"
                MarkKind.CONSTANT -> if(ar) "مستوى ثابت" else "Steady"
            }
            val instant=if(m.kind==MarkKind.CONSTANT) null else time?.invoke(m.index)
            val select=if(instant!=null && choose!=null)
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(role=Role.Button) { choose(instant) }
                else Modifier
            Column(Modifier.width(width).absoluteOffset(x=maxWidth*centers[i]-width/2)
                .padding(top=guideHeight).then(select).padding(horizontal=2.dp,vertical=2.dp),
                horizontalAlignment=Alignment.CenterHorizontally) {
                val reading=value(m.index).replace(' ', '\u00A0')
                Text(if (reading.isBlank()) name else "$name  $reading",style=style,
                    color=m.kind.ink(scheme.plots),fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                if (instant!=null) Text(markTime(instant,multipleDays,ar),style=style,
                    color=scheme.onSurfaceVariant,textAlign=TextAlign.Center)
            }
        }
    }
}
