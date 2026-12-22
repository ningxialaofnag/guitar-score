package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.VerificationAction
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.identify.JsonSyntaxException
import com.guitarscore.core.recognition.identify.LineResultParseException
import com.guitarscore.core.recognition.identify.LineResultParser
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.identify.StrictJson

/**
 * v81 提案的 S4 一次性严格响应。仅描述模型提案，不是 S4ReviewResult、用量、
 * 已接受修正或页验收；能否进入引擎仍受 Q-06/W-G05/W-G07 等门禁约束。
 */
data class S4ProposalV1(
    val protocolVersion: String,
    val redPointId: String,
    val action: VerificationAction,
    val patch: S4ProposalPatchV1?,
    val reason: String,
)

/**
 * 一次性 S4 提案补丁 v2：原四类事件/未知符号补丁，加上只用于 R-04 单引用
 * accidental observation 冲突的两类最小补丁。仍是待引擎校验的提案，不是执行许可。
 */
sealed interface S4ProposalPatchV1 {
    val measureNumber: Int

    data class ReplaceEvent(
        override val measureNumber: Int,
        val eventId: String,
        val replacement: RecognitionEvent,
    ) : S4ProposalPatchV1

    data class InsertEvent(
        override val measureNumber: Int,
        val index: Int,
        val event: RecognitionEvent,
    ) : S4ProposalPatchV1

    data class RemoveEvent(
        override val measureNumber: Int,
        val eventId: String,
    ) : S4ProposalPatchV1

    data class RemoveUnknownSymbol(
        override val measureNumber: Int,
        val symbolId: String,
    ) : S4ProposalPatchV1

    data class ReplaceAccidentalObservation(
        override val measureNumber: Int,
        val observationId: String,
        val replacement: AccidentalObservation,
    ) : S4ProposalPatchV1

    data class RemoveAccidentalObservation(
        override val measureNumber: Int,
        val observationId: String,
    ) : S4ProposalPatchV1
}

enum class S4ProposalRejectionCode {
    TOO_LARGE,
    JSON_SYNTAX,
    ROOT_NOT_OBJECT,
    ROOT_KEYS,
    PROTOCOL_VERSION,
    RED_POINT_ID,
    ACTION,
    REASON_BLANK,
    ACTION_PATCH,
    PATCH_NOT_OBJECT,
    PATCH_KEYS,
    PATCH_KIND,
    FIELD_TYPE,
    FIELD_RANGE,
    EVENT_INVALID,
    OBSERVATION_INVALID,
}

data class S4ProposalRejected(
    val code: S4ProposalRejectionCode,
    val path: String,
    val detail: String,
)

sealed interface S4ProposalParseResult {
    data class Accepted(val proposal: S4ProposalV1) : S4ProposalParseResult
    data class Rejected(val rejection: S4ProposalRejected) : S4ProposalParseResult
}

/**
 * 严格解析 v81 的封闭响应；不修补、不截取、不重问，也不把任何失败变成 UNCERTAIN。
 *
 * 调用方必须先拒绝 stopReason 表示的工具调用/截断/拒答、非空 toolCalls、传输失败或
 * 用量未知——这些不在文本解析器能看到的范围。本对象不查 Q-06、不构造 S4ReviewResult/
 * S4ReviewUsage、不写证据、不调用引擎，Accepted 只是“语法和绑定合法”。
 */
object S4OneShotProposalParser {
    const val RESPONSE_VERSION: String = "guitar-score.recognition.s4-one-shot-response/2"

    private val ROOT_KEYS = setOf("protocol_version", "red_point_id", "action", "patch", "reason")
    private val REPLACE_KEYS = setOf("kind", "measure_number", "event_id", "replacement")
    private val INSERT_KEYS = setOf("kind", "measure_number", "index", "event")
    private val REMOVE_KEYS = setOf("kind", "measure_number", "event_id")
    private val REMOVE_UNKNOWN_KEYS = setOf("kind", "measure_number", "symbol_id")
    private val REPLACE_ACCIDENTAL_OBSERVATION_KEYS =
        setOf("kind", "measure_number", "observation_id", "replacement")
    private val REMOVE_ACCIDENTAL_OBSERVATION_KEYS =
        setOf("kind", "measure_number", "observation_id")
    private val INTEGER_LEXEME = Regex("^-?(0|[1-9][0-9]*)$")

