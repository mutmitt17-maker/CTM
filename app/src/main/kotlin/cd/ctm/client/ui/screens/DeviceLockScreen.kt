package cd.ctm.client.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Emergency
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cd.ctm.client.ClientAppContainer
import cd.ctm.client.R
import cd.ctm.client.mdm.OfflinePinResult
import cd.ctm.client.ui.components.AlertKind
import cd.ctm.client.ui.components.AllowedAppsDialog
import cd.ctm.client.ui.components.CtmAlertBanner
import cd.ctm.client.ui.components.CtmBadge
import cd.ctm.client.ui.components.CtmConfirmDialog
import cd.ctm.client.ui.components.LockTermsAndHelpDialog
import cd.ctm.client.ui.components.MdmDiagnosticsDialog
import cd.ctm.client.ui.components.OfflinePinUnlockDialog
import cd.ctm.client.ui.components.OtherPaymentMethodsDialog
import cd.ctm.client.ui.components.fmtDay
import cd.ctm.client.ui.components.usd
import cd.ctm.client.ui.components.BadgeTone
import cd.ctm.client.ui.theme.CtmThemeExt
import cd.ctm.client.ui.theme.JetBrainsMono
import com.ctm.credit.client.InstallmentStatus
import com.ctm.credit.client.contract.ContractDetail
import com.ctm.credit.client.contract.ContractViewModel
import com.ctm.credit.client.maskImei
import com.ctm.credit.client.pay.PayInstructionsViewModel
import com.ctm.credit.client.support.SupportViewModel

