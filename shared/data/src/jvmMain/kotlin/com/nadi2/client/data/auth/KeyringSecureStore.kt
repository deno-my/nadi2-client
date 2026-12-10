package com.nadi2.client.data.auth

import com.github.javakeyring.Keyring
import com.github.javakeyring.PasswordAccessException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The OS keyring on the desktop: the login Keychain on macOS, Credential Manager on Windows and
 * the Secret Service (GNOME Keyring, KWallet) on Linux. Entries are stored under [service].
 */
class KeyringSecureStore(
    private val keyring: Keyring,
    private val service: String = DEFAULT_SERVICE,
) : SecureStore {
    override suspend fun read(key: String): String? = withContext(Dispatchers.IO) {
        try {
            keyring.getPassword(service, key)
        } catch (e: PasswordAccessException) {
            // The keyring reports a missing entry this way too.
            null
        }
    }

    override suspend fun write(key: String, value: String) = withContext(Dispatchers.IO) {
        keyring.setPassword(service, key, value)
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        try {
            keyring.deletePassword(service, key)
        } catch (e: PasswordAccessException) {
            // Nothing to delete.
        }
    }

    companion object {
        const val DEFAULT_SERVICE: String = "com.nadi2.client"

        /**
         * The OS keyring, or null when this machine has none the library can reach (for example a
         * Linux desktop without a Secret Service).
         */
        fun createOrNull(service: String = DEFAULT_SERVICE): KeyringSecureStore? =
            runCatching { KeyringSecureStore(Keyring.create(), service) }.getOrNull()
    }
}
