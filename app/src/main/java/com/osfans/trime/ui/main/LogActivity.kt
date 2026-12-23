/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.osfans.trime.R
import com.osfans.trime.ui.theme.TrimeTheme
import com.osfans.trime.util.DeviceInfo
import com.osfans.trime.util.Logcat
import com.osfans.trime.util.iso8601UTCDateTime
import com.osfans.trime.util.toast
import io.github.whiredplanck.storageaccess.StorageAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class LogActivity : ComponentActivity() {
    private val storageAccess = StorageAccess(this)

    companion object {
        const val FROM_DEPLOY = "from_deploy"
        const val DEPLOY_FAILURE_TRACE = "deploy_failure_trace"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val fromDeploy = intent.hasExtra(FROM_DEPLOY)
        val deployTrace = intent.getStringExtra(DEPLOY_FAILURE_TRACE) ?: "<empty>"
        setContent {
            TrimeTheme {
                LogScreen(
                    fromDeploy = fromDeploy,
                    deployTrace = deployTrace,
                    onBack = ::finish,
                    scope = lifecycleScope,
                    storageAccess = storageAccess,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogScreen(
    fromDeploy: Boolean,
    deployTrace: String,
    onBack: () -> Unit,
    scope: CoroutineScope,
    storageAccess: StorageAccess,
) {
    val context = LocalContext.current
    val logcat = remember(fromDeploy) { if (fromDeploy) null else Logcat() }
    val lines = remember(fromDeploy) {
        mutableStateListOf<String>().apply {
            if (fromDeploy) add(deployTrace)
        }
    }
    val listState = rememberLazyListState()

    DisposableEffect(logcat) {
        onDispose {
            logcat?.shutdownLogFlow()
            logcat?.cancel()
        }
    }
    LaunchedEffect(logcat) {
        val active = logcat ?: return@LaunchedEffect
        // Subscribe before starting logcat so no early lines are dropped.
        val collector =
            launch(start = CoroutineStart.UNDISPATCHED) {
                active.logFlow.collect { lines.add(it) }
            }
        active.initLogFlow()
        collector.join()
    }

    val currentLog = lines.joinToString("\n")

    fun copyLog() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("log", currentLog))
        if (clipboard.hasPrimaryClip()) {
            context.toast(R.string.copy_done)
        }
    }

    fun exportLog() {
        scope.launch {
            val result =
                runCatching {
                    val doc =
                        storageAccess.createFile(
                            filename = "${context.packageName}-${iso8601UTCDateTime()}.txt",
                            mimeType = "text/plain",
                        ) ?: return@runCatching
                    StorageAccess.writeFile(doc.uri) { outs ->
                        outs.bufferedWriter().use {
                            it.write(DeviceInfo.get(context))
                            it.newLine()
                            it.write(lines.joinToString("\n"))
                        }
                    }
                }
            context.toast(result)
        }
    }

    fun jumpToBottom() {
        if (lines.isNotEmpty()) {
            scope.launch {
                listState.animateScrollToItem(lines.lastIndex)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (fromDeploy) R.string.deploy_failure else R.string.real_time_logs,
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sym_arrow_back_24),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    if (!fromDeploy) {
                        TextButton(onClick = { lines.clear() }) {
                            Text(stringResource(R.string.clear))
                        }
                    }
                    TextButton(onClick = { exportLog() }) {
                        Text(stringResource(R.string.export))
                    }
                    if (fromDeploy) {
                        TextButton(onClick = { copyLog() }) {
                            Text(stringResource(android.R.string.copy))
                        }
                    }
                    TextButton(onClick = { jumpToBottom() }) {
                        Text(stringResource(R.string.scroll_to_bottom))
                    }
                }
            }
        },
    ) { padding ->
        val colorScheme = MaterialTheme.colorScheme
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            itemsIndexed(lines) { _, line ->
                val color = when (line.getOrNull(19)) {
                    'V', 'D' -> colorScheme.onSurfaceVariant
                    'I' -> colorScheme.primary
                    'W' -> colorScheme.tertiary
                    'E', 'F' -> colorScheme.error
                    else -> colorScheme.onSurface
                }
                Text(
                    text = line,
                    color = color,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    softWrap = false,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
    }
}
