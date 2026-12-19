/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ui.theme

import android.app.Activity
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.osfans.trime.data.prefs.AppPrefs
import com.osfans.trime.util.defaultSharedPreferences

@Composable
fun TrimeTheme(
    darkTheme: Boolean = rememberAppDarkTheme(),
    dynamicColor: Boolean = rememberDynamicColorEnabled(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> TrimeDarkColorScheme

        else -> TrimeLightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TrimeTypography,
        shapes = TrimeShapes,
        content = content,
    )
}

@Composable
private fun rememberAppDarkTheme(): Boolean {
    val context = LocalContext.current
    val prefs = remember(context) { context.defaultSharedPreferences() }
    var mode by remember(prefs) { mutableStateOf(uiModeOf(prefs)) }
    DisposableEffect(prefs) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == AppPrefs.Advanced.UI_MODE) mode = uiModeOf(prefs)
            }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return when (mode) {
        AppPrefs.Advanced.UiMode.AUTO -> isSystemInDarkTheme()
        AppPrefs.Advanced.UiMode.LIGHT -> false
        AppPrefs.Advanced.UiMode.DARK -> true
    }
}

private fun uiModeOf(prefs: SharedPreferences): AppPrefs.Advanced.UiMode = runCatching {
    prefs.getString(AppPrefs.Advanced.UI_MODE, null)?.let {
        AppPrefs.Advanced.UiMode.valueOf(it.uppercase())
    }
}.getOrNull() ?: AppPrefs.Advanced.UiMode.AUTO

@Composable
private fun rememberDynamicColorEnabled(): Boolean {
    val context = LocalContext.current
    val prefs = remember(context) { context.defaultSharedPreferences() }
    var enabled by remember(prefs) {
        mutableStateOf(
            prefs.getBoolean(AppPrefs.Advanced.DYNAMIC_COLOR, true),
        )
    }
    DisposableEffect(prefs) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == AppPrefs.Advanced.DYNAMIC_COLOR) {
                    enabled = prefs.getBoolean(AppPrefs.Advanced.DYNAMIC_COLOR, true)
                }
            }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return enabled
}
