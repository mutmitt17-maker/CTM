package com.ctm.credit.client.login

import com.ctm.credit.client.ClientApi
import com.ctm.credit.client.ClientResult
import com.ctm.credit.client.fold
import com.ctm.credit.model.CongoPhone
import com.ctm.credit.security.TokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Connexion du client par code à usage unique (OTP) envoyé par SMS.
 * Étapes : [requestCode] (numéro Congo +243 / 08 / 09) puis [verifyCode] (code OTP 4 à 8 chiffres).
 * La session est persistée de façon chiffrée via [TokenStore].
 */
class ClientLoginViewModel(
    private val api: ClientApi,
    private val tokenStore: TokenStore,
    private val scope: CoroutineScope,
) {
    sealed class State {
        data object EnterPhone : State()
        data object Working : State()
        data class EnterCode(val phone: String) : State()
        data object LoggedIn : State()
        data class Error(val message: String, val phone: String?) : State()
    }

    private val _state = MutableStateFlow<State>(
        if (tokenStore.isLoggedIn()) State.LoggedIn else State.EnterPhone,
    )
    val state: StateFlow<State> = _state

    fun requestCode(phoneInput: String) {
        val phone = CongoPhone.normalizeDrcInput(phoneInput)
        if (phone == null) {
            _state.value = State.Error(
                "Numéro Congo invalide (ex. +243 812 345 678, 0812345678 ou 0991234567).",
                null,
            )
            return
        }
        _state.value = State.Working
        scope.launch {
            try {
                api.requestOtp(phone).fold(
                    onOk = { _state.value = State.EnterCode(phone) },
                    onFailure = { _state.value = State.Error(it, null) },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = State.Error(e.message ?: "Erreur réseau. Réessayez.", null)
            }
        }
    }

    fun verifyCode(phone: String, codeInput: String) {
        val code = codeInput.trim()
        if (!CODE.matches(code)) {
            _state.value = State.Error("Le code OTP doit contenir uniquement 4 à 8 chiffres.", phone)
            return
        }
        _state.value = State.Working
        scope.launch {
            try {
                when (val r = api.verifyOtp(phone, code)) {
                    is ClientResult.Failure -> _state.value = State.Error(r.message, phone)
                    is ClientResult.Ok -> {
                        tokenStore.save(r.value.accessToken, r.value.refreshToken)
                        when (val meRes = api.me()) {
                            is ClientResult.Ok -> {
                                val session = meRes.value
                                when {
                                    session.role != "client" -> {
                                        tokenStore.clear()
                                        _state.value = State.Error(
                                            "Ce compte (${session.role}) n'est pas un compte Client CTM.",
                                            null,
                                        )
                                    }
                                    session.status == "locked" || session.status == "suspended" -> {
                                        tokenStore.clear()
                                        _state.value = State.Error(
                                            "Compte temporairement bloqué ou suspendu. Contactez votre agence CTM.",
                                            null,
                                        )
                                    }
                                    else -> _state.value = State.LoggedIn
                                }
                            }
                            is ClientResult.Failure -> {
                                // Si l'appel `me` échoue après authentification, on conserve la session
                                // sauf si explicitement non autorisée (géré au chargement du contrat).
                                _state.value = State.LoggedIn
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = State.Error(e.message ?: "Erreur réseau. Réessayez.", phone)
            }
        }
    }

    fun backToPhone() {
        _state.value = State.EnterPhone
    }

    fun logout() {
        tokenStore.clear()
        _state.value = State.EnterPhone
    }

    private companion object {
        val CODE = Regex("""\d{4,8}""")
    }
}