    fun parse(
        text: String,
        expectedRedPointId: String,
        maxChars: Int = StrictJson.DEFAULT_MAX_CHARS,
    ): S4ProposalParseResult {
        require(expectedRedPointId.isNotBlank()) { "expectedRedPointId 不能为空" }
        if (text.length > maxChars) {
            return rejected(S4ProposalRejectionCode.TOO_LARGE, "$", "响应超过 $maxChars 字符上限")
        }
        val root = try {
            StrictJson.parse(text, maxChars = maxChars)
        } catch (e: JsonSyntaxException) {
            return rejected(S4ProposalRejectionCode.JSON_SYNTAX, "$", e.message ?: "JSON 语法错误")
        }
        val fields = (root as? RJson.Obj)?.fields
            ?: return rejected(S4ProposalRejectionCode.ROOT_NOT_OBJECT, "$", "期待 JSON 对象")
        if (fields.keys != ROOT_KEYS) {
            return rejected(
                S4ProposalRejectionCode.ROOT_KEYS, "$",
                "顶层必须恰有 ${ROOT_KEYS.sorted().joinToString(",")}；实际 ${fields.keys.sorted().joinToString(",")}",
            )
        }
        val version = fields.getValue("protocol_version") as? RJson.Str
            ?: return typeError("$.protocol_version", "期待字符串")
        if (version.value != RESPONSE_VERSION) {
            return rejected(
                S4ProposalRejectionCode.PROTOCOL_VERSION, "$.protocol_version",
                "不支持 '${version.value}'",
            )
        }
        val redPointId = fields.getValue("red_point_id") as? RJson.Str
            ?: return typeError("$.red_point_id", "期待字符串")
        if (redPointId.value.isBlank() || redPointId.value != expectedRedPointId) {
            return rejected(
                S4ProposalRejectionCode.RED_POINT_ID, "$.red_point_id",
                "必须等于本次 redPoint.id",
            )
        }
        val action = when (val raw = fields.getValue("action")) {
            is RJson.Str -> VerificationAction.entries.firstOrNull { it.name == raw.value }
                ?: return rejected(S4ProposalRejectionCode.ACTION, "$.action", "未知 action '${raw.value}'")
            else -> return rejected(S4ProposalRejectionCode.ACTION, "$.action", "action 必须是字符串枚举")
        }
        val reason = fields.getValue("reason") as? RJson.Str
            ?: return typeError("$.reason", "期待字符串")
        if (reason.value.isBlank()) {
            return rejected(S4ProposalRejectionCode.REASON_BLANK, "$.reason", "reason 不能为空白")
        }
        val patchValue = fields.getValue("patch")
        val patch = when (action) {
            VerificationAction.UNCERTAIN, VerificationAction.RULE_FALSE_POSITIVE -> {
                if (patchValue != RJson.Null) {
                    return rejected(
                        S4ProposalRejectionCode.ACTION_PATCH, "$.patch",
                        "${action.name} 必须 patch=null",
                    )
                }
                null
            }
            VerificationAction.CORRECTED -> {
                if (patchValue == RJson.Null) {
                    return rejected(
                        S4ProposalRejectionCode.ACTION_PATCH, "$.patch",
                        "CORRECTED 必须恰有一个白名单补丁",
                    )
                }
                when (val parsed = parsePatch(patchValue)) {
                    is PatchParse.Rejected -> return S4ProposalParseResult.Rejected(parsed.rejection)
                    is PatchParse.Accepted -> parsed.patch
                }
            }
        }
        return S4ProposalParseResult.Accepted(
            S4ProposalV1(
                protocolVersion = version.value,
                redPointId = redPointId.value,
                action = action,
                patch = patch,
                reason = reason.value,
            ),
        )
    }

    private sealed interface PatchParse {
        data class Accepted(val patch: S4ProposalPatchV1) : PatchParse
        data class Rejected(val rejection: S4ProposalRejected) : PatchParse
    }

