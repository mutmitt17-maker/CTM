package cd.ctm.client

import android.app.Application
import androidx.work.Configuration
import cd.ctm.client.data.ReminderPreferences
import cd.ctm.client.mdm.CtmDeviceOwnerManager
import cd.ctm.client.mdm.DeviceHeartbeatWorker
import cd.ctm.client.mdm.OfflineLockStateStore
import cd.ctm.client.notifications.InstallmentReminderWorker

class CtmClientApplication : Application(), Configuration.Provider {
    val container by lazy { ClientAppContainer(applicationContext) }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        val isLocked = runCatching { OfflineLockStateStore(applicationContext).isLocked() }.getOrDefault(false)
        if (!isLocked) {
            CtmDeviceOwnerManager(applicationContext).ensureNotInLockTask(null)
        }
        if (ReminderPreferences(applicationContext).load().enabled) {
            InstallmentReminderWorker.schedule(applicationContext)
        }
        DeviceHeartbeatWorker.schedule(applicationContext)
    }
}
