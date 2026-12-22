package com.guitarscore.core.recognition.page

import com.guitarscore.core.recognition.contracts.CorrectionRecord
import com.guitarscore.core.recognition.contracts.EvidenceCall
import com.guitarscore.core.recognition.contracts.EvidenceTotals
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.StageTiming
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.contracts.ViolationEvidence
import com.guitarscore.core.recognition.identify.RJson
import com.guitarscore.core.recognition.preprocess.Sha256

/**
 * 页包内 `evidence.json` 的规范编码与严格解码（Q-02-G3）。
 *
 * 输出仍是冻结的 `recognition.evidence/1.0` schema，字段序与 schema 一致。
 * 新页层不调用旧单行 `RecognitionEvidenceJson.encode`：为满足确定性，多个任意 `before/after`
 * 对象按键排序，数值按 [PageCanonical] 固定拼写；这是新页包边界，不修旧 encoder（D-089 保持）。
 */
object RecognitionPageEvidenceJson {
    private val ROOT = setOf(
        "schema_version", "page_index", "page_id", "source_hash", "preprocess_version", "cache_policy_version",
        "calls", "stage_timings", "violations", "corrections", "pending_list", "totals", "result_json_sha256",
    )
    private val CALL = setOf(
        "attempt_id", "stage", "system_id", "crop_sha256", "model_id", "model_version", "prompt_version",
        "prompt_hash", "reasoning_effort", "params_hash", "cache_key", "cache_hit", "started_at",
        "latency_ms", "token_in", "token_out", "cost_usd", "raw_response_sha256", "stop_reason", "error",
    )
    private val CALL_STAGES = setOf("s2_initial", "s2_blind", "s2_line", "s4_review", "s4_final", "s4_second_opinion")
    private val STAGE_TIMING_STAGES = setOf("s1", "s2", "s3", "s4", "s5", "render", "network", "parse")
    private val VIOLATION = setOf(
        "schema_version", "id", "code", "severity", "page_index", "system_id", "measure", "bbox_in_page",
        "message", "evidence",
    )
    private val VIOLATION_EVIDENCE = setOf("expected", "actual", "details")
    private val VIOLATION_CODES = (1..13).map { "R-" + it.toString().padStart(2, '0') }.toSet()
    private val CORRECTION = setOf(
        "correction_id", "round", "trigger", "event_id", "measure", "bbox_in_page", "before", "after",
        "reason", "evidence_crop_sha256", "model_id", "reasoning_effort", "applied_at", "revalidation_passed",
    )
    private val CORRECTION_TRIGGERS = setOf("rule_violation", "uncertain", "low_confidence", "unknown_symbol", "second_opinion", "final_audit")
    private val PENDING = setOf("id", "kind", "measure", "bbox_in_page", "reason", "detail")
    private val PENDING_KINDS = setOf("uncertain", "violation", "unknown_symbol")
    private val TOTALS = setOf("wall_ms", "calls", "token_in", "token_out", "cost_usd")

    /**
     * 归一化可多态任意值：整数→Long、浮点→Double、Map 键排序、仅接受 JSON 可表示值。
     * 证据层字段（calls/violations/...）保持语义不变。
     */
    fun normalize(evidence: RecognitionEvidence): RecognitionEvidence = evidence.copy(
        violations = evidence.violations.map { v ->
            v.copy(evidence = v.evidence.copy(
                expected = PageCanonical.normalizeAny(v.evidence.expected),
                actual = PageCanonical.normalizeAny(v.evidence.actual),
            ))
        },
        corrections = evidence.corrections.map { c ->
            c.copy(before = PageCanonical.normalizeAny(c.before), after = PageCanonical.normalizeAny(c.after))
        },
    )

