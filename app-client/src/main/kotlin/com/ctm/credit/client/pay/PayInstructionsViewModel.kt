package com.ctm.credit.client.pay

import com.ctm.credit.client.ClientApi
import com.ctm.credit.client.ClientResult
import com.ctm.credit.client.MerchantAccount
import com.ctm.credit.client.contract.ContractDetail
import com.ctm.credit.client.parseMoney
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Instructions et suivi de paiement Mobile Money.
 *
 * Aucun endpoint client de déclenchement STK Push n'existe dans le dépôt : le client effectue
 * son transfert vers le numéro marchand (`merchant_account`) avec le numéro de contrat comme
 * référence, puis actualise ou suit automatiquement la réception via webhook et le déverrouillage MDM.
 */
class PayInstructionsViewModel(
    private val api: ClientApi,
    private val scope: CoroutineScope,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    sealed class State {
        data object Idle : State()
        data object Loading : State()
        data object NothingToPay : State()
        data object NoMerchant : State()
        data class Ready(
            val contractId: String,
            val reference: String,
            val merchants: List<MerchantAccount>,
            val selectedProvider: String,
            val dueNow: BigDecimal,
            val penalty: BigDecimal,
            val suggestedAmount: BigDecimal,
            val totalOutstanding: BigDecimal,
            val initialPaymentCount: Int,
            val initialOutstanding: BigDecimal,
            val initialDeviceState: String?,
            val polling: Boolean = false,
            val verificationNote: String? = null,
            val confirmedPaymentDetected: Boolean = false,
            val deviceUnlockedDetected: Boolean = false,
        ) : State()
        data class Error(val message: String) : State()
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    private var pollJob: Job? = null
    private var preparedContractId: String? = null

    fun prepare(detail: ContractDetail, forceReload: Boolean = false) {
        val next = detail.nextInstallment
        if (detail.contract.status == "closed" || next == null) {
            stopPolling()
            _state.value = State.NothingToPay
            return
        }
        val currentReady = _state.value as? State.Ready
        if (!forceReload && currentReady != null && preparedContractId == detail.contract.id) {
            // Met à jour les soldes sans réinitialiser la sélection d'opérateur.
            val dueNow = computeDueNow(detail)
            val penalty = detail.status.penaltyOutstanding
            val suggested = if (dueNow.signum() > 0) dueNow + penalty else next.remaining
            _state.value = currentReady.copy(
                dueNow = dueNow,
                penalty = penalty,
                suggestedAmount = suggested,
                totalOutstanding = detail.status.totalOutstanding,
            )
            return
        }

        preparedContractId = detail.contract.id
        _state.value = State.Loading
        scope.launch {
            try {
                when (val r = api.merchantAccounts()) {
                    is ClientResult.Failure -> _state.value = State.Error(r.message)
                    is ClientResult.Ok -> {
                        val merchants = r.value.filter { it.active }
                        _state.value = if (merchants.isEmpty()) {
                            State.NoMerchant
                        } else {
                            ready(detail, next.remaining, merchants)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = State.Error(e.message ?: "Erreur réseau. Réessayez.")
            }
        }
    }

    fun selectProvider(provider: String) {
        val current = _state.value as? State.Ready ?: return
        _state.value = current.copy(selectedProvider = provider)
    }

    fun checkNow(onContractUpdated: () -> Unit = {}) {
        val current = _state.value as? State.Ready ?: return
        scope.launch {
            verifyOnce(current.contractId, onContractUpdated)
        }
    }

    fun startPolling(
        intervalMs: Long = 5_000L,
        maxAttempts: Int = 6,
        onContractUpdated: () -> Unit = {},
    ) {
        val current = _state.value as? State.Ready ?: return
        stopPolling()
        _state.value = current.copy(
            polling = true,
            verificationNote = "Vérification en cours auprès du serveur CTM…",
        )
        pollJob = scope.launch {
            try {
                for (attempt in 1..maxAttempts) {
                    val done = verifyOnce(current.contractId, onContractUpdated)
                    if (done) break
                    if (attempt < maxAttempts) {
                        delay(intervalMs)
                    } else {
                        val latest = _state.value as? State.Ready ?: break
                        _state.value = latest.copy(
                            polling = false,
                            verificationNote = "Aucun nouveau paiement détecté pour le moment. Vous pouvez réessayer après le SMS de confirmation opérateur.",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
        val current = _state.value as? State.Ready ?: return
        if (current.polling) {
            _state.value = current.copy(polling = false)
        }
    }

    private suspend fun verifyOnce(contractId: String, onContractUpdated: () -> Unit): Boolean {
        val latest = _state.value as? State.Ready ?: return true
        val statusRes = api.contractStatus(contractId)
        val paymentsRes = api.payments(contractId)
        if (statusRes is ClientResult.Failure) {
            _state.value = latest.copy(polling = false, verificationNote = statusRes.message)
            return true
        }
        val status = (statusRes as ClientResult.Ok).value
        val payments = (paymentsRes as? ClientResult.Ok)?.value
        val newPaymentCount = payments?.size ?: latest.initialPaymentCount
        val paymentArrived = newPaymentCount > latest.initialPaymentCount ||
            status.totalOutstanding < latest.initialOutstanding
        val unlockedNow = latest.initialDeviceState == "locked" &&
            (status.deviceState == "unlocked" || status.deviceState == "released")

        if (paymentArrived || unlockedNow) {
            _state.value = latest.copy(
                polling = false,
                totalOutstanding = status.totalOutstanding,
                penalty = status.penaltyOutstanding,
                confirmedPaymentDetected = paymentArrived,
                deviceUnlockedDetected = unlockedNow,
                verificationNote = when {
                    unlockedNow -> "Paiement reçu et téléphone déverrouillé ! Solde actualisé."
                    paymentArrived -> "Nouveau paiement détecté ! Solde restant : ${status.totalOutstanding.toPlainString()} USD."
                    else -> null
                },
            )
            onContractUpdated()
            return true
        }
        if (!latest.polling) {
            _state.value = latest.copy(
                verificationNote = "Statut vérifié : aucun nouveau versement reçu pour l'instant.",
            )
        }
        return false
    }

    /** Valide le montant saisi par le client : positif, 2 décimales au plus. Renvoie null si invalide. */
    fun parseAmount(text: String): BigDecimal? =
        parseMoney(text)?.takeIf { it.signum() > 0 }

    fun reset() {
        stopPolling()
        preparedContractId = null
        _state.value = State.Idle
    }

    private fun computeDueNow(detail: ContractDetail): BigDecimal {
        val now = today()
        return detail.schedule
            .filter { it.remaining.signum() > 0 && !it.dueDate.isAfter(now) }
            .fold(BigDecimal.ZERO) { acc, i -> acc + i.remaining }
    }

    private fun ready(detail: ContractDetail, nextRemaining: BigDecimal, merchants: List<MerchantAccount>): State.Ready {
        val dueNow = computeDueNow(detail)
        val penalty = detail.status.penaltyOutstanding
        return State.Ready(
            contractId = detail.contract.id,
            reference = detail.contract.contractNumber,
            merchants = merchants,
            selectedProvider = merchants.first().provider,
            dueNow = dueNow,
            penalty = penalty,
            suggestedAmount = if (dueNow.signum() > 0) dueNow + penalty else nextRemaining,
            totalOutstanding = detail.status.totalOutstanding,
            initialPaymentCount = detail.payments.size,
            initialOutstanding = detail.status.totalOutstanding,
            initialDeviceState = detail.status.deviceState,
        )
    }
}
