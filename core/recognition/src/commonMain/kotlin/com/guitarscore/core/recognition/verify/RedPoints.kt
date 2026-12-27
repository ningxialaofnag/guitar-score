package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.preprocess.PageGeometry
import com.guitarscore.core.recognition.validate.R04Subcase
import com.guitarscore.core.recognition.validate.R04ViolationSubcase
import kotlin.math.max
import kotlin.math.min

/** V21-401 标红来源；每一类都必须能进入同一条 S4 路由。 */
enum class RedPointSource(val wire: String) {
    S3_VIOLATION("s3_violation"),
    UNCERTAIN("uncertain"),
    LOW_CONFIDENCE("low_confidence"),
    UNKNOWN_SYMBOL("unknown_symbol"),
    MISSING_RECALL("missing_recall"),
    BLIND_DIFFERENCE("blind_difference"),
    FINAL_REVIEW("final_review"),
}

data class RedPointTrigger(
    val source: RedPointSource,
    val referenceId: String?,
    val severity: String?,
    val message: String,
    val eventId: String?,
    /** 该触发信号自身的小节号；S3 为空时仍保留 null，不用合并后的组小节冒充。 */
    val measure: Int? = null,
    /** S3 规则编号（R-01…R-13）；其他来源为 null。 */
    val ruleCode: String? = null,
    /** 仅 R-04 的结构化子例身份；不靠 message/details 文案推断。 */
    val r04Subcase: R04Subcase? = null,
)

data class RedPoint(
    val id: String,
    val pageIndex: Int,
    val systemId: String,
    val measure: Int?,
    val eventId: String?,
    val bboxInPage: BBox?,
    val triggers: List<RedPointTrigger>,
) {
    val summary: String get() = triggers.joinToString("；") { it.message }
}

/**
 * 行外来源（漏认、独立盲读差异、终审）以原页坐标进入。
 * 这些信号由程序比较/审计产生，不是模型给出的“自动修正”；它们只用于标红。
 */
data class ExternalRedPointSignal(
    val pageIndex: Int,
    val systemId: String,
    val measure: Int?,
    val eventId: String?,
    val bboxInPage: BBox,
    val referenceId: String,
    val severity: String?,
    val message: String,
)

data class RedPointInput(
    val manifest: PageManifest,
    /** 本页已识别的行；用于把行内 bbox 用 ManifestSystem.transform 回投原页。 */
    val lines: List<LineResult>,
    val violations: List<Violation> = emptyList(),
    val missingRecall: List<ExternalRedPointSignal> = emptyList(),
    val blindDifferences: List<ExternalRedPointSignal> = emptyList(),
    val finalReviews: List<ExternalRedPointSignal> = emptyList(),
    /** 与 S3 `violations` 中 R-04 项对应的结构化子例；缺失时保持旧粗粒度路由。 */
    val r04Subcases: List<R04ViolationSubcase> = emptyList(),
)

data class RedPointConfig(
    /** 与 V21-202 的 confidence 低档门限一致；小于该值才单独标红。 */
    val lowConfidenceBelow: Double = 0.6,
    /** 两个来源的页面 bbox IoU 达到该值才合并；不用包含关系，避免小节级红线吞掉单个音的红线。 */
    val mergeIouRatio: Double = 0.5,
) {
    init {
        require(lowConfidenceBelow in 0.0..1.0) { "lowConfidenceBelow 必须在 0..1" }
        require(mergeIouRatio in 0.0..1.0) { "mergeIouRatio 必须在 0..1" }
    }
}

/**
 * 把 S3 Violation、模型 uncertain、低置信字段、unknownSymbols、外部漏认/盲读差异/终审异常
 * 归并成可交给 S4 的红点。纯程序、只读、无模型调用；不修正任何识别内容。
 */
