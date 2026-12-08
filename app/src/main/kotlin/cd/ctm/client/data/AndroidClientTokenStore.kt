package cd.ctm.client.data

import android.content.Context
import android.content.SharedPreferences
import com.ctm.credit.security.TokenStore

/**
 * Persistance chiffrée de la session client (jetons Supabase) via EncryptedSharedPreferences.
 */
class AndroidClientTokenStore(context: Context) : TokenStore {
    private val prefs: SharedPreferences = openEncryptedPrefs(context, "ctm_client_secure_prefs")

    override fun accessToken(): String? = prefs.getString(KEY_ACCESS, null)

    override fun refreshToken(): String? = prefs.getString(KEY_REFRESH, null)

    override fun save(accessToken: String, refreshToken: String) {
        prefs.edit()
            .putString(KEY_ACCESS, accessToken)
            .putString(KEY_REFRESH, refreshToken)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
    }
}
