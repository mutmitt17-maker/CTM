package cd.ctm.client.mdm

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.app.admin.FactoryResetProtectionPolicy
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import android.util.Base64
import cd.ctm.client.BuildConfig
import com.ctm.credit.client.DeviceReportPayload
import com.ctm.credit.client.contract.ContractDetail
import java.io.File
import java.security.MessageDigest

data class AllowedAppShortcut(
    val label: String,
    val packageName: String,
    val kind: String,
)

data class DevicePolicySnapshot(
    val deviceModel: String,
    val androidVersion: String,
    val isDeviceOwner: Boolean,
    val isAdminActive: Boolean,
    val isLockTaskPermitted: Boolean,
    val isInLockTaskMode: Boolean,
    val factoryResetBlocked: Boolean,
    val uninstallBlocked: Boolean,
    val usbDebuggingBlocked: Boolean,
    val unknownSourcesBlocked: Boolean,
    val safeBootBlocked: Boolean,
    val adbEnabled: Boolean,
    val developerOptionsEnabled: Boolean,
    val rootSuspected: Boolean,
    val userControlBlocked: Boolean = false,
    val frpEnabled: Boolean = false,
    val frpAccountsCount: Int = 0,
    val addUserBlocked: Boolean = false,
    val physicalMediaBlocked: Boolean = false,
    val usbTransferBlocked: Boolean = false,
    val statusBarDisabled: Boolean = false,
)

/**
 * Gère les politiques Android Enterprise / Device Owner et les actions système autorisées
 * lorsque le téléphone financé CTM est verrouillé.
 */
