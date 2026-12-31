package com.lo.minimal.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Appearance { LIGHT, DARK, SYSTEM }

data class AppSettings(
    val currencyCode: String = "TWD",
    val appearance: Appearance = Appearance.SYSTEM,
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
    )

    fun setCurrency(code: String) {
        prefs.edit().putString(KEY_CURRENCY, code).apply()
        _settings.value = _settings.value.copy(currencyCode = code)
    }

    fun setAppearance(appearance: Appearance) {
        prefs.edit().putString(KEY_APPEARANCE, appearance.name).apply()
        _settings.value = _settings.value.copy(appearance = appearance)
    }

    companion object {
        val CURRENCIES = listOf("TWD", "USD", "JPY", "KRW", "EUR", "HKD")
        private const val KEY_CURRENCY = "currency"
        private const val KEY_APPEARANCE = "appearance"
    }
}