    fun encode(evidence: RecognitionEvidence): String = buildString {
        append('{')
        PageCanonical.appendField(this, "schema_version", evidence.schemaVersion)
        append(','); PageCanonical.appendField(this, "page_index", evidence.pageIndex)
        append(','); PageCanonical.appendField(this, "page_id", evidence.pageId)
        append(','); PageCanonical.appendField(this, "source_hash", evidence.sourceHash)
        append(','); PageCanonical.appendField(this, "preprocess_version", evidence.preprocessVersion)
        append(','); PageCanonical.appendField(this, "cache_policy_version", evidence.cachePolicyVersion)
        append(','); PageCanonical.appendString(this, "calls"); append(':'); append('[')
        evidence.calls.forEachIndexed { i, c -> if (i > 0) append(','); writeCall(this, c) }
        append("],")
        PageCanonical.appendString(this, "stage_timings"); append(':'); append('[')
        evidence.stageTimings.forEachIndexed { i, t -> if (i > 0) append(','); writeStageTiming(this, t) }
        append("],")
        PageCanonical.appendString(this, "violations"); append(':'); append('[')
        evidence.violations.forEachIndexed { i, v -> if (i > 0) append(','); writeViolation(this, v) }
        append("],")
        PageCanonical.appendString(this, "corrections"); append(':'); append('[')
        evidence.corrections.forEachIndexed { i, c -> if (i > 0) append(','); writeCorrection(this, c) }
        append("],")
        PageCanonical.appendString(this, "pending_list"); append(':'); append('[')
        evidence.pendingList.forEachIndexed { i, p -> if (i > 0) append(','); writePending(this, p) }
        append("],")
        PageCanonical.appendString(this, "totals"); append(':'); writeTotals(this, evidence.totals)
        append(','); PageCanonical.appendNullableStringField(this, "result_json_sha256", evidence.resultJsonSha256)
        append('}')
    }

    fun sha256(evidence: RecognitionEvidence): String = Sha256.hex(encode(evidence).encodeToByteArray())
    fun sha256Utf8(json: String): String = Sha256.hex(json.encodeToByteArray())

    private fun writeBox(out: StringBuilder, b: com.guitarscore.core.recognition.contracts.BBox?) {
        if (b == null) { out.append("null"); return }
        out.append('[')
        PageCanonical.appendNumber(out, b.x0); out.append(',')
        PageCanonical.appendNumber(out, b.y0); out.append(',')
        PageCanonical.appendNumber(out, b.x1); out.append(',')
        PageCanonical.appendNumber(out, b.y1); out.append(']')
    }

    private fun writeCall(out: StringBuilder, c: EvidenceCall) {
        out.append('{')
        PageCanonical.appendField(out, "attempt_id", c.attemptId)
        out.append(','); PageCanonical.appendField(out, "stage", c.stage)
        out.append(','); PageCanonical.appendNullableStringField(out, "system_id", c.systemId)
        out.append(','); PageCanonical.appendNullableStringField(out, "crop_sha256", c.cropSha256)
        out.append(','); PageCanonical.appendField(out, "model_id", c.modelId)
        out.append(','); PageCanonical.appendNullableStringField(out, "model_version", c.modelVersion)
        out.append(','); PageCanonical.appendField(out, "prompt_version", c.promptVersion)
        out.append(','); PageCanonical.appendField(out, "prompt_hash", c.promptHash)
        out.append(','); PageCanonical.appendField(out, "reasoning_effort", c.reasoningEffort)
        out.append(','); PageCanonical.appendField(out, "params_hash", c.paramsHash)
        out.append(','); PageCanonical.appendField(out, "cache_key", c.cacheKey)
        out.append(','); PageCanonical.appendField(out, "cache_hit", c.cacheHit)
        out.append(','); PageCanonical.appendField(out, "started_at", c.startedAt)
        out.append(','); PageCanonical.appendField(out, "latency_ms", c.latencyMs)
        out.append(','); PageCanonical.appendField(out, "token_in", c.tokenIn)
        out.append(','); PageCanonical.appendField(out, "token_out", c.tokenOut)
        out.append(','); PageCanonical.appendNullableNumberField(out, "cost_usd", c.costUsd)
        out.append(','); PageCanonical.appendField(out, "raw_response_sha256", c.rawResponseSha256)
        out.append(','); PageCanonical.appendNullableStringField(out, "stop_reason", c.stopReason)
        out.append(','); PageCanonical.appendNullableStringField(out, "error", c.error)
        out.append('}')
    }

