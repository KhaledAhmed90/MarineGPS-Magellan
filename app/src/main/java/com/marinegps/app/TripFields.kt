package com.marinegps.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import java.util.Locale
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

@Composable internal fun TripFields(
    whenFished: Long?, changeTime: (Long?) -> Unit, approximate: Boolean, changeAccuracy:(Boolean)->Unit,
    place:Int, choose:(Int)->Unit, hasFix:Boolean, old: JSONObject?
) {
    val ar=LocalArabic.current
    val context=LocalContext.current
    val pickerContext = remember(context,ar) {
        val locale = if (ar) Locale("ar","YE") else Locale.ENGLISH
        ContextThemeWrapper(context, android.R.style.Theme_Material_NoActionBar).apply {
            applyOverrideConfiguration(Configuration().apply {
                setLocale(locale)
                setLayoutDirection(locale)
            })
        }
    }
    val selected=LocalFishingSite.current
    fun l(a:String,e:String)=if(ar)a else e
    var menu by remember { mutableStateOf(false) }
    val current=Instant.now().epochSecond
    val delayed=whenFished!=null
    val time=whenFished ?: current
    val local=Instant.ofEpochSecond(time).atOffset(adenZone)
    val day=local.toLocalDate()
    if(old==null) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        FilterChip(!delayed,{
            changeTime(null)
            changeAccuracy(false)
            choose(if(hasFix) USE_GPS else selected)
        },label={Text(l("الآن","Now"))})
        FilterChip(delayed,{
            if(!delayed) {
                changeTime(current-current%60)
                choose(selected)
            }
        },label={Text(l("رحلة سابقة","Past trip"))})
    }
    if (delayed) {
        Text(l("وقت الصيد بتوقيت عدن","Fishing time in Aden"),style=MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick={
                DatePickerDialog(pickerContext,{_,y,m,d->changeTime(preserveDateChange(time,LocalDate.of(y,m+1,d)))},
                    day.year,day.monthValue-1,day.dayOfMonth).show()
            },modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=4.dp)) {
                Text(ltrValue(day.toString()))
            }
            OutlinedButton(onClick={
                TimePickerDialog(pickerContext,{_,h,m->changeTime(adenTripTime(day,h,m))},local.hour,local.minute,false).show()
            },modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=4.dp)){
                Text(ltrValue(time.clock()))
            }
            TextButton({changeTime(preserveDateChange(time,current.adenDate().minusDays(1)))}) {
                Text(l("أمس","Yesterday"))
            }
        }
        if (time>current) Text(l("اختر وقتًا مضى.","Choose a past time."),color=MaterialTheme.colorScheme.error)
        Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(approximate,changeAccuracy)
            Text(l("وقت تقريبي • استبعاده من التعلّم","Approximate time • exclude from learning"))
        }
    }
    val label = when(place) {
        KEEP_PLACE -> old?.optJSONObject("conditions")?.optInt("site")?.let {
            coastSites.getOrNull(it)?.label(ar)
        } ?: l("الموقع المحفوظ","Saved location")
        USE_GPS -> if(hasFix) l("موقعي الآن","Current GPS") else l("لا يوجد موقع • اختر منطقة","GPS unavailable • pick area")
        else -> coastSites[place].label(ar)
    }
    Box {
        OutlinedButton(onClick={menu=true},modifier=Modifier.fillMaxWidth()){
            SeaSymbol(SeaIcon.PIN)
            Text(l(" مكان الصيد • "," Fishing area • ")+label+" ▾")
        }
        DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
            if(old!=null) DropdownMenuItem(text={Text(l("الإبقاء على الموقع المحفوظ","Keep saved location"))},
                onClick={choose(KEEP_PLACE);menu=false})
            if(!delayed && hasFix) DropdownMenuItem(text={Text(l("موقعي الآن","Current GPS"))},
                onClick={choose(USE_GPS);menu=false})
            coastSites.forEachIndexed { index,site ->
                DropdownMenuItem(text={Text(site.label(ar))},onClick={choose(index);menu=false})
            }
        }
    }
    if(place>=0) Text(l("تأكّد من المنطقة. نحفظ نقطة المنطقة التقريبية فقط.",
        "Check the area. Only its public reference point is saved."),style=MaterialTheme.typography.bodySmall)
}

