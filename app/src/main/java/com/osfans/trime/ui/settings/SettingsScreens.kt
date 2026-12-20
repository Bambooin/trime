/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.osfans.trime.R
import com.osfans.trime.data.prefs.AppPrefs
import com.osfans.trime.data.soundeffect.SoundEffectManager
import com.osfans.trime.data.theme.ColorManager
import com.osfans.trime.data.theme.ThemeItem
import com.osfans.trime.data.theme.ThemeManager
import com.osfans.trime.ui.common.SettingsClickItem
import com.osfans.trime.ui.common.SettingsSection
import com.osfans.trime.util.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GeneralSettingsScreen(modifier: Modifier = Modifier) {
    PreferencesScreen(provider = AppPrefs.defaultInstance().general, modifier = modifier)
}

@Composable
fun CandidatesSettingsScreen(modifier: Modifier = Modifier) {
    PreferencesScreen(provider = AppPrefs.defaultInstance().candidates, modifier = modifier)
}

@Composable
fun ClipboardSettingsScreen(modifier: Modifier = Modifier) {
    PreferencesScreen(provider = AppPrefs.defaultInstance().clipboard, modifier = modifier)
}

@Composable
fun KeyboardSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var showSoundEffectPicker by remember { mutableStateOf(false) }

    PreferencesScreen(
        provider = AppPrefs.defaultInstance().keyboard,
        modifier = modifier,
        onCustomClick = { key ->
            if (key == AppPrefs.Keyboard.CUSTOM_SOUND_EFFECT) {
                showSoundEffectPicker = true
                true
            } else {
                false
            }
        },
    )

    if (showSoundEffectPicker) {
        val all = remember { SoundEffectManager.getAllSoundEffects().map { it.name } }
        val current = remember { SoundEffectManager.activeSoundEffect?.name ?: "" }
        SimpleChoiceDialog(
            title = stringResource(R.string.custom_sound_effect_name),
            entries = all,
            selectedIndex = all.indexOf(current),
            emptyMessage = stringResource(R.string.no_effect_to_select),
            onSelect = { index ->
                if (all[index] != current) SoundEffectManager.switchEffect(all[index])
                showSoundEffectPicker = false
            },
            onDismiss = { showSoundEffectPicker = false },
        )
    }
}

@Composable
fun ThemeSettingsScreen(
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf<ThemePickerMode?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        ThemeManager.syncToDeviceEncryptedStorage()
    }
    DisposableEffect(Unit) {
        onDispose { ThemeManager.syncToDeviceEncryptedStorage() }
    }

    PreferencesScreen(
        provider = ThemeManager.prefs,
        modifier = modifier,
        onCustomClick = { key ->
            when (key) {
                ThemeManager.prefs.selectedTheme.key -> {
                    picker = ThemePickerMode.Theme
                    true
                }

                ThemeManager.prefs.normalModeColor.key -> {
                    picker = ThemePickerMode.ColorScheme
                    true
                }

                else -> false
            }
        },
        footer = {
            SettingsSection(title = "") {
                SettingsClickItem(
                    title = stringResource(R.string.theme_diagnostics),
                    summary = stringResource(R.string.theme_diagnostics_summary),
                    onClick = onOpenDiagnostics,
                )
            }
        },
    )

    when (picker) {
        ThemePickerMode.Theme -> ThemePickerDialog(
            scope = scope,
            onDismiss = { picker = null },
            onSelected = { picker = null },
        )

        ThemePickerMode.ColorScheme -> ColorSchemePickerDialog(
            onDismiss = { picker = null },
        )

        null -> Unit
    }
}

private enum class ThemePickerMode { Theme, ColorScheme }

@Composable
private fun ThemePickerDialog(
    scope: CoroutineScope,
    onDismiss: () -> Unit,
    onSelected: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var themes by remember { mutableStateOf<List<ThemeItem>?>(null) }
    val selected = ThemeManager.prefs.selectedTheme.getValue()

    LaunchedEffect(Unit) {
        themes = withContext(Dispatchers.IO) { ThemeManager.getAllThemes() }
    }

    val loaded = themes
    if (loaded == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.selected_theme)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
        return
    }

    SimpleChoiceDialog(
        title = stringResource(R.string.selected_theme),
        entries = loaded.map { it.name },
        selectedIndex = loaded.indexOfFirst { it.configId == selected },
        emptyMessage = stringResource(R.string.no_theme_to_select),
        onSelect = { index ->
            val newItem = loaded[index]
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { com.osfans.trime.core.data.UserDataManager.sync() }
                    ThemeManager.selectTheme(newItem.configId)
                }.onSuccess { resolvedThemeId ->
                    if (resolvedThemeId != newItem.configId) {
                        val fallbackName =
                            loaded.firstOrNull { it.configId == resolvedThemeId }?.name
                                ?: resolvedThemeId
                        context.toast(
                            resources.getString(
                                R.string.theme_unavailable_fallback,
                                newItem.name,
                                fallbackName,
                            ),
                            android.widget.Toast.LENGTH_LONG,
                        )
                    }
                }.onFailure {
                    context.toast(R.string.deploy_finish)
                }
                onSelected()
            }
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun ColorSchemePickerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val presetSchemes = remember { ThemeManager.activeTheme.presetColorSchemes.entries.toList() }
    val currentScheme = remember { ColorManager.activeColorScheme }
    SimpleChoiceDialog(
        title = stringResource(R.string.normal_mode_color),
        entries = presetSchemes.map { it.value["name"] ?: it.key },
        selectedIndex = presetSchemes.indexOfFirst { it.value == currentScheme },
        emptyMessage = stringResource(R.string.no_color_to_select),
        onSelect = { index ->
            val scheme = presetSchemes[index]
            if (scheme.value != currentScheme) {
                ColorManager.setColorScheme(scheme.key)
            }
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun SimpleChoiceDialog(
    title: String,
    entries: List<String>,
    selectedIndex: Int,
    emptyMessage: String,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (entries.isEmpty()) {
                    Text(emptyMessage)
                }
                entries.forEachIndexed { index, entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = index == selectedIndex,
                                role = Role.RadioButton,
                                onClick = { onSelect(index) },
                            )
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = index == selectedIndex,
                            onClick = null,
                        )
                        Text(
                            text = entry,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun AdvancedSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    PreferencesScreen(
        provider = AppPrefs.defaultInstance().advanced,
        modifier = modifier,
        onValueChanged = { key ->
            when (key) {
                AppPrefs.Advanced.UI_MODE -> {
                    val mode =
                        when (AppPrefs.defaultInstance().advanced.uiMode.getValue()) {
                            AppPrefs.Advanced.UiMode.AUTO -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                            AppPrefs.Advanced.UiMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                            AppPrefs.Advanced.UiMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                        }
                    AppCompatDelegate.setDefaultNightMode(mode)
                }

                AppPrefs.Advanced.SHOW_APP_ICON -> {
                    showLauncherAlias(
                        context,
                        AppPrefs.defaultInstance().advanced.showAppIcon.getValue(),
                    )
                }
            }
        },
    )
}

private fun showLauncherAlias(
    context: Context,
    enable: Boolean,
) {
    val state = if (enable) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } else {
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }
    context.packageManager.setComponentEnabledSetting(
        ComponentName(context, "com.osfans.trime.MainLauncherAlias"),
        state,
        PackageManager.DONT_KILL_APP,
    )
}
