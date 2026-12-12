package com.nadi2.client.core

/** [size] bytes from the platform's cryptographically secure random source. */
expect fun secureRandomBytes(size: Int): ByteArray
