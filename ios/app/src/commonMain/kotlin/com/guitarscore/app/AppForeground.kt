package com.guitarscore.app

import androidx.compose.runtime.Composable

/**
 * 应用此刻是否在前台并处于活跃状态。
 *
 * 定时翻页这类「按真实时间走表」的界面功能不能把用户切到别的 App、锁屏或从控制中心
 * 盖住屏幕的时间也算进去：离开前台就暂停，回来从当前页重新计一个完整间隔。
 */
@Composable
internal expect fun rememberAppForeground(): Boolean
