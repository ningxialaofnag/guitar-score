package com.guitarscore.app

import platform.Foundation.NSString
import platform.Foundation.localizedStandardCompare

internal actual fun libraryLocaleCompare(a: String, b: String): Int {
    val result = (a as NSString).localizedStandardCompare(b)
    return when {
        result < 0 -> -1
        result > 0 -> 1
        else -> 0
    }
}
