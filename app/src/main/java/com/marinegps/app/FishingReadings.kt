package com.marinegps.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.abs

internal fun windBoth(kn: Double?, ar: Boolean): String {
    if (kn == null) return "—"
    return quantity(fmtPoint(kn,1),"kn",ar) + "  ·  " + quantity(fmtPoint(kn * 1.852,1),"km/h",ar)
}

@Composable internal fun DirectionLine(angle: Double?, from: Boolean, label: String = "", degrees: Boolean = false) {
    if (angle == null) return
    val ar = LocalArabic.current
    val travel = travelBearing(angle,from)
    val names = if (ar) listOf("الشمال","الشمال الشرقي","الشرق","الجنوب الشرقي","الجنوب","الجنوب الغربي","الغرب","الشمال الغربي")
        else listOf("N","NE","E","SE","S","SW","W","NW")
    val origin = if (!from) "" else if (ar) "من "+names[directionIndex(angle)]+" " else "From "+names[directionIndex(angle)]+" "
    val destination = (if (ar) "نحو " else "towards ") + names[directionIndex(travel)]
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        BearingArrow(travel, MaterialTheme.colorScheme.primary)
        Text(label+origin+destination+(if (degrees) " · " + angle.measure("°",0) else ""),
            style=MaterialTheme.typography.bodyMedium)
    }
}

@Composable internal fun Tip.ink(): Color = when (tone) {
    Tone.FAVORABLE -> BoatRisk.LOWER.tint()
    Tone.NEUTRAL -> MaterialTheme.colorScheme.primary
    Tone.CAUTION -> BoatRisk.CAUTION.tint()
    Tone.POOR -> BoatRisk.HIGH.tint()
    Tone.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable internal fun TipLine(tip: Tip) {
    Text(tip.label(LocalArabic.current), style = MaterialTheme.typography.titleSmall,
        color = tip.ink(), fontWeight = FontWeight.Bold)
}

@Composable private fun GradeLine(grade: Tip) {
    val on = grade.ink()
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha=.22f)
    val count = when (grade.tone) {
        Tone.FAVORABLE -> 3
        Tone.NEUTRAL -> 2
        Tone.CAUTION -> 1
        else -> 0
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        Text(grade.label(LocalArabic.current),Modifier.weight(1f),color=on,
            style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold)
        repeat(3) { SeaSymbol(SeaIcon.FISH,if(it<count) on else off,Modifier.size(18.dp)) }
    }
}

