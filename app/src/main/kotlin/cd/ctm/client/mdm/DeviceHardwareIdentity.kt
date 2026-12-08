package cd.ctm.client.mdm

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaDrm
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import java.security.MessageDigest
import java.util.UUID

data class HardwareIdentitySnapshot(
    val imei: String?,
    val widevineIdHash: String?,
    val simHash: String?,
    val bootloaderLocked: Boolean?,
    val verifiedBootState: String?,
)

/**
 * Collecte les identifiants matériels persistants de l'appareil pour la liaison serveur CTM :
 * - IMEI réel via `TelephonyManager.getImei()` (autorisé automatiquement en mode Device Owner) ;
 * - Widevine DRM Device Unique ID (haché en SHA-256) qui survit au factory reset sans permission ;
 * - Empreinte SIM (SHA-256) et signaux d'intégrité système quand accessibles.
 */
object DeviceHardwareIdentity {
    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

    fun capture(context: Context): HardwareIdentitySnapshot {
        val appContext = context.applicationContext
        val widevine = readWidevineUniqueIdHash()
        if (!widevine.isNullOrBlank()) {
            runCatching { DeviceProtectedStateStore(appContext).saveWidevineIdHash(widevine) }
        }
        val cachedWidevine = widevine ?: runCatching { DeviceProtectedStateStore(appContext).load().widevineIdHash }.getOrNull()
        return HardwareIdentitySnapshot(
            imei = readImei(appContext),
            widevineIdHash = cachedWidevine,
            simHash = readSimHash(appContext),
            bootloaderLocked = readBootloaderLocked(),
            verifiedBootState = readVerifiedBootState(),
        )
    }

    @SuppressLint("MissingPermission", "HardwareIds")
    fun readImei(context: Context): String? {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
        return runCatching {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                tm.getImei(0)?.takeIf { it.isNotBlank() } ?: tm.imei
            } else {
                @Suppress("DEPRECATION")
                tm.deviceId
            }
            raw?.filter { it.isDigit() }?.takeIf { it.length in 14..16 }
        }.getOrNull()
    }

    fun readWidevineUniqueIdHash(): String? = runCatching {
        val drm = MediaDrm(WIDEVINE_UUID)
        try {
            val bytes = drm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID)
            if (bytes.isEmpty()) return@runCatching null
            sha256Hex(bytes)
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                drm.close()
            } else {
                @Suppress("DEPRECATION")
                drm.release()
            }
        }
    }.getOrNull()

    @SuppressLint("MissingPermission", "HardwareIds")
    fun readSimHash(context: Context): String? {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
        return runCatching {
            @Suppress("DEPRECATION")
            val raw = tm.simSerialNumber?.takeIf { it.isNotBlank() }
                ?: tm.subscriberId?.takeIf { it.isNotBlank() }
                ?: return@runCatching null
            sha256Hex(raw.toByteArray(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun readBootloaderLocked(): Boolean? {
        val prop = readSystemProperty("ro.boot.flash.locked") ?: return null
        return when (prop) {
            "1", "true" -> true
            "0", "false" -> false
            else -> null
        }
    }

    private fun readVerifiedBootState(): String? {
        val prop = readSystemProperty("ro.boot.verifiedbootstate")?.lowercase() ?: return null
        return prop.takeIf { it in setOf("green", "yellow", "orange", "red") }
    }

    private fun readSystemProperty(key: String): String? = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
