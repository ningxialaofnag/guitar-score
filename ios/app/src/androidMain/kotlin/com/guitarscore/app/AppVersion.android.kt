package com.guitarscore.app

actual fun appVersionLabel(): String {
    val context = AndroidHost.context()
    return runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName ?: "0.2.0"
    }.getOrDefault("0.2.0")
}
