package cd.ctm.client.mdm

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cd.ctm.client.CtmClientApplication
import java.util.concurrent.TimeUnit

/**
 * Contrôle périodique de conformité DPC/MDM (toutes les 6 heures via WorkManager).
 * - Réapplique les restrictions Device Owner (y compris `DISALLOW_DEBUGGING_FEATURES` si un contrat est actif) ;
 * - Envoie un rapport réel (`submit_device_report` / `record_device_report`) au serveur Supabase avec IMEI + Widevine ID ;
 * - Vérifie le statut matériel (`device-check`) si le téléphone n'est pas encore connecté (ex. après wipe + réinstallation manuelle).
 */
class DeviceHeartbeatWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ownerManager = CtmDeviceOwnerManager(applicationContext)
        val protectedState = runCatching { DeviceProtectedStateStore(applicationContext).load() }
            .getOrDefault(DirectBootDeviceState())
        val isOfflineLocked = runCatching { OfflineLockStateStore(applicationContext).isLocked() }
            .getOrDefault(protectedState.isLocked)
        val isLocked = isOfflineLocked || protectedState.isLocked
        val enforceDebuggingBlock = protectedState.enforceDebuggingBlock || protectedState.isEnrolled || isLocked

        val snap = ownerManager.inspect()
        if (snap.isDeviceOwner) {
            ownerManager.applyActiveFinancingPolicies(
                allowLockTask = isLocked,
                enforceDebuggingBlock = enforceDebuggingBlock,
            )
        }

        val app = applicationContext as? CtmClientApplication
        var serverSyncNote = "local_only"
        if (app != null) {
            val container = app.container
            if (container.tokens.isLoggedIn()) {
                val synced = runCatching { container.submitDeviceComplianceReport() }.getOrNull()
                if (synced != null) {
                    serverSyncNote = "reported(${synced.state ?: "unmatched"})"
                }
            } else {
                val lookup = runCatching { container.checkHardwareLockStatus() }.getOrNull()
                if (lookup?.matched == true) {
                    serverSyncNote = "hw_lookup(${lookup.deviceState})"
                }
            }
        }

        val compliant = !snap.rootSuspected &&
            (!snap.isDeviceOwner || (snap.factoryResetBlocked && snap.uninstallBlocked))
        ownerManager.logs.append(
            "HEARTBEAT",
            "Conformité : owner=${snap.isDeviceOwner}, resetBlocked=${snap.factoryResetBlocked}, adbBlocked=${snap.usbDebuggingBlocked}, root=${snap.rootSuspected}, compliant=$compliant, sync=$serverSyncNote",
        )
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "ctm_device_heartbeat_work"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<DeviceHeartbeatWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        }
    }
}
