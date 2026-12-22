/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ui.settings

import android.content.res.Resources
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.osfans.trime.R
import com.osfans.trime.data.prefs.AppPrefs
import com.osfans.trime.data.prefs.PreferenceDelegate
import com.osfans.trime.data.prefs.PreferenceDelegateProvider
import com.osfans.trime.data.prefs.PreferenceDelegateUi
import com.osfans.trime.ui.common.SettingsClickItem
import com.osfans.trime.ui.common.SettingsDivider
import com.osfans.trime.ui.common.SettingsSection
import com.osfans.trime.ui.common.SettingsSwitchItem
import com.osfans.trime.ui.common.SingleChoiceDialog
import kotlin.math.roundToInt

private val sectionOrder =
    listOf(
        R.string.section_typing,
        R.string.section_sharing,
        R.string.section_voice_input,
        R.string.section_layout,
        R.string.section_indicators,
        R.string.section_gestures,
        R.string.section_key_hooks,
        R.string.section_sound,
        R.string.section_vibration,
        R.string.section_speech,
        R.string.section_display,
        R.string.section_position,
        R.string.storage,
        R.string.section_capture,
        R.string.section_history,
        R.string.section_suggestions,
        R.string.section_rules,
        R.string.section_appearance,
        R.string.section_system,
        R.string.section_diagnostics,
    )

@Composable
fun PreferencesScreen(
    provider: PreferenceDelegateProvider,
    modifier: Modifier = Modifier,
    onCustomClick: (String) -> Boolean = { false },
    onValueChanged: (String) -> Unit = {},
    footer: (@Composable () -> Unit)? = null,
) {
    val version = rememberPreferenceVersion(provider)
    var dialog by remember { mutableStateOf<PreferenceDelegateUi<*>?>(null) }
    val sections =
        remember(provider) {
            provider.preferenceDelegatesUi
                .groupBy { it.section }
                .toList()
                .sortedBy { (section, _) ->
                    val index = section?.let(sectionOrder::indexOf) ?: -1
                    if (index >= 0) index else sectionOrder.size
                }
        }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        AppPrefs.defaultInstance().syncToDeviceEncryptedStorage()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
    ) {
        items(sections) { (section, rows) ->
            SettingsSection(
                title = section?.let { stringResource(it) }.orEmpty(),
            ) {
                rows.forEachIndexed { index, ui ->
                    PreferenceRow(
                        provider = provider,
                        ui = ui,
                        version = version,
                        onCustomClick = onCustomClick,
                        onOpenDialog = { dialog = it },
                        onValueChanged = onValueChanged,
                    )
                    if (index != rows.lastIndex) SettingsDivider()
                }
            }
        }
        footer?.let {
            item {
                it()
            }
        }
        item {
            androidx.compose.foundation.layout.Spacer(Modifier.heightIn(min = 24.dp))
        }
    }

    dialog?.let { ui ->
        PreferenceDialog(
            provider = provider,
            ui = ui,
            version = version,
            onDismiss = { dialog = null },
            onValueChanged = onValueChanged,
        )
    }
}

