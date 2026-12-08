package com.ctm.credit.client

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * Contrat de l'API utilisée par l'application CLIENT (Niveau 3).
 *
 * Endpoints et lectures réels vérifiés dans le dépôt :
 * - `POST /functions/v1/client-auth` : `send_otp` / `verify_otp` (à déployer côté serveur, voir CLIENT_BACKEND_GAPS.md)
 * - `POST /functions/v1/api` : actions `me`, `contract_status`
 * - `GET /rest/v1/...` (protégés par RLS client) : `customer`, `loan_contract`, `loan_application`,
 *   `repayment_schedule`, `payment`, `penalty`, `merchant_account`, `credit_policy`, `agency`, `closure_document`
 * - `GET /rest/v1/inventory_item` : catalogue (restreint par RLS actuellement, géré explicitement sans données fictives)
 */
interface ClientApi {
    suspend fun requestOtp(phone: String): ClientResult<Unit>

    suspend fun verifyOtp(phone: String, code: String): ClientResult<ClientTokens>

    suspend fun me(): ClientResult<ClientAccountSession>

    suspend fun myProfile(): ClientResult<CustomerProfile?>

    suspend fun myContracts(): ClientResult<List<ContractSummary>>

    suspend fun myApplications(): ClientResult<List<ClientLoanApplication>>

    suspend fun schedule(contractId: String): ClientResult<List<Installment>>

    suspend fun payments(contractId: String): ClientResult<List<PaymentRecord>>

    suspend fun penalties(contractId: String): ClientResult<List<PenaltyRecord>>

    suspend fun contractStatus(contractId: String): ClientResult<ContractStatus>

    suspend fun merchantAccounts(): ClientResult<List<MerchantAccount>>

    suspend fun creditPolicy(): ClientResult<ClientCreditPolicy?>

    suspend fun catalogueItems(): ClientResult<CatalogueFetchResult>

    suspend fun agencies(): ClientResult<List<AgencyInfo>>

    suspend fun closureDocuments(contractId: String): ClientResult<List<ClosureDocument>>

    suspend fun submitDeviceReport(report: DeviceReportPayload): ClientResult<DeviceReportResult>

    suspend fun lookupDeviceLockByHardware(
        widevineIdHash: String?,
        imei: String? = null,
    ): ClientResult<HardwareLockLookupResult>
}

sealed class ClientResult<out T> {
    data class Ok<out T>(val value: T) : ClientResult<T>()
    data class Failure(val message: String) : ClientResult<Nothing>()
}

inline fun <T> ClientResult<T>.fold(onOk: (T) -> Unit, onFailure: (String) -> Unit) {
    when (this) {
        is ClientResult.Ok -> onOk(value)
        is ClientResult.Failure -> onFailure(message)
    }
}

data class ClientTokens(val accessToken: String, val refreshToken: String)

data class ClientAccountSession(
    val userId: String,
    val role: String,
    val status: String,
    val customerId: String?,
    val agencyId: String?,
    val lockedUntil: String?,
)

data class CustomerProfile(
    val id: String,
    val phoneNumber: String,
    val firstName: String,
    val lastName: String,
    val address: String?,
    val city: String?,
    val status: String,
) {
    val fullName: String get() = "$firstName $lastName".trim()
}

data class DeviceTermsSnapshot(
    val device: String?,
    val imei: String?,
    val penaltyRatePerDay: BigDecimal?,
    val graceDays: Int?,
    val lockAfterDaysOverdue: Int?,
    val remoteLockAccepted: Boolean?,
) {
    val deviceName: String?
        get() = device?.takeIf { it.isNotBlank() }
}

/** `status` : "active", "closed" ou "breached" (enum `contract_status`). */
data class ContractSummary(
    val id: String,
    val loanApplicationId: String,
    val version: Int,
    val contractNumber: String,
    val status: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val interestRate: BigDecimal,
    val totalPayable: BigDecimal,
    val terms: DeviceTermsSnapshot?,
)

data class ClientLoanApplication(
    val id: String,
    val inventoryItemId: String,
    val totalPrice: BigDecimal,
    val downPayment: BigDecimal,
    val financedAmount: BigDecimal,
    val processingFee: BigDecimal,
    val interestAmount: BigDecimal,
    val installmentCount: Int,
    val durationDays: Int,
    val installmentFrequency: String,
    val status: String,
)