@Composable
fun DeviceLockScreen(
    container: ClientAppContainer,
    detail: ContractDetail,
    contractVm: ContractViewModel,
    payVm: PayInstructionsViewModel,
    supportVm: SupportViewModel,
    isOfflineCached: Boolean = false,
    onTemporaryPinUnlock: () -> Unit = {},
    onLogout: () -> Unit,
) {
    val payState by payVm.state.collectAsState()
    val supportState by supportVm.state.collectAsState()
    val agencies = (supportState as? SupportViewModel.State.Ready)?.agencies.orEmpty()
    val sem = CtmThemeExt.semantic
    val ownerManager = container.deviceOwnerManager
    val policySnap = remember { ownerManager.inspect() }

    var showInLockPay by rememberSaveable { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showAllowedAppsDialog by remember { mutableStateOf(false) }
    var showOtherPaymentDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var actionNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(detail.contract.id) {
        payVm.prepare(detail)
    }

    // Empêche le contournement de l'écran de verrouillage par le bouton Retour système.
    BackHandler(enabled = true) {
        if (showInLockPay) {
            showInLockPay = false
        }
    }

    if (showInLockPay) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { showInLockPay = false },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("lock_pay_back_button"),
                ) {
                    Text(stringResource(R.string.action_back))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Paiement pour déverrouillage",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                MobileMoneyPayScreen(contractVm = contractVm, payVm = payVm)
            }
        }
        return
    }

    val nextDue = detail.nextInstallment?.dueDate
        ?: detail.schedule.firstOrNull { it.status == InstallmentStatus.OVERDUE }?.dueDate
    val lockReasonFr = mapLockReason(detail.status.lockReason)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = listOf(sem.heroStart, sem.heroEnd)))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("device_lock_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Barre supérieure (identique aux écrans DPC PAYG : Logo + Support + Aide + Menu 3 points)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_foreground),
                        contentDescription = stringResource(R.string.brand_logo_desc),
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(sem.heroText.copy(alpha = 0.14f)),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.brand_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = sem.heroText,
                        )
                        Text(
                            text = detail.contract.terms?.deviceName ?: "Téléphone financé",
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.heroText.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showHelpDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("lock_support_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SupportAgent,
                            contentDescription = "Support CTM",
                            tint = sem.heroText,
                        )
                    }
                    IconButton(
                        onClick = { showHelpDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("lock_help_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.lock_menu_help),
                            tint = sem.heroText,
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("lock_overflow_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Plus d'options",
                                tint = sem.heroText,
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_refresh)) },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    ownerManager.logs.append("REFRESH", "Actualisation manuelle depuis menu verrouillage")
                                    contractVm.refresh(silent = false)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.lock_menu_pin)) },
                                leadingIcon = { Icon(Icons.Outlined.LockOpen, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    showPinDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.lock_menu_logs)) },
                                leadingIcon = { Icon(Icons.Outlined.Terminal, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    showLogsDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.lock_menu_terms)) },
                                leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    showTermsDialog = true
                                },
                            )
                            if (!policySnap.isDeviceOwner) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.logout_button)) },
                                    onClick = {
                                        menuExpanded = false
                                        showLogoutConfirm = true
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Dates & montant dû (disposition en 2 colonnes comme dans la vidéo)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.lock_date_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = sem.heroText.copy(alpha = 0.78f),
                    )
                    Text(
                        text = if (detail.status.overdueDays > 0) {
                            "Retard ${detail.status.overdueDays} j"
                        } else {
                            "Verrouillé"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = sem.heroText,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.lock_due_date_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = sem.heroText.copy(alpha = 0.78f),
                    )
                    Text(
                        text = fmtDay(nextDue),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono),
                        color = sem.heroText,
                    )
                }
            }

            // Solde restant & motif
            Surface(
                color = sem.badBg.copy(alpha = 0.96f),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, sem.badBd),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = sem.badFg)
                        Text(
                            text = lockReasonFr,
                            style = MaterialTheme.typography.titleSmall,
                            color = sem.badFg,
                        )
                    }
                    Text(
                        text = stringResource(R.string.lock_warning_banner, detail.contract.contractNumber),
                        style = MaterialTheme.typography.bodyMedium,
                        color = sem.badFg,
                    )
                    Text(
                        text = "Solde restant : ${usd(detail.status.totalOutstanding)}" +
                            if (detail.status.penaltyOutstanding.signum() > 0) {
                                " (dont pénalités ${usd(detail.status.penaltyOutstanding)})"
                            } else "",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                        color = sem.badFg,
                    )
                }
            }

            if (isOfflineCached) {
                CtmAlertBanner(
                    AlertKind.WARN,
                    "Mode hors ligne : verrouillage maintenu depuis le dernier contrôle serveur. Activez les données mobiles ou le Wi-Fi puis touchez Actualiser.",
                )
            }

            if (actionNotice != null) {
                CtmAlertBanner(AlertKind.INFO, actionNotice!!)
            }

            // Boutons de paiement principaux (Payer par Mobile Money + Autre méthode de paiement)
            Button(
                onClick = { showInLockPay = true },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("lock_pay_primary_button"),
            ) {
                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.lock_pay_primary),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            OutlinedButton(
                onClick = { showOtherPaymentDialog = true },
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, sem.heroText.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = sem.heroText),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("lock_pay_other_button"),
            ) {
                Text(
                    text = stringResource(R.string.lock_pay_other),
                    style = MaterialTheme.typography.titleSmall,
                )
            }

            // Grille « Autres fonctions autorisées » (6 boutons comme sur le téléphone de la vidéo)
            Text(
                text = stringResource(R.string.lock_other_functions),
                style = MaterialTheme.typography.titleSmall,
                color = sem.heroText.copy(alpha = 0.85f),
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LockFunctionTile(
                        icon = Icons.Outlined.CellTower,
                        label = stringResource(R.string.lock_fn_mobile_data),
                        textColor = sem.heroText,
                        testTag = "lock_fn_mobile_data",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!ownerManager.openMobileDataSettings()) {
                                actionNotice = "Paramètres données mobiles indisponibles sur cet appareil."
                            }
                        },
                    )
                    LockFunctionTile(
                        icon = Icons.Outlined.Emergency,
                        label = stringResource(R.string.lock_fn_emergency),
                        textColor = sem.heroText,
                        testTag = "lock_fn_emergency",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!ownerManager.openEmergencyDialer()) {
                                actionNotice = "Composeur d'urgence indisponible sur cet appareil."
                            }
                        },
                    )
                    LockFunctionTile(
                        icon = Icons.Outlined.Apps,
                        label = stringResource(R.string.lock_fn_apps),
                        textColor = sem.heroText,
                        testTag = "lock_fn_apps",
                        modifier = Modifier.weight(1f),
                        onClick = { showAllowedAppsDialog = true },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LockFunctionTile(
                        icon = Icons.Outlined.Refresh,
                        label = stringResource(R.string.lock_fn_refresh),
                        textColor = sem.heroText,
                        testTag = "lock_fn_refresh",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            ownerManager.logs.append("REFRESH", "Vérification du statut de déverrouillage")
                            actionNotice = "Vérification auprès du serveur CTM en cours…"
                            contractVm.refresh(silent = false)
                        },
                    )
                    LockFunctionTile(
                        icon = Icons.Outlined.Wifi,
                        label = stringResource(R.string.lock_fn_wifi),
                        textColor = sem.heroText,
                        testTag = "lock_fn_wifi",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!ownerManager.openWifiSettings()) {
                                actionNotice = "Paramètres Wi-Fi indisponibles sur cet appareil."
                            }
                        },
                    )
                    LockFunctionTile(
                        icon = Icons.Outlined.Settings,
                        label = stringResource(R.string.lock_fn_settings),
                        textColor = sem.heroText,
                        testTag = "lock_fn_settings",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!ownerManager.openDeviceSettings()) {
                                actionNotice = "Paramètres système indisponibles."
                            }
                        },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // Pied de page : Référence / DeviceTag + statut DPC réel
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Code : ${detail.contract.contractNumber} · IMEI ${maskImei(detail.contract.terms?.imei)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                    color = sem.heroText,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.lock_footer_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = sem.heroText.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )
                CtmBadge(
                    label = if (policySnap.isDeviceOwner) {
                        "Device Owner actif · Réinitialisation bloquée"
                    } else {
                        "Mode verrouillage applicatif CTM"
                    },
                    tone = if (policySnap.isDeviceOwner) BadgeTone.INFO else BadgeTone.NEUTRAL,
                )
            }
        }
    }

    if (showPinDialog) {
        OfflinePinUnlockDialog(
            pinVerifier = container.offlinePinVerifier,
            onValidPin = { untilEpoch ->
                showPinDialog = false
                container.offlineLockStore.grantTemporaryUnlock(untilEpoch)
                ownerManager.logs.append("PIN_UNLOCK", "Déverrouillage temporaire hors ligne accordé par code PIN valide")
                onTemporaryPinUnlock()
            },
            onSubmitAttempt = { entered, result ->
                ownerManager.logs.append(
                    "PIN_UNLOCK",
                    "Tentative PIN hors ligne (longueur=${entered.length}, résultat=${result::class.simpleName})",
                )
            },
            onDismiss = { showPinDialog = false },
        )
    }

    if (showLogsDialog) {
        MdmDiagnosticsDialog(
            ownerManager = ownerManager,
            lockProvider = detail.status.lockProvider,
            onDismiss = { showLogsDialog = false },
        )
    }

    if (showAllowedAppsDialog) {
        val allowedApps = remember { ownerManager.resolveAllowedApps() }
        AllowedAppsDialog(
            apps = allowedApps,
            onLaunch = { app ->
                showAllowedAppsDialog = false
                if (!ownerManager.launchPackage(app.packageName)) {
                    actionNotice = "Impossible d'ouvrir ${app.label}."
                }
            },
            onDismiss = { showAllowedAppsDialog = false },
        )
    }

    if (showOtherPaymentDialog) {
        OtherPaymentMethodsDialog(
            detail = detail,
            payState = payState,
            agencies = agencies,
            onDismiss = { showOtherPaymentDialog = false },
        )
    }

    if (showHelpDialog || showTermsDialog) {
        LockTermsAndHelpDialog(
            detail = detail,
            isHelpMode = showHelpDialog,
            agencies = agencies,
            onDismiss = {
                showHelpDialog = false
                showTermsDialog = false
            },
        )
    }

    if (showLogoutConfirm) {
        CtmConfirmDialog(
            title = stringResource(R.string.logout_confirm_title),
            message = stringResource(R.string.logout_confirm_msg),
            confirmText = stringResource(R.string.logout_button),
            danger = true,
            onDismiss = { showLogoutConfirm = false },
            onConfirm = {
                showLogoutConfirm = false
                onLogout()
            },
        )
    }
}

@Composable
private fun LockFunctionTile(
    icon: ImageVector,
    label: String,
    textColor: androidx.compose.ui.graphics.Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = textColor.copy(alpha = 0.10f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, textColor.copy(alpha = 0.18f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = textColor,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private fun mapLockReason(raw: String?): String = when {
    raw.isNullOrBlank() -> "Téléphone verrouillé pour retard de paiement"
    raw == "payment_overdue" -> "Verrouillage automatique pour échéance en retard"
    raw == "manual_lock" -> "Verrouillage manuel activé par le service recouvrement CTM"
    raw == "sim_rejected" -> "Carte SIM non autorisée : contactez votre agence CTM"
    raw == "sim_unverified" -> "Nouvelle carte SIM non vérifiée dans le délai autorisé"
    raw.startsWith("security_hold") -> "Blocage de sécurité appareil ($raw)"
    else -> "Appareil verrouillé ($raw)"
}