    private fun writeStageTiming(out: StringBuilder, t: StageTiming) {
        out.append('{')
        PageCanonical.appendField(out, "stage", t.stage)
        out.append(','); PageCanonical.appendField(out, "latency_ms", t.latencyMs)
        out.append('}')
    }

    private fun writeViolation(out: StringBuilder, v: Violation) {
        out.append('{')
        PageCanonical.appendField(out, "schema_version", v.schemaVersion)
        out.append(','); PageCanonical.appendField(out, "id", v.id)
        out.append(','); PageCanonical.appendField(out, "code", v.code)
        out.append(','); PageCanonical.appendField(out, "severity", v.severity)
        out.append(','); PageCanonical.appendField(out, "page_index", v.pageIndex)
        out.append(','); PageCanonical.appendField(out, "system_id", v.systemId)
        out.append(','); PageCanonical.appendNullableIntField(out, "measure", v.measure)
        out.append(','); PageCanonical.appendString(out, "bbox_in_page"); out.append(':'); writeBox(out, v.bboxInPage)
        out.append(','); PageCanonical.appendField(out, "message", v.message)
        out.append(','); PageCanonical.appendString(out, "evidence"); out.append(":{")
        PageCanonical.appendString(out, "expected"); out.append(':'); PageCanonical.appendAny(out, v.evidence.expected)
        out.append(','); PageCanonical.appendString(out, "actual"); out.append(':'); PageCanonical.appendAny(out, v.evidence.actual)
        out.append(','); PageCanonical.appendNullableStringField(out, "details", v.evidence.details)
        out.append("}}")
    }

    private fun writeCorrection(out: StringBuilder, c: CorrectionRecord) {
        out.append('{')
        PageCanonical.appendField(out, "correction_id", c.correctionId)
        out.append(','); PageCanonical.appendField(out, "round", c.round)
        out.append(','); PageCanonical.appendField(out, "trigger", c.trigger)
        out.append(','); PageCanonical.appendNullableStringField(out, "event_id", c.eventId)
        out.append(','); PageCanonical.appendNullableIntField(out, "measure", c.measure)
        out.append(','); PageCanonical.appendString(out, "bbox_in_page"); out.append(':'); writeBox(out, c.bboxInPage)
        out.append(','); PageCanonical.appendString(out, "before"); out.append(':'); PageCanonical.appendAny(out, c.before)
        out.append(','); PageCanonical.appendString(out, "after"); out.append(':'); PageCanonical.appendAny(out, c.after)
        out.append(','); PageCanonical.appendField(out, "reason", c.reason)
        out.append(','); PageCanonical.appendNullableStringField(out, "evidence_crop_sha256", c.evidenceCropSha256)
        out.append(','); PageCanonical.appendNullableStringField(out, "model_id", c.modelId)
        out.append(','); PageCanonical.appendNullableStringField(out, "reasoning_effort", c.reasoningEffort)
        out.append(','); PageCanonical.appendField(out, "applied_at", c.appliedAt)
        out.append(','); PageCanonical.appendField(out, "revalidation_passed", c.revalidationPassed)
        out.append('}')
    }

    private fun writePending(out: StringBuilder, p: PendingItem) {
        out.append('{')
        PageCanonical.appendField(out, "id", p.id)
        out.append(','); PageCanonical.appendField(out, "kind", p.kind)
        out.append(','); PageCanonical.appendNullableIntField(out, "measure", p.measure)
        out.append(','); PageCanonical.appendString(out, "bbox_in_page"); out.append(':'); writeBox(out, p.bboxInPage)
        out.append(','); PageCanonical.appendField(out, "reason", p.reason)
        out.append(','); PageCanonical.appendNullableStringField(out, "detail", p.detail)
        out.append('}')
    }

