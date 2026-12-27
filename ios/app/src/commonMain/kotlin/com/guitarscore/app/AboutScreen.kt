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
 * 关于与许可：版本、当前实际使用的识谱模型与仍在产品中的第三方组件。
 *
 * 识别主链已改为 DeepSeek Flash API；不再列出已退出 App 的旧 OMR/ONNX 组件。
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
                    title = "DeepSeek Flash · 识谱模型",
                    body = "本应用默认通过 DeepSeek API 调用多模态模型 DeepSeek-V4.1-Flash（模型 ID：deepseek-flash）。\n\n" +
                        "模型代码与权重由 DeepSeek 以 MIT License 发布；本应用不随包分发模型权重，在线 API 服务适用 DeepSeek 的服务条款。也可在设置中接入其他兼容模型，其许可与条款以对应模型为准。",
                    linkLabel = "查看 DeepSeek-V4.1-Flash 模型卡 ↗",
                    linkUrl = "https://huggingface.co/deepseek-ai/DeepSeek-V4.1-Flash",
                )
                AboutCard(
                    title = "PDFBox-Android",
                    body = "安卓端整理原谱页面使用 Tom Roush 的 PDFBox-Android，Apache License 2.0。",
                )
                AboutCard(
                    title = "DeepSeek 模型许可",
                    body = "DeepSeek-V4.1-Flash 的模型代码与权重按 MIT License 发布，许可原文见模型仓库。",
                    linkLabel = "查看 MIT 许可原文 ↗",
                    linkUrl = "https://huggingface.co/deepseek-ai/DeepSeek-V4.1-Flash/blob/main/LICENSE",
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
