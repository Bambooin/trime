/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ui.main

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.hjq.permissions.XXPermissions
import com.hjq.permissions.permission.PermissionLists
import com.osfans.trime.BuildConfig
import com.osfans.trime.R
import com.osfans.trime.core.data.UserDataManager
import com.osfans.trime.crashreport.CrashReport
import com.osfans.trime.daemon.launchOnReady
import com.osfans.trime.data.prefs.AppPrefs
import com.osfans.trime.data.soundeffect.SoundEffectManager
import com.osfans.trime.ui.screens.AboutScreen
import com.osfans.trime.ui.screens.DeveloperScreen
import com.osfans.trime.ui.screens.LicenseScreen
import com.osfans.trime.ui.screens.SchemaListScreen
import com.osfans.trime.ui.screens.ThemeDiagnosticsScreen
import com.osfans.trime.ui.screens.UserDictionaryScreen
import com.osfans.trime.ui.settings.AdvancedSettingsScreen
import com.osfans.trime.ui.settings.CandidatesSettingsScreen
import com.osfans.trime.ui.settings.ClipboardSettingsScreen
import com.osfans.trime.ui.settings.GeneralSettingsScreen
import com.osfans.trime.ui.settings.KeyboardSettingsScreen
import com.osfans.trime.ui.settings.ProfileSettingsScreen
import com.osfans.trime.ui.settings.ThemeSettingsScreen
import com.osfans.trime.ui.setup.SetupActivity
import com.osfans.trime.ui.theme.TrimeTheme
import com.osfans.trime.util.parcelable
import com.osfans.trime.util.startActivity
import com.osfans.trime.worker.BackgroundSyncWork
import timber.log.Timber

