package com.guitarscore.core.musicxml

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.KeySignature

/*
 * 导入期「补出记谱者省略的 <accidental>」所需的纯换算。
 *
 * ## 为什么导入层要补
 *
 * MusicXML 的 `<accidental>` 是**可选**元素：`<pitch><alter>` 已经给出绝对音高，
 * 记号只是排版信息。不少生成器（含部分打谱软件的导出）只写 `alter`、不写
 * `<accidental>`。这类谱面的乐理语义是完整的，只是没有把「这里要画一个升号」
 * 写出来——是**记谱者的省略**，不是错误。
 *
 * 但下游 `core/semantic` 的 `validate` 要求「`alter` ≠ 当前作用域值时必须显式写
 * 记号」（否则无法区分“忘了写”和“确实要奏这个音”），于是这类文件会被报一排
 * `ACCIDENTAL_REQUIRED`。裁决（lead，T-0103 补充）：**由导入层按「调号 + alter」
 * 补出 `accidental_display`，`validate` 保持严格判定不变**。
 *
 * ## 口径与 `core/semantic` 的 `AccidentalResolver` 完全一致
 *
 * 补记号的判定跑一遍与 `AccidentalResolver` 相同的状态机：
 *
 * - **R1 调号基线**：该小节生效的最后一个 `KeySignature.fifths`（越界的丢掉，缺省 0）。
 * - **R2/R3 同小节同音名同八度**：状态键 = `(音名, 八度)`，过小节线清空。
 * - **R4 临时记号是绝对 alter**：源文件写了 `<accidental>` 就直接覆盖状态。
 * - **R5 跨小节延音线**：链首所在小节把链首的 alter 种进终点所在小节的状态。
 * - **多声部共享状态**：契约 §5 的状态键没有声部/谱表维度，与本模块一致。
 * - **装饰音参与状态机**，解析顺序 `onset → 装饰音优先 → 声部 → note_id`。
 *
 * 判定（与 lead 的口径逐条对应）：
 *
 * 1. `alter` ≠ 作用域值、源文件**没写** `<accidental>` → **补**对应记号；
 * 2. `alter` = 作用域值、源文件**写了** → 保留原样（可能是提醒性/courtesy 记号）；
 * 3. `alter` = 作用域值、源文件**没写** → **不补**（本来就不需要）；
 * 4. 源文件写了但值与 `alter` 矛盾 → 保留源文件（那是源数据问题，交给 `validate`）。
 *
 * 补出来的记号与写出来的记号在 `Score` 里**无法区分**：`Event` 没有
 * “记号来源”字段，且契约不允许为这一版导入加字段。这里按「补出来的与写出来的
 * 一样处理」——导出器会把它当普通记号写回 `<accidental>`，因此往返仍然幂等；
 * 需要回溯来源时只能靠本模块 README 的说明，不查 `unparsed_nodes`（那不是“未解析
 * 节点”，是导入层补全的记谱信息，放进 `unparsed_nodes` 会破坏往返的字段相等）。
 *
 * ## 与 `core/semantic` 的边界
 *
 * 本文件**不依赖** `core/semantic`（依赖方向只有 contracts/model → musicxml），
 * 所以状态机与调号换算在这里有一份独立实现。两份必须同口径：改 `AccidentalResolver`
 * 的 R1–R5 时，这里的判定与测试要一起改。
 */
internal object AccidentalInference {

    /** 契约 `AccidentalDisplay` → 绝对 alter（R4：不是相对调号的增量）。 */
    fun absoluteAlterOf(display: AccidentalDisplay): Int = when (display) {
        AccidentalDisplay.NATURAL -> 0
        AccidentalDisplay.SHARP -> 1
        AccidentalDisplay.FLAT -> -1
        AccidentalDisplay.DOUBLE_SHARP -> 2
        AccidentalDisplay.DOUBLE_FLAT -> -2
    }

    /**
     * 书写 alter → 该画的记号。
     *
     * 调用方保证 `alter ∈ -2..2`（导入期已把越界的 `<pitch>` 落成休止并保留原文），
     * 越界返回 null 只作防御，不静默编一个记号。
     */
    fun displayOfAlter(alter: Int): AccidentalDisplay? = when (alter) {
        0 -> AccidentalDisplay.NATURAL
        1 -> AccidentalDisplay.SHARP
        2 -> AccidentalDisplay.DOUBLE_SHARP
        -1 -> AccidentalDisplay.FLAT
        -2 -> AccidentalDisplay.DOUBLE_FLAT
        else -> null
    }

    /** R1：该小节生效的调号五度圈位置；没有调号（或越界被丢）时为 0。 */
    fun fifthsAt(keySignatures: List<KeySignature>, measureIndex: Int): Int =
        keySignatures.lastOrNull { it.measure_index <= measureIndex }?.fifths ?: 0

    /** 调号给某个音名的 alter。大调/小调共用同一组升降号，所以只看 `fifths`。 */
    fun keyAlterOf(stepIndex: Int, fifths: Int): Int = when {
        fifths > 0 && stepIndex in SHARP_ORDER.take(fifths) -> 1
        fifths < 0 && stepIndex in FLAT_ORDER.take(-fifths) -> -1
        else -> 0
    }

    /** 升号出现顺序：F C G D A E B（音名下标 C=0..B=6）。 */
    private val SHARP_ORDER: List<Int> = listOf(3, 0, 4, 1, 5, 2, 6)

    /** 降号出现顺序：B E A D G C F。 */
    private val FLAT_ORDER: List<Int> = listOf(6, 2, 5, 1, 4, 0, 3)
}
