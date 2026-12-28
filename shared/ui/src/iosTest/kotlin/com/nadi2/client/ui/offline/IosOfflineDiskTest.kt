@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.nadi2.client.ui.offline

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.writeToFile

class IosOfflineDiskTest {
    private val folder = NSTemporaryDirectory().trimEnd('/') + "/" + NSUUID().UUIDString

    @AfterTest
    fun clean() {
        NSFileManager.defaultManager.removeItemAtPath(folder, null)
    }

    @Test
    fun keepsWhatItIsGivenAndOutOfBackups() {
        NSFileManager.defaultManager.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        byteArrayOf(1, 2, 3).usePinned { NSData.create(bytes = it.addressOf(0), length = 3u) }.writeToFile("$folder/outside", atomically = true)
        checkOfflineDisk(IosOfflineDisk("$folder/new/offline"), "$folder/outside")
        val flags = NSURL.fileURLWithPath("$folder/new/offline", isDirectory = true).resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), null)
        assertEquals<Any?>(true, flags?.get(NSURLIsExcludedFromBackupKey))
    }
}
