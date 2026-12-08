package cd.ctm.client.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cd.ctm.client.R
import cd.ctm.client.ui.components.AlertKind
import cd.ctm.client.ui.components.CtmAlertBanner
import cd.ctm.client.ui.components.CtmCard
import cd.ctm.client.ui.components.CtmCopyableRow
import cd.ctm.client.ui.components.CtmEmptyState
import cd.ctm.client.ui.components.CtmField
import cd.ctm.client.ui.components.CtmKeyValueRow
import cd.ctm.client.ui.components.CtmLoadingView
import cd.ctm.client.ui.components.CtmScreenContainer
import cd.ctm.client.ui.components.providerLabel
import cd.ctm.client.ui.components.usd
import cd.ctm.client.ui.theme.CtmThemeExt
import cd.ctm.client.ui.theme.JetBrainsMono
import com.ctm.credit.client.contract.ContractViewModel
import com.ctm.credit.client.pay.PayInstructionsViewModel

@Composable
fun MobileMoneyPayScreen(
    contractVm: ContractViewModel,
    payVm: PayInstructionsViewModel,
) {
    val contractState by contractVm.state.collectAsState()
    val payState by payVm.state.collectAsState()
    val detail = (contractState as? ContractViewModel.State.Detail)?.detail

    LaunchedEffect(detail?.contract?.id, detail?.status?.totalOutstanding) {
        if (detail != null) {
            payVm.prepare(detail)
        }
    }

    DisposableEffect(Unit) {
        onDispose { payVm.stopPolling() }
    }

    var amountInput by rememberSaveable { mutableStateOf("") }
    var copiedNotice by rememberSaveable { mutableStateOf<String?>(null) }

    val ready = payState as? PayInstructionsViewModel.State.Ready
    LaunchedEffect(ready?.contractId, ready?.suggestedAmount) {
        if (ready != null && amountInput.isBlank()) {
            amountInput = ready.suggestedAmount.toPlainString()
        }
    }

    CtmScreenContainer(
        title = stringResource(R.string.pay_title),
        subtitle = stringResource(R.string.pay_subtitle),
    ) {
        if (detail == null) {
            when (contractState) {
                is ContractViewModel.State.Loading -> CtmLoadingView(stringResource(R.string.pay_loading))
                is ContractViewModel.State.Error -> CtmAlertBanner(
                    AlertKind.ERROR,
                    (contractState as ContractViewModel.State.Error).message,
                )
                else -> CtmEmptyState(
                    message = stringResource(R.string.home_no_contract_desc),
                    icon = Icons.Outlined.AccountBalanceWallet,
                )
            }
            return@CtmScreenContainer
        }

        when (val ps = payState) {
            is PayInstructionsViewModel.State.Idle,
            is PayInstructionsViewModel.State.Loading -> CtmLoadingView(stringResource(R.string.pay_loading))

            is PayInstructionsViewModel.State.NothingToPay -> CtmAlertBanner(
                AlertKind.OK,
                stringResource(R.string.pay_nothing_to_pay),
            )

            is PayInstructionsViewModel.State.NoMerchant -> {
                CtmAlertBanner(AlertKind.WARN, stringResource(R.string.pay_no_merchant))
                OutlinedButton(
                    onClick = { payVm.prepare(detail, forceReload = true) },
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                ) {
                    Text(stringResource(R.string.action_retry))
                }
            }

            is PayInstructionsViewModel.State.Error -> {
                CtmAlertBanner(AlertKind.ERROR, ps.message)
                Button(
                    onClick = { payVm.prepare(detail, forceReload = true) },
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                ) {
                    Text(stringResource(R.string.action_retry))
                }
            }

            is PayInstructionsViewModel.State.Ready -> {
                val activeMerchant = ps.merchants.firstOrNull { it.provider == ps.selectedProvider }
                    ?: ps.merchants.first()
                val parsedAmount = payVm.parseAmount(amountInput)
                val sem = CtmThemeExt.semantic

                if (copiedNotice != null) {
                    CtmAlertBanner(AlertKind.OK, copiedNotice!!)
                }

                CtmCard {
                    Text(stringResource(R.string.pay_step_provider), style = MaterialTheme.typography.titleMedium)
                    ps.merchants.forEach { merchant ->
                        val selected = merchant.provider == activeMerchant.provider
                        val accentColor = when (merchant.provider) {
                            "mpesa" -> sem.mpesaAccent
                            "airtel_money" -> sem.airtelAccent
                            "orange_money" -> sem.orangeAccent
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) accentColor else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clickable { payVm.selectProvider(merchant.provider) }
                                .testTag("pay_provider_${merchant.provider}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text(
                                        text = providerLabel(merchant.provider),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = accentColor,
                                    )
                                    Text(
                                        text = "${merchant.displayName} · ${merchant.merchantNumber}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                CtmCard {
                    Text(stringResource(R.string.pay_step_details), style = MaterialTheme.typography.titleMedium)

                    CtmCopyableRow(
                        label = "${stringResource(R.string.pay_merchant_number)} (${providerLabel(activeMerchant.provider)})",
                        value = activeMerchant.merchantNumber,
                        testTag = "pay_copy_merchant",
                        onCopied = { copiedNotice = "Numéro marchand ${activeMerchant.merchantNumber} copié." },
                    )

                    CtmCopyableRow(
                        label = stringResource(R.string.pay_contract_ref),
                        value = ps.reference,
                        testTag = "pay_copy_reference",
                        onCopied = { copiedNotice = "Référence contrat ${ps.reference} copiée." },
                    )

                    CtmField(
                        label = stringResource(R.string.pay_amount_label),
                        value = amountInput,
                        onChange = { amountInput = it },
                        placeholder = ps.suggestedAmount.toPlainString(),
                        keyboard = KeyboardType.Decimal,
                        testTag = "pay_amount_input",
                    )

                    if (amountInput.isNotBlank() && parsedAmount == null) {
                        CtmAlertBanner(AlertKind.WARN, stringResource(R.string.pay_amount_invalid))
                    }

                    Text(
                        text = stringResource(
                            R.string.pay_suggested_note,
                            usd(ps.suggestedAmount),
                            usd(ps.dueNow),
                            usd(ps.penalty),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CtmKeyValueRow("Solde total restant", usd(ps.totalOutstanding), mono = true)
                }

                CtmCard {
                    Text(stringResource(R.string.pay_instructions_title), style = MaterialTheme.typography.titleMedium)
                    val displayAmount = parsedAmount?.let { usd(it) } ?: usd(ps.suggestedAmount)
                    Text(
                        text = stringResource(
                            R.string.pay_instructions_body,
                            providerLabel(activeMerchant.provider),
                            displayAmount,
                            activeMerchant.merchantNumber,
                            ps.reference,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (ps.verificationNote != null) {
                        val kind = when {
                            ps.deviceUnlockedDetected || ps.confirmedPaymentDetected -> AlertKind.OK
                            else -> AlertKind.INFO
                        }
                        CtmAlertBanner(kind, ps.verificationNote!!)
                    }

                    Button(
                        onClick = {
                            payVm.checkNow { contractVm.refresh(silent = true) }
                        },
                        enabled = !ps.polling,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("pay_check_now_button"),
                    ) {
                        Icon(
                            imageVector = if (ps.confirmedPaymentDetected) Icons.Outlined.CheckCircle else Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.pay_check_now))
                    }

                    if (ps.polling) {
                        OutlinedButton(
                            onClick = { payVm.stopPolling() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("pay_stop_polling_button"),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.pay_stop_polling))
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                payVm.startPolling { contractVm.refresh(silent = true) }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("pay_start_polling_button"),
                        ) {
                            Icon(Icons.Outlined.Autorenew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.pay_start_polling))
                        }
                    }
                }
            }
        }
    }
}
