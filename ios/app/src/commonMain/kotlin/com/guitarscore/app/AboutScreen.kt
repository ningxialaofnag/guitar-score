package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.omr.recognitionModelStatus

/** About / licenses: required homr + weight attribution, ONNX Runtime, and app license. */
@Composable
internal fun AboutScreen(onBack: () -> Unit) {
    val modelStatus = remember { recognitionModelStatus() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = "关于与许可",
                style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = INK),
                modifier = Modifier.weight(1f),
            )
            BasicText(
                text = "返回设置",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(ACCENT)
                    .clickable(onClick = onBack)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                style = TextStyle(fontSize = 14.sp, color = androidx.compose.ui.graphics.Color.White),
            )
        }
        Spacer(Modifier.height(14.dp))
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            LicenseCard(
                title = "古典吉他智能谱务系统",
                body = "应用主体代码以 Apache License 2.0 发布。",
            )
            LicenseCard(
                title = "Uses homr",
                body = "本应用的乐谱识别功能使用了 homr（https://github.com/liebharc/homr），" +
                    "licensed under AGPL-3.0（含 homr app permission）。\n\n" +
                    "core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/homr/ 下的移植代码与修改" +
                    "继续按 AGPL-3.0-or-later 发布；对应源码随本项目仓库提供。\n\n" +
                    "homr 的 app permission 允许与采用其他许可的应用组合，条件是 homr 代码及其修改" +
                    "仍按 AGPL 公开源码，并在显著位置声明：Uses homr (https://github.com/liebharc/homr), " +
                    "licensed under AGPL-3.0。",
                linkLabel = "打开 homr 仓库 ↗",
                linkUrl = "https://github.com/liebharc/homr",
            )
            LicenseCard(
                title = "homr 许可原文",
                body = "仓库保留 core/omr/LICENSE-HOMR.md 与 core/omr/LICENSE-AGPL-3.0.txt 两份原文；" +
                    "应用包 Licenses/ 目录也随附同一份 LICENSE-HOMR.md 与 AGPL-3.0 全文，供离线查阅。",
                linkLabel = "查看 AGPL-3.0 全文 ↗",
                linkUrl = "https://www.gnu.org/licenses/agpl-3.0.html",
            )
            LicenseCard(
                title = "homr model weights",
                body = "识别权重来自 homr contributors（https://github.com/liebharc/homr），" +
                    "licensed under CC BY-SA 4.0。\n\n" +
                    "随应用分发的是官方未修改的 6 个 ONNX 模型（segnet、encoder、decoder、" +
                    "staff relations、staff pieces、numbers）；如后续微调或量化后对外分发，" +
                    "修改后的权重同样按 CC BY-SA 4.0 公开。",
            )
            LicenseCard(
                title = "ONNX Runtime 1.20.0",
                body = "设备端模型推理使用 Microsoft ONNX Runtime（MIT License）。" +
                    "应用包 Licenses/ 目录随附 ONNX Runtime 的 LICENSE 与 ThirdPartyNotices。",
            )
            LicenseCard(
                title = "本机识别状态",
                body = modelStatus,
            )
        }
    }
}

@Composable
private fun LicenseCard(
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
                style = TextStyle(fontSize = 13.sp, color = androidx.compose.ui.graphics.Color.White),
            )
        }
    }
}
