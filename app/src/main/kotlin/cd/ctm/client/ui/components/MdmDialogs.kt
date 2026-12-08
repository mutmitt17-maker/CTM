package cd.ctm.client.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cd.ctm.client.R
import cd.ctm.client.mdm.AllowedAppShortcut
import cd.ctm.client.mdm.CtmDeviceOwnerManager
import cd.ctm.client.mdm.DeviceMdmLogEntry
import cd.ctm.client.mdm.OfflinePinResult
import cd.ctm.client.mdm.OfflinePinVerifier
import cd.ctm.client.ui.theme.JetBrainsMono
import com.ctm.credit.client.AgencyInfo
import com.ctm.credit.client.contract.ContractDetail
import com.ctm.credit.client.pay.PayInstructionsViewModel

@Composable
fun OfflinePinUnlockDialog(
    pinVerifier: OfflinePinVerifier,
    onValidPin: (unlockUntilEpochSec: Long) -> Unit,
    onSubmitAttempt: (String, OfflinePinResult) -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    val unavailableMsg = stringResource(R.string.lock_pin_unavailable)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lock_pin_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.lock_pin_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
                CtmField(
                    label = "Code PIN temporaire (8 chiffres)",
                    value = pin,
                    onChange = { input ->
                        pin = input.filter { it.isDigit() }.take(12)
                        feedback = null
                    },
                    placeholder = "Ex. 48291053",
                    keyboard = KeyboardType.NumberPassword,
                    testTag = "lock_pin_input",
                )
                if (feedback != null) {
                    CtmAlertBanner(AlertKind.WARN, feedback!!)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = pinVerifier.verify(pin)
                    onSubmitAttempt(pin, result)
                    when (result) {
                        is OfflinePinResult.Valid -> onValidPin(result.unlockUntilEpochSec)
                        OfflinePinResult.Invalid -> feedback = "Code PIN incorrect ou expiré."
                        OfflinePinResult.NoSecretProvisioned -> feedback = unavailableMsg
                    }
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("lock_pin_submit"),
            ) {
                Icon(Icons.Outlined.LockOpen, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Valider")
            }
        },
    )
}

