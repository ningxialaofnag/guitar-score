package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 关于与许可（R3 产品化）：版本 + 必须声明的开源许可与致谢。
 *
 * 不再把「本机识别状态 · ONNX Runtime x · 6 个模型齐备」这类设备自检写到这一页。
 * 许可声明仍是原文要求的那几句（homr / AGPL-3.0、模型 CC BY-SA 4.0、ONNX Runtime MIT）。
 */
@Composable
internal fun AboutScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val ink = INK
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 24.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChromeIconButton(onClick = onBack, description = "返回", icon = AppIcon.BACK)
            BasicText(
                text = "关于与许可",
                style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = INK),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CARD)
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                ) {
                    BasicText(
                        text = "GuitarScore",
                        style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = INK),
                    )
                    Spacer(Modifier.height(3.dp))
                    BasicText(
                        text = "古典吉他智能谱务系统",
                        style = TextStyle(fontSize = 14.sp, color = MUTED),
                    )
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = "版本 ${appVersionLabel()}",
                        style = TextStyle(fontSize = 13.sp, color = MUTED),
                    )
                }

                BasicText(
                    text = "许可与致谢",
                    modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
                )

                AboutCard(
                    title = "GuitarScore",
                    body = "本应用的代码以 Apache License 2.0 发布。",
                )
                AboutCard(
                    title = "homr · 乐谱识别",
                    body = "Uses homr (https://github.com/liebharc/homr), licensed under AGPL-3.0.\n\n" +
                        "本应用的乐谱识别功能基于 homr；相关的移植与修改按 AGPL-3.0-or-later 发布，" +
                        "对应源码随本项目仓库提供。",
                    linkLabel = "查看 homr ↗",
                    linkUrl = "https://github.com/liebharc/homr",
                )
                AboutCard(
                    title = "homr 模型",
                    body = "识别模型来自 homr contributors，按 CC BY-SA 4.0 许可。",
                )
                AboutCard(
                    title = "ONNX Runtime",
                    body = "本机识别使用 Microsoft ONNX Runtime，MIT 许可。",
                )
                AboutCard(
                    title = "PDFBox-Android",
                    body = "安卓端整理原谱页面使用 Tom Roush 的 PDFBox-Android，Apache License 2.0。",
                )
                AboutCard(
                    title = "许可原文",
                    body = "完整许可文本随应用提供，可离线查阅。",
                    linkLabel = "查看 AGPL-3.0 全文 ↗",
                    linkUrl = "https://www.gnu.org/licenses/agpl-3.0.html",
                )
            }
        }
    }
}

@Composable
private fun AboutCard(
    title: String,
    body: String,
    linkLabel: String? = null,
    linkUrl: String? = null,
) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        BasicText(
            text = title,
            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
        )
        Spacer(Modifier.height(6.dp))
        BasicText(text = body, style = TextStyle(fontSize = 13.sp, color = INK, lineHeight = 20.sp))
        if (linkUrl != null && linkLabel != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = linkLabel,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(ACCENT)
                    .clickable { uriHandler.openUri(linkUrl) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                style = TextStyle(fontSize = 13.sp, color = ON_ACCENT),
            )
        }
    }
}
