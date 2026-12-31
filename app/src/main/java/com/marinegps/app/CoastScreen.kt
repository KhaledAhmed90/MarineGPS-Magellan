package com.marinegps.app

import android.location.Location
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay

import kotlinx.coroutines.withContext
import org.json.JSONArray

private fun lastUpdate(state: CoastState, ar: Boolean): String {
    val updated = state.snapshot?.updated
        ?: return if (ar) "لا يوجد تحديث محفوظ حتى الآن" else "No forecast saved yet"
    return (if (ar) "آخر تحديث بتوقيت عدن " else "Last updated in Aden time ") + updated.adenLines()
}

internal fun coastWarning(state: CoastState, ar: Boolean): String? {
    val reason = when (state.status) {
        CoastStatus.OFFLINE -> if (ar) "أنت غير متصل بالإنترنت" else "You are offline"
        CoastStatus.FAILED -> if (ar) "تعذّر تحديث توقعات البحر" else "Marine forecast update failed"
        else -> return null
    }
    return reason + "\n" + lastUpdate(state, ar)
}

@Composable private fun coastNow(): Long {
    val now by produceState(Instant.now().epochSecond) {
        while (true) {
            value = Instant.now().epochSecond
            delay(30_000)
        }
    }
    return now
}

internal fun Double?.measure(unit: String, decimals: Int = 1) =
    this?.let { ltrValue(String.format(Locale.US, "%." + decimals + "f", it) + unit) } ?: "—"

private fun Double?.knots(units: String, ar: Boolean) = this?.let { localizedSpeed(it * 1852 / 3600, units, ar) } ?: "—"

