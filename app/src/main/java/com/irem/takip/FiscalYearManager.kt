package com.irem.takip

import android.content.Context
import java.util.Calendar

object FiscalYearManager {
    private const val PREFS_NAME = "takip_fiscal_year"
    private const val ACTIVE_YEAR_KEY = "active_year"

    private var preferences: android.content.SharedPreferences? = null
    var activeYear: Int = Calendar.getInstance().get(Calendar.YEAR)
        private set

    fun initialize(context: Context) {
        preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        activeYear = preferences?.getInt(ACTIVE_YEAR_KEY, activeYear) ?: activeYear
    }

    fun setActiveYear(year: Int) {
        require(year in 2000..2100) { "Geçersiz mali yıl: $year" }
        activeYear = year
        preferences?.edit()?.putInt(ACTIVE_YEAR_KEY, year)?.apply()
    }

    fun availableYears(): List<Int> {
        val current = Calendar.getInstance().get(Calendar.YEAR)
        val first = minOf(2024, current - 2)
        val last = maxOf(2030, current + 4)
        return (first..last).toList()
    }

    fun defaultDateMillis(): Long {
        val now = Calendar.getInstance()
        if (now.get(Calendar.YEAR) == activeYear) return now.timeInMillis
        return Calendar.getInstance().apply {
            clear()
            set(activeYear, Calendar.JANUARY, 1, 9, 0, 0)
        }.timeInMillis
    }
}
