/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.crashreport

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.core.os.UserManagerCompat
import com.osfans.trime.BuildConfig
import com.osfans.trime.R
import com.osfans.trime.TrimeApplication
import com.osfans.trime.ui.main.MainActivity
import com.osfans.trime.ui.theme.TrimeTheme
import com.osfans.trime.util.Const
import com.osfans.trime.util.DeviceInfo
import com.osfans.trime.util.Logcat
import com.osfans.trime.util.toast
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Shows a crash report locally and lets the user submit it manually.
 *
 * Layout and report format are adapted from Amaze File Manager's ErrorActivity,
 * which is itself adapted from NewPipe.
 */
class CrashReportActivity : AppCompatActivity() {
    private var stackTrace by mutableStateOf("")
    private var crashedPid by mutableStateOf<Int?>(null)
    private var deviceInfo by mutableStateOf("")
    private var reportVersion by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        bindReport(intent)
        setContent {
            TrimeTheme {
                key(reportVersion) {
                    CrashReportScreen(
                        stackTrace = stackTrace,
                        crashedPid = crashedPid,
                        deviceInfo = deviceInfo,
                        onBack = ::navigateToMain,
                    )
                }
            }
        }
        // The activity opened successfully, so the notification fallback is not needed.
        CrashNotification.cancel(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        CrashNotification.cancel(this)
        bindReport(intent)
    }

    private fun bindReport(intent: Intent) {
        val pending = CrashReport.loadPending(this)
        val trace = intent.getStringExtra(CrashReport.EXTRA_STACK_TRACE) ?: pending?.stackTrace
        stackTrace = CrashReport.truncate(trace)
        crashedPid =
            intent.getIntExtra(CrashReport.EXTRA_PID, -1).takeIf { it > 0 }
                ?: pending?.pid
                ?: TrimeApplication.getLastPid()?.takeIf { it > 0 }
        deviceInfo = DeviceInfo.get(this)
        reportVersion += 1
    }

    private fun navigateToMain() {
        if (!UserManagerCompat.isUserUnlocked(this)) {
            toast(R.string.crash_report_unlock_required)
            return
        }
        try {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                },
            )
            CrashReport.clearPending(this)
            finish()
        } catch (e: Exception) {
            toast(e)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CrashReportScreen(
    stackTrace: String,
    crashedPid: Int?,
    deviceInfo: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.crash_report_share)
    val appName = stringResource(R.string.trime_app_name)
    var comment by rememberSaveable { mutableStateOf("") }
    val logcat = remember(crashedPid) { Logcat(crashedPid) }
    val logLines = remember { mutableStateListOf<String>() }

    DisposableEffect(logcat) {
        onDispose { logcat.shutdownLogFlow() }
    }
    LaunchedEffect(logcat) {
        // Subscribe before starting the logcat process so no early lines are dropped.
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            logcat.logFlow.collect { logLines.add(it) }
        }
        logcat.initLogFlow()
        collector.join()
    }

    BackHandler(onBack = onBack)

    fun buildMarkdown(): String =
        buildCrashMarkdown(
            appName = appName,
            comment = comment,
            deviceInfo = deviceInfo,
            logcat = CrashReport.truncate(logLines.joinToString("\n")),
            stackTrace = stackTrace,
        )

    fun copyReport() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("crash report", buildMarkdown()))
        CrashReport.clearPending(context)
        // Android 13+ already shows a clipboard toast of its own.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            context.toast(R.string.crash_report_copied)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.ime),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.crash_report_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sym_arrow_back_24),
                            contentDescription = null,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.app_crash_message),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            SectionTitle(
                text = stringResource(R.string.crash_report_comment),
                modifier = Modifier.padding(top = 16.dp),
            )
            OutlinedTextField(
                value = comment,
                onValueChange = { comment = it },
                placeholder = { Text(stringResource(R.string.crash_report_comment_hint)) },
                minLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )

            SectionTitle(
                text = stringResource(R.string.crash_report_device_info),
                modifier = Modifier.padding(top = 16.dp),
            )
            SelectionContainer {
                Text(
                    text = deviceInfo,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionTitle(
                text = stringResource(R.string.crash_report_stack_trace),
                modifier = Modifier.padding(top = 16.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                SelectionContainer {
                    Text(
                        text = stackTrace,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            SectionTitle(
                text = stringResource(R.string.crash_report_logcat),
                modifier = Modifier.padding(top = 16.dp),
            )
            CrashLogcat(
                lines = logLines,
                modifier = Modifier.padding(top = 4.dp),
            )

            Text(
                text = stringResource(R.string.crash_report_github_notice),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { copyReport() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.crash_report_copy))
                }
                OutlinedButton(
                    onClick = {
                        val share =
                            Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, buildMarkdown())
                            }
                        try {
                            context.startActivity(
                                Intent.createChooser(share, shareTitle),
                            )
                            CrashReport.clearPending(context)
                        } catch (e: Exception) {
                            context.toast(e)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(shareTitle)
                }
                Button(
                    onClick = {
                        copyReport()
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, CrashReport.GITHUB_ISSUE_URL.toUri()),
                            )
                        }.onFailure {
                            context.toast(it)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.crash_report_open_issue))
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun CrashLogcat(
    lines: List<String>,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp),
    ) {
        items(lines) { line ->
            val color =
                when (line.getOrNull(19)) {
                    'V', 'D' -> colorScheme.onSurfaceVariant
                    'I' -> colorScheme.primary
                    'W' -> colorScheme.tertiary
                    'E', 'F' -> colorScheme.error
                    else -> colorScheme.onSurface
                }
            Text(
                text = line,
                color = color,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private fun buildCrashMarkdown(
    appName: String,
    comment: String,
    deviceInfo: String,
    logcat: String,
    stackTrace: String,
): String = buildString {
    append("## Issue explanation (write below this line)\n\n")
    append(comment.trim()).append("\n\n")
    append("## Exception\n")
    append("* __App Name:__ ").append(appName).append('\n')
    append("* __Package:__ ").append(BuildConfig.APPLICATION_ID).append('\n')
    append("* __Version:__ ").append(Const.VERSION_NAME).append('\n')
    append("* __OS:__ Android ")
        .append(Build.VERSION.RELEASE)
        .append(" (API ")
        .append(Build.VERSION.SDK_INT)
        .append(")\n")
    append("* __Device:__ ").append(Build.DEVICE).append('\n')
    append("* __Model:__ ").append(Build.MODEL).append('\n')
    append("* __Product:__ ").append(Build.PRODUCT).append('\n')
    append('\n')
    append("## Device info\n```\n")
    append(deviceInfo)
    append("\n```\n\n")
    append("## Logcat\n```\n")
    append(logcat)
    append("\n```\n\n")
    append("<details><summary><b>Crash log</b></summary><p>\n\n")
    append("```\n").append(stackTrace).append("\n```\n")
    append("</details>\n<hr>\n")
}
