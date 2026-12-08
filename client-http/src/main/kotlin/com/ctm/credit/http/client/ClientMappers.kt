package com.ctm.credit.http.client

import com.ctm.credit.client.AgencyInfo
import com.ctm.credit.client.CatalogueItem
import com.ctm.credit.client.ClientAccountSession
import com.ctm.credit.client.ClientCreditPolicy
import com.ctm.credit.client.ClientLoanApplication
import com.ctm.credit.client.ClientTokens
import com.ctm.credit.client.ClosureDocument
import com.ctm.credit.client.ContractStatus
import com.ctm.credit.client.ContractSummary
import com.ctm.credit.client.CustomerProfile
import com.ctm.credit.client.DeviceReportResult
import com.ctm.credit.client.DeviceTermsSnapshot
import com.ctm.credit.client.HardwareLockLookupResult
import com.ctm.credit.client.Installment
import com.ctm.credit.client.InstallmentStatus
import com.ctm.credit.client.MerchantAccount
import com.ctm.credit.client.PaymentRecord
import com.ctm.credit.client.PenaltyRecord
import com.ctm.credit.network.ApiErrorKind
import com.ctm.credit.network.ApiException
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * Conversion JSON -> modèles métier Client.
 * Tous les montants `numeric` sont lus en [BigDecimal] depuis leur représentation texte JSON (jamais `Double`).
 */
internal object ClientMappers {
    fun toTokens(root: JsonObject): ClientTokens {
        val candidate = root.objOrNull("session") ?: root.objOrNull("data") ?: root
        val access = candidate.strOrNull("access_token")
        val refresh = candidate.strOrNull("refresh_token")
        if (access.isNullOrBlank() || refresh.isNullOrBlank()) {
            throw ApiException(ApiErrorKind.SERVER, "Réponse de session OTP incomplète.")
        }
        return ClientTokens(accessToken = access, refreshToken = refresh)
    }

    fun toSession(obj: JsonObject): ClientAccountSession = ClientAccountSession(
        userId = obj.strOrFail("id"),
        role = obj.strOrFail("role"),
        status = obj.strOrFail("status"),
        customerId = obj.strOrNull("customer_id"),
        agencyId = obj.strOrNull("agency_id"),
        lockedUntil = obj.strOrNull("locked_until"),
    )

    fun toCustomerProfile(obj: JsonObject): CustomerProfile = CustomerProfile(
        id = obj.strOrFail("id"),
        phoneNumber = obj.strOrFail("phone_number"),
        firstName = obj.strOrFail("first_name"),
        lastName = obj.strOrFail("last_name"),
        address = obj.strOrNull("address"),
        city = obj.strOrNull("city"),
        status = obj.strOrNull("status") ?: "active",
    )

