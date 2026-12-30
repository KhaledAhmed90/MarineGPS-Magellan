package com.marinegps.app

import java.time.LocalDate
import kotlin.math.abs

internal data class ActivitySlot(
    val epoch: Long, val moon: MoonWindow?, val sun: Boolean,
    val signal: Float?, val personal: Double?, val sea: DayHour?,
    val combined: Float?, val risk: BoatRisk
)
internal data class TripChoice(val start: Long, val end: Long, val event: MoonWindow?, val risk: BoatRisk,
                               val score: Float, val personal: Boolean, val ease: Float)
internal data class TripPlan(val slots: List<ActivitySlot>, val choices: List<TripChoice>,
                             val calmer: FishingWindow?, val events: List<MoonWindow>,
                             val daily: FishingDay = FishingDay(emptyList())) {
    fun isCalmer(start: Long, end: Long) = calmer?.start == start && end == start + 7200

    // Moon windows have a single home in the daily summary.
    val extraCalmer get() = calmer?.takeUnless {
        choices.any { isCalmer(it.start, it.end) } || events.any { isCalmer(it.start,it.end) }
    }
}

internal fun tripPlan(
    day: LocalDate, sky: CoastSky?, now: Long, forecast: FishingReport?,
    history: CoastHistory, pattern: LocalPattern?, bufferMin: Int, blocked: Boolean, siteIndex: Int,
    layer: CurrentLayer? = null, stale: Boolean = false
): TripPlan {
    val midnight = day.atStartOfDay(adenZone).toEpochSecond()
    val buffer = bufferMin.coerceIn(0,120)*60L
    val events=sky?.events.orEmpty()
    val sun=listOfNotNull(sky?.sunrise,sky?.sunset)
    // Use every overlapping hour, including outward and return legs. Check hazards
    // per hour, never by combining wind and wave maxima from different hours.
    fun risk(start: Long,end: Long): BoatRisk {
        if (blocked || siteIndex==14 || forecast==null || start-buffer<now || sky?.sunrise==null || sky.sunset==null ||
            start-buffer<sky.sunrise || end+buffer>sky.sunset) return BoatRisk.UNKNOWN
        var level=BoatRisk.LOWER
        var epoch=(start-buffer).floorHour()
        while (epoch<end+buffer) {
            val slot=forecast.slots.getOrNull(((epoch-midnight)/3600).toInt()) ?: return BoatRisk.UNKNOWN
            val row=slot.reading
            val hazard=slot.risk
            if (hazard==BoatRisk.HIGH) return BoatRisk.HIGH
            if (hazard==BoatRisk.UNKNOWN || row.currentKmh==null || row.visibilityM==null) return BoatRisk.UNKNOWN
            level=maxOf(level,hazard)
            epoch+=3600
        }
        return level
    }
    val slots=List(24) { index ->
        val t=midnight+index*3600
        val moon=events.filter { it.start<t+3600 && it.end>t }.minByOrNull { abs(it.center-t-1800) }
        val solar=sun.any { it in t until t+3600 }
        val sea=forecast?.slots?.getOrNull(index)
        val personal=if (blocked || sea==null) null else pattern?.relative(catchConditions(
            siteIndex, t+1800,history,sky,now))
        // Visual strength of overlap, not a bite probability.
        val signal=when {
            sky==null -> null
            moon!=null -> {
                val overlap=(minOf(moon.end,t+3600)-maxOf(moon.start,t))/3600f
                val intensity=if(moon.solar(sky)) 1f else if (moon.kind.major) .90f else .67f
                intensity*(.46f+.54f*overlap)
            }
            solar -> .44f
            else -> .10f
        }
        val score=personal?.let { (it/(it+1.0)).toFloat() } ?: signal
        val r=risk(t,t+3600)
        val combined=if (r==BoatRisk.LOWER || r==BoatRisk.CAUTION) score else null
        ActivitySlot(t,moon,solar,score,personal,sea,combined,r)
    }
    val daily=FishingDay(if (sky==null) emptyList() else events.map {
        assessPeriod(it,midnight,sky,now,history,slots,layer,stale,pattern,siteIndex)
    })
    fun candidate(start:Long,end:Long,event:MoonWindow?): TripChoice? {
        val grade=risk(start,end)
        if (grade!=BoatRisk.LOWER && grade!=BoatRisk.CAUTION) return null
        val rows=slots.filter { it.epoch<end && it.epoch+3600>start }
        if (rows.isEmpty()) return null
        val personal=rows.all { it.personal!=null }
        val score=if (personal) rows.sumOf { row ->
            (minOf(row.epoch+3600,end)-maxOf(row.epoch,start))*row.personal!!
        }/(end-start) else 0.0
        return TripChoice(start,end,event,grade,score.toFloat(),personal,rows.minOf { it.sea?.ease ?: 0f })
    }
    val choices=events.mapNotNull { candidate(it.start,it.end,it) }.toMutableList()
    // A validated personal pattern can find intervals outside lunar windows.
    if(pattern!=null) slots.filter { it.personal!=null && it.personal>1.0 }.forEach {
        candidate(it.epoch,it.epoch+3600,null)?.let(choices::add)
    }
    // Only compare personal rates if every candidate in the preferred safety tier
    // has local support. Never compare a catch-rate ratio with a lunar chart color.
    val preferred=choices.minOfOrNull { it.risk }
    val pool=choices.filter { it.risk==preferred }
    val personalized=pool.isNotEmpty() && pool.all { it.personal }
    fun opportunity(c: TripChoice): FishingGrade? =
        if(c.event==null) personalStrength(c.score.toDouble())
        else daily.periods.firstOrNull { it.moon==c.event }?.grade
    val byRank=pool.filter { personalized || it.event!=null }
        .map { it.copy(personal=personalized) }
        .sortedWith(compareByDescending<TripChoice> { opportunity(it) }
            .thenByDescending { if(personalized) it.score else 0f }
            .thenByDescending { sky!=null && it.event?.solar(sky)==true }
            .thenByDescending { it.event?.kind?.major==true }
            .thenByDescending { it.ease }.thenBy { it.start })
    val first=byRank.firstOrNull()
    val other=byRank.firstOrNull { first!=null && it.risk==first.risk &&
        (it.end<=first.start-1800 || it.start>=first.end+1800) }
    val calmer=forecast?.peaks?.firstOrNull { risk(it.start,it.start+7200)==BoatRisk.LOWER }
    val selected=listOfNotNull(first,other)
    // The final lane spans the exact selected intervals, even across partial hours.
    val aligned=slots.map { slot ->
        val overlap=selected.firstOrNull { it.start<slot.epoch+3600 && it.end>slot.epoch }
        val period=daily.periods.firstOrNull { it.moon==slot.moon }
        val grade=if (overlap==null) period?.grade else opportunity(overlap)
        val height=grade?.let { (it.ordinal+1)/4f }
        if(overlap!=null) slot.copy(risk=overlap.risk,combined=height ?: slot.signal)
        else if(slot.combined!=null && height!=null) slot.copy(combined=height)
        else slot
    }
    return TripPlan(aligned,selected,calmer,events,daily)
}