    private fun writeTotals(out: StringBuilder, t: EvidenceTotals) {
        out.append('{')
        PageCanonical.appendField(out, "wall_ms", t.wallMs)
        out.append(','); PageCanonical.appendField(out, "calls", t.calls)
        out.append(','); PageCanonical.appendField(out, "token_in", t.tokenIn)
        out.append(','); PageCanonical.appendField(out, "token_out", t.tokenOut)
        out.append(','); PageCanonical.appendNullableNumberField(out, "cost_usd", t.costUsd)
        out.append('}')
    }

    fun decode(text: String): RecognitionEvidence {
        val root = PageJsonRead.obj(PageJsonRead.parse(text), "$", ROOT)
        val version = PageJsonRead.stringField(root, "schema_version", "$")
        if (version != RecognitionSchemaVersions.EVIDENCE) PageJsonRead.fail("$.schema_version", "不支持的值 '$version'")
        val pageIndex = PageJsonRead.integerField(root, "page_index", "$", 0)
        val pageId = PageJsonRead.stringField(root, "page_id", "$")
        if (!PageCanonical.PAGE_ID.matches(pageId)) PageJsonRead.fail("$.page_id", "应为 pNNN")
        val sourceHash = PageJsonRead.hex64Field(root, "source_hash", "$")
        val preprocessVersion = PageJsonRead.stringField(root, "preprocess_version", "$", nonEmpty = true)
        val cachePolicyVersion = PageJsonRead.stringField(root, "cache_policy_version", "$", nonEmpty = true)
        val calls = PageJsonRead.array(root.getValue("calls"), "$.calls").mapIndexed { i, raw -> decodeCall(raw, "$.calls[$i]") }
        val stageTimings = PageJsonRead.array(root.getValue("stage_timings"), "$.stage_timings").mapIndexed { i, raw ->
            decodeStageTiming(raw, "$.stage_timings[$i]")
        }
        val violations = PageJsonRead.array(root.getValue("violations"), "$.violations").mapIndexed { i, raw ->
            decodeViolation(raw, "$.violations[$i]")
        }
        val corrections = PageJsonRead.array(root.getValue("corrections"), "$.corrections").mapIndexed { i, raw ->
            decodeCorrection(raw, "$.corrections[$i]")
        }
        val pending = PageJsonRead.array(root.getValue("pending_list"), "$.pending_list").mapIndexed { i, raw ->
            decodePending(raw, "$.pending_list[$i]")
        }
        val totals = decodeTotals(root.getValue("totals"), "$.totals")
        val resultHash = PageJsonRead.nullableHex64Field(root, "result_json_sha256", "$")
        return RecognitionEvidence(
            pageIndex = pageIndex, pageId = pageId, sourceHash = sourceHash, preprocessVersion = preprocessVersion,
            cachePolicyVersion = cachePolicyVersion, calls = calls, stageTimings = stageTimings, violations = violations,
            corrections = corrections, pendingList = pending, totals = totals, resultJsonSha256 = resultHash,
            schemaVersion = version,
        )
    }

    fun decodeCanonical(text: String): RecognitionEvidence {
        val parsed = decode(text)
        if (encode(parsed) != text) PageJsonRead.fail("$", "页证据不是规范字节")
        return parsed
    }

