package com.nadi2.client.core

import platform.Foundation.NSBundle

/** `MARKETING_VERSION` of the Xcode project, as the build wrote it into the app's Info.plist. */
actual fun installedVersion(): String? = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
