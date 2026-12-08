package cd.ctm.client.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import cd.ctm.client.CtmClientApplication
import cd.ctm.client.ui.theme.CtmClientTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        enforceCurrentLockState()
        val container = (application as CtmClientApplication).container
        setContent {
            CtmClientTheme {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    CtmClientNavApp(container)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        enforceCurrentLockState()
    }

    private fun enforceCurrentLockState() {
        val container = (application as CtmClientApplication).container
        val protectedState = runCatching { container.protectedStateStore.load() }.getOrNull()
        val offlineSnap = runCatching { container.offlineLockStore.loadLockedSnapshot() }.getOrNull()
        val isLocked = offlineSnap != null || protectedState?.isLocked == true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            runCatching { setShowWhenLocked(isLocked) }
        }

        if (!isLocked) {
            container.deviceOwnerManager.ensureNotInLockTask(this)
        } else {
            val fallback = offlineSnap?.toContractDetail() ?: protectedState?.toContractDetailFallback()
            if (fallback != null) {
                container.deviceOwnerManager.syncWithContractState(this, fallback)
            }
        }
    }
}
