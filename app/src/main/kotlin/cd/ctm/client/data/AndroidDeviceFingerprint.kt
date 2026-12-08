package cd.ctm.client.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.ctm.credit.security.DeviceFingerprint
import java.security.MessageDigest
import java.util.UUID

/** Empreinte stable de l'appareil client envoyée dans l'en-tête `x-device-fingerprint`. */
class AndroidDeviceFingerprint(context: Context) : DeviceFingerprint {
    private val appContext = context.applicationContext
    @Volatile private var cached: String? = null

    override fun get(): String {
        cached?.let { return it }
        return try {
            val prefs = openEncryptedPrefs(appContext, "ctm_client_device_prefs")
            val installId = prefs.getString(KEY_INSTALL_ID, null) ?: UUID.randomUUID().toString().also {
                prefs.edit().putString(KEY_INSTALL_ID, it).apply()
            }
            val androidId = Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
            val raw = "$androidId|${Build.MODEL}|$installId"
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            digest.joinToString("") { "%02x".format(it) }.also { cached = it }
        } catch (_: Exception) {
            UUID.randomUUID().toString().replace("-", "").padEnd(64, '0').take(64)
        }
    }

    private companion object {
        const val KEY_INSTALL_ID = "install_uuid"
    }
}
