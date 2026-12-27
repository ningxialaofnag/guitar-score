package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * R48：首启「上手速览」。G-43 指出首次启动直接进曲库，看谱页又没有常驻控件，
 * 新用户不知道点哪里、怎么翻页、功能在哪。这里用一页短说明补上：
 * 看谱五种手势 + 三个最常找的入口；「开始使用」之后才进曲库，并记住已看过。
 *
 * R52：同一页也挂在「设置 → 操作说明」和看谱「工具 → 操作说明」，之后可以随时回看；
 * 首次启动的「跳过」改成看得见的文字按钮，明暗两套卡片都用细边把分组圈出来。
 */
internal data class WelcomeGuideRow(val title: String, val detail: String)

internal val WELCOME_GUIDE_GESTURES: List<WelcomeGuideRow> = listOf(
    WelcomeGuideRow("轻点中间", "显示或收起顶栏、底部页码与播放键。"),
    WelcomeGuideRow("点按左右两侧", "点左边回上一页，点右边翻下一页。"),
    WelcomeGuideRow("左右轻扫", "同样翻页。放大后，横滑用来移动谱面。"),
    WelcomeGuideRow("双击中间", "打开显示选项：缩放、指法标注、半页翻页。"),
    WelcomeGuideRow("长按谱面", "进入手写批注。"),
)

internal val WELCOME_GUIDE_PLACES: List<WelcomeGuideRow> = listOf(
    WelcomeGuideRow(
        "顶栏最右的「•••」（工具）",
        "演奏模式、指法编辑、实时校准、播放速度、循环、自动翻页、伴奏音频、调音器、节拍器。",
    ),
    WelcomeGuideRow("翻页踏板或外接键盘", "PageDown 或 → 下一页，PageUp 或 ← 上一页。"),
    WelcomeGuideRow("曲库的「＋ 添加」", "识别导入、导入 MusicXML、导入原谱、扫描原谱。"),
)

@Composable
internal fun WelcomeGuideScreen(firstRun: Boolean, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (firstRun) 24.dp else 10.dp,
                    end = 24.dp,
                    top = 6.dp,
                    bottom = 2.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!firstRun) {
                ChromeIconButton(
                    onClick = onClose,
                    description = "返回",
                    icon = AppIcon.BACK,
                )
            }
            BasicText(
                text = "上手速览",
                style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = INK),
            )
            if (firstRun) {
                Spacer(Modifier.weight(1f))
                BasicText(
                    text = "跳过",
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onClose)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = ACCENT),
                )
            }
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
                    .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            ) {
                BasicText(
                    text = "看谱时控件默认收起。记住下面几种手势，就能从第一页读到下一页。",
                    style = TextStyle(fontSize = 15.sp, color = MUTED, lineHeight = 22.sp),
                )
                Spacer(Modifier.height(14.dp))
                WelcomeGuideCard("看谱手势", WELCOME_GUIDE_GESTURES)
                Spacer(Modifier.height(12.dp))
                WelcomeGuideCard("哪里找功能", WELCOME_GUIDE_PLACES)
                Spacer(Modifier.height(12.dp))
                BasicText(
                    text = "以后可以在「设置 → 操作说明」再看一遍。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = "看谱时，也可以在顶栏的「•••」里打开「操作说明」。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            BasicText(
                text = if (firstRun) "开始使用" else "返回",
                modifier = Modifier
                    .widthIn(min = 260.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ACCENT)
                    .clickable(role = Role.Button, onClick = onClose)
                    .padding(vertical = 14.dp),
                style = TextStyle(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ON_ACCENT,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

@Composable
private fun WelcomeGuideCard(title: String, rows: List<WelcomeGuideRow>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .border(1.dp, DIVIDER, RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        BasicText(
            text = title,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
        )
        for (row in rows) {
            Spacer(Modifier.height(12.dp))
            Column {
                BasicText(
                    text = row.title,
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = row.detail,
                    style = TextStyle(fontSize = 13.sp, color = MUTED, lineHeight = 19.sp),
                )
            }
        }
    }
}
