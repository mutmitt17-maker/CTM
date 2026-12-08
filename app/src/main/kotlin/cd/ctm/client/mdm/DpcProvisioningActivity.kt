package cd.ctm.client.mdm

import android.annotation.SuppressLint
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Build
import android.os.Bundle

/**
 * Activité système appelée automatiquement par l'assistant Android (Android 12+)
 * lors de l'enrôlement par QR code ou Zero-Touch pour sélectionner le mode
 * « appareil entièrement géré » (Device Owner) et valider la conformité initiale.
 */
class DpcProvisioningActivity : Activity() {
    @SuppressLint("InlinedApi")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = intent?.action
        val ownerManager = CtmDeviceOwnerManager(this)

        when (action) {
            DevicePolicyManager.ACTION_GET_PROVISIONING_MODE -> {
                val allowedModes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    intent.getIntegerArrayListExtra(DevicePolicyManager.EXTRA_PROVISIONING_ALLOWED_PROVISIONING_MODES)
                } else {
                    null
                }
                val mode = if (allowedModes == null ||
                    DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE in allowedModes
                ) {
                    DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE
                } else {
                    allowedModes.firstOrNull() ?: DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE
                }
                ownerManager.logs.append("PROVISION", "Mode sélectionné lors du QR setup : $mode")
                val result = Intent().apply {
                    putExtra(DevicePolicyManager.EXTRA_PROVISIONING_MODE, mode)
                }
                setResult(RESULT_OK, result)
            }

            DevicePolicyManager.ACTION_ADMIN_POLICY_COMPLIANCE -> {
                val applied = ownerManager.applyActiveFinancingPolicies()
                ownerManager.logs.append(
                    "PROVISION",
                    "Conformité Android Enterprise validée (politiques appliquées=$applied)",
                )
                setResult(RESULT_OK)
            }

            else -> {
                setResult(RESULT_CANCELED)
            }
        }
        finish()
    }
}
