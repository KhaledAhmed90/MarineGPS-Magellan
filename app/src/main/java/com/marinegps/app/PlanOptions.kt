package com.marinegps.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable internal fun PlanOptions(
    learn:Boolean,setLearning:(Boolean)->Unit,buffer:Int,setBuffer:(Int)->Unit,
    warning:Boolean,setWarning:(Boolean)->Unit,profiles:List<FishProfile>,profileIndex:Int,
    selectProfile:(Int)->Unit,days:Int,trained:Boolean,log:()->Unit
) {
    val ar=LocalArabic.current
    fun l(a:String,b:String)=if(ar)a else b
    var expanded by rememberSaveable { mutableStateOf(warning) }
    var selecting by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                TextButton({expanded=!expanded},Modifier.weight(1f)){
                    SeaSymbol(SeaIcon.DETAILS)
                    Text(l("خيارات الرحلة","Trip options") + if (expanded) " ▴" else " ▾")
                }
                OutlinedButton(log){ Text(l("سجل المصيد","Catch log")) }
            }
            if (learn) {
                val title=profiles.getOrNull(profileIndex)?.title(ar).orEmpty()
                Text(if (trained) l("تخصيص محلي • $title","Local comparison • $title")
                    else l("التخصيص قيد التحقق • العرض الفلكي مستمر","Checking history • astronomy in use"),
                    style=MaterialTheme.typography.labelMedium)
            }
            if(expanded) {
                Text(l("وقت الطريق لكل اتجاه بالدقائق","Travel minutes each way"))
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf(0,15,30,60,90,120).forEach { minutes ->
                        FilterChip(buffer==minutes,{setBuffer(minutes)},label={Text(minutes.toString())})
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(l("لدي تحذير محلي • أوقف ترشيحات القارب","Local warning • pause suggestions"),
                        Modifier.weight(1f))
                    Switch(warning,setWarning)
                }
                HorizontalDivider()
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(l("تعلّم من سجلّي على الهاتف","Learn from my log on this phone"),Modifier.weight(1f))
                    Switch(learn,setLearning)
                }
                Text(l("اختياري. يمكنك إضافة رحلة بعد الرجوع إلى المنزل.",
                    "Optional. Add a trip after returning home."),style=MaterialTheme.typography.bodySmall)
                if (learn) {
                    if(profiles.isNotEmpty()) Box {
                        OutlinedButton({selecting=true}){Text(profiles[profileIndex].title(ar)+" ▾")}
                        DropdownMenu(selecting,{selecting=false}){
                            profiles.forEachIndexed { index,profile ->
                                DropdownMenuItem(text={Text(profile.title(ar))},onClick={selectProfile(index);selecting=false})
                            }
                        }
                    }
                    Text(l("أيام مؤهلة هنا $days • نستخدم النوع والطريقة والعمق ومقاطع صيد بتوقيت محدد ومدتها ساعتان أو أقل.",
                        "$days qualifying days here • matches species, method and depth for timed sessions up to two hours."))
                    Text(l("نبدأ الاختبار من 12 يومًا. لا يتغيّر الترتيب إلا إذا تحسنت المقارنة على آخر 4 أيام وتوفرت ظروف مشابهة. يمكن إيقافه دون حذف السجل.",
                        "Testing starts at 12 days. Re-ranking needs improvement on the last 4 days and similar conditions. Turning it off preserves the log."),
                        style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
