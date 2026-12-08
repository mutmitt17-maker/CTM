package cd.ctm.client

import android.content.Context
import cd.ctm.client.data.AndroidClientTokenStore
import cd.ctm.client.data.AndroidDeviceFingerprint
import cd.ctm.client.data.ReminderPreferences
import cd.ctm.client.mdm.CtmDeviceOwnerManager
import cd.ctm.client.mdm.DeviceHardwareIdentity
import cd.ctm.client.mdm.DeviceProtectedStateStore
import cd.ctm.client.mdm.OfflineLockStateStore
import cd.ctm.client.mdm.OfflinePinVerifier
import cd.ctm.client.notifications.InstallmentReminderWorker
import com.ctm.credit.client.ClientApi
import com.ctm.credit.client.ClientResult
import com.ctm.credit.client.DeviceReportResult
import com.ctm.credit.client.HardwareLockLookupResult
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
    val protectedStateStore by lazy { DeviceProtectedStateStore(appContext) }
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

    /**
     * Envoie au serveur Supabase les identifiants matériels (IMEI, Widevine ID, SIM hash) et
     * les signaux de conformité Device Owner via `submit_device_report` -> `record_device_report`.
     */
    suspend fun submitDeviceComplianceReport(): DeviceReportResult? {
        if (!tokens.isLoggedIn()) return null
        val payload = deviceOwnerManager.buildDeviceReportPayload()
        return when (val res = api.submitDeviceReport(payload)) {
            is ClientResult.Ok -> {
                if (res.value.matched && res.value.state == "released") {
                    protectedStateStore.clearContractState()
                }
                res.value
            }
            is ClientResult.Failure -> null
        }
    }

    /**
     * Interroge `device-check` avec le Widevine ID persistant (et l'IMEI si disponible) pour
     * reconnaître un téléphone financé même après un wipe recovery + réinstallation manuelle.
     */
    suspend fun checkHardwareLockStatus(): HardwareLockLookupResult? {
        val hw = DeviceHardwareIdentity.capture(appContext)
        if (hw.widevineIdHash.isNullOrBlank() && hw.imei.isNullOrBlank()) return null
        return when (val res = api.lookupDeviceLockByHardware(hw.widevineIdHash, hw.imei)) {
            is ClientResult.Ok -> {
                val lookup = res.value
                if (lookup.matched && lookup.deviceState != "released") {
                    protectedStateStore.syncFromHardwareLookup(lookup)
                    protectedStateStore.load().toContractDetailFallback()?.let { fallback ->
                        runCatching { offlineLockStore.syncFromServer(fallback) }
                    }
                    if (lookup.deviceState == "locked") {
                        deviceOwnerManager.logs.append(
                            "HW_LOCK",
                            "Appareil reconnu par identifiant matériel (${lookup.contractNumber}) · verrouillage appliqué",
                        )
                    }
                }
                lookup
            }
            is ClientResult.Failure -> null
        }
    }

    /**
     * Bloque complètement la déconnexion lorsque l'appareil est géré en Device Owner CTM
     * afin que le client ne puisse pas couper la synchronisation de statut avec le serveur.
     */
    fun logout(): Boolean {
        if (deviceOwnerManager.inspect().isDeviceOwner) {
            deviceOwnerManager.logs.append("LOGOUT", "Déconnexion bloquée : appareil protégé par Device Owner")
            return false
        }
        _payVm?.reset()
        _contractVm?.reset()
        _catalogueVm?.reset()
        _supportVm?.reset()
        _loginVm?.logout()
        reminderPrefs.clearContractCache()
        offlineLockStore.clear()
        offlinePinVerifier.clearSecret()
        protectedStateStore.clearContractState()
        tokens.clear()
        return true
    }
}
