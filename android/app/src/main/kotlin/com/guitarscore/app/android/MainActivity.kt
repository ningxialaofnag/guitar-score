package com.guitarscore.app.android

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.guitarscore.app.AndroidHost
import com.guitarscore.app.GuitarScoreApp

/**
 * 安卓入口（T-0303）：把 Activity 交给 [AndroidHost]（资产/目录/选择器/权限），
 * 然后直接组合共享的 [GuitarScoreApp]（与 iOS 同一份 commonMain 界面）。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidHost.install(this)
        enableEdgeToEdge()
        setContent {
            GuitarScoreApp()
        }
    }

    override fun onDestroy() {
        AndroidHost.detach(this)
        super.onDestroy()
    }

    @Deprecated("Activity Result API 在库模块不可用；选择器回调经 AndroidHost 转发")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        AndroidHost.onActivityResult(requestCode, resultCode, data)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        AndroidHost.onRequestPermissionsResult(
            requestCode = requestCode,
            granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED,
        )
    }
}
