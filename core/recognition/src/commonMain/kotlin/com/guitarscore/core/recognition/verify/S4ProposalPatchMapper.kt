package com.guitarscore.core.recognition.verify

/**
 * W-C 提案补丁 DTO 到 [S4Patch] 的纯结构映射（v83 四类；v88 加两类 R-04
 * accidental observation 最小补丁）。
 *
 * 这是纯结构映射，不是校核决定或执行入口：
 * - 只接收非空补丁，不解释动作，不检查 redPointId 绑定、最高模型档位或预算；
 * - 不构造 S4ReviewResult/S4ReviewUsage，不向引擎提交补丁，不调用模型，不写证据；
 * - 不校验/改写对象 id、bbox、引用；是否仅限 R-04、目标是否合法、修改后能否通过重验，
 *   全部由引擎与规则校验器决定。
 */
object S4ProposalPatchMapper {
    fun map(patch: S4ProposalPatchV1): S4Patch = when (patch) {
        is S4ProposalPatchV1.ReplaceEvent -> S4Patch.ReplaceEvent(
            measureNumber = patch.measureNumber,
            eventId = patch.eventId,
            replacement = patch.replacement,
        )

        is S4ProposalPatchV1.InsertEvent -> S4Patch.InsertEvent(
            measureNumber = patch.measureNumber,
            index = patch.index,
            event = patch.event,
        )

        is S4ProposalPatchV1.RemoveEvent -> S4Patch.RemoveEvent(
            measureNumber = patch.measureNumber,
            eventId = patch.eventId,
        )

        is S4ProposalPatchV1.RemoveUnknownSymbol -> S4Patch.RemoveUnknownSymbol(
            measureNumber = patch.measureNumber,
            symbolId = patch.symbolId,
        )

        is S4ProposalPatchV1.ReplaceAccidentalObservation -> S4Patch.ReplaceAccidentalObservation(
            measureNumber = patch.measureNumber,
            observationId = patch.observationId,
            replacement = patch.replacement,
        )

        is S4ProposalPatchV1.RemoveAccidentalObservation -> S4Patch.RemoveAccidentalObservation(
            measureNumber = patch.measureNumber,
            observationId = patch.observationId,
        )
    }
}
