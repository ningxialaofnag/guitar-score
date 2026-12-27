@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L5 听音：起音与音高检测。
 *
 * 线程：纯逻辑，可在音频线程或后台线程调用；不得阻塞 > 预算。
 * 平台：零平台依赖；输入是 PCM 数组，采集由平台侧封装。
 * 幂等：同 PCM 数据 + 同参数 → 同输出（含置信度）。
 * 预算：`onset` ≤60 ms / 块（N-14）；`pitch` ≤120 ms / 窗口（N-15）。
 *       超预算按实现内部降级处理，但置信度必须反映降级，不得虚报。
 *
 * 隐性条款：**输出必须带置信度**。置信度不是可选项，也不是常数 1.0；
 * 静音/噪声/复音歧义必须体现为低置信度，由 [Calibrator] 的三档门限消费。
 */
interface AudioAnalyzer {

    /**
     * 在一个 PCM 块上检测起音。
     *
     * 前置：`chunk.sample_rate_hz > 0`，`chunk.samples` 非空，交错采样。
     * 后置：
     * - 返回按 `time_seconds` 严格升序的起音列表，时间落在本块覆盖范围内；
     * - 每个起音带 confidence/strength/frame_index；
     * - 静音块必须返回空列表，不得产生“低置信度起音”充数；
     * - 不修改入参。
     * 幂等：同块同 ctx → 同列表（允许浮点精确相等）。
     */
    fun onset(chunk: PcmChunk, ctx: StreamCtx): List<OnsetEvent>

    /**
     * 在一个分析窗口上估计音高。
     *
     * 前置：`window.samples` 非空，长度 ≥ 2 个周期（实现自行校验）。
     * 后置：
     * - `detected == false` 时 `midi_pitch/frequency_hz/cents_offset` 必须为 null，
     *   `confidence` 必须 <.6；
     * - `detected == true` 时三者非空，`midi_pitch in 0..127`，`confidence in 0..1`；
     * - `time_seconds` 回显窗口起始时间，不做隐式时基换算。
     * 复音：本方法只承诺单音基频；和弦/轮指场景由调用方降级为“只判起音”（见 [Calibrator]）。
     */
    fun pitch(window: PcmWindow): PitchResult
}
