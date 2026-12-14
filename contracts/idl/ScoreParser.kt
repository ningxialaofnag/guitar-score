@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L2 乐谱解析：MusicXML / MIDI / 图片 / 手录 → 统一 [Score]。
 *
 * 线程：纯 CPU，不碰 UI；大文件由调用方放后台线程。
 * 幂等：同字节 + 同 format + 同解析器版本 → 逐字段相等（`unparsed_nodes` 顺序也相等）。
 * 平台：零平台依赖。IMAGE 由平台侧解码为 RasterPage，或由本次实现内部委托 OMR；
 *       解析器本身不得调用相机/相册。
 * 性能：单首 MusicXML 目标 < 300 ms；超时不属于契约预算，调用方可取消。
 *
 * **隐性条款 H2（不丢节点）**：无法映射进 [Score] 的节点必须进入
 * `Score.unparsed_nodes`（即任务卡所称 `unparsedNodes`），带原始片段、父节点路径、
 * 顺序索引，禁止丢弃、禁止静默降级。
 * 检查方式：往返测试 + 节点计数 + 路径/顺序断言。
 */
interface ScoreParser {

    /**
     * 解析一份乐谱。
     *
     * 前置：`bytes` 非空；`format` 是真实格式，不是猜测。
     * 后置：
     * - 返回的 Score 满足 `measures[i].measure_index == i`；
     * - 每个 Event 的 `measure_index/voice_index` 与外层容器一致；
     * - 无法映射的节点全部在 `unparsed_nodes`，顺序稳定；
     * - `source.type` 与 `format` 对应，`source.provenance` 与通道一致
     *   （文件导入 = IMPORT，手录 = MANUAL，图片识别委托 = OMR），
     *   `source.raw_assets` 为空时保留空数组而非 null。
     * 失败：只有“完全无法产出 Score”才抛 [ParseException]（见 [ParseErrorCode]）。
     *       可恢复的坏节点、未知记号、不支持的细微属性一律进入 `unparsed_nodes`。
     * 空值：模型里可空字段用 null 表达，不允许用哨兵值（-1、""、"N/A"）。
     * 顺序：`measures`、`voices`、`events`、`unparsed_nodes` 的顺序必须稳定。
     */
    fun parse(bytes: ByteArray, format: ScoreFormat): Score
}
