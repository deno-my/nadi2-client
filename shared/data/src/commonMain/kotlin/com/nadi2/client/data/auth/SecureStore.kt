package com.nadi2.client.data.auth

/**
 * Small key-value storage for secrets, backed by the platform's secure storage: the Keychain on iOS,
 * the Android Keystore on Android, and the OS keyring on the desktop. Implementations may throw when
 * the platform store refuses; callers report that as a failed sign-in or sign-out.
 */
interface SecureStore {
    suspend fun read(key: String): String?

    suspend fun write(key: String, value: String)

    suspend fun delete(key: String)
}

/**
 * Keeps values in memory only, so they are gone when the app quits. Used by tests, the web app and
 * as the desktop fallback when no OS keyring is available.
 */
class InMemorySecureStore : SecureStore {
    private val values = mutableMapOf<String, String>()

    override suspend fun read(key: String): String? = values[key]

    override suspend fun write(key: String, value: String) {
        values[key] = value
    }

    override suspend fun delete(key: String) {
        values.remove(key)
    }
}