    private fun decodeCall(raw: RJson, path: String): EvidenceCall {
        val m = PageJsonRead.obj(raw, path, CALL)
        val systemId = PageJsonRead.nullableStringField(m, "system_id", path)
        if (systemId != null && !PageCanonical.SYSTEM_ID.matches(systemId)) PageJsonRead.fail("$path.system_id", "应为 pNNN-sNN")
        val cropSha = PageJsonRead.nullableHex64Field(m, "crop_sha256", path)
        val cost = PageJsonRead.nullableNumberField(m, "cost_usd", path)
        if (cost != null && cost < 0.0) PageJsonRead.fail("$path.cost_usd", "不能为负")
        return EvidenceCall(
            attemptId = PageJsonRead.stringField(m, "attempt_id", path, nonEmpty = true),
            stage = PageJsonRead.enumField(m, "stage", path, CALL_STAGES),
            systemId = systemId,
            cropSha256 = cropSha,
            modelId = PageJsonRead.stringField(m, "model_id", path, nonEmpty = true),
            modelVersion = PageJsonRead.nullableStringField(m, "model_version", path),
            promptVersion = PageJsonRead.stringField(m, "prompt_version", path, nonEmpty = true),
            promptHash = PageJsonRead.hex64Field(m, "prompt_hash", path),
            reasoningEffort = PageJsonRead.stringField(m, "reasoning_effort", path, nonEmpty = true),
            paramsHash = PageJsonRead.hex64Field(m, "params_hash", path),
            cacheKey = PageJsonRead.hex64Field(m, "cache_key", path),
            cacheHit = PageJsonRead.boolField(m, "cache_hit", path),
            startedAt = PageJsonRead.stringField(m, "started_at", path, nonEmpty = true),
            latencyMs = PageJsonRead.longField(m, "latency_ms", path, 0),
            tokenIn = PageJsonRead.integerField(m, "token_in", path, 0),
            tokenOut = PageJsonRead.integerField(m, "token_out", path, 0),
            costUsd = cost,
            rawResponseSha256 = PageJsonRead.hex64Field(m, "raw_response_sha256", path),
            stopReason = PageJsonRead.nullableStringField(m, "stop_reason", path),
            error = PageJsonRead.nullableStringField(m, "error", path),
        )
    }

    private fun decodeStageTiming(raw: RJson, path: String): StageTiming {
        val m = PageJsonRead.obj(raw, path, setOf("stage", "latency_ms"))
        return StageTiming(
            stage = PageJsonRead.enumField(m, "stage", path, STAGE_TIMING_STAGES),
            latencyMs = PageJsonRead.longField(m, "latency_ms", path, 0),
        )
    }

    private fun decodeViolation(raw: RJson, path: String): Violation {
        val m = PageJsonRead.obj(raw, path, VIOLATION)
        val version = PageJsonRead.stringField(m, "schema_version", path)
        if (version != RecognitionSchemaVersions.VIOLATION) PageJsonRead.fail("$path.schema_version", "不支持的值 '$version'")
        val systemId = PageJsonRead.stringField(m, "system_id", path)
        if (!PageCanonical.SYSTEM_ID.matches(systemId)) PageJsonRead.fail("$path.system_id", "应为 pNNN-sNN")
        val ev = PageJsonRead.obj(m.getValue("evidence"), "$path.evidence", VIOLATION_EVIDENCE)
        val expected = scalarOrNull(ev.getValue("expected"), "$path.evidence.expected")
        val actual = scalarOrNull(ev.getValue("actual"), "$path.evidence.actual")
        return Violation(
            schemaVersion = version,
            id = PageJsonRead.stringField(m, "id", path, nonEmpty = true),
            code = PageJsonRead.enumField(m, "code", path, VIOLATION_CODES),
            severity = PageJsonRead.enumField(m, "severity", path, setOf("error", "warning")),
            pageIndex = PageJsonRead.integerField(m, "page_index", path, 0),
            systemId = systemId,
            measure = PageJsonRead.nullableIntegerField(m, "measure", path, 0),
            bboxInPage = PageJsonRead.nullableBoxField(m, "bbox_in_page", path),
            message = PageJsonRead.stringField(m, "message", path, nonEmpty = true),
            evidence = ViolationEvidence(
                expected = expected, actual = actual,
                details = PageJsonRead.nullableStringField(ev, "details", "$path.evidence"),
            ),
        )
    }

