/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ui.main

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.osfans.trime.R
import com.osfans.trime.ui.common.SettingsClickItem
import com.osfans.trime.ui.common.SettingsDivider
import com.osfans.trime.ui.common.SettingsSection

@Composable
fun MainScreen(
    onNavigate: (NavigationRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
    ) {
        item {
            SettingsSection(title = "") {
                SettingsClickItem(
                    title = stringResource(R.string.schemata),
                    icon = R.drawable.ic_sym_view_list_24,
                    onClick = { onNavigate(NavigationRoute.SchemaList) },
                )
                SettingsDivider()
                SettingsClickItem(
                    title = stringResource(R.string.user_dictionary),
                    icon = R.drawable.ic_sym_book_24,
                    onClick = { onNavigate(NavigationRoute.UserDict) },
                )
                SettingsDivider()
                SettingsClickItem(
                    title = stringResource(R.string.profile),
                    icon = R.drawable.ic_sym_folder_24,
                    onClick = { onNavigate(NavigationRoute.Profile) },
                )
            }
        }
        item {
            SettingsSection(title = "") {
                val items =
                    listOf(
                        R.string.general to (R.drawable.ic_sym_tune_24 to NavigationRoute.General),
                        R.string.virtual_keyboard to
                            (R.drawable.ic_sym_keyboard_24 to NavigationRoute.VirtualKeyboard),
                        R.string.candidates_window to
                            (R.drawable.ic_sym_list_alt_24 to NavigationRoute.CandidatesWindow),
                        R.string.theme to (R.drawable.ic_sym_palette_24 to NavigationRoute.Theme),
                        R.string.clipboard to (R.drawable.ic_sym_content_paste_24 to NavigationRoute.Clipboard),
                        R.string.advanced to (R.drawable.ic_sym_more_horiz_24 to NavigationRoute.Advanced),
                    )
                items.forEachIndexed { index, (title, iconAndRoute) ->
                    val (icon, route) = iconAndRoute
                    SettingsClickItem(
                        title = stringResource(title),
                        icon = icon,
                        onClick = { onNavigate(route) },
                    )
                    if (index != items.lastIndex) SettingsDivider()
                }
            }
        }
    }
}