enum class InstallmentStatus(val wire: String) {
    PENDING("pending"),
    PARTIAL("partial"),
    PAID("paid"),
    OVERDUE("overdue");

    companion object {
        fun fromWire(value: String): InstallmentStatus =
            entries.firstOrNull { it.wire == value } ?: error("repayment_status inconnu : $value")
    }
}

data class Installment(
    val id: String,
    val number: Int,
    val dueDate: LocalDate,
    val amountDue: BigDecimal,
    val amountPaid: BigDecimal,
    val interestFeeDue: BigDecimal,
    val principalDue: BigDecimal,
    val interestFeePaid: BigDecimal,
    val principalPaid: BigDecimal,
    val status: InstallmentStatus,
) {
    val remaining: BigDecimal get() = (amountDue - amountPaid).max(BigDecimal.ZERO)
}

/** `method` : mpesa, airtel_money, orange_money ou cash. `status` : success, failed ou pending. */
data class PaymentRecord(
    val id: String,
    val externalTransactionId: String,
    val amount: BigDecimal,
    val method: String,
    val status: String,
    val createdAt: Instant,
)

data class PenaltyRecord(
    val id: String,
    val installmentId: String?,
    val accruedAmount: BigDecimal,
    val paidAmount: BigDecimal,
    val waivedAmount: BigDecimal,
    val lastAccruedOn: LocalDate?,
) {
    val remaining: BigDecimal
        get() = (accruedAmount - paidAmount - waivedAmount).max(BigDecimal.ZERO)
}

/** Réponse de l'action `contract_status` (montants en USD). */
data class ContractStatus(
    val currency: String,
    val contractStatus: String,
    val deviceState: String?,
    val statusColor: String?,
    val lockReason: String?,
    val lockProvider: String?,
    val overdueDays: Int,
    val penaltyOutstanding: BigDecimal,
    val totalOutstanding: BigDecimal,
    val openTask: String?,
)

data class MerchantAccount(
    val provider: String,
    val merchantNumber: String,
    val displayName: String,
    val active: Boolean,
)

data class ClientCreditPolicy(
    val downPaymentMinPct: BigDecimal,
    val downPaymentMaxPct: BigDecimal,
    val allowedDurations: List<Int>,
    val processingFeeRate: BigDecimal,
    val interestRatePer30Days: BigDecimal,
    val penaltyRatePerDay: BigDecimal,
    val graceDays: Int,
    val lockAfterDaysOverdue: Int,
    val penaltyCapRate: BigDecimal,
)

data class CatalogueItem(
    val id: String,
    val brand: String,
    val model: String,
    val color: String?,
    val retailPrice: BigDecimal,
    val minDownPaymentPct: BigDecimal?,
)

sealed class CatalogueFetchResult {
    data class Items(val items: List<CatalogueItem>) : CatalogueFetchResult()
    data class AccessRestricted(val reason: String) : CatalogueFetchResult()
}

data class AgencyInfo(
    val id: String,
    val name: String,
    val region: String,
)

data class ClosureDocument(
    val id: String,
    val docType: String,
    val documentNumber: String,
    val status: String,
    val documentPath: String?,
)

data class DeviceReportPayload(
    val imei: String?,
    val widevineIdHash: String?,
    val simHash: String?,
    val deviceModel: String,
    val androidVersion: String,
    val appVersion: String,
    val isDeviceOwner: Boolean,
    val factoryResetBlocked: Boolean,
    val uninstallBlocked: Boolean,
    val userControlBlocked: Boolean,
    val frpEnabled: Boolean,
    val usbDebugging: Boolean,
    val developerOptions: Boolean,
    val unknownSources: Boolean,
    val rooted: Boolean,
    val bootloaderLocked: Boolean?,
    val verifiedBootState: String?,
    val mdmCompliant: Boolean,
)

data class DeviceReportResult(
    val matched: Boolean,
    val managedDeviceId: String?,
    val contractId: String?,
    val state: String?,
    val hardViolations: List<String>,
    val softViolations: List<String>,
)

data class HardwareLockLookupResult(
    val matched: Boolean,
    val contractId: String?,
    val contractNumber: String?,
    val deviceName: String?,
    val imeiMasked: String?,
    val deviceState: String?,
    val lockReason: String?,
    val lockProvider: String?,
    val overdueDays: Int,
    val penaltyOutstanding: BigDecimal,
    val totalOutstanding: BigDecimal,
)

