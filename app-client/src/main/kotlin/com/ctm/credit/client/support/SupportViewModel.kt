package com.ctm.credit.client.support

import com.ctm.credit.client.AgencyInfo
import com.ctm.credit.client.ClientApi
import com.ctm.credit.client.ClientResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Charge la liste réelle des agences CTM depuis `/rest/v1/agency` pour l'écran Rappels & Aide.
 */
class SupportViewModel(
    private val api: ClientApi,
    private val scope: CoroutineScope,
) {
    sealed class State {
        data object Loading : State()
        data class Ready(val agencies: List<AgencyInfo>) : State()
        data class Error(val message: String) : State()
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state

    fun load() {
        _state.value = State.Loading
        scope.launch {
            try {
                when (val r = api.agencies()) {
                    is ClientResult.Ok -> _state.value = State.Ready(r.value)
                    is ClientResult.Failure -> _state.value = State.Error(r.message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = State.Error(e.message ?: "Erreur réseau. Réessayez.")
            }
        }
    }

    fun reset() {
        _state.value = State.Loading
    }
}
