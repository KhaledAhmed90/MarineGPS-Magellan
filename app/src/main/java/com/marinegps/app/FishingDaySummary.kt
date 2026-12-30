package com.marinegps.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable private fun FishScale(grade: FishingGrade?, large: Boolean = false) {
    val ar=LocalArabic.current
    val colors=MaterialTheme.colorScheme
    val tint=when(grade) {
        FishingGrade.EXCELLENT -> colors.plots.calmer
        FishingGrade.GOOD -> colors.plots.sea
        FishingGrade.FAIR -> colors.plots.caution
        FishingGrade.WEAK -> colors.onSurfaceVariant
        null -> colors.onSurfaceVariant
    }
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        Text(grade?.label(ar) ?: if(ar) "غير محسوم" else "Unrated",color=tint,fontWeight=FontWeight.Bold,
            style=if(large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelMedium)
        if (grade!=null) repeat(4) { i ->
            SeaSymbol(SeaIcon.FISH, if(i<=grade.ordinal) tint else colors.onSurface.copy(alpha=.2f),
                Modifier.size(if(large) 23.dp else 15.dp))
        }
    }
}

@Composable internal fun DayVerdict(daily: FishingDay, label:String) {
    val ar=LocalArabic.current
    val scheme=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Text(label,Modifier.weight(1f),color=scheme.primary,style=MaterialTheme.typography.titleMedium)
        FishScale(daily.grade,true)
    }
    val detail=when {
        daily.grade==null -> if(ar) "التوقيت الفلكي فقط • لا تكفي التوقعات للتقييم" else "Astronomy only • insufficient forecast"
        daily.partial -> if(ar) "تقدير جزئي • الفترات المقيّمة ${daily.rated.size} من ${daily.periods.size} • بعض القراءات ناقصة"
            else "Partial estimate • ${daily.rated.size} of ${daily.periods.size} windows rated with some readings missing"
        else -> if(ar) "تقدير ظروف الصيد في فترات اليوم كاملة" else "Fishing conditions across the day's windows"
    }
    Text(detail,style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
}

