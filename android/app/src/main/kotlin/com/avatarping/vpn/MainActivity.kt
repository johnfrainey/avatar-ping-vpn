package com.avatarping.vpn

import android.Manifest
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.avatarping.core.model.AppLanguage
import com.avatarping.core.model.ConnectionState
import com.avatarping.core.model.VpnError
import com.avatarping.ui.screens.AboutScreen
import com.avatarping.ui.screens.AddConfigScreen
import com.avatarping.ui.screens.DashboardScreen
import com.avatarping.ui.screens.LogsScreen
import com.avatarping.ui.screens.QrScannerScreen
import com.avatarping.ui.screens.ServerListScreen
import com.avatarping.ui.screens.SettingsScreen
import com.avatarping.ui.screens.SplashScreen
import com.avatarping.ui.screens.SubscriptionsScreen
import com.avatarping.ui.screens.TrafficStatsScreen
import com.avatarping.ui.theme.AvatarPingTheme
import com.avatarping.vpn.vm.MainViewModel
import dagger.hilt.android.AndroidEntryPoint

private object Routes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val SERVERS = "servers"
    const val SUBSCRIPTIONS = "subscriptions"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val ADD_CONFIG = "add_config"
    const val QR_SCANNER = "qr_scanner"
    const val LOGS = "logs"
    const val ABOUT = "about"
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val vm: MainViewModel = hiltViewModel()
            val settings by vm.settings.collectAsState()
            val status by vm.vpnStatus.collectAsState()
            val appUpdateStatus by vm.appUpdateStatus.collectAsState()
            val servers by vm.servers.collectAsState()
            val subscriptions by vm.subscriptions.collectAsState()
            val logs by vm.logs.collectAsState()
            val trafficHistory by vm.trafficHistory.collectAsState()
            val testingIds by vm.testingServerIds.collectAsState()
            val uriHandler = LocalUriHandler.current
            val openAppUpdate: () -> Unit = {
                appUpdateStatus.downloadUrl?.let { uriHandler.openUri(it) }
            }

            val vpnPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == RESULT_OK) {
                    vm.startVpnService()
                } else {
                    VpnStateMachine.transitionToError(VpnError.PermissionDenied)
                }
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            val selectedServer = servers.firstOrNull { it.id == settings.selectedServerId }
                ?: servers.firstOrNull()
            val isFa = settings.language == AppLanguage.PERSIAN

            AvatarPingTheme(darkTheme = settings.darkTheme, language = settings.language) {
                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route
                val showBottomBar = currentRoute in setOf(
                    Routes.HOME, Routes.SERVERS, Routes.SUBSCRIPTIONS, Routes.STATS, Routes.SETTINGS
                )

                Scaffold(
                    bottomBar = {
                        if (showBottomBar) {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = currentRoute == Routes.HOME,
                                    onClick = { navController.navigate(Routes.HOME) { launchSingleTop = true } },
                                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                                    label = { Text(if (isFa) "خانه" else "Home") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == Routes.SERVERS,
                                    onClick = { navController.navigate(Routes.SERVERS) { launchSingleTop = true } },
                                    icon = { Icon(Icons.Default.List, contentDescription = null) },
                                    label = { Text(if (isFa) "سرورها" else "Servers") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == Routes.SUBSCRIPTIONS,
                                    onClick = { navController.navigate(Routes.SUBSCRIPTIONS) { launchSingleTop = true } },
                                    icon = { Icon(Icons.Default.CloudDownload, contentDescription = null) },
                                    label = { Text(if (isFa) "اشتراک" else "Subs") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == Routes.STATS,
                                    onClick = { navController.navigate(Routes.STATS) { launchSingleTop = true } },
                                    icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                                    label = { Text(if (isFa) "آمار" else "Stats") }
                                )
                                NavigationBarItem(
                                    selected = currentRoute == Routes.SETTINGS,
                                    onClick = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    label = { Text(if (isFa) "تنظیمات" else "Settings") }
                                )
                            }
                        }
                    }
                ) { padding ->
                    NavHost(
                        navController = navController,
                        startDestination = Routes.SPLASH,
                        modifier = Modifier.padding(padding)
                    ) {
                        composable(Routes.SPLASH) {
                            SplashScreen(logoResId = R.drawable.avatarping_logo) {
                                navController.navigate(Routes.HOME) {
                                    popUpTo(Routes.SPLASH) { inclusive = true }
                                }
                            }
                        }
                        composable(Routes.HOME) {
                            DashboardScreen(
                                logoResId = R.drawable.avatarping_logo,
                                status = status,
                                selectedServer = selectedServer,
                                language = settings.language,
                                onToggleConnection = {
                                    if (status.state == ConnectionState.CONNECTED) {
                                        vm.stopVpnService()
                                    } else {
                                        val prepareIntent = VpnService.prepare(this@MainActivity)
                                        if (prepareIntent != null) {
                                            vpnPermissionLauncher.launch(prepareIntent)
                                        } else {
                                            vm.startVpnService()
                                        }
                                    }
                                },
                                onOpenServers = { navController.navigate(Routes.SERVERS) },
                                onOpenLogs = { navController.navigate(Routes.LOGS) },
                                appUpdateAvailable = appUpdateStatus.updateAvailable,
                                latestAppVersion = appUpdateStatus.latestVersion,
                                onOpenAppUpdate = openAppUpdate
                            )
                        }
                        composable(Routes.SERVERS) {
                            ServerListScreen(
                                servers = servers,
                                selectedServerId = selectedServer?.id,
                                testingServerIds = testingIds,
                                language = settings.language,
                                onSelectServer = { srv ->
                                    vm.selectServer(srv)
                                    navController.navigate(Routes.HOME)
                                },
                                onToggleFavorite = vm::toggleFavorite,
                                onRenameServer = vm::renameServer,
                                onDuplicateServer = vm::duplicateServer,
                                onDeleteServer = vm::deleteServer,
                                onPingServer = vm::pingServer,
                                onPingAllAndSelectFastest = vm::pingAllAndSelectFastest,
                                onOpenAddConfig = { navController.navigate(Routes.ADD_CONFIG) },
                                onOpenQrScanner = { navController.navigate(Routes.QR_SCANNER) }
                            )
                        }
                        composable(Routes.ADD_CONFIG) {
                            AddConfigScreen(
                                language = settings.language,
                                onImportRaw = vm::importRawConfig,
                                onOpenQrScanner = { navController.navigate(Routes.QR_SCANNER) },
                                onDone = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.QR_SCANNER) {
                            QrScannerScreen(
                                language = settings.language,
                                onQrDetected = { raw ->
                                    vm.importRawConfig(raw, "QR Import")
                                    navController.popBackStack()
                                },
                                onClose = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.SUBSCRIPTIONS) {
                            SubscriptionsScreen(
                                subscriptions = subscriptions,
                                language = settings.language,
                                onAddSubscription = vm::addSubscription,
                                onRefreshSubscription = vm::refreshSubscription,
                                onRefreshAll = vm::refreshAllSubscriptions,
                                onToggleAutoRefresh = vm::toggleSubscriptionAutoRefresh,
                                onDeleteSubscription = vm::deleteSubscription
                            )
                        }
                        composable(Routes.LOGS) {
                            LogsScreen(
                                logs = logs,
                                language = settings.language,
                                onClearLogs = vm::clearLogs
                            )
                        }
                        composable(Routes.STATS) {
                            TrafficStatsScreen(
                                records = trafficHistory,
                                language = settings.language,
                                onClearHistory = vm::clearTrafficHistory
                            )
                        }
                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                onUpdateSettings = vm::updateSettings,
                                onClearCache = vm::clearCache,
                                onOpenAbout = { navController.navigate(Routes.ABOUT) }
                            )
                        }
                        composable(Routes.ABOUT) {
                            AboutScreen(
                                logoResId = R.drawable.avatarping_logo,
                                coreVersion = vm.coreVersion,
                                appVersion = BuildConfig.VERSION_NAME,
                                language = settings.language,
                                isCheckingForUpdates = appUpdateStatus.isChecking,
                                latestAppVersion = appUpdateStatus.latestVersion,
                                appUpdateAvailable = appUpdateStatus.updateAvailable,
                                updateCheckError = appUpdateStatus.error,
                                onCheckForUpdates = vm::checkForUpdates,
                                onOpenAppUpdate = openAppUpdate
                            )
                        }
                    }
                }
            }
        }
    }
}
