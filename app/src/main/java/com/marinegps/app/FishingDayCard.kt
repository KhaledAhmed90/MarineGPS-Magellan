package com.marinegps.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun dayCaption(day: LocalDate, today: LocalDate, ar: Boolean): String = when (day) {
    today -> if (ar) "اليوم" else "Today"
    today.plusDays(1) -> if (ar) "غدًا" else "Tomorrow"
    else -> day.format(DateTimeFormatter.ofPattern("d MMM", if (ar) Locale("ar") else Locale.US))
}

@Composable internal fun BoatRisk.tint(): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.4f
    return when (this) {
        BoatRisk.LOWER -> if (dark) Color(0xff70e6b1) else Color(0xff006544)
        BoatRisk.CAUTION -> if (dark) Color(0xffffcf72) else Color(0xff8a4b00)
        BoatRisk.HIGH -> if (dark) Color(0xffff9b98) else Color(0xffb02030)
        BoatRisk.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

internal fun BoatRisk.title(ar: Boolean): String = when (this) {
    BoatRisk.LOWER -> if (ar) "أهدأ نسبيًا • تحقّق قبل الخروج" else "Calmer • check before departure"
    BoatRisk.CAUTION -> if (ar) "حذر • قد يصعب الصيد من القارب" else "Caution • fishing may be difficult"
    BoatRisk.HIGH -> if (ar) "خطر مرتفع • أجّل صيد القارب" else "High risk • postpone boat fishing"
    BoatRisk.UNKNOWN -> if (ar) "لا تتوفر معطيات كافية للحكم" else "Insufficient data to assess"
}

@Composable private fun FishingChart(report: FishingReport, selected: Long, choose: (Long) -> Unit) {
    val ar = LocalArabic.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < .4f
    val green = if (dark) Color(0xff5ce2a4) else Color(0xff00815e)
    val blue = if (dark) Color(0xff6daecc) else Color(0xff407fa4)
    val amber = if (dark) Color(0xffffc05b) else Color(0xffc07300)
    val red = if (dark) Color(0xffff8078) else Color(0xffc53642)
    val ink = MaterialTheme.colorScheme.onSurface
    val grey = ink.copy(alpha = .35f)
    val night = if (dark) Color(0xff9394b2) else Color(0xff6c6e88)
    val cursor = Instant.ofEpochSecond(selected).atOffset(adenZone).hour
    val latestChoice by rememberUpdatedState(choose)
    val latestSlots by rememberUpdatedState(report.slots)
    val alt = if (ar) "ظروف الصيد بالساعة. غيّر الساعة بالأزرار أدناه." else "Hourly conditions. Use the hour buttons below."
    // Clock ticks always run left to right, including on Arabic devices.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column {
            Canvas(Modifier.fillMaxWidth().height(78.dp).semantics { contentDescription = alt }
                .pointerInput(Unit) {
                    detectTapGestures { spot ->
                        val i = ((spot.x / size.width) * 24).toInt().coerceIn(0, 23)
                        latestSlots[i]?.let { latestChoice(it.reading.epoch) }
                    }
                }) {
                val dx = size.width/24
                val base = size.height - 5.dp.toPx()
                val barHeight = base - 14.dp.toPx()
                report.peaks.forEach { peak ->
                    val index = report.slots.indexOfFirst { it?.reading?.epoch == peak.start }
                    if (index >= 0) {
                        val marker = if (peak.risk == BoatRisk.CAUTION) amber else green
                        drawRoundRect(marker.copy(alpha=.14f),Offset(index*dx,11.dp.toPx()),
                            Size(dx*2,barHeight+5.dp.toPx()),CornerRadius(4.dp.toPx()))
                        drawRoundRect(marker,Offset((index+.12f)*dx,base+2.dp.toPx()),
                            Size(dx*1.76f,3.dp.toPx()),CornerRadius(1.5.dp.toPx()))
                    }
                }
                report.slots.forEachIndexed { i, slot ->
                    val x = (i + .5f) * dx
                    val e = slot?.ease ?: .5f
                    val (color, amount) = when {
                        slot == null -> grey to .06f
                        slot.risk == BoatRisk.HIGH -> red to .21f
                        slot.risk == BoatRisk.CAUTION -> lerp(amber,red,.45f*(1-e)) to (.30f + e * .14f)
                        slot.risk == BoatRisk.UNKNOWN || !slot.daylight -> night to .30f
                        else -> lerp(blue, green, e) to (.47f + .53f * e)
                    }
                    val h = barHeight * amount
                    if (i % 6 == 0) drawLine(grey, Offset(dx*i,14.dp.toPx()),Offset(dx*i,base),1f)
                    drawRoundRect(color, Offset(x-dx*.36f,base-h),Size(dx*.72f,h),CornerRadius(dx*.23f))
                    if (i == cursor) {
                        drawLine(ink, Offset(x,7.dp.toPx()), Offset(x,base-h-3.dp.toPx()),1.5.dp.toPx())
                        drawCircle(ink,3.5.dp.toPx(),Offset(x,5.dp.toPx()))
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) {
                listOf("12 AM","6 AM","12 PM","6 PM").forEach {
                    Text(it, Modifier.weight(1f), style=MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    val labels = if (ar) listOf("أهدأ", "متوسط", "حذر", "خطر", "ليل / نقص")
        else listOf("Calmer", "Fair", "Caution", "High", "Night / gaps")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(green,blue,amber,red,night).forEachIndexed { i, color ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(8.dp).background(color, CircleShape))
                Text(labels[i], style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable internal fun FishingDayCard(
    report: FishingReport, selected: CoastHour, now: Long, channel: Boolean, stale: Boolean,
    previous: Long?, next: Long?, choose: (Long) -> Unit
) {
    val ar = LocalArabic.current
    fun l(a: String, b: String) = if (ar) a else b
    val color = MaterialTheme.colorScheme.primary
    val risk = selected.boatRisk(channel, stale)
    val current = now in selected.epoch until selected.epoch + 3600
    val complete = report.slots.filterNotNull()
    val light = complete.filter { it.daylight }
    val caption = when {
        channel -> l("داخل القناة • تقدير محدود", "Channel • limited coverage")
        stale -> l("توقع قديم • تحقّق من الظروف", "Older forecast • check conditions")
        light.isEmpty() -> l("لا توجد ساعات نهار كاملة متبقية", "No full daylight hours left")
        light.all { it.risk == BoatRisk.HIGH } -> l("خطر مرتفع نهارًا • أجّل الرحلة", "High daytime risk • postpone")
        light.all { it.risk == BoatRisk.UNKNOWN } -> l("بيانات النهار غير كافية", "Limited daylight data")
        light.all { it.risk == BoatRisk.LOWER } -> l("النهار أهدأ نسبيًا", "Relatively calm daylight hours")
        light.any { it.risk == BoatRisk.HIGH } -> l("فترات خطرة خلال النهار", "High-risk periods during daylight")
        light.none { it.risk == BoatRisk.LOWER } -> l("الصيد نهارًا يحتاج إلى حذر", "Daytime fishing needs caution")
        else -> l("ظروف متغيّرة خلال النهار", "Changing conditions in daylight")
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors=CardDefaults.cardColors(containerColor=lerp(MaterialTheme.colorScheme.surface, color, .085f))) {
        Column(Modifier.padding(14.dp), verticalArrangement=Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                SeaBadge(SeaIcon.FISH, color)
                Column(Modifier.weight(1f)) {
                    Text(l("ظروف الصيد • ","Fishing outlook • ") + dayCaption(selected.epoch.adenDate(),now.adenDate(),ar),
                        style=MaterialTheme.typography.labelMedium, color=color)
                    Text(caption,style=MaterialTheme.typography.titleMedium, fontWeight=FontWeight.Bold)
                }
            }
            if (!stale && report.peaks.isNotEmpty()) {
                val caution = report.peaks.first().risk == BoatRisk.CAUTION
                Text(if (caution) l("أقل الفترات شدّة • ما زال الحذر مطلوبًا","Least rough • caution still needed")
                    else l("ذروة ملاءمة الظروف للصيد","Best conditions for fishing"),
                    color = report.peaks.first().risk.tint(), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    report.peaks.forEach { window ->
                        val start = window.start
                        val active = selected.epoch in start until start + 7200
                        val tint = window.risk.tint()
                        Surface(onClick = { choose(start) }, shape = RoundedCornerShape(12.dp),
                            color = tint.copy(alpha=if (active) .21f else .11f), contentColor = tint) {
                            Box(Modifier.heightIn(min=44.dp).padding(horizontal=10.dp), contentAlignment=Alignment.Center) {
                                Text(ltrValue(start.clock()+" – "+(start+7200).clock()),style=MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            } else if (!channel && !stale && light.isNotEmpty()) {
                Text(l("لا توجد فترة كافية لترشيح ساعتين.", "No two-hour window to recommend."),
                    style=MaterialTheme.typography.bodySmall)
            }
            FishingChart(report,selected.epoch,choose)
            Text(if (stale) l("اضغط لقراءة القيم المحفوظة. حدّث التوقع لعرض فترات الصيد.",
                "Tap for saved readings. Refresh for fishing windows.")
                else l("اضغط على عمود لاختيار الساعة. الألوان تصف الظروف ولا تتنبأ بأكل السمك.",
                "Tap a bar for the hour. Colors describe fishing conditions, not bites."),
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.SpaceBetween) {
                TextButton({previous?.let(choose)},enabled=previous!=null){Text(l("السابقة","Prev"))}
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(ltrValue(selected.epoch.clock()),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    Text(if(current) l("الآن • عدن","Now • Aden") else l("بتوقيت عدن","Aden time"),
                        style=MaterialTheme.typography.labelSmall)
                }
                TextButton({next?.let(choose)},enabled=next!=null){Text(l("التالية","Next"))}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp), verticalAlignment=Alignment.CenterVertically) {
                SeaSymbol(SeaIcon.BOAT, risk.tint())
                Text(risk.title(ar),color=risk.tint(),style=MaterialTheme.typography.titleSmall)
            }
        }
    }
}
