package cd.ctm.client.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cd.ctm.client.R
import cd.ctm.client.ui.components.AlertKind
import cd.ctm.client.ui.components.CtmAlertBanner
import cd.ctm.client.ui.components.CtmCard
import cd.ctm.client.ui.components.CtmEmptyState
import cd.ctm.client.ui.components.CtmKeyValueRow
import cd.ctm.client.ui.components.CtmLoadingView
import cd.ctm.client.ui.components.CtmScreenContainer
import cd.ctm.client.ui.components.CtmStatCard
import cd.ctm.client.ui.components.CtmStatusBadge
import cd.ctm.client.ui.components.fmtDay
import cd.ctm.client.ui.components.fmtInstant
import cd.ctm.client.ui.components.providerLabel
import cd.ctm.client.ui.components.usd
import cd.ctm.client.ui.theme.JetBrainsMono
import com.ctm.credit.client.Installment
import com.ctm.credit.client.InstallmentStatus
import com.ctm.credit.client.PaymentRecord
import com.ctm.credit.client.PenaltyRecord
import com.ctm.credit.client.contract.ContractDetail
import com.ctm.credit.client.contract.ContractViewModel

@Composable
fun ScheduleHistoryScreen(vm: ContractViewModel) {
    val state by vm.state.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    CtmScreenContainer(
        title = stringResource(R.string.schedule_title),
        subtitle = stringResource(R.string.schedule_subtitle),
    ) {
        when (val s = state) {
            is ContractViewModel.State.Loading -> CtmLoadingView()
            is ContractViewModel.State.Error -> CtmAlertBanner(AlertKind.ERROR, s.message)
            is ContractViewModel.State.NoContract -> CtmEmptyState(
                message = stringResource(R.string.home_no_contract_desc),
                icon = Icons.Outlined.CalendarMonth,
            )
            is ContractViewModel.State.Contracts -> CtmEmptyState(
                message = "Sélectionnez d'abord un contrat depuis l'onglet Mon crédit.",
                icon = Icons.Outlined.CalendarMonth,
            )
            is ContractViewModel.State.Detail -> {
                val detail = s.detail
                val upcomingCount = detail.schedule.count {
                    it.status == InstallmentStatus.PENDING || it.status == InstallmentStatus.PARTIAL
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CtmStatCard(
                        label = "Payées",
                        value = "${detail.paidInstallmentsCount}/${detail.schedule.size}",
                        modifier = Modifier.weight(1f),
                    )
                    CtmStatCard(
                        label = "À venir",
                        value = upcomingCount.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    CtmStatCard(
                        label = "En retard",
                        value = detail.overdueInstallmentsCount.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= 600.dp
                    if (wide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.schedule_tab_installments, detail.schedule.size),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                ScheduleListSection(detail.schedule)
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.schedule_tab_payments, detail.payments.size),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                PaymentsAndPenaltiesSection(detail)
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    modifier = Modifier.testTag("tab_installments"),
                                ) {
                                    Text(stringResource(R.string.schedule_tab_installments, detail.schedule.size))
                                }
                                SegmentedButton(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    modifier = Modifier.testTag("tab_payments"),
                                ) {
                                    Text(stringResource(R.string.schedule_tab_payments, detail.payments.size))
                                }
                            }
                            if (selectedTab == 0) {
                                ScheduleListSection(detail.schedule)
                            } else {
                                PaymentsAndPenaltiesSection(detail)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleListSection(schedule: List<Installment>) {
    if (schedule.isEmpty()) {
        CtmEmptyState(message = stringResource(R.string.schedule_empty), icon = Icons.Outlined.CalendarMonth)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        schedule.forEach { inst ->
            CtmCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Échéance n°${inst.number}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Date limite : ${fmtDay(inst.dueDate)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    CtmStatusBadge(inst.status.wire)
                }
                HorizontalDivider()
                CtmKeyValueRow("Montant attendu", usd(inst.amountDue), mono = true)
                CtmKeyValueRow("Déjà payé", usd(inst.amountPaid), mono = true)
                if (inst.remaining.signum() > 0) {
                    CtmKeyValueRow("Reste à payer", usd(inst.remaining), mono = true)
                }
            }
        }
    }
}

@Composable
private fun PaymentsAndPenaltiesSection(detail: ContractDetail) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (detail.payments.isEmpty()) {
            CtmEmptyState(message = stringResource(R.string.payments_empty), icon = Icons.AutoMirrored.Outlined.ReceiptLong)
        } else {
            detail.payments.forEach { payment ->
                PaymentHistoryCard(payment)
            }
        }
        if (detail.penalties.isNotEmpty()) {
            CtmCard {
                Text(stringResource(R.string.penalties_section), style = MaterialTheme.typography.titleMedium)
                detail.penalties.forEach { pen ->
                    PenaltyRow(pen)
                }
            }
        }
    }
}

@Composable
private fun PaymentHistoryCard(payment: PaymentRecord) {
    CtmCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = usd(payment.amount),
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${providerLabel(payment.method)} · ${fmtInstant(payment.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            CtmStatusBadge(payment.status)
        }
        if (payment.externalTransactionId.isNotBlank()) {
            CtmKeyValueRow("Réf. transaction", payment.externalTransactionId, mono = true)
        }
    }
}

@Composable
private fun PenaltyRow(penalty: PenaltyRecord) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        CtmKeyValueRow("Cumul pénalités", usd(penalty.accruedAmount), mono = true)
        if (penalty.waivedAmount.signum() > 0) {
            CtmKeyValueRow("Remise accordée", usd(penalty.waivedAmount), mono = true)
        }
        CtmKeyValueRow("Reste pénalité", usd(penalty.remaining), mono = true)
    }
}