    fun toContracts(array: JsonArray): List<ContractSummary> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        val termsObj = obj.objOrNull("terms_snapshot")
        val terms = termsObj?.let { t ->
            DeviceTermsSnapshot(
                device = t.strOrNull("device"),
                imei = t.strOrNull("imei"),
                penaltyRatePerDay = t.decimalOrNull("penalty_rate_per_day"),
                graceDays = t.intOrNull("grace_days"),
                lockAfterDaysOverdue = t.intOrNull("lock_after_days_overdue"),
                remoteLockAccepted = t.boolOrNull("remote_lock_accepted"),
            )
        }
        ContractSummary(
            id = obj.strOrFail("id"),
            loanApplicationId = obj.strOrNull("loan_application_id").orEmpty(),
            version = obj.intOrNull("version") ?: 1,
            contractNumber = obj.strOrFail("contract_number"),
            status = obj.strOrFail("status"),
            startDate = LocalDate.parse(obj.strOrFail("start_date").take(10)),
            endDate = LocalDate.parse(obj.strOrFail("end_date").take(10)),
            interestRate = obj.decimalOrZero("interest_rate"),
            totalPayable = obj.decimalOrFail("total_payable"),
            terms = terms,
        )
    }

    fun toApplications(array: JsonArray): List<ClientLoanApplication> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        ClientLoanApplication(
            id = obj.strOrFail("id"),
            inventoryItemId = obj.strOrNull("inventory_item_id").orEmpty(),
            totalPrice = obj.decimalOrZero("total_price"),
            downPayment = obj.decimalOrZero("down_payment"),
            financedAmount = obj.decimalOrZero("financed_amount"),
            processingFee = obj.decimalOrZero("processing_fee"),
            interestAmount = obj.decimalOrZero("interest_amount"),
            installmentCount = obj.intOrNull("installment_count") ?: 0,
            durationDays = obj.intOrNull("duration_days") ?: 0,
            installmentFrequency = obj.strOrNull("installment_frequency") ?: "monthly",
            status = obj.strOrFail("status"),
        )
    }

    fun toSchedule(array: JsonArray): List<Installment> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        Installment(
            id = obj.strOrNull("id").orEmpty(),
            number = obj.intOrFail("installment_number"),
            dueDate = LocalDate.parse(obj.strOrFail("due_date").take(10)),
            amountDue = obj.decimalOrFail("amount_due"),
            amountPaid = obj.decimalOrZero("amount_paid"),
            interestFeeDue = obj.decimalOrZero("interest_fee_due"),
            principalDue = obj.decimalOrZero("principal_due"),
            interestFeePaid = obj.decimalOrZero("interest_fee_paid"),
            principalPaid = obj.decimalOrZero("principal_paid"),
            status = InstallmentStatus.fromWire(obj.strOrFail("status")),
        )
    }

    fun toPayments(array: JsonArray): List<PaymentRecord> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        PaymentRecord(
            id = obj.strOrFail("id"),
            externalTransactionId = obj.strOrNull("external_transaction_id").orEmpty(),
            amount = obj.decimalOrFail("amount"),
            method = obj.strOrFail("payment_method"),
            status = obj.strOrFail("status"),
            createdAt = Instant.parse(obj.strOrFail("created_at")),
        )
    }

    fun toPenalties(array: JsonArray): List<PenaltyRecord> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        PenaltyRecord(
            id = obj.strOrFail("id"),
            installmentId = obj.strOrNull("installment_id"),
            accruedAmount = obj.decimalOrZero("accrued_amount"),
            paidAmount = obj.decimalOrZero("paid_amount"),
            waivedAmount = obj.decimalOrZero("waived_amount"),
            lastAccruedOn = obj.strOrNull("last_accrued_on")?.take(10)?.let { LocalDate.parse(it) },
        )
    }

    fun toContractStatus(obj: JsonObject): ContractStatus = ContractStatus(
        currency = obj.strOrNull("currency") ?: "USD",
        contractStatus = obj.strOrFail("contract_status"),
        deviceState = obj.strOrNull("device_state"),
        statusColor = obj.strOrNull("status_color"),
        lockReason = obj.strOrNull("lock_reason"),
        lockProvider = obj.strOrNull("lock_provider"),
        overdueDays = obj.intOrNull("overdue_days") ?: 0,
        penaltyOutstanding = obj.decimalOrZero("penalty_outstanding_usd"),
        totalOutstanding = obj.decimalOrZero("total_outstanding_usd"),
        openTask = obj.strOrNull("open_task"),
    )

    fun toMerchantAccounts(array: JsonArray): List<MerchantAccount> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        MerchantAccount(
            provider = obj.strOrFail("provider"),
            merchantNumber = obj.strOrFail("merchant_number"),
            displayName = obj.strOrNull("display_name") ?: obj.strOrFail("provider"),
            active = obj.boolOrNull("active") ?: false,
        )
    }

    fun toCreditPolicy(obj: JsonObject): ClientCreditPolicy = ClientCreditPolicy(
        downPaymentMinPct = obj.decimalOrFail("down_payment_min_pct"),
        downPaymentMaxPct = obj.decimalOrFail("down_payment_max_pct"),
        allowedDurations = obj.intList("allowed_durations"),
        processingFeeRate = obj.decimalOrFail("processing_fee_rate"),
        interestRatePer30Days = obj.decimalOrFail("interest_rate_per_30_days"),
        penaltyRatePerDay = obj.decimalOrFail("penalty_rate_per_day"),
        graceDays = obj.intOrNull("grace_days") ?: 0,
        lockAfterDaysOverdue = obj.intOrNull("lock_after_days_overdue") ?: 0,
        penaltyCapRate = obj.decimalOrZero("penalty_cap_rate"),
    )

    fun toCatalogueItems(array: JsonArray): List<CatalogueItem> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        CatalogueItem(
            id = obj.strOrFail("id"),
            brand = obj.strOrFail("brand"),
            model = obj.strOrFail("model"),
            color = obj.strOrNull("color"),
            retailPrice = obj.decimalOrFail("retail_price"),
            minDownPaymentPct = obj.decimalOrNull("min_down_payment_pct"),
        )
    }

    fun toAgencies(array: JsonArray): List<AgencyInfo> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        AgencyInfo(
            id = obj.strOrFail("id"),
            name = obj.strOrFail("name"),
            region = obj.strOrNull("region").orEmpty(),
        )
    }

    fun toClosureDocuments(array: JsonArray): List<ClosureDocument> = array.mapNotNull { el ->
        val obj = el.asObjOrNull() ?: return@mapNotNull null
        ClosureDocument(
            id = obj.strOrFail("id"),
            docType = obj.strOrFail("doc_type"),
            documentNumber = obj.strOrFail("document_number"),
            status = obj.strOrFail("status"),
            documentPath = obj.strOrNull("document_path"),
        )
    }

    fun toDeviceReportResult(obj: JsonObject): DeviceReportResult {
        val report = obj.objOrNull("report") ?: obj
        return DeviceReportResult(
            matched = obj.boolOrNull("matched") ?: (obj.strOrNull("managed_device_id") != null),
            managedDeviceId = obj.strOrNull("managed_device_id"),
            contractId = obj.strOrNull("contract_id"),
            state = report.strOrNull("state") ?: obj.strOrNull("state"),
            hardViolations = report.strList("hard_violations"),
            softViolations = report.strList("soft_violations"),
        )
    }

    fun toHardwareLockLookupResult(obj: JsonObject): HardwareLockLookupResult = HardwareLockLookupResult(
        matched = obj.boolOrNull("matched") ?: false,
        contractId = obj.strOrNull("contract_id"),
        contractNumber = obj.strOrNull("contract_number"),
        deviceName = obj.strOrNull("device_name"),
        imeiMasked = obj.strOrNull("imei_masked"),
        deviceState = obj.strOrNull("device_state"),
        lockReason = obj.strOrNull("lock_reason"),
        lockProvider = obj.strOrNull("lock_provider"),
        overdueDays = obj.intOrNull("overdue_days") ?: 0,
        penaltyOutstanding = obj.decimalOrZero("penalty_outstanding_usd"),
        totalOutstanding = obj.decimalOrZero("total_outstanding_usd"),
    )
}

