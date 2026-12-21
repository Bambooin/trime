/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ui.setup

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.lifecycleScope
import com.osfans.trime.R
import com.osfans.trime.core.data.DataStorageMode
import com.osfans.trime.core.data.UserDataManager
import com.osfans.trime.data.prefs.AppPrefs
import com.osfans.trime.ui.main.MainActivity
import com.osfans.trime.ui.setup.SetupPage.Companion.firstUndonePage
import com.osfans.trime.ui.theme.TrimeTheme
import com.osfans.trime.util.appContext
import com.osfans.trime.util.createNotificationChannel
import com.osfans.trime.util.startActivity
import com.osfans.trime.util.toast
import io.github.whiredplanck.storageaccess.StorageAccess
import kotlinx.coroutines.launch
import splitties.systemservices.notificationManager

class SetupActivity : AppCompatActivity() {
    private val storageAccess = StorageAccess(this)
    private val prefs = AppPrefs.defaultInstance().profile

    private val refreshVersion = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TrimeTheme {
                SetupScreen(
                    refreshVersion = refreshVersion.intValue,
                    mode = prefs.dataStorageMode.getValue(),
                    onModeSelected = { newMode ->
                        prefs.dataStorageMode.setValue(newMode)
                        refreshVersion.intValue++
                    },
                    onPageAction = { page -> page.getButtonAction(this) },
                    onComplete = ::completeSetup,
                )
            }
        }
        shown = true
        createNotificationChannel(
            CHANNEL_ID,
            appContext.getString(R.string.setup_channel),
        )
    }

    fun pickDataPath() {
        lifecycleScope.launch {
            val picked = storageAccess.pickDirectory() ?: return@launch
            runCatching {
                UserDataManager.persistTreeUri(picked.uri)
                check(UserDataManager.sync())
                refreshVersion.intValue++
                toast(R.string.setup__data_path_imported)
            }.onFailure {
                // Keep the picked folder: the user is not forced to pick again, and a folder that
                // keeps failing makes the deploy path fall back to app-specific storage on its own.
                refreshVersion.intValue++
                toast(R.string.setup__data_path_import_failed)
            }
        }
    }

    private fun completeSetup() {
        startActivity<MainActivity>()
        finish()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        refreshVersion.intValue++
    }

    override fun onPause() {
        if (SetupPage.hasUndonePage()) {
            NotificationCompat
                .Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_trime_status)
                .setContentTitle(getText(R.string.trime_app_name))
                .setContentText(getText(R.string.setup__notify_hint))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, javaClass).apply {
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        },
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).setAutoCancel(true)
                .build()
                .let { notificationManager.notify(NOTIFY_ID, it) }
        }
        super.onPause()
    }

    override fun onResume() {
        notificationManager.cancel(NOTIFY_ID)
        super.onResume()
    }

    companion object {
        private var shown = false
        private const val CHANNEL_ID = "setup"
        private const val NOTIFY_ID = 87463

        fun shouldShowUp() = !shown && SetupPage.hasUndonePage()
    }
}

@Composable
private fun SetupScreen(
    refreshVersion: Int,
    mode: DataStorageMode,
    onModeSelected: (DataStorageMode) -> Unit,
    onPageAction: (SetupPage) -> Unit,
    onComplete: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSkipDialog by remember { mutableStateOf(false) }

    val initialPage = remember { firstUndonePage()?.ordinal ?: 0 }
    val pagerState =
        rememberPagerState(initialPage = initialPage) {
            SetupPage.entries.size
        }

    val pageIndex = pagerState.currentPage
    val page = SetupPage.entries[pageIndex]
    val isFirstPage = pageIndex == 0
    val isLastPage = pageIndex == SetupPage.entries.lastIndex

    val allDone = remember(refreshVersion) { !SetupPage.hasUndonePage() }
    val modeSetupDone = remember(refreshVersion) { SetupPage.Mode.isDone() }
    val showSkip = modeSetupDone && !allDone

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = modeSetupDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { position ->
                val currentPage = SetupPage.entries[position]
                val currentDone = remember(refreshVersion, currentPage) { currentPage.isDone() }
                val currentIsModePage = currentPage == SetupPage.Mode
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Image(
                        painter = painterResource(R.mipmap.ic_app_icon),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(bottom = 20.dp)
                            .size(96.dp),
                    )
                    Text(
                        text = currentPage.getStepText(context).toString(),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 20.dp),
                    )
                    Text(
                        text = AnnotatedString.fromHtml(
                            stringResource(currentPage.getHintTextRes()),
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (currentIsModePage) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                        ) {
                            StorageModeOption(
                                label = stringResource(R.string.sync_from_external),
                                description = stringResource(R.string.sync_from_external_desc),
                                selected = mode == DataStorageMode.EXTERNAL_SYNC,
                                onSelect = { onModeSelected(DataStorageMode.EXTERNAL_SYNC) },
                            )
                            StorageModeOption(
                                label = stringResource(R.string.use_app_specific_storage),
                                description = stringResource(R.string.use_app_specific_storage_desc),
                                selected = mode == DataStorageMode.APP_STORAGE,
                                onSelect = { onModeSelected(DataStorageMode.APP_STORAGE) },
                            )
                        }
                    }

                    val showActionButton = !currentDone && currentPage.showActionButton()
                    if (showActionButton) {
                        Button(
                            onClick = { onPageAction(currentPage) },
                            modifier = Modifier
                                .padding(top = 24.dp)
                                .height(56.dp),
                        ) {
                            Text(currentPage.getButtonText(context).toString())
                        }
                    }
                    if (currentDone) {
                        Row(
                            modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sym_check_circle_24),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.done),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (!isFirstPage) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                if (pageIndex > 0) pagerState.animateScrollToPage(pageIndex - 1)
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterStart),
                    ) {
                        Text(stringResource(R.string.setup__prev))
                    }
                }
                if (showSkip) {
                    TextButton(
                        onClick = { showSkipDialog = true },
                        modifier = Modifier.align(Alignment.Center),
                    ) {
                        Text(stringResource(R.string.setup__skip))
                    }
                }
                if (!(isLastPage && !allDone)) {
                    Button(
                        onClick = {
                            if (!isLastPage) {
                                scope.launch {
                                    pagerState.animateScrollToPage(pageIndex + 1)
                                }
                            } else {
                                onComplete()
                            }
                        },
                        enabled = modeSetupDone,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        Text(
                            stringResource(
                                if (isLastPage) R.string.done else R.string.setup__next,
                            ),
                        )
                    }
                }
            }
        }
    }

    if (showSkipDialog) {
        AlertDialog(
            onDismissRequest = { showSkipDialog = false },
            text = { Text(stringResource(R.string.setup__skip_hint)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSkipDialog = false
                        onComplete()
                    },
                ) {
                    Text(stringResource(R.string.setup__skip_hint_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSkipDialog = false }) {
                    Text(stringResource(R.string.setup__skip_hint_no))
                }
            },
        )
    }
}

@Composable
private fun StorageModeOption(
    label: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                onClick = onSelect,
                role = Role.RadioButton,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
    }
    Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(start = 32.dp, end = 4.dp, bottom = 12.dp),
    )
}