    private fun parsePatch(value: RJson): PatchParse {
        val fields = (value as? RJson.Obj)?.fields
            ?: return PatchParse.Rejected(
                S4ProposalRejected(
                    S4ProposalRejectionCode.PATCH_NOT_OBJECT, "$.patch", "补丁必须是对象",
                ),
            )
        val kind = fields["kind"] as? RJson.Str
            ?: return PatchParse.Rejected(
                S4ProposalRejected(
                    S4ProposalRejectionCode.PATCH_KIND, "$.patch.kind", "kind 必须是字符串",
                ),
            )
        return when (kind.value) {
            "replace_event" -> {
                keysOrError(fields, REPLACE_KEYS, "$.patch")?.let { return it }
                val measure = when (val parsed = measureField(fields)) {
                    is IntParse.Rejected -> return PatchParse.Rejected(parsed.rejection)
                    is IntParse.Accepted -> parsed.value
                }
                val eventId = nonBlankString(fields, "event_id")
                    ?: return PatchParse.Rejected(
                        S4ProposalRejected(
                            S4ProposalRejectionCode.FIELD_TYPE, "$.patch.event_id",
                            "event_id 必须是非空字符串",
                        ),
                    )
                val event = when (val decoded = decodeEvent(fields.getValue("replacement"), "$.patch.replacement")) {
                    is EventDecode.Rejected -> return PatchParse.Rejected(decoded.rejection)
                    is EventDecode.Accepted -> decoded.event
                }
                PatchParse.Accepted(
                    S4ProposalPatchV1.ReplaceEvent(measure, eventId, event),
                )
            }
            "insert_event" -> {
                keysOrError(fields, INSERT_KEYS, "$.patch")?.let { return it }
                val measure = when (val parsed = measureField(fields)) {
                    is IntParse.Rejected -> return PatchParse.Rejected(parsed.rejection)
                    is IntParse.Accepted -> parsed.value
                }
                val index = when (val parsed = intField(fields, "index", "$.patch.index", 0)) {
                    is IntParse.Rejected -> return PatchParse.Rejected(parsed.rejection)
                    is IntParse.Accepted -> parsed.value
                }
                val event = when (val decoded = decodeEvent(fields.getValue("event"), "$.patch.event")) {
                    is EventDecode.Rejected -> return PatchParse.Rejected(decoded.rejection)
                    is EventDecode.Accepted -> decoded.event
                }
                PatchParse.Accepted(S4ProposalPatchV1.InsertEvent(measure, index, event))
            }
            "remove_event" -> {
                keysOrError(fields, REMOVE_KEYS, "$.patch")?.let { return it }
                val measure = when (val parsed = measureField(fields)) {
                    is IntParse.Rejected -> return PatchParse.Rejected(parsed.rejection)
                    is IntParse.Accepted -> parsed.value
                }
                val eventId = nonBlankString(fields, "event_id")
                    ?: return PatchParse.Rejected(
                        S4ProposalRejected(
                            S4ProposalRejectionCode.FIELD_TYPE, "$.patch.event_id",
                            "event_id 必须是非空字符串",
                        ),
                    )
                PatchParse.Accepted(S4ProposalPatchV1.RemoveEvent(measure, eventId))
            }
            "remove_unknown_symbol" -> {
                keysOrError(fields, REMOVE_UNKNOWN_KEYS, "$.patch")?.let { return it }
                val measure = when (val parsed = measureField(fields)) {
                    is IntParse.Rejected -> return PatchParse.Rejected(parsed.rejection)
                    is IntParse.Accepted -> parsed.value
                }
                val symbolId = nonBlankString(fields, "symbol_id")
                    ?: return PatchParse.Rejected(
                        S4ProposalRejected(
                            S4ProposalRejectionCode.FIELD_TYPE, "$.patch.symbol_id",
                            "symbol_id 必须是非空字符串",
                        ),
                    )
                PatchParse.Accepted(S4ProposalPatchV1.RemoveUnknownSymbol(measure, symbolId))
            }
            "replace_accidental_observation" -> {
                keysOrError(fields, REPLACE_ACCIDENTAL_OBSERVATION_KEYS, "$.patch")?.let { return it }
                val measure = when (val parsed = measureField(fields)) {
                    is IntParse.Rejected -> return PatchParse.Rejected(parsed.rejection)
                    is IntParse.Accepted -> parsed.value
                }
                val observationId = nonBlankString(fields, "observation_id")
                    ?: return PatchParse.Rejected(
                        S4ProposalRejected(
                            S4ProposalRejectionCode.FIELD_TYPE, "$.patch.observation_id",
                            "observation_id 必须是非空字符串",
                        ),
                    )
                val observation = when (
                    val decoded = decodeAccidentalObservation(
                        fields.getValue("replacement"), "$.patch.replacement",
                    )
                ) {
                    is ObservationDecode.Rejected -> return PatchParse.Rejected(decoded.rejection)
                    is ObservationDecode.Accepted -> decoded.observation
                }
                if (observation.eventIds.isEmpty()) {
                    return PatchParse.Rejected(
                        S4ProposalRejected(
                            S4ProposalRejectionCode.OBSERVATION_INVALID, "$.patch.replacement.event_ids",
                            "accidental observation 必须至少引用一个 note 事件",
                        ),
                    )
                }
                PatchParse.Accepted(
                    S4ProposalPatchV1.ReplaceAccidentalObservation(measure, observationId, observation),
                )
            }
            "remove_accidental_observation" -> {
                keysOrError(fields, REMOVE_ACCIDENTAL_OBSERVATION_KEYS, "$.patch")?.let { return it }
                val measure = when (val parsed = measureField(fields)) {
                    is IntParse.Rejected -> return PatchParse.Rejected(parsed.rejection)
                    is IntParse.Accepted -> parsed.value
                }
                val observationId = nonBlankString(fields, "observation_id")
                    ?: return PatchParse.Rejected(
                        S4ProposalRejected(
                            S4ProposalRejectionCode.FIELD_TYPE, "$.patch.observation_id",
                            "observation_id 必须是非空字符串",
                        ),
                    )
                PatchParse.Accepted(
                    S4ProposalPatchV1.RemoveAccidentalObservation(measure, observationId),
                )
            }
            else -> PatchParse.Rejected(
                S4ProposalRejected(
                    S4ProposalRejectionCode.PATCH_KIND, "$.patch.kind",
                    "未知补丁 kind '${kind.value}'；只支持事件/未知符号补丁与两类 accidental observation 补丁",
                ),
            )
        }
    }

