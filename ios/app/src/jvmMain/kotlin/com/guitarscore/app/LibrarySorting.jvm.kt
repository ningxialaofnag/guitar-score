package com.guitarscore.app

import java.text.Collator
import java.util.Locale

internal actual fun libraryLocaleCompare(a: String, b: String): Int =
    Collator.getInstance(Locale.CHINA).compare(a, b)
