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
import androidx.compose.ui.unit.LayoutDirection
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

@Composable private fun CoastStatusText(state: CoastState, now: Long) {
    val ar = LocalArabic.current
    val warning = coastWarning(state, ar)
    val loading = state.status == CoastStatus.LOADING
    if (warning != null) {
        Text(warning, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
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

@Composable internal fun CoastReading(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable private fun ForecastTrend(hours: List<CoastHour>, selected: Int, units: String) {
    if (hours.size < 2) return
    val ar = LocalArabic.current
    var waves by rememberSaveable { mutableStateOf(false) }
    val values = hours.map { if (waves) it.waveM else it.windKn }
    val top = values.filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: return
    val ink = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.outlineVariant
    val cursor = MaterialTheme.colorScheme.onSurface
    val upper = if (waves) top.measure(" m", 2) else top.knots(units, ar)
    val value = if (waves) values[selected].measure(" m", 2) else values[selected].knots(units, ar)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(!waves, { waves = false }, label = { Text(if (ar) "الرياح" else "Wind") })
        FilterChip(waves, { waves = true }, label = { Text(if (ar) "الموج" else "Waves") })
        Text(value, style = MaterialTheme.typography.titleMedium, color = ink)
    }
    Text((if (waves) "MFWAM" else "IFS") + (if (ar) "  ·  أقصى قيمة " else "  ·  Peak ") + upper,
        style = MaterialTheme.typography.bodySmall)
    Canvas(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 10.dp, vertical = 6.dp)) {
        fun x(i: Int): Float {
            val p = i.toFloat() / values.lastIndex
            return size.width * (if (layoutDirection == LayoutDirection.Rtl) 1f-p else p)
        }
        fun point(i: Int) = values[i]?.let { Offset(x(i), size.height * (1f - (it/top).toFloat())) }
        for (i in 0..2) {
            val y = size.height * i / 2
            drawLine(guide, Offset(0f,y), Offset(size.width,y), 1.dp.toPx())
        }
        for (i in 1..values.lastIndex) {
            val a = point(i-1) ?: continue
            val b = point(i) ?: continue
            drawLine(ink, a, b, 2.dp.toPx(), StrokeCap.Round)
        }
        drawLine(cursor, Offset(x(selected),0f), Offset(x(selected),size.height), 1.dp.toPx())
        point(selected)?.let { drawCircle(cursor, 4.dp.toPx(), it) }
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
    var learning by remember { mutableStateOf(settings.getBoolean("learnTrips",false)) }
    var buffer by remember { mutableIntStateOf(settings.getInt("travelMin",0)) }
    var warningLocal by remember { mutableStateOf(settings.getBoolean("localWarning",false)) }
    val channel = state.site == 14
    val stale = state.snapshot?.let { now - it.updated >= 21600L } == true
    fun choose(epoch: Long) {
        chosenHour = if (epoch == now.floorHour()) 0L else epoch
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
    val pattern by key(samples) {
        produceState<LocalPattern?>(null) {
            if (learning) value=withContext(Dispatchers.Default) { LocalPattern.train(samples.takeLast(360)) }
        }
    }
    val report = remember(series,sky,now,day,channel,stale) {
        if (hours.isEmpty()) null else fishingReport(hours,day,sky,now,channel,stale)
    }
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
    val prior = remember(samples,day) { samples.filter { it.epoch.adenDate() < day } }
    val pressureCatch = remember(prior,hour?.pressure) { compareEffort(prior,"pressure",hour?.pressure) }
    val temperatureCatch = remember(prior,hour?.tempC) { compareEffort(prior,"temperature",hour?.tempC) }
    val plan by key(day,site,sky,report,historical,pattern,buffer,warningLocal,stale) {
        produceState<TripPlan?>(null,now) {
            value=withContext(Dispatchers.Default) {
                tripPlan(day,sky,now,report,historical,pattern,buffer,channel || warningLocal || stale,state.site)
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
    if (pinClock) {
        ReportClock(time, ::choose)
        Spacer(Modifier.height(6.dp))
    }
    val warning = coastWarning(state, ar)
    if (warning != null && list.firstVisibleItemIndex > (if (pinClock) 0 else 1)) {
        Text(warning, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        if (!pinClock) item { ReportClock(time, ::choose) }
        item {
            CoastStatusText(state, now)
            SitePicker(state, model, fix)
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                time.days.forEach { date ->
                    FilterChip(day == date, { choose(time.onDay(date,now,hours)) },
                        label = { Text(dayCaption(date,now.adenDate(),ar)) })
                }
                if (chosenHour != 0L) TextButton({ chosenHour=0L }) { Text(label("الآن","Now")) }
            }
        }
        item {
            val chart=plan
            if (chart==null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else FishingDayCard(chart,time,now,channel,stale,warningLocal,buffer,boat,::choose)
        }
        item {
            val tide = remember(day,series,historical,now.adenDate(),hours.isEmpty()) {
                if (series == null || hours.isEmpty()) null else tideDay(day,series,historical,now)
            }
            TidePanel(site,time,sky,hour,conditions?.tideRate,motion,moment,boat,tide,stale,profile,samples,
                pattern?.usesRange == true,::choose)
        }
        item {
            PlanOptions(learning,{learning=it;settings.edit().putBoolean("learnTrips",it).apply()},
                buffer,{buffer=it;settings.edit().putInt("travelMin",it).apply()},
                warningLocal,{warningLocal=it; settings.edit().putBoolean("localWarning",it).apply()},profiles,profileIndex,{profileIndex=it},
                samples.map { it.epoch.adenDate() }.distinct().size,pattern!=null,log)
        }
        if (hour != null && series != null && boat != null && conditions != null) {
            item {
                PressurePanel(site,hour,series,learning,conditions,stale,pressureCatch,profile)
            }
            item { WindPanel(hour,stale) }
            item { CurrentPanel(hour,state.site,stale) }
            item { BoatPanel(hour,channel,stale,boat) }
            item { WaterPanel(hour,conditions,stale,temperatureCatch,profile) }
            item {
                OutlinedButton({advanced = !advanced},Modifier.fillMaxWidth()) {
                    SeaSymbol(SeaIcon.DETAILS)
                    Spacer(Modifier.width(8.dp))
                    Text(if(advanced)label("إخفاء التفاصيل","Hide details")
                        else label("تفاصيل النماذج والمدّ • 72 ساعة","Models & tides • 72 hours"))
                }
            }
            if (advanced) {
            item { CoastPanel(label("تغيّر الرياح والموج","Wind and wave trends"),SeaIcon.WAVES) {
                TipLine(boat)
                Text(label("بُعد الخلية عن المنطقة • الرياح ","Grid offset • wind ") +
                    series.windKm.measure(" km")+label("  البحر ","  sea ")+series.seaKm.measure(" km"),
                    style=MaterialTheme.typography.bodySmall)
                Text(hour.epoch.adenLines())
                ForecastTrend(hours, selected, units)
                if(hours.size>1) Slider(value=selected.toFloat(),onValueChange={ choose(hours[kotlin.math.round(it).toInt()].epoch) },
                    valueRange=0f..hours.lastIndex.toFloat(), steps=hours.size-2)
                Text(label("نهاية التوقعات  ","Coverage ends  ")+(hours.last().epoch+3600).adenLines(),
                    style=MaterialTheme.typography.bodySmall)
            } }
            item { CoastPanel(label("الرياح على ارتفاع 10 أمتار", "Wind at 10 metres"),SeaIcon.WIND) {
                TipLine(windTip(hour,stale))
                CoastReading("ECMWF IFS", hour.windKn.knots(units, ar))
                CoastReading("GFS", hour.gfsKn.knots(units, ar))
                CoastReading(label("الهبّات", "Gusts"), hour.gustKn.knots(units, ar))
                CoastReading(label("تهبّ من", "From"), hour.from.measure("°", 0))
                HorizontalDivider()
                CoastReading(label("الرؤية", "Visibility"), hour.visibilityM?.div(1000)?.measure(" km") ?: "—")
                CoastReading(label("احتمال الهطول", "Precipitation chance"), hour.rainChance.measure("%", 0))
                CoastReading(label("الضغط", "Pressure"), hour.pressure.measure(" hPa", 0))
            } }
            item { CoastPanel(label("الموج والموج الطويل", "Waves & swell"),SeaIcon.WAVES) {
                TipLine(boat)
                CoastReading("MFWAM", hour.waveM.measure(" m", 2))
                CoastReading("ECMWF WAM", hour.wamM.measure(" m", 2))
                CoastReading(label("الموج من • الفترة", "Waves from • period"),
                    hour.waveFrom.measure("°", 0) + " · " + hour.periodS.measure(" s"))
                CoastReading(label("ارتفاع الموج الطويل", "Swell height"), hour.swellM.measure(" m", 2))
                DirectionLine(hour.swellFrom,true,label("الموج الطويل ","Swell "))
                CoastReading(label("الموج الطويل من • الفترة", "Swell from • period"),
                    hour.swellFrom.measure("°", 0) + " · " + hour.swellS.measure(" s"))
            } }
            item { SeaLevel(hour, series.turns(day), units, state.site, motion, stale) }
            item { CoastPanel(label("كيف نقرأ التقرير؟","How to read the report"),SeaIcon.DETAILS) {
                Text(label("الصف الأول يوضح توافق الشمس والقمر. الفترات الرئيسية ساعة قبل العبور وبعده، والثانوية نصف ساعة قبل طلوع القمر أو غروبه وبعده. تزداد الإشارة عند تزامنها مع الشروق أو الغروب.",
                    "Major windows extend one hour either side of a transit. Minor windows span half an hour either side of moonrise or moonset. Sunrise and sunset overlap increases the signal."))
                Text(label("نستبعد الخطر ونقص البيانات والليل من ترشيح القارب. داخل الفئة نفسها نرجّح الإشارة ثم هدوء البحر. يتعلم التخصيص اختياريًا من مصيدك في ظروف مشابهة للمد والتيار والقمر والضغط والحرارة. الألوان لا تمثل احتمالًا.",
                    "Boat suggestions exclude danger, gaps and night. Within a risk class, signal and calmer water guide the ranking. Optional learning compares catches by tide, current, moon, pressure and temperature. Colors are not probabilities."))
                Text(label("تقدير تجريبي لقارب صغير مكشوف. الحذر من موج متر أو رياح أو هبّات 15 عقدة أو تيار عقدتين أو موج متقارب. نستبعد الرؤية دون كيلومتر. لا نجلب التحذيرات الرسمية تلقائيًا.",
                    "Trial screen for a small boat. Caution at 1 m waves, 15 kn wind or gusts, 2 kn currents or close waves. Visibility below 1 km is excluded. Check official warnings separately."))
                Text(label("الضغط المتوسط في هذا العرض من 1010 إلى 1016 هكتوباسكال. التصنيف تقريبي، وليس مقياسًا لشهية السمك.",
                    "The display uses 1010–1016 hPa as a middle band, not a feeding threshold."))
                SourceLink(label("إرشادات الطقس للقوارب","Boating weather guidance"),"https://www.marinesafety.sa.gov.au/your-safety-and-operations/weather")
                SourceLink(label("دليل اختيار الجيغ","Choosing a jig"),"https://fish.shimano.com/en-US/news/news-listing/jig-selection-benny-ortiz.html")
            } }
            }
        } else if (hours.isNotEmpty()) {
            item {
                TextButton(onClick = {
                    choose(hours.minBy { kotlin.math.abs(it.epoch-time.epoch) }.epoch)
                }) {
                    Text(label("عرض أقرب ساعة لها توقعات بحرية", "Show nearest hour with a marine forecast"))
                }
            }
        } else {
            item {
                Text(label("تعمل الملاحة وحساب الشمس والقمر دون اتصال. حدّث عبر الإنترنت لاستلام التوقعات.",
                    "Navigation, sun and moon work offline. Connect to download forecasts."))
            }
        }
        item { SkyPanel(day, sky, moment) }
        if (learning) item { FishingPanel(site, time.epoch) }
        item { CoastSetting(state.auto, model::setAuto) }
        item {
            Text(label("توقعات إرشادية فقط. لا تعتمد عليها وحدها لاتخاذ قرار الإبحار.",
                "Forecast guidance only. Do not rely on it alone to decide whether to sail."),
                color = MaterialTheme.colorScheme.error)
            Text("Open-Meteo · ECMWF · NOAA/NCEP · Météo-France · Copernicus Marine · Astronomy Engine",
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

@Composable private fun SeaLevel(hour: CoastHour, turns: List<Pair<CoastHour, Boolean>>, units: String, site: Int,
    motion: TideMotion?, stale: Boolean) {
    val ar = LocalArabic.current
    fun l(a: String, e: String) = if (ar) a else e
    CoastPanel(l("حرارة البحر والتيارات والمدّ", "Sea temperature, currents & tides"),SeaIcon.TIDE) {
        TipLine(currentTip(hour,stale))
        if (!stale && motion != null) Text(motion.title(ar),style=MaterialTheme.typography.titleSmall)
        CoastReading(l("حرارة السطح", "Surface temperature"), hour.tempC.measure(" °C"))
        CoastReading(l("التيار باتجاه", "Current towards"), hour.currentTo.measure("°", 0))
        CoastReading(l("سرعة التيار", "Current speed"),
            hour.currentKmh?.let { localizedSpeed(it / 3.6, units, ar) } ?: "—")
        CoastReading(l("المنسوب عن المتوسط العالمي", "Level relative to global mean"), hour.levelM.measure(" m", 2))
        Text(l("قمم وقيعان المنسوب ضمن الساعات المحفوظة", "Modeled high and low water in saved hours"),
            style = MaterialTheme.typography.labelLarge)
        if (turns.isEmpty()) Text("—")
        turns.forEach { (turn, high) ->
            CoastReading(if (high) l("مدّ تقريبي", "Approx. high") else l("جزر تقريبي", "Approx. low"),
                ltrValue(turn.epoch.clock()) + " · " + turn.levelM.measure(" m", 2))
        }
        Text(l("تقدير كل ساعة. المنسوب ليس عمق الماء، ولا يصلح لتخطيط الملاحة الساحلية.",
            "Hourly estimates. Not water depth or a substitute for official tide tables."),
            style = MaterialTheme.typography.bodySmall)
        if (site == 0 || site == 1 || site == 12)
            SourceLink(l("جدول ميناء عدن الرسمي (إنترنت)", "Port of Aden tide tables (online)"),
                "https://www.portofaden.net/ar/tides")
    }
}

@Composable private fun SkyPanel(day: LocalDate, sky: CoastSky?, moment: Long) {
    val ar = LocalArabic.current
    fun l(a: String, e: String) = if (ar) a else e
    val names = if (ar) listOf("محاق","هلال متزايد","التربيع الأول","أحدب متزايد","بدر","أحدب متناقص","التربيع الأخير","هلال متناقص")
        else listOf("New moon","Waxing crescent","First quarter","Waxing gibbous","Full moon","Waning gibbous","Last quarter","Waning crescent")
    CoastPanel(l("الشمس والقمر • حساب محلي", "Sun & moon • calculated offline"),SeaIcon.SUN) {
        val window = sky?.events?.firstOrNull { moment in it.start until it.end }
            ?: sky?.events?.filter { it.start > moment }?.minByOrNull { it.start }
        if (sky != null) {
            Text(when {
                window == null -> l("انتهت فترات القمر لهذا اليوم","No more lunar windows today")
                window.start <= moment -> l("ضمن فترة قمرية • ","In a lunar window • ") + window.label(ar)
                else -> l("الفترة القمرية التالية  ","Next lunar window  ") + ltrValue(window.start.clock())
            },style=MaterialTheme.typography.titleSmall)
        }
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
            sky.events.forEach { window ->
                val time=window.start.clock()+" – "+window.end.clock()
                CoastReading(window.label(ar)+(if(window.solar(sky)) " ☀" else ""),ltrValue(time))
            }
            Text(l("☀ تزامن مع شروق الشمس أو غروبها. قد تمتد الفترة عبر منتصف الليل.",
                "☀ Overlap with sunrise or sunset. A period can cross midnight."),style=MaterialTheme.typography.bodySmall)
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
            Text(ltrValue(slot.clock()+" – "+(slot+10800).clock()))
            CoastReading(l("رحلات مسجلة", "Logged trips"), history.trips.toString())
        } else Text(l("أضف مدة الصيد مع الموقع في سجل المصيد، بما فيها الرحلات بلا صيد.",
            "Log time fished and a location in the catch log, including zero-catch trips."))
    }
}
