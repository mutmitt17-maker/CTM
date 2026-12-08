package cd.ctm.client.mdm

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.ctm.credit.client.ContractStatus
import com.ctm.credit.client.ContractSummary
import com.ctm.credit.client.DeviceTermsSnapshot
import com.ctm.credit.client.HardwareLockLookupResult
import com.ctm.credit.client.contract.ContractDetail
import java.math.BigDecimal
import java.time.LocalDate

data class DirectBootDeviceState(
    val isEnrolled: Boolean = false,
    val isLocked: Boolean = false,
    val enforceDebuggingBlock: Boolean = false,
    val contractId: String? = null,
    val contractNumber: String? = null,
    val deviceName: String? = null,
    val imeiMasked: String? = null,
    val deviceState: String? = null,
    val lockReason: String? = null,
    val lockProvider: String? = null,
    val overdueDays: Int = 0,
    val penaltyOutstanding: String? = null,
    val totalOutstanding: String? = null,
    val widevineIdHash: String? = null,
) {
    fun toContractDetailFallback(): ContractDetail? {
        if (!isLocked) return null
        val number = contractNumber ?: return null
        val today = LocalDate.now()
        val summary = ContractSummary(
            id = contractId ?: number,
            loanApplicationId = "",
            version = 1,
            contractNumber = number,
            status = "active",
            startDate = today,
            endDate = today,
            interestRate = BigDecimal.ZERO,
            totalPayable = totalOutstanding?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            terms = DeviceTermsSnapshot(
                device = deviceName,
                imei = imeiMasked,
                penaltyRatePerDay = null,
                graceDays = null,
                lockAfterDaysOverdue = null,
                remoteLockAccepted = true,
            ),
        )
        return ContractDetail(
            profile = null,
            contract = summary,
            allContracts = listOf(summary),
            status = ContractStatus(
                currency = "USD",
                contractStatus = "active",
                deviceState = deviceState ?: "locked",
                statusColor = "#C0392B",
                lockReason = lockReason,
                lockProvider = lockProvider,
                overdueDays = overdueDays,
                penaltyOutstanding = penaltyOutstanding?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                totalOutstanding = totalOutstanding?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                openTask = null,
            ),
            schedule = emptyList(),
            payments = emptyList(),
            penalties = emptyList(),
            closureDocuments = emptyList(),
        )
    }
}

/**
 * Stockage minimal compatible Direct Boot (`createDeviceProtectedStorageContext`).
 *
 * Contrairement à `EncryptedSharedPreferences`, ce stockage reste lisible avant le premier
 * déverrouillage de l'écran (`LOCKED_BOOT_COMPLETED`) afin que `CtmBootReceiver` puisse
 * réappliquer immédiatement les politiques Device Owner et bloquer le débogage USB dès le démarrage.
 */
