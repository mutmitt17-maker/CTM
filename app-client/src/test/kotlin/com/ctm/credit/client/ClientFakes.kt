package com.ctm.credit.client

import com.ctm.credit.security.TokenStore
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

class FakeClientTokenStore : TokenStore {
    var access: String? = null
    var refresh: String? = null

    override fun accessToken(): String? = access
    override fun refreshToken(): String? = refresh

    override fun save(accessToken: String, refreshToken: String) {
        access = accessToken
        refresh = refreshToken
    }

    override fun clear() {
        access = null
        refresh = null
    }
}

class FakeClientApi : ClientApi {
    var otpSendResult: ClientResult<Unit> = ClientResult.Ok(Unit)
    var otpVerifyResult: ClientResult<ClientTokens> = ClientResult.Ok(ClientTokens("acc-1", "ref-1"))
    var meResult: ClientResult<ClientAccountSession> = ClientResult.Ok(
        ClientAccountSession(
            userId = "user-1",
            role = "client",
            status = "active",
            customerId = "cust-1",
            agencyId = "ag-1",
            lockedUntil = null,
        ),
    )
    var profileResult: ClientResult<CustomerProfile?> = ClientResult.Ok(
        CustomerProfile(
            id = "cust-1",
            phoneNumber = "+243812345678",
            firstName = "Chantal",
            lastName = "Mbuyi",
            address = "12 Av. Lumumba",
            city = "Kinshasa",
            status = "active",
        ),
    )
    var contractsResult: ClientResult<List<ContractSummary>> = ClientResult.Ok(emptyList())
    var applicationsResult: ClientResult<List<ClientLoanApplication>> = ClientResult.Ok(emptyList())
    var scheduleById: MutableMap<String, ClientResult<List<Installment>>> = mutableMapOf()
    var paymentsById: MutableMap<String, ClientResult<List<PaymentRecord>>> = mutableMapOf()
    var penaltiesById: MutableMap<String, ClientResult<List<PenaltyRecord>>> = mutableMapOf()
    var statusById: MutableMap<String, ClientResult<ContractStatus>> = mutableMapOf()
    var merchantsResult: ClientResult<List<MerchantAccount>> = ClientResult.Ok(emptyList())
    var policyResult: ClientResult<ClientCreditPolicy?> = ClientResult.Ok(defaultPolicy())
    var catalogueResult: ClientResult<CatalogueFetchResult> =
        ClientResult.Ok(CatalogueFetchResult.AccessRestricted("RLS restreint"))
    var agenciesResult: ClientResult<List<AgencyInfo>> = ClientResult.Ok(
        listOf(AgencyInfo("ag-1", "Agence Gombe", "Kinshasa")),
    )
    var closureDocsById: MutableMap<String, ClientResult<List<ClosureDocument>>> = mutableMapOf()

    var lastRequestedPhone: String? = null

    override suspend fun requestOtp(phone: String): ClientResult<Unit> {
        lastRequestedPhone = phone
        return otpSendResult
    }

    override suspend fun verifyOtp(phone: String, code: String): ClientResult<ClientTokens> = otpVerifyResult
    override suspend fun me(): ClientResult<ClientAccountSession> = meResult
    override suspend fun myProfile(): ClientResult<CustomerProfile?> = profileResult
    override suspend fun myContracts(): ClientResult<List<ContractSummary>> = contractsResult
    override suspend fun myApplications(): ClientResult<List<ClientLoanApplication>> = applicationsResult
    override suspend fun schedule(contractId: String): ClientResult<List<Installment>> =
        scheduleById[contractId] ?: ClientResult.Ok(emptyList())
    override suspend fun payments(contractId: String): ClientResult<List<PaymentRecord>> =
        paymentsById[contractId] ?: ClientResult.Ok(emptyList())
    override suspend fun penalties(contractId: String): ClientResult<List<PenaltyRecord>> =
        penaltiesById[contractId] ?: ClientResult.Ok(emptyList())
    override suspend fun contractStatus(contractId: String): ClientResult<ContractStatus> =
        statusById[contractId] ?: ClientResult.Failure("Statut non configuré")
    override suspend fun merchantAccounts(): ClientResult<List<MerchantAccount>> = merchantsResult
    override suspend fun creditPolicy(): ClientResult<ClientCreditPolicy?> = policyResult
    override suspend fun catalogueItems(): ClientResult<CatalogueFetchResult> = catalogueResult
    override suspend fun agencies(): ClientResult<List<AgencyInfo>> = agenciesResult
    override suspend fun closureDocuments(contractId: String): ClientResult<List<ClosureDocument>> =
        closureDocsById[contractId] ?: ClientResult.Ok(emptyList())

