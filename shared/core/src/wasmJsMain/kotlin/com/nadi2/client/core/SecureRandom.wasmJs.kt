package com.nadi2.client.core

/** [size] bytes from the browser's `crypto.getRandomValues`, as hex, two digits a byte. */
@Suppress("UNUSED_PARAMETER")
private fun randomHex(size: Int): String = js(
    "Array.from(globalThis.crypto.getRandomValues(new Uint8Array(size)), (b) => b.toString(16).padStart(2, '0')).join('')",
)

actual fun secureRandomBytes(size: Int): ByteArray {
    if (size == 0) return ByteArray(0)
    val hex = randomHex(size)
    return ByteArray(size) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