class RedPointCollector(
    private val config: RedPointConfig = RedPointConfig(),
) {
    fun collect(input: RedPointInput): List<RedPoint> {
        val manifest = input.manifest
        val systems = manifest.systems.associateBy { it.systemId }
        require(input.lines.map { it.systemId }.toSet().size == input.lines.size) { "lines 中 systemId 重复" }
        val bySystem = input.lines.associateBy { it.systemId }
        for (line in input.lines) {
            require(systems.containsKey(line.systemId)) { "manifest 中没有系统 ${line.systemId}" }
            val pageFromId = line.systemId.substringAfter('p').take(3).toIntOrNull()
            require(pageFromId == manifest.pageIndex) { "系统 ${line.systemId} 与 manifest.pageIndex 不一致" }
        }
        val raw = mutableListOf<Candidate>()
        val subcaseByViolationId = input.r04Subcases.associateBy { it.violationId }
        for (v in input.violations) {
            require(v.pageIndex == manifest.pageIndex) { "Violation ${v.id} 页序号与 manifest 不一致" }
            require(systems.containsKey(v.systemId)) { "Violation ${v.id} 的 systemId 不在 manifest 中" }
            val line = bySystem[v.systemId]
            val system = systems[v.systemId]
            val subcase = subcaseByViolationId[v.id]?.subcase
            val targetEventId = when (val s = subcase) {
                is R04Subcase.AccidentalScope -> s.changedEventId
                is R04Subcase.AccidentalObservationConflict -> s.targetEventId
                null -> null
            }
            val targetEvent = targetEventId?.let { id ->
                line?.measures?.asSequence()?.flatMap { it.events.asSequence() }?.firstOrNull { it.id == id }
            }
            val derived = if (line != null && system != null) {
                val boxes = measureBoxes(line, system)
                targetEvent?.let { mapLocalBox(system, it.bbox) }
                    ?: v.bboxInPage
                    ?: v.measure?.let { boxes[it] }
                    ?: unionAll(boxes.values)
            } else null
            raw += Candidate(
                pageIndex = v.pageIndex,
                systemId = v.systemId,
                measure = v.measure,
                eventId = targetEventId,
                bboxInPage = if (v.bboxInPage != null) v.bboxInPage else derived,
                source = RedPointSource.S3_VIOLATION,
                referenceId = v.id,
                severity = v.severity,
                message = "${v.code} ${v.message}",
                ruleCode = v.code,
                r04Subcase = subcase,
            )
        }

        for (line in input.lines) {
            val system = systems.getValue(line.systemId)
            val boxes = measureBoxes(line, system)
            val lineBox = unionAll(boxes.values)
            val eventLocations = LinkedHashMap<String, Pair<Int, BBox>>()
            for (m in line.measures) {
                for (e in m.events) eventLocations[e.id] = m.number to e.bbox
            }
            for (u in line.uncertainties) {
                val event = eventLocations[u.eventId]
                val measure = u.measure ?: event?.first
                val local = u.bbox ?: event?.second
                val pageBox = local?.let { mapLocalBox(system, it) }
                    ?: measure?.let { boxes[it] }
                    ?: lineBox
                raw += Candidate(
                    pageIndex = manifest.pageIndex,
                    systemId = line.systemId,
                    measure = measure,
                    eventId = u.eventId,
                    bboxInPage = pageBox,
                    source = RedPointSource.UNCERTAIN,
                    referenceId = u.id,
                    severity = "uncertain",
                    message = "模型不确定（${u.kind}）：${u.reason}",
                )
            }
            for (m in line.measures) {
                for (e in m.events) {
                    if (e.confidence < config.lowConfidenceBelow) {
                        raw += Candidate(
                            pageIndex = manifest.pageIndex,
                            systemId = line.systemId,
                            measure = m.number,
                            eventId = e.id,
                            bboxInPage = mapLocalBox(system, e.bbox),
                            source = RedPointSource.LOW_CONFIDENCE,
                            referenceId = e.id,
                            severity = "warning",
                            message = "事件 ${e.id} confidence=${e.confidence} 低于 ${config.lowConfidenceBelow}",
                        )
                    }
                }
                for (symbol in m.unknownSymbols) {
                    raw += Candidate(
                        pageIndex = manifest.pageIndex,
                        systemId = line.systemId,
                        measure = m.number,
                        eventId = null,
                        bboxInPage = mapLocalBox(system, symbol.bbox),
                        source = RedPointSource.UNKNOWN_SYMBOL,
                        referenceId = symbol.id,
                        severity = "warning",
                        message = "未识别符号 ${symbol.id}：${symbol.description ?: "（无描述）"}",
                    )
                }
            }
        }
        addExternal(raw, input.missingRecall, RedPointSource.MISSING_RECALL, manifest)
        addExternal(raw, input.blindDifferences, RedPointSource.BLIND_DIFFERENCE, manifest)
        addExternal(raw, input.finalReviews, RedPointSource.FINAL_REVIEW, manifest)

        val sorted = raw.sortedWith(
            compareBy<Candidate> { it.source.ordinal }
                .thenBy { it.systemId }
                .thenBy { it.measure ?: -1 }
                .thenBy { it.eventId ?: "" }
                .thenBy { it.referenceId ?: "" }
                .thenBy { it.bboxInPage?.x0 ?: -1.0 }
                .thenBy { it.bboxInPage?.y0 ?: -1.0 },
        )
        val groups = mutableListOf<Group>()
        for (c in sorted) {
            val existing = groups.firstOrNull { canMerge(it, c) }
            if (existing == null) {
                groups += Group(
                    pageIndex = c.pageIndex, systemId = c.systemId, measure = c.measure, eventId = c.eventId,
                    bboxInPage = c.bboxInPage, triggers = mutableListOf(c.trigger()),
                    r04Subcase = c.r04Subcase,
                )
            } else {
                existing.measure = existing.measure ?: c.measure
                existing.eventId = existing.eventId ?: c.eventId
                val oldBox = existing.bboxInPage
                val newBox = c.bboxInPage
                existing.bboxInPage = when {
                    oldBox == null -> newBox
                    newBox == null -> oldBox
                    else -> union(oldBox, newBox)
                }
                existing.triggers += c.trigger()
                if (existing.r04Subcase == null && c.r04Subcase != null) existing.r04Subcase = c.r04Subcase
            }
        }
        val ordered = groups.sortedWith(
            compareBy<Group> { it.systemId }
                .thenBy { it.measure ?: -1 }
                .thenBy { it.eventId ?: "" }
                .thenBy { it.bboxInPage?.x0 ?: -1.0 }
                .thenBy { it.bboxInPage?.y0 ?: -1.0 }
                .thenBy { it.bboxInPage?.x1 ?: -1.0 }
                .thenBy { it.bboxInPage?.y1 ?: -1.0 }
                .thenBy { it.triggers.first().source.ordinal },
        )
        return ordered.mapIndexed { index, g ->
            RedPoint(
                id = "rp-${g.systemId}-${(index + 1).toString().padStart(3, '0')}",
                pageIndex = g.pageIndex,
                systemId = g.systemId,
                measure = g.measure,
                eventId = g.eventId,
                bboxInPage = g.bboxInPage,
                triggers = g.triggers.distinctBy { listOf(it.source, it.referenceId, it.severity, it.message, it.eventId) },
            )
        }
    }

    private fun canMerge(g: Group, c: Candidate): Boolean {
        if (g.pageIndex != c.pageIndex || g.systemId != c.systemId) return false
        // 两个不同的 R-04 子例不合并：它们必须各自路由、各自留审计，不能一个补丁借同组名义带走另一个。
        if (g.r04Subcase != null && c.r04Subcase != null && g.r04Subcase != c.r04Subcase) return false
        if (g.eventId != null && c.eventId != null) return g.eventId == c.eventId
        if (g.measure != null && c.measure != null && g.measure != c.measure) return false
        val a = g.bboxInPage ?: return false
        val b = c.bboxInPage ?: return false
        if (area(a) <= 0.0 || area(b) <= 0.0) return false
        val interW = min(a.x1, b.x1) - max(a.x0, b.x0)
        val interH = min(a.y1, b.y1) - max(a.y0, b.y0)
        if (interW <= 0.0 || interH <= 0.0) return false
        val inter = interW * interH
        val union = area(a) + area(b) - inter
        return union > 0.0 && inter / union >= config.mergeIouRatio
    }

    private fun addExternal(
        out: MutableList<Candidate>,
        list: List<ExternalRedPointSignal>,
        source: RedPointSource,
        manifest: PageManifest,
    ) {
        val knownSystems = manifest.systems.map { it.systemId }.toSet()
        for (s in list) {
            require(s.pageIndex == manifest.pageIndex) { "${source.wire} 信号 ${s.referenceId} 页序号不一致" }
            require(s.systemId in knownSystems) { "${source.wire} 信号 ${s.referenceId} 的 systemId 不在 manifest 中" }
            require(area(s.bboxInPage) > 0.0) { "${source.wire} 信号 ${s.referenceId} 的 bbox 退化" }
            out += Candidate(
                pageIndex = s.pageIndex,
                systemId = s.systemId,
                measure = s.measure,
                eventId = s.eventId,
                bboxInPage = s.bboxInPage,
                source = source,
                referenceId = s.referenceId,
                severity = s.severity,
                message = s.message,
            )
        }
    }

    private data class Candidate(
        val pageIndex: Int,
        val systemId: String,
        val measure: Int?,
        val eventId: String?,
        val bboxInPage: BBox?,
        val source: RedPointSource,
        val referenceId: String?,
        val severity: String?,
        val message: String,
        val ruleCode: String? = null,
        val r04Subcase: R04Subcase? = null,
    ) {
        fun trigger() = RedPointTrigger(source, referenceId, severity, message, eventId, measure, ruleCode, r04Subcase)
    }

    private data class Group(
        val pageIndex: Int,
        val systemId: String,
        var measure: Int?,
        var eventId: String?,
        var bboxInPage: BBox?,
        val triggers: MutableList<RedPointTrigger>,
        var r04Subcase: R04Subcase? = null,
    )

    private fun measureBoxes(line: LineResult, system: com.guitarscore.core.recognition.contracts.ManifestSystem): Map<Int, BBox> {
        val out = LinkedHashMap<Int, BBox>()
        for (m in line.measures) {
            val boxes = mutableListOf<BBox>()
            for (e in m.events) mapLocalBox(system, e.bbox)?.let { boxes += it }
            for (t in m.texts) mapLocalBox(system, t.bbox)?.let { boxes += it }
            for (s in m.unknownSymbols) mapLocalBox(system, s.bbox)?.let { boxes += it }
            unionAll(boxes)?.let { out[m.number] = it }
        }
        return out
    }

    private fun mapLocalBox(
        system: com.guitarscore.core.recognition.contracts.ManifestSystem,
        local: BBox,
    ): BBox? {
        if (area(local) <= 0.0) return null
        val mapped = PageGeometry.lineBoxToPage(system.transform, system.cropSizePx[0], system.cropSizePx[1], local)
        // 模型 bbox 只是行内地址提示；映射到原页后必须仍落在 S1 程序验证过的 system.bboxInPage 内。
        // 越出者丢弃，不用它生成标红锚点/裁图边界。
        val s = system.bboxInPage
        val tol = 0.5
        if (mapped.x0 < s.x0 - tol || mapped.y0 < s.y0 - tol || mapped.x1 > s.x1 + tol || mapped.y1 > s.y1 + tol) return null
        return mapped
    }

    private fun area(b: BBox): Double = (b.x1 - b.x0) * (b.y1 - b.y0)

    private fun union(a: BBox, b: BBox): BBox =
        BBox(min(a.x0, b.x0), min(a.y0, b.y0), max(a.x1, b.x1), max(a.y1, b.y1))

    private fun unionAll(boxes: Collection<BBox>): BBox? =
        boxes.reduceOrNull(::union)
}
