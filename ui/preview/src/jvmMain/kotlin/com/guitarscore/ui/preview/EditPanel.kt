package com.guitarscore.ui.preview

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.SolveOptions
import com.guitarscore.core.fingering.EditOutcome
import com.guitarscore.core.fingering.FingeringEdit
import com.guitarscore.core.fingering.FingeringEditSession
import com.guitarscore.core.fingering.FingeringKnowledgeBase
import com.guitarscore.core.fingering.FingeringSolverImpl
import com.guitarscore.core.fingering.FingeringSolverSettings
import com.guitarscore.core.fingering.LeftFinger
import com.guitarscore.ui.ScorePageView
import com.guitarscore.ui.edit.FingeringEditOptionView
import com.guitarscore.ui.edit.FingeringEditPanel
import com.guitarscore.ui.edit.fingerSymbol
import com.guitarscore.ui.edit.fingeringEditRows
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/**
 * 指法编辑界面（T-0305）的宿主与验收程序。
 *
 * ## 分工
 *
 * | 层 | 模块 | 负责 |
 * |---|---|---|
 * | 求解与锁定语义 | `:core:fingering` 的 `FingeringEditSession` | 校验编辑、局部重算、保证「重算不覆盖」 |
 * | 面板 | `:ui` 的 `FingeringEditPanel` | 只画 + 上报点击，不碰数据 |
 * | 宿主 | 本文件 | 把两者接起来，并在真实乐谱上跑一段「剧本」产证据 |
 *
 * ## 为什么还要在真实乐谱上再跑一遍
 *
 * 卡上的交付物是一句断言：**重算不覆盖**。`core/fingering` 的单元测试证明了它在小夹具上
 * 成立；这里在黄金集曲目上再走一遍：选一个音 → 改到另一种可行按法 → 整段重算 →
 * 逐字段比对。打印的每个数字都是这次运行算出来的，不是抄的。
 *
 * ## 面板图怎么来的
 *
 * macOS 上 `screencapture` 因缺少屏幕录制权限只能拍到全黑窗口（见
 * `docs/handoff/renderer.md`），所以面板图用 Compose 的**离屏场景**
 * `ImageComposeScene` 渲染：不开窗口、不要权限、CI 也能跑。
 */
fun runEditMode(
    layout: LayoutResult,
    timeline: LinearTimeline,
    scoreName: String,
    outDir: File,
    showWindow: Boolean,
) {
    val solver = FingeringSolverImpl(settings = FingeringSolverSettings())
    val solved = solver.solve(
        timeline,
        FingeringKnowledgeBase().load("standard"),
        SolveOptions(max_candidates = 1, time_budget_ms = 5_000),
    )
    if (solved.candidates.isEmpty()) {
        System.err.println("这台谱面没有解出指法，编辑界面没有可编辑的音")
        return
    }
    val session = FingeringEditSession(timeline, solved)
    val rows = fingeringEditRows(session.current, timeline)
    println("指法编辑：${rows.size} 个可编辑音，已锁 ${session.effectiveLocks.size} 个")

    // ── 剧本：找一个「有第二种可行按法」的音，改过去，再整段重算 ──────────────
    // 挑一个「换弦换品」的改法：只改手指的对比看不出「重算会不会覆盖」这件事有多大风险。
    fun alternativeFor(noteId: String) = session.optionsFor(noteId).firstOrNull { option ->
        option.isCurrent.not() &&
            (option.stringNumber != session.assignmentFor(noteId)?.string_id ||
                option.fret != session.assignmentFor(noteId)?.fret)
    }
    val demo = rows.firstOrNull { row -> alternativeFor(row.noteId) != null }
    var selectedId = demo?.noteId
    var message: String? = null
    var messageIsError = false
    if (demo == null) {
        println("  这台谱面上没有「有两种以上可行按法」的音，剧本跳过")
    } else {
        val alternative = alternativeFor(demo.noteId)
            ?: error("剧本音没有换弦换品的替代按法，逻辑与上一行的筛选不一致")
        val before = session.assignmentFor(demo.noteId)
        when (
            val outcome = session.apply(
                FingeringEdit(demo.noteId, alternative.stringNumber, alternative.fret, alternative.leftFinger),
            )
        ) {
            is EditOutcome.Applied -> {
                val afterEdit = session.assignmentFor(demo.noteId)
                session.reSolveAll()
                val afterReSolve = session.assignmentFor(demo.noteId)
                val kept = afterEdit == afterReSolve
                println(
                    "  剧本音 ${demo.noteId}（${demo.pitchName}）：" +
                        "${describe(before?.string_id, before?.fret, before?.left_finger)} → " +
                        "${describe(afterEdit?.string_id, afterEdit?.fret, afterEdit?.left_finger)}" +
                        "（邻音重算=${outcome.neighborsRecomputed}）；" +
                        "整段重算后 " +
                        describe(afterReSolve?.string_id, afterReSolve?.fret, afterReSolve?.left_finger) + " → " +
                        if (kept) "逐字段不变 ✓" else "被覆盖 ✗",
                )
                messageIsError = !kept
                message = if (kept) "已改指法；整段重算后仍是你改的那一个" else "警告：整段重算覆盖了用户指法"
            }

            is EditOutcome.Rejected -> {
                println("  剧本音 ${demo.noteId} 编辑被拒：${outcome.rejection.code} ${outcome.message}")
                message = "被拒：${outcome.message}"
                messageIsError = true
            }
        }
    }

    // ── 出图：按真实状态把面板离屏渲染成 PNG ────────────────────────────────
    val optionViews = selectedId?.let { id -> optionViewsOf(session, id) } ?: emptyList()
    val png = File(outDir, "edit-panel.png")
    val bytes = renderPanelToPng(session.current, timeline, selectedId, optionViews, message, messageIsError)
    if (bytes == null) {
        System.err.println("  面板离屏渲染不可用（ImageComposeScene 初始化失败），没有产出面板图")
    } else {
        png.writeBytes(bytes)
        println("  面板图 → ${png.path}")
    }

    if (showWindow) {
        openEditWindow(layout, scoreName, session, timeline, selectedId)
    }
    println("  面板与求解器共用同一份锁定语义：界面自己不算指法，也不自己判锁定。")
}