class MainActivity : AppCompatActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val uiMode by AppPrefs.defaultInstance().advanced.uiMode

    private var navController: NavController? = null
    private var pendingRoute: NavigationRoute? = null

    private val testInputOpen = mutableStateOf(false)
    private val showNotificationPermissionDialog = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val uiMode =
            when (uiMode) {
                AppPrefs.Advanced.UiMode.AUTO -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                AppPrefs.Advanced.UiMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                AppPrefs.Advanced.UiMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            }
        AppCompatDelegate.setDefaultNightMode(uiMode)
        super.onCreate(savedInstanceState)
        CrashReport.loadPending(this)?.let { pending ->
            try {
                startActivity(CrashReport.createIntent(this, pending.stackTrace, pending.pid))
                finish()
                return
            } catch (e: Exception) {
                Timber.w(e, "Failed to restore pending crash report")
            }
        }
        if (SetupActivity.shouldShowUp()) {
            startActivity<SetupActivity>()
            finish()
            return
        }
        enableEdgeToEdge()
        setContent {
            TrimeTheme {
                MainAppContent(
                    viewModel = viewModel,
                    testInputOpen = testInputOpen,
                    onNavControllerReady = { controller ->
                        navController = controller
                        pendingRoute?.let { route ->
                            pendingRoute = null
                            navigateToRoute(controller, route)
                        }
                    },
                    onMoveTaskToBack = { moveTaskToBack(false) },
                )
                if (showNotificationPermissionDialog.value) {
                    NotificationPermissionDialog(
                        onDismiss = { showNotificationPermissionDialog.value = false },
                        onConfirm = {
                            showNotificationPermissionDialog.value = false
                            XXPermissions
                                .with(this)
                                .permission(PermissionLists.getPostNotificationsPermission())
                                .request(null)
                        },
                    )
                }
            }
        }
        processIntent(intent)
        checkNotificationPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        processIntent(intent)
    }

    private fun processIntent(intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            Intent.ACTION_MAIN -> if (SetupActivity.shouldShowUp()) {
                startActivity<SetupActivity>()
            }

            Intent.ACTION_RUN -> {
                val route = intent.parcelable<NavigationRoute>(EXTRA_SETTINGS_ROUTE) ?: return
                val controller = navController
                if (controller == null) {
                    pendingRoute = route
                } else {
                    navigateToRoute(controller, route)
                }
            }
        }
    }

    private fun navigateToRoute(
        controller: NavController,
        route: NavigationRoute,
    ) {
        controller.popBackStack(NavigationRoute.Main, false)
        controller.navigate(route)
    }

    override fun onPause() {
        super.onPause()
        if (viewModel.restartBackgroundSyncWork.value == true) {
            viewModel.restartBackgroundSyncWork.value = false
            BackgroundSyncWork.forceStart(this)
        }
    }

    override fun onResume() {
        super.onResume()
        if (UserDataManager.isStorageAvailable()) {
            SoundEffectManager.init()
        }
    }

    override fun onStop() {
        super.onStop()
        testInputOpen.value = false
    }

    private fun checkNotificationPermission() {
        val permission = PermissionLists.getPostNotificationsPermission()
        if (!XXPermissions.isGrantedPermission(this, permission)) {
            showNotificationPermissionDialog.value = true
        }
    }

    companion object {
        const val EXTRA_SETTINGS_ROUTE = "${BuildConfig.APPLICATION_ID}.EXTRA_SETTINGS_ROUTE"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainAppContent(
    viewModel: MainViewModel,
    testInputOpen: androidx.compose.runtime.MutableState<Boolean>,
    onNavControllerReady: (NavController) -> Unit,
    onMoveTaskToBack: () -> Unit,
) {
    val navController = rememberNavController()
    LaunchedEffect(navController) {
        onNavControllerReady(navController)
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val title = navigationTitle(destination)
    val subtitle =
        if (destination?.hasRoute<NavigationRoute.Main>() == true) {
            stringResource(R.string.trime_app_slogan)
        } else {
            ""
        }

    val topOptionsMenu by viewModel.topOptionsMenu.collectAsState()
    val editButtonVisible by viewModel.toolbarEditButtonVisible.collectAsState()
    val editButtonListener by viewModel.toolbarEditButtonOnClickListener.collectAsState()
    val deleteButtonListener by viewModel.toolbarDeleteButtonOnClickListener.collectAsState()
    val backPressedDispatcher =
        LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    LaunchedEffect(destination, title) {
        viewModel.setToolbarTitle(title)
        if (destination?.hasRoute<NavigationRoute.Main>() == true) {
            viewModel.enableTopOptionsMenu()
        } else {
            viewModel.disableTopOptionsMenu()
        }
    }

    var overflowExpanded by remember { mutableStateOf(false) }
    var testInputOption by rememberSaveable { mutableIntStateOf(0) }

    val navigateBack = {
        when {
            testInputOpen.value -> testInputOpen.value = false

            destination?.hasRoute<NavigationRoute.Main>() == true -> onMoveTaskToBack()

            backPressedDispatcher?.hasEnabledCallbacks() == true -> {
                backPressedDispatcher.onBackPressed()
            }

            else -> {
                if (!navController.navigateUp()) onMoveTaskToBack()
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.ime),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = navigateBack) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sym_arrow_back_24),
                                contentDescription = null,
                            )
                        }
                    },
                    actions = {
                        if (topOptionsMenu) {
                            IconButton(
                                onClick = {
                                    viewModel.rime.launchOnReady { it.deploy() }
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_sym_refresh_24),
                                    contentDescription = stringResource(R.string.deploy),
                                )
                            }
                            IconButton(
                                onClick = { testInputOpen.value = true },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_sym_keyboard_24),
                                    contentDescription = stringResource(R.string.test_input),
                                )
                            }
                            Box {
                                IconButton(onClick = { overflowExpanded = true }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_sym_more_vert_24),
                                        contentDescription = null,
                                    )
                                }
                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.developer)) },
                                        onClick = {
                                            overflowExpanded = false
                                            navController.navigate(NavigationRoute.Developer)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.about)) },
                                        onClick = {
                                            overflowExpanded = false
                                            navController.navigate(NavigationRoute.About)
                                        },
                                    )
                                }
                            }
                        } else {
                            if (editButtonVisible) {
                                IconButton(
                                    onClick = { editButtonListener?.invoke() },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_sym_edit_24),
                                        contentDescription = stringResource(R.string.edit),
                                    )
                                }
                            }
                            if (deleteButtonListener != null) {
                                IconButton(
                                    onClick = { deleteButtonListener?.invoke() },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_sym_delete_24),
                                        contentDescription = stringResource(R.string.delete),
                                    )
                                }
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = NavigationRoute.Main,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    composable<NavigationRoute.Main> {
                        MainScreen(
                            onNavigate = { navController.navigate(it) },
                        )
                    }
                    composable<NavigationRoute.SchemaList> {
                        SchemaListScreen(viewModel = viewModel)
                    }
                    composable<NavigationRoute.UserDict> {
                        UserDictionaryScreen()
                    }
                    composable<NavigationRoute.Profile> {
                        ProfileSettingsScreen(viewModel = viewModel)
                    }
                    composable<NavigationRoute.General> {
                        GeneralSettingsScreen()
                    }
                    composable<NavigationRoute.VirtualKeyboard> {
                        KeyboardSettingsScreen()
                    }
                    composable<NavigationRoute.CandidatesWindow> {
                        CandidatesSettingsScreen()
                    }
                    composable<NavigationRoute.Theme> {
                        ThemeSettingsScreen(
                            onOpenDiagnostics = {
                                navController.navigate(NavigationRoute.ThemeDiagnostics)
                            },
                        )
                    }
                    composable<NavigationRoute.ThemeDiagnostics> {
                        ThemeDiagnosticsScreen()
                    }
                    composable<NavigationRoute.Clipboard> {
                        ClipboardSettingsScreen()
                    }
                    composable<NavigationRoute.Advanced> {
                        AdvancedSettingsScreen()
                    }
                    composable<NavigationRoute.Developer> {
                        DeveloperScreen()
                    }
                    composable<NavigationRoute.About> {
                        AboutScreen(
                            onOpenLicense = {
                                navController.navigate(NavigationRoute.License)
                            },
                        )
                    }
                    composable<NavigationRoute.License> {
                        LicenseScreen()
                    }
                }

                if (testInputOpen.value) {
                    TestInputPanel(
                        selectedOption = testInputOption,
                        onSelectOption = { testInputOption = it },
                        onDismiss = { testInputOpen.value = false },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationPermissionDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.notification_permission_title)) },
        text = { Text(stringResource(R.string.notification_permission_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.grant_permission))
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
private fun navigationTitle(destination: NavDestination?): String =
    when {
        destination?.hasRoute<NavigationRoute.Main>() == true ->
            stringResource(R.string.trime_app_name)

        destination?.hasRoute<NavigationRoute.SchemaList>() == true ->
            stringResource(R.string.schemata)

        destination?.hasRoute<NavigationRoute.UserDict>() == true ->
            stringResource(R.string.user_dictionary)

        destination?.hasRoute<NavigationRoute.Profile>() == true ->
            stringResource(R.string.profile)

        destination?.hasRoute<NavigationRoute.General>() == true ->
            stringResource(R.string.general)

        destination?.hasRoute<NavigationRoute.VirtualKeyboard>() == true ->
            stringResource(R.string.virtual_keyboard)

        destination?.hasRoute<NavigationRoute.CandidatesWindow>() == true ->
            stringResource(R.string.candidates_window)

        destination?.hasRoute<NavigationRoute.Theme>() == true ->
            stringResource(R.string.theme)

        destination?.hasRoute<NavigationRoute.ThemeDiagnostics>() == true ->
            stringResource(R.string.theme_diagnostics)

        destination?.hasRoute<NavigationRoute.Clipboard>() == true ->
            stringResource(R.string.clipboard)

        destination?.hasRoute<NavigationRoute.Advanced>() == true ->
            stringResource(R.string.advanced)

        destination?.hasRoute<NavigationRoute.Developer>() == true ->
            stringResource(R.string.developer)

        destination?.hasRoute<NavigationRoute.About>() == true ->
            stringResource(R.string.about)

        destination?.hasRoute<NavigationRoute.License>() == true ->
            stringResource(R.string.license)

        else -> ""
    }
