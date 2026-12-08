package cd.ctm.client.ui

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import cd.ctm.client.ClientAppContainer
import cd.ctm.client.R
import cd.ctm.client.ui.navigation.ClientRoute
import cd.ctm.client.ui.screens.CatalogueSimulatorScreen
import cd.ctm.client.ui.screens.DeviceLockScreen
import cd.ctm.client.ui.screens.HomeCreditScreen
import cd.ctm.client.ui.screens.LoginOtpScreen
import cd.ctm.client.ui.screens.MobileMoneyPayScreen
import cd.ctm.client.ui.screens.RemindersHelpScreen
import cd.ctm.client.ui.screens.ScheduleHistoryScreen
import com.ctm.credit.client.contract.ContractViewModel

private data class ClientNavItem(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val route: ClientRoute,
)

@Composable
fun CtmClientNavApp(container: ClientAppContainer) {
    val context = LocalContext.current
    val activity = context as? Activity
    val navController = rememberNavController()
    var sessionVersion by rememberSaveable { mutableIntStateOf(0) }

    val loginVm = container.loginViewModel()
    val contractVm = container.contractViewModel()
    val payVm = container.payViewModel()
    val catalogueVm = container.catalogueViewModel()
    val supportVm = container.supportViewModel()

    val contractState by contractVm.state.collectAsState()
    val activeDetail = (contractState as? ContractViewModel.State.Detail)?.detail
    var offlineLockedSnap by remember {
        mutableStateOf(runCatching { container.offlineLockStore.loadLockedSnapshot() }.getOrNull())
    }
    var directBootDetail by remember {
        mutableStateOf(runCatching { container.protectedStateStore.load().toContractDetailFallback() }.getOrNull())
    }

    val startDestination: ClientRoute = remember {
        if (container.tokens.isLoggedIn()) ClientRoute.HomeCredit else ClientRoute.Login
    }

    LaunchedEffect(sessionVersion) {
        if (container.tokens.isLoggedIn()) {
            contractVm.load()
            catalogueVm.load()
            supportVm.load()
        } else {
            // Vérifie auprès du serveur via Widevine ID / IMEI si ce téléphone était verrouillé
            // (ex. après un wipe recovery + réinstallation manuelle de l'APK).
            val hwLookup = runCatching { container.checkHardwareLockStatus() }.getOrNull()
            if (hwLookup?.matched == true) {
                offlineLockedSnap = runCatching { container.offlineLockStore.loadLockedSnapshot() }.getOrNull()
                directBootDetail = runCatching { container.protectedStateStore.load().toContractDetailFallback() }.getOrNull()
            }
        }
    }

    LaunchedEffect(activeDetail, offlineLockedSnap, directBootDetail) {
        if (activeDetail != null) {
            container.reminderPrefs.updateFromContract(activeDetail)
            runCatching { container.offlineLockStore.syncFromServer(activeDetail) }
            offlineLockedSnap = runCatching { container.offlineLockStore.loadLockedSnapshot() }.getOrNull()
            container.deviceOwnerManager.syncWithContractState(activity, activeDetail)
            directBootDetail = runCatching { container.protectedStateStore.load().toContractDetailFallback() }.getOrNull()
            runCatching { container.submitDeviceComplianceReport() }
        } else if (offlineLockedSnap == null && directBootDetail == null) {
            container.deviceOwnerManager.ensureNotInLockTask(activity)
        }
    }

    val doLogout: () -> Unit = {
        if (container.logout()) {
            offlineLockedSnap = runCatching { container.offlineLockStore.loadLockedSnapshot() }.getOrNull()
            directBootDetail = runCatching { container.protectedStateStore.load().toContractDetailFallback() }.getOrNull()
            sessionVersion++
            navController.navigate(ClientRoute.Login) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    if (activeDetail != null && activeDetail.status.deviceState == "locked") {
        DeviceLockScreen(
            container = container,
            detail = activeDetail,
            contractVm = contractVm,
            payVm = payVm,
            supportVm = supportVm,
            isOfflineCached = false,
            onTemporaryPinUnlock = {
                offlineLockedSnap = runCatching { container.offlineLockStore.loadLockedSnapshot() }.getOrNull()
                contractVm.refresh(silent = true)
            },
            onLogout = doLogout,
        )
        return
    }

    val fallbackLockedDetail = offlineLockedSnap?.toContractDetail() ?: directBootDetail
    if (activeDetail == null && fallbackLockedDetail != null) {
        val cachedDetail = remember(fallbackLockedDetail) { fallbackLockedDetail }
        LaunchedEffect(cachedDetail.contract.id) {
            container.deviceOwnerManager.syncWithContractState(activity, cachedDetail)
        }
        DeviceLockScreen(
            container = container,
            detail = cachedDetail,
            contractVm = contractVm,
            payVm = payVm,
            supportVm = supportVm,
            isOfflineCached = true,
            onTemporaryPinUnlock = {
                offlineLockedSnap = runCatching { container.offlineLockStore.loadLockedSnapshot() }.getOrNull()
                directBootDetail = null
            },
            onLogout = doLogout,
        )
        return
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val isLoginScreen = currentDest?.hasRoute<ClientRoute.Login>() == true

    val navItems = remember {
        listOf(
            ClientNavItem(R.string.nav_credit, Icons.Filled.Home, Icons.Outlined.Home, ClientRoute.HomeCredit),
            ClientNavItem(R.string.nav_pay, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, ClientRoute.MobileMoneyPay),
            ClientNavItem(R.string.nav_schedule, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, ClientRoute.ScheduleHistory),
            ClientNavItem(R.string.nav_catalogue, Icons.Filled.PhoneAndroid, Icons.Outlined.PhoneAndroid, ClientRoute.CatalogueSimulator),
            ClientNavItem(R.string.nav_help, Icons.AutoMirrored.Filled.HelpOutline, Icons.AutoMirrored.Outlined.HelpOutline, ClientRoute.RemindersHelp),
        )
    }

    val showChrome = !isLoginScreen && currentDest != null

    val navigateTab: (ClientRoute) -> Unit = { target ->
        navController.navigate(target) {
            popUpTo(ClientRoute.HomeCredit) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showChrome && !isWide) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        navItems.forEach { item ->
                            val selected = isRouteActive(currentDest, item.route)
                            val label = stringResource(item.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTab(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = {
                                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                if (showChrome && isWide) {
                    NavigationRail(
                        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                    ) {
                        navItems.forEach { item ->
                            val selected = isRouteActive(currentDest, item.route)
                            val label = stringResource(item.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTab(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label, maxLines = 1) },
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                    ) {
                        composable<ClientRoute.Login> {
                            LoginOtpScreen(
                                vm = loginVm,
                                onLoggedIn = {
                                    sessionVersion++
                                    navController.navigate(ClientRoute.HomeCredit) {
                                        popUpTo(ClientRoute.Login) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                },
                            )
                        }

                        composable<ClientRoute.HomeCredit> {
                            HomeCreditScreen(
                                vm = contractVm,
                                onPayNow = { navigateTab(ClientRoute.MobileMoneyPay) },
                                onSeeSchedule = { navigateTab(ClientRoute.ScheduleHistory) },
                                onOpenSimulator = { navigateTab(ClientRoute.CatalogueSimulator) },
                            )
                        }

                        composable<ClientRoute.MobileMoneyPay> {
                            MobileMoneyPayScreen(
                                contractVm = contractVm,
                                payVm = payVm,
                            )
                        }

                        composable<ClientRoute.ScheduleHistory> {
                            ScheduleHistoryScreen(vm = contractVm)
                        }

                        composable<ClientRoute.CatalogueSimulator> {
                            CatalogueSimulatorScreen(vm = catalogueVm)
                        }

                        composable<ClientRoute.RemindersHelp> {
                            RemindersHelpScreen(
                                container = container,
                                supportVm = supportVm,
                                lockProvider = activeDetail?.status?.lockProvider,
                                onLogout = doLogout,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isRouteActive(dest: androidx.navigation.NavDestination?, route: ClientRoute): Boolean {
    if (dest == null) return false
    return when (route) {
        ClientRoute.HomeCredit -> dest.hasRoute<ClientRoute.HomeCredit>()
        ClientRoute.MobileMoneyPay -> dest.hasRoute<ClientRoute.MobileMoneyPay>()
        ClientRoute.ScheduleHistory -> dest.hasRoute<ClientRoute.ScheduleHistory>()
        ClientRoute.CatalogueSimulator -> dest.hasRoute<ClientRoute.CatalogueSimulator>()
        ClientRoute.RemindersHelp -> dest.hasRoute<ClientRoute.RemindersHelp>()
        ClientRoute.Login -> dest.hasRoute<ClientRoute.Login>()
    }
}
