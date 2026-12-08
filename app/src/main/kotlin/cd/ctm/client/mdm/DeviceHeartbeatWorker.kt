package cd.ctm.client.mdm

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Contrôle périodique de conformité locale DPC/MDM (toutes les 6 heures via WorkManager).
 * Vérifie localement les signaux de sécurité (Device Owner, réinitialisation bloquée,
 * débogage USB, root) et réapplique les politiques si l'appareil est Device Owner.
 */
class DeviceHeartbeatWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ownerManager = CtmDeviceOwnerManager(applicationContext)
        val isOfflineLocked = OfflineLockStateStore(applicationContext).isLocked()
        val snap = ownerManager.inspect()
        if (snap.isDeviceOwner) {
            ownerManager.applyActiveFinancingPolicies(allowLockTask = isOfflineLocked)
        }
        val compliant = !snap.rootSuspected &&
            (!snap.isDeviceOwner || (snap.factoryResetBlocked && snap.uninstallBlocked))
        ownerManager.logs.append(
            "HEARTBEAT",
            "Contrôle conformité : owner=${snap.isDeviceOwner}, resetBlocked=${snap.factoryResetBlocked}, adb=${snap.adbEnabled}, root=${snap.rootSuspected}, compliant=$compliant",
        )
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "ctm_device_heartbeat_work"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<DeviceHeartbeatWorker>(6, TimeUnit.HOURS)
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