    var lastSubmittedReport: DeviceReportPayload? = null
    var deviceReportResult: ClientResult<DeviceReportResult> = ClientResult.Ok(
        DeviceReportResult(
            matched = true,
            managedDeviceId = "md-1",
            contractId = "c-1",
            state = "unlocked",
            hardViolations = emptyList(),
            softViolations = emptyList(),
        ),
    )
    var hardwareLookupResult: ClientResult<HardwareLockLookupResult> = ClientResult.Ok(
        HardwareLockLookupResult(
            matched = false,
            contractId = null,
            contractNumber = null,
            deviceName = null,
            imeiMasked = null,
            deviceState = null,
            lockReason = null,
            lockProvider = null,
            overdueDays = 0,
            penaltyOutstanding = BigDecimal.ZERO,
            totalOutstanding = BigDecimal.ZERO,
        ),
    )

    override suspend fun submitDeviceReport(report: DeviceReportPayload): ClientResult<DeviceReportResult> {
        lastSubmittedReport = report
        return deviceReportResult
    }

    override suspend fun lookupDeviceLockByHardware(
        widevineIdHash: String?,
        imei: String?,
    ): ClientResult<HardwareLockLookupResult> = hardwareLookupResult

    companion object {
        fun defaultPolicy() = ClientCreditPolicy(
            downPaymentMinPct = BigDecimal("20"),
            downPaymentMaxPct = BigDecimal("50"),
            allowedDurations = listOf(30, 60, 90, 120, 180),
            processingFeeRate = BigDecimal("0.03"),
            interestRatePer30Days = BigDecimal("0.06"),
            penaltyRatePerDay = BigDecimal("0.01"),
            graceDays = 2,
            lockAfterDaysOverdue = 3,
            penaltyCapRate = BigDecimal("1.0"),
        )

        fun sampleContract(id: String = "c-1", status: String = "active") = ContractSummary(
            id = id,
            loanApplicationId = "app-1",
            version = 1,
            contractNumber = "CT-2026-000042",
            status = status,
            startDate = LocalDate.of(2026, 3, 1),
            endDate = LocalDate.of(2026, 5, 30),
            interestRate = BigDecimal("0.0600"),
            totalPayable = BigDecimal("140.00"),
            terms = DeviceTermsSnapshot(
                device = "Samsung Galaxy A15",
                imei = "490154203237518",
                penaltyRatePerDay = BigDecimal("0.01"),
                graceDays = 2,
                lockAfterDaysOverdue = 3,
                remoteLockAccepted = true,
            ),
        )

        fun sampleStatus(
            deviceState: String? = "unlocked",
            penalty: String = "0.00",
            total: String = "90.00",
        ) = ContractStatus(
            currency = "USD",
            contractStatus = "active",
            deviceState = deviceState,
            statusColor = "#27AE60",
            lockReason = if (deviceState == "locked") "Retard supérieur à 3 jours" else null,
            lockProvider = "android_enterprise",
            overdueDays = if (deviceState == "locked") 4 else 0,
            penaltyOutstanding = BigDecimal(penalty),
            totalOutstanding = BigDecimal(total),
            openTask = null,
        )

        fun sampleInstallment(
            number: Int,
            dueDate: LocalDate,
            due: String = "46.67",
            paid: String = "0.00",
            status: InstallmentStatus = InstallmentStatus.PENDING,
        ) = Installment(
            id = "inst-$number",
            number = number,
            dueDate = dueDate,
            amountDue = BigDecimal(due),
            amountPaid = BigDecimal(paid),
            interestFeeDue = BigDecimal("6.67"),
            principalDue = BigDecimal("40.00"),
            interestFeePaid = BigDecimal.ZERO,
            principalPaid = BigDecimal.ZERO,
            status = status,
        )

        fun samplePayment(id: String = "pay-1", amount: String = "46.67") = PaymentRecord(
            id = id,
            externalTransactionId = "MP-88991",
            amount = BigDecimal(amount),
            method = "mpesa",
            status = "success",
            createdAt = Instant.parse("2026-04-01T10:15:00Z"),
        )
    }
}
