package com.marinegps.app

internal enum class WaterMove { RISING, FALLING, HIGH, LOW, STEADY }
internal enum class LegPart { EARLY, MIDDLE, LATE }
internal enum class LevelEvent { HIGH, LOW, FIRST_RISE, FIRST_FALL }

internal data class TideMotion(
    val move: WaterMove,
    val part: LegPart? = null,
    val next: LevelEvent? = null,
    val nextTime: Long? = null
) {
    fun title(ar: Boolean): String {
        val stage = when (part) {
            LegPart.EARLY -> if (ar) "بداية " else "Early "
            LegPart.MIDDLE -> if (ar) "منتصف " else "Mid "
            LegPart.LATE -> if (ar) "نهاية " else "Late "
            null -> ""
        }
        return when (move) {
            WaterMove.RISING -> if (part == null) {
                if (ar) "البحر في طلوع" else "Rising water"
            } else stage + if (ar) "الطلوع" else "rise"
            WaterMove.FALLING -> if (part == null) {
                if (ar) "البحر في نزول" else "Falling water"
            } else stage + if (ar) "النزول" else "fall"
            WaterMove.HIGH -> if (ar) "شبه مستقر عند القمة" else "Near high water"
            WaterMove.LOW -> if (ar) "شبه مستقر عند القاع" else "Near low water"
            WaterMove.STEADY -> if (ar) "المنسوب شبه مستقر" else "Level nearly steady"
        }
    }

    fun countdown(at: Long, ar: Boolean): String? {
        val until = nextTime?.takeIf { it > at } ?: return null
        val what = when (next) {
            LevelEvent.HIGH -> if (ar) "القمة" else "High water"
            LevelEvent.LOW -> if (ar) "القاع" else "Low water"
            LevelEvent.FIRST_RISE -> if (ar) "بداية الطلوع المتوقعة" else "First rising reading"
            LevelEvent.FIRST_FALL -> if (ar) "بداية النزول المتوقعة" else "First falling reading"
            null -> return null
        }
        val remaining = relativeDuration(until - at, ar)
        val rollover = if (until.adenDate() == at.adenDate()) ""
            else if (ar) " في اليوم التالي" else " next day"
        return what + (if (ar) " بعد نحو " else " in about ") + remaining + " • " +
            ltrValue(until.clock().replace(' ', '\u00A0')) + rollover
    }
}

internal fun relativeDuration(seconds: Long, ar: Boolean): String {
    val total = (seconds.coerceAtLeast(1) + 59) / 60
    val h = total / 60
    val m = total % 60
    if (!ar) return listOfNotNull(if (h>0) "${h}h" else null, if (m>0) "${m}m" else null).joinToString(" ")
    val hours = when (h) {
        0L -> null
        1L -> "ساعة"
        2L -> "ساعتين"
        in 3L..10L -> "$h ساعات"
        else -> "$h ساعة"
    }
    val minutes = when (m) {
        0L -> null
        1L -> "دقيقة"
        2L -> "دقيقتين"
        in 3L..10L -> "$m دقائق"
        else -> "$m دقيقة"
    }
    return listOfNotNull(hours, minutes).joinToString(" و")
}

// Only use the uninterrupted part of this site's run. The stage is a time third of
// the leg, not a third of its height. Never fabricate a previous turn at midnight.
internal fun CoastSeries.motionAt(at: Long): TideMotion? {
    val index = hours.indexOfFirst { it.epoch == at.floorHour() }
    val level = hours.getOrNull(index)?.levelM?.takeIf(Double::isFinite) ?: return null
    fun linked(i: Int) = hours[i+1].epoch - hours[i].epoch == 3600L &&
        hours[i].levelM?.isFinite() == true && hours[i+1].levelM?.isFinite() == true
    var left = index
    var right = index
    while (left > 0 && linked(left-1)) left--
    while (right < hours.lastIndex && linked(right)) right++
    if (left == right) return null
    val previous = (index-1 downTo left).firstOrNull { hours[it].levelM != level }
    val following = (index+1..right).firstOrNull { hours[it].levelM != level }
    val incoming = previous?.let { level.compareTo(hours[it].levelM!!) }
    val outgoing = following?.let { hours[it].levelM!!.compareTo(level) }
    val reversal = incoming != null && outgoing != null && incoming != outgoing
    if (reversal || (index < right && hours[index+1].levelM == level) ||
        (outgoing == null && index > left && hours[index-1].levelM == level)) {
        val move = when {
            !reversal -> WaterMove.STEADY
            incoming == 1 -> WaterMove.HIGH
            else -> WaterMove.LOW
        }
        // On a plateau only the first different hourly sample can be timed.
        val event = when (outgoing) {
            1 -> LevelEvent.FIRST_RISE
            -1 -> LevelEvent.FIRST_FALL
            else -> null
        }
        return TideMotion(move, next = event, nextTime = following?.let { hours[it].epoch })
    }
    val move = when (outgoing ?: incoming) {
        1 -> WaterMove.RISING
        -1 -> WaterMove.FALLING
        else -> return TideMotion(WaterMove.STEADY)
    }
    val turns = turns().filter { it.first.epoch in hours[left].epoch..hours[right].epoch }
    val start = turns.lastOrNull { it.first.epoch < at }?.first
    val end = turns.firstOrNull { it.first.epoch > at } ?: return TideMotion(move)
    val part = start?.let { turn ->
        // Exclude prolonged high or low water from the moving part of a leg.
        val departure = (left..index).last { hours[it].epoch >= turn.epoch && hours[it].levelM == turn.levelM }
        val from = hours[departure].epoch
        val duration = end.first.epoch - from
        val elapsed = at - from
        when {
            elapsed * 3 <= duration -> LegPart.EARLY
            elapsed * 3 >= 2 * duration -> LegPart.LATE
            else -> LegPart.MIDDLE
        }
    }
    return TideMotion(move, part, if (end.second) LevelEvent.HIGH else LevelEvent.LOW, end.first.epoch)
}
