package com.guitarscore.app.android

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.guitarscore.app.AndroidHost
import com.guitarscore.app.AndroidPedalBridge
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
            // T-0402：让根节点持有焦点并在预览阶段收硬件按键。Compose 在「无焦点时
            // 首次按导航键（PageDown 等）」会先拿这个 DOWN 去请求焦点、事件到不了
            // Activity.dispatchKeyEvent；根节点先聚焦后，踏板键才能稳定交给演奏会话。
            val pedalFocus = remember { FocusRequester() }
            Box(
                Modifier
                    .focusRequester(pedalFocus)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        if (event.type == KeyEventType.KeyDown &&
                            native.action == KeyEvent.ACTION_DOWN &&
                            native.repeatCount == 0
                        ) {
                            // 未映射/无会话时返回 false，事件继续给 Compose 与系统。
                            AndroidPedalBridge.handleKey(native.keyCode)
                        } else {
                            false
                        }
                    },
            ) {
                GuitarScoreApp()
            }
            LaunchedEffect(Unit) {
                runCatching { pedalFocus.requestFocus() }
            }
        }
    }

    /**
     * T-0402 兜底：根节点没拿到焦点时（例如系统抢走焦点），按键仍会尝试在
     * Activity 层交给演奏会话。只在演奏模式注册了会话时消费；未知键与无会话时
     * 原样交回系统。长按重复不转发，避免按住踏板一次翻多行。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (AndroidPedalBridge.handleKey(event.keyCode)) return true
        }
        return super.dispatchKeyEvent(event)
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
