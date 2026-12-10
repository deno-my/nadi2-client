package com.nadi2.client.data.auth

import com.nadi2.client.core.Nadi2Config

/**
 * Where the session token is kept between launches. Each server has its own token, so a
 * development server never sees the token of the public one. The last server used is kept too;
 * it is not secret, but keeping it here means one store per app.
 */
class SessionTokenStore(private val store: SecureStore) {
    suspend fun token(config: Nadi2Config): String? = store.read(tokenKey(config))?.takeIf { it.isNotBlank() }

    suspend fun saveToken(config: Nadi2Config, token: String) {
        require(token.isNotBlank()) { "token must not be blank" }
        store.write(tokenKey(config), token)
    }

    suspend fun clearToken(config: Nadi2Config) = store.delete(tokenKey(config))

    /** The server the app used last, or null on first launch. */
    suspend fun lastServer(): String? = store.read(LAST_SERVER_KEY)

    suspend fun saveLastServer(config: Nadi2Config) = store.write(LAST_SERVER_KEY, config.baseUrl)

    companion object {
        const val LAST_SERVER_KEY: String = "server"

        fun tokenKey(config: Nadi2Config): String = "session:${config.baseUrl.trimEnd('/').lowercase()}"
    }
}
