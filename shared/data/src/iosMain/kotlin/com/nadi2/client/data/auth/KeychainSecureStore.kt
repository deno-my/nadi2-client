@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.data.auth

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Generic-password items in the iOS Keychain under [service]. Items are readable after the first
 * unlock and never leave this device (no iCloud Keychain sync, no backup to another device).
 */
class KeychainSecureStore(private val service: String = DEFAULT_SERVICE) : SecureStore {
    override suspend fun read(key: String): String? = withCf { cf ->
        val query = cf.dictionary(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to cf.retain(service),
            kSecAttrAccount to cf.retain(key),
            kSecReturnData to kCFBooleanTrue,
            kSecMatchLimit to kSecMatchLimitOne,
        )
        memScoped {
            val result = alloc<CFTypeRefVar>()
            when (val status = SecItemCopyMatching(query, result.ptr)) {
                errSecSuccess -> {
                    val data = CFBridgingRelease(result.value) as NSData
                    NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
                }
                errSecItemNotFound -> null
                else -> error("Keychain read failed ($status)")
            }
        }
    }

    override suspend fun write(key: String, value: String) = withCf { cf ->
        @Suppress("CAST_NEVER_SUCCEEDS")
        val data = (value as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: error("Could not encode value")
        val match = cf.dictionary(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to cf.retain(service),
            kSecAttrAccount to cf.retain(key),
        )
        val changes = cf.dictionary(
            kSecValueData to cf.retain(data),
            kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        )
        when (val status = SecItemUpdate(match, changes)) {
            errSecSuccess -> Unit
            errSecItemNotFound -> {
                val add = cf.dictionary(
                    kSecClass to kSecClassGenericPassword,
                    kSecAttrService to cf.retain(service),
                    kSecAttrAccount to cf.retain(key),
                    kSecValueData to cf.retain(data),
                    kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                )
                val added = SecItemAdd(add, null)
                check(added == errSecSuccess) { "Keychain write failed ($added)" }
            }
            else -> error("Keychain update failed ($status)")
        }
    }

    override suspend fun delete(key: String) = withCf { cf ->
        val query = cf.dictionary(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to cf.retain(service),
            kSecAttrAccount to cf.retain(key),
        )
        val status = SecItemDelete(query)
        check(status == errSecSuccess || status == errSecItemNotFound) { "Keychain delete failed ($status)" }
    }

    /** Core Foundation objects made for one call, released when it ends. */
    private class CfScope {
        private val owned = mutableListOf<CFTypeRef?>()

        fun retain(value: Any): CFTypeRef? = CFBridgingRetain(value).also { owned += it }

        fun dictionary(vararg entries: Pair<CFTypeRef?, CFTypeRef?>): CFMutableDictionaryRef? {
            val dict = CFDictionaryCreateMutable(
                null,
                entries.size.convert(),
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            )
            for ((k, v) in entries) CFDictionaryAddValue(dict, k, v)
            owned += dict
            return dict
        }

        fun releaseAll() {
            owned.asReversed().forEach { if (it != null) CFRelease(it) }
            owned.clear()
        }
    }

    private inline fun <T> withCf(block: (CfScope) -> T): T {
        val cf = CfScope()
        try {
            return block(cf)
        } finally {
            cf.releaseAll()
        }
    }

    companion object {
        const val DEFAULT_SERVICE: String = "com.nadi2.client"
    }
}