@Composable
private fun PreferenceRow(
    provider: PreferenceDelegateProvider,
    ui: PreferenceDelegateUi<*>,
    version: Int,
    onCustomClick: (String) -> Boolean,
    onOpenDialog: (PreferenceDelegateUi<*>) -> Unit,
    onValueChanged: (String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val enabled = remember(version, ui) { ui.isEnabled() }
    val title = stringResource(ui.titleRes())
    val summary = remember(version, ui, provider, context, resources) { ui.summary(provider, context, resources) }
    val value = remember(version, ui, provider) { provider.preferenceDelegates[ui.key]?.getValue() }

    when (ui) {
        is PreferenceDelegateUi.Switch -> {
            SettingsSwitchItem(
                title = title,
                summary = summary,
                checked = value as? Boolean ?: ui.defaultValue,
                icon = ui.icon,
                enabled = enabled,
                onCheckedChange = { checked ->
                    setDelegateValue(provider, ui.key, checked)
                    onValueChanged(ui.key)
                },
            )
        }

        is PreferenceDelegateUi.StringLike -> {
            SettingsClickItem(
                title = title,
                summary = summary,
                icon = ui.icon,
                enabled = enabled,
                onClick = { onCustomClick(ui.key).let { } },
            )
        }

        is PreferenceDelegateUi.StringList<*>,
        is PreferenceDelegateUi.UniversalStringList<*>,
        is PreferenceDelegateUi.EditText,
        is PreferenceDelegateUi.EditTextInt,
        is PreferenceDelegateUi.SeekBarInt,
        -> {
            SettingsClickItem(
                title = title,
                summary = summary,
                icon = ui.icon,
                enabled = enabled,
                onClick = {
                    if (!onCustomClick(ui.key)) onOpenDialog(ui)
                },
            )
        }
    }
}

@Composable
private fun PreferenceDialog(
    provider: PreferenceDelegateProvider,
    ui: PreferenceDelegateUi<*>,
    version: Int,
    onDismiss: () -> Unit,
    onValueChanged: (String) -> Unit,
) {
    when (ui) {
        is PreferenceDelegateUi.StringList<*> -> {
            val current = provider.preferenceDelegates[ui.key]?.getValue()
            val selectedIndex = ui.entryValues.indexOf(current)
            SingleChoiceDialog(
                title = stringResource(ui.title),
                entries = ui.entryLabels.map { stringResource(it) },
                selectedIndex = selectedIndex,
                emptyMessage = stringResource(R.string.no_options_to_select),
                onSelect = { index ->
                    setDelegateValue(provider, ui.key, ui.entryValues[index])
                    onValueChanged(ui.key)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        is PreferenceDelegateUi.UniversalStringList<*> -> {
            val context = LocalContext.current
            val values = remember(version, ui) { ui.entryValues() }
            val labels = remember(version, ui, context) { ui.entryLabels(context) }
            val current = provider.preferenceDelegates[ui.key]?.getValue()?.toString().orEmpty()
            SingleChoiceDialog(
                title = stringResource(ui.title),
                entries = labels.map { it.toString() },
                selectedIndex = values.indexOf(current),
                emptyMessage = stringResource(R.string.no_options_to_select),
                onSelect = { index ->
                    setDelegateValue(provider, ui.key, values[index])
                    onValueChanged(ui.key)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        is PreferenceDelegateUi.EditText -> {
            val current = provider.preferenceDelegates[ui.key]?.getValue()?.toString()
                ?: ui.defaultValue
            TextValueDialog(
                title = stringResource(ui.title),
                initial = current,
                message = ui.message?.let { stringResource(it) },
                onConfirm = { value ->
                    setDelegateValue(provider, ui.key, value)
                    onValueChanged(ui.key)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        is PreferenceDelegateUi.EditTextInt -> {
            val current = provider.preferenceDelegates[ui.key]?.getValue() as? Int
                ?: ui.defaultValue
            IntValueDialog(
                title = stringResource(ui.title),
                initial = current,
                min = ui.min,
                max = ui.max,
                unit = ui.unit,
                onConfirm = { value ->
                    setDelegateValue(provider, ui.key, value)
                    onValueChanged(ui.key)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        is PreferenceDelegateUi.SeekBarInt -> {
            val current = provider.preferenceDelegates[ui.key]?.getValue() as? Int
                ?: ui.defaultValue
            SliderValueDialog(
                title = stringResource(ui.title),
                initial = current,
                min = ui.min,
                max = ui.max,
                step = ui.step,
                unit = ui.unit,
                defaultValue = ui.defaultValue,
                defaultLabel = ui.defaultLabel?.let { stringResource(it) },
                useMinAsDefault = ui.useMinAsDefault,
                onConfirm = { value ->
                    setDelegateValue(provider, ui.key, value)
                    onValueChanged(ui.key)
                    onDismiss()
                },
                onDefault = {
                    setDelegateValue(provider, ui.key, ui.defaultValue)
                    onValueChanged(ui.key)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        is PreferenceDelegateUi.StringLike,
        is PreferenceDelegateUi.Switch,
        -> Unit
    }
}

@Composable
private fun TextValueDialog(
    title: String,
    initial: String,
    message: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                message?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun IntValueDialog(
    title: String,
    initial: Int,
    min: Int,
    max: Int,
    unit: String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial.toString()) }
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in min..max
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input ->
                    if (input.isEmpty() || input == "-" || input.toIntOrNull() != null) {
                        text = input
                    }
                },
                singleLine = true,
                isError = !valid,
                suffix = unit.takeIf { it.isNotBlank() }?.let { { Text(it) } },
                supportingText = {
                    if (!valid) {
                        Text(stringResource(R.string.value_out_of_range, min, max))
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    parsed?.let {
                        onConfirm(it.coerceIn(min, max))
                    }
                },
            ) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun SliderValueDialog(
    title: String,
    initial: Int,
    min: Int,
    max: Int,
    step: Int,
    unit: String,
    defaultValue: Int,
    defaultLabel: String?,
    useMinAsDefault: Boolean,
    onConfirm: (Int) -> Unit,
    onDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    val safeStep = step.coerceAtLeast(1)
    val intervals = ((max.toLong() - min.toLong()) / safeStep).coerceAtLeast(0L)
    val sliderSteps = (intervals - 1).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    val sliderState = rememberSliderState(
        value = initial.toFloat(),
        steps = sliderSteps,
        trackRange = min.toFloat()..max.toFloat(),
    )
    val snapped = (min + (((sliderState.value - min) / safeStep).roundToInt() * safeStep)).coerceIn(min, max)
    val text =
        if (defaultLabel != null && snapped == (if (useMinAsDefault) min else defaultValue)) {
            defaultLabel
        } else {
            "$snapped $unit".trim()
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Slider(
                    state = sliderState,
                    onValueChange = { sliderState.value = it },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(snapped) }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                TextButton(onClick = onDefault) {
                    Text(stringResource(R.string.default_))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        },
    )
}

@Composable
private fun rememberPreferenceVersion(provider: PreferenceDelegateProvider): Int {
    var version by remember(provider) { mutableIntStateOf(0) }
    val stores = remember(provider) {
        provider.preferenceDelegates.values.map { it.sharedPreferences }.toSet()
    }
    val keys = remember(provider) { provider.preferenceDelegates.keys.toSet() }
    DisposableEffect(provider, stores) {
        val listener =
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key != null && key in keys) version++
            }
        stores.forEach { it.registerOnSharedPreferenceChangeListener(listener) }
        onDispose { stores.forEach { it.unregisterOnSharedPreferenceChangeListener(listener) } }
    }
    return version
}

private fun PreferenceDelegateUi<*>.titleRes(): Int = when (this) {
    is PreferenceDelegateUi.StringLike -> title
    is PreferenceDelegateUi.Switch -> title
    is PreferenceDelegateUi.StringList<*> -> title
    is PreferenceDelegateUi.UniversalStringList<*> -> title
    is PreferenceDelegateUi.EditText -> title
    is PreferenceDelegateUi.EditTextInt -> title
    is PreferenceDelegateUi.SeekBarInt -> title
}

private fun PreferenceDelegateUi<*>.summary(
    provider: PreferenceDelegateProvider,
    context: android.content.Context,
    resources: Resources,
): String? {
    val value = provider.preferenceDelegates[key]?.getValue()
    return when (this) {
        is PreferenceDelegateUi.Switch -> summary?.let(resources::getString)

        is PreferenceDelegateUi.StringLike -> summary?.let(resources::getString)

        is PreferenceDelegateUi.StringList<*> -> {
            val index = entryValues.indexOf(value)
            entryLabels.getOrNull(index)?.let(resources::getString)
        }

        is PreferenceDelegateUi.UniversalStringList<*> -> {
            val values = entryValues()
            val index = values.indexOf(value?.toString())
            entryLabels(context).getOrNull(index)?.toString()
        }

        is PreferenceDelegateUi.EditText -> value?.toString().orEmpty()

        is PreferenceDelegateUi.EditTextInt -> "${value ?: defaultValue} $unit".trim()

        is PreferenceDelegateUi.SeekBarInt -> {
            val intValue = value as? Int ?: defaultValue
            if (defaultLabel != null && intValue == (if (useMinAsDefault) min else defaultValue)) {
                resources.getString(defaultLabel)
            } else {
                "$intValue $unit".trim()
            }
        }
    }
}

@Suppress("UNCHECKED_CAST")
private fun setDelegateValue(
    provider: PreferenceDelegateProvider,
    key: String,
    value: Any,
) {
    val delegate = provider.preferenceDelegates[key]
    if (delegate == null) {
        timber.log.Timber.w("Missing preference delegate: $key")
        return
    }
    (delegate as? PreferenceDelegate<Any>)?.setValue(value)
        ?: timber.log.Timber.w("Type mismatch for preference: $key")
}