    /** Violation.evidence.expected/actual 在冻结 schema 中只允许标量或 null。 */
    private fun scalarOrNull(v: RJson, path: String): Any? = when (v) {
        RJson.Null -> null
        is RJson.Str -> v.value
        is RJson.Bool -> v.value
        is RJson.Num -> {
            val d = v.value
            if (!d.isFinite()) PageJsonRead.fail(path, "非有限数字")
            if (d == 0.0) 0L
            else if (d >= -9_007_199_254_740_992.0 && d <= 9_007_199_254_740_992.0 && d == d.toLong().toDouble()) d.toLong()
            else d
        }
        else -> PageJsonRead.fail(path, "只允许 string/number/boolean/null")
    }

    private fun decodeCorrection(raw: RJson, path: String): CorrectionRecord {
        val m = PageJsonRead.obj(raw, path, CORRECTION)
        return CorrectionRecord(
            correctionId = PageJsonRead.stringField(m, "correction_id", path, nonEmpty = true),
            round = PageJsonRead.integerField(m, "round", path, 1),
            trigger = PageJsonRead.enumField(m, "trigger", path, CORRECTION_TRIGGERS),
            eventId = PageJsonRead.nullableStringField(m, "event_id", path),
            measure = PageJsonRead.nullableIntegerField(m, "measure", path, 0),
            bboxInPage = PageJsonRead.nullableBoxField(m, "bbox_in_page", path),
            before = genericValue(m.getValue("before"), "$path.before"),
            after = genericValue(m.getValue("after"), "$path.after"),
            reason = PageJsonRead.stringField(m, "reason", path, nonEmpty = true),
            evidenceCropSha256 = PageJsonRead.nullableHex64Field(m, "evidence_crop_sha256", path),
            modelId = PageJsonRead.nullableStringField(m, "model_id", path),
            reasoningEffort = PageJsonRead.nullableStringField(m, "reasoning_effort", path),
            appliedAt = PageJsonRead.stringField(m, "applied_at", path, nonEmpty = true),
            revalidationPassed = PageJsonRead.boolField(m, "revalidation_passed", path),
        )
    }

    private fun genericValue(v: RJson, path: String): Any? = when (v) {
        RJson.Null -> null
        is RJson.Str -> v.value
        is RJson.Bool -> v.value
        is RJson.Num -> {
            val d = v.value
            if (d == 0.0) 0L
            else if (d >= -9_007_199_254_740_992.0 && d <= 9_007_199_254_740_992.0 && d == d.toLong().toDouble()) d.toLong()
            else d
        }
        is RJson.Arr -> v.items.mapIndexed { i, x -> genericValue(x, "$path[$i]") }
        is RJson.Obj -> {
            val out = LinkedHashMap<String, Any?>()
            for (key in v.fields.keys.sorted()) out[key] = genericValue(v.fields.getValue(key), "$path.$key")
            out
        }
    }

    private fun decodePending(raw: RJson, path: String): PendingItem {
        val m = PageJsonRead.obj(raw, path, PENDING)
        return PendingItem(
            id = PageJsonRead.stringField(m, "id", path, nonEmpty = true),
            kind = PageJsonRead.enumField(m, "kind", path, PENDING_KINDS),
            measure = PageJsonRead.nullableIntegerField(m, "measure", path, 0),
            bboxInPage = PageJsonRead.nullableBoxField(m, "bbox_in_page", path),
            reason = PageJsonRead.stringField(m, "reason", path, nonEmpty = true),
            detail = PageJsonRead.nullableStringField(m, "detail", path),
        )
    }

    private fun decodeTotals(raw: RJson, path: String): EvidenceTotals {
        val m = PageJsonRead.obj(raw, path, TOTALS)
        val cost = PageJsonRead.nullableNumberField(m, "cost_usd", path)
        if (cost != null && cost < 0.0) PageJsonRead.fail("$path.cost_usd", "不能为负")
        return EvidenceTotals(
            wallMs = PageJsonRead.longField(m, "wall_ms", path, 0),
            calls = PageJsonRead.integerField(m, "calls", path, 0),
            tokenIn = PageJsonRead.integerField(m, "token_in", path, 0),
            tokenOut = PageJsonRead.integerField(m, "token_out", path, 0),
            costUsd = cost,
        )
    }
}
