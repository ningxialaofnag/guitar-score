@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L2/识别通道：图片 → 带来源与置信度的 Score。
 *
 * 线程：必须后台线程；模型推理不得在主线程（A6 硬约束）。
 * 可取消：50 ms 内响应；由 [OmrOptions.cancellation] 传入。
 * 幂等：同字节 + 同参数 + 同模型版本 → 逐字段相等（含置信度与 bbox）。
 * 平台：本接口声明零平台依赖；ONNX Runtime 绑定由各端在平台侧注入，
 *       不得把 `onnxruntime` 类型暴露进本接口。
 * 硬预算：iPad 单页 ≤15 s（T-0008 验收）；超时抛 [BudgetExceededException]。
 *
 * 隐性条款：
 * - 每个识别音符必须带 bbox、置信度、来源标记（印刷/手写/算法）；
 * - 手写指法不得写入 [Score] 的指法字段，只能作为候选来源并标记
 *   `ORIGINAL_PRINT` 或 `HANDWRITTEN`（方案 20.8）；
 * - 识别不出/模型表达不了的符号进 `unparsed_symbols` 或 `Score.unparsed_nodes`，不得丢弃。
 */
interface OmrEngine {

    /**
     * 识别一页。
     *
     * 前置：`page.width_px/height_px > 0`、`page.bytes` 非空。
     * 后置：
     * - 返回的 `score.source.type == IMAGE` 且 `score.source.provenance == OMR`，
     *   `score.source.raw_assets` 至少含原图引用；
     * - `recognized_notes` 与 Score 中的发声事件一一对应（每个音符一条，含休止？不：
     *   只对音符；休止不要求 bbox，但识别到的休止可进 unparsed_symbols）；
     * - `bbox` 为归一化页面坐标 0..1，可反查原图区域；
     * - 每个 note 的 `confidence in 0..1`，`provenance` 必填；
     * - `quality.score < opts.quality_floor` 时仍返回结果，但 `quality.reasons` 非空，
     *   调用方负责提示重拍；不得静默“硬识别”成高置信；
     * - `elapsed_ms` 为实测值，必须可对账预算。
     * 失败：图片无法解码/模型不可用 → [ParseException] 或 [ContractPreconditionException]；
     *       超时 → [BudgetExceededException]；取消 → [ContractCancelledException]。
     * 手写：`is_handwritten_fingering == true` 的记录不得出现在 Score 的
     *       string_id/fret/left_finger/right_finger 字段中；其 provenance 必须是 HANDWRITTEN。
     */
    fun recognize(page: RasterPage, opts: OmrOptions = OmrOptions()): OmrPageResult
}
