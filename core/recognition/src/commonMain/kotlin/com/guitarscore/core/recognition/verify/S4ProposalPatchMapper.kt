package com.guitarscore.core.recognition.verify

/**
 * W-C 第六段（v83）：把 v81 提案补丁 DTO 原样映射为既有四类 [S4Patch]。
 *
 * 这是纯结构映射，不是校核决定或执行入口：
 * - 只接收非空补丁，不解释动作，不检查 redPointId 绑定、Q-06、最高模型档位或预算；
 * - 不构造 S4ReviewResult/S4ReviewUsage，不向引擎提交补丁，不调用模型，不写证据；
 * - 不新增 observation 写权，不校验/改写事件和 id。
 *
 * 调用方若将来接入真实校核，必须先完成解析、权限与引擎前置门；本函数的返回值
 * 只表示字段对应关系，不代表某个补丁可以被执行或接受。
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
    }
}