@Composable private fun DayLine(count: DayCount?, arabic: String, english: String) {
    if (count == null || count.known < 2) return
    Text(if (LocalArabic.current) "ساعات النهار المتاحة • $arabic في ${count.good} من ${count.known}"
        else "$english in ${count.good} of ${count.known} available daylight hours",
        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun ReadingBlock(
    title: String, icon: SeaIcon, primary: String, tip: Tip, grade: Tip? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val color = (grade ?: tip).ink()
    Card(Modifier.fillMaxWidth(), shape=RoundedCornerShape(18.dp),
        colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                SeaBadge(icon,color)
                Column(Modifier.weight(1f)) {
                    Text(title,style=MaterialTheme.typography.labelLarge)
                    if (grade == null) TipLine(tip) else GradeLine(grade)
                }
            }
            Text(primary,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            if (grade != null) Text(tip.label(LocalArabic.current),style=MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

private fun PressureBand.title(ar: Boolean): String = when (this) {
    PressureBand.HIGH -> if (ar) "مرتفع" else "High"
    PressureBand.TYPICAL -> if (ar) "متوسط" else "Average"
    PressureBand.LOW -> if (ar) "منخفض" else "Low"
}

@Composable private fun PressureComparison(records: Map<PressureBand, CatchHistory>, selected: PressureBand) {
    val ar = LocalArabic.current
    val rates=PressureBand.entries.map { records[it]?.fishPerHour }
    val maxRate=rates.filterNotNull().maxOrNull() ?: return
    val scheme=MaterialTheme.colorScheme
    val marks=chartMarks(rates) { i ->
        val part=if(maxRate>0) (rates[i]!!/maxRate).toFloat() else 0f
        if(ar) 1f-part else part
    }.filter { it.kind==MarkKind.LOW || it.kind==MarkKind.HIGH }
    Text(if (ar) "مصيدك ضمن 25 كم • سمكة في الساعة" else "Your catch within 25 km • fish per hour",
        style=MaterialTheme.typography.labelLarge)
    PressureBand.entries.forEach { band ->
        val record = records.getValue(band)
        val rate = record.fishPerHour
        val active = selected == band
        val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        val value = rate?.let { ltrValue(fmtPoint(it, 2)) } ?: "—"
        Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Text(band.title(ar) + if (!active) "" else if (ar) " • المحدد" else " • selected",
                    Modifier.weight(1f), color=tint, style=MaterialTheme.typography.labelLarge)
                Text(value, fontWeight=FontWeight.Bold, color=tint)
                Text((if (ar) "رحلات " else "Trips ") + record.trips, style=MaterialTheme.typography.bodySmall)
            }
            val ends=marks.filter { rates[it.index]==rate }
            Column(Modifier.fillMaxWidth().padding(horizontal=6.dp)) {
                Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                    val h=5.dp.toPx()
                    val y=center.y-h/2
                    val radius=CornerRadius(h/2)
                    drawRoundRect(tint.copy(alpha=.13f),Offset(0f,y),Size(size.width,h),radius)
                    if (rate!=null && rate>0) {
                        val w=size.width*(rate/maxRate).toFloat()
                        drawRoundRect(tint,Offset(if(ar) size.width-w else 0f,y),Size(w,h),radius)
                    }
                    drawMarks(ends,scheme.plots,scheme.surface,scheme.onSurface,-1) {
                        Offset(ends.first().x*size.width,center.y)
                    }
                }
                MarkCaptions(ends,if(ar)"أدنى معدل" else "Lowest rate",if(ar)"أعلى معدل" else "Highest rate")
            }
        }
    }
    Text(if (ar) "الشرطة تعني غياب السجلات. اختلاف المصيد لا يثبت أن الضغط سببه."
        else "A dash means no records. Differences in catch do not establish a pressure effect.",
        style=MaterialTheme.typography.bodySmall)
}

@Composable internal fun PressurePanel(site: CoastSite, hour: CoastHour, series: CoastSeries,learning:Boolean,env:Environment,
    stale: Boolean, comparison: CatchComparison?, profile: FishProfile?, day: DayCount?) {
    val ar=LocalArabic.current
    fun l(a:String,e:String)=if(ar)a else e
    val prefs=LocalContext.current.getSharedPreferences("marine_fishing",0)
    val pressure=hour.pressure
    val band=pressure?.let(::pressureBand)
    val history by key(site,learning) {
        produceState<Map<PressureBand,CatchHistory>>(emptyMap(), site) {
            if (learning) value=withContext(Dispatchers.Default) {
                runCatching { pressureHistory(JSONArray(prefs.getString("entries","[]")),site) }.getOrDefault(emptyMap())
            }
        }
    }
    val category=band?.title(ar) ?: l("غير متوفر","Unavailable")
    val delta=pressureChange(series.hours, hour)
    val number=pressure?.let { "  ·  "+ltrValue(fmtPoint(it,1)+" hPa") }.orEmpty()
    ReadingBlock(l("ضغط الجو والصيد","Air pressure & fishing"),SeaIcon.PRESSURE,
        l("الضغط ","Pressure ")+category+number, pressureTip(hour,delta,stale,comparison),
        pressureGrade(hour,delta,stale,comparison)) {
        if (!stale && comparison != null && profile != null)
            Text(profile.title(ar) + l(" • هذه الفئة من الضغط مقارنة ببقية الفئات"," • this pressure band vs the others"),
                style=MaterialTheme.typography.bodySmall)
        if (band == null) return@ReadingBlock
        if (delta != null) {
            val trend=when {
                abs(delta) < .5 -> l("مستقر تقريبًا","Nearly steady")
                delta > 0 -> l("صاعد","Rising")
                else -> l("هابط","Falling")
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                BearingArrow(when { abs(delta)<.5 -> 90.0; delta>0 -> 0.0; else -> 180.0 },MaterialTheme.colorScheme.primary)
                Text(trend+l(" خلال 3 ساعات  "," over 3 hours  ")+
                    ltrValue((if (delta>0) "+" else "")+fmtPoint(delta,1)+" hPa"))
            }
        }
        env.pressure6?.let {
            Text(l("خلال 6 ساعات  ","Over 6 hours  ")+signedChange(it," hPa"),style=MaterialTheme.typography.bodySmall)
        }
        env.unusual3?.let {
            Text(l("فرق التغيّر عن المعتاد في 3 ساعات  ","3 h change vs usual  ")+signedChange(it," hPa"),
                style=MaterialTheme.typography.bodySmall)
        }
        DayLine(day,"ضغط مستقر","Steady pressure")
        if (learning && history.values.any { it.minutes > 0 }) {
            PressureComparison(history,band)
        } else {
            Text(l("استقرار الضغط وحده لا يتنبأ بشهية السمك.","Pressure stability alone cannot predict feeding."),
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable internal fun WindPanel(hour: CoastHour, stale: Boolean, day: DayCount?) {
    val ar=LocalArabic.current
    val tip=windTip(hour,stale)
    ReadingBlock(if(ar)"سرعة الرياح" else "Wind speed", SeaIcon.WIND,
        windBoth(hour.strongerWind,ar),tip,castingGrade(tip.tone)) {
        if (hour.gfsKn != null && hour.windKn != null && hour.gfsKn > hour.windKn)
            Text(if (ar) "نعرض سرعة النموذج الأعلى. الاتجاه من نموذج IFS." else "Higher model speed shown. Direction from IFS.",
                style=MaterialTheme.typography.bodySmall)
        DirectionLine(hour.from,true)
        Text((if(ar)"الهبّات  " else "Gusts  ")+windBoth(hour.gustKn,ar), style=MaterialTheme.typography.bodyMedium)
        DayLine(day,"رياح مناسبة للرمي","Good casting wind")
    }
}

@Composable internal fun CurrentPanel(hour: CoastHour, siteIndex: Int, stale: Boolean, day: DayCount?, units: String,
    layer: CurrentLayer?, depth: Int, setDepth:(Int)->Unit) {
    val ar=LocalArabic.current
    fun l(a:String,e:String)=if(ar)a else e
    val prefs=LocalContext.current.getSharedPreferences("coast_settings",0)
    val key="targetDepth_$siteIndex"
    var slow by remember { mutableStateOf(prefs.getBoolean("slowJig",false)) }
    var editing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val grams=if (stale) null else jigGrams(depth,hour.currentKmh,slow)
    val tip=currentTip(hour,stale)
    val metric = if (units == "m/s" && hour.currentKmh != null)
        "  ·  "+localizedSpeed(hour.currentKmh/3.6,units,ar) else ""
    ReadingBlock(l("سرعة التيار السطحي","Surface current"),SeaIcon.CURRENT,
        windBoth(hour.currentKmh?.div(1.852),ar)+metric,tip,baitGrade(tip.tone)) {
        DirectionLine(hour.currentTo,false,degrees=true)
        DayLine(day,"تيار مناسب للطُّعم","Favorable current for bait control")
        if (stale) return@ReadingBlock
        HorizontalDivider()
        val flow=layer?.at(hour.epoch)
        if (flow!=null) {
            Text(l("التيار عند ${layer.depth} م","Current at ${layer.depth} m")+"  ·  "+windBoth(flow.knots,ar),
                style=MaterialTheme.typography.titleSmall)
            DirectionLine(flow.towards,false,degrees=true)
            Text(l("تقدير HYCOM كل 3 ساعات • بُعد الخلية ","HYCOM 3-hour model • grid offset ")+
                layer.km.measure(" km")+l(" • تشغيل "," • run ")+ltrValue(layer.run.stamp()),
                style=MaterialTheme.typography.bodySmall)
            Text(l("تقدير بين قراءات النموذج للطبقة المتاحة حتى عمق صيدك. عمق القاع غير معلوم.",
                "Interpolated model layer at or above your target. Seabed depth is unknown."),
                style=MaterialTheme.typography.bodySmall)
        } else Text(l("تيار العمق غير متاح لهذه الساعة والطبقة.","No subsurface estimate for this hour and layer."),
            style=MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        if (grams != null) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                SeaSymbol(SeaIcon.WEIGHT)
                Column(Modifier.weight(1f)) {
                    Text(l("جرّب جيغ بوزن $grams غرام","Try a $grams g jig"),fontWeight=FontWeight.SemiBold)
                    Text((if(slow) l("بطيء","Slow pitch") else l("سريع","Speed jig"))+
                        l(" • عمق تختاره $depth م"," • target depth $depth m"),style=MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick={editing=!editing}){Text(if(editing)l("تم","Done") else l("تعديل","Edit"))}
            }
            if (!prefs.contains(key)) Text(l("العمق الافتراضي 20 م. عدّله حسب عمق صيدك.",
                "20 m is an example. Set your fishing depth."),style=MaterialTheme.typography.bodySmall)
            if (editing) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.SpaceBetween) {
                    OutlinedButton({setDepth(depth-5)},enabled=depth>5){Text(ltrValue("− 5 m"))}
                    Text(l("$depth متر","$depth m"))
                    OutlinedButton({setDepth(depth+5)},enabled=depth<80){Text(ltrValue("+ 5 m"))}
                }
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    listOf(false,true).forEach { type ->
                        FilterChip(selected=slow==type,onClick={
                            slow=type
                            prefs.edit().putBoolean("slowJig",slow).apply()
                        },label={Text(if(type)l("جيغ بطيء","Slow pitch") else l("جيغ سريع","Speed jig"))})
                    }
                }
            }
            Text(l("وزن تجريبي للجيغ العمودي. إذا مال الخيط كثيرًا، زِد الوزن تدريجيًا ضمن تحمّل القصبة.",
                "Starting weight for vertical jigging. Adjust for line angle within your rod rating."),
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        } else Text(l("لا يوجد تقدير للوزن دون سرعة التيار.","Current speed is needed to estimate jig weight."))
    }
}

@Composable internal fun BoatPanel(hour: CoastHour, channel: Boolean, stale: Boolean, tip: Tip) {
    val ar=LocalArabic.current
    fun l(a:String,e:String)=if(ar)a else e
    val risk=hour.boatRisk(channel,stale)
    val wave=hour.rougherWave?.let { quantity(fmtPoint(it,2),l("متر","m"),ar) } ?: "—"
    ReadingBlock(l("الموج وصيد القارب الصغير","Waves & small-boat fishing"),SeaIcon.BOAT,wave,tip) {
        DirectionLine(hour.waveFrom,true)
        val cause=when {
            (hour.visibilityM ?: 1000.0)<1000 -> l("رؤية أقل من كيلومتر","Visibility below 1 km")
            (hour.rougherWave ?: 0.0)>=2 -> l("موج عالٍ","High waves")
            (hour.strongerWind ?: 0.0)>=20 || (hour.gustKn ?: 0.0)>=25 -> l("رياح أو هبّات قوية","Strong winds or gusts")
            risk==BoatRisk.HIGH -> l("رياح قوية مع موج يتجاوز مترًا","Strong wind with waves over 1 m")
            (hour.rougherWave ?: 0.0)>=1 -> l("الموج متر أو أكثر","Waves at least 1 m")
            (hour.gustKn ?: 0.0)>=15 || (hour.strongerWind ?: 0.0)>=15 -> l("رياح أو هبّات ملحوظة","Elevated winds or gusts")
            (hour.currentKmh ?: 0.0)>=2*1.852 -> l("تيار سطحي قوي","Strong surface current")
            risk==BoatRisk.CAUTION -> l("موج متقارب","Short wave period")
            else -> ""
        }
        if (!stale && cause.isNotEmpty()) Text(cause)
        Text(l("نعرض أعلى تقدير للنموذجين. قد تكون موجات منفردة أعلى بكثير.",
            "Higher of the two forecasts. Individual waves can be much larger."),
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun signedChange(n:Double, unit:String) = ltrValue((if (n>0) "+" else "")+fmtPoint(n,1)+unit)

@Composable internal fun WaterPanel(hour: CoastHour,env: Environment,stale: Boolean,
    comparison: CatchComparison?, profile: FishProfile?) {
    val ar=LocalArabic.current
    ReadingBlock(if(ar)"حرارة سطح البحر" else "Sea surface temperature",SeaIcon.TEMP,
        hour.tempC?.let { ltrValue(fmtPoint(it,1)+" °C") } ?: "—",
        temperatureTip(hour,env.tempChange,stale,comparison)) {
        if (!stale && comparison != null && profile != null)
            Text(profile.title(ar) + if(ar) " • ضمن درجة واحدة من هذه الحرارة مقارنة ببقية رحلاتك" else
                " • within one degree of this temperature vs other trips",style=MaterialTheme.typography.bodySmall)
        env.tempChange?.let { Text((if(ar)"التغيّر خلال يوم  " else "24 h change  ")+signedChange(it," °C")) }
        env.tempAnomaly?.let { Text((if(ar)"الفرق عن المعتاد  " else "Compared to usual  ")+signedChange(it," °C")) }
    }
}
