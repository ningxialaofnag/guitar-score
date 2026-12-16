package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.omr.QueuedProofreading

/**
 * 顶部/底部不碍事的细条：不改变当前页面，只显示识别进度。点击进入队列。
 */
@Composable
internal fun RecognitionQueueBar(
    queue: RecognitionQueue<QueuedProofreading>,
    onOpen: () -> Unit,
) {
    if (queue.jobs.isEmpty()) return
    val percent = queue.running?.let { recognitionProgressPercent(it.progress) }
        ?: if (queue.hasUnfinished) 0 else 100
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CARD)
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = queue.headline,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (queue.failedCount > 0) {
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = "失败 ${queue.failedCount}",
                    style = TextStyle(fontSize = 11.sp, color = Color(0xFFB3261E)),
                )
            }
            if (queue.doneCount > 0) {
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = "已完成 ${queue.doneCount}",
                    style = TextStyle(fontSize = 11.sp, color = TOOL_GREEN),
                )
            }
            Spacer(Modifier.width(8.dp))
            BasicText(text = "查看队列 ›", style = TextStyle(fontSize = 12.sp, color = ACCENT))
        }
        if (queue.hasUnfinished) {
            Spacer(Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(DISABLED_BG),
            ) {
                if (percent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((percent / 100f).coerceIn(0.01f, 1f))
                            .height(3.dp)
                            .background(ACCENT),
                    )
                }
            }
        }
    }
}

@Composable
internal fun RecognitionQueueScreen(
    queue: RecognitionQueue<QueuedProofreading>,
    onOpenJob: (RecognitionJob<QueuedProofreading>) -> Unit,
    onOpenSaved: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearFinished: () -> Unit,
    onAddFile: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PAPER)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = "识别队列",
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = INK),
                )
                Spacer(Modifier.height(6.dp))
                BasicText(
                    text = "排队 ${queue.queuedCount} 页 · 识别中 ${if (queue.running == null) 0 else 1} 页 · " +
                        "已完成 ${queue.doneCount} 页 · 失败 ${queue.failedCount} 页",
                    style = TextStyle(fontSize = 14.sp, color = MUTED),
                )
                BasicText(
                    text = "应用在前台时继续识别；退到系统后台不保证继续推理。原乐谱已先归档。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
            QueueAction("添加文件", primary = true, onClick = onAddFile)
            Spacer(Modifier.width(8.dp))
            QueueAction("清理已结束", enabled = queue.jobs.any { it.status !in setOf(
                RecognitionJobStatus.QUEUED,
                RecognitionJobStatus.RUNNING,
            ) }, onClick = onClearFinished)
            Spacer(Modifier.width(8.dp))
            QueueAction("返回", onClick = onBack)
        }
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (queue.jobs.isEmpty()) {
                BasicText(
                    text = "还没有后台识别任务。点「添加文件」把图片/PDF 排进队列；PDF 的「全部页」在「识别导入」里。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
            }
            for (job in queue.jobs) {
                QueueJobCard(
                    job = job,
                    onCancel = { onCancel(job.id) },
                    onRetry = { onRetry(job.id) },
                    onRemove = { onRemove(job.id) },
                    onOpenJob = { onOpenJob(job) },
                    onOpenSaved = { job.scoreId?.let(onOpenSaved) },
                )
            }
        }
    }
}

@Composable
private fun QueueJobCard(
    job: RecognitionJob<QueuedProofreading>,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onOpenJob: () -> Unit,
    onOpenSaved: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CARD)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = job.displayTitle,
                    style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = INK),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                BasicText(
                    text = if (job.originalId == null) "原乐谱未归档" else "原乐谱已留存 · ${job.id}",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(10.dp))
            val color = when (job.status) {
                RecognitionJobStatus.RUNNING -> ACCENT
                RecognitionJobStatus.DONE -> TOOL_GREEN
                RecognitionJobStatus.FAILED -> Color(0xFFB3261E)
                RecognitionJobStatus.QUEUED -> ACCENT
                RecognitionJobStatus.CANCELLED -> MUTED
            }
            BasicText(
                text = if (job.status == RecognitionJobStatus.DONE && job.scoreId != null) {
                    "已生成指法谱"
                } else {
                    job.status.label
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(DISABLED_BG)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color),
                maxLines = 1,
            )
        }
        when (job.status) {
            RecognitionJobStatus.RUNNING -> {
                val percent = recognitionProgressPercent(job.progress)
                Spacer(Modifier.height(10.dp))
                BasicText(
                    text = "${job.progress} · ${percent}%",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(DISABLED_BG),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((percent / 100f).coerceIn(0.01f, 1f))
                            .height(4.dp)
                            .background(ACCENT),
                    )
                }
            }
            RecognitionJobStatus.QUEUED -> {
                Spacer(Modifier.height(8.dp))
                BasicText(text = "等待前一页完成", style = TextStyle(fontSize = 12.sp, color = MUTED))
            }
            else -> Unit
        }
        if (job.message != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = job.message,
                style = TextStyle(
                    fontSize = 13.sp,
                    color = if (job.status == RecognitionJobStatus.DONE) ACCENT else Color(0xFFB3261E),
                ),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (job.status) {
                RecognitionJobStatus.RUNNING, RecognitionJobStatus.QUEUED -> {
                    QueueAction("取消", onClick = onCancel)
                }
                RecognitionJobStatus.FAILED, RecognitionJobStatus.CANCELLED -> {
                    QueueAction("重试", primary = true, onClick = onRetry)
                    QueueAction("移除", onClick = onRemove)
                }
                RecognitionJobStatus.DONE -> {
                    QueueAction("校对", primary = true, onClick = onOpenJob)
                    if (job.scoreId != null) {
                        QueueAction("打开指法谱", onClick = onOpenSaved)
                    }
                    QueueAction("移除", onClick = onRemove)
                }
            }
        }
    }
}

@Composable
private fun QueueAction(
    label: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    !enabled -> DISABLED_BG
                    primary -> ACCENT
                    else -> DISABLED_BG
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        style = TextStyle(
            fontSize = 13.sp,
            color = when {
                !enabled -> DISABLED_FG
                primary -> Color.White
                else -> ACCENT
            },
        ),
        maxLines = 1,
    )
}
