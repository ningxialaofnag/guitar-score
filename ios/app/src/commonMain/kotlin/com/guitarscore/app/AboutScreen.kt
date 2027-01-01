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
 * 当前识别主链是本机识别宿主中的 Copisteria v12 本地检测器（CPU），
 * 不调用云端模型，也没有其他模型配置入口；不再列出已退出的云端模型。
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

                for (card in aboutLicenseCards()) {
                    AboutCard(
                        title = card.title,
                        body = card.body,
                        linkLabel = card.linkLabel,
                        linkUrl = card.linkUrl,
                    )
                }
            }
        }
    }
}

/** 关于页的许可证/模型卡片内容（独立成纯数据，便于 JVM 单测核对文案与链接）。 */
internal data class AboutLicenseCard(
    val title: String,
    val body: String,
    val linkLabel: String? = null,
    val linkUrl: String? = null,
)

internal fun aboutLicenseCards(): List<AboutLicenseCard> = listOf(
    AboutLicenseCard(
        title = "GuitarScore",
        body = "本应用主体以 CC BY-NC 4.0（禁止商业用途）发布。" +
            "使用和传播须保留原作者署名及本许可声明；未经作者书面许可，" +
            "不得用于任何商业目的或直接/间接获利。",
    ),
    AboutLicenseCard(
        title = "本机识谱 · Copisteria v12 本地检测器",
        body = "当前识谱使用已验证的本机检测器 copisteria/copista-28m+v12-geometry" +
            "（模型版本 v12，检测器固定在本机 CPU 上运行）。应用通过本机识别宿主" +
            "（当前默认地址 127.0.0.1:18788）调用它；不调用云端 API 或大语言模型，" +
            "设置中也没有切换其他模型或云端模型的入口。\n\n" +
            "使用识别功能需要先在本机准备好识别宿主环境与模型权重；本应用不随包分发模型权重。",
    ),
    AboutLicenseCard(
        title = "PDFBox-Android",
        body = "安卓端整理原谱页面使用 Tom Roush 的 PDFBox-Android，Apache License 2.0。",
    ),
    AboutLicenseCard(
        title = "Copisteria 代码许可",
        body = "Copisteria 的代码由 KobiMusic 以 Apache License 2.0 发布" +
            "（Copyright 2026 KobiMusic）。使用或再分发时须保留版权声明与 NOTICE 致谢" +
            "（并标明改动）。NOTICE 致谢：copisteria, https://github.com/kobimusic/copisteria。",
        linkLabel = "查看 Copisteria 源码仓库 ↗",
        linkUrl = "https://github.com/kobimusic/copisteria",
    ),
    AboutLicenseCard(
        title = "Copisteria 模型权重",
        body = "当前检测器使用 copista-28m 的符号检测权重与 evidence-2m 证据模型权重，" +
            "由本机识别宿主环境提供，来源为 Hugging Face 的 kobimusic/copista-28m。" +
            "模型权重不随本应用打包分发；权重许可与使用条款以其模型卡为准。",
        linkLabel = "查看 copista-28m 模型卡 ↗",
        linkUrl = "https://huggingface.co/kobimusic/copista-28m",
    ),
)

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
