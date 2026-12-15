package com.guitarscore.app

/**
 * 安卓：从应用 assets 读随包资源（Scores/、Models/）。
 *
 * 资源由 `:android:app` 的 assets 目录打包（黄金集五首与 homr 模型，模型不入仓库、
 * 构建时从 HOMR_MODELS_DIR 复制）。读不到返回 null，界面显示「找不到曲谱资源」。
 */
actual fun readBundledAsset(relativePath: String): ByteArray? = AndroidHost.readAsset(relativePath)