@Composable private fun Evidence(p: FishingPeriod,layer: CurrentLayer?) {
    val ar=LocalArabic.current
    fun l(a:String,e:String)=if(ar)a else e
    val small=MaterialTheme.typography.bodySmall
    val ratio=p.catchRatio
    if (ratio!=null) {
        Text(l("نشاط متوقع من سجلّك • ","Activity from your log • ")+
            ltrValue(fmtPoint(ratio,2)+"×")+l(" معدلك المعتاد"," your usual rate"),style=small)
    }
    if(p.grade==null) return
    fun knots(v:Double?)=if(v==null)"—" else quantity(fmtPoint(v,1),"kn",ar)
    val name=if(layer!=null) l("عند ${layer.depth} م","at ${layer.depth} m") else l("العمق","depth")
    Text(l("أقصى رياح ","Peak wind ")+knots(p.windKn)+l("  ·  هبّات ","  ·  gusts ")+knots(p.gustKn),style=small)
    Text(l("أعلى موج ","Peak waves ")+p.waveM.measure(" m",2)+"  ·  "+
        when(p.risk) {
            BoatRisk.HIGH -> l("خطر مرتفع","High risk")
            BoatRisk.CAUTION -> l("حالة القارب تستدعي الحذر","Boat caution")
            else -> l("بحر أهدأ نسبيًا","Relatively calmer sea")
        },style=small)
    Text(l("أقصى تيار • السطح ","Peak flow • surface ")+knots(p.surfaceKn)+"  ·  "+name+" "+knots(p.layerKn),style=small)
    Text(l("حرارة السطح ","Surface ")+p.tempC.measure(" °C")+
        l("  ·  تغيّر الضغط في 3 ساعات ","  ·  3 h pressure change ")+p.pressure3.measure(" hPa"),style=small)
    Text(l("متوسط تغيّر المنسوب ","Mean water-level change ")+
        (p.tideRate?.let { quantity(fmtPoint(it*100,1),l("سم/ساعة","cm/h"),ar) } ?: "—"),style=small)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun FishingWindows(chart:TripPlan,time:ReportTime,now:Long,layer:CurrentLayer?,choose:(Long)->Unit) {
    val ar=LocalArabic.current
    fun l(a:String,e:String)=if(ar)a else e
    val scheme=MaterialTheme.colorScheme
    val daily=chart.daily
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (daily.periods.isEmpty()) return
    val small=MaterialTheme.typography.labelMedium
    TextButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()) {
        Text(if(expanded) l("إخفاء أسباب التقييم","Hide assessment details")
            else l("كيف حُسب التقييم؟","How was this rated?"))
    }
    for (major in listOf(true,false)) {
        val periods=daily.group(major)
        if(periods.isEmpty()) continue
        Text(if(major) l("الفترات الرئيسية","Major windows") else l("الفترات الثانوية","Minor windows"),
            color=scheme.primary,style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.Bold)
        periods.forEach { p ->
            val pick=chart.choices.firstOrNull { it.event==p.moon }
            val current=now in p.start until p.end
            val active=time.epoch<p.end && time.epoch+3600>p.start
            val risk=pick?.risk ?: p.risk
            val badge=when {
                p.end<=now -> l("انتهت","Past")
                risk==BoatRisk.HIGH -> l("خطر للقارب","High risk")
                pick==null -> l("بلا ترشيح للقارب","No boat suggestion")
                risk==BoatRisk.CAUTION -> l("للقارب بحذر","Caution")
                pick==chart.choices.firstOrNull() -> l("الأفضل للقارب","Top boat pick")
                else -> l("بديل للقارب","Boat alternative")
            }
            val emphasis=if(pick!=null || risk==BoatRisk.HIGH) risk.tint() else scheme.onSurfaceVariant
            val base=when {
                active -> scheme.primary.copy(alpha=.14f)
                pick!=null -> emphasis.copy(alpha=.08f)
                else -> scheme.onSurface.copy(alpha=.04f)
            }
            Surface(onClick={choose(if(current)now.floorHour() else p.start.floorHour())},color=base,
                contentColor=scheme.onSurface,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal=9.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
                        verticalArrangement=Arrangement.spacedBy(2.dp)) {
                        Text(clockRange(p.moon.start,p.moon.end,ar),style=MaterialTheme.typography.labelLarge,
                            fontWeight=FontWeight.Bold,modifier=Modifier.padding(end=5.dp))
                        if(p.grade!=null) FishScale(p.grade)
                    }
                    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        val event=p.moon.label(ar) + (if(p.solar) " ☀" else "") +
                            (if(current) l(" • الآن"," • Now") else "") +
                            (if(p.end<p.moon.end) l(" • تمتد للغد"," • Continues tomorrow")
                            else if(p.start>p.moon.start) l(" • من أمس"," • From yesterday") else "") +
                            (if(chart.isCalmer(p.moon.start,p.moon.end)) l(" • أهدأ ساعتين"," • Calmer pair") else "")
                        Text(event,style=small,modifier=Modifier.padding(end=5.dp))
                        Text(badge,style=small,color=emphasis)
                    }
                    val activity=when {
                        p.catchRatio!=null -> when(personalStrength(p.catchRatio)) {
                            FishingGrade.EXCELLENT -> l("نشاط متوقع عالٍ جدًا","Very high expected activity")
                            FishingGrade.GOOD -> l("نشاط متوقع جيد","Good expected activity")
                            FishingGrade.FAIR -> l("نشاط متوقع متوسط","Average expected activity")
                            FishingGrade.WEAK -> l("نشاط متوقع ضعيف","Low expected activity")
                        }+l(" • من سجلّك"," • Your log")
                        p.solar && major -> l("إشارة فلكية قوية جدًا","Very strong astronomical signal")
                        p.solar || major -> l("إشارة فلكية قوية","Strong astronomical signal")
                        else -> l("إشارة فلكية متوسطة","Moderate astronomical signal")
                    }
                    Text(activity,style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
                    if(expanded) Evidence(p,layer)
                }
            }
        }
    }
    if(expanded) {
        Text(l("السمكات تقيّم ملاءمة الصيد. نحسب متوسط درجات الفترات حسب مدتها داخل اليوم، بما فيها الفترات المنتهية. لا نعدّ القراءة المفقودة ضعفًا.",
            "Fish indicate suitability. The daily grade averages rated windows by duration within the day, including past periods. Missing data are unrated."),style=small)
        Text(l("الرئيسية حول عبور القمر، والثانوية حول طلوعه وغروبه. ☀ تزامن مع شروق الشمس أو غروبها. الإشارة الفلكية وحدها لا تتنبأ بالمصيد.",
            "Major windows surround transits, minor windows surround moonrise and moonset. ☀ marks sunrise or sunset overlap. Astronomy alone cannot predict a catch."),style=small)
        Text(l("تحدّ الرياح والموج وقوة التيار من الملاءمة. التغيّر الكبير للضغط أو نقص بيانات العمق أو الحرارة أو حركة الماء يمنع أعلى تقييم. نعرض أكبر تغيّر للضغط بالقيمة المطلقة مع اتجاهه.",
            "Wind, waves and currents limit suitability. A large pressure change or missing depth, temperature or water movement rules out the highest grade. The largest absolute pressure change keeps its sign."),style=small)
        Text(l("نقدّر النشاط من سجلّك فقط بعد نجاح المقارنة لنوع السمك وطريقة الصيد والعمق، مع الحرارة والضغط والمدّ والقمر والتيار. عدا ذلك نعرض قوة الإشارة الفلكية. الدرجات تجريبية ولا تعني نسبة نجاح.",
            "Activity estimates require a tested comparison for your species, method and depth using temperature, pressure, tides, moon and currents. Otherwise the signal is astronomical. Grades are experimental, not probabilities."),style=small)
    }

}
