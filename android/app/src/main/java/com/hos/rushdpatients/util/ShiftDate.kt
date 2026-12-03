package com.hos.rushdpatients.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.DayOfWeek

object ShiftDate {
    private val rolloverTime: LocalTime = LocalTime.of(9, 30)

    fun endOf(date: LocalDate): java.time.Instant = date.plusDays(1).atTime(rolloverTime)
        .atZone(java.time.ZoneId.systemDefault()).toInstant()

    /** The previous calendar date remains active until 09:30 local time. */
    fun current(now: LocalDateTime = LocalDateTime.now()): LocalDate =
        if (now.toLocalTime().isBefore(rolloverTime)) {
            now.toLocalDate().minusDays(1)
        } else {
            now.toLocalDate()
        }

    /** Format an already selected display/report day without consulting the clock again. */
    fun arabicLabel(
        date: LocalDate,
        includeShiftPrefix: Boolean = true,
        includeWeekdaySeparator: Boolean = true
    ): String {
        // Keep ISO date groups in LTR order inside the surrounding Arabic label.
        val prefix = if (includeShiftPrefix) "مناوبة " else ""
        val separator = if (includeWeekdaySeparator) " • " else " "
        return "$prefix${arabicWeekday(date)}$separator\u2066$date\u2069"
    }

    internal fun arabicWeekday(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.SUNDAY -> "الأحد"
        DayOfWeek.MONDAY -> "الاثنين"
        DayOfWeek.TUESDAY -> "الثلاثاء"
        DayOfWeek.WEDNESDAY -> "الأربعاء"
        DayOfWeek.THURSDAY -> "الخميس"
        DayOfWeek.FRIDAY -> "الجمعة"
        DayOfWeek.SATURDAY -> "السبت"
    }
}
