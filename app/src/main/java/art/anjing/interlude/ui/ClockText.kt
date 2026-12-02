package art.anjing.interlude.ui

import android.icu.util.ChineseCalendar
import android.icu.util.Calendar
import android.icu.util.TimeZone
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LunarMonths = listOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
private val HeavenlyStems = listOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
private val EarthlyBranches = listOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
private val LunarDigits = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十")
private val TimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DateFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

internal data class ClockText(val time: String, val date: String, val lunar: String)

internal fun clockText(now: ZonedDateTime = ZonedDateTime.now()): ClockText {
    val lunar = ChineseCalendar(TimeZone.getTimeZone(java.util.TimeZone.getTimeZone(now.zone).id)).apply {
        timeInMillis = now.toInstant().toEpochMilli()
    }
    val day = lunar.get(Calendar.DAY_OF_MONTH)
    val dayText = when (day) {
        in 1..10 -> "初${LunarDigits[day - 1]}"
        in 11..19 -> "十${LunarDigits[day - 11]}"
        20 -> "二十"
        in 21..29 -> "廿${LunarDigits[day - 21]}"
        else -> "三十"
    }
    val cycleYear = lunar.get(Calendar.YEAR)
    val yearText = "${HeavenlyStems[(cycleYear - 1) % 10]}${EarthlyBranches[(cycleYear - 1) % 12]}年"
    val leap = if (lunar.get(Calendar.IS_LEAP_MONTH) == 1) "闰" else ""
    return ClockText(
        now.format(TimeFormatter),
        now.format(DateFormatter).uppercase(Locale.ENGLISH),
        "$yearText$leap${LunarMonths[lunar.get(Calendar.MONTH)]}月$dayText",
    )
}
