package cd.ctm.client.data

import android.content.Context
import android.content.SharedPreferences
import com.ctm.credit.client.contract.ContractDetail
import java.time.LocalDate

/**
 * Préférences locales des rappels d'échéance + cache minimal de la prochaine échéance
 * pour permettre à WorkManager d'alerter le client même avant reconnexion réseau.
 */
class ReminderPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("ctm_client_reminders", Context.MODE_PRIVATE)

    data class Snapshot(
        val enabled: Boolean,
        val leadDays: Int,
        val contractNumber: String?,
        val nextDueDate: LocalDate?,
        val nextAmountRemaining: String?,
        val isOverdue: Boolean,
        val lastNotifiedDate: String?,
    )

    fun load(): Snapshot {
        val dateStr = prefs.getString(KEY_NEXT_DUE_DATE, null)
        val parsedDate = dateStr?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return Snapshot(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            leadDays = prefs.getInt(KEY_LEAD_DAYS, 1).coerceIn(0, 3),
            contractNumber = prefs.getString(KEY_CONTRACT_NUMBER, null),
            nextDueDate = parsedDate,
            nextAmountRemaining = prefs.getString(KEY_NEXT_AMOUNT, null),
            isOverdue = prefs.getBoolean(KEY_IS_OVERDUE, false),
            lastNotifiedDate = prefs.getString(KEY_LAST_NOTIFIED_DAY, null),
        )
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setLeadDays(days: Int) {
        prefs.edit().putInt(KEY_LEAD_DAYS, days.coerceIn(0, 3)).apply()
    }

    fun updateFromContract(detail: ContractDetail) {
        val next = detail.nextInstallment
        val editor = prefs.edit()
        if (next == null || detail.contract.status == "closed") {
            editor.remove(KEY_CONTRACT_NUMBER)
                .remove(KEY_NEXT_DUE_DATE)
                .remove(KEY_NEXT_AMOUNT)
                .putBoolean(KEY_IS_OVERDUE, false)
        } else {
            val overdue = detail.overdueInstallmentsCount > 0 || detail.status.overdueDays > 0
            editor.putString(KEY_CONTRACT_NUMBER, detail.contract.contractNumber)
                .putString(KEY_NEXT_DUE_DATE, next.dueDate.toString())
                .putString(KEY_NEXT_AMOUNT, "${next.remaining.toPlainString()} USD")
                .putBoolean(KEY_IS_OVERDUE, overdue)
        }
        editor.apply()
    }

    fun markNotifiedToday(today: LocalDate) {
        prefs.edit().putString(KEY_LAST_NOTIFIED_DAY, today.toString()).apply()
    }

    fun clearContractCache() {
        prefs.edit()
            .remove(KEY_CONTRACT_NUMBER)
            .remove(KEY_NEXT_DUE_DATE)
            .remove(KEY_NEXT_AMOUNT)
            .remove(KEY_IS_OVERDUE)
            .remove(KEY_LAST_NOTIFIED_DAY)
            .apply()
    }

    private companion object {
        const val KEY_ENABLED = "reminders_enabled"
        const val KEY_LEAD_DAYS = "lead_days"
        const val KEY_CONTRACT_NUMBER = "contract_number"
        const val KEY_NEXT_DUE_DATE = "next_due_date"
        const val KEY_NEXT_AMOUNT = "next_amount"
        const val KEY_IS_OVERDUE = "is_overdue"
        const val KEY_LAST_NOTIFIED_DAY = "last_notified_day"
    }
}
