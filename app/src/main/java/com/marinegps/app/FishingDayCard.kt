package com.marinegps.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun dayCaption(day: LocalDate, today: LocalDate, ar: Boolean): String = when (day) {
    today -> if (ar) "اليوم" else "Today"
    today.plusDays(1) -> if (ar) "غدًا" else "Tomorrow"
    else -> day.format(DateTimeFormatter.ofPattern("d MMM", if (ar) Locale("ar") else Locale.US))
}

@Composable internal fun BoatRisk.tint(): Color {
    val plots = MaterialTheme.colorScheme.plots
    return when (this) {
        BoatRisk.LOWER -> plots.calmer
        BoatRisk.CAUTION -> plots.caution
        BoatRisk.HIGH -> plots.danger
        BoatRisk.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

internal fun BoatRisk.title(ar: Boolean): String = when (this) {
    BoatRisk.LOWER -> if (ar) "أهدأ نسبيًا • تحقّق قبل الخروج" else "Calmer • check before departure"
    BoatRisk.CAUTION -> if (ar) "حذر • قد يصعب الصيد من القارب" else "Caution • fishing may be difficult"
    BoatRisk.HIGH -> if (ar) "خطر مرتفع • أجّل صيد القارب" else "High risk • postpone boat fishing"
    BoatRisk.UNKNOWN -> if (ar) "لا تتوفر معطيات كافية للحكم" else "Insufficient data to assess"
}

@Composable private fun WeatherStrip(
    chart: TripPlan, index: Int, cursor: Int, choose: (Long)->Unit
) {
    val ar=LocalArabic.current
    val plots=MaterialTheme.colorScheme.plots
    val ink=MaterialTheme.colorScheme.onSurface
    val grey=ink.copy(alpha=.19f)
    val violet=plots.fish
    val blue=plots.sea
    val green=BoatRisk.LOWER.tint()
    val red=BoatRisk.HIGH.tint()
    val amber=BoatRisk.CAUTION.tint()
    val active=chart.slots.getOrNull(cursor)
    fun l(a:String,b:String)=if(ar)a else b
    val (title,icon) = when(index) {
        0 -> l("فرص الصيد","Fishing signal") to SeaIcon.FISH
        1 -> l("حالة القارب","Boat conditions") to SeaIcon.BOAT
        else -> l("أفضل توافق","Best overlap") to SeaIcon.CLOCK
    }
    val note = when (index) {
        0 -> when {
            active?.personal!=null -> l("من سجلك","Personal")
            active?.moon!=null -> active.moon.label(ar)
            active?.sun==true -> l("شروق أو غروب","Sunrise or sunset")
            active?.signal==null -> "—"
            else -> l("خارج الذروة","Outside peaks")
        }
        1 -> when (active?.sea?.risk) {
            BoatRisk.HIGH -> l("خطر مرتفع","High risk")
            BoatRisk.CAUTION -> l("حذر","Caution")
            BoatRisk.LOWER -> l("أهدأ نسبيًا","Calmer")
            else -> l("غير محسوم","Unrated")
        }
        else -> when {
            active?.risk==BoatRisk.HIGH -> l("مستبعد للخطر","High risk excluded")
            active?.combined==null -> l("غير مرشّح","No suggestion")
            active.risk==BoatRisk.CAUTION -> l("حذر","Caution")
            active.combined>=.6f -> l("توافق أكبر","Stronger")
            else -> l("توافق محدود","Limited")
        }
    }
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
        SeaSymbol(icon,if(index==0)violet else if(index==1)blue else green,Modifier.size(19.dp))
        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
        Text(note,style=MaterialTheme.typography.labelMedium)
    }
    val nowChoose by rememberUpdatedState(choose)
    val slots by rememberUpdatedState(chart.slots)
    Canvas(Modifier.fillMaxWidth().height(46.dp).semantics { contentDescription = "$title · $note" }
        .pointerInput(Unit){ detectTapGestures { tap ->
            val n=((tap.x/size.width)*24).toInt().coerceIn(0,23)
            nowChoose(slots[n].epoch)
        } }) {
        val step=size.width/24
        chart.slots.forEachIndexed { i,s ->
            val x=(i+.5f)*step
            val align=s.combined
            val ease=s.sea?.ease ?: .5f
            val (tint,value)=when(index) {
                0->if(s.signal==null) grey to .05f else lerp(plots.weakSignal,violet,s.signal) to s.signal
                1->when(s.sea?.risk){
                    BoatRisk.HIGH -> red to .20f
                    BoatRisk.CAUTION -> lerp(amber,red,(1-ease)*.35f) to (.28f+ease*.18f)
                    BoatRisk.LOWER -> lerp(blue,green,ease) to (.50f+ease*.5f)
                    else -> grey to .05f
                }
                else->when {
                    align==null -> grey to .05f
                    s.risk==BoatRisk.CAUTION -> amber.copy(alpha=plots.weakCautionAlpha+(1f-plots.weakCautionAlpha)*align) to align
                    else -> lerp(plots.weakOverlap,green,align) to align
                }
            }
            val h=(size.height-10.dp.toPx())*(.10f+.9f*value)
            if (i%6==0) drawLine(grey,Offset(i*step,1f),Offset(i*step,size.height-5.dp.toPx()),1f)
            if (i==cursor) drawRoundRect(ink.copy(alpha=.14f), Offset(x-.49f*step,0f),
                Size(.98f*step,size.height),CornerRadius(4.dp.toPx()))
            drawRoundRect(tint,Offset(x-step*.36f,size.height-6.dp.toPx()-h),
                Size(.72f*step,h),CornerRadius(step*.23f))
            if (i==cursor) drawCircle(ink,2.3.dp.toPx(),Offset(x,size.height-2.5.dp.toPx()))
        }
        if (index==2) chart.choices.forEach { pick ->
            val dayStart=chart.slots.first().epoch
            val start=(pick.start-dayStart)/3600f
            val duration=(pick.end-pick.start)/3600f
            drawRoundRect(if(pick.risk==BoatRisk.LOWER)green else amber,
                Offset(step*start,size.height-6.dp.toPx()),Size(step*duration,2.5.dp.toPx()),CornerRadius(1.dp.toPx()))
        }
    }
}

@Composable internal fun DayHourAxis() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth()) {
            listOf("12 AM","6 AM","12 PM","6 PM").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable internal fun ReportClock(time: ReportTime, choose: (Long) -> Unit) {
    val ar = LocalArabic.current
    val colors = MaterialTheme.colorScheme
    val label = if (time.readingIndex < 0) {
        if (ar) "الفلك فقط • بتوقيت عدن" else "Sky only • Aden time"
    } else if (ar) "ساعة التوقع بتوقيت عدن" else "Forecast • Aden time"
    Surface(shape = RoundedCornerShape(18.dp), color = colors.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { time.previous?.let(choose) }, enabled = time.previous != null,
                modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text(if (ar) "السابقة" else "Prev")
            }
            Column(Modifier.weight(2.6f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ltrValue(time.epoch.clock()), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(remember(time.day, ar) { time.day.weekdayAndDate(ar) },
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                remember(time.day, ar) { time.day.hijriLabel(ar) }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.primary,
                        textAlign = TextAlign.Center)
                }
                Text(label, style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            TextButton(onClick = { time.next?.let(choose) }, enabled = time.next != null,
                modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) {
                Text(if (ar) "التالية" else "Next")
            }
        }
    }
}

@Composable internal fun FishingDayCard(
    chart:TripPlan, time:ReportTime, now:Long, channel:Boolean, stale:Boolean,
    warning:Boolean, buffer:Int, choose:(Long)->Unit
) {
    val ar=LocalArabic.current
    fun l(a:String,b:String)=if(ar)a else b
    val color=MaterialTheme.colorScheme.primary
    val cursor=time.epoch.localHour()
    val selected=chart.slots[cursor]
    val best=chart.choices.firstOrNull()
    val caption=when {
        warning -> l("تحذير محلي • الترشيح موقوف","Local warning • suggestions paused")
        channel -> l("داخل القناة • لا ترشيح للقارب","Channel • no boat suggestions")
        stale -> l("بيانات قديمة • حدّث لتقييم القارب","Older forecast • refresh for boat ratings")
        selected.sea==null -> l("لا توقعات بحرية محفوظة لهذه الساعة","No marine forecast for this hour")
        best?.risk==BoatRisk.LOWER -> l("فترات مرشحة للقارب","Candidate boat windows")
        best!=null -> l("حذر • لا توجد ذروة أهدأ","Caution • no calmer peak")
        chart.calmer!=null -> l("لا توافق قمري • فترة أهدأ متاحة","No lunar match • calmer time available")
        chart.slots.filter { it.sea?.daylight==true }.let { it.isNotEmpty() && it.all { s->s.sea?.risk==BoatRisk.HIGH } } ->
            l("خطر مرتفع نهارًا • أجّل الرحلة","High daytime risk • postpone")
        else -> l("لا توجد فترة كاملة مرشّحة للقارب","No full boat window to suggest")
    }
    val scheme = MaterialTheme.colorScheme
    val reportColor = if (scheme.isDay) scheme.surfaceContainer else lerp(scheme.surface,color,.075f)
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),
        colors=CardDefaults.cardColors(containerColor=reportColor)) {
        Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            selected.moon?.let {
                Text(it.label(ar)+" · "+ltrValue(it.start.clock()+" – "+it.end.clock()),
                    style=MaterialTheme.typography.labelMedium)
            }
            selected.personal?.let {
                Text(l("مقارنة بمعدلك في سجلك  ","Relative to your catch rate  ")+ltrValue(fmtPoint(it,1)+"×"))
            }
            selected.sea?.let { slot ->
                Text(slot.risk.title(ar),style=MaterialTheme.typography.labelMedium,color=slot.risk.tint())
            }
            if (selected.moon!=null || selected.sea!=null) HorizontalDivider()
            Text(l("تقرير الصيد • ","Fishing • ")+dayCaption(time.day,now.adenDate(),ar),color=color,
                style=MaterialTheme.typography.labelLarge)
            Text(caption,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
            chart.choices.forEach { c ->
                val tint=c.risk.tint()
                Surface(onClick={ choose(c.start.floorHour()) },color=tint.copy(alpha=.12f),
                    shape=RoundedCornerShape(12.dp), modifier=Modifier.fillMaxWidth()) {
                    Row(Modifier.heightIn(min=46.dp).padding(horizontal=9.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text(ltrValue(c.start.clock()+" – "+c.end.clock()),color=tint,
                            style=MaterialTheme.typography.labelLarge)
                        Text(if(c.personal)l("من سجلك","Personal") else c.event?.label(ar).orEmpty(),
                            Modifier.weight(1f),style=MaterialTheme.typography.labelSmall)
                    }
                }
            }
            chart.calmer?.let { window ->
                TextButton(onClick={choose(window.start)}) {
                    Text(l("أهدأ ساعتين  ","Calmer pair  ")+ltrValue(window.start.clock()+" – "+(window.start+7200).clock()))
                }
            }
            HorizontalDivider()
            for (i in 0..2) WeatherStrip(chart,i,cursor,choose)
            DayHourAxis()
            Text(l("الأعلى أقوى أو أهدأ • البرتقالي حذر • الأحمر خطر • الرمادي بلا ترشيح",
                "Taller = stronger or calmer • amber caution • red danger • gray unrated"),
                style=MaterialTheme.typography.bodySmall)
            if (buffer>0) Text(l("يشمل الفحص $buffer دقيقة لكل اتجاه","Includes $buffer min each way"),
                style=MaterialTheme.typography.bodySmall)
            Text(l("إشارات تقديرية لا تضمن المصيد أو السلامة. تحقّق من التحذيرات المحلية.",
                "Estimates cannot guarantee fish or safety. Check local warnings."),
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
