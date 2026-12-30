package com.marinegps.app

import kotlin.math.abs

internal enum class Tone { FAVORABLE, NEUTRAL, CAUTION, POOR, UNKNOWN }

internal data class Tip(val ar: String, val en: String, val tone: Tone = Tone.NEUTRAL) {
    fun label(arabic: Boolean) = if (arabic) ar else en
}

private val incomplete = Tip("البيانات غير كافية للحكم","Not enough data to assess",Tone.UNKNOWN)
private val outdated = Tip("التوقع قديم • حدّث قبل التقييم","Outdated • refresh to assess",Tone.UNKNOWN)

// These are task-specific descriptions, never permissions to launch a boat.
internal fun windTip(h: CoastHour, stale: Boolean): Tip {
    if (stale) return outdated
    val wind = h.strongerWind ?: 0.0
    val gust = h.gustKn ?: 0.0
    return when {
        wind >= 20 || gust >= 25 -> Tip("رياح أو هبّات قوية • أجّل صيد القارب الصغير","Strong winds or gusts • postpone small-boat fishing",Tone.POOR)
        wind >= 15 -> Tip("قوية • قد يصعب الرمي وتثبيت القارب","Strong wind • casting and holding position may be difficult",Tone.CAUTION)
        gust >= 15 -> Tip("هبّات ملحوظة • انتبه عند الرمي","Gusty • take care when casting",Tone.CAUTION)
        h.windKn == null || h.gfsKn == null || h.gustKn == null -> incomplete
        wind >= 10 -> Tip("متوسطة • راقب انجراف الخيط","Moderate • watch line drift")
        else -> Tip("رياح خفيفة • يسهل توجيه الرمية","Light wind • easier to aim a cast",Tone.FAVORABLE)
    }
}

internal fun currentTip(h: CoastHour, stale: Boolean): Tip {
    if (stale) return outdated
    val knots = (h.currentKmh ?: return incomplete) / 1.852
    return when {
        knots >= 2 -> Tip("قوي • قد يصعب إبقاء الطُّعم في العمق","Strong • hard to keep bait at depth",Tone.CAUTION)
        knots >= 1 -> Tip("متوسط • راقب زاوية الخيط","Moderate • watch the line angle")
        else -> Tip("خفيف • أسهل للتحكم بالطُّعم","Light • easier bait control",Tone.FAVORABLE)
    }
}

internal fun boatTip(h: CoastHour, channel: Boolean, stale: Boolean, warning: Boolean, daylight: Boolean): Tip {
    val risk = h.boatRisk(channel,stale)
    return when {
        warning -> Tip("تحذير محلي • أجّل الخروج","Local advisory • postpone departure",Tone.POOR)
        stale -> outdated
        risk == BoatRisk.HIGH -> Tip("غير مناسب • أجّل صيد القارب","High risk • postpone boat fishing",Tone.POOR)
        channel -> Tip("داخل القناة • لا ترشيح للقارب","Channel • no boat suggestion",Tone.UNKNOWN)
        !h.hasBoatInputs || h.visibilityM == null -> if (risk == BoatRisk.CAUTION)
            Tip("حذر • البيانات غير مكتملة","Caution • incomplete data",Tone.UNKNOWN) else incomplete
        !daylight -> Tip("خارج ساعات النهار الكاملة • لا ترشيح للقارب","Outside full daylight hours • no boat suggestion",Tone.UNKNOWN)
        risk == BoatRisk.CAUTION -> Tip("حذر • قد يصعب صيد القارب","Caution • boat fishing may be difficult",Tone.CAUTION)
        else -> Tip("أهدأ نسبيًا • تحقّق من التحذيرات","Relatively calm • check advisories",Tone.FAVORABLE)
    }
}

// Compare like-for-like effort in the selected opt-in group. Never infer feeding
// from an absolute pressure, a temperature, or the direction of its change.
internal enum class CatchComparison { BETTER, SIMILAR, WORSE }

// These ratings describe one factor at a time. They never enter boatRisk or tripPlan.
internal fun castingGrade(tone: Tone): Tip? = when (tone) {
    Tone.FAVORABLE -> Tip("مناسبة للرمي","Good for casting",tone)
    Tone.NEUTRAL -> Tip("متوسطة للرمي","Fair for casting",tone)
    Tone.CAUTION -> Tip("ضعيفة للرمي","Difficult casting",tone)
    Tone.POOR -> Tip("غير مناسبة للصيد","Unsuitable for fishing",tone)
    Tone.UNKNOWN -> null
}

