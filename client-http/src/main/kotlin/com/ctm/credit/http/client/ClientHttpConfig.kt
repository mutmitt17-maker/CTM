package com.ctm.credit.http.client

/** URLs du projet Supabase pour l'application Client CTM. */
data class ClientHttpConfig(
    val baseUrl: String,
    val anonKey: String,
) {
    private val clean = baseUrl.trimEnd('/')
    val authUrl: String get() = "$clean/auth/v1"
    val clientAuthUrl: String get() = "$clean/functions/v1/client-auth"
    val deviceCheckUrl: String get() = "$clean/functions/v1/device-check"
    val apiUrl: String get() = "$clean/functions/v1/api"
    val restUrl: String get() = "$clean/rest/v1"
}
