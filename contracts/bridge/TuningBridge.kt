@file:Suppress("unused")

package com.guitarscore.contract.bridge

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.Tuning as ContractTuning
import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning as ModelTuning

/*
 * 两套 Tuning 的唯一适配点（T-0004）。
 *
 * - [ContractTuning]（com.guitarscore.contract.Tuning）是 wire/serialization DTO：
 *   version + tuning_id + name + strings 快照，字段名与 JSON Schema 一致，可离线复现。
 * - [ModelTuning]（com.guitarscore.core.model.Tuning）是运行期值对象：恰好 6 个
 *   Pitch，按 6→1 弦（低→高）排列，有 pitchOfString 等行为，不带 version/name。
 *
 * 为什么映射放在 :contracts 而不是 core/model 或 core/theory：
 * - core/model 是企业模型的最底层，不许依赖 contracts（否则 model ↔ contracts 成环）；
 * - core/theory 是知识库实现，不该承担 wire 适配；
 * - 所以方向固定为 contracts → core:model，适配代码与 DTO 放在同一模块。
 *
 * 保真度说明：契约 DTO 的 open_pitch_name / open_string_label 是显示提示，
 * [toContractTuning] 会按 core/model 的规范拼写（升号、fullName）重新生成，
 * 不保证与入参 DTO 的原始字符串逐字相同；open_pitch_midi 才是权威。
 * 需要逐字保留原始显示字符串的导入路径，应在 DTO 层直接保存，不要绕经运行期值对象。
 */

/**
 * 契约快照 → 运行期定弦。
 *
 * 校验（失败抛 [IllegalArgumentException]，这是调用方/数据缺陷，不是配置回退场景）：
 * - `strings` 恰好 6 项（F-06）；
 * - `string_id` 唯一且恰好覆盖 1..6；
 * - `open_pitch_midi` 在 0..127；
 * - 反序列化后按 6→1 弦排列必须严格低→高（由 [ModelTuning] 的不变量再次保证）。
 *
 * 未知/非法定弦是否回退由调用方决定：需要 H1 式“坏数据不抛”时用
 * [toModelTuningOrNull]。
 */
fun ContractTuning.toModelTuning(): ModelTuning {
    require(strings.size == ModelTuning.STANDARD_STRING_COUNT) {
        "契约定弦必须恰好 ${ModelTuning.STANDARD_STRING_COUNT} 根弦（F-06），" +
            "实际 ${strings.size}：tuning_id=$tuning_id"
    }

    val byStringId = strings.associateBy { it.string_id }
    require(byStringId.size == strings.size) {
        "契约定弦的 string_id 必须唯一，实际 ${strings.map { it.string_id }}：tuning_id=$tuning_id"
    }
    val expectedIds = (1..ModelTuning.STANDARD_STRING_COUNT).toSet()
    require(byStringId.keys == expectedIds) {
        "契约定弦的 string_id 必须恰好是 1..${ModelTuning.STANDARD_STRING_COUNT}，" +
            "实际 ${byStringId.keys.sorted()}：tuning_id=$tuning_id"
    }

    // 契约按 1..6 弦（细→粗）排列；模型按 6..1 弦（低→高）排列。
    val lowToHigh = (ModelTuning.STANDARD_STRING_COUNT downTo 1).map { stringId ->
        val string = byStringId.getValue(stringId)
        require(string.open_pitch_midi in 0..127) {
            "${stringId} 弦的 open_pitch_midi 必须在 0..127，" +
                "实际 ${string.open_pitch_midi}：tuning_id=$tuning_id"
        }
        Pitch(string.open_pitch_midi)
    }
    return ModelTuning(lowToHigh)
}

/** [toModelTuning] 的可空版本：数据不合法时返回 null，不抛。 */
fun ContractTuning.toModelTuningOrNull(): ModelTuning? =
    try {
        toModelTuning()
    } catch (_: IllegalArgumentException) {
        null
    }

/**
 * 运行期定弦 → 契约快照。
 *
 * - [tuningId] 必填且非空白；[name] 默认与 id 相同；[version] 默认契约版本。
 * - `strings` 按 1..6 弦（细→粗）展开，`open_pitch_midi` 取 [Pitch.midi]，
 *   `open_pitch_name` 取规范拼写，`open_string_label` 取“N 弦 音名”。
 * - 因为 [ModelTuning] 保证 6 根且严格低→高，本方向不会产出非法 DTO。
 */
fun ModelTuning.toContractTuning(
    tuningId: String,
    name: String = tuningId,
    version: String = CONTRACT_VERSION,
): ContractTuning {
    require(tuningId.isNotBlank()) { "tuningId 不能为空" }
    require(name.isNotBlank()) { "name 不能为空" }

    val strings = (1..stringCount).map { stringId ->
        val pitch = pitchOfString(stringId)
        StringTuning(
            string_id = stringId,
            open_pitch_midi = pitch.midi,
            open_pitch_name = pitch.fullName,
            open_string_label = "$stringId 弦 ${pitch.name}",
        )
    }
    return ContractTuning(
        version = version,
        tuning_id = tuningId,
        name = name,
        strings = strings,
    )
}