internal fun baitGrade(tone: Tone): Tip? = when (tone) {
    Tone.FAVORABLE -> Tip("مناسب للصيد بالطُّعم","Good for bait fishing",tone)
    Tone.NEUTRAL -> Tip("متوسط للصيد بالطُّعم","Fair for bait fishing",tone)
    Tone.CAUTION, Tone.POOR -> Tip("ضعيف للصيد بالطُّعم","Difficult bait fishing",tone)
    Tone.UNKNOWN -> null
}

// Without enough timed catches, rate only the stability of the last three hours.
// These are display bands in hPa, independent of the absolute pressure category.
internal fun pressureGrade(h: CoastHour, delta: Double?, stale: Boolean, comparison: CatchComparison?): Tip? {
    if (stale || h.pressure == null) return null
    return when (comparison) {
        CatchComparison.BETTER -> Tip("جيد للصيد حسب سجلّك","Good fishing in your log",Tone.FAVORABLE)
        CatchComparison.SIMILAR -> Tip("متوسط للصيد حسب سجلّك","Average fishing in your log")
        CatchComparison.WORSE -> Tip("ضعيف للصيد حسب سجلّك","Poor fishing in your log",Tone.CAUTION)
        null -> when {
            delta == null -> null
            abs(delta) < .5 -> Tip("ملائم من حيث استقرار الضغط","Good pressure stability",Tone.FAVORABLE)
            abs(delta) < 2.0 -> Tip("استقرار متوسط","Fair pressure stability")
            else -> Tip("استقرار ضعيف","Low pressure stability",Tone.CAUTION)
        }
    }
}

internal data class DayCount(val good: Int, val known: Int)
internal data class DayFactors(val pressure: DayCount, val wind: DayCount, val current: DayCount)

// Count only full daylight hours with a forecast for that factor. A missing
// observation must not be counted as either a favorable or an unfavorable hour.
internal fun dayFactors(report: FishingReport?, series: CoastSeries?, stale: Boolean): DayFactors? {
    if (stale || report == null || series == null) return null
    val day = report.slots.filterNotNull().filter { it.daylight }.map { it.reading }
    fun count(tone: (CoastHour) -> Tone?): DayCount {
        val known = day.mapNotNull(tone).filter { it != Tone.UNKNOWN }
        return DayCount(known.count { it == Tone.FAVORABLE },known.size)
    }
    return DayFactors(
        count { pressureGrade(it,pressureChange(series.hours,it),false,null)?.tone },
        count { windTip(it,false).tone },
        count { currentTip(it,false).tone }
    )
}

internal fun compareEffort(samples: List<CatchSample>, field: String, selected: Double?): CatchComparison? {
    if (selected == null || samples.isEmpty()) return null
    val (matched, other) = samples.filter { it.conditions.optional(field) != null && it.minutes > 0 }
        .partition {
            val value = it.conditions.getDouble(field)
            when (field) {
                "pressure" -> pressureBand(value) == pressureBand(selected)
                "temperature" -> abs(value-selected) <= 1.0
                else -> false
            }
        }
    fun rate(rows: List<CatchSample>): Double? {
        if (rows.map { it.epoch.adenDate() }.distinct().size < 3) return null
        return rows.sumOf { it.fish.toLong() } * 60.0 / rows.sumOf { it.minutes.toLong() }
    }
    val a = rate(matched) ?: return null
    val b = rate(other) ?: return null
    return when {
        a == 0.0 && b == 0.0 -> null
        a > b * 1.1 -> CatchComparison.BETTER
        a < b * .9 -> CatchComparison.WORSE
        else -> CatchComparison.SIMILAR
    }
}

private fun CatchComparison.tip() = when (this) {
    CatchComparison.BETTER -> Tip("أفضل في سجلك • مصيد أكثر في الساعة","Better in your log • more fish per hour",Tone.FAVORABLE)
    CatchComparison.WORSE -> Tip("أضعف في سجلك • مصيد أقل في الساعة","Weaker in your log • fewer fish per hour",Tone.CAUTION)
    CatchComparison.SIMILAR -> Tip("متقارب مع بقية رحلاتك","Similar to your other trips")
}

internal fun pressureTip(h: CoastHour, delta: Double?, stale: Boolean, comparison: CatchComparison?): Tip = when {
    stale -> outdated
    h.pressure == null -> incomplete
    comparison != null -> comparison.tip()
    delta == null -> Tip("أثره على الصيد غير محسوم • لا يتوفر الاتجاه","Fishing effect unclear • trend unavailable",Tone.UNKNOWN)
    abs(delta) < .5 -> Tip("قارن مع التيار وحركة الطُّعم","Check current and bait activity too")
    delta < 0 -> Tip("راجع تغيّر الطقس قبل الصيد","Check weather changes before fishing")
    else -> Tip("راقب نشاط الطُّعم","Watch baitfish activity")
}