private fun JsonElement?.asObjOrNull(): JsonObject? =
    if (this != null && isJsonObject) asJsonObject else null

private fun JsonObject.objOrNull(key: String): JsonObject? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonObject }?.asJsonObject

private fun JsonObject.strOrNull(key: String): String? {
    val e = get(key) ?: return null
    return if (e.isJsonNull || !e.isJsonPrimitive) null else e.asString
}

private fun JsonObject.strOrFail(key: String): String =
    strOrNull(key) ?: throw ApiException(ApiErrorKind.SERVER, "Champ manquant dans la réponse : $key")

private fun JsonObject.intOrNull(key: String): Int? {
    val e = get(key) ?: return null
    if (e.isJsonNull || !e.isJsonPrimitive) return null
    return try {
        e.asString.toBigDecimal().toInt()
    } catch (_: Exception) {
        null
    }
}

private fun JsonObject.intOrFail(key: String): Int =
    intOrNull(key) ?: throw ApiException(ApiErrorKind.SERVER, "Entier manquant : $key")

private fun JsonObject.boolOrNull(key: String): Boolean? {
    val e = get(key) ?: return null
    return if (e.isJsonNull || !e.isJsonPrimitive) null else e.asBoolean
}

private fun JsonObject.decimalOrNull(key: String): BigDecimal? {
    val e = get(key) ?: return null
    if (e.isJsonNull || !e.isJsonPrimitive) return null
    return try {
        BigDecimal(e.asString.trim())
    } catch (_: Exception) {
        throw ApiException(ApiErrorKind.SERVER, "Montant invalide pour $key")
    }
}

private fun JsonObject.decimalOrZero(key: String): BigDecimal =
    decimalOrNull(key) ?: BigDecimal.ZERO

private fun JsonObject.decimalOrFail(key: String): BigDecimal =
    decimalOrNull(key) ?: throw ApiException(ApiErrorKind.SERVER, "Montant manquant : $key")

private fun JsonObject.intList(key: String): List<Int> {
    val arr = get(key)?.takeIf { !it.isJsonNull && it.isJsonArray }?.asJsonArray ?: return emptyList()
    return arr.mapNotNull { el ->
        if (el.isJsonPrimitive) el.asString.toIntOrNull() else null
    }
}

private fun JsonObject.strList(key: String): List<String> {
    val arr = get(key)?.takeIf { !it.isJsonNull && it.isJsonArray }?.asJsonArray ?: return emptyList()
    return arr.mapNotNull { el ->
        if (el.isJsonPrimitive) el.asString else null
    }
}
