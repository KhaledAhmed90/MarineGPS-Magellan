package com.marinegps.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlin.math.*
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Path
import java.util.Locale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle

internal val LocalCoastSnapshot=compositionLocalOf<CoastSnapshot?>{null}
internal val LocalFishingSite=compositionLocalOf { 1 }

private fun groups(s:GnssState)=s.satellites.groupBy{it.system to it.id}.values.toList()
private fun band(s:Satellite):String {
 val f=s.frequency?.div(1e6)?:return "Unknown band"
 return when(s.system){
 1,4->when{abs(f-1575.42)<2->"L1";abs(f-1176.45)<2->"L5";abs(f-1227.60)<2->"L2";else->"Other"}
 6->when{abs(f-1575.42)<2->"E1";abs(f-1176.45)<2->"E5a";abs(f-1207.14)<2->"E5b";abs(f-1278.75)<2->"E6";else->"Other"}
 3->when{f in 1590.0..1610.0->"G1";f in 1235.0..1255.0->"G2";else->"Other"}
 5->when{abs(f-1561.098)<2->"B1I";abs(f-1575.42)<2->"B1C";abs(f-1176.45)<2->"B2a";abs(f-1207.14)<2->"B2";else->"Other"}
 else->"Other"
 }
}
internal fun coordinate(v:Double,lat:Boolean,format:String):String {
 if(format=="DD")return number(v,6)+"°"
 val scale=if(format=="DDM")600000L else 360000L
 val total=(abs(v)*scale).roundToLong();val d=total/scale;val rem=total%scale;val m=if(format=="DDM")rem/10000.0 else rem/6000.0
 val h=if(lat){if(v<0)"S" else "N"}else{if(v<0)"W" else "E"}
 return if(format=="DDM") "$d° "+number(m,4)+"′ "+h else "$d° "+m.toInt()+"′ "+number((rem%6000)/100.0,2)+"″ "+h
}
@Composable private fun NavGlyph(i:Int){
 val color=LocalContentColor.current
 Canvas(Modifier.size(24.dp)){
 val u=size.width/24;fun pt(x:Int,y:Int)=Offset(x*u,y*u)
 when(i){
 5->{drawLine(color,pt(4,19),pt(10,5),2*u);drawLine(color,pt(10,5),pt(20,16),2*u);drawCircle(color,2*u,pt(20,16))}
 4->{drawCircle(color,6*u,pt(12,9),style=Stroke(2*u));drawLine(color,pt(7,13),pt(12,22),2*u);drawLine(color,pt(17,13),pt(12,22),2*u)}
 0->{drawCircle(color,9*u,style=Stroke(2*u));drawLine(color,pt(12,12),pt(17,7),2*u)}
 1->{for(j in 0..3)drawLine(color,pt(4+j*5,20),pt(4+j*5,14-j*3),3*u)}
 2->{drawCircle(color,9*u,style=Stroke(2*u));drawLine(color,pt(2,12),pt(22,12),u);drawLine(color,pt(12,2),pt(12,22),u)}
 3->{drawCircle(color,7*u,style=Stroke(3*u));drawCircle(color,2*u);for(j in 0..7){val a=j*PI/4;drawLine(color,Offset(center.x+(7*u*cos(a)).toFloat(),center.y+(7*u*sin(a)).toFloat()),Offset(center.x+(11*u*cos(a)).toFloat(),center.y+(11*u*sin(a)).toFloat()),2*u)}}
 }
 }
}

private fun number(v:Double,n:Int=1)=String.format(Locale.US,"%."+n+"f",v)
private val historySaver = listSaver<AppHistory, String>(
    save = { it.save() }, restore = { AppHistory.restore(it) }
)

// Wreck targets are temporary and have no database id to reload on rotation.
private val wreckSaver = listSaver<Waypoint?, Any>(
    save = { w -> if (w == null) emptyList() else listOf(w.name, w.latitude, w.longitude, w.category, w.notes, w.createdAt) },
    restore = { Waypoint(name=it[0] as String, latitude=it[1] as Double, longitude=it[2] as Double,
        category=it[3] as String, notes=it[4] as String, createdAt=it[5] as Long) }
)