internal fun temperatureTip(h: CoastHour, delta: Double?, stale: Boolean, comparison: CatchComparison?): Tip = when {
    stale -> outdated
    h.tempC == null -> incomplete
    comparison != null -> comparison.tip()
    delta == null -> Tip("الملاءمة تختلف حسب نوع السمك","Suitability depends on the target species")
    abs(delta) < 1 -> Tip("قريبة من أمس • راقب الطُّعم في موقعك المعتاد","Similar to yesterday • check your usual spot for baitfish")
    delta > 0 -> Tip("أدفأ من أمس • تتبّع تجمعات الطُّعم","Warmer than yesterday • look for bait schools")
    else -> Tip("أبرد من أمس • تتبّع تجمعات الطُّعم","Cooler than yesterday • look for bait schools")
}

internal data class SpotTip(val headline: Tip, val detail: Tip? = null)

// This is a fishing observation cue, not a depth chart or a route towards land.
internal fun spotTip(boat: Tip?, motion: TideMotion?, folk: FolkTide?): SpotTip {
    if (boat == null) return SpotTip(Tip("لا ترشيح للمكان دون توقعات البحر","No spot suggestion without marine data",Tone.UNKNOWN))
    if (boat.tone != Tone.FAVORABLE && boat.tone != Tone.CAUTION) return SpotTip(boat)
    if (motion == null || motion.nextTime == null)
        return SpotTip(Tip("لا ترجيح للمكان • حركة الماء غير مكتملة","No spot preference • incomplete tide data",Tone.UNKNOWN))
    if (boat.tone == Tone.CAUTION) {
        val detail = when (motion.move) {
            WaterMove.RISING, WaterMove.HIGH -> Tip("من مكان جاف وآمن على البر، راقب أسراب الطُّعم في الضحل.",
                "From a dry, safe point on land, look for bait schools in the shallows.")
            WaterMove.FALLING, WaterMove.LOW -> Tip("من مكان جاف وآمن على البر، راقب خروج الطُّعم نحو الماء الأعمق.",
                "From a dry, safe point on land, watch bait leaving for deeper water.")
            WaterMove.STEADY -> null
        }
        return SpotTip(boat, detail)
    }
    val neap = folk == FolkTide.FIRST_NEAP || folk == FolkTide.LAST_NEAP
    val bait = if (neap) Tip("في الفساد، ابحث عن أسراب طُعم ظاهرة قبل تغيير مكانك.",
        "During fasad, look for visible bait schools before changing spots.")
    else Tip("راقب أطراف التيار بحثًا عن أسراب الطُّعم.","Watch the current edges for bait schools.")
    return when (motion.move) {
        WaterMove.RISING -> SpotTip(
            Tip("من البر • راقب الضحل الذي يغمره الماء","From shore • watch newly flooded shallows"),
            if (neap) Tip("في الفساد، ابحث عن أسراب الطُّعم أولًا. من القارب راقب الحافة الساحلية من جهة العمق.",
                "During fasad, look for bait schools first. From a boat, watch the nearshore edge from deeper water.")
            else Tip("من القارب، راقب طرف التيار قبالة الساحل من جهة العمق. قد تتبع الأسماك الكبيرة أسراب الطُّعم.",
                "From a boat, watch the nearshore current edge from deeper water. Predators may follow bait schools."))
        WaterMove.FALLING -> SpotTip(
            Tip("جرّب حافة أعمق قليلًا عند خروج الطُّعم","Try the deeper edge as bait moves out"),
            Tip("من البر، راقب مخرج الماء من الضحل. من القارب، راقب الحافة الأعمق حيث قد يتجمع الطُّعم.",
                "From shore, watch water draining off the shallows. From a boat, watch the deeper edge for bait."))
        WaterMove.HIGH -> SpotTip(Tip("قرب أعلى الماء • راقب الطُّعم من البر","Near high water • watch for bait from shore"),bait)
        WaterMove.LOW -> SpotTip(Tip("قرب أدنى الماء • راقب طرف العمق","Near low water • watch the drop-off"),bait)
        WaterMove.STEADY -> SpotTip(Tip("لا أفضلية واضحة للبر أو القارب","No clear shore or boat preference"),bait)
    }
}
