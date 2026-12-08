package cd.ctm.client.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cd.ctm.client.R
import cd.ctm.client.ui.components.AlertKind
import cd.ctm.client.ui.components.CtmAlertBanner
import cd.ctm.client.ui.components.CtmCard
import cd.ctm.client.ui.components.CtmField
import cd.ctm.client.ui.components.CtmKeyValueRow
import cd.ctm.client.ui.components.CtmLoadingView
import cd.ctm.client.ui.components.CtmScreenContainer
import cd.ctm.client.ui.components.CtmStatCard
import cd.ctm.client.ui.components.CtmToggleChip
import cd.ctm.client.ui.components.fmtDay
import cd.ctm.client.ui.components.usd
import com.ctm.credit.client.catalogue.CatalogueSimulatorViewModel
import com.ctm.credit.model.Frequency

private fun freqLabel(f: Frequency): String = when (f) {
    Frequency.DAILY -> "Journalier"
    Frequency.WEEKLY -> "Hebdomadaire"
    Frequency.MONTHLY -> "Mensuel"
}

@Composable
fun CatalogueSimulatorScreen(vm: CatalogueSimulatorViewModel) {
    val state by vm.state.collectAsState()

    var selectedItemId by rememberSaveable { mutableStateOf<String?>(null) }
    var customPriceInput by rememberSaveable { mutableStateOf("180") }
    var downPaymentInput by rememberSaveable { mutableStateOf("45") }
    var durationDays by rememberSaveable { mutableIntStateOf(90) }
    var frequencyWire by rememberSaveable { mutableStateOf(Frequency.WEEKLY.wire) }
    val frequency = Frequency.fromWire(frequencyWire)

    val ready = state as? CatalogueSimulatorViewModel.State.Ready
    LaunchedEffect(ready?.policy?.allowedDurations, ready?.items) {
        if (ready != null) {
            val durations = ready.policy?.allowedDurations.orEmpty()
            if (durations.isNotEmpty() && durationDays !in durations) {
                durationDays = durations.first()
            }
            if (selectedItemId == null && ready.items.isNotEmpty()) {
                selectedItemId = ready.items.first().id
            }
        }
    }

    CtmScreenContainer(
        title = stringResource(R.string.catalogue_title),
        subtitle = stringResource(R.string.catalogue_subtitle),
    ) {
        when (val s = state) {
            is CatalogueSimulatorViewModel.State.Loading -> CtmLoadingView()

            is CatalogueSimulatorViewModel.State.Error -> {
                CtmAlertBanner(AlertKind.ERROR, s.message)
                Button(
                    onClick = { vm.load() },
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                ) {
                    Text(stringResource(R.string.action_retry))
                }
            }

            is CatalogueSimulatorViewModel.State.Ready -> {
                if (s.catalogueRestrictedReason != null) {
                    CtmAlertBanner(AlertKind.INFO, s.catalogueRestrictedReason!!)
                }
                if (s.policyError != null) {
                    CtmAlertBanner(AlertKind.WARN, s.policyError!!)
                } else if (s.policy == null) {
                    CtmAlertBanner(AlertKind.WARN, stringResource(R.string.catalogue_policy_missing))
                }

                val selectedItem = s.items.firstOrNull { it.id == selectedItemId }

                if (s.items.isNotEmpty()) {
                    CtmCard {
                        Text(stringResource(R.string.catalogue_models_title), style = MaterialTheme.typography.titleMedium)
                        s.items.forEach { item ->
                            val selected = item.id == selectedItem?.id
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clickable { selectedItemId = item.id },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = selected, onClick = null)
                                    Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                                        Text(
                                            text = "${item.brand} ${item.model}" + (item.color?.let { " ($it)" } ?: ""),
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = "Prix : ${usd(item.retailPrice)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                CtmCard {
                    Text("Paramètres de simulation", style = MaterialTheme.typography.titleMedium)
                    if (s.items.isEmpty()) {
                        CtmField(
                            label = stringResource(R.string.catalogue_custom_price_label),
                            value = customPriceInput,
                            onChange = { customPriceInput = it },
                            placeholder = "180.00",
                            keyboard = KeyboardType.Decimal,
                            testTag = "sim_custom_price_input",
                        )
                    }

                    CtmField(
                        label = stringResource(R.string.catalogue_down_payment_label),
                        value = downPaymentInput,
                        onChange = { downPaymentInput = it },
                        placeholder = "45.00",
                        keyboard = KeyboardType.Decimal,
                        testTag = "sim_down_payment_input",
                    )

                    s.policy?.let { pol ->
                        val minPct = selectedItem?.minDownPaymentPct ?: pol.downPaymentMinPct
                        Text(
                            text = "Acompte requis : ${minPct.stripTrailingZeros().toPlainString()} % min · fourchette habituelle jusqu'à ${pol.downPaymentMaxPct.stripTrailingZeros().toPlainString()} %.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Text(stringResource(R.string.catalogue_duration_label), style = MaterialTheme.typography.titleSmall)
                    val durations = s.policy?.allowedDurations.orEmpty()
                    if (durations.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            durations.forEach { d ->
                                CtmToggleChip(
                                    selected = durationDays == d,
                                    label = "$d jours",
                                    onClick = { durationDays = d },
                                )
                            }
                        }
                    }

                    Text(stringResource(R.string.catalogue_frequency_label), style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Frequency.entries.forEach { freq ->
                            CtmToggleChip(
                                selected = frequency == freq,
                                label = freqLabel(freq),
                                onClick = { frequencyWire = freq.wire },
                                modifier = Modifier.testTag("sim_freq_${freq.wire}"),
                            )
                        }
                    }

                    Button(
                        onClick = {
                            vm.simulate(
                                selectedItem = selectedItem,
                                customPriceText = customPriceInput,
                                downPaymentText = downPaymentInput,
                                durationDays = durationDays,
                                frequency = frequency,
                            )
                        },
                        enabled = s.policy != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("sim_calculate_button"),
                    ) {
                        Text(stringResource(R.string.catalogue_simulate_button))
                    }
                }

                when (val sim = s.simulation) {
                    is CatalogueSimulatorViewModel.SimulationOutcome.Invalid ->
                        CtmAlertBanner(AlertKind.ERROR, sim.message)

                    is CatalogueSimulatorViewModel.SimulationOutcome.Valid -> {
                        if (sim.aboveMaxRangeWarning) {
                            CtmAlertBanner(AlertKind.WARN, stringResource(R.string.catalogue_above_range_warn))
                        }
                        val o = sim.offer
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CtmStatCard(
                                label = "Échéance",
                                value = usd(o.installmentAmount),
                                sub = "${o.installmentCount} fois · ${freqLabel(sim.frequency).lowercase()}",
                                modifier = Modifier.weight(1f),
                            )
                            CtmStatCard(
                                label = "Total à payer",
                                value = usd(o.totalDue),
                                sub = "Intérêts : ${usd(o.interestAmount)}",
                                modifier = Modifier.weight(1f),
                            )
                        }

                        CtmCard {
                            Text("Détail de la simulation (calculateur v1)", style = MaterialTheme.typography.titleMedium)
                            CtmKeyValueRow("Prix du téléphone", usd(sim.retailPrice), mono = true)
                            CtmKeyValueRow("Acompte", usd(sim.downPayment), mono = true)
                            CtmKeyValueRow("Frais de dossier", usd(o.processingFee), mono = true)
                            CtmKeyValueRow("Montant financé", usd(o.financedAmount), mono = true)
                            CtmKeyValueRow("Intérêts totaux", usd(o.interestAmount), mono = true)
                            CtmKeyValueRow("Dernière échéance", usd(o.lastInstallmentAmount), mono = true)
                            CtmKeyValueRow("Première échéance", fmtDay(o.firstDueDate))
                            CtmKeyValueRow("Fin prévue", fmtDay(o.endDate))

                            s.policy?.let { pol ->
                                HorizontalDivider()
                                Text(
                                    text = "Conditions de retard (politique serveur) : délai de grâce de ${pol.graceDays} j, verrouillage MDM après ${pol.lockAfterDaysOverdue} j de retard.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            HorizontalDivider()
                            Text("Aperçu de l'échéancier (${o.schedule.size})", style = MaterialTheme.typography.titleSmall)
                            o.schedule.take(12).forEach { inst ->
                                CtmKeyValueRow(
                                    "${inst.number}. ${fmtDay(inst.dueDate)}",
                                    usd(inst.amountDue),
                                    mono = true,
                                )
                            }
                            if (o.schedule.size > 12) {
                                Text(
                                    text = "… et ${o.schedule.size - 12} autre(s) échéance(s) jusqu'au ${fmtDay(o.endDate)}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    null -> Unit
                }
            }
        }
    }
}