@Composable private fun ExitConfirmation(cancel: () -> Unit, exit: () -> Unit) {
    val ar = LocalArabic.current
    val track by TrackHealth.state.collectAsStateWithLifecycle()
    val anchor by AnchorMonitor.state.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(if (ar) "هل تريد الخروج من التطبيق؟" else "Exit the app?") },
        text = if (track.running || anchor.active) {
            { Text(if (ar) "الخروج لا يوقف تسجيل المسار أو تنبيه الرسو النشط في الخلفية."
                else "Exiting leaves active track recording or anchor monitoring running in the background.") }
        } else null,
        confirmButton = { TextButton(onClick = exit) { Text(if (ar) "خروج" else "Exit") } },
        dismissButton = { TextButton(onClick = cancel) { Text(tr("Cancel")) } }
    )
}

@Composable internal fun MarineApp(s:GnssState,coast:CoastModel,request:()->Unit,settings:()->Unit,exit:()->Unit){
 val context=LocalContext.current
 val prefs=remember{context.getSharedPreferences("marine_settings",0)}
 val forecast by coast.state.collectAsStateWithLifecycle()
 var history by rememberSaveable(stateSaver=historySaver){mutableStateOf(AppHistory())}
 val savedScreens = rememberSaveableStateHolder()
 val page = history.content
 val tab = page.tab
 val coastOpen = history.current == AppPage.FORECAST
 fun open(next: AppPage) { history = history.open(next) }
 fun goBack() { history = history.back() }
 LaunchedEffect(history) {
     AppPage.entries.filterNot { it in history.pages }.forEach { savedScreens.removeState(it.name) }
 }
 val notices=remember{SnackbarHostState()}
 var targetId by rememberSaveable{mutableStateOf<Long?>(null)}
 val dao=remember{WaypointDb.get(context).points()}
 val points by remember(dao){dao.observe()}.collectAsState(initial=null)
 var wreckTarget by rememberSaveable(stateSaver=wreckSaver){mutableStateOf<Waypoint?>(null)}
 val target=wreckTarget?:points?.firstOrNull{it.id==targetId}
 fun stopNavigation() {
     targetId = null
     wreckTarget = null
     history = history.withoutNavigation()
 }
 LaunchedEffect(points, targetId, wreckTarget) {
     if (points != null && target == null && (targetId != null || AppPage.NAVIGATION in history.pages)) {
         stopNavigation()
     }
 }
 fun startNavigation(w: Waypoint, wreck: Boolean) {
     wreckTarget = if (wreck) w else null
     targetId = if (wreck) null else w.id
     history = history.withoutNavigation().open(AppPage.NAVIGATION)
 }
 val session=remember(targetId,wreckTarget){NavigationSession()}
 val navFix=currentFix(s)
 LaunchedEffect(targetId,wreckTarget,navFix?.elapsedRealtimeNanos){if(target!=null&&navFix!=null)session.add(RouteVertex(navFix.latitude,navFix.longitude),navFix.elapsedRealtimeNanos/1000000L)}
 var units by remember{mutableStateOf(prefs.getString("speed","kn")?:"kn")}
 var distance by remember{mutableStateOf(prefs.getString("distance","NM")?:"NM")}
 var usedOnly by rememberSaveable{mutableStateOf(false)}
 var language by remember{mutableStateOf(prefs.getString("language","system")?:"system")}
 val arabic=language=="ar"||(language=="system"&&Locale.getDefault().language=="ar")
 val labels=listOf("Dashboard","Satellites","Sky View","Settings","Waypoints","Tracks")
 var appearance by remember{mutableStateOf(prefs.getString("appearance","System")?:"System")}
 var format by remember{mutableStateOf(prefs.getString("coordinates","DD")?:"DD")}
 val dark=when(appearance){"Dark"->true;"Light"->false;else->isSystemInDarkTheme()}
 val direction = if(arabic) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
 CompositionLocalProvider(LocalCoastSnapshot provides forecast.snapshot, LocalFishingSite provides forecast.site, LocalArabic provides arabic,androidx.compose.ui.platform.LocalLayoutDirection provides direction){
 MaterialTheme(colorScheme=if(dark) MarineNight else MarineDay){
 MarineWindowBars(day = !dark)
 val warning=coastWarning(forecast,arabic)
 LaunchedEffect(forecast.opening,warning){
     notices.currentSnackbarData?.dismiss()
     if(warning!=null && !coastOpen)notices.showSnackbar(warning,withDismissAction=true,duration=SnackbarDuration.Long)
 }
 BackHandler { goBack() }
 if (history.confirmingExit) {
     ExitConfirmation(cancel = { history = history.copy(confirmingExit = false) }, exit = exit)
 }
 if (coastOpen) {
     fun closeForecast() {
         if (history.current == AppPage.FORECAST) goBack()
     }
     Dialog(onDismissRequest=::closeForecast,properties=DialogProperties(usePlatformDefaultWidth=false, decorFitsSystemWindows=dark)){
         // A dialog has its own Android window. Keep the in-app language even on an English phone.
         CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides direction) {
             MarineWindowBars(day = !dark)
             Surface(Modifier.fillMaxSize()){
                 Column(Modifier.safeDrawingPadding().padding(horizontal=16.dp)){
                     CoastScreen(forecast,coast,units,navFix,::closeForecast) {
                         closeForecast()
                         if (history.current != AppPage.FISHING) open(AppPage.FISHING)
                     }
                 }
             }
         }
     }
 }
 Scaffold(snackbarHost={SnackbarHost(notices)},bottomBar={
     val colors = MaterialTheme.colorScheme
     val navItems = if (dark) NavigationBarItemDefaults.colors() else NavigationBarItemDefaults.colors(
         indicatorColor = colors.primary, selectedIconColor = colors.onPrimary,
         selectedTextColor = colors.onSurface
     )
     NavigationBar(containerColor = if (dark) NavigationBarDefaults.containerColor else colors.surfaceDim) {
         labels.forEachIndexed { i, label ->
             NavigationBarItem(selected=tab==i, colors = navItems,
                 onClick={history=history.selectTab(i,target!=null)},
                 icon={NavGlyph(i)},label={Text(tr(label),fontSize=10.sp,maxLines=1,softWrap=false)})
         }
     }
 }){padding->
 Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=16.dp)){
 if (page != AppPage.PICKER) {
 Text("Marine GPS",style=if(tab==4)MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,modifier=Modifier.padding(top=if(tab==4)4.dp else 12.dp))
 Text((if(page==AppPage.NAVIGATION)"Navigation" else labels[tab]).let{tr(it)}+" • "+tr("Native GNSS"),color=MaterialTheme.colorScheme.primary)
 Spacer(Modifier.height(if(tab==4)4.dp else 12.dp))
 }
 PreviewUpdateBanner(history.current)
 if (target != null && (page == AppPage.WAYPOINTS || page == AppPage.TOOLS)) {
     TextButton(onClick={open(AppPage.NAVIGATION)}) {
         Text((if (arabic) "متابعة الملاحة إلى " else "Resume navigation to ") + target.name, maxLines=1)
     }
 }
 savedScreens.SaveableStateProvider(page.name) {
 when(page){
 AppPage.TRACKS -> TrackScreen(request,distance,units)
 AppPage.HOME -> MarineDashboard(s,units,format,request,settings,forecast){open(AppPage.FORECAST)}
 AppPage.SATELLITES -> SignalScreen(s,usedOnly,{usedOnly=it})
 AppPage.SKY -> SkyScreen(s,usedOnly,{usedOnly=it})
 AppPage.TOOLS -> MarineTools(s, distance, {open(AppPage.FISHING)}, {startNavigation(it,true)}, ::goBack)
 AppPage.FISHING -> FishingTools(s,distance,{open(AppPage.FORECAST)},::goBack)
 AppPage.ROUTES -> RouteScreen(s,distance,::goBack)
 AppPage.PICKER -> DestinationPicker(
     state = s, points = points.orEmpty(), activeId = targetId, distanceUnit = distance,
     onBack = ::goBack,
     onSelect = { point ->
         wreckTarget = null
         targetId = point.id
         goBack()
     }
 )
 AppPage.NAVIGATION -> if (target != null) {
     NavigationScreen(s,target,distance,units,session,{open(AppPage.PICKER)},::stopNavigation)
 } else {
     LinearProgressIndicator(Modifier.fillMaxWidth())
 }
 AppPage.WAYPOINT_DATA, AppPage.SETTINGS_DATA -> DataScreen(::goBack)
 AppPage.WAYPOINTS -> WaypointScreen(s,distance,format,{open(AppPage.WAYPOINT_DATA)},
     tools={open(AppPage.TOOLS)},routes={open(AppPage.ROUTES)}) { startNavigation(it,false) }
 AppPage.FORECAST -> Unit // Drawn over the caller in the dialog above.
 AppPage.SETTINGS -> LazyColumn(verticalArrangement=Arrangement.spacedBy(4.dp)){
 item{CompactSetting("Language",listOf("system","ar","en"),language,{language=it;prefs.edit().putString("language",it).apply()})}
 item{CompactSetting("Speed units",listOf("kn","km/h","m/s"),units,{units=it;prefs.edit().putString("speed",it).apply()})}
 item{CompactSetting("Distance units",listOf("NM","km","mi"),distance,{distance=it;prefs.edit().putString("distance",it).apply()})}
 item{CoastSetting(forecast.auto,coast::setAuto)}
 item{PreviewUpdateSettings()}
 item{CompactSetting("Appearance",listOf("System","Light","Dark"),appearance,{appearance=it;prefs.edit().putString("appearance",it).apply()})}
 item{CompactSetting("Coordinate format",listOf("DD","DDM","DMS"),format,{format=it;prefs.edit().putString("coordinates",it).apply()})}
 item{Button(onClick=request){Text(tr("Location permission"))}}
 item{OutlinedButton(onClick=settings){Text(tr("Android location settings"))}}
 item{Button(onClick={open(AppPage.SETTINGS_DATA)}){Text(tr("Data management"))}}
 item{Text(BuildConfig.VERSION_NAME+" • "+tr("Offline GNSS"));PerformanceDiagnostics()}
 item{Text(tr("Experimental navigation aid. Not a certified marine instrument."))}
 }
 }
 }
 }
}
}
}
}
@Composable private fun MarineDashboard(s:GnssState,units:String,format:String,request:()->Unit,settings:()->Unit,forecast:CoastState,openCoast:()->Unit){
 val loc=s.location
 val fix=currentFix(s)
 val fresh=fix!=null
 val speed=if(fresh&&loc!!.hasSpeed())localizedSpeed(loc.speed.toDouble(),units,LocalArabic.current) else "—"
 LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp),contentPadding=PaddingValues(bottom=16.dp)){
 item{GpsReading(s,fix)}
 item{CoastSummary(forecast,openCoast)}
 if(s.message.contains("permission"))item{Button(onClick=request){Text(tr("Grant precise location"))}}
 if(s.message.contains("Enable location"))item{Button(onClick=settings){Text(tr("Enable GPS"))}}
 item{Card(Modifier.fillMaxWidth()){Column(Modifier.padding(10.dp)){Text(tr("Speed over ground"));Text(speed,fontSize=34.sp);Text(tr("True course: ")+if(fresh&&loc!=null&&courseReason(loc.takeIf{it.hasSpeed()}?.speed?.toDouble(),loc.takeIf{it.hasBearing()}?.bearing?.toDouble(),loc.takeIf{it.hasBearingAccuracy()}?.bearingAccuracyDegrees?.toDouble())==null)number(loc.bearing.toDouble())+"°" else "—")}}}
 item{DataCard("Horizontal accuracy",if(fresh&&loc!!.hasAccuracy())"± "+number(loc.accuracy.toDouble())+" m · "+tr(gpsQuality(loc.accuracy)) else "—")}
 item{DataCard("Coordinates",if(fresh)coordinate(loc!!.latitude,true,format)+"\n"+coordinate(loc.longitude,false,format) else "—")}
 item{DataCard("Altitude (ellipsoid)",if(fresh&&loc!!.hasAltitude())number(loc.altitude)+" m" else "—")}
 item{DataCard("Unique satellites",groups(s).count{g->g.any{it.used}}.toString()+" "+tr("used")+" / "+groups(s).size+" "+tr("visible"))}
 item{DataCard("GNSS signals",s.satellites.count{it.used}.toString()+" "+tr("used")+" / "+s.satellites.size+" "+tr("reported"))}
 item{Text(tr("First fix: ")+(s.ttff?.let{number(it/1000.0)+" s"}?:"—"))}
 }
}
@Composable private fun DataCard(label:String,value:String){Card(Modifier.fillMaxWidth()){Column(Modifier.padding(8.dp)){Text(tr(label),style=MaterialTheme.typography.bodySmall);Text(if(label=="Coordinates")ltrValue(value) else value,fontSize=20.sp)}}}
@Composable private fun Filter(usedOnly:Boolean,change:(Boolean)->Unit){Row(verticalAlignment=Alignment.CenterVertically){Text(tr("Used satellites only"),Modifier.weight(1f));Switch(checked=usedOnly,onCheckedChange=change)}}
@Composable private fun SignalScreen(s:GnssState,usedOnly:Boolean,change:(Boolean)->Unit){
 val plots=MaterialTheme.colorScheme.plots
 val rows=groups(s).filter{!usedOnly||it.any{v->v.used}}.sortedByDescending{g->g.maxOf{it.cn0}}
 Filter(usedOnly,change)
 Text(tr("Satellites: ")+groups(s).count{g->g.any{it.used}}+" "+tr("used")+" / "+groups(s).size+" "+tr("visible"))
 Text(tr("Signals: ")+s.satellites.count{it.used}+" "+tr("used")+" / "+s.satellites.size+" "+tr("reported"))
 if(rows.isEmpty())Text(tr("Waiting for satellite signals"))
 LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(vertical=12.dp)){
 items(rows){group->Column{
 val first=group.first()
 Text(constellationName(first.system)+" "+first.id+" · "+group.size+" "+tr(if(group.size==1)"signal" else "signals"),style=MaterialTheme.typography.titleMedium)
 group.sortedByDescending{it.cn0}.forEach{sat->
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(band(sat)+if(sat.used)" ✓" else "");Text(ltrValue(number(sat.cn0.toDouble())+" dB-Hz"))}
 Canvas(Modifier.fillMaxWidth().height(8.dp)){drawRoundRect(color=Color.Gray.copy(alpha=0.25f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()));drawRoundRect(color=plots.satellite(sat.system),size=androidx.compose.ui.geometry.Size(size.width*(sat.cn0/60f).coerceIn(0f,1f),size.height),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))}
 Text(tr("Az")+" "+number(sat.azimuth.toDouble(),0)+"° · "+tr("El")+" "+number(sat.elevation.toDouble(),0)+"°"+(sat.frequency?.let{" · "+number(it/1e6)+" MHz"}?:""),style=MaterialTheme.typography.bodySmall)
 }}}
 }
}
@Composable private fun SkyScreen(s:GnssState,usedOnly:Boolean,change:(Boolean)->Unit){
 val plots=MaterialTheme.colorScheme.plots
 val rows=groups(s).map{g->g.maxByOrNull{it.cn0}!!.copy(used=g.any{it.used})}.filter{(!usedOnly||it.used)&&it.elevation in 0f..90f&&it.azimuth.isFinite()}
 val grid=MaterialTheme.colorScheme.outline
 val ink=MaterialTheme.colorScheme.onSurface
 LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){
 item{Filter(usedOnly,change)}
 item{Text(tr("True north • Rings: 0°, 30°, 60° elevation"))}
 item{CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr){Box(Modifier.fillMaxWidth().aspectRatio(1f)){
 Canvas(Modifier.fillMaxSize().padding(24.dp)){
 val c=center;val r=size.minDimension/2
 for(f in listOf(1f,2f/3,1f/3))drawCircle(grid,r*f,c,style=Stroke(1.dp.toPx()))
 drawLine(grid,Offset(c.x-r,c.y),Offset(c.x+r,c.y));drawLine(grid,Offset(c.x,c.y-r),Offset(c.x,c.y+r))
 val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{color=ink.toArgb();textSize=10.dp.toPx();textAlign=android.graphics.Paint.Align.CENTER;isFakeBoldText=true}
 val occupied=mutableListOf<androidx.compose.ui.geometry.Rect>()
 val positions=rows.sortedWith(compareByDescending<Satellite>{it.used}.thenBy{it.system}.thenBy{it.id}).map{sat->
 val a=sat.azimuth*PI/180;val d=r*(90-sat.elevation)/90
 sat to Offset(c.x+(d*sin(a)).toFloat(),c.y-(d*cos(a)).toFloat())
 }
 positions.forEach{(sat,pt)->drawCircle(plots.satellite(sat.system),4.dp.toPx(),pt);if(sat.used)drawCircle(ink,6.dp.toPx(),pt,style=Stroke(1.dp.toPx()))}
 positions.forEach{(sat,pt)->
 val label=(when(sat.system){1->"G";3->"R";4->"J";5->"C";6->"E";2->"S";7->"I";else->"?"})+sat.id
 val w=paint.measureText(label)/2+3.dp.toPx();val h=7.dp.toPx()
 val candidates=(1..5).flatMap{ring->(0..7).map{k->val a=k*PI/4;val d=(12+ring*9).dp.toPx();Offset(pt.x+(d*cos(a)).toFloat(),pt.y+(d*sin(a)).toFloat())}}
 val chosen=candidates.firstOrNull{p->val rect=androidx.compose.ui.geometry.Rect(p.x-w,p.y-h,p.x+w,p.y+h);rect.left>=0&&rect.top>=0&&rect.right<=size.width&&rect.bottom<=size.height&&occupied.none{it.overlaps(rect)}&&positions.none{(_,q)->rect.inflate(5.dp.toPx()).contains(q)}}
 if(chosen!=null){occupied.add(androidx.compose.ui.geometry.Rect(chosen.x-w,chosen.y-h,chosen.x+w,chosen.y+h));drawLine(plots.satellite(sat.system),pt,chosen,1.dp.toPx());drawContext.canvas.nativeCanvas.drawText(label,chosen.x,chosen.y-(paint.ascent()+paint.descent())/2,paint)}
 }

 }
 Text("N",Modifier.align(Alignment.TopCenter));Text("S",Modifier.align(Alignment.BottomCenter));Text("W",Modifier.align(Alignment.CenterStart));Text("E",Modifier.align(Alignment.CenterEnd))
 }}}
 item{Text(tr("Outlined dots = used in fix. Lines connect labels to true positions. Center = zenith."))}
 if(rows.isEmpty())item{Text(tr("Waiting for satellite positions"))}
 items(rows.groupBy{it.system}.entries.toList()){entry->Row(verticalAlignment=Alignment.CenterVertically){Canvas(Modifier.size(16.dp)){drawCircle(plots.satellite(entry.key))};Spacer(Modifier.width(8.dp));Text(constellationName(entry.key)+" · "+entry.value.size+" "+tr(if(entry.value.size==1)"satellite" else "satellites"))}}
 }
}

@Composable private fun CompactSetting(title:String,options:List<String>,selected:String,change:(String)->Unit){Column(verticalArrangement=Arrangement.spacedBy(2.dp)){Text(tr(title),style=MaterialTheme.typography.titleMedium);Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){options.forEach{v->FilterChip(selected==v,{change(v)},label={Text(when(v){"ar"->"العربية";"en"->"English";"system"->tr("System");else->tr(v)},maxLines=2)},modifier=Modifier.weight(1f))}}}}
