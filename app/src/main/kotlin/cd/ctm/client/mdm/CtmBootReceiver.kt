package cd.ctm.client.mdm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cd.ctm.client.data.ReminderPreferences
import cd.ctm.client.notifications.InstallmentReminderWorker
import cd.ctm.client.ui.MainActivity

/**
 * Récepteur de démarrage système (`BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED`) :
 * - réapplique immédiatement les restrictions Device Owner si provisionné ;
 * - relance l'application sur l'écran de verrouillage `DeviceLockScreen` si l'appareil était verrouillé ;
 * - replanifie les rappels d'échéance et le heartbeat de conformité MDM.
 */
class CtmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }
        val appContext = context.applicationContext
        val ownerManager = CtmDeviceOwnerManager(appContext)
        val lockStore = OfflineLockStateStore(appContext)

        val lockedSnap = lockStore.loadLockedSnapshot()
        if (ownerManager.inspect().isDeviceOwner) {
            ownerManager.applyActiveFinancingPolicies(allowLockTask = lockedSnap != null)
        }

        if (action == Intent.ACTION_BOOT_COMPLETED) {
            if (ReminderPreferences(appContext).load().enabled) {
                InstallmentReminderWorker.schedule(appContext)
            }
            DeviceHeartbeatWorker.schedule(appContext)
        }

        if (lockedSnap != null) {
            ownerManager.logs.append(
                "BOOT_LOCK",
                "Redémarrage détecté sur contrat verrouillé (${lockedSnap.contractNumber}) · relance écran CTM",
            )
            val launch = Intent(appContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_BOOT_LOCKED, true)
            }
            runCatching { appContext.startActivity(launch) }
        }
    }

    companion object {
        const val EXTRA_BOOT_LOCKED = "ctm_boot_locked"
    }
}