@Composable
fun MdmDiagnosticsDialog(
    ownerManager: CtmDeviceOwnerManager,
    lockProvider: String?,
    onDismiss: () -> Unit,
) {
    val snap = remember { ownerManager.inspect() }
    val logs: List<DeviceMdmLogEntry> = remember { ownerManager.logs.list() }
    val checksum = remember { ownerManager.computeSigningChecksumBase64() ?: "Indisponible" }
    val component = remember { ownerManager.adminComponentFlattened() }
    val qrJson = remember { ownerManager.buildAndroidEnterpriseQrJson() }
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mdm_diag_card_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (copiedNotice != null) {
                    CtmAlertBanner(AlertKind.OK, copiedNotice!!)
                }
                val currentContext = androidx.compose.ui.platform.LocalContext.current
                val hwIdentity = remember(currentContext) { cd.ctm.client.mdm.DeviceHardwareIdentity.capture(currentContext) }
                CtmKeyValueRow("Modèle appareil", snap.deviceModel)
                CtmKeyValueRow("Système", snap.androidVersion)
                CtmKeyValueRow("Fournisseur serveur", lockProvider ?: "android_enterprise", mono = true)
                CtmKeyValueRow("Device Owner (DPC)", if (snap.isDeviceOwner) "Actif" else "Non provisionné")
                CtmKeyValueRow("Admin appareil", if (snap.isAdminActive) "Actif" else "Inactif")
                CtmKeyValueRow("Mode Kiosk autorisé", if (snap.isLockTaskPermitted) "Oui" else "Non")
                CtmKeyValueRow("Réinitialisation usine", if (snap.factoryResetBlocked) "Bloquée" else "Non bloquée")
                CtmKeyValueRow("Désinstallation CTM", if (snap.uninstallBlocked) "Bloquée" else "Non bloquée")
                CtmKeyValueRow("Forcer arrêt / Effacer données", if (snap.userControlBlocked) "Bloqué" else "Non bloqué")
                CtmKeyValueRow("Ajout utilisateur / OTG / MTP", if (snap.addUserBlocked && snap.physicalMediaBlocked && snap.usbTransferBlocked) "Bloqués" else "Partiels")
                CtmKeyValueRow(
                    "Google FRP Administrateur",
                    if (snap.frpEnabled && snap.frpAccountsCount > 0) {
                        "Actif (${snap.frpAccountsCount} compte(s))"
                    } else {
                        "Non configuré"
                    },
                )
                CtmKeyValueRow("IMEI matériel (DPC)", hwIdentity.imei?.let { com.ctm.credit.client.maskImei(it) } ?: "Indisponible (hors DPC)")
                CtmKeyValueRow(
                    "ID Widevine persistant",
                    hwIdentity.widevineIdHash?.let { "${it.take(12)}…" } ?: "Indisponible",
                    mono = true,
                )
                CtmKeyValueRow("Débogage USB (ADB)", if (snap.adbEnabled) "Activé" else "Désactivé")
                CtmKeyValueRow("Options développeur", if (snap.developerOptionsEnabled) "Activées" else "Désactivées")
                CtmKeyValueRow("Détection root", if (snap.rootSuspected) "Suspectée" else "Aucune")

                HorizontalDivider()
                Text("Provisionnement Android Enterprise (QR)", style = MaterialTheme.typography.titleSmall)
                CtmCopyableRow(
                    label = "Admin Component",
                    value = component,
                    testTag = "diag_copy_component",
                    onCopied = { copiedNotice = "Composant DPC copié." },
                )
                CtmCopyableRow(
                    label = "Checksum signature APK (SHA-256)",
                    value = checksum,
                    testTag = "diag_copy_checksum",
                    onCopied = { copiedNotice = "Checksum SHA-256 copié." },
                )
                CtmCopyableRow(
                    label = "Modèle JSON QR Android Enterprise",
                    value = qrJson,
                    testTag = "diag_copy_qr_json",
                    onCopied = { copiedNotice = "Payload QR JSON copié." },
                )

                if (!snap.isDeviceOwner) {
                    CtmAlertBanner(
                        AlertKind.INFO,
                        "Pour bloquer la réinitialisation usine et activer le mode Kiosk matériel sur Tecno/Infinix/Itel, provisionnez cette application en Device Owner lors de la livraison (QR Android Enterprise / Zero-Touch).",
                    )
                }

                HorizontalDivider()
                Text("Journaux récents (${logs.size})", style = MaterialTheme.typography.titleSmall)
                if (logs.isEmpty()) {
                    Text(
                        text = "Aucun événement MDM enregistré pour le moment.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    logs.take(25).forEach { entry ->
                        Column(modifier = Modifier.padding(vertical = 2.dp)) {
                            Text(
                                text = "${entry.timestamp} · [${entry.tag}]",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text("Fermer")
            }
        },
    )
}

@Composable
fun AllowedAppsDialog(
    apps: List<AllowedAppShortcut>,
    onLaunch: (AllowedAppShortcut) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Applications autorisées") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Pendant le verrouillage MDM, seuls ces outils essentiels restent accessibles :",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (apps.isEmpty()) {
                    Text("Aucune application système résolue sur cet appareil.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    apps.forEach { app ->
                        OutlinedButton(
                            onClick = { onLaunch(app) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Outlined.Apps, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, fontWeight = FontWeight.SemiBold)
                                Text(
                                    app.kind,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("Fermer")
            }
        },
    )
}

@Composable
fun OtherPaymentMethodsDialog(
    detail: ContractDetail,
    payState: PayInstructionsViewModel.State,
    agencies: List<AgencyInfo>,
    onDismiss: () -> Unit,
) {
    var copiedMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lock_pay_other)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (copiedMsg != null) {
                    CtmAlertBanner(AlertKind.OK, copiedMsg!!)
                }

                CtmCopyableRow(
                    label = "Référence contrat à indiquer",
                    value = detail.contract.contractNumber,
                    testTag = "lock_other_copy_ref",
                    onCopied = { copiedMsg = "Référence ${detail.contract.contractNumber} copiée." },
                )

                val merchants = (payState as? PayInstructionsViewModel.State.Ready)?.merchants.orEmpty()
                if (merchants.isNotEmpty()) {
                    Text("Comptes marchands Mobile Money actifs", style = MaterialTheme.typography.titleSmall)
                    merchants.forEach { m ->
                        CtmCopyableRow(
                            label = "${providerLabel(m.provider)} · ${m.displayName}",
                            value = m.merchantNumber,
                            testTag = "lock_other_copy_${m.provider}",
                            onCopied = { copiedMsg = "Numéro ${m.merchantNumber} copié." },
                        )
                    }
                } else {
                    CtmAlertBanner(
                        AlertKind.WARN,
                        "Aucun numéro marchand actif configuré sur le serveur pour le moment.",
                    )
                }

                HorizontalDivider()
                Text("Paiement en espèces en agence CTM", style = MaterialTheme.typography.titleSmall)
                if (agencies.isEmpty()) {
                    Text(
                        text = "Présentez votre référence ${detail.contract.contractNumber} au guichet de votre agence CTM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    agencies.forEach { a ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(a.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(a.region.ifBlank { "RDC" }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("Fermer")
            }
        },
    )
}

@Composable
fun LockTermsAndHelpDialog(
    detail: ContractDetail,
    isHelpMode: Boolean,
    agencies: List<AgencyInfo>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isHelpMode) stringResource(R.string.help_mdm_title)
                else stringResource(R.string.lock_menu_terms),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isHelpMode) {
                    Text(stringResource(R.string.help_mdm_body), style = MaterialTheme.typography.bodyMedium)
                    if (agencies.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Agences CTM", style = MaterialTheme.typography.titleSmall)
                        agencies.forEach { a ->
                            CtmKeyValueRow(a.name, a.region.ifBlank { "RDC" })
                        }
                    }
                } else {
                    val t = detail.contract.terms
                    CtmKeyValueRow("Contrat", detail.contract.contractNumber, mono = true)
                    CtmKeyValueRow("Appareil", t?.deviceName ?: "Téléphone CTM")
                    CtmKeyValueRow("Délai de grâce", "${t?.graceDays ?: 0} jour(s)")
                    CtmKeyValueRow("Verrouillage après retard", "${t?.lockAfterDaysOverdue ?: 0} jour(s)")
                    CtmKeyValueRow("Consentement verrouillage", if (t?.remoteLockAccepted == true) "Accepté" else "Enregistré")
                    CtmKeyValueRow("Fournisseur MDM", detail.status.lockProvider ?: "android_enterprise", mono = true)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("Fermer")
            }
        },
    )
}
