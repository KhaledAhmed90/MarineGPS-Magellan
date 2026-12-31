package com.marinegps.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs

@Composable private fun LevelCurve(time: ReportTime, tide: TideDay, choose: (Long) -> Unit) {
    val levels = tide.levels
    val low = tide.scale?.start ?: return
    val high = tide.scale.endInclusive
    val ink = MaterialTheme.colorScheme.onSurface
    val marker = MaterialTheme.colorScheme.surface
    val plots = MaterialTheme.colorScheme.plots
    val sea = plots.sea
    val cursor = time.epoch.localHour()
    val ar = LocalArabic.current
    val currentChoose by rememberUpdatedState(choose)
    val start = time.epoch - cursor * 3600L
    val marks = chartMarks(levels) { hourFraction(it+.5f,ar) }
    val description = if (ar) "منسوب البحر خلال اليوم" else "Daily sea level"
    Column {
        Canvas(Modifier.fillMaxWidth().height(70.dp).semantics { contentDescription = description }
            .pointerInput(start,ar) {
                detectTapGestures { tap ->
                    val hour = chartHour(tap.x / size.width,ar)
                    currentChoose(start + hour * 3600L)
                }
            }) {
            val step = size.width / 24
            val pad = 8.dp.toPx()
            fun point(i: Int) = levels.getOrNull(i)?.let {
                val fraction = if (high == low) .5f else ((it - low) / (high - low)).toFloat()
                Offset(hourFraction(i + .5f,ar) * size.width, pad + (1f - fraction) * (size.height - 2 * pad))
            }
            for (i in 0..23) {
                if (i % 6 == 0) drawLine(ink.copy(alpha = .14f), Offset(hourFraction(i.toFloat(),ar)*size.width,0f), Offset(hourFraction(i.toFloat(),ar)*size.width,size.height))
                val x = hourFraction(i + .5f,ar) * size.width
                if (i == cursor) drawLine(ink.copy(alpha = .12f), Offset(x,0f), Offset(x,size.height), .92f*step)
                val p = point(i) ?: continue
                drawLine(sea.copy(alpha = .15f), p, Offset(p.x,size.height), step*.72f)
                point(i-1)?.let { drawLine(sea, it, p, 2.dp.toPx()) }
                drawCircle(sea, 1.6.dp.toPx(), p)
            }
            point(cursor)?.let {
                drawCircle(ink, 5.dp.toPx(), it)
                drawCircle(marker, 3.dp.toPx(), it)
            }
            drawMarks(marks,plots,marker,ink,cursor,::point)
        }
        MarkCaptions(marks,if(ar)"أدنى منسوب" else "Min level",if(ar)"أعلى منسوب" else "Max level",
            value={levels[it].measure(" m",2)},time={start+it*3600L},choose=choose)
    }
    DayHourAxis()
}

@Composable private fun TideGuide(folk: FolkTide?) {
    val ar = LocalArabic.current
    fun l(a: String, e: String) = if (ar) a else e
    val small = MaterialTheme.typography.bodySmall
    Text(l("في كلام الصيادين، الحمل اشتداد حركة الماء والفساد ضعفها. هذا مثال كويتي تقريبي بأيام أم القرى. قد يختلف عن عُرف عدن ورؤية الهلال.",
        "Haml describes stronger water movement and fasad describes weaker movement. This approximate Kuwaiti calendar uses Umm al-Qura dates. Local usage and moon sightings can differ."), style = small)
    val ranges = listOf("1–4", "5–11", "12–18", "19–26", l("27 إلى آخر الشهر","27 to month end"))
    FolkTide.entries.forEachIndexed { index, stage ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stage.label(ar) + if (stage == folk) l(" • المحدد"," • selected") else "",
                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                color = if (stage == folk) MaterialTheme.colorScheme.primary else LocalContentColor.current)
            Text(if (index < 4) ltrValue(ranges[index]) else ranges[index], style = small)
        }
    }
    Text(l("عند البدر والمحاق يتعاضد تأثير القمر والشمس في المدّ. يضعف هذا التعاضد قرب التربيعين. قد يتأخر اتساع المدى وقد يكون حمل منتصف الشهر أقوى.",
        "Solar and lunar tides reinforce near full and new moon and partly cancel near the quarters. The largest range can lag the moon and can occur around full moon."), style = small)
    Text(l("المدى هو الفرق بين أعلى وأدنى منسوب خلال 24 قراءة بالساعة. يتأثر المنسوب بالطقس أيضًا. قد يستمر التيار عند القمة أو القاع، وقد يختلف عند العمق.",
        "The range spans 24 hourly levels, also affected by weather. Current may continue at high or low water and vary with depth."), style = small)
    Text(l("لا يضيف الاسم الشعبي نقاطًا للصيد. تبقى حالة القارب مرتبطة بتوقعات البحر والطقس.",
        "The folk name adds no catch points. Boat ratings still use marine and weather forecasts."), style = small)
    SourceLink(l("التقويم الشعبي الكويتي • إنترنت","Kuwaiti fishing calendar • online"),
        "https://kuwaituna.net/جدول-الحمل-والفساد/")
    SourceLink(l("المدّ والقمر • NOAA • إنترنت","Moon and tides • NOAA • online"),
        "https://oceanservice.noaa.gov/facts/perigean-spring-tide.html")
}

