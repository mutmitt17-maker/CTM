package cd.ctm.client

import android.content.Context
import cd.ctm.client.data.AndroidClientTokenStore
import cd.ctm.client.data.AndroidDeviceFingerprint
import cd.ctm.client.data.ReminderPreferences
import cd.ctm.client.mdm.CtmDeviceOwnerManager
import cd.ctm.client.mdm.OfflineLockStateStore
import cd.ctm.client.mdm.OfflinePinVerifier
import cd.ctm.client.notifications.InstallmentReminderWorker
import com.ctm.credit.client.ClientApi
import com.ctm.credit.client.catalogue.CatalogueSimulatorViewModel
import com.ctm.credit.client.contract.ContractViewModel
import com.ctm.credit.client.login.ClientLoginViewModel
import com.ctm.credit.client.pay.PayInstructionsViewModel
import com.ctm.credit.client.support.SupportViewModel
import com.ctm.credit.http.client.ClientHttpConfig
import com.ctm.credit.http.client.ClientSupabaseHttp
import com.ctm.credit.http.client.HttpClientApi
import com.ctm.credit.security.TokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Conteneur de dépendances de l'application CTM Client. */
class ClientAppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val tokens: TokenStore by lazy { AndroidClientTokenStore(appContext) }
    val fingerprint by lazy { AndroidDeviceFingerprint(appContext) }
    val reminderPrefs by lazy { ReminderPreferences(appContext) }
    val deviceOwnerManager by lazy { CtmDeviceOwnerManager(appContext) }
    val offlineLockStore by lazy { OfflineLockStateStore(appContext) }
    val offlinePinVerifier by lazy { OfflinePinVerifier(appContext) }

    private val http by lazy {
        ClientSupabaseHttp(
            config = ClientHttpConfig(AppConfig.SUPABASE_URL, AppConfig.SUPABASE_ANON_KEY),
            tokens = tokens,
            device = fingerprint,
        )
    }
    val api: ClientApi by lazy { HttpClientApi(http) }

    @Volatile private var _loginVm: ClientLoginViewModel? = null
    @Volatile private var _contractVm: ContractViewModel? = null
    @Volatile private var _payVm: PayInstructionsViewModel? = null
    @Volatile private var _catalogueVm: CatalogueSimulatorViewModel? = null
    @Volatile private var _supportVm: SupportViewModel? = null

    fun loginViewModel(): ClientLoginViewModel =
        _loginVm ?: ClientLoginViewModel(api, tokens, appScope).also { _loginVm = it }

    fun contractViewModel(): ContractViewModel =
        _contractVm ?: ContractViewModel(api, appScope).also { _contractVm = it }

    fun payViewModel(): PayInstructionsViewModel =
        _payVm ?: PayInstructionsViewModel(api, appScope).also { _payVm = it }

    fun catalogueViewModel(): CatalogueSimulatorViewModel =
        _catalogueVm ?: CatalogueSimulatorViewModel(api, appScope).also { _catalogueVm = it }

    fun supportViewModel(): SupportViewModel =
        _supportVm ?: SupportViewModel(api, appScope).also { _supportVm = it }

    fun setRemindersEnabled(enabled: Boolean) {
        reminderPrefs.setEnabled(enabled)
        if (enabled) {
            InstallmentReminderWorker.schedule(appContext)
        } else {
            InstallmentReminderWorker.cancel(appContext)
        }
    }

    fun logout() {
        _payVm?.reset()
        _contractVm?.reset()
        _catalogueVm?.reset()
        _supportVm?.reset()
        _loginVm?.logout()
        reminderPrefs.clearContractCache()
        if (!deviceOwnerManager.inspect().isDeviceOwner) {
            offlineLockStore.clear()
            offlinePinVerifier.clearSecret()
        }
        tokens.clear()
    }
}
