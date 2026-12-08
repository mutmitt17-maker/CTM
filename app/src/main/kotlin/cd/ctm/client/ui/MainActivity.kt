package cd.ctm.client.ui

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
        val container = (application as CtmClientApplication).container
        if (container.offlineLockStore.loadLockedSnapshot() == null) {
            container.deviceOwnerManager.ensureNotInLockTask(this)
        }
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
}
