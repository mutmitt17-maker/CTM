package cd.ctm.client.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cd.ctm.client.R
import cd.ctm.client.ui.components.AlertKind
import cd.ctm.client.ui.components.CtmAlertBanner
import cd.ctm.client.ui.components.CtmBadge
import cd.ctm.client.ui.components.CtmCard
import cd.ctm.client.ui.components.CtmEmptyState
import cd.ctm.client.ui.components.CtmKeyValueRow
import cd.ctm.client.ui.components.CtmLoadingView
import cd.ctm.client.ui.components.CtmScreenContainer
import cd.ctm.client.ui.components.CtmStatusBadge
import cd.ctm.client.ui.components.CtmToggleChip
import cd.ctm.client.ui.components.fmtDay
import cd.ctm.client.ui.components.statusInfo
import cd.ctm.client.ui.components.usd
import cd.ctm.client.ui.theme.CtmThemeExt
import cd.ctm.client.ui.theme.JetBrainsMono
import com.ctm.credit.client.contract.ContractDetail
import com.ctm.credit.client.contract.ContractViewModel
import com.ctm.credit.client.maskImei

@Composable
fun HomeCreditScreen(
    vm: ContractViewModel,
    onPayNow: () -> Unit,
    onSeeSchedule: () -> Unit,
    onOpenSimulator: () -> Unit,
) {
    val state by vm.state.collectAsState()
    val sem = CtmThemeExt.semantic

    CtmScreenContainer(
        title = stringResource(R.string.home_title),
        subtitle = stringResource(R.string.brand_subtitle),
        actions = {
            IconButton(
                onClick = { vm.refresh(silent = false) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("home_refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                )
            }
        },
    ) {
        when (val s = state) {
            is ContractViewModel.State.Loading -> CtmLoadingView(stringResource(R.string.home_loading))

            is ContractViewModel.State.Error -> {
                CtmAlertBanner(AlertKind.ERROR, s.message)
                Button(
                    onClick = { vm.load() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("home_retry_button"),
                ) {
                    Text(stringResource(R.string.action_retry))
                }
            }

            is ContractViewModel.State.NoContract -> {
                val greeting = s.profile?.fullName?.takeIf { it.isNotBlank() }
                    ?.let { stringResource(R.string.home_welcome_named, it) }
                    ?: stringResource(R.string.home_welcome_generic)
                Text(greeting, style = MaterialTheme.typography.headlineMedium)

                CtmEmptyState(
                    message = stringResource(R.string.home_no_contract_desc),
                    icon = Icons.Outlined.PhoneAndroid,
                    actionLabel = stringResource(R.string.nav_catalogue),
                    onAction = onOpenSimulator,
                )

                if (s.applications.isNotEmpty()) {
                    CtmCard {
                        Text(
                            text = stringResource(R.string.home_pending_applications, s.applications.size),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        s.applications.forEach { app ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Montant total : ${usd(app.totalPrice)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "${app.installmentCount} échéances · ${app.durationDays} jours",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                CtmStatusBadge(app.status)
                            }
                        }
                    }
                }
            }

            is ContractViewModel.State.Contracts -> {
                val greeting = s.profile?.fullName?.takeIf { it.isNotBlank() }
                    ?.let { stringResource(R.string.home_welcome_named, it) }
                    ?: stringResource(R.string.home_welcome_generic)
                Text(greeting, style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = stringResource(R.string.home_contract_selector, s.contracts.size),
                    style = MaterialTheme.typography.titleMedium,
                )
                s.contracts.forEach { contract ->
                    CtmCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contract.contractNumber,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                )
                                Text(
                                    text = contract.terms?.deviceName ?: "Téléphone financé",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            CtmStatusBadge(contract.status)
                        }
                        CtmKeyValueRow("Total contrat", usd(contract.totalPayable), mono = true)
                        Button(
                            onClick = { vm.open(contract) },
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        ) {
                            Text("Ouvrir ce contrat")
                        }
                    }
                }
            }

            is ContractViewModel.State.Detail -> {
                val d = s.detail
                s.refreshError?.let { err ->
                    CtmAlertBanner(AlertKind.WARN, err)
                }

                val greeting = d.profile?.fullName?.takeIf { it.isNotBlank() }
                    ?.let { stringResource(R.string.home_welcome_named, it) }
                    ?: stringResource(R.string.home_welcome_generic)
                Text(greeting, style = MaterialTheme.typography.headlineMedium)

                if (d.allContracts.size > 1) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        d.allContracts.forEach { c ->
                            CtmToggleChip(
                                selected = c.id == d.contract.id,
                                label = c.contractNumber,
                                onClick = { vm.open(c) },
                            )
                        }
                    }
                }

                // Carte principale du contrat (solde USD + progression)
                ContractHeroCard(detail = d)

                // Statut MDM du téléphone
                MdmStatusCard(detail = d)

                // Prochaine échéance & actions rapides
                NextInstallmentCard(
                    detail = d,
                    onPayNow = onPayNow,
                    onSeeSchedule = onSeeSchedule,
                )

                // Documents de clôture si contrat soldé
                if (d.closureDocuments.isNotEmpty()) {
                    CtmCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = sem.infoFg)
                            Text(
                                text = stringResource(R.string.home_closure_docs_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        d.closureDocuments.forEach { doc ->
                            val label = when (doc.docType) {
                                "paid_in_full_receipt" -> "Quitus de paiement intégral"
                                "ownership_certificate" -> "Certificat de propriété"
                                else -> doc.docType
                            }
                            CtmKeyValueRow(label, "${doc.documentNumber} (${doc.status})", mono = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContractHeroCard(detail: ContractDetail) {
    val sem = CtmThemeExt.semantic
    val animatedProgress by animateFloatAsState(
        targetValue = detail.progressFraction,
        animationSpec = spring(),
        label = "credit_progress",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(colors = listOf(sem.heroStart, sem.heroEnd))),
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_client_hero_1795462589896),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .matchParentSize()
                .alpha(0.18f),
        )
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detail.contract.terms?.deviceName ?: "Téléphone financé CTM",
                        style = MaterialTheme.typography.titleMedium,
                        color = sem.heroText,
                    )
                    Text(
                        text = "${detail.contract.contractNumber} · IMEI ${maskImei(detail.contract.terms?.imei)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                        color = sem.heroText.copy(alpha = 0.85f),
                    )
                }
                val (label, tone) = statusInfo(detail.contract.status)
                CtmBadge(label = label, tone = tone)
            }

            Column {
                Text(
                    text = stringResource(R.string.home_remaining_balance).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = sem.heroText.copy(alpha = 0.8f),
                )
                Text(
                    text = usd(detail.status.totalOutstanding),
                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMono),
                    color = sem.heroText,
                    modifier = Modifier.testTag("home_total_outstanding"),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = sem.heroAccent,
                    trackColor = sem.heroText.copy(alpha = 0.22f),
                )
                Text(
                    text = stringResource(
                        R.string.home_progress_label,
                        usd(detail.totalPaidOnSchedule),
                        usd(detail.contract.totalPayable),
                        detail.paidInstallmentsCount,
                        detail.schedule.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = sem.heroText.copy(alpha = 0.9f),
                )
            }
        }
    }
}

@Composable
private fun MdmStatusCard(detail: ContractDetail) {
    val sem = CtmThemeExt.semantic
    val deviceState = detail.status.deviceState ?: if (detail.contract.status == "closed") "released" else "unlocked"
    val (bg, fg, bd, icon) = when (deviceState) {
        "locked" -> QuadMdm(sem.badBg, sem.badFg, sem.badBd, Icons.Outlined.Lock)
        "warning" -> QuadMdm(sem.warnBg, sem.warnFg, sem.warnBd, Icons.Outlined.WarningAmber)
        "released" -> QuadMdm(sem.infoBg, sem.infoFg, sem.infoBd, Icons.Outlined.CheckCircle)
        else -> QuadMdm(sem.okBg, sem.okFg, sem.okBd, Icons.Outlined.PhoneAndroid)
    }
    val desc = when (deviceState) {
        "locked" -> stringResource(R.string.home_mdm_locked_desc)
        "warning" -> stringResource(R.string.home_mdm_warning_desc, detail.status.overdueDays)
        "released" -> stringResource(R.string.home_mdm_released_desc)
        else -> stringResource(R.string.home_mdm_unlocked_desc)
    }

    Surface(
        color = bg,
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(1.dp, bd),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_mdm_status_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(icon, contentDescription = null, tint = fg)
                    Text(
                        text = stringResource(R.string.home_device_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = fg,
                    )
                }
                CtmStatusBadge(deviceState)
            }
            Text(text = desc, style = MaterialTheme.typography.bodyMedium, color = fg)
            if (!detail.status.lockReason.isNullOrBlank()) {
                Text(
                    text = "Motif : ${detail.status.lockReason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = fg,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private data class QuadMdm<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun NextInstallmentCard(
    detail: ContractDetail,
    onPayNow: () -> Unit,
    onSeeSchedule: () -> Unit,
) {
    val next = detail.nextInstallment
    CtmCard {
        Text(
            text = stringResource(R.string.home_next_installment),
            style = MaterialTheme.typography.titleMedium,
        )
        if (next != null) {
            CtmKeyValueRow("Échéance n°${next.number}", fmtDay(next.dueDate))
            CtmKeyValueRow("Montant dû", usd(next.remaining), mono = true)
        } else {
            Text(
                text = stringResource(R.string.pay_nothing_to_pay),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (detail.status.penaltyOutstanding.signum() > 0) {
            CtmAlertBanner(
                AlertKind.WARN,
                stringResource(R.string.home_penalties_due, usd(detail.status.penaltyOutstanding)),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (detail.contract.status != "closed" && next != null) {
                Button(
                    onClick = onPayNow,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("home_pay_now_button"),
                ) {
                    Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.home_pay_now), maxLines = 1)
                }
            }
            OutlinedButton(
                onClick = onSeeSchedule,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("home_see_schedule_button"),
            ) {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.home_see_schedule), maxLines = 1)
            }
        }
    }
}
