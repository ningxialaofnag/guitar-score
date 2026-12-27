package com.guitarscore.app

import platform.Foundation.NSNotificationCenter

/**
 * Swift 宿主（ios/host/main.swift）监听这个通知并更新
 * UIViewController.supportedInterfaceOrientations；窗口几何切换也在宿主完成，
 * 因为 Kotlin/Native 侧拿不到稳定的 UIWindowScene 生命周期。
 */
private const val READING_ORIENTATION_NOTIFICATION = "GuitarScoreReadingOrientationChanged"

actual fun setReadingPortraitLock(enabled: Boolean) {
    NSNotificationCenter.defaultCenter.postNotificationName(
        READING_ORIENTATION_NOTIFICATION,
        null,
        mapOf<Any?, Any?>("portrait" to enabled),
    )
}
