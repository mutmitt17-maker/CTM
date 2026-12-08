package cd.ctm.client.mdm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import cd.ctm.client.data.ReminderPreferences
import cd.ctm.client.notifications.InstallmentReminderWorker
import cd.ctm.client.ui.MainActivity

/**
 * Récepteur de démarrage système (`BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`,
 * `QUICKBOOT_POWERON` et `MY_PACKAGE_REPLACED`) compatible Direct Boot :
 * - lit d'abord l'état minimal en Device Protected Storage (`DeviceProtectedStateStore`) ;
 * - réapplique immédiatement les restrictions Device Owner (y compris `DISALLOW_DEBUGGING_FEATURES`
 *   si un contrat est actif) ;
 * - relance `MainActivity` si l'appareil était verrouillé ;
 * - replanifie les rappels d'échéance et le heartbeat réseau dès que le stockage utilisateur est déverrouillé.
 */
class CtmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) {
            return
        }
        val appContext = context.applicationContext
        val ownerManager = CtmDeviceOwnerManager(appContext)
        val protectedState = runCatching { DeviceProtectedStateStore(appContext).load() }
            .getOrDefault(DirectBootDeviceState())

        val isUserUnlocked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                appContext.getSystemService(UserManager::class.java)?.isUserUnlocked == true
            }.getOrDefault(action != Intent.ACTION_LOCKED_BOOT_COMPLETED)
        } else {
            true
        }

        val lockedSnap = if (isUserUnlocked) {
            runCatching { OfflineLockStateStore(appContext).loadLockedSnapshot() }.getOrNull()
        } else {
            null
        }

        val isLocked = protectedState.isLocked || lockedSnap != null
        val enforceDebuggingBlock = protectedState.enforceDebuggingBlock || protectedState.isEnrolled || isLocked

        if (ownerManager.inspect().isDeviceOwner) {
            ownerManager.applyActiveFinancingPolicies(
                allowLockTask = isLocked,
                enforceDebuggingBlock = enforceDebuggingBlock,
            )
        }

        if (isUserUnlocked && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            if (runCatching { ReminderPreferences(appContext).load().enabled }.getOrDefault(false)) {
                InstallmentReminderWorker.schedule(appContext)
            }
            DeviceHeartbeatWorker.schedule(appContext)
        }

        if (isLocked) {
            val contractRef = lockedSnap?.contractNumber ?: protectedState.contractNumber ?: "CTM"
            runCatching {
                ownerManager.logs.append(
                    "BOOT_LOCK",
                    "Démarrage ($action) détecté sur contrat verrouillé ($contractRef) · relance écran CTM",
                )
            }
            val launch = Intent(appContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_BOOT_LOCKED, true)
            }
            runCatching { appContext.startActivity(launch) }
        }
    }

    companion object {
        const val EXTRA_BOOT_LOCKED = "ctm_boot_locked"
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
