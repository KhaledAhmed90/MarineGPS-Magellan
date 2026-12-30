package com.marinegps.app

import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class FishingGrade(val ar: String, val en: String) {
    WEAK("ضعيف","Weak"), FAIR("متوسط","Fair"), GOOD("جيد","Good"), EXCELLENT("ممتاز","Excellent");
    fun label(arabic: Boolean) = if (arabic) ar else en
}

internal data class FishingPeriod(
    val moon: MoonWindow, val start: Long, val end: Long, val solar: Boolean,
    val grade: FishingGrade?, val catchRatio: Double?, val risk: BoatRisk,
    val surfaceKn: Double?, val layerKn: Double?, val tempC: Double?, val pressure3: Double?,
    val tideRate: Double?, val complete: Boolean,
    val windKn: Double?=null, val gustKn: Double?=null, val waveM: Double?=null
)

internal data class FishingDay(val periods: List<FishingPeriod>) {
    val rated = periods.filter { it.grade != null }
    val partial = periods.any { !it.complete }
    // Average the display levels by duration within the selected Aden day.
    // This is a descriptive summary, never a modeled probability.
    val grade: FishingGrade? = if (rated.isEmpty()) null else {
        val total = rated.sumOf { it.end-it.start }
        val mean = rated.sumOf { it.grade!!.ordinal*(it.end-it.start) }.toDouble()/total
        FishingGrade.entries[mean.roundToInt().coerceAtMost(if (partial) 2 else 3)]
    }
    fun group(major: Boolean) = periods.filter { it.moon.kind.major == major }.sortedBy { it.start }
}

internal fun personalStrength(ratio: Double) = when {
    ratio < .9 -> FishingGrade.WEAK
    ratio <= 1.1 -> FishingGrade.FAIR
    ratio < 1.5 -> FishingGrade.GOOD
    else -> FishingGrade.EXCELLENT
}

// Mechanics and weather can constrain a fishing opportunity. They never
// generate a species-independent feeding rate. Only validated local catches
// supply an estimate of relative activity for a particular fishing profile.
internal fun assessPeriod(
    moon: MoonWindow, midnight: Long, sky: CoastSky, now: Long, history: CoastHistory,
    slots: List<ActivitySlot>, layer: CurrentLayer?, stale: Boolean,
    pattern: LocalPattern?, siteIndex: Int
): FishingPeriod {
    val start=maxOf(midnight,moon.start)
    val end=minOf(midnight+86400L,moon.end)
    val solar=listOfNotNull(sky.sunrise,sky.sunset).any { it in start until end }
    fun empty()=FishingPeriod(moon,start,end,solar,null,null,BoatRisk.UNKNOWN,null,null,null,null,null,false)
    if (stale || start>=end) return empty()
    var risk=BoatRisk.LOWER
    var ceiling=FishingGrade.EXCELLENT
    var surface=0.0
    var wind=0.0
    var gust=0.0
    var wave=0.0
    var deep=0.0
    var haveLayer=true
    var rate: Double?=0.0
    var temp: Double?=0.0
    var pressure: Double?=0.0
    var tide: Double?=0.0
    val length=(end-start).toDouble()
    var t=start.floorHour()
    while(t<end) {
        val left=maxOf(start,t)
        val right=minOf(end,t+3600)
        val weight=(right-left)/length
        val mid=(left+right)/2
        val slot=slots[(t-midnight).toInt()/3600]
        // Only elapsed hours can come from the archive. Future gaps remain gaps.
        val h=slot.sea?.reading ?: history[t]?.takeIf { t<now.floorHour() }?.row ?: return empty()
        if (h.epoch!=t || !h.hasBoatInputs || h.visibilityM==null) return empty()
        risk=maxOf(risk,h.boatRisk())
        wind=maxOf(wind,h.strongerWind!!)
        gust=maxOf(gust,h.gustKn!!)
        wave=maxOf(wave,h.rougherWave!!)
        val current=h.currentKmh!!/1.852
        surface=maxOf(surface,current)
        val vector=layer?.at(mid)
        if(vector==null) haveLayer=false else deep=maxOf(deep,vector.knots)
        val env=environment(history,t,now)
        fun sum(previous:Double?, value:Double?) =
            if (previous==null || value==null) null else previous + weight*value
        temp=sum(temp,h.tempC)
        tide=sum(tide,env.tideRate)
        val delta=env.pressure3
        if(delta==null || pressure==null) pressure=null
        else if(abs(delta)>abs(pressure)) pressure=delta
        val relative=pattern?.relative(catchConditions(siteIndex,mid,history,sky,now))
        rate=sum(rate,relative)
        // Use the same control bands as the wind/current cards. These caps
        // describe fishing conditions and never lower the independent boat risk.
        val limit=when {
            risk==BoatRisk.HIGH -> FishingGrade.WEAK
            risk==BoatRisk.CAUTION || deep>=2.0 -> FishingGrade.FAIR
            wind>=10 || maxOf(current,deep)>=1.0 -> FishingGrade.GOOD
            else -> FishingGrade.EXCELLENT
        }
        ceiling=minOf(ceiling,limit)
        t+=3600
    }
    val complete=haveLayer && pressure!=null && temp!=null && tide!=null
    if(!complete || abs(pressure ?: 0.0)>=2) ceiling=minOf(ceiling,FishingGrade.GOOD)
    // Local comparisons already use temperature, pressure anomalies, water
    // movement, lunar illumination and time. Do not count the moon twice.
    val signal=rate?.let(::personalStrength) ?: when {
        solar && moon.kind.major -> FishingGrade.EXCELLENT
        solar || moon.kind.major -> FishingGrade.GOOD
        else -> FishingGrade.FAIR
    }
    return FishingPeriod(moon,start,end,solar,minOf(signal,ceiling),rate,risk,
        surface,deep.takeIf { haveLayer },temp,pressure,tide,complete,wind,gust,wave)
}
