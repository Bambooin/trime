/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.osfans.trime.R
import com.osfans.trime.data.userdict.UserDictManager
import com.osfans.trime.util.toast
import io.github.whiredplanck.storageaccess.StorageAccess
import io.github.whiredplanck.storageaccess.StorageDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun UserDictionaryScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = context as? ComponentActivity
    val storageAccess = remember(activity) { activity?.let(::StorageAccess) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val entries = remember { mutableStateListOf<String>() }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        entries.clear()
        val list =
            withContext(Dispatchers.IO) {
                UserDictManager.getUserDictList().toList()
            }
        entries.addAll(list)
    }

    fun showSnackBar(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    suspend fun importFromDoc(
        doc: StorageDocument,
        dictName: String,
        merge: Boolean,
    ) {
        try {
            if (merge) {
                val result =
                    StorageAccess.readFile(doc.uri) { ins ->
                        UserDictManager.restoreUserDict(ins, doc.name)
                    }
                if (result.isSuccess) {
                    showSnackBar(resources.getString(R.string.restored_from_x, doc.name))
                    val refreshed =
                        withContext(Dispatchers.IO) {
                            UserDictManager.getUserDictList().toList()
                        }
                    entries.clear()
                    entries.addAll(refreshed)
                }
            } else {
                val count =
                    StorageAccess.readFile(doc.uri) { ins ->
                        UserDictManager.importUserDict(ins, dictName, doc.name).getOrThrow()
                    }
                showSnackBar(
                    resources.getQuantityString(
                        R.plurals.import_n_entries,
                        count,
                        count,
                    ),
                )
            }
        } catch (e: Exception) {
            errorMessage = e.localizedMessage ?: e.stackTraceToString()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
        ) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        entries.forEachIndexed { index, dictName ->
                            var menuExpanded by remember(dictName) { mutableStateOf(false) }
                            ListItem(
                                trailingContent = {
                                    Box {
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_sym_more_horiz_24),
                                                contentDescription = null,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.backup)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    scope.launch {
                                                        val success =
                                                            withContext(Dispatchers.IO) {
                                                                UserDictManager.backupUserDict(dictName)
                                                            }
                                                        if (success) {
                                                            showSnackBar(
                                                                resources.getString(
                                                                    R.string.backed_up_x_to_sync_dir,
                                                                    dictName,
                                                                ),
                                                            )
                                                        }
                                                    }
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.import_)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    val access = storageAccess ?: return@DropdownMenuItem
                                                    scope.launch {
                                                        val picked =
                                                            access.pickFile(
                                                                mimeTypes = arrayOf("text/plain"),
                                                            ) ?: return@launch
                                                        importFromDoc(
                                                            picked,
                                                            dictName = dictName,
                                                            merge = false,
                                                        )
                                                    }
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.export)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    val access = storageAccess ?: return@DropdownMenuItem
                                                    scope.launch {
                                                        try {
                                                            val doc =
                                                                access.createFile(
                                                                    filename = "$dictName.txt",
                                                                    mimeType = "text/plain",
                                                                ) ?: return@launch
                                                            val count =
                                                                withContext(Dispatchers.IO) {
                                                                    StorageAccess.writeFile(doc.uri) { outs ->
                                                                        outs.buffered().use { stream ->
                                                                            UserDictManager.exportUserDict(
                                                                                stream,
                                                                                dictName,
                                                                                doc.name,
                                                                            )
                                                                        }
                                                                    }
                                                                }.getOrThrow()
                                                            showSnackBar(
                                                                resources.getQuantityString(
                                                                    R.plurals.exported_n_entries,
                                                                    count,
                                                                    count,
                                                                ),
                                                            )
                                                        } catch (e: Throwable) {
                                                            context.toast(e)
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            ) {
                                Text(dictName)
                            }
                            if (index != entries.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                val access = storageAccess ?: return@FloatingActionButton
                scope.launch {
                    val picked =
                        access.pickFile(mimeTypes = arrayOf("text/plain"))
                            ?: return@launch
                    importFromDoc(picked, dictName = "", merge = true)
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_sym_add_24),
                contentDescription = stringResource(R.string.import_),
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }

    errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            title = { Text(stringResource(R.string.import_error)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { errorMessage = null }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}
