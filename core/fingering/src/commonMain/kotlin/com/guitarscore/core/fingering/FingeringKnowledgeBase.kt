package com.guitarscore.core.fingering

import com.guitarscore.contract.FingeringWeights
import com.guitarscore.contract.KbHandle
import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.MidiPitch
import com.guitarscore.contract.StringTuning as ContractStringTuning
import com.guitarscore.contract.Tuning as ContractTuning
import com.guitarscore.contract.WeightTable
import com.guitarscore.core.model.Tuning as ModelTuning
import com.guitarscore.core.theory.GuitarTunings
import com.guitarscore.core.theory.StandardGuitarKnowledgeBase

/**
 * 契约 `KbHandle` 的**生产实现**：把 `core/theory` 的指板表与 `rules/v1.0.0` 的权重
 * 装成一个求解器能吃的句柄。
 *
 * ## 为什么落在 `core:fingering` 而不是 `core:theory`
 *
 * `KbHandle` 要同时给出两样东西：定弦/指板（`core:theory` 的活）和**七项权重**
 * （[SoftCostRules]，本模块的活）。放到 `core:theory` 就得让它反向依赖本模块，
 * 违反根构建的依赖方向表（`core:theory` 只允许 contracts + core:model）。
 *
 * 之前的临时做法是让 `tools/score-lint` 自己写一份（`TheoryKbHandle`）：能用，但
 * 注释里就写着「正式实现应落在…届时本类删除」。现在这份就是那个正式实现，
 * 工具与预览程序都复用它，不再各写一套——**两套权重映射是这类系统最难查的 bug 源**。
 *
 * ## 没有伪造任何数值
 *
 * | 来源 | 提供 |
 * |---|---|
 * | [StandardGuitarKnowledgeBase] + [GuitarTunings] | 定弦表、指板表（与 `core:theory` 同一张表） |
 * | [SoftCostRules.builtInDefault] | 七项权重（与 `rules/v1.0.0/fingering-weights.yaml` 逐字段一致，由 `SoftCostRulesFileTest` 保证） |
 *
 * 版本化配置的加载（按 `version` 读不同权重文件）仍未实现：`load` 忽略版本号，
 * `requested_version` 恒为空、`is_fallback` 如实为 true。这是契约 H1 允许的回退，
 * 不假装已加载。
 *
 * @property rules 权重快照；默认内置默认表。
 */
class FingeringKnowledgeBase(
    private val rules: SoftCostRules = SoftCostRules.builtInDefault(),
) {

    private val knowledgeBase = StandardGuitarKnowledgeBase()

    /**
     * 为某个定弦装一个句柄。
     *
     * @param tuningId 曲谱定弦 id（`Score.tuning.tuning_id`）；未知 id 回退标准定弦，
     *   并把回退如实写在 `tuning_id` 上（不假装认识这个定弦）。
     */
    fun load(tuningId: String): KbHandle = Handle(tuningId = tuningId, rules = rules, knowledgeBase = knowledgeBase)

    private class Handle(
        tuningId: String,
        private val rules: SoftCostRules,
        private val knowledgeBase: StandardGuitarKnowledgeBase,
    ) : KbHandle {

        private val resolvedTuningId: String = GuitarTunings.normalizeId(tuningId)
            .takeIf { GuitarTunings.byId(it) != null }
            ?: GuitarTunings.STANDARD_ID

        private val fretboard = knowledgeBase.fretboardFor(resolvedTuningId)

        /** 版本化配置加载未实现：请求版本恒为空，不编一个假的版本号。 */
        override val requested_version: String = ""

        override val effective_version: String = rules.version

        override val is_fallback: Boolean = rules.isFallback

        override val fallback_reason: String? = rules.fallbackReason

        override fun tuning(id: String): ContractTuning {
            val known = GuitarTunings.byId(id)
            val resolvedId = if (known != null) GuitarTunings.normalizeId(id) else GuitarTunings.STANDARD_ID
            val tuning: ModelTuning = known ?: GuitarTunings.standard
            return ContractTuning(
                version = MODEL_VERSION,
                tuning_id = resolvedId,
                name = tuningName(resolvedId),
                strings = (1..ModelTuning.STANDARD_STRING_COUNT).map { stringId ->
                    val pitch = tuning.pitchOfString(stringId)
                    ContractStringTuning(
                        string_id = stringId,
                        open_pitch_midi = pitch.midi,
                        open_pitch_name = pitch.fullName,
                        open_string_label = "$stringId 弦 ${pitch.fullName}",
                    )
                },
            )
        }

        override fun fretPitch(stringId: Int, fret: Int): MidiPitch = fretboard.midiAt(stringId, fret)

        /**
         * 知识库权重 → 契约七项。
         *
         * 字段映射与 `FingeringSolverImpl.rulesFor` 的反向映射一致（那里是
         * move←shift、position←openString、melody←voiceLeading、barre←commonPattern、
         * hold←retention），所以求解器拿到的仍是同一组权重，不会二次改标定。
         */
        override fun weights(version: String): WeightTable {
            val weights = rules.weights
            return WeightTable(
                version = rules.version,
                min_engine_version = rules.minEngineVersion,
                weights = FingeringWeights(
                    move = weights.shift,
                    stretch = weights.stretch,
                    hold = weights.retention,
                    melody = weights.voiceLeading,
                    righthand = weights.righthand,
                    barre = weights.commonPattern,
                    position = weights.openString,
                ),
                is_fallback = rules.isFallback,
                fallback_reason = rules.fallbackReason,
            )
        }

        private fun tuningName(id: String): String = when (id) {
            GuitarTunings.STANDARD_ID -> "Standard E (E2 A2 D3 G3 B3 E4)"
            GuitarTunings.DROP_D_ID -> "Drop D (D2 A2 D3 G3 B3 E4)"
            GuitarTunings.DADGAD_ID -> "DADGAD (D2 A2 D3 G3 A3 D4)"
            else -> id
        }
    }
}
