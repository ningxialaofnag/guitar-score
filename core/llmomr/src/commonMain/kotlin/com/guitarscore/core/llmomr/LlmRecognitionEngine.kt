package com.guitarscore.core.llmomr

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class SystemSource(
    val index: Int,
    /** 该行图片：整行全宽图 + 左/右重叠高清块。 */
    val images: List<ModelImage>,
)

interface EvidenceCropper {
    /** 从预处理后的 system 灰图裁出一块并编码；返回的 ModelImage.id 会作为 crop_id 写入日志。 */
    fun crop(systemIndex: Int, rect: NormalizedRect?, label: String): ModelImage?
}

data class PageRecognitionInput(
    val title: String,
    val pageIndex: Int,
    val firstMeasure: Int,
    val initialAttributes: DraftAttributes?,
    val systems: List<SystemSource>,
    val cropper: EvidenceCropper,
)

data class ModelCallTrace(
    val stage: String,
    val round: Int,
    val systemIndex: Int,
    val label: String,
    val effort: ReasoningEffort,
    val model: String,
    val requestSystem: String,
    val requestUser: String,
    val imageIds: List<String>,
    val responseText: String,
    val thinking: String,
    val usage: ModelUsage,
    val latencyMs: Long,
    val requestId: String,
    val stopReason: String,
    val parsed: Boolean,
    val error: String? = null,
)

data class RecognitionSnapshot(
    val stage: String,
    val round: Int,
    val measures: List<DraftMeasure>,
    val initialAttributes: DraftAttributes?,
    val uncertainties: List<DraftUncertainty>,
    val validation: ValidationReport,
    val provisionalXml: String?,
)

enum class RecognitionStatus { ACCEPTED, BLOCKED }

data class RecognitionOutcome(
    val status: RecognitionStatus,
    val message: String,
    val initialAttributes: DraftAttributes?,
    val measures: List<DraftMeasure>,
    val uncertainties: List<DraftUncertainty>,
    val validation: ValidationReport,
    val musicXml: String?,
    val changes: List<DraftChange>,
    val traces: List<ModelCallTrace>,
    val snapshots: List<RecognitionSnapshot>,
)

/**
 * 程序化大模型识谱：初识 → 新上下文盲读 → 程序逐事件 diff → 只裁差异处校准
 * → 独立终审（最高推理）→ 新上下文复核 → 不通过继续带着红点修 → 结构合格才输出。
 */