class DeviceProtectedStateStore(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(openDeviceProtectedPrefs(context.applicationContext))

    fun load(): DirectBootDeviceState = DirectBootDeviceState(
        isEnrolled = prefs.getBoolean(KEY_ENROLLED, false),
        isLocked = prefs.getBoolean(KEY_LOCKED, false),
        enforceDebuggingBlock = prefs.getBoolean(KEY_ENFORCE_DEBUGGING, false),
        contractId = prefs.getString(KEY_CONTRACT_ID, null),
        contractNumber = prefs.getString(KEY_CONTRACT_NUMBER, null),
        deviceName = prefs.getString(KEY_DEVICE_NAME, null),
        imeiMasked = prefs.getString(KEY_IMEI_MASKED, null),
        deviceState = prefs.getString(KEY_DEVICE_STATE, null),
        lockReason = prefs.getString(KEY_LOCK_REASON, null),
        lockProvider = prefs.getString(KEY_LOCK_PROVIDER, null),
        overdueDays = prefs.getInt(KEY_OVERDUE_DAYS, 0),
        penaltyOutstanding = prefs.getString(KEY_PENALTY_OUTSTANDING, null),
        totalOutstanding = prefs.getString(KEY_TOTAL_OUTSTANDING, null),
        widevineIdHash = prefs.getString(KEY_WIDEVINE_HASH, null),
    )

    fun syncFromContract(detail: ContractDetail) {
        val deviceState = detail.status.deviceState
            ?: if (detail.contract.status == "closed") "released" else "unlocked"
        if (deviceState == "released") {
            clearContractState()
            return
        }
        prefs.edit()
            .putBoolean(KEY_ENROLLED, true)
            .putBoolean(KEY_LOCKED, deviceState == "locked")
            .putBoolean(KEY_ENFORCE_DEBUGGING, true)
            .putString(KEY_CONTRACT_ID, detail.contract.id)
            .putString(KEY_CONTRACT_NUMBER, detail.contract.contractNumber)
            .putString(KEY_DEVICE_NAME, detail.contract.terms?.deviceName)
            .putString(KEY_IMEI_MASKED, detail.contract.terms?.imei)
            .putString(KEY_DEVICE_STATE, deviceState)
            .putString(KEY_LOCK_REASON, detail.status.lockReason)
            .putString(KEY_LOCK_PROVIDER, detail.status.lockProvider)
            .putInt(KEY_OVERDUE_DAYS, detail.status.overdueDays)
            .putString(KEY_PENALTY_OUTSTANDING, detail.status.penaltyOutstanding.toPlainString())
            .putString(KEY_TOTAL_OUTSTANDING, detail.status.totalOutstanding.toPlainString())
            .apply()
    }

    fun syncFromHardwareLookup(lookup: HardwareLockLookupResult) {
        if (!lookup.matched || lookup.deviceState == "released") return
        val isLocked = lookup.deviceState == "locked"
        prefs.edit()
            .putBoolean(KEY_ENROLLED, true)
            .putBoolean(KEY_LOCKED, isLocked)
            .putBoolean(KEY_ENFORCE_DEBUGGING, true)
            .putString(KEY_CONTRACT_ID, lookup.contractId)
            .putString(KEY_CONTRACT_NUMBER, lookup.contractNumber)
            .putString(KEY_DEVICE_NAME, lookup.deviceName)
            .putString(KEY_IMEI_MASKED, lookup.imeiMasked)
            .putString(KEY_DEVICE_STATE, lookup.deviceState)
            .putString(KEY_LOCK_REASON, lookup.lockReason)
            .putString(KEY_LOCK_PROVIDER, lookup.lockProvider)
            .putInt(KEY_OVERDUE_DAYS, lookup.overdueDays)
            .putString(KEY_PENALTY_OUTSTANDING, lookup.penaltyOutstanding.toPlainString())
            .putString(KEY_TOTAL_OUTSTANDING, lookup.totalOutstanding.toPlainString())
            .apply()
    }

    fun saveWidevineIdHash(hash: String) {
        if (hash.isBlank()) return
        prefs.edit().putString(KEY_WIDEVINE_HASH, hash).apply()
    }

    fun clearContractState() {
        val widevine = prefs.getString(KEY_WIDEVINE_HASH, null)
        prefs.edit()
            .clear()
            .apply {
                if (!widevine.isNullOrBlank()) putString(KEY_WIDEVINE_HASH, widevine)
            }
            .apply()
    }

    companion object {
        private const val PREFS_FILE = "ctm_direct_boot_state"
        private const val KEY_ENROLLED = "is_enrolled"
        private const val KEY_LOCKED = "is_locked"
        private const val KEY_ENFORCE_DEBUGGING = "enforce_debugging_block"
        private const val KEY_CONTRACT_ID = "contract_id"
        private const val KEY_CONTRACT_NUMBER = "contract_number"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_IMEI_MASKED = "imei_masked"
        private const val KEY_DEVICE_STATE = "device_state"
        private const val KEY_LOCK_REASON = "lock_reason"
        private const val KEY_LOCK_PROVIDER = "lock_provider"
        private const val KEY_OVERDUE_DAYS = "overdue_days"
        private const val KEY_PENALTY_OUTSTANDING = "penalty_outstanding"
        private const val KEY_TOTAL_OUTSTANDING = "total_outstanding"
        private const val KEY_WIDEVINE_HASH = "widevine_id_hash"

        fun openDeviceProtectedPrefs(context: Context): SharedPreferences {
            val storageContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { context.createDeviceProtectedStorageContext() }.getOrDefault(context)
            } else {
                context
            }
            return storageContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
        }
    }
}
