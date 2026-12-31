package com.lo.minimal.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Appearance { LIGHT, DARK, SYSTEM }

data class AppSettings(
    val currencyCode: String = "TWD",
    val appearance: Appearance = Appearance.SYSTEM,
    /** Last selected custom query range as epoch days; null until first chosen. */
    val rangeStartEpochDay: Long? = null,
    val rangeEndEpochDay: Long? = null,
)

/** Lightweight settings backed by SharedPreferences (no extra dependency). */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("minimal_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings

    private fun load(): AppSettings = AppSettings(
        currencyCode = prefs.getString(KEY_CURRENCY, "TWD") ?: "TWD",
        appearance = try {
            Appearance.valueOf(prefs.getString(KEY_APPEARANCE, Appearance.SYSTEM.name) ?: Appearance.SYSTEM.name)
        } catch (e: IllegalArgumentException) { Appearance.SYSTEM },
        rangeStartEpochDay = prefs.getLong(KEY_RANGE_START, Long.MIN_VALUE)
            .takeIf { it != Long.MIN_VALUE },
        rangeEndEpochDay = prefs.getLong(KEY_RANGE_END, Long.MIN_VALUE)
            .takeIf { it != Long.MIN_VALUE },
    )

    fun setCurrency(code: String) {
        prefs.edit().putString(KEY_CURRENCY, code).apply()
        _settings.value = _settings.value.copy(currencyCode = code)
    }

    fun setAppearance(appearance: Appearance) {
        prefs.edit().putString(KEY_APPEARANCE, appearance.name).apply()
        _settings.value = _settings.value.copy(appearance = appearance)
    }

    fun setRange(startEpochDay: Long, endEpochDay: Long) {
        prefs.edit()
            .putLong(KEY_RANGE_START, startEpochDay)
            .putLong(KEY_RANGE_END, endEpochDay)
            .apply()
        _settings.value = _settings.value.copy(
            rangeStartEpochDay = startEpochDay,
            rangeEndEpochDay = endEpochDay,
        )
    }

    companion object {
        val CURRENCIES = listOf("TWD", "USD", "JPY", "KRW", "EUR", "HKD")
        private const val KEY_CURRENCY = "currency"
        private const val KEY_APPEARANCE = "appearance"
        private const val KEY_RANGE_START = "range_start_epoch_day"
        private const val KEY_RANGE_END = "range_end_epoch_day"
    }
}
