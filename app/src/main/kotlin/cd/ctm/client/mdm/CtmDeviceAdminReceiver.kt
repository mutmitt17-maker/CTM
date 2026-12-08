package cd.ctm.client.mdm

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Récepteur Android Enterprise / Device Owner (DPC) pour les téléphones financés CTM.
 * Lorsque l'appareil est provisionné en mode Device Owner (ex. QR Android Enterprise sur
 * Tecno, Infinix, Itel), ce composant applique les restrictions de sécurité (blocage
 * réinitialisation usine, désinstallation, débogage USB) et le mode Kiosk en cas d'impayé.
 */
class CtmDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        DeviceMdmLogStore(context).append("DPC", "Administrateur CTM activé sur cet appareil")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        DeviceMdmLogStore(context).append("DPC", "Administrateur CTM désactivé")
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        val appContext = context.applicationContext
        val protectedState = runCatching { DeviceProtectedStateStore(appContext).load() }.getOrNull()
        val manager = CtmDeviceOwnerManager(appContext)
        manager.applyActiveFinancingPolicies(
            allowLockTask = protectedState?.isLocked == true,
            enforceDebuggingBlock = protectedState?.enforceDebuggingBlock == true || protectedState?.isEnrolled == true,
        )
        DeviceMdmLogStore(appContext).append(
            "PROVISION",
            "Provisionnement Android Enterprise terminé · restrictions CTM appliquées",
        )
        val launch = Intent(appContext, cd.ctm.client.ui.MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { appContext.startActivity(launch) }
    }

    override fun onLockTaskModeEntering(context: Context, intent: Intent, pkg: String) {
        super.onLockTaskModeEntering(context, intent, pkg)
        DeviceMdmLogStore(context).append("LOCK_TASK", "Mode Kiosk verrouillé activé ($pkg)")
    }

    override fun onLockTaskModeExiting(context: Context, intent: Intent) {
        super.onLockTaskModeExiting(context, intent)
        DeviceMdmLogStore(context).append("LOCK_TASK", "Sortie du mode Kiosk verrouillé")
    }

    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, CtmDeviceAdminReceiver::class.java)
    }
}
