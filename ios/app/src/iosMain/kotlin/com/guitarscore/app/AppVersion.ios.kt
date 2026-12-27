package com.guitarscore.app

import platform.Foundation.NSBundle

actual fun appVersionLabel(): String {
    val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
    val build = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") as? String
    val v = version?.takeIf { it.isNotBlank() } ?: "0.2.0"
    return if (build.isNullOrBlank()) v else "$v ($build)"
}
