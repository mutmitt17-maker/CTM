package com.ctm.credit.client.contract

import com.ctm.credit.client.ClientApi
import com.ctm.credit.client.ClientLoanApplication
import com.ctm.credit.client.ClientResult
import com.ctm.credit.client.ClosureDocument
import com.ctm.credit.client.ContractStatus
import com.ctm.credit.client.ContractSummary
import com.ctm.credit.client.CustomerProfile
import com.ctm.credit.client.Installment
import com.ctm.credit.client.InstallmentStatus
import com.ctm.credit.client.PaymentRecord
import com.ctm.credit.client.PenaltyRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

data class ContractDetail(
    val profile: CustomerProfile?,
    val contract: ContractSummary,
    val allContracts: List<ContractSummary>,
    val status: ContractStatus,
    val schedule: List<Installment>,
    val payments: List<PaymentRecord>,
    val penalties: List<PenaltyRecord>,
    val closureDocuments: List<ClosureDocument>,
) {
    val nextInstallment: Installment?
        get() = schedule.firstOrNull { it.status != InstallmentStatus.PAID }

    val remainingOnSchedule: BigDecimal
        get() = schedule.fold(BigDecimal.ZERO) { acc, i -> acc + i.remaining }

    val totalPaidOnSchedule: BigDecimal
        get() = schedule.fold(BigDecimal.ZERO) { acc, i -> acc + i.amountPaid }

    val paidInstallmentsCount: Int
        get() = schedule.count { it.status == InstallmentStatus.PAID }

    val overdueInstallmentsCount: Int
        get() = schedule.count { it.status == InstallmentStatus.OVERDUE }

    val progressFraction: Float
        get() {
            val total = contract.totalPayable
            if (total.signum() <= 0) return if (contract.status == "closed") 1f else 0f
            val paid = totalPaidOnSchedule.min(total)
            return paid.divide(total, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
        }

    val isLocked: Boolean get() = status.deviceState == "locked"
    val isWarning: Boolean get() = status.deviceState == "warning"
    val isReleased: Boolean get() = status.deviceState == "released" || contract.status == "closed"
}

/**
 * Chargement et consultation des contrats, échéances, paiements, pénalités et statut MDM du client.
 */
class ContractViewModel(
    private val api: ClientApi,
    private val scope: CoroutineScope,
) {
    sealed class State {
        data object Loading : State()
        data class NoContract(
            val profile: CustomerProfile?,
            val applications: List<ClientLoanApplication>,
        ) : State()
        data class Contracts(
            val profile: CustomerProfile?,
            val contracts: List<ContractSummary>,
        ) : State()
        data class Detail(
            val detail: ContractDetail,
            val refreshing: Boolean = false,
            val refreshError: String? = null,
        ) : State()
        data class Error(val message: String) : State()
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state

    private var current: ContractSummary? = null
    private var cachedContracts: List<ContractSummary> = emptyList()
    private var cachedProfile: CustomerProfile? = null

    fun load() {
        _state.value = State.Loading
        scope.launch {
            guarded {
                cachedProfile = (api.myProfile() as? ClientResult.Ok)?.value
                when (val r = api.myContracts()) {
                    is ClientResult.Failure -> _state.value = State.Error(r.message)
                    is ClientResult.Ok -> {
                        cachedContracts = r.value
                        when (r.value.size) {
                            0 -> {
                                current = null
                                val apps = (api.myApplications() as? ClientResult.Ok)?.value.orEmpty()
                                _state.value = State.NoContract(cachedProfile, apps)
                            }
                            1 -> openDetail(r.value.single())
                            else -> {
                                val preferred = r.value.firstOrNull { it.status == "active" }
                                if (preferred != null) {
                                    openDetail(preferred)
                                } else {
                                    _state.value = State.Contracts(cachedProfile, r.value)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun open(contract: ContractSummary) {
        _state.value = State.Loading
        scope.launch { guarded { openDetail(contract) } }
    }

    fun refresh(silent: Boolean = false) {
        val contract = current
        if (contract == null) {
            load()
            return
        }
        val prev = _state.value as? State.Detail
        if (silent && prev != null) {
            _state.value = prev.copy(refreshing = true, refreshError = null)
        } else {
            _state.value = State.Loading
        }
        scope.launch {
            try {
                openDetail(contract)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Erreur réseau. Réessayez."
                if (silent && prev != null) {
                    _state.value = prev.copy(refreshing = false, refreshError = msg)
                } else {
                    _state.value = State.Error(msg)
                }
            }
        }
    }

    fun reset() {
        current = null
        cachedContracts = emptyList()
        cachedProfile = null
        _state.value = State.Loading
    }

    private suspend fun openDetail(contract: ContractSummary) {
        current = contract
        val prev = _state.value as? State.Detail
        val status = when (val r = api.contractStatus(contract.id)) {
            is ClientResult.Ok -> r.value
            is ClientResult.Failure -> {
                if (prev != null && prev.detail.contract.id == contract.id) {
                    _state.value = prev.copy(refreshing = false, refreshError = r.message)
                } else {
                    _state.value = State.Error(r.message)
                }
                return
            }
        }
        val schedule = when (val r = api.schedule(contract.id)) {
            is ClientResult.Ok -> r.value
            is ClientResult.Failure -> {
                if (prev != null && prev.detail.contract.id == contract.id) {
                    _state.value = prev.copy(refreshing = false, refreshError = r.message)
                } else {
                    _state.value = State.Error(r.message)
                }
                return
            }
        }
        val payments = when (val r = api.payments(contract.id)) {
            is ClientResult.Ok -> r.value
            is ClientResult.Failure -> {
                if (prev != null && prev.detail.contract.id == contract.id) {
                    _state.value = prev.copy(refreshing = false, refreshError = r.message)
                } else {
                    _state.value = State.Error(r.message)
                }
                return
            }
        }
        val penalties = (api.penalties(contract.id) as? ClientResult.Ok)?.value.orEmpty()
        val docs = if (contract.status == "closed") {
            (api.closureDocuments(contract.id) as? ClientResult.Ok)?.value.orEmpty()
        } else {
            emptyList()
        }
        _state.value = State.Detail(
            detail = ContractDetail(
                profile = cachedProfile,
                contract = contract,
                allContracts = cachedContracts,
                status = status,
                schedule = schedule.sortedBy { it.number },
                payments = payments.sortedByDescending { it.createdAt },
                penalties = penalties,
                closureDocuments = docs,
            ),
            refreshing = false,
            refreshError = null,
        )
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = State.Error(e.message ?: "Erreur réseau. Réessayez.")
        }
    }
}
