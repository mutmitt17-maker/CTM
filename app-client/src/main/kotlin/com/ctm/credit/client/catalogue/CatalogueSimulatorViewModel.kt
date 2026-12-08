package com.ctm.credit.client.catalogue

import com.ctm.credit.client.CatalogueFetchResult
import com.ctm.credit.client.CatalogueItem
import com.ctm.credit.client.ClientApi
import com.ctm.credit.client.ClientCreditPolicy
import com.ctm.credit.client.ClientResult
import com.ctm.credit.client.parseMoney
import com.ctm.credit.model.Frequency
import com.ctm.credit.model.LoanCalculator
import com.ctm.credit.model.Offer
import com.ctm.credit.model.OfferInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Catalogue & simulateur vitrine client.
 *
 * Lit la politique de crédit (`credit_policy`) et le catalogue (`inventory_item`) depuis Supabase.
 * Si le catalogue est restreint par RLS pour le rôle `client` (voir CLIENT_BACKEND_GAPS.md),
 * l'état conserve la liste vide sans données factices et permet la simulation sur un prix saisi
 * en utilisant les taux exacts de `credit_policy` et `LoanCalculator` (`v1`).
 */
class CatalogueSimulatorViewModel(
    private val api: ClientApi,
    private val scope: CoroutineScope,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    sealed class State {
        data object Loading : State()
        data class Ready(
            val policy: ClientCreditPolicy?,
            val items: List<CatalogueItem>,
            val catalogueRestrictedReason: String?,
            val policyError: String?,
            val simulation: SimulationOutcome? = null,
        ) : State()
        data class Error(val message: String) : State()
    }

    sealed class SimulationOutcome {
        data class Valid(
            val retailPrice: BigDecimal,
            val downPayment: BigDecimal,
            val durationDays: Int,
            val frequency: Frequency,
            val offer: Offer,
            val aboveMaxRangeWarning: Boolean,
        ) : SimulationOutcome()

        data class Invalid(val message: String) : SimulationOutcome()
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state

    fun load() {
        _state.value = State.Loading
        scope.launch {
            try {
                var policy: ClientCreditPolicy? = null
                var policyError: String? = null
                when (val p = api.creditPolicy()) {
                    is ClientResult.Ok -> policy = p.value
                    is ClientResult.Failure -> policyError = p.message
                }

                var items: List<CatalogueItem> = emptyList()
                var restrictedReason: String? = null
                when (val cat = api.catalogueItems()) {
                    is ClientResult.Failure -> restrictedReason = cat.message
                    is ClientResult.Ok -> when (val res = cat.value) {
                        is CatalogueFetchResult.Items -> items = res.items
                        is CatalogueFetchResult.AccessRestricted -> restrictedReason = res.reason
                    }
                }

                _state.value = State.Ready(
                    policy = policy,
                    items = items,
                    catalogueRestrictedReason = restrictedReason,
                    policyError = policyError,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = State.Error(e.message ?: "Erreur réseau. Réessayez.")
            }
        }
    }

    fun simulate(
        selectedItem: CatalogueItem?,
        customPriceText: String,
        downPaymentText: String,
        durationDays: Int,
        frequency: Frequency,
    ) {
        val current = _state.value as? State.Ready ?: return
        val policy = current.policy
        if (policy == null) {
            _state.value = current.copy(
                simulation = SimulationOutcome.Invalid(
                    "Politique de crédit serveur indisponible pour effectuer le calcul.",
                ),
            )
            return
        }

        val retailPrice = selectedItem?.retailPrice ?: parseMoney(customPriceText)
        if (retailPrice == null || retailPrice.signum() <= 0) {
            _state.value = current.copy(
                simulation = SimulationOutcome.Invalid("Saisissez un prix de téléphone valide en USD."),
            )
            return
        }

        val downPayment = if (downPaymentText.isBlank()) BigDecimal.ZERO.setScale(2) else parseMoney(downPaymentText)
        if (downPayment == null) {
            _state.value = current.copy(
                simulation = SimulationOutcome.Invalid("Montant d'acompte invalide (max 2 décimales)."),
            )
            return
        }

        val minPct = selectedItem?.minDownPaymentPct ?: policy.downPaymentMinPct
        val minDown = LoanCalculator.percentOf(retailPrice, minPct)
        val maxDown = LoanCalculator.percentOf(retailPrice, policy.downPaymentMaxPct)

        if (downPayment < minDown) {
            _state.value = current.copy(
                simulation = SimulationOutcome.Invalid(
                    "Acompte insuffisant : minimum ${minDown.toPlainString()} USD (${minPct.stripTrailingZeros().toPlainString()} %).",
                ),
            )
            return
        }
        if (downPayment >= retailPrice) {
            _state.value = current.copy(
                simulation = SimulationOutcome.Invalid(
                    "L'acompte doit être inférieur au prix du téléphone.",
                ),
            )
            return
        }
        if (durationDays !in policy.allowedDurations) {
            _state.value = current.copy(
                simulation = SimulationOutcome.Invalid("Durée non autorisée par la politique CTM."),
            )
            return
        }

        val offer = LoanCalculator.compute(
            OfferInput(
                retailPrice = retailPrice,
                downPayment = downPayment,
                durationDays = durationDays,
                frequency = frequency,
                startDate = today(),
                processingFeeRate = policy.processingFeeRate,
                interestRatePer30Days = policy.interestRatePer30Days,
            ),
        )
        _state.value = current.copy(
            simulation = SimulationOutcome.Valid(
                retailPrice = retailPrice,
                downPayment = downPayment,
                durationDays = durationDays,
                frequency = frequency,
                offer = offer,
                aboveMaxRangeWarning = downPayment > maxDown,
            ),
        )
    }

    fun reset() {
        _state.value = State.Loading
    }
}