@Composable private fun CoastStatusText(state: CoastState, now: Long, warningPinned: Boolean = false) {
    val ar = LocalArabic.current
    val warning = coastWarning(state, ar)
    val loading = state.status == CoastStatus.LOADING
    if (warning != null) {
        if (!warningPinned) Text(warning, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    } else {
        if (loading || state.status == CoastStatus.UPDATING) {
            Text(if (ar) "جارٍ تحميل التوقعات…" else "Loading forecast…")
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (!loading) Text(lastUpdate(state, ar), style = MaterialTheme.typography.bodySmall)
        if (state.status == CoastStatus.PAUSED)
            Text(if (ar) "التحديث التلقائي متوقف" else "Automatic refresh is off")
    }
    state.snapshot?.let { saved ->
        val series = saved.sites[state.site]
        val end = series.hours.last().epoch + 3600
        if (series.remaining(now).isEmpty() || now < saved.updated - 60)
            Text(if (ar) "الوقت خارج فترة التوقعات المحفوظة" else "Outside saved forecast period",
                color = MaterialTheme.colorScheme.error)
        else if (now - saved.updated >= 6 * 3600)
            Text((if (ar) "بيانات قديمة • تنتهي في " else "Older forecast • ends ") + end.adenLines(),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable internal fun CoastSummary(state: CoastState, open: () -> Unit) {
    val ar = LocalArabic.current
    val now = coastNow()
    val current = state.snapshot?.takeIf { now >= it.updated - 60 }?.sites?.get(state.site)?.remaining(now)?.firstOrNull()
    val colors = MaterialTheme.colorScheme
    Card(onClick = open, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (colors.isDay) colors.primaryContainer else colors.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                SeaSymbol(SeaIcon.FISH)
                Text((if (ar) "البحر والصيد  ·  " else "Sea & fishing  ·  ") + coastSites[state.site].label(ar),
                    style = MaterialTheme.typography.titleMedium)
            }
            current?.let {
                if (now - (state.snapshot?.updated ?: 0L) < 21600L) {
                    val risk = it.boatRisk(state.site == 14)
                    Text(risk.title(ar), style = MaterialTheme.typography.titleSmall,
                        color = if (colors.isDay) risk.tint() else LocalContentColor.current)
                }
                Text((if (ar) "الرياح  " else "Wind  ") + windBoth(it.strongerWind,ar))
                Text((if (ar) "الموج  " else "Waves  ") + it.rougherWave.measure(" m",2) +
                    (if(ar) "    حرارة البحر  " else "    Sea  ") + it.tempC.measure(" °C"))
            }
            CoastStatusText(state, now)
            Text(if (ar) "عرض التوقعات والقمر ومناطق الساحل" else "View forecast, moon and coastal areas",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable internal fun CoastSetting(enabled: Boolean, onChange: (Boolean) -> Unit) {
    val ar = LocalArabic.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(if (ar) "تحديث البحر عند فتح التطبيق" else "Refresh marine forecasts on open",
                style = MaterialTheme.typography.titleMedium)
            Text(if (ar) "يطلب نقاطًا ساحلية ثابتة فقط. يبقى موقعك وسجلّك على الهاتف."
                else "Only fixed coastal points are requested. GPS and catch logs stay on this phone.",
                style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = enabled, onCheckedChange = onChange)
    }
}

@Composable internal fun CoastPanel(title: String, icon: SeaIcon, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                SeaSymbol(icon)
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CoastReading(label: String, value: String) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.padding(end=8.dp))
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable private fun ForecastTrend(hours: List<CoastHour>, selected: Int, units: String, choose:(Long)->Unit) {
    if (hours.isEmpty()) return
    val ar = LocalArabic.current
    var waves by rememberSaveable { mutableStateOf(false) }
    val values = hours.map { if (waves) it.waveM else it.windKn }
    val top = values.filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: 1.0
    fun fraction(i:Int): Float {
        if (values.size==1) return .5f
        val p=i.toFloat()/values.lastIndex
        return if (ar) 1f-p else p
    }
    val marks=chartMarks(values,::fraction)
    val scheme=MaterialTheme.colorScheme
    val ink = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.outlineVariant
    val cursor = MaterialTheme.colorScheme.onSurface
    fun reading(i:Int) = if (waves) values.getOrNull(i).measure(" m", 2) else values.getOrNull(i).knots(units, ar)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(!waves, { waves = false }, label = { Text(if (ar) "الرياح" else "Wind") })
        FilterChip(waves, { waves = true }, label = { Text(if (ar) "الموج" else "Waves") })
        Column(Modifier.weight(1f)) {
            Text(reading(selected), style = MaterialTheme.typography.titleMedium, color = ink)
            Text(if (waves) "MFWAM" else "IFS", style=MaterialTheme.typography.labelSmall)
        }
    }
    if (marks.isEmpty()) {
        Text(if(ar)"لا توجد قراءات متاحة" else "No readings available",style=MaterialTheme.typography.bodySmall)
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal=9.dp)) {
        Canvas(Modifier.fillMaxWidth().height(84.dp)) {
            val pad=8.dp.toPx()
            fun x(i: Int) = size.width*fraction(i)
            fun point(i: Int) = values[i]?.let { Offset(x(i), pad+(size.height-2*pad)*(1f-(it/top).toFloat())) }
            for (i in 0..2) {
                val y = pad+(size.height-2*pad)*i/2
                drawLine(guide, Offset(0f,y), Offset(size.width,y), 1.dp.toPx())
            }
            for (i in 1..values.lastIndex) {
                val a = point(i-1) ?: continue
                val b = point(i) ?: continue
                drawLine(ink, a, b, 2.dp.toPx(), StrokeCap.Round)
            }
            if (selected in values.indices) {
                drawLine(cursor, Offset(x(selected),0f), Offset(x(selected),size.height), 1.dp.toPx())
                point(selected)?.let { drawCircle(cursor, 4.dp.toPx(), it) }
            }
            drawMarks(marks,scheme.plots,scheme.surface,cursor,selected,::point)
        }
        MarkCaptions(marks,
            if(ar) (if(waves)"أدنى موج" else "أخف رياح") else if(waves)"Min wave" else "Min wind",
            if(ar) (if(waves)"أعلى موج" else "أقوى رياح") else if(waves)"Max wave" else "Max wind",
            value=::reading,time={hours[it].epoch},multipleDays=hours.first().epoch.adenDate()!=hours.last().epoch.adenDate(),
            choose=choose)
    }
}

@Composable private fun SitePicker(state: CoastState, model: CoastModel, fix: Location?) {
    val ar = LocalArabic.current
    val site = coastSites[state.site]
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
            SeaSymbol(SeaIcon.PIN)
            Spacer(Modifier.width(6.dp))
            Text((if (ar) "المنطقة  ·  " else "Area  ·  ") + site.label(ar) + "   ▾")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            coastSites.forEachIndexed { i, loc ->
                DropdownMenuItem(text = { Text(loc.label(ar) + if (state.site == i) "  ✓" else "") },
                    onClick = { menu = false; model.select(i) })
            }
        }
    }
    if (fix != null) {
        val nearest = coastSites.indices.minBy { i ->
            targetMetrics(fix.latitude, fix.longitude, coastSites[i].lat, coastSites[i].lon).meters
        }
        val p = coastSites[nearest]
        val km = targetMetrics(fix.latitude, fix.longitude, p.lat, p.lon).meters / 1000
        TextButton(onClick = { model.select(nearest) }) {
            Text((if (ar) "الأقرب لموقعك " else "Nearest public point ") + p.label(ar) + " · " + km.measure(" km"))
        }
    }
    if (state.site == 14 || state.site == 11)
        Text(if (ar) "الشبكة لا تمثّل تفاصيل التيارات داخل المضيق. لا تستخدمها للعبور."
            else "Grid data cannot resolve channel currents. Do not use for passage planning.",
            color = MaterialTheme.colorScheme.error)
}

@Composable internal fun CoastScreen(
    state: CoastState, model: CoastModel, units: String, fix: Location?, back: () -> Unit, log: () -> Unit
) {
    val ar = LocalArabic.current
    fun label(a: String, e: String) = if (ar) a else e
    val now = coastNow()
    val site = coastSites[state.site]
    val series = state.snapshot?.takeIf { now >= it.updated - 60 }?.sites?.get(state.site)
    val hours = remember(series, now) { series?.remaining(now).orEmpty() }
    var chosenHour by rememberSaveable { mutableLongStateOf(0L) }
    val time = remember(now, chosenHour, hours) { reportTime(now, chosenHour, hours) }
    val selected = time.readingIndex
    val list = rememberLazyListState()
    var advanced by rememberSaveable { mutableStateOf(false) }
    val hour = hours.getOrNull(selected)
    val day = time.day
    val sky by key(day, site) { produceState<CoastSky?>(null, day, site) {
        value = null
        value = withContext(Dispatchers.Default) { runCatching { coastSky(site, day) }.getOrNull() }
    } }
    val context = LocalContext.current
    val settings = remember { context.getSharedPreferences("coast_settings",0) }
    val depthKey="targetDepth_${state.site}"
    var depth by remember(state.site) { mutableIntStateOf(settings.getInt(depthKey,20).coerceIn(5,80)) }
    val layer=state.currents?.layer(state.site,depth,now)
    var learning by remember { mutableStateOf(settings.getBoolean("learnTrips",false)) }
    var buffer by remember { mutableIntStateOf(settings.getInt("travelMin",0)) }
    var warningLocal by remember { mutableStateOf(settings.getBoolean("localWarning",false)) }
    val channel = state.site == 14
    val stale = state.snapshot?.let { now - it.updated >= 21600L } == true
    fun choose(epoch: Long) {
        chosenHour = if (epoch == now.floorHour()) 0L else epoch
    }
    fun stepHour(epoch: Long) {
        // Apply the same anchor in the very next layout pass, before any changed
        // card heights can shift a reader who is partway down the report.
        if (list.firstVisibleItemIndex > 0) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        choose(epoch)
    }
    val historical by key(state.site,state.snapshot?.updated) {
        produceState<CoastHistory>(emptyMap()) {
            value=withContext(Dispatchers.IO) { CoastArchive(context.filesDir).history(state.site,state.snapshot) }
        }
    }
    val groups by key(site,learning) {
        produceState<Map<FishProfile,List<CatchSample>>>(emptyMap()) {
            if (learning) value=withContext(Dispatchers.Default) {
                val raw=context.getSharedPreferences("marine_fishing",0).getString("entries","[]")
                runCatching { learningGroups(JSONArray(raw),state.site,now) }.getOrDefault(emptyMap())
            }
        }
    }
    val profiles = remember(groups) { groups.keys.sortedByDescending { groups[it]?.size } }
    var profileIndex by remember(site,groups) { mutableIntStateOf(0) }
    val samples=groups[profiles.getOrNull(profileIndex)].orEmpty()
    val prior = remember(samples,day) { samples.filter { it.epoch.adenDate() < day } }
    val pattern by key(prior) {
        produceState<LocalPattern?>(null) {
            if (learning) value=withContext(Dispatchers.Default) { LocalPattern.train(prior.takeLast(360)) }
        }
    }
    val report = remember(series,sky,now,day,channel,stale) {
        if (hours.isEmpty()) null else fishingReport(hours,day,sky,now,channel,stale)
    }
    val factors = remember(report,series,stale) { dayFactors(report,series,stale) }
    val moment = if (time.epoch == now.floorHour()) now else time.epoch
    val conditions = remember(historical,hour,now.floorHour()) {
        hour?.let { environment(historical,it.epoch,now) }
    }
    val motion = remember(series,hour,moment) {
        if (hour == null || series == null) null else series.motionAt(moment)
    }
    val boat = hour?.let { boatTip(it,channel,stale,warningLocal,
        report?.slots?.getOrNull(time.epoch.localHour())?.daylight == true) }
    val profile = profiles.getOrNull(profileIndex)
    val pressureCatch = remember(prior,hour?.pressure) { compareEffort(prior,"pressure",hour?.pressure) }
    val temperatureCatch = remember(prior,hour?.tempC) { compareEffort(prior,"temperature",hour?.tempC) }
    val plan by key(day,site,sky,report,historical,pattern,buffer,warningLocal,stale) {
        produceState<TripPlan?>(null,now,layer) {
            value=withContext(Dispatchers.Default) {
                tripPlan(day,sky,now,report,historical,pattern,buffer,channel || warningLocal || stale,state.site,
                    layer,stale || hours.isEmpty())
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = back) { Text(tr("Back")) }
        Text(label("البحر والصيد", "Sea & fishing"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = { model.refresh(manual = true) },
            enabled = state.status != CoastStatus.UPDATING && state.status != CoastStatus.LOADING) {
            SeaSymbol(SeaIcon.REFRESH,modifier=Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(label("تحديث", "Refresh"))
        }
    }
    // Keep the selected time visible while reading the panels. Scroll it with
    // the content when landscape or large text leaves little vertical space.
    val config = LocalConfiguration.current
    val pinClock = config.screenHeightDp / config.fontScale >= 500
    val tide = remember(day,series,historical,now.adenDate(),hours.isEmpty()) {
        if (series == null || hours.isEmpty()) null else tideDay(day,series,historical,now)
    }
    val earlierLevel = hour == null && tide?.levels?.get(time.epoch.localHour()) != null
    if (pinClock) {
        ReportClock(time, ::stepHour, earlierLevel)
        Spacer(Modifier.height(6.dp))
    }
    val warning = coastWarning(state, ar)
    if (warning != null && pinClock) {
        Text(warning, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        if (!pinClock) item("clock") { ReportClock(time, ::stepHour, earlierLevel) }
        item("site") {
            CoastStatusText(state, now,warningPinned=pinClock)
            SitePicker(state, model, fix)
        }
        item("dates") {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                time.days.forEach { date ->
                    FilterChip(day == date, { choose(time.onDay(date,now,hours)) },
                        label = { Text(dayCaption(date,now.adenDate(),ar)) })
                }
                TextButton({ chosenHour=0L }, enabled = chosenHour != 0L) { Text(label("الآن","Now")) }
            }
            if (hour == null && hours.isNotEmpty()) TextButton(onClick = {
                choose(hours.minBy { kotlin.math.abs(it.epoch-time.epoch) }.epoch)
            }) {
                Text(label("عرض أقرب ساعة لها توقعات بحرية", "Show nearest hour with a marine forecast"))
            }
        }
        item("chart") {
            val chart=plan
            if (chart==null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else FishingDayCard(chart,time,now,channel,stale,warningLocal,buffer,boat,layer,::choose)
        }
        item("tide") {
            TidePanel(site,time,sky,hour,conditions?.tideRate,motion,moment,boat,tide,stale,profile,samples,
                pattern?.usesRange == true,::stepHour)
        }
        item("options") {
            PlanOptions(learning,{learning=it;settings.edit().putBoolean("learnTrips",it).apply()},
                buffer,{buffer=it;settings.edit().putInt("travelMin",it).apply()},
                warningLocal,{warningLocal=it; settings.edit().putBoolean("localWarning",it).apply()},profiles,profileIndex,{profileIndex=it},
                samples.map { it.epoch.adenDate() }.distinct().size,pattern!=null,log)
        }
        if (hours.isNotEmpty() && series != null) {
            // A full-day chart includes hours before and after marine coverage.
            // Keep every section in place, without borrowing another hour's values.
            fun reading(key: String, title: String, icon: SeaIcon, render: @Composable (CoastHour) -> Unit) {
                item(key) {
                    if (hour == null) {
                        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            SeaSymbol(icon,MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(title,Modifier.weight(1f))
                            Text("—")
                        }
                    } else render(hour)
                }
            }
            reading("pressure",label("ضغط الجو والصيد","Air pressure & fishing"),SeaIcon.PRESSURE) {
                PressurePanel(site,it,series,learning,requireNotNull(conditions),stale,pressureCatch,profile,factors?.pressure)
            }
            reading("wind",label("سرعة الرياح","Wind speed"),SeaIcon.WIND) { WindPanel(it,stale,factors?.wind) }
            reading("current",label("سرعة التيار السطحي","Surface current"),SeaIcon.CURRENT) {
                CurrentPanel(it,state.site,stale,factors?.current,units,layer,depth) { meters ->
                    depth=meters.coerceIn(5,80)
                    settings.edit().putInt(depthKey,depth).apply()
                }
            }
            reading("boat",label("الموج وصيد القارب الصغير","Waves & small-boat fishing"),SeaIcon.BOAT) {
                BoatPanel(it,channel,stale,requireNotNull(boat))
            }
            reading("temperature",label("حرارة سطح البحر","Sea surface temperature"),SeaIcon.TEMP) {
                WaterPanel(it,requireNotNull(conditions),stale,temperatureCatch,profile)
            }
            item("details") {
                OutlinedButton({advanced = !advanced},Modifier.fillMaxWidth()) {
                    SeaSymbol(SeaIcon.DETAILS)
                    Spacer(Modifier.width(8.dp))
                    Text(if(advanced)label("إخفاء التفاصيل","Hide details")
                        else label("تفاصيل النماذج • 72 ساعة","Forecast models • 72 hours"))
                }
            }
            if (advanced) {
                item("trend") { CoastPanel(label("تغيّر الرياح والموج","Wind and wave trends"),SeaIcon.WAVES) {
                    Text(label("بُعد الخلية عن المنطقة • الرياح ","Grid offset • wind ") +
                        series.windKm.measure(" km")+label("  البحر ","  sea ")+series.seaKm.measure(" km"),
                        style=MaterialTheme.typography.bodySmall)
                    ForecastTrend(hours, selected, units,::choose)
                    if (hours.size>1 && selected>=0) Slider(value=selected.toFloat(),
                        onValueChange={ choose(hours[kotlin.math.round(it).toInt()].epoch) },
                        valueRange=0f..hours.lastIndex.toFloat(), steps=hours.size-2)
                    Text(label("نهاية التوقعات  ","Coverage ends  ")+(hours.last().epoch+3600).adenLines(),
                        style=MaterialTheme.typography.bodySmall)
                } }
                val windTitle=label("الرياح على ارتفاع 10 أمتار", "Wind at 10 metres")
                reading("windModels",windTitle,SeaIcon.WIND) { h -> CoastPanel(windTitle,SeaIcon.WIND) {
                    CoastReading("ECMWF IFS", h.windKn.knots(units, ar))
                    CoastReading("GFS", h.gfsKn.knots(units, ar))
                    if (units == "m/s") CoastReading(label("الهبّات","Gusts"),h.gustKn.knots(units,ar))
                    CoastReading(label("تهبّ من", "From"), h.from.measure("°", 0))
                    HorizontalDivider()
                    CoastReading(label("الرؤية", "Visibility"), h.visibilityM?.div(1000)?.measure(" km") ?: "—")
                    CoastReading(label("احتمال الهطول", "Precipitation chance"), h.rainChance.measure("%", 0))
                } }
                val waveTitle=label("الموج والموج الطويل", "Waves & swell")
                reading("waveModels",waveTitle,SeaIcon.WAVES) { h -> CoastPanel(waveTitle,SeaIcon.WAVES) {
                    CoastReading("MFWAM", h.waveM.measure(" m", 2))
                    CoastReading("ECMWF WAM", h.wamM.measure(" m", 2))
                    CoastReading(label("الموج من • الفترة", "Waves from • period"),
                        h.waveFrom.measure("°", 0) + " · " + h.periodS.measure(" s"))
                    CoastReading(label("ارتفاع الموج الطويل", "Swell height"), h.swellM.measure(" m", 2))
                    DirectionLine(h.swellFrom,true,label("الموج الطويل ","Swell "))
                    CoastReading(label("الموج الطويل من • الفترة", "Swell from • period"),
                        h.swellFrom.measure("°", 0) + " · " + h.swellS.measure(" s"))
                } }
                item("help") { CoastPanel(label("كيف نقرأ التقرير؟","How to read the report"),SeaIcon.DETAILS) {
                    Text(label("الصف الأول يوضح توافق الشمس والقمر. الفترات الرئيسية ساعة قبل العبور وبعده، والثانوية نصف ساعة قبل طلوع القمر أو غروبه وبعده. تزداد الإشارة عند تزامنها مع الشروق أو الغروب.",
                        "Major windows extend one hour either side of a transit. Minor windows span half an hour either side of moonrise or moonset. Sunrise and sunset overlap increases the signal."))
                    Text(label("نستبعد الخطر ونقص البيانات والليل من ترشيح القارب. داخل الفئة نفسها نرجّح ملاءمة الفترة ثم مصيدك عند توفر مقارنة كافية. يتعلم التخصيص اختياريًا من مصيدك في ظروف مشابهة للمد والتيار والقمر والضغط والحرارة. الألوان لا تمثل احتمالًا.",
                        "Boat suggestions exclude danger, gaps and night. Within a risk class we compare suitability, then supported personal rates. Optional learning compares catches by tide, current, moon, pressure and temperature. Colors are not probabilities."))
                    Text(label("تقدير تجريبي لقارب صغير مكشوف. الحذر من موج متر أو رياح أو هبّات 15 عقدة أو تيار عقدتين أو موج متقارب. نستبعد الرؤية دون كيلومتر. لا نجلب التحذيرات الرسمية تلقائيًا.",
                        "Trial screen for a small boat. Caution at 1 m waves, 15 kn wind or gusts, 2 kn currents or close waves. Visibility below 1 km is excluded. Check official warnings separately."))
                    Text(label("كل بطاقة تقيّم عاملًا واحدًا. عدد الساعات يخصّ ما تتوفر له توقعات نهارية، ولا يعبّر عن احتمال المصيد أو أمان القارب.",
                        "Each card rates a single factor. Counts cover available daylight forecasts only. They do not measure catch probability or boating safety."))
                    Text(label("عند توفر مصيد كافٍ نقارن معدّلك في ضغوط مماثلة. وإلا نعرض استقرار الضغط فقط. تغيّر أقل من 0.5 هكتوباسكال خلال 3 ساعات يعني استقرارًا جيدًا، ومن 0.5 إلى أقل من 2 متوسطًا، ومن 2 فأكثر ضعيفًا. هذه حدود عرض تجريبية.",
                        "With enough timed catches, we compare your catch rates in similar pressure. Otherwise we show stability only. Experimental 3 h bands for absolute change in hPa are good below 0.5, fair below 2 and low from 2."))
                    Text(label("الضغط بين 1010 و1016 هكتوباسكال يُعرض كمتوسط. هذا وصف للقراءة فقط.",
                        "The middle pressure band of 1010–1016 hPa describes the reading only."))
                    SourceLink(label("إرشادات الطقس للقوارب","Boating weather guidance"),"https://www.marinesafety.sa.gov.au/your-safety-and-operations/weather")
                    SourceLink(label("دليل اختيار الجيغ","Choosing a jig"),"https://fish.shimano.com/en-US/news/news-listing/jig-selection-benny-ortiz.html")
                } }
            }
        } else {
            item("offline") {
                Text(label("تعمل الملاحة وحساب الشمس والقمر دون اتصال. حدّث عبر الإنترنت لاستلام التوقعات.",
                    "Navigation, sun and moon work offline. Connect to download forecasts."))
            }
        }
        item("sky") { SkyPanel(day, sky) }
        if (learning) item("catch") { FishingPanel(site, time.epoch) }
        item("settings") { CoastSetting(state.auto, model::setAuto) }
        item("sources") {
            Text(label("توقعات إرشادية فقط. لا تعتمد عليها وحدها لاتخاذ قرار الإبحار.",
                "Forecast guidance only. Do not rely on it alone to decide whether to sail."),
                color = MaterialTheme.colorScheme.error)
            Text("Open-Meteo · ECMWF · NOAA/NCEP · Météo-France · Copernicus Marine · HYCOM / FNMOC · Astronomy Engine",
                style = MaterialTheme.typography.bodySmall)
            Text(label("الأوقات بتوقيت عدن. يطبّق قسم التفاصيل وحدة السرعة المختارة في الإعدادات.",
                "Times are in Aden time. Detailed readings use your selected speed unit."),
                style = MaterialTheme.typography.bodySmall)
            SourceLink("Open-Meteo · CC BY 4.0", "https://open-meteo.com/en/licence")
        }
    }
}

@Composable internal fun SourceLink(text: String, url: String) {
    val uri = LocalUriHandler.current
    var failed by remember { mutableStateOf(false) }
    TextButton(onClick = { failed = runCatching { uri.openUri(url) }.isFailure }) { Text(text) }
    if (failed) Text(url)
}

@Composable private fun SkyPanel(day: LocalDate, sky: CoastSky?) {
    val ar = LocalArabic.current
    fun l(a: String, e: String) = if (ar) a else e
    val names = if (ar) listOf("محاق","هلال متزايد","التربيع الأول","أحدب متزايد","بدر","أحدب متناقص","التربيع الأخير","هلال متناقص")
        else listOf("New moon","Waxing crescent","First quarter","Waxing gibbous","Full moon","Waning gibbous","Last quarter","Waning crescent")
    CoastPanel(l("الشمس والقمر • حساب محلي", "Sun & moon • calculated offline"),SeaIcon.SUN) {
        val hijri = remember(day, ar) { day.hijriLabel(ar) }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(l("الميلادي  ", "Gregorian  ") + remember(day, ar) { day.weekdayAndDate(ar) })
            Text(l("الهجري  ", "Hijri  ") + (hijri ?: "—"), color = MaterialTheme.colorScheme.primary)
            Text(l("بتوقيت عدن • تقويم أم القرى", "Aden time • Umm al-Qura calendar"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (sky != null) {
            fun event(time: Long?) = time?.let { ltrValue(it.clock()) } ?: l("لا يحدث اليوم", "None today")
            CoastReading(l("الشروق", "Sunrise"), event(sky.sunrise))
            CoastReading(l("الغروب", "Sunset"), event(sky.sunset))
            HorizontalDivider()
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                SeaSymbol(SeaIcon.MOON)
                CoastReading(names[sky.phaseIndex], ltrValue("${sky.illuminated}%"))
            }
            CoastReading(l("طلوع القمر", "Moonrise"), event(sky.moonrise))
            CoastReading(l("غروب القمر", "Moonset"), event(sky.moonset))
            Text(l("الطور والإضاءة عند الظهر. الأفق الفعلي قد يختلف.", "Phase and light at noon. Actual horizon may differ."),
                style = MaterialTheme.typography.bodySmall)
        } else Text("—")
    }
}

@Composable private fun FishingPanel(site: CoastSite, selected: Long) {
    val ar = LocalArabic.current
    fun l(a: String, e: String) = if (ar) a else e
    val prefs = LocalContext.current.getSharedPreferences("marine_fishing", 0)
    val hour = selected.localHour()
    val record by produceState<CatchHistory?>(null, site, hour / 3) {
        value = null
        value = withContext(Dispatchers.Default) {
            runCatching { catchHistory(JSONArray(prefs.getString("entries","[]")), site, hour) }.getOrNull()
        }
    }
    CoastPanel(l("سجلّ الصيد ضمن 25 كم","Catch history within 25 km"),SeaIcon.HISTORY) {
        val slot = selected.adenDate().atStartOfDay(adenZone).toEpochSecond() + (hour / 3) * 10800
        val history = record
        if (history != null && history.minutes > 0) {
            Text(l("معدلك في هذه الفترة  ","Your rate in this time band  ") +
                history.fishPerHour.measure("",2) + l(" سمكة/ساعة"," fish/h"),style=MaterialTheme.typography.titleSmall)
            Text(clockRange(slot,slot+10800,ar))
            CoastReading(l("رحلات مسجلة", "Logged trips"), history.trips.toString())
        } else Text(l("أضف مدة الصيد مع الموقع في سجل المصيد، بما فيها الرحلات بلا صيد.",
            "Log time fished and a location in the catch log, including zero-catch trips."))
    }
}
