package com.ctm.credit.http.client

import com.ctm.credit.network.ApiErrorKind
import com.ctm.credit.network.ApiException

/** Traduction en français des erreurs réseau, OTP et RLS pour l'application Client. */
object ClientErrorMessages {
    private val known: List<Pair<Regex, String>> = listOf(
        Regex("invalid or expired otp|otp.*expired|code.*expired", RegexOption.IGNORE_CASE) to
            "Code expiré ou incorrect. Demandez un nouveau code OTP.",
        Regex("too many|locked|lockout|rate limit", RegexOption.IGNORE_CASE) to
            "Trop de tentatives. Veuillez patienter avant de demander ou saisir un code.",
        Regex("unknown customer|customer not found|phone.*not found", RegexOption.IGNORE_CASE) to
            "Aucun compte client actif trouvé pour ce numéro +243.",
        Regex("unknown contract", RegexOption.IGNORE_CASE) to
            "Contrat introuvable ou inaccessible.",
        Regex("not allowed|permission denied|insufficient", RegexOption.IGNORE_CASE) to
            "Accès non autorisé par la sécurité du serveur.",
        Regex("requested function was not found|404", RegexOption.IGNORE_CASE) to
            "Le service serveur client-auth n'est pas encore déployé (voir CLIENT_BACKEND_GAPS.md).",
    )

    fun forException(e: ApiException): String = when (e.kind) {
        ApiErrorKind.NETWORK -> "Pas de connexion au serveur. Vérifiez votre réseau."
        ApiErrorKind.UNAUTHORIZED -> "Session expirée. Reconnectez-vous avec votre numéro."
        ApiErrorKind.SERVER -> translate(e.message) ?: "Le serveur a rencontré un problème. Réessayez dans un instant."
        ApiErrorKind.FORBIDDEN -> translate(e.message) ?: "Accès refusé pour ce compte client."
        ApiErrorKind.CONFLICT, ApiErrorKind.REJECTED -> translate(e.message) ?: (e.message ?: "Demande refusée.")
    }

    fun forOtp(e: ApiException): String = when (e.kind) {
        ApiErrorKind.NETWORK -> "Pas de connexion au serveur. Vérifiez votre réseau."
        ApiErrorKind.SERVER -> translate(e.message) ?: "Service OTP indisponible. Réessayez dans un instant."
        else -> translate(e.message) ?: (e.message ?: "Impossible de valider le code OTP.")
    }

    private fun translate(message: String?): String? =
        if (message.isNullOrBlank()) null else known.firstOrNull { it.first.containsMatchIn(message) }?.second
}
