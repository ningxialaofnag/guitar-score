package com.guitarscore.app.telemetry

/**
 * jvm actual：只服务 :ios:app 的单元测试（真实平台是 iOS）。
 *
 * 全部放在内存里：测试不写盘、不读系统设置，也不会污染开发机。
 */
actual fun platformTelemetrySink(): TelemetrySink = InMemoryTelemetrySink()

actual fun platformTelemetrySettings(): TelemetrySettings = InMemoryTelemetrySettings()

actual fun platformDeviceInfo(): DeviceInfo = DeviceInfo(
    model = System.getProperty("os.arch") ?: "jvm",
    osVersion = System.getProperty("os.name") ?: "jvm",
    appVersion = "test",
)

actual fun platformTelemetryClock(): Long = System.currentTimeMillis()

private val jvmMarker = InMemoryOperationMarker()

actual fun platformTelemetryMarker(): OperationMarker = jvmMarker