class CtmDeviceOwnerManager(
    context: Context,
    val logs: DeviceMdmLogStore = DeviceMdmLogStore(context.applicationContext),
) {
    private val appContext = context.applicationContext
    private val dpm: DevicePolicyManager? =
        appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    private val admin = CtmDeviceAdminReceiver.componentName(appContext)

    fun inspect(): DevicePolicySnapshot {
        val isOwner = runCatching { dpm?.isDeviceOwnerApp(appContext.packageName) == true }.getOrDefault(false)
        val isAdmin = runCatching { dpm?.isAdminActive(admin) == true }.getOrDefault(false)
        val lockTaskPermitted = runCatching { dpm?.isLockTaskPermitted(appContext.packageName) == true }.getOrDefault(false)
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val inLockTask = runCatching {
            (am?.lockTaskModeState ?: ActivityManager.LOCK_TASK_MODE_NONE) != ActivityManager.LOCK_TASK_MODE_NONE
        }.getOrDefault(false)

        val dpmRestrictions: Bundle = if (isOwner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { dpm?.getUserRestrictions(admin) ?: Bundle.EMPTY }.getOrDefault(Bundle.EMPTY)
        } else {
            Bundle.EMPTY
        }
        val um = appContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val userRestrictions: Bundle = runCatching { um?.userRestrictions ?: Bundle.EMPTY }.getOrDefault(Bundle.EMPTY)
        fun hasRestriction(key: String): Boolean =
            dpmRestrictions.getBoolean(key, false) ||
                userRestrictions.getBoolean(key, false) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    runCatching { um?.hasUserRestriction(key) == true }.getOrDefault(false))

        val uninstallBlocked = if (isOwner) {
            runCatching { dpm?.isUninstallBlocked(admin, appContext.packageName) == true }.getOrDefault(false)
        } else {
            false
        }

        val adbEnabled = runCatching {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)

        val devEnabled = runCatching {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)

        val userControlBlocked = if (isOwner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                dpm?.getUserControlDisabledPackages(admin)?.contains(appContext.packageName) == true
            }.getOrDefault(false)
        } else {
            false
        }

        val frpPolicy = if (isOwner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { dpm?.getFactoryResetProtectionPolicy(admin) }.getOrNull()
        } else {
            null
        }
        val frpEnabled = frpPolicy?.isFactoryResetProtectionEnabled == true
        val frpAccountsCount = frpPolicy?.factoryResetProtectionAccounts?.size ?: 0

        val model = "${Build.MANUFACTURER.orEmpty().trim()} ${Build.MODEL.orEmpty().trim()}".trim()
            .ifBlank { "Appareil Android" }

        return DevicePolicySnapshot(
            deviceModel = model,
            androidVersion = "Android ${Build.VERSION.RELEASE ?: "?"} (API ${Build.VERSION.SDK_INT})",
            isDeviceOwner = isOwner,
            isAdminActive = isAdmin,
            isLockTaskPermitted = lockTaskPermitted,
            isInLockTaskMode = inLockTask,
            factoryResetBlocked = hasRestriction(UserManager.DISALLOW_FACTORY_RESET),
            uninstallBlocked = uninstallBlocked,
            usbDebuggingBlocked = hasRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES),
            unknownSourcesBlocked = hasRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES),
            safeBootBlocked = hasRestriction(UserManager.DISALLOW_SAFE_BOOT),
            adbEnabled = adbEnabled,
            developerOptionsEnabled = devEnabled,
            rootSuspected = detectRoot(),
            userControlBlocked = userControlBlocked,
            frpEnabled = frpEnabled,
            frpAccountsCount = frpAccountsCount,
            addUserBlocked = hasRestriction(UserManager.DISALLOW_ADD_USER),
            physicalMediaBlocked = hasRestriction(UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA),
            usbTransferBlocked = hasRestriction(UserManager.DISALLOW_USB_FILE_TRANSFER),
            statusBarDisabled = inLockTask && lockTaskPermitted,
        )
    }

    /**
     * Applique les restrictions DPC de protection pendant toute la durée du crédit actif
     * (identique à la table SQL device_restriction_policy). Ne fait rien si l'app n'est pas
     * provisionnée en Device Owner.
     *
     * Note : `setLockTaskPackages` n'est renseigné que lorsque `allowLockTask == true`
     * (appareil verrouillé) afin d'éviter que `android:lockTaskMode="if_whitelisted"` ne
     * force l'écran en mode Kiosk dès l'écran de connexion ou sur un contrat à jour.
     * `DISALLOW_DEBUGGING_FEATURES` n'est forcé qu'une fois un contrat synchronisé
     * (`enforceDebuggingBlock == true`) pour permettre la mise à jour/installation initiale.
     */
    fun applyActiveFinancingPolicies(
        allowLockTask: Boolean = false,
        enforceDebuggingBlock: Boolean = false,
        frpAccountIds: List<String> = parseConfiguredFrpAccountIds(),
    ): Boolean {
        val manager = dpm ?: return false
        if (!runCatching { manager.isDeviceOwnerApp(appContext.packageName) }.getOrDefault(false)) {
            return false
        }
        return runCatching {
            val restrictions = if (enforceDebuggingBlock) {
                ACTIVE_RESTRICTIONS
            } else {
                ACTIVE_RESTRICTIONS.filterNot { it == UserManager.DISALLOW_DEBUGGING_FEATURES }
            }
            restrictions.forEach { restriction ->
                manager.addUserRestriction(admin, restriction)
            }
            manager.setUninstallBlocked(admin, appContext.packageName, true)
            runCatching {
                manager.setPermissionGrantState(
                    admin,
                    appContext.packageName,
                    Manifest.permission.READ_PHONE_STATE,
                    DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED,
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    manager.setUserControlDisabledPackages(admin, listOf(appContext.packageName))
                }
                if (frpAccountIds.isNotEmpty()) {
                    applyFrpPolicyInternal(manager, frpAccountIds)
                }
            }

            val lockPackages = if (allowLockTask) buildLockTaskPackages().toTypedArray() else emptyArray()
            manager.setLockTaskPackages(admin, lockPackages)
            runCatching {
                manager.setStatusBarDisabled(admin, allowLockTask)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching {
                    val features = if (allowLockTask) {
                        DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS
                    } else {
                        DevicePolicyManager.LOCK_TASK_FEATURE_NONE
                    }
                    manager.setLockTaskFeatures(admin, features)
                }
            }
            true
        }.onFailure { err ->
            logs.append("POLICY", "Erreur application politique DPC : ${err.message}")
        }.getOrDefault(false)
    }

    fun parseConfiguredFrpAccountIds(raw: String = BuildConfig.CTM_FRP_ACCOUNT_IDS): List<String> {
        if (raw.isBlank()) return emptyList()
        val valid = mutableListOf<String>()
        raw.split(',', ';', ' ', '\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { token ->
                val normalized = token.removePrefix("people/")
                if (normalized.length in 15..30 && normalized.all { it.isDigit() }) {
                    valid += normalized
                } else {
                    logs.append(
                        "FRP",
                        "Identifiant FRP ignoré ('$token') : Google exige l'ID numérique (ex. 21 chiffres), pas l'adresse e-mail.",
                    )
                }
            }
        return valid.distinct()
    }

    private fun applyFrpPolicyInternal(manager: DevicePolicyManager, frpAccountIds: List<String>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val existing = runCatching { manager.getFactoryResetProtectionPolicy(admin) }.getOrNull()
        val currentAccounts = existing?.factoryResetProtectionAccounts.orEmpty()
        if (existing?.isFactoryResetProtectionEnabled == true && currentAccounts == frpAccountIds) {
            return
        }
        val policy = FactoryResetProtectionPolicy.Builder()
            .setFactoryResetProtectionAccounts(frpAccountIds)
            .setFactoryResetProtectionEnabled(true)
            .build()
        manager.setFactoryResetProtectionPolicy(admin, policy)
        notifyGmsFrpConfigChanged()
        logs.append(
            "FRP",
            "Protection Google FRP entreprise activée (${frpAccountIds.size} compte(s) administrateur(s))",
        )
    }

    private fun notifyGmsFrpConfigChanged() {
        runCatching {
            val frpIntent = Intent("com.google.android.gms.auth.FRP_CONFIG_CHANGED").apply {
                setPackage("com.google.android.gms")
            }
            appContext.sendBroadcast(frpIntent)
        }
    }

    /**
     * Garantit que le mode Kiosk (LockTask) est désactivé lorsque l'appareil n'est pas verrouillé.
     */
    fun ensureNotInLockTask(activity: Activity?) {
        val manager = dpm ?: return
        val isOwner = runCatching { manager.isDeviceOwnerApp(appContext.packageName) }.getOrDefault(false)
        if (isOwner) {
            runCatching { manager.setLockTaskPackages(admin, emptyArray()) }
            runCatching { manager.setStatusBarDisabled(admin, false) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { manager.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE) }
            }
        }
        runCatching {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val inLockTask = (am?.lockTaskModeState ?: ActivityManager.LOCK_TASK_MODE_NONE) != ActivityManager.LOCK_TASK_MODE_NONE
            if (inLockTask || isOwner) {
                activity?.stopLockTask()
            }
        }
    }

    /**
     * Libère l'appareil lorsque le contrat est soldé (`device_state == "released"`).
     */
    fun releaseFinancingPolicies(activity: Activity?): Boolean {
        val manager = dpm ?: return false
        if (!runCatching { manager.isDeviceOwnerApp(appContext.packageName) }.getOrDefault(false)) {
            return false
        }
        return runCatching {
            runCatching { activity?.stopLockTask() }
            runCatching { manager.setStatusBarDisabled(admin, false) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { manager.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE) }
            }
            ACTIVE_RESTRICTIONS.forEach { restriction ->
                manager.clearUserRestriction(admin, restriction)
            }
            manager.setUninstallBlocked(admin, appContext.packageName, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { manager.setUserControlDisabledPackages(admin, emptyList()) }
                runCatching {
                    manager.setFactoryResetProtectionPolicy(admin, null)
                    notifyGmsFrpConfigChanged()
                }
            }
            manager.setLockTaskPackages(admin, emptyArray())
            runCatching { DeviceProtectedStateStore(appContext).clearContractState() }
            logs.append("RELEASE", "Contrat soldé : restrictions Device Owner et FRP levées")
            true
        }.onFailure { err ->
            logs.append("RELEASE", "Erreur libération DPC : ${err.message}")
        }.getOrDefault(false)
    }

    /**
     * Synchronise l'état OS (Lock Task + restrictions) avec l'état renvoyé par le serveur CTM.
     */
    fun syncWithContractState(activity: Activity?, detail: ContractDetail) {
        val deviceState = detail.status.deviceState
            ?: if (detail.contract.status == "closed") "released" else "unlocked"
        runCatching { DeviceProtectedStateStore(appContext).syncFromContract(detail) }
        val snap = inspect()

        if (!snap.isDeviceOwner) {
            return
        }

        if (deviceState == "released") {
            if (snap.factoryResetBlocked || snap.uninstallBlocked || snap.isInLockTaskMode || snap.isLockTaskPermitted) {
                releaseFinancingPolicies(activity)
            }
            return
        }

        val isLocked = deviceState == "locked"
        applyActiveFinancingPolicies(allowLockTask = isLocked, enforceDebuggingBlock = true)
        val updated = inspect()
        if (isLocked) {
            if (activity != null && updated.isLockTaskPermitted && !updated.isInLockTaskMode) {
                runCatching {
                    activity.startLockTask()
                    logs.append("LOCK", "Écran de verrouillage Kiosk activé (${detail.contract.contractNumber})")
                }
            }
        } else {
            if (activity != null && updated.isInLockTaskMode) {
                runCatching {
                    activity.stopLockTask()
                    logs.append("UNLOCK", "Verrouillage Kiosk levé ($deviceState)")
                }
            }
        }
    }

    fun buildDeviceReportPayload(): DeviceReportPayload {
        val snap = inspect()
        val hw = DeviceHardwareIdentity.capture(appContext)
        val compliant = !snap.rootSuspected &&
            (!snap.isDeviceOwner || (snap.factoryResetBlocked && snap.uninstallBlocked))
        return DeviceReportPayload(
            imei = hw.imei,
            widevineIdHash = hw.widevineIdHash,
            simHash = hw.simHash,
            deviceModel = snap.deviceModel,
            androidVersion = snap.androidVersion,
            appVersion = BuildConfig.VERSION_NAME,
            isDeviceOwner = snap.isDeviceOwner,
            factoryResetBlocked = snap.factoryResetBlocked,
            uninstallBlocked = snap.uninstallBlocked,
            userControlBlocked = snap.userControlBlocked,
            frpEnabled = snap.frpEnabled && snap.frpAccountsCount > 0,
            usbDebugging = snap.adbEnabled,
            developerOptions = snap.developerOptionsEnabled,
            unknownSources = !snap.unknownSourcesBlocked,
            rooted = snap.rootSuspected,
            bootloaderLocked = hw.bootloaderLocked,
            verifiedBootState = hw.verifiedBootState,
            mdmCompliant = compliant,
        )
    }

    fun resolveAllowedApps(): List<AllowedAppShortcut> {
        val pm = appContext.packageManager
        val candidates = listOf(
            "Téléphone" to Intent(Intent.ACTION_DIAL),
            "Messages" to Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
            "Paramètres" to Intent(Settings.ACTION_SETTINGS),
        )
        val out = mutableListOf<AllowedAppShortcut>()
        val seenPackages = mutableSetOf<String>()
        for ((kind, intent) in candidates) {
            val resolved = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) ?: continue
            val pkg = resolved.activityInfo?.packageName ?: continue
            if (seenPackages.add(pkg)) {
                val label = resolved.loadLabel(pm).toString().ifBlank { kind }
                out += AllowedAppShortcut(label = label, packageName = pkg, kind = kind)
            }
        }
        return out
    }

    fun launchPackage(packageName: String): Boolean {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            appContext.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    fun openMobileDataSettings(): Boolean = startFirstAvailable(
        Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
        Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
        Intent(Settings.ACTION_WIRELESS_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )

    fun openWifiSettings(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startFirstAvailable(
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
    } else {
        startFirstAvailable(
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
    }

    fun openEmergencyDialer(): Boolean = startFirstAvailable(
        Intent("com.android.phone.EmergencyDialer.DIAL"),
        Intent(Intent.ACTION_DIAL),
    )

    fun openDeviceSettings(): Boolean = startFirstAvailable(
        Intent(Settings.ACTION_SETTINGS),
    )

    fun adminComponentFlattened(): String = admin.flattenToShortString()

    /**
     * Calcule l'empreinte SHA-256 URL-safe Base64 du certificat de signature de cet APK
     * (valeur exacte requise pour `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM` lors de
     * l'enrôlement par QR code Android Enterprise).
     */
    @Suppress("DEPRECATION")
    fun computeSigningChecksumBase64(): String? = runCatching {
        val pm = appContext.packageManager
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo ?: return@runCatching null
            val sigs = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            sigs?.firstOrNull()?.toByteArray()
        } else {
            val info = pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        }
        val bytes = certBytes ?: return@runCatching null
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }.getOrNull()

    fun buildAndroidEnterpriseQrJson(apkDownloadUrl: String = "https://VOTRE-DOMAINE/ctm-client.apk"): String {
        val checksum = computeSigningChecksumBase64() ?: "A_CALCULER_SUR_APK_RELEASE"
        return """
            {
              "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME": "${adminComponentFlattened()}",
              "android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM": "$checksum",
              "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION": "$apkDownloadUrl",
              "android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED": true,
              "android.app.extra.PROVISIONING_SKIP_ENCRYPTION": false
            }
        """.trimIndent()
    }

    private fun startFirstAvailable(vararg intents: Intent): Boolean {
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = appContext.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            if (resolved != null) {
                val started = runCatching {
                    appContext.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }
        return false
    }

    private fun buildLockTaskPackages(): List<String> {
        val pkgs = linkedSetOf(appContext.packageName)
        resolveAllowedApps().forEach { pkgs += it.packageName }
        return pkgs.toList()
    }

    private fun detectRoot(): Boolean {
        if (Build.TAGS?.contains("test-keys") == true) return true
        val suPaths = arrayOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/system/app/Superuser.apk",
            "/data/local/xbin/su",
            "/data/local/bin/su",
        )
        return suPaths.any { path -> runCatching { File(path).exists() }.getOrDefault(false) }
    }

    companion object {
        val ACTIVE_RESTRICTIONS = listOf(
            UserManager.DISALLOW_FACTORY_RESET,
            UserManager.DISALLOW_DEBUGGING_FEATURES,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_SAFE_BOOT,
            UserManager.DISALLOW_ADD_USER,
            UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA,
            UserManager.DISALLOW_USB_FILE_TRANSFER,
        )
    }
}