class LlmRecognitionEngine(
    private val config: ModelConfig,
    private val transport: ModelTransport,
    private val onProgress: (String) -> Unit = {},
) {
    private val traces = ArrayList<ModelCallTrace>()
    private val snapshots = ArrayList<RecognitionSnapshot>()
    private val changes = ArrayList<DraftChange>()
    private val processIssues = ArrayList<ValidationIssue>()
    private var input: PageRecognitionInput? = null
    private var systemRanges: LinkedHashMap<Int, IntRange> = linkedMapOf()

    suspend fun recognize(input: PageRecognitionInput): RecognitionOutcome {
        this.input = input
        traces.clear(); snapshots.clear(); changes.clear(); processIssues.clear(); systemRanges = linkedMapOf()
        if (input.systems.isEmpty()) return blocked("没有可识别的系统图")

        // ── 1. 初识（每行独立调用；属性状态按图像顺序传递） ────────────────────
        onProgress("模型初识 1/${input.systems.size}")
        var nextMeasure = input.firstMeasure
        var inherited = input.initialAttributes
        val initialSystemStarts = LinkedHashMap<Int, DraftAttributes>()
        val initialInherited = LinkedHashMap<Int, DraftAttributes?>()
        val initialDrafts = LinkedHashMap<Int, SystemDraft>()
        val allUncertainties = ArrayList<DraftUncertainty>()
        for ((si, sys) in input.systems.sortedBy { it.index }.withIndex()) {
            onProgress("模型初识 ${si + 1}/${input.systems.size}")
            val start = nextMeasure
            val draft = callParsed(
                stage = "initial", round = 0, sys = sys, label = "第${sys.index}行 m$start 起",
                inherited = inherited, effort = config.initialEffort,
                prompt = Prompts.transcribe(
                    chunkLabel = "第 ${sys.index} 行（整页第 ${si + 1}/${input.systems.size} 个系统）",
                    startMeasure = start, inherited = inherited,
                    imageNote = sys.images.joinToString("；") { "id=${it.id} ${it.width}×${it.height}" } +
                        "。整行全宽图在第1张；左右块有重叠，不要重复写。",
                ),
            ) ?: return blocked("初识第${sys.index}行模型输出无法解析")
            val sysStart = draft.startAttributes ?: inherited
            if (sysStart == null) return blocked("第${sys.index}行为第一段，但模型未给出可用的起始拍号/调号/谱号")
            if (draft.measures.isEmpty()) return blocked("第${sys.index}行没有输出小节")
            initialInherited[sys.index] = inherited
            initialSystemStarts[sys.index] = sysStart
            initialDrafts[sys.index] = draft
            val firstNo = draft.measures.first().number
            val lastNo = draft.measures.last().number
            systemRanges[sys.index] = firstNo..lastNo
            allUncertainties += draft.uncertainties
            inherited = effectiveEndAttributes(sysStart, draft.measures)
            nextMeasure = lastNo + 1
        }
        val pageInitialAttributes = initialSystemStarts[input.systems.minByOrNull { it.index }!!.index]!!
        var measures = mergeInitial(initialDrafts)
        var validation = validatePage(measures, pageInitialAttributes, allUncertainties)
        snapshot("initial", 0, measures, pageInitialAttributes, allUncertainties, validation)
        if (!validation.passed) {
            // 初识红点不直接停：进入盲读和校准，让校准拿红点回原图修。
        }

        // ── 2. 独立盲读（全新上下文，不看初识答案/不确定项） ─────────────────────
        onProgress("独立盲读 1/${input.systems.size}")
        val blindDrafts = LinkedHashMap<Int, SystemDraft>()
        val blindMeasures = ArrayList<DraftMeasure>()
        val blindUncertainties = ArrayList<DraftUncertainty>()
        val extraDiffs = ArrayList<DraftDiff>()
        val sortedSystems = input.systems.sortedBy { it.index }
        val blindResults = coroutineScope {
            sortedSystems.mapIndexed { si, sys ->
                async {
                    onProgress("独立盲读 ${si + 1}/${input.systems.size}")
                    val range = systemRanges[sys.index]!!
                    val inh = initialInherited[sys.index]
                    sys to callParsed(
                        stage = "blind", round = 0, sys = sys, label = "第${sys.index}行 m${range.first} 起",
                        inherited = inh, effort = config.reviewEffort,
                        prompt = Prompts.transcribe(
                            chunkLabel = "第 ${sys.index} 行（整页第 ${si + 1}/${input.systems.size} 个系统）",
                            startMeasure = range.first, inherited = inh,
                            imageNote = sys.images.joinToString("；") { "id=${it.id} ${it.width}×${it.height}" } +
                                "。整行全宽图在第1张；左右块有重叠，不要重复写。",
                        ),
                    )
                }
            }.awaitAll()
        }
        for ((sys, bd) in blindResults) {
            if (bd == null) return blocked("盲读第${sys.index}行模型输出无法解析")
            val range = systemRanges[sys.index]!!
            val inh = initialInherited[sys.index]
            blindDrafts[sys.index] = bd
            blindUncertainties += bd.uncertainties
            val expectedStart = initialSystemStarts[sys.index]!!
            val bStart = bd.startAttributes ?: inh
            if (bStart != null && bStart != expectedStart) {
                extraDiffs += DraftDiff(range.first, "system_attributes", Json.stringify(expectedStart.toJson()), Json.stringify(bStart.toJson()))
            }
            // 用初始拍号/调号决定事件所在拍位时，盲读的 start_attributes 不能悄悄覆盖页面状态；差异进入校准。
            blindMeasures += bd.measures
        }
        var diffs = DraftDiffer.diff(measures, blindMeasures) + extraDiffs
        val combinedUncertainties = distinctUncertainties(allUncertainties + blindUncertainties)
        snapshot(
            "blind", 0, blindMeasures.sortedBy { it.number }, pageInitialAttributes, combinedUncertainties,
            ScoreValidator.validate(blindMeasures.sortedBy { it.number }, input.firstMeasure, pageInitialAttributes, combinedUncertainties),
        )

        // ── 3. 差异校准：仅把 diff / 红点 / 不确定处及原图裁块交给模型 ───────────────
        var currentAttrs = pageInitialAttributes
        var uncertainties = combinedUncertainties.toMutableList()
        if (diffs.isNotEmpty() || validation.blocking.isNotEmpty() || uncertainties.isNotEmpty()) {
            onProgress("差异校准")
            val result = calibrateAffected(measures, pageInitialAttributes, diffs, validation, uncertainties)
            measures = result.first
            processIssues.clear(); processIssues.addAll(result.second)
            uncertainties = result.third
            validation = validatePage(measures, pageInitialAttributes, uncertainties)
            snapshot("calibrated", 0, measures, pageInitialAttributes, uncertainties, validation)
        }

        // ── 4. 终审修正（最高档） ─────────────────────────────────────────────
        onProgress("终审修正（最高推理）")
        val review0 = reviewAllSystems(
            stage = "final_audit", round = 1, measures = measures,
            pageInitial = pageInitialAttributes, uncertainties = uncertainties,
        )
        measures = review0.first; processIssues.clear(); processIssues.addAll(review0.second)
        uncertainties = review0.third
        validation = validatePage(measures, pageInitialAttributes, uncertainties)
        snapshot("final_audit", 1, measures, pageInitialAttributes, uncertainties, validation)

        // ── 5. 修后独立复核；若还改/还红，就带失败原因再修，直至通过或上限 ───────────
        var round = 1
        while (round <= config.maxRepairRounds) {
            onProgress("独立复核 第${round}轮（最高推理）")
            val ver = reviewAllSystems(
                stage = "verify", round = round, measures = measures,
                pageInitial = pageInitialAttributes, uncertainties = uncertainties,
            )
            val changed = ver.fourth
            measures = ver.first; processIssues.clear(); processIssues.addAll(ver.second)
            uncertainties = ver.third
            validation = validatePage(measures, pageInitialAttributes, uncertainties)
            snapshot("verify_$round", round, measures, pageInitialAttributes, uncertainties, validation)
            if (!changed && validation.passed && uncertainties.isEmpty()) {
                val xml = emitOrFlag(measures, pageInitialAttributes)
                val xmlValidation = ScoreValidator.validateMusicXml(xml)
                if (!xmlValidation.passed) {
                    validation = ValidationReport(validation.issues + xmlValidation.issues)
                } else {
                    return RecognitionOutcome(
                        RecognitionStatus.ACCEPTED, "通过：独立复核未再改动、无红点、无未解决不确定",
                        pageInitialAttributes, measures, emptyList(), validation, xml, changes.toList(), traces.toList(), snapshots.toList(),
                    )
                }
            }
            round++
            if (round <= config.maxRepairRounds) onProgress("复核未通过，带红点修正 第${round}轮（最高推理）")
        }
        val lastValidation = ValidationReport(validation.issues)
        val xml = emitOrFlag(measures, pageInitialAttributes)
        return RecognitionOutcome(
            RecognitionStatus.BLOCKED, "达到 ${config.maxRepairRounds} 轮仍存在改动/红点/不确定，阻止最终输出",
            pageInitialAttributes, measures, uncertainties, lastValidation, null, changes.toList(), traces.toList(), snapshots.toList(),
        )
    }

    private suspend fun calibrateAffected(
        current: List<DraftMeasure>,
        pageInitial: DraftAttributes,
        diffs: List<DraftDiff>,
        validation: ValidationReport,
        uncertainties: MutableList<DraftUncertainty>,
    ): Triple<List<DraftMeasure>, List<ValidationIssue>, MutableList<DraftUncertainty>> {
        val cur = current.associateBy { it.number }.toMutableMap()
        val issuesOut = ArrayList<ValidationIssue>()
        val nextUnc = uncertainties.toMutableList()
        val affectedSystems = systemRanges.entries.filter { (_, range) ->
            diffs.any { it.measure in range } || validation.issues.any { it.measure in range || it.measure == null } ||
                uncertainties.any { it.measure == null || it.measure in range }
        }
        data class CalTask(
            val sysIndex: Int, val range: IntRange, val src: SystemSource, val affected: List<DraftMeasure>,
            val nums: Set<Int>, val cropPairs: List<ModelImage>, val prompt: String,
        )
        val tasks = ArrayList<CalTask>()
        for ((sysIndex, range) in affectedSystems) {
            val src = input!!.systems.first { it.index == sysIndex }
            val affected = cur.values.filter { m ->
                m.number in range && (
                    diffs.any { it.measure == m.number } || validation.issues.any { it.measure == m.number } ||
                        uncertainties.any { it.measure == m.number }
                    )
            }.sortedBy { it.number }
            if (affected.isEmpty()) continue
            val nums = affected.map { it.number }.toSet()
            val subDiffs = diffs.filter { it.measure in nums }
            val subValidation = ValidationReport(validation.issues.filter { it.measure in nums || it.measure == null })
            val subUnc = uncertainties.filter { it.measure == null || it.measure in nums }
            val cropPairs = buildCrops(src, affected, cur)
            val cropsText = cropPairs.joinToString("；") { "${it.id}=${it.detail}" }
            val prompt = Prompts.calibrate(
                    chunkLabel = "第 $sysIndex 行的差异/红点", inherited = null,
                    candidateJson = DraftJson.systemToJson(affected),
                    diffs = subDiffs, validation = subValidation,
                    uncertainties = subUnc,
                    crops = cropsText.ifBlank { "仅有整行图" },
                )
            tasks += CalTask(sysIndex, range, src, affected, nums, cropPairs, prompt)
        }
        val drafts = coroutineScope {
            tasks.map { t -> async {
                t to callParsed(
                    stage = "calibrate", round = 0, sys = t.src, label = "m${t.range.first}–m${t.range.last} 差异校准",
                    inherited = null, effort = config.finalEffort, prompt = t.prompt, extraImages = t.cropPairs,
                )
            } }.awaitAll()
        }
        for ((t, draft) in drafts) {
            if (draft == null) {
                issuesOut += ValidationIssue("CALIBRATE_PARSE", "第${t.sysIndex}行差异校准输出无法解析", t.range.first)
                continue
            }
            val accepted = mergeReviewMeasures(cur, t.range, t.affected, draft, t.cropPairs.map { it.id }.toSet(), "calibrate")
            issuesOut += accepted.issues
            if (accepted.applied > 0) changes += draft.changes.filter { it.measure in t.nums }
            // 只替换本系统处理过的不确定项；模型没再列出的视为已由证据解决。
            nextUnc.removeAll { it.measure == null || it.measure in t.nums }
            nextUnc += draft.uncertainties.filter { it.measure == null || it.measure in t.nums }
        }
        return Triple(cur.values.sortedBy { it.number }, issuesOut, distinctUncertainties(nextUnc).toMutableList())
    }

    private suspend fun reviewAllSystems(
        stage: String,
        round: Int,
        measures: List<DraftMeasure>,
        pageInitial: DraftAttributes,
        uncertainties: List<DraftUncertainty>,
    ): Quad<List<DraftMeasure>, List<ValidationIssue>, MutableList<DraftUncertainty>, Boolean> {
        val cur = measures.associateBy { it.number }.toMutableMap()
        val issuesOut = ArrayList<ValidationIssue>()
        val nextUnc = uncertainties.toMutableList()
        var anyChanged = false
        val attrsAt = startAttributesBySystem(cur.values.sortedBy { it.number }, pageInitial)
        data class ReviewTask(
            val sysIndex: Int, val range: IntRange, val src: SystemSource, val candidate: List<DraftMeasure>,
            val cropPairs: List<ModelImage>, val prompt: String,
        )
        val tasks = ArrayList<ReviewTask>()
        for ((sysIndex, range) in systemRanges) {
            val src = input!!.systems.first { it.index == sysIndex }
            val candidate = cur.values.filter { it.number in range }.sortedBy { it.number }
            val subValidation = currentValidation(cur.values.sortedBy { it.number }, pageInitial, nextUnc)
                .let { v -> ValidationReport(v.issues.filter { it.measure in range || it.measure == null }) }
            val subUnc = nextUnc.filter { it.measure == null || it.measure in range }
            val cropPairs = buildCrops(src, candidate, cur)
            val cropsText = cropPairs.joinToString("；") { "${it.id}=${it.detail}" }
            val prompt = Prompts.audit(
                    chunkLabel = "第 $sysIndex 行（m${range.first}–m${range.last}），$stage 第 $round 轮",
                    candidateJson = DraftJson.systemToJson(candidate, attributes = attrsAt[sysIndex]),
                    validation = subValidation, uncertainties = subUnc,
                    crops = cropsText.ifBlank { "整行图" },
                )
            tasks += ReviewTask(sysIndex, range, src, candidate, cropPairs, prompt)
        }
        val drafts = coroutineScope {
            tasks.map { t -> async {
                t to callParsed(
                    stage = stage, round = round, sys = t.src, label = "第${t.sysIndex}行 m${t.range.first}–m${t.range.last}",
                    inherited = null, effort = config.finalEffort, prompt = t.prompt, extraImages = t.cropPairs,
                )
            } }.awaitAll()
        }
        for ((t, draft) in drafts) {
            if (draft == null) {
                issuesOut += ValidationIssue("REVIEW_PARSE", "$stage 第${t.sysIndex}行模型输出无法解析", t.range.first)
                continue
            }
            val accepted = mergeReviewMeasures(cur, t.range, t.candidate, draft, t.cropPairs.map { it.id }.toSet(), stage)
            if (accepted.applied > 0) {
                anyChanged = true
                changes += draft.changes.filter { it.measure in t.range }
            }
            issuesOut += accepted.issues
            nextUnc.removeAll { it.measure == null || it.measure in t.range }
            nextUnc += draft.uncertainties.filter { it.measure == null || it.measure in t.range }
        }
        return Quad(cur.values.sortedBy { it.number }, issuesOut, distinctUncertainties(nextUnc).toMutableList(), anyChanged)
    }

    private data class MergeResult(val applied: Int, val issues: List<ValidationIssue>)

    /**
     * 只接受带图面依据的修改：对 output==input 不改的行不要求 changes；任何改过的 measure
     * 必须在本轮 changes 中有同 measure、非空 evidence、且若给 crop_id 必须是本轮实际提供的裁块。
     * 越界小节、漏返小节、无依据改动一律拒绝并形成阻塞红点。
     */
    private fun mergeReviewMeasures(
        cur: MutableMap<Int, DraftMeasure>,
        range: IntRange,
        before: List<DraftMeasure>,
        draft: SystemDraft,
        validCropIds: Set<String>,
        stage: String,
    ): MergeResult {
        val out = ArrayList<ValidationIssue>()
        var n = 0
        val beforeBy = before.associateBy { it.number }
        val returnedBy = draft.measures.associateBy { it.number }
        for (m in before) {
            val after = returnedBy[m.number]
            if (after == null) {
                out += ValidationIssue("REVIEW_MISSING_MEASURE", "$stage 漏返 m${m.number}；无法确认已复核", m.number)
                continue
            }
            if (sameMusicalContent(after, m)) continue
            val evidence = draft.changes.filter { it.measure == m.number && it.evidence.isNotBlank() }
            val badCrop = evidence.firstOrNull { it.cropId != null && it.cropId !in validCropIds }
            if (evidence.isEmpty() || badCrop != null) {
                out += ValidationIssue(
                    "UNEXPLAINED_CHANGE",
                    if (badCrop != null) "$stage 对 m${m.number} 的改动引用了不存在的裁块 ${badCrop.cropId}"
                    else "$stage 改了 m${m.number} 但未提供 before/after/图上依据，已拒绝该改动",
                    m.number,
                )
                continue
            }
            cur[m.number] = after
            n++
        }
        for (m in draft.measures) if (m.number !in beforeBy) {
            out += ValidationIssue("REVIEW_OUT_OF_RANGE", "$stage 返回了不属于本行候选的 m${m.number}，已拒绝", m.number)
        }
        return MergeResult(n, out)
    }

    private fun sameMusicalContent(a: DraftMeasure, b: DraftMeasure): Boolean =
        a.number == b.number && a.events == b.events && a.attributes == b.attributes

    // ── 模型调用与解析 ──────────────────────────────────────────────────────
    private suspend fun callParsed(
        stage: String, round: Int, sys: SystemSource, label: String,
        inherited: DraftAttributes?, effort: ReasoningEffort, prompt: String,
        extraImages: List<ModelImage> = emptyList(),
    ): SystemDraft? {
        var lastError: String? = null
        for (attempt in 0..config.maxParseRetries) {
            val text = if (attempt == 0) prompt else prompt + "\n上一次输出未通过严格 JSON/schema 校验。请重新独立按上面全部规则输出完整合法 JSON 对象，不要解释、不要代码围栏、不要输出 null 小节号。"
            val req = ModelRequest(
                model = config.model,
                system = if (stage == "initial" || stage == "blind") Prompts.TRANSCRIBE_SYSTEM else Prompts.REVIEW_SYSTEM,
                userText = text,
                images = sys.images + extraImages,
                effort = effort, maxTokens = config.maxTokens, temperature = config.temperature,
            )
            onProgress("调用模型 $stage 第${round}轮 系统${sys.index} 推理=${effort.wire}")
            try {
                val resp = transport.send(config, req)
                try {
                    val parsed = DraftJson.parseSystem(resp.text)
                    traces += ModelCallTrace(
                        stage, round, sys.index, label, effort, req.model, req.system, req.userText,
                        req.images.map { it.id }, resp.text, resp.thinking, resp.usage, resp.latencyMs,
                        resp.requestId, resp.stopReason, parsed = true,
                    )
                    return parsed
                } catch (t: Throwable) {
                    lastError = t.message ?: t::class.simpleName
                    traces += ModelCallTrace(
                        stage, round, sys.index, label, effort, req.model, req.system, req.userText,
                        req.images.map { it.id }, resp.text, resp.thinking, resp.usage, resp.latencyMs,
                        resp.requestId, resp.stopReason, parsed = false, error = lastError,
                    )
                }
            } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                lastError = t.message ?: t::class.simpleName
                traces += ModelCallTrace(
                    stage, round, sys.index, label, effort, req.model, req.system, req.userText,
                    req.images.map { it.id }, "", "", ModelUsage(), 0, "", "", parsed = false, error = lastError,
                )
            }
        }
        return null
    }

    private fun mergeInitial(drafts: Map<Int, SystemDraft>): List<DraftMeasure> = drafts.keys.sorted().flatMap { drafts.getValue(it).measures }.sortedBy { it.number }

    private fun validatePage(measures: List<DraftMeasure>, pageInitial: DraftAttributes, uncertainties: List<DraftUncertainty>): ValidationReport {
        val base = ScoreValidator.validate(measures, measures.firstOrNull()?.number ?: input!!.firstMeasure, pageInitial, uncertainties)
        val all = (base.issues + processIssues).distinctBy { Triple(it.code, it.measure, it.message) }
        return ValidationReport(all.distinctBy { Triple(it.code, it.measure, it.message) })
    }

    private fun currentValidation(measures: List<DraftMeasure>, pageInitial: DraftAttributes, uncertainties: List<DraftUncertainty>): ValidationReport =
        validatePage(measures, pageInitial, uncertainties)

    private fun effectiveEndAttributes(start: DraftAttributes, measures: List<DraftMeasure>): DraftAttributes {
        var a = start
        for (m in measures.sortedBy { it.number }) if (m.attributes != null) a = m.attributes
        return a
    }

    private fun startAttributesBySystem(measures: List<DraftMeasure>, pageInitial: DraftAttributes): Map<Int, DraftAttributes> {
        val out = LinkedHashMap<Int, DraftAttributes>()
        var a = pageInitial
        val sorted = measures.sortedBy { it.number }
        for ((idx, range) in systemRanges) {
            out[idx] = a
            for (m in sorted.filter { it.number in range }) if (m.attributes != null) a = m.attributes
        }
        return out
    }

    private fun buildCrops(src: SystemSource, affected: List<DraftMeasure>, cur: Map<Int, DraftMeasure>): List<ModelImage> {
        val out = ArrayList<ModelImage>()
        for (m in affected) {
            val bbox = m.bbox ?: cur[m.number]?.bbox
            val img = input!!.cropper.crop(src.index, NormalizedRect.fromBbox(bbox), "s${src.index.toString().padStart(2,'0')}-m${m.number}") ?: continue
            out += img.copy(detail = "原图裁块 ${img.id}：m${m.number} 所在位置（整行图归一化 bbox=${bbox?.joinToString() ?: "未提供，裁整行"}）")
        }
        return out
    }

    private fun distinctUncertainties(list: List<DraftUncertainty>): List<DraftUncertainty> =
        list.distinctBy { it.key() }.map { it.copy(detail = it.detail.trim()) }.filter { it.detail.isNotBlank() }

    private fun emitOrFlag(measures: List<DraftMeasure>, attrs: DraftAttributes): String =
        MusicXmlEmitter.emit(input?.title ?: "Recognized score", attrs, measures)

    private fun snapshot(stage: String, round: Int, measures: List<DraftMeasure>, initialAttrs: DraftAttributes?, uncertainties: List<DraftUncertainty>, validation: ValidationReport) {
        val xml = if (initialAttrs != null) runCatching { MusicXmlEmitter.emit(input?.title ?: "Recognized score", initialAttrs, measures) }.getOrNull() else null
        snapshots += RecognitionSnapshot(stage, round, measures.toList(), initialAttrs, uncertainties.toList(), validation, xml)
    }

    private fun blocked(message: String): RecognitionOutcome = RecognitionOutcome(
        RecognitionStatus.BLOCKED, message, input?.initialAttributes, emptyList(), emptyList(),
        ValidationReport(listOf(ValidationIssue("PIPELINE_STOPPED", message))), null, changes.toList(), traces.toList(), snapshots.toList(),
    )
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
