package cd.ctm.client.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cd.ctm.client.ClientAppContainer
import cd.ctm.client.R
import cd.ctm.client.notifications.InstallmentReminderWorker
import cd.ctm.client.ui.components.AlertKind
import cd.ctm.client.ui.components.CtmAlertBanner
import cd.ctm.client.ui.components.CtmCard
import cd.ctm.client.ui.components.CtmConfirmDialog
import cd.ctm.client.ui.components.CtmKeyValueRow
import cd.ctm.client.ui.components.CtmLoadingView
import cd.ctm.client.ui.components.CtmScreenContainer
import cd.ctm.client.ui.components.CtmToggleChip
import cd.ctm.client.ui.components.MdmDiagnosticsDialog
import com.ctm.credit.client.support.SupportViewModel

@Composable
fun RemindersHelpScreen(
    container: ClientAppContainer,
    supportVm: SupportViewModel,
    lockProvider: String? = null,
    onLogout: () -> Unit,
) {
    val context = LocalContext.current
    val supportState by supportVm.state.collectAsState()
    var snapshot by remember { mutableStateOf(container.reminderPrefs.load()) }
    var remindersEnabled by remember { mutableStateOf(snapshot.enabled) }
    var leadDays by remember { mutableIntStateOf(snapshot.leadDays) }
    var hasNotifPerm by remember { mutableStateOf(InstallmentReminderWorker.canPostNotifications(context)) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showMdmDiag by remember { mutableStateOf(false) }
    val dpcSnapshot = remember { container.deviceOwnerManager.inspect() }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPerm = granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        if (granted) {
            val ok = InstallmentReminderWorker.showTestReminder(
                context,
                snapshot.contractNumber,
                snapshot.nextAmountRemaining,
                snapshot.nextDueDate,
            )
            if (ok) testMessage = context.getString(R.string.reminders_test_sent)
        }
    }

    CtmScreenContainer(
        title = stringResource(R.string.help_title),
        subtitle = stringResource(R.string.help_subtitle),
    ) {
        // Rappels locaux d'échéance (WorkManager)
        CtmCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.reminders_card_title), style = MaterialTheme.typography.titleMedium)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.reminders_toggle_label), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.reminders_toggle_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = remindersEnabled,
                    onCheckedChange = { checked ->
                        remindersEnabled = checked
                        container.setRemindersEnabled(checked)
                        snapshot = container.reminderPrefs.load()
                    },
                    modifier = Modifier.testTag("reminders_switch"),
                )
            }

            Text(stringResource(R.string.reminders_lead_label), style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(0 to "Jour J", 1 to "1 j avant", 2 to "2 j avant", 3 to "3 j avant").forEach { (days, label) ->
                    CtmToggleChip(
                        selected = leadDays == days,
                        label = label,
                        onClick = {
                            leadDays = days
                            container.reminderPrefs.setLeadDays(days)
                            snapshot = container.reminderPrefs.load()
                        },
                    )
                }
            }

            if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                CtmAlertBanner(AlertKind.WARN, stringResource(R.string.reminders_permission_needed))
                Button(
                    onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("reminders_permission_button"),
                ) {
                    Text(stringResource(R.string.reminders_grant_permission))
                }
            } else {
                OutlinedButton(
                    onClick = {
                        snapshot = container.reminderPrefs.load()
                        val sent = InstallmentReminderWorker.showTestReminder(
                            context,
                            snapshot.contractNumber,
                            snapshot.nextAmountRemaining,
                            snapshot.nextDueDate,
                        )
                        if (sent) testMessage = context.getString(R.string.reminders_test_sent)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("reminders_test_button"),
                ) {
                    Text(stringResource(R.string.reminders_test_button))
                }
            }

            if (testMessage != null) {
                CtmAlertBanner(AlertKind.OK, testMessage!!)
            }
        }

        // Agences CTM réelles (table agency)
        CtmCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.agencies_card_title), style = MaterialTheme.typography.titleMedium)
            }
            when (val s = supportState) {
                is SupportViewModel.State.Loading -> CtmLoadingView()
                is SupportViewModel.State.Error -> {
                    CtmAlertBanner(AlertKind.WARN, s.message)
                    OutlinedButton(
                        onClick = { supportVm.load() },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                    ) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
                is SupportViewModel.State.Ready -> {
                    if (s.agencies.isEmpty()) {
                        Text(
                            text = stringResource(R.string.agencies_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        s.agencies.forEach { agency ->
                            CtmKeyValueRow(agency.name, agency.region.ifBlank { "RDC" })
                        }
                    }
                }
            }
        }

        // Sécurité appareil & Device Owner (DPC)
        CtmCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.mdm_diag_card_title), style = MaterialTheme.typography.titleMedium)
            }
            CtmKeyValueRow("Modèle", dpcSnapshot.deviceModel)
            CtmKeyValueRow("Statut Device Owner", if (dpcSnapshot.isDeviceOwner) "Actif (DPC)" else "Non provisionné")
            CtmKeyValueRow("Réinitialisation usine", if (dpcSnapshot.factoryResetBlocked) "Bloquée" else "Non bloquée")
            CtmKeyValueRow("Désinstallation CTM", if (dpcSnapshot.uninstallBlocked) "Bloquée" else "Non bloquée")
            OutlinedButton(
                onClick = { showMdmDiag = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("help_mdm_diag_button"),
            ) {
                Text(stringResource(R.string.mdm_diag_button))
            }
        }

        // Informations verrouillage MDM
        CtmCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.help_mdm_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = stringResource(R.string.help_mdm_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Déconnexion (complètement bloquée si l'appareil est géré en Device Owner CTM)
        if (!dpcSnapshot.isDeviceOwner) {
            Button(
                onClick = { showLogoutDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("help_logout_button"),
            ) {
                Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.logout_button))
            }
        } else {
            CtmAlertBanner(
                AlertKind.INFO,
                "Déconnexion désactivée : ce téléphone est protégé en mode Device Owner CTM jusqu'au solde complet du crédit.",
            )
        }
    }

    if (showMdmDiag) {
        MdmDiagnosticsDialog(
            ownerManager = container.deviceOwnerManager,
            lockProvider = lockProvider,
            onDismiss = { showMdmDiag = false },
        )
    }

    if (showLogoutDialog) {
        CtmConfirmDialog(
            title = stringResource(R.string.logout_confirm_title),
            message = stringResource(R.string.logout_confirm_msg),
            confirmText = stringResource(R.string.logout_button),
            danger = true,
            onDismiss = { showLogoutDialog = false },
            onConfirm = {
                showLogoutDialog = false
                onLogout()
            },
        )
    }
}