/**
 * 契约的 `FingeringOption` → 面板用的 [FingeringEditOptionView]。
 *
 * 只做字段搬运（`:ui` 不能依赖 `:core:fingering`，所以映射只能在这里）。没有默认值、
 * 没有猜测：`leftFinger` 为 null 就是空弦，`isCurrent` 直接来自求解会话。
 */
private fun optionViewsOf(session: FingeringEditSession, noteId: String): List<FingeringEditOptionView> =
    session.optionsFor(noteId).map { option ->
        FingeringEditOptionView(
            stringNumber = option.stringNumber,
            fret = option.fret,
            leftFinger = option.leftFinger?.number,
            fingerLabel = fingerSymbol(option.leftFinger?.number),
            pitchName = option.pitchName,
            isCurrent = option.isCurrent,
        )
    }

private fun describe(stringNumber: Int?, fret: Int?, finger: Int?): String =
    if (stringNumber == null || fret == null) {
        "（无）"
    } else {
        "${stringNumber}弦${fret}品${fingerSymbol(finger)}"
    }

/** 用 Compose 离屏场景把面板渲染成 PNG；失败返回 null（不抛，避免把整条验收打挂）。 */
private fun renderPanelToPng(
    result: com.guitarscore.contract.FingeringResult,
    timeline: LinearTimeline,
    selectedNoteId: String?,
    options: List<FingeringEditOptionView>,
    message: String?,
    messageIsError: Boolean,
): ByteArray? = runCatching {
    val rows = fingeringEditRows(result, timeline)
    val scene = androidx.compose.ui.ImageComposeScene(
        // ImageComposeScene 的宽高是**像素**，density 是倍数：要 340×780 dp 就得给 680×1560 px。
        // 一开始按 340×900 px 给，实际只有 170×450 dp，选项列表被裁掉了。
        width = 680,
        height = 1560,
        density = androidx.compose.ui.unit.Density(2f),
    ) {
        FingeringEditPanel(
            rows = rows,
            selectedNoteId = selectedNoteId,
            options = options,
            message = message,
            messageIsError = messageIsError,
            modifier = Modifier.fillMaxSize(),
        )
    }
    scene.render().encodeToData(EncodedImageFormat.PNG)?.bytes
}.onFailure { error ->
    System.err.println("  面板离屏渲染失败：${error::class.simpleName}: ${error.message}")
}.getOrNull()

/** 窗口版：左边看谱、右边改指法。点音/点选项都走同一条 `FingeringEditSession` 路径。 */
private fun openEditWindow(
    layout: LayoutResult,
    scoreName: String,
    session: FingeringEditSession,
    timeline: LinearTimeline,
    initialNoteId: String?,
) {
    application {
        var result by remember { mutableStateOf(session.current) }
        var selected by remember { mutableStateOf(initialNoteId) }
        var message by remember { mutableStateOf<String?>(null) }
        var messageIsError by remember { mutableStateOf(false) }
        Window(
            onCloseRequest = ::exitApplication,
            title = "指法编辑 · $scoreName",
            state = rememberWindowState(size = DpSize(1500.dp, 1000.dp)),
        ) {
            val rows = fingeringEditRows(result, timeline)
            val options = selected?.let { optionViewsOf(session, it) } ?: emptyList()
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxWidth(0.62f).aspectRatio(1032f / 1376f)) {
                    ScorePageView(layout = layout, pageIndex = 0, modifier = Modifier.fillMaxSize())
                }
                FingeringEditPanel(
                    rows = rows,
                    selectedNoteId = selected,
                    options = options,
                    message = message,
                    messageIsError = messageIsError,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                    onSelect = { selected = it },
                    onApply = { option ->
                        val noteId = selected
                        if (noteId != null) {
                            when (
                                val outcome = session.apply(
                                    FingeringEdit(
                                        noteId = noteId,
                                        stringNumber = option.stringNumber,
                                        fret = option.fret,
                                        leftFinger = option.leftFinger?.let { LeftFinger.ofNumber(it) },
                                    ),
                                )
                            ) {
                                is EditOutcome.Applied -> {
                                    message = "已改指法（邻音重算=${outcome.neighborsRecomputed}）"
                                    messageIsError = false
                                    result = session.current
                                }

                                is EditOutcome.Rejected -> {
                                    message = "被拒：${outcome.message}"
                                    messageIsError = true
                                }
                            }
                        }
                    },
                    onToggleLock = { noteId ->
                        if (session.isLocked(noteId)) session.unlock(noteId) else session.lock(noteId)
                        messageIsError = false
                        message = if (session.isLocked(noteId)) "已锁定：重算不会改这个音" else "已解锁"
                        result = session.current
                    },
                )
            }
        }
    }
}
