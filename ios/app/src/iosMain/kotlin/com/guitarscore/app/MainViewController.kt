package com.guitarscore.app

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIViewController

/** iOS 入口：给 ios/host/main.swift 调用。 */
fun MainViewController(): UIViewController {
    val arguments = NSProcessInfo.processInfo.arguments.filterIsInstance<String>()
    val initialScoreId = LaunchArguments.parseOpenScoreId(arguments)
    return ComposeUIViewController {
        GuitarScoreApp(initialScoreId = initialScoreId)
    }
}
