package cd.ctm.client

import android.app.Application
import androidx.work.Configuration
import cd.ctm.client.data.ReminderPreferences
import cd.ctm.client.mdm.CtmDeviceOwnerManager
import cd.ctm.client.mdm.DeviceProtectedStateStore
import cd.ctm.client.mdm.DeviceHeartbeatWorker
import cd.ctm.client.mdm.OfflineLockStateStore
import cd.ctm.client.notifications.InstallmentReminderWorker

class CtmClientApplication : Application(), Configuration.Provider {
    val container by lazy { ClientAppContainer(applicationContext) }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        val protectedState = runCatching { DeviceProtectedStateStore(applicationContext).load() }.getOrNull()
        val isLocked = protectedState?.isLocked == true ||
            runCatching { OfflineLockStateStore(applicationContext).isLocked() }.getOrDefault(false)
        val ownerManager = CtmDeviceOwnerManager(applicationContext)
        if (isLocked) {
            ownerManager.applyActiveFinancingPolicies(
                allowLockTask = true,
                enforceDebuggingBlock = true,
            )
        } else {
            if (protectedState?.isEnrolled == true || protectedState?.enforceDebuggingBlock == true) {
                ownerManager.applyActiveFinancingPolicies(
                    allowLockTask = false,
                    enforceDebuggingBlock = true,
                )
            }
            ownerManager.ensureNotInLockTask(null)
        }
        if (runCatching { ReminderPreferences(applicationContext).load().enabled }.getOrDefault(false)) {
            InstallmentReminderWorker.schedule(applicationContext)
        }
        DeviceHeartbeatWorker.schedule(applicationContext)
    }
}
