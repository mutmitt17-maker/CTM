package cd.ctm.client.mdm

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import cd.ctm.client.data.openEncryptedPrefs
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

sealed class OfflinePinResult {
    data object NoSecretProvisioned : OfflinePinResult()
    data object Invalid : OfflinePinResult()
    data class Valid(val unlockUntilEpochSec: Long) : OfflinePinResult()
}

/**
 * Vérificateur cryptographique HMAC-SHA256 pour le déverrouillage hors ligne par code PIN.
 * Aucun secret n'est codé en dur : il ne s'active que si une graine serveur chiffrée a été
 * provisionnée pour cet appareil.
 */
class OfflinePinVerifier(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(openEncryptedPrefs(context.applicationContext, PREFS_FILE))

    fun hasProvisionedSecret(): Boolean =
        !prefs.getString(KEY_SECRET_B64, null).isNullOrBlank()

    fun provisionSecret(secretBytes: ByteArray) {
        require(secretBytes.size >= 16) { "Secret HMAC trop court" }
        val encoded = Base64.encodeToString(secretBytes, Base64.NO_WRAP)
        prefs.edit().putString(KEY_SECRET_B64, encoded).apply()
    }

    fun clearSecret() {
        prefs.edit().clear().apply()
    }

    fun verify(
        pin: String,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        temporaryUnlockHours: Int = 24,
    ): OfflinePinResult {
        val secretB64 = prefs.getString(KEY_SECRET_B64, null) ?: return OfflinePinResult.NoSecretProvisioned
        val secret = runCatching { Base64.decode(secretB64, Base64.DEFAULT) }.getOrNull()
            ?: return OfflinePinResult.NoSecretProvisioned
        if (secret.isEmpty()) return OfflinePinResult.NoSecretProvisioned

        val cleanPin = pin.filter { it.isDigit() }
        if (cleanPin.length != PIN_DIGITS) return OfflinePinResult.Invalid

        val currentStep = nowEpochSec / STEP_SECONDS
        // Accepte la fenêtre courante et les 2 fenêtres adjacentes pour absorber la dérive d'horloge.
        for (offset in -1L..1L) {
            val expected = computeTotpCode(secret, currentStep + offset)
            if (MessageDigest.isEqual(cleanPin.toByteArray(), expected.toByteArray())) {
                return OfflinePinResult.Valid(nowEpochSec + temporaryUnlockHours * 3600L)
            }
        }
        return OfflinePinResult.Invalid
    }

    companion object {
        private const val PREFS_FILE = "ctm_client_offline_pin_prefs"
        private const val KEY_SECRET_B64 = "hmac_secret_b64"
        const val STEP_SECONDS = 900L // fenêtres de 15 minutes
        const val PIN_DIGITS = 8

        fun computeTotpCode(secret: ByteArray, step: Long): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret, "HmacSHA256"))
            val msg = ByteBuffer.allocate(8).putLong(step).array()
            val hash = mac.doFinal(msg)
            val offset = hash.last().toInt() and 0x0F
            val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
            val otp = binary % 100_000_000
            return otp.toString().padStart(PIN_DIGITS, '0')
        }
    }
}