@Composable private fun MotionReading(motion: TideMotion?, moment: Long) {
    val ar = LocalArabic.current
    fun l(a: String, e: String) = if (ar) a else e
    if (motion == null) {
        Text(l("لا تكفي القراءات لتحديد حركة البحر.","Not enough readings to determine the tide."))
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        val move = motion.move
        if (move == WaterMove.RISING || move == WaterMove.FALLING)
            BearingArrow(if (move == WaterMove.RISING) 0.0 else 180.0, MaterialTheme.colorScheme.primary)
        else SeaSymbol(SeaIcon.TIDE)
        Column(Modifier.weight(1f)) {
            Text(motion.title(ar), style = MaterialTheme.typography.titleMedium)
            Text(motion.countdown(moment, ar) ?: l("لا يظهر موعد التحوّل التالي ضمن البيانات.",
                "Next turn outside available data."), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (motion.next == LevelEvent.FIRST_RISE || motion.next == LevelEvent.FIRST_FALL) {
        Text(l("التوقيت لأول قراءة متغيّرة بالساعة. قد تبدأ الحركة قبلها وقد يستمر التيار.",
            "First changed hourly reading. Water can turn sooner and current may continue."),style=MaterialTheme.typography.bodySmall)
    }
}

@Composable internal fun TidePanel(
    site: CoastSite, time: ReportTime, sky: CoastSky?, hour: CoastHour?, rate: Double?, motion: TideMotion?,
    moment: Long, boat: Tip?, tide: TideDay?, stale: Boolean, profile: FishProfile?, samples: List<CatchSample>,
    usesRange: Boolean, choose: (Long) -> Unit
) {
    val ar = LocalArabic.current
    fun l(a: String, e: String) = if (ar) a else e
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.bodySmall
    val folk = remember(time.day) { folkTide(time.day.hijriDay()) }
    val lunar = lunarTide(sky?.phaseIndex)
    val spot = spotTip(boat,motion,folk)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val heading = folk?.label(ar) ?: l("المدّ والجزر","Tides")
    CoastPanel(heading + " • " + site.label(ar), SeaIcon.TIDE) {
        if (spot.headline != boat) TipLine(spot.headline)
        spot.detail?.let { Text(it.label(ar),style=MaterialTheme.typography.bodyMedium) }
        if (spot.detail != null) Text(l("ابتعد عن تكسّر الموج. تحقّق من العمق محليًا.",
            "Stay clear of breakers. Verify depth locally."), style=small, color=colors.onSurfaceVariant)
        if (spot.headline != boat || spot.detail != null) HorizontalDivider()
        if (hour == null || tide == null) {
            Text(l("لا توجد توقعات بحرية لهذه الساعة. يبقى التقويم متاحًا دون إنترنت.",
                "No marine forecast for this hour. The calendar works offline."), style = small)
        } else {
            if (!stale) MotionReading(motion,moment)
            else Text(l("قراءات قديمة • لا عدّ تنازلي","Older readings • countdown paused"),style=small)
            CoastReading(l("منسوب الماء","Sea level"),hour.levelM.measure(" m",2))
            if (rate != null) {
                val value = (if (rate > 0) "+" else "") + fmtPoint(rate * 100,1)
                CoastReading(l("تغيّر المنسوب","Level change"),quantity(value,l("سم/ساعة","cm/h"),ar))
            }
        }
        if (tide != null && tide.levels.any { it != null }) {
            LevelCurve(time,tide,choose)
            if (tide.span != null) {
                CoastReading(l("مدى المنسوب لهذا اليوم","Daily level range"),tide.span.measure(" m",2))
                tide.reference?.let {
                    Text(l("المدى المعتاد هنا  ","Typical range here  ") + it.measure(" m",2) +
                        l(" • وسيط ${tide.referenceDays} من آخر 14 يومًا"," • median of ${tide.referenceDays} of the past 14 days"), style = small)
                }
            } else Text(l("تغطية اليوم جزئية، فلا نحسب المدى.","Partial day • range unavailable."), style = small)
            Text(l("اضغط لتغيير الساعة. المنسوب تقديري بالنسبة للمتوسط العالمي، ولا يبيّن العمق.",
                "Tap to select an hour. Levels refer to global mean sea level and do not indicate depth."), style = small)
        }
        if (usesRange && tide?.span != null) Text(l("حسّن مدى المنسوب تقدير مصيدك في اختبار آخر أربعة أيام صيد، فدخل في المقارنة الشخصية.",
            "Level range improved the estimate on your last four fishing dates and is included in personal comparisons."), style = small)
        val record = remember(profile,samples,lunar,time.day) { tideCatch(samples,sky?.phaseIndex,time.day) }
        if (profile != null && record != null) {
            HorizontalDivider()
            Text(l("من سجلك في حالة قمرية مماثلة • ","Your log in a similar lunar phase • ") + profile.title(ar),
                style = MaterialTheme.typography.labelLarge)
            val stats = record.effort
            Text(stats.fishPerHour.measure("",2) + l(" سمكة/ساعة"," fish/h") + " • " +
                (stats.minutes/60.0).measure(" h") + l(" • ${stats.trips} تسجيلات في ${record.days} أيام",
                    " • ${stats.trips} entries over ${record.days} days"), style = small)
        }
        if (lunar != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SeaSymbol(SeaIcon.MOON, colors.plots.fish, Modifier.size(19.dp))
                Text(lunar.label(ar), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(l("التسمية من تقويم خليجي تقريبي. الترجيح حسب حركة الماء والتوقعات المحلية.",
            "Approximate Gulf calendar. Guidance follows local forecasts and water movement."),
            style = small, color = colors.onSurfaceVariant)
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
            Text(if (expanded) l("إخفاء التفاصيل","Hide details")
                else l("تفاصيل المدّ ودليل الأيام الهجرية","Tide details & Hijri guide"))
        }
        if (expanded) {
            if (tide != null && tide.turns.isNotEmpty()) {
                Text(l("مواعيد المدّ والجزر التقريبية","Modeled tide turns"),style=MaterialTheme.typography.labelLarge)
                tide.turns.forEach { (turn,high) ->
                    CoastReading(if (high) l("مدّ","High water") else l("جزر","Low water"),
                        ltrValue(turn.epoch.clock()) + " · " + turn.levelM.measure(" m",2))
                }
                Text(l("تقديرات بالساعة، لا تصلح لتخطيط الملاحة الساحلية.",
                    "Hourly estimates. Use official tide tables for navigation."),style=small)
            }
            if (site == coastSites[0] || site == coastSites[1] || site == coastSites[12])
                SourceLink(l("جدول ميناء عدن الرسمي (إنترنت)", "Port of Aden tide tables (online)"),
                    "https://www.portofaden.net/ar/tides")
            Text(l("نقسم الوقت بين القاع والقمة إلى ثلاثة أجزاء. إذا غابت إحدى النهايتين نعرض الاتجاه فقط. الفساد لا يعني توقف الصيد.",
                "The time between turns is split into thirds. Missing turns limit the display to direction. Fasad does not mean fish stop biting."),style=small)
            if (tide != null && tide.legs.isNotEmpty()) {
                Text(l("تغيّر المنسوب بين القمم والقيعان التقريبية","Change between modeled highs and lows"),
                    style = MaterialTheme.typography.labelLarge)
                tide.legs.forEach { leg ->
                    val change = if (leg.change > 0) l("ارتفاع ","Rise ") else l("انخفاض ","Fall ")
                    CoastReading(change + abs(leg.change).measure(" m",2), clockRange(leg.start,leg.end,ar))
                }
                HorizontalDivider()
            }
            TideGuide(folk)
            SourceLink(l("مواقع الطُّعم مع المدّ • إنترنت","Baitfish and tides • online"),
                "https://www.dnr.sc.gov/fish/pdf/BeginnerguidetoSWfishing.pdf#page=44")
        }
    }
}
