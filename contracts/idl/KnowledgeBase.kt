@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L1 知识库：定弦、指板、权重。
 *
 * 线程：只读、无状态；可被任何线程并发调用。
 * 幂等：同版本同 id 的返回值必须逐字段相等。
 * 平台：零平台依赖；不得读文件系统/网络。配置的加载在平台侧完成后注入。
 * 性能：`fretPitch` 是查表 O(1)；`load` 允许 50 ms，超时也不得抛，回退默认。
 *
 * **隐性条款 H1（load 回退）**：`load` 在任何情况下都不得抛异常。版本未知、
 * YAML/JSON 不合法、schema 校验失败、文件缺失，一律返回内置默认值，并把
 * `is_fallback=true` 与 `fallback_reason` 填上。应用必须能带着坏配置启动。
 */
interface KnowledgeBase {

    /**
     * 加载指定版本的配置快照。
     *
     * 前置：`version` 可以为空字符串，表示“当前默认”。
     * 后置：永远返回非空 [KbHandle]；永不抛异常。
     * 失败：返回 `effective_version = 内置默认版本`、`is_fallback = true` 的句柄。
     * 幂等：同一 `version` 的重复调用返回等值句柄。
     */
    fun load(version: String): KbHandle

    /**
     * 取定弦定义。
     *
     * 已知 id：`standard` 为 E4/B3/G3/D3/A2/E2（1..6 弦，细→粗），恰好 6 根。
     * 未知 id：回退 `standard`，不抛异常；是否上报由实现决定。
     * 特殊调弦：只在返回值的 strings 上改音高，**不得改变线数**（F-06）。
     */
    fun tuning(id: String): Tuning

    /**
     * 逐位置查询“弦号 + 品位 → MIDI 音高”。
     *
     * 前置：`stringId in 1..6`，`fret in 0..19`。
     * 后置：`fretPitch(1, 0) == 64`、`fretPitch(6, 0) == 40`，每升高一品 +1 半音。
     * 越界：抛 [IllegalArgumentException]（调用方缺陷，不是配置问题）。
     * 变调夹：本方法**不含** capo；capo 由 [Score.capo] 的消费方叠加。
     * 覆盖：6 弦 × 20 品 = 120 个位置必须全部正确，契约测试逐点断言。
     */
    fun fretPitch(stringId: Int, fret: Int): MidiPitch

    /**
     * 取权重表。
     *
     * 未知版本 / 权重为负 / 和不为 1.0：回退内置默认（方案 7.7 初始值），
     * 返回 `is_fallback=true`，不抛异常。
     * 后置：`weights.min_engine_version` 必须能被当前引擎满足，否则同样回退。
     */
    fun weights(ver: String): WeightTable
}