    private sealed interface EventDecode {
        data class Accepted(val event: RecognitionEvent) : EventDecode
        data class Rejected(val rejection: S4ProposalRejected) : EventDecode
    }

    private fun decodeEvent(value: RJson, path: String): EventDecode = try {
        EventDecode.Accepted(LineResultParser.decodeEvent(value, path))
    } catch (e: LineResultParseException) {
        EventDecode.Rejected(
            S4ProposalRejected(
                S4ProposalRejectionCode.EVENT_INVALID, e.path, e.message ?: "事件字段不合法",
            ),
        )
    }

    private sealed interface ObservationDecode {
        data class Accepted(val observation: AccidentalObservation) : ObservationDecode
        data class Rejected(val rejection: S4ProposalRejected) : ObservationDecode
    }

    private fun decodeAccidentalObservation(value: RJson, path: String): ObservationDecode = try {
        ObservationDecode.Accepted(LineResultParser.decodeAccidentalObservation(value, path))
    } catch (e: LineResultParseException) {
        ObservationDecode.Rejected(
            S4ProposalRejected(
                S4ProposalRejectionCode.OBSERVATION_INVALID, e.path, e.message ?: "accidental observation 字段不合法",
            ),
        )
    }

    private fun measureField(fields: Map<String, RJson>): IntParse =
        intField(fields, "measure_number", "$.patch.measure_number", Int.MIN_VALUE)

    private fun keysOrError(
        fields: Map<String, RJson>,
        expected: Set<String>,
        path: String,
    ): PatchParse.Rejected? = if (fields.keys == expected) null else PatchParse.Rejected(
        S4ProposalRejected(
            S4ProposalRejectionCode.PATCH_KEYS, path,
            "补丁键必须恰为 ${expected.sorted().joinToString(",")}；实际 ${fields.keys.sorted().joinToString(",")}",
        ),
    )

    private fun nonBlankString(fields: Map<String, RJson>, key: String): String? =
        (fields[key] as? RJson.Str)?.value?.takeIf { it.isNotBlank() }

    private sealed interface IntParse {
        data class Accepted(val value: Int) : IntParse
        data class Rejected(val rejection: S4ProposalRejected) : IntParse
    }

    /**
     * JSON 原始词法必须是无小数点/指数的整数；`1.0`、`1e0`、字符串都不算整数。
     */
    private fun intField(
        fields: Map<String, RJson>,
        key: String,
        path: String,
        minimum: Int,
    ): IntParse {
        val number = fields[key] as? RJson.Num
            ?: return IntParse.Rejected(
                S4ProposalRejected(
                    S4ProposalRejectionCode.FIELD_TYPE, path, "必须是非字符串整数字段",
                ),
            )
        val raw = number.raw
            ?: return IntParse.Rejected(
                S4ProposalRejected(
                    S4ProposalRejectionCode.FIELD_TYPE, path, "数字缺少原始词法，不能证明是整数",
                ),
            )
        if (!INTEGER_LEXEME.matches(raw)) {
            return IntParse.Rejected(
                S4ProposalRejected(
                    S4ProposalRejectionCode.FIELD_TYPE, path,
                    "必须是整数词法（不接受小数/指数/字符串）",
                ),
            )
        }
        val parsed = raw.toLongOrNull()
        if (parsed == null || parsed < minimum || parsed > Int.MAX_VALUE) {
            return IntParse.Rejected(
                S4ProposalRejected(
                    S4ProposalRejectionCode.FIELD_RANGE, path,
                    "整数超出协议范围（下界 $minimum，上界 ${Int.MAX_VALUE}）",
                ),
            )
        }
        return IntParse.Accepted(parsed.toInt())
    }

    private fun typeError(path: String, detail: String): S4ProposalParseResult =
        S4ProposalParseResult.Rejected(
            S4ProposalRejected(S4ProposalRejectionCode.FIELD_TYPE, path, detail),
        )

    private fun rejected(code: S4ProposalRejectionCode, path: String, detail: String): S4ProposalParseResult =
        S4ProposalParseResult.Rejected(S4ProposalRejected(code, path, detail))
}
