package cd.ctm.client.mdm

import android.content.Context
import android.content.SharedPreferences
import cd.ctm.client.data.openEncryptedPrefs
import com.ctm.credit.client.ContractStatus
import com.ctm.credit.client.ContractSummary
import com.ctm.credit.client.DeviceTermsSnapshot
import com.ctm.credit.client.contract.ContractDetail
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

data class OfflineLockSnapshot(
    val contractId: String,
    val contractNumber: String,
    val deviceName: String?,
    val imei: String?,
    val deviceState: String,
    val lockReason: String?,
    val lockProvider: String?,
    val overdueDays: Int,
    val totalOutstanding: BigDecimal,
    val penaltyOutstanding: BigDecimal,
    val totalPayable: BigDecimal,
    val nextDueDate: LocalDate?,
    val graceDays: Int?,
    val lockAfterDaysOverdue: Int?,
    val remoteLockAccepted: Boolean?,
    val updatedAtIso: String,
    val temporaryUnlockUntilEpochSec: Long?,
) {
    fun isEffectivelyLocked(nowEpochSec: Long = Instant.now().epochSecond): Boolean {
        if (deviceState != "locked") return false
        val tempUntil = temporaryUnlockUntilEpochSec ?: return true
        return nowEpochSec >= tempUntil
    }

    fun toContractDetail(): ContractDetail {
        val today = LocalDate.now()
        val summary = ContractSummary(
            id = contractId,
            loanApplicationId = "",
            version = 1,
            contractNumber = contractNumber,
            status = "active",
            startDate = today,
            endDate = nextDueDate ?: today,
            interestRate = BigDecimal.ZERO,
            totalPayable = totalPayable,
            terms = DeviceTermsSnapshot(
                device = deviceName,
                imei = imei,
                penaltyRatePerDay = null,
                graceDays = graceDays,
                lockAfterDaysOverdue = lockAfterDaysOverdue,
                remoteLockAccepted = remoteLockAccepted,
            ),
        )
        return ContractDetail(
            profile = null,
            contract = summary,
            allContracts = listOf(summary),
            status = ContractStatus(
                currency = "USD",
                contractStatus = "active",
                deviceState = deviceState,
                statusColor = "#C0392B",
                lockReason = lockReason,
                lockProvider = lockProvider,
                overdueDays = overdueDays,
                penaltyOutstanding = penaltyOutstanding,
                totalOutstanding = totalOutstanding,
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
 * Stockage chiffré local du dernier état de verrouillage confirmé par le serveur.
 * Permet de maintenir l'écran de verrouillage au redémarrage du téléphone même sans connexion Internet.
 */
class OfflineLockStateStore(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(openEncryptedPrefs(context.applicationContext, PREFS_FILE))

    fun syncFromServer(detail: ContractDetail) {
        val state = detail.status.deviceState
            ?: if (detail.contract.status == "closed") "released" else "unlocked"
        if (state != "locked") {
            clear()
            return
        }
        val nextDue = detail.nextInstallment?.dueDate
            ?: detail.schedule.firstOrNull()?.dueDate
        val existingTemp = prefs.getLong(KEY_TEMP_UNLOCK_UNTIL, 0L).takeIf { it > 0L }

        prefs.edit()
            .putBoolean(KEY_LOCKED, true)
            .putString(KEY_CONTRACT_ID, detail.contract.id)
            .putString(KEY_CONTRACT_NUMBER, detail.contract.contractNumber)
            .putString(KEY_DEVICE_NAME, detail.contract.terms?.deviceName)
            .putString(KEY_IMEI, detail.contract.terms?.imei)
            .putString(KEY_DEVICE_STATE, state)
            .putString(KEY_LOCK_REASON, detail.status.lockReason)
            .putString(KEY_LOCK_PROVIDER, detail.status.lockProvider)
            .putInt(KEY_OVERDUE_DAYS, detail.status.overdueDays)
            .putString(KEY_TOTAL_OUTSTANDING, detail.status.totalOutstanding.toPlainString())
            .putString(KEY_PENALTY_OUTSTANDING, detail.status.penaltyOutstanding.toPlainString())
            .putString(KEY_TOTAL_PAYABLE, detail.contract.totalPayable.toPlainString())
            .putString(KEY_NEXT_DUE, nextDue?.toString())
            .putInt(KEY_GRACE_DAYS, detail.contract.terms?.graceDays ?: -1)
            .putInt(KEY_LOCK_AFTER_DAYS, detail.contract.terms?.lockAfterDaysOverdue ?: -1)
            .putBoolean(KEY_REMOTE_LOCK_ACCEPTED, detail.contract.terms?.remoteLockAccepted == true)
            .putString(KEY_UPDATED_AT, Instant.now().toString())
            .apply {
                if (existingTemp != null) putLong(KEY_TEMP_UNLOCK_UNTIL, existingTemp)
            }
            .apply()
    }

    fun grantTemporaryUnlock(untilEpochSec: Long) {
        if (!prefs.getBoolean(KEY_LOCKED, false)) return
        prefs.edit().putLong(KEY_TEMP_UNLOCK_UNTIL, untilEpochSec).apply()
    }

    fun loadLockedSnapshot(nowEpochSec: Long = Instant.now().epochSecond): OfflineLockSnapshot? {
        if (!prefs.getBoolean(KEY_LOCKED, false)) return null
        val contractId = prefs.getString(KEY_CONTRACT_ID, null) ?: return null
        val contractNumber = prefs.getString(KEY_CONTRACT_NUMBER, null) ?: return null
        val tempUntil = prefs.getLong(KEY_TEMP_UNLOCK_UNTIL, 0L).takeIf { it > 0L }
        val snap = OfflineLockSnapshot(
            contractId = contractId,
            contractNumber = contractNumber,
            deviceName = prefs.getString(KEY_DEVICE_NAME, null),
            imei = prefs.getString(KEY_IMEI, null),
            deviceState = prefs.getString(KEY_DEVICE_STATE, "locked") ?: "locked",
            lockReason = prefs.getString(KEY_LOCK_REASON, null),
            lockProvider = prefs.getString(KEY_LOCK_PROVIDER, null),
            overdueDays = prefs.getInt(KEY_OVERDUE_DAYS, 0),
            totalOutstanding = prefs.getString(KEY_TOTAL_OUTSTANDING, "0")?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            penaltyOutstanding = prefs.getString(KEY_PENALTY_OUTSTANDING, "0")?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            totalPayable = prefs.getString(KEY_TOTAL_PAYABLE, "0")?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            nextDueDate = prefs.getString(KEY_NEXT_DUE, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            graceDays = prefs.getInt(KEY_GRACE_DAYS, -1).takeIf { it >= 0 },
            lockAfterDaysOverdue = prefs.getInt(KEY_LOCK_AFTER_DAYS, -1).takeIf { it >= 0 },
            remoteLockAccepted = prefs.getBoolean(KEY_REMOTE_LOCK_ACCEPTED, true),
            updatedAtIso = prefs.getString(KEY_UPDATED_AT, "") ?: "",
            temporaryUnlockUntilEpochSec = tempUntil,
        )
        return if (snap.isEffectivelyLocked(nowEpochSec)) snap else null
    }

    fun isLocked(nowEpochSec: Long = Instant.now().epochSecond): Boolean =
        loadLockedSnapshot(nowEpochSec) != null

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val PREFS_FILE = "ctm_client_offline_lock_prefs"
        private const val KEY_LOCKED = "is_locked"
        private const val KEY_CONTRACT_ID = "contract_id"
        private const val KEY_CONTRACT_NUMBER = "contract_number"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_IMEI = "imei"
        private const val KEY_DEVICE_STATE = "device_state"
        private const val KEY_LOCK_REASON = "lock_reason"
        private const val KEY_LOCK_PROVIDER = "lock_provider"
        private const val KEY_OVERDUE_DAYS = "overdue_days"
        private const val KEY_TOTAL_OUTSTANDING = "total_outstanding"
        private const val KEY_PENALTY_OUTSTANDING = "penalty_outstanding"
        private const val KEY_TOTAL_PAYABLE = "total_payable"
        private const val KEY_NEXT_DUE = "next_due"
        private const val KEY_GRACE_DAYS = "grace_days"
        private const val KEY_LOCK_AFTER_DAYS = "lock_after_days"
        private const val KEY_REMOTE_LOCK_ACCEPTED = "remote_lock_accepted"
        private const val KEY_UPDATED_AT = "updated_at"
        private const val KEY_TEMP_UNLOCK_UNTIL = "temp_unlock_until"
    }
}
