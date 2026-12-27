package com.marinegps.app
import android.location.Location
import android.content.SharedPreferences
import kotlinx.coroutines.*
import java.time.Instant
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray
import org.json.JSONObject
@Composable internal fun AnchorRange(distance:Double,radius:Int){
 val ar=LocalArabic.current
 val plots=MaterialTheme.colorScheme.plots
 Text(if(ar)"نطاق الرسو (المسافة فقط)" else "Anchor range (distance only)")
 Canvas(Modifier.fillMaxWidth().height(120.dp)){val scale=size.minDimension*.4f/maxOf(radius.toDouble(),distance);drawCircle(Color.Gray,(radius*scale).toFloat(),style=Stroke(2.dp.toPx()));drawCircle(if(distance>=radius)plots.hazard else plots.anchor,(distance*scale).toFloat(),style=Stroke(3.dp.toPx()));drawCircle(Color.Gray,3.dp.toPx())}
}
@Composable internal fun CatchLog(fix:Location?){
 val c=LocalContext.current;val ar=LocalArabic.current
 val forecast=LocalCoastSnapshot.current
 fun l(a:String,b:String)=if(ar)a else b
 val prefs=remember{c.getSharedPreferences("marine_fishing",0)}
 val scope=rememberCoroutineScope()
 val defaultSite=LocalFishingSite.current
 var raw by remember{mutableStateOf(prefs.getString("entries","[]") ?: "[]")}
 DisposableEffect(prefs) {
     val listener=SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
         if(key=="entries")raw=prefs.getString("entries","[]") ?: "[]"
     }
     prefs.registerOnSharedPreferenceChangeListener(listener)
     onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
 }
 val loaded=remember(raw){runCatching {
     val a=validateCatchEntries(JSONArray(raw))
     (0 until a.length()).map{a.getJSONObject(it)}
 }}
 if (loaded.isFailure) {
     Text(l("تعذّر فتح سجل المصيد. حُفظت البيانات دون تغيير.","Cannot open log. Data preserved."),color=MaterialTheme.colorScheme.error)
     return
 }
 val records=loaded.getOrThrow()
 var species by rememberSaveable{mutableStateOf("")}
 var count by rememberSaveable{mutableStateOf("1")}
 var weight by rememberSaveable{mutableStateOf("")}
 var bait by rememberSaveable{mutableStateOf("")}
 var note by rememberSaveable{mutableStateOf("")}
 var editing by rememberSaveable{mutableStateOf<String?>(null)}
 var deleting by remember{mutableStateOf<String?>(null)}
 var effort by rememberSaveable{mutableStateOf("")}
 var method by rememberSaveable{mutableStateOf("")}
 var depth by rememberSaveable{mutableStateOf("")}
 var stamp by rememberSaveable{mutableStateOf<Long?>(null)}
 var approximate by rememberSaveable{mutableStateOf(false)}
 var place by rememberSaveable{mutableIntStateOf(if(fix==null)defaultSite else USE_GPS)}
 var extra by rememberSaveable{mutableStateOf(false)}
 var busy by remember{mutableStateOf(false)}
 var message by remember{mutableStateOf("")}
 var limit by rememberSaveable{mutableIntStateOf(8)}
 val old=records.firstOrNull{it.optString("id")==editing}
 fun clearEntry(){
     editing=null;species="";count="1";weight="";bait="";note="";effort="";method="";depth=""
     stamp=null;approximate=false;place=if(fix==null)defaultSite else USE_GPS;extra=false
 }
 fun save(v:List<JSONObject>){
     val content=JSONArray(v).toString()
     prefs.edit().putString("entries",content).apply()
     raw=content
 }
 Text(l("سجل المصيد • اختياري","Catch log • optional"),style=MaterialTheme.typography.titleMedium)
 Text(l("يمكنك إضافة الرحلة بعد العودة. نربطها بظروف وقت الصيد إن توفّرت.",
     "Log after returning. Conditions are linked to the fishing time when available."),style=MaterialTheme.typography.bodySmall)
 TripFields(stamp,{stamp=it},approximate,{approximate=it},place,{place=it},fix!=null,old)
 OutlinedTextField(species,{species=it.take(100)},label={Text(l("النوع المستهدف (اختياري)","Target species (optional)"))},
     modifier=Modifier.fillMaxWidth(),singleLine=true)
 Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
     OutlinedTextField(count,{count=it.take(6)},label={Text(l("العدد","Count"))},modifier=Modifier.weight(1f),singleLine=true)
     OutlinedTextField(effort,{effort=it.take(4)},label={Text(l("دقائق (اختياري)","Minutes (optional)"))},
         modifier=Modifier.weight(1.4f),singleLine=true)
 }
 Text(l("اكتب 0 لرحلة بلا صيد. سجّل المدة مرة لكل فترة صيد فعلية.",
     "Enter 0 for no catches. Record time once per fishing session."),style=MaterialTheme.typography.bodySmall)
 TextButton({extra=!extra}){Text(l("تفاصيل اختيارية","Optional details") + if(extra)" ▴" else " ▾")}
 if(extra){
     OutlinedTextField(method,{method=it.take(100)},label={Text(l("الطريقة","Method"))},modifier=Modifier.fillMaxWidth())
     Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
         OutlinedTextField(depth,{depth=it.take(4)},label={Text(l("العمق م","Depth m"))},modifier=Modifier.weight(1f))
         OutlinedTextField(weight,{weight=it.take(12)},label={Text(l("الوزن كغ","Weight kg"))},modifier=Modifier.weight(1f))
     }
     OutlinedTextField(bait,{bait=it.take(100)},label={Text(l("الطعم","Bait"))},modifier=Modifier.fillMaxWidth())
     OutlinedTextField(note,{note=it.take(500)},label={Text(l("ملاحظات","Notes"))},modifier=Modifier.fillMaxWidth())
 }
 val number=count.toIntOrNull() ?: -1
 val minutes=effort.toIntOrNull()
 val validWeight=weight.isBlank() || weight.toDoubleOrNull()?.let { it.isFinite() && it>=0 && (number>0 || it==0.0) }==true
 val canSave=number>=0 && validWeight && (effort.isBlank() || (minutes ?: 0) in 1..1440) &&
     (depth.isBlank() || (depth.toIntOrNull() ?: 0) in 1..1000) &&
     (stamp ?: 0L)<=Instant.now().epochSecond && (editing!=null || records.size<10000)
 Button(enabled=!busy && canSave,modifier=Modifier.fillMaxWidth(),onClick={
     val actual=stamp ?: Instant.now().epochSecond
     val value=JSONObject().put("id",editing ?: java.util.UUID.randomUUID().toString())
         .put("time",actual*1000).put("species",species.trim().ifBlank { "—" })
         .put("count",number).put("weight",weight).put("bait",bait).put("note",note)
         .put("approximate",approximate)
     if(minutes!=null)value.put("effortMin",minutes) else if(number==0)value.put("unmeasured",true)
     if(method.isNotBlank())value.put("method",method.trim())
     depth.toIntOrNull()?.let { value.put("depthM",it) }
     val site=resolveTripPlace(value,old,place,stamp!=null,fix?.latitude,fix?.longitude)
     val keep=old!=null && old.getLong("time")/1000==actual && place==KEEP_PLACE
     if(keep) {
         value.put("time",old.getLong("time"))
         if(old.has("pressureHpa"))value.put("pressureHpa",old.getDouble("pressureHpa"))
         if(old.has("conditions"))value.put("conditions",old.getJSONObject("conditions"))
     }
     busy=true
     message=""
     scope.launch {
         try {
             withContext(Dispatchers.IO) {
                 if (site!=null && value.optJSONObject("conditions")?.has("download")!=true) {
                     val history=CoastArchive(c.filesDir).history(site,forecast)
                     val sky=runCatching { coastSky(coastSites[site],actual.adenDate()) }.getOrNull()
                     val pressure=value.optional("pressureHpa")
                     attachConditions(value,site,history,sky)
                     if(!value.has("pressureHpa") && pressure!=null)value.put("pressureHpa",pressure)
                 }
                 validateCatchEntries(JSONArray().put(value))
             }
             val db=validateCatchEntries(JSONArray(prefs.getString("entries","[]")))
             val others=(0 until db.length()).map { db.getJSONObject(it) }.filterNot { it.getString("id")==value.getString("id") }
             save(listOf(value)+others)
             message=when {
                 site==null -> l("حُفظ السجل دون نقطة ساحلية قريبة.","Saved without a nearby coastal site.")
                 value.getJSONObject("conditions").has("download") -> l("تم الحفظ مع ظروف وقت الصيد.","Saved with fishing-time conditions.")
                 else -> l("حُفظ وقت الصيد والفلك. بيانات البحر غير متوفرة لهذه الساعة.",
                     "Saved with astronomy. Marine data unavailable for that hour.")
             }
             clearEntry()
         } catch (e:CancellationException) {throw e}
         catch (_:Exception) { message=l("تعذّر حفظ الرحلة. راجع البيانات.","Could not save trip. Check the details.") }
         finally { busy=false }
     }
 }){Text(if(busy)l("جارٍ الحفظ…","Saving…") else l("حفظ المصيد","Save catch"))}
 if(message.isNotBlank())Text(message)
 if(editing!=null)TextButton(enabled=!busy,onClick={clearEntry()}){Text(l("إلغاء التعديل","Cancel edit"))}
 if(records.isNotEmpty())TextButton(onClick={
     runCatching { shareFile(c,"json",raw) }.onFailure {
         message=l("تعذّرت مشاركة السجل","Could not share log")
     }
 }){Text(l("مشاركة السجل JSON","Share log JSON"))}
 records.take(limit).forEach{ v -> key(v.getString("id")) {
     Card(Modifier.fillMaxWidth()){Column(Modifier.padding(10.dp)){
         Text(v.optString("species")+" • "+v.optInt("count"),style=MaterialTheme.typography.titleMedium)
         RecordedConditions(v)
         if(v.has("effortMin"))Text(v.getInt("effortMin").toString()+l(" دقيقة"," min"))
         if(v.has("depthM"))Text(v.getInt("depthM").toString()+l(" متر"," m"))
         if(v.has("method"))Text(v.optString("method"))
         if(v.optString("weight").isNotBlank())Text(ltrValue(v.optString("weight")+" kg"))
         if(v.optString("bait").isNotBlank())Text(v.optString("bait"))
         if(v.optString("note").isNotBlank())Text(v.optString("note"))
         if(v.has("lat") && !v.optBoolean("areaOnly"))Text(ltrValue(v.optString("lat")+", "+v.optString("lon")))
         Row{
             TextButton(enabled=!busy,onClick={
                 editing=v.optString("id");species=v.optString("species").takeUnless { it=="—" }.orEmpty()
                 count=v.optInt("count").toString();weight=v.optString("weight")
                 bait=v.optString("bait");note=v.optString("note");effort=v.optString("effortMin","")
                 depth=v.optString("depthM","");method=v.optString("method","")
                 stamp=v.getLong("time")/1000;place=KEEP_PLACE;approximate=v.optBoolean("approximate")
                 extra=true;message=""
             }){Text(l("تعديل","Edit"))}
             TextButton(enabled=!busy,onClick={deleting=v.optString("id")}){Text(l("حذف","Delete"))}
         }
     }}
 }}
 if(records.size>limit)TextButton({limit+=8}){Text(l("المزيد","More"))}
 if(deleting!=null)AlertDialog(onDismissRequest={deleting=null},text={Text(l("حذف سجل المصيد؟","Delete catch?"))},
     confirmButton={TextButton(onClick={
         save(records.filterNot{it.optString("id")==deleting})
         if(editing==deleting)clearEntry()
         deleting=null
     }){Text(l("حذف","Delete"))}},
     dismissButton={TextButton(onClick={deleting=null}){Text(l("إلغاء","Cancel"))}})
}