@Composable internal fun RecordedConditions(entry:JSONObject) {
    val ar=LocalArabic.current
    fun l(a:String,e:String)=if(ar)a else e
    val info=entry.optJSONObject("conditions")
    val time=entry.getLong("time")/1000
    var details by rememberSaveable(entry.optString("id")) { mutableStateOf(false) }
    Text(ltrValue(time.stamp())+l(" • عدن"," • Aden")+
        if(entry.optBoolean("approximate")) l(" • تقريبي"," • approximate") else "")
    if (info==null) {
        entry.optional("pressureHpa")?.let { Text(l("ضغط تقديري ","Estimated pressure ")+ltrValue(fmtPoint(it,1)+" hPa")) }
        return
    }
    val site=coastSites[info.getInt("site")]
    val event=MoonKind.entries.firstOrNull { it.name==info.optString("window") }
    Text(site.label(ar)+(if(entry.optBoolean("areaOnly")) l(" • منطقة تقريبية"," • area estimate") else "")+
        (event?.let { " · "+if(ar) it.ar else it.en } ?: ""))
    if (!info.has("download")) Text(l("لا تتوفر بيانات البحر لتلك الساعة. نكملها إذا شملها تحديث لاحق.",
        "Marine data missing. A future update can fill this hour if covered."),style=MaterialTheme.typography.bodySmall)
    TextButton({details=!details}) {
        Text(if(details) l("إخفاء الظروف","Hide conditions") else l("ظروف وقت الصيد","Conditions when fishing"))
    }
    if (!details) return
    fun num(k:String,u:String,n:Int=1)=info.optional(k)?.let {
        if (u == "kn" || u == "km/h") quantity(fmtPoint(it,n),u,ar)
        else ltrValue(fmtPoint(it,n)+" "+u)
    } ?: "—"
    val date = time.adenDate()
    date.hijriLabel(ar)?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    folkTide(date.hijriDay())?.let { Text(l("تقويم خليجي شعبي • ","Gulf tradition • ") + it.label(ar)) }
    lunarTide(info.optInt("phase", -1))?.let { Text(it.label(ar)) }
    if (info.has("download")) {
        Text(l("قيم نموذجية • حُفظت ","Model estimates • downloaded ")+ltrValue(info.getLong("download").stamp()),
            style=MaterialTheme.typography.bodySmall)
        Text(l("رياح ","Wind ")+num("wind","kn")+l("  موج ","  Waves ")+num("wave","m",2))
        Text(l("تيار ","Current ")+num("current","km/h")+l("  منسوب ","  Level ")+num("level","m",2))
        Text(l("تغيّر المنسوب ","Level trend ")+num("tideRate","m/h",2))
        if (info.has("levelSpan")) Text(l("مدى منسوب اليوم ","Daily level range ")+num("levelSpan","m",2))
        Text(l("حرارة ","Water ")+num("temperature","°C")+l("  ضغط ","  Pressure ")+num("pressure","hPa"))
        Text(l("تغيّر الضغط 3 / 6 ساعات ","Pressure change 3 / 6 h ")+num("delta3","hPa")+" · "+num("delta6","hPa"))
    }
    fun clock(k:String)=if(info.has(k))ltrValue(info.getLong(k).clock()) else "—"
    Text(l("الشروق والغروب  ","Sunrise / set  ")+clock("sunrise")+" · "+clock("sunset"))
    Text(l("طلوع القمر وغروبه  ","Moonrise / set  ")+clock("moonrise")+" · "+clock("moonset"))
    if(info.has("lit")) Text(l("إضاءة القمر عند الظهر ","Moon at noon ")+num("lit","%",0))
    info.optJSONArray("events")?.let { events ->
        for(i in 0 until events.length()){
            val e=events.getJSONObject(i)
            val kind=MoonKind.valueOf(e.getString("kind"))
            if (kind.major) Text((if(ar)kind.ar else kind.en)+"  "+ltrValue(e.getLong("center").clock()))
        }
    }
}
