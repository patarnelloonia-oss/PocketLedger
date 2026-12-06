package com.example.pocketledger.util

import java.text.DecimalFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToLong

object FormatUtils {
    private val currencyFormat = DecimalFormat("#,##0.00")
    private val plainDecimalFormat = DecimalFormat("0.00")
    private val dateHeaderFormatter = DateTimeFormatter.ofPattern("MM月dd日")
    private val fullDateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun formatCents(cents: Long, withSymbol: Boolean = true): String {
        val sign = if (cents < 0) "-" else ""
        val formatted = currencyFormat.format(abs(cents) / 100.0)
        return if (withSymbol) "${sign}¥$formatted" else "$sign$formatted"
    }

    fun formatPlainYuan(cents: Long): String {
        return plainDecimalFormat.format(cents / 100.0)
    }

    fun parseYuanToCents(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        val value = cleaned.toDoubleOrNull() ?: return null
        if (value <= 0.0 || value > 999_999_999.0) return null
        return (value * 100.0).roundToLong()
    }

    fun formatMonth(yearMonth: YearMonth): String =
        "${yearMonth.year}年${yearMonth.monthValue.toString().padStart(2, '0')}月"

    fun formatDayHeader(date: LocalDate): String {
        val today = LocalDate.now()
        val label = when (date) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            else -> dayOfWeekZh(date.dayOfWeek)
        }
        return "${date.format(dateHeaderFormatter)} $label"
    }

    fun formatFullDate(date: LocalDate): String = date.format(fullDateFormatter)

    private fun dayOfWeekZh(dow: DayOfWeek): String = when (dow) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }
}
