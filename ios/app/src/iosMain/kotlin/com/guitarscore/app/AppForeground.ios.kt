package com.guitarscore.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification

/**
 * iOS 侧用系统活跃状态通知驱动：切到后台、锁屏、控制中心等都会先 Resign，
 * 回到 App 再 Become。这里只暴露状态，定时器由共享界面暂停与重排。
 */
@Composable
internal actual fun rememberAppForeground(): Boolean {
    var foreground by remember { mutableStateOf(true) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val resign = center.addObserverForName(
            name = UIApplicationWillResignActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { foreground = false }
        val become = center.addObserverForName(
            name = UIApplicationDidBecomeActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { foreground = true }
        onDispose {
            center.removeObserver(resign)
            center.removeObserver(become)
        }
    }
    return foreground
}
