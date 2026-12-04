package com.kmitchel.tether.data

import android.content.Context
import android.content.SharedPreferences
import com.kmitchel.tether.terminal.CursorStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TetherSettings(
    val fontSizeSp: Float = 13f,
    val colorSchemeId: String = "tether_dark",
    val cursorStyle: CursorStyle = CursorStyle.BLOCK,
    val scrollbackLines: Int = 5000,
    val defaultKeepAliveSeconds: Int = 30,
    val hapticBell: Boolean = true,
    val wakeLockEnabled: Boolean = true,
    val biometricLockEnabled: Boolean = false,
)

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("tether_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<TetherSettings> = _settings.asStateFlow()

    private fun read(): TetherSettings = TetherSettings(
        fontSizeSp = prefs.getFloat("font_size_sp", 13f).coerceIn(8f, 28f),
        colorSchemeId = prefs.getString("color_scheme_id", "tether_dark") ?: "tether_dark",
        cursorStyle = runCatching {
            CursorStyle.valueOf(prefs.getString("cursor_style", CursorStyle.BLOCK.name) ?: CursorStyle.BLOCK.name)
        }.getOrDefault(CursorStyle.BLOCK),
        scrollbackLines = prefs.getInt("scrollback_lines", 5000).coerceIn(500, 20000),
        defaultKeepAliveSeconds = prefs.getInt("keep_alive_seconds", 30).coerceIn(0, 300),
        hapticBell = prefs.getBoolean("haptic_bell", true),
        wakeLockEnabled = prefs.getBoolean("wake_lock_enabled", true),
        biometricLockEnabled = prefs.getBoolean("biometric_lock_enabled", false),
    )

    fun update(transform: (TetherSettings) -> TetherSettings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putFloat("font_size_sp", next.fontSizeSp.coerceIn(8f, 28f))
            .putString("color_scheme_id", next.colorSchemeId)
            .putString("cursor_style", next.cursorStyle.name)
            .putInt("scrollback_lines", next.scrollbackLines.coerceIn(500, 20000))
            .putInt("keep_alive_seconds", next.defaultKeepAliveSeconds.coerceIn(0, 300))
            .putBoolean("haptic_bell", next.hapticBell)
            .putBoolean("wake_lock_enabled", next.wakeLockEnabled)
            .putBoolean("biometric_lock_enabled", next.biometricLockEnabled)
            .apply()
        _settings.value = read()
    }
}
