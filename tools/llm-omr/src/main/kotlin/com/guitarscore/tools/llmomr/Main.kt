package com.guitarscore.tools.llmomr

import com.guitarscore.core.llmomr.DraftAttributes
import com.guitarscore.core.llmomr.DraftJson
import com.guitarscore.core.llmomr.DraftMeasure
import com.guitarscore.core.llmomr.GrayImage
import com.guitarscore.core.llmomr.Json
import com.guitarscore.core.llmomr.JsonObj
import com.guitarscore.core.llmomr.JsonValue
import com.guitarscore.core.llmomr.LlmRecognitionEngine
import com.guitarscore.core.llmomr.ModelImage
import com.guitarscore.core.llmomr.PagePreprocessor
import com.guitarscore.core.llmomr.PageRecognitionInput
import com.guitarscore.core.llmomr.PreparedGrayPage
import com.guitarscore.core.llmomr.RecognitionOutcome
import com.guitarscore.core.llmomr.RecognitionSnapshot
import com.guitarscore.core.llmomr.RecognitionStatus
import com.guitarscore.core.llmomr.SystemSource
import com.guitarscore.core.llmomr.ModelCallTrace
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

private data class Options(
    val input: Path,
    val out: Path,
    val modelConfig: Path,
    val pages: List<Int>,
    val title: String?,
    val dpi: Float,
    val firstMeasure: Int,
    val initialAttributes: DraftAttributes?,
    val truth: Path?,
    val truthMap: Path?,
    val continueAfterBlock: Boolean,
    val preprocessOnly: Boolean,
)

private fun usage(): Nothing {
    println(
        """llm-omr — 大模型识谱一键流水线（R213）
用法：llm-omr run --input <pdf|png|jpg> --out <dir> --model-config <json> [选项]
  --pages 1-3             要跑的 1-based 页（默认 1）
  --title <题名>          缺省用输入文件名
  --dpi 600                PDF 栅格化 DPI（默认 600）
  --first-measure 1       首页第一小节号（默认 1；续跑 p02 时传 26）
  --initial-attributes "key=1,beats=6,beat_type=8,clef=G,line=2,octave=-1"
  --truth <truth.musicxml> --truth-page-map <page-map.json>  可选：跑完每阶段自动严格评分
  --continue-after-block  仅诊断用：某页 BLOCKED 后仍继续下一页（仍不写 final 输出）
模型配置 JSON 含 endpoint/model/auth_header/auth_prefix/extra_headers/token（或环境 GUITAR_SCORE_LLM_TOKEN）
以及 effort_initial/effort_review/effort_final/max_tokens/max_repair_rounds；token 永不写入证据。"""
    )
    exitProcess(64)
}

private fun parsePages(s: String): List<Int> {
    val out = ArrayList<Int>()
    for (p in s.split(',')) {
        val t = p.trim(); if (t.isEmpty()) continue
        if ("-" in t) {
            val (a, b) = t.split('-', limit = 2).map { it.toInt() }
            out += (a..b)
        } else out += t.toInt()
    }
    return out.distinct().sorted()
}

private fun parseAttrs(s: String): DraftAttributes {
    val m = s.split(',').associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    return DraftAttributes(
        keyFifths = m["key"]?.toInt() ?: 0,
        timeBeats = m["beats"]?.toInt() ?: 4,
        timeBeatType = m["beat_type"]?.toInt() ?: 4,
        clefSign = m["clef"] ?: "G", clefLine = m["line"]?.toInt() ?: 2,
        clefOctaveChange = m["octave"]?.toInt() ?: 0,
    )
}

private fun parseOptions(args: Array<String>): Options {
    if (args.isEmpty() || args[0] != "run") usage()
    var input: Path? = null; var out: Path? = null; var cfg: Path? = null
    var pages = listOf(1); var title: String? = null; var dpi = 600f
    var first = 1; var attrs: DraftAttributes? = null
    var truth: Path? = null; var truthMap: Path? = null; var cont = false
    var preprocessOnly = false
    var i = 1
    while (i < args.size) {
        val k = args[i++]; fun value(): String = args.getOrNull(i++) ?: usage()
        when (k) {
            "--input" -> input = Path.of(value()); "--out" -> out = Path.of(value()); "--model-config" -> cfg = Path.of(value())
            "--pages" -> pages = parsePages(value()); "--title" -> title = value(); "--dpi" -> dpi = value().toFloat()
            "--first-measure" -> first = value().toInt(); "--initial-attributes" -> attrs = parseAttrs(value())
            "--truth" -> truth = Path.of(value()); "--truth-page-map" -> truthMap = Path.of(value())
            "--continue-after-block" -> cont = true
            "--preprocess-only" -> preprocessOnly = true
            else -> { System.err.println("未知参数 $k"); usage() }
        }
    }
    return Options(input ?: usage(), out ?: usage(), cfg ?: usage(), pages, title, dpi, first, attrs, truth, truthMap, cont, preprocessOnly)
}

fun main(args: Array<String>) {
    val opt = parseOptions(args)
    val (cfg, pricing) = loadModelConfig(opt.modelConfig)
    Files.createDirectories(opt.out)
    val pageCount = ImagesJvm.pageCount(opt.input)
    if (opt.pages.any { it !in 1..pageCount }) error("页码超出 1..$pageCount：${opt.pages}")
    val inputSha = ImagesJvm.sha256(Files.readAllBytes(opt.input))
    val mapEntries = opt.truthMap?.let { parsePageMap(it) }
    val transport = JvmModelTransport()
    var nextMeasure = opt.firstMeasure
    var nextAttrs = opt.initialAttributes
    var allAccepted = true
    val pageSummaries = ArrayList<JsonValue>()
    val bookStart = System.nanoTime()
    for ((order, p1) in opt.pages.withIndex()) {
        val pageId = "p%02d".format(p1)
        val pageOut = opt.out.resolve(pageId)
        Files.createDirectories(pageOut)
        println("=== $pageId ($p1/$pageCount) → $pageOut ===")
        val pageStart = System.nanoTime()
        val raw = ImagesJvm.renderGray(opt.input, p1 - 1, opt.dpi)
        val rawFile = pageOut.resolve("input-raw.png")
        ImagesJvm.writePng(raw, rawFile)
        val tPrep = System.nanoTime()
        val prepared = PagePreprocessor.prepare(raw)
        val prepMs = (System.nanoTime() - tPrep) / 1_000_000
        val ev = pageOut.resolve("evidence")
        Files.createDirectories(ev)
        val preDir = pageOut.resolve("preprocess"); Files.createDirectories(preDir)
        ImagesJvm.writePng(prepared.scoreGray, preDir.resolve("score-clean-gray.png"))
        val systemImages = HashMap<Int, GrayImage>()
        val sources = ArrayList<SystemSource>()
        val metaSystems = ArrayList<JsonValue>()
        val modelSystemsDir = pageOut.resolve("model-inputs"); Files.createDirectories(modelSystemsDir)
        for (s in prepared.systems) {
            systemImages[s.index] = s.gray
            ImagesJvm.writePng(s.gray, preDir.resolve("system-%02d.png".format(s.index)))
            val w = s.gray.width; val h = s.gray.height
            val parts = listOf(
                "full" to s.gray,
                "left" to s.gray.crop(0, 0, (w * 0.58).toInt(), h),
                "right" to s.gray.crop((w * 0.42).toInt(), 0, w, h),
            )
            val imgs = ArrayList<ModelImage>()
            for ((suffix, g) in parts) {
                val id = "s%02d-%s".format(s.index, suffix)
                val bytes = ImagesJvm.encodeJpeg(g)
                Files.write(modelSystemsDir.resolve("$id.jpg"), bytes)
                imgs += ModelImage(id, "image/jpeg", bytes, g.width, g.height)
            }
            sources += SystemSource(s.index, imgs)
            metaSystems += JsonValue.Obj(linkedMapOf(
                "index" to JsonValue.Num(s.index.toDouble()), "y0" to JsonValue.Num(s.y0InScore.toDouble()),
                "y1" to JsonValue.Num(s.y1InScore.toDouble()), "width" to JsonValue.Num(w.toDouble()), "height" to JsonValue.Num(h.toDouble()),
                "jpeg_sha256" to JsonValue.Str(ImagesJvm.sha256(ImagesJvm.encodeJpeg(s.gray))),
            ))
        }
        val preMeta = JsonValue.Obj(linkedMapOf(
            "source_width" to JsonValue.Num(prepared.sourceWidth.toDouble()), "source_height" to JsonValue.Num(prepared.sourceHeight.toDouble()),
            "skew_deg" to JsonValue.Num(prepared.skewDegrees), "score_bbox" to JsonValue.Arr(prepared.scoreBbox.map { JsonValue.Num(it.toDouble()) }),
            "score_shape" to JsonValue.Arr(listOf(JsonValue.Num(prepared.scoreGray.width.toDouble()), JsonValue.Num(prepared.scoreGray.height.toDouble()))),
            "systems" to JsonValue.Arr(metaSystems),
            "preprocess_ms" to JsonValue.Num(prepMs.toDouble()),
        ))
        Files.writeString(pageOut.resolve("preprocess.json"), Json.stringify(preMeta))
        if (opt.preprocessOnly) {
            println("[$pageId] preprocess-only：${prepared.systems.size} 个系统，斜 ${prepared.skewDegrees}°，$prepMs ms")
            continue
        }
        val cropper = JvmEvidenceCropper(pageOut.resolve("crops"), systemImages)
        val pageTitle = opt.title ?: opt.input.fileName.toString().substringBeforeLast('.')
        val engine = LlmRecognitionEngine(cfg, transport) { msg -> println("[$pageId] $msg") }
        val outcome = runBlocking {
            engine.recognize(PageRecognitionInput(pageTitle, p1 - 1, nextMeasure, nextAttrs, sources, cropper))
        }
        val wallMs = (System.nanoTime() - pageStart) / 1_000_000
        println("[$pageId] ${outcome.status} · ${outcome.message}")
        writePageEvidence(
            opt, pageId, p1, pageTitle, inputSha, raw, prepared, outcome, pageCount, prefMs = prepMs,
            wallMs = wallMs, pricing = pricing, mapEntries = mapEntries, engineCfg = cfg,
        )
        val strict = writeSnapshotsAndScore(opt, pageOut, pageId, outcome, mapEntries, repoRoot())
        pageSummaries += JsonValue.Obj(linkedMapOf(
            "page_id" to JsonValue.Str(pageId), "page_index_1based" to JsonValue.Num(p1.toDouble()),
            "status" to JsonValue.Str(outcome.status.name), "message" to JsonValue.Str(outcome.message),
            "out_dir" to JsonValue.Str(pageOut.toString()), "wall_ms" to JsonValue.Num(wallMs.toDouble()),
            "preprocess_ms" to JsonValue.Num(prepMs.toDouble()), "calls" to JsonValue.Num(outcome.traces.size.toDouble()),
            "final_strict" to (strict ?: JsonValue.Null),
        ))
        if (outcome.status == RecognitionStatus.ACCEPTED) {
            nextMeasure = (outcome.measures.maxOfOrNull { it.number } ?: (nextMeasure + outcome.measures.size - 1)) + 1
            nextAttrs = endAttributes(outcome)
        } else {
            allAccepted = false
            if (outcome.measures.isNotEmpty()) {
                nextMeasure = outcome.measures.maxOf { it.number } + 1
                nextAttrs = runCatching { endAttributes(outcome) }.getOrNull() ?: nextAttrs
            }
            if (!opt.continueAfterBlock) {
                println("BLOCKED: 后续页停止。最终输出未写入；见 $pageOut 的 blocked-draft / calls。")
                break
            }
        }
    }
    val book = JsonValue.Obj(linkedMapOf(
        "round" to JsonValue.Str("R213"), "input" to JsonValue.Str(opt.input.toString()), "input_sha256" to JsonValue.Str(inputSha),
        "pages_requested" to JsonValue.Arr(opt.pages.map { JsonValue.Num(it.toDouble()) }),
        "all_accepted" to JsonValue.Bool(allAccepted), "wall_ms" to JsonValue.Num(((System.nanoTime() - bookStart) / 1_000_000).toDouble()),
        "pages" to JsonValue.Arr(pageSummaries),
        "model" to JsonValue.Obj(linkedMapOf("model" to JsonValue.Str(cfg.model), "effort_initial" to JsonValue.Str(cfg.initialEffort.wire),
            "effort_review" to JsonValue.Str(cfg.reviewEffort.wire), "effort_final" to JsonValue.Str(cfg.finalEffort.wire), "max_tokens" to JsonValue.Num(cfg.maxTokens.toDouble()))),
    ))
    Files.writeString(opt.out.resolve("book-run.json"), Json.stringify(book))
    println("book-run: ${opt.out.resolve("book-run.json")} · all_accepted=$allAccepted")
    if (!allAccepted) exitProcess(2)
}

private fun endAttributes(outcome: RecognitionOutcome): DraftAttributes {
    var a = outcome.initialAttributes ?: error("缺页面初始属性")
    for (m in outcome.measures.sortedBy { it.number }) m.attributes?.let { a = it }
    return a
}

private fun repoRoot(): Path {
    System.getProperty("guitarscore.root")?.let { return Path.of(it) }
    return Path.of(System.getProperty("user.dir"))
}

private fun parsePageMap(path: Path): List<JsonValue> =
    (Json.parse(Files.readString(path)) as? JsonValue.Arr)?.items ?: error("page-map 不是数组")

private fun pageRangeFor(map: List<JsonValue>?, pageId: String): Pair<Int, Int>? {
    val v = map?.firstOrNull { (it as? JsonValue.Obj)?.fields?.get("page")?.let { p -> (p as? JsonValue.Str)?.value } == pageId } ?: return null
    val fields = (v as JsonValue.Obj).fields
    return (fields["first"] as JsonValue.Num).value.toInt() to (fields["last"] as JsonValue.Num).value.toInt()
}

private fun writePageEvidence(
    opt: Options, pageId: String, pageIndex: Int, title: String, inputSha: String,
    raw: GrayImage, prepared: PreparedGrayPage, outcome: RecognitionOutcome, pageCount: Int,
    prefMs: Long, wallMs: Long, pricing: Pricing, mapEntries: List<JsonValue>?, engineCfg: com.guitarscore.core.llmomr.ModelConfig,
) {
    val pageOut = opt.out.resolve(pageId)
    val calls = ArrayList<JsonValue>()
    outcome.traces.forEachIndexed { idx, t ->
        calls += traceJson(t, idx)
    }
    Files.writeString(pageOut.resolve("calls.json"), Json.stringify(JsonValue.Arr(calls)))
    val draft = JsonValue.Obj(linkedMapOf(
        "title" to JsonValue.Str(title), "first_measure" to JsonValue.Num((outcome.measures.minOfOrNull { it.number } ?: opt.firstMeasure).toDouble()),
        "initial_attributes" to (outcome.initialAttributes?.toJson() ?: JsonValue.Null),
        "measures" to JsonValue.Arr(outcome.measures.map { it.toJson() }),
        "uncertainties" to JsonValue.Arr(outcome.uncertainties.map { it.toJson() }),
        "validation_issues" to JsonValue.Arr(outcome.validation.issues.map { issueJson(it) }),
        "changes" to JsonValue.Arr(outcome.changes.map { it.toJson() }),
    ))
    Files.writeString(pageOut.resolve("final-draft.json"), Json.stringify(draft))
    Files.writeString(pageOut.resolve("validation.txt"), outcome.validation.format() + "\n")
    if (outcome.status == RecognitionStatus.ACCEPTED && outcome.musicXml != null) {
        val dir = pageOut.resolve("final"); Files.createDirectories(dir)
        Files.writeString(dir.resolve("$pageId.musicxml"), outcome.musicXml)
    } else {
        val dir = pageOut.resolve("blocked-draft"); Files.createDirectories(dir)
        outcome.snapshots.lastOrNull()?.provisionalXml?.let { Files.writeString(dir.resolve("$pageId.musicxml"), it) }
    }
    val stageAgg = linkedMapOf<String, MutableStage>()
    for (t in outcome.traces) stageAgg.getOrPut(t.stage) { MutableStage() }.add(t, pricing)
    val stagesJson = LinkedHashMap<String, JsonValue>()
    for ((k, v) in stageAgg) stagesJson[k] = v.toJson()
    val total = MutableStage(); for (t in outcome.traces) total.add(t, pricing)
    val root = linkedMapOf<String, JsonValue>(
        "round" to JsonValue.Str("R213"), "page_id" to JsonValue.Str(pageId), "page_index_1based" to JsonValue.Num(pageIndex.toDouble()),
        "page_count" to JsonValue.Num(pageCount.toDouble()), "title" to JsonValue.Str(title), "input" to JsonValue.Str(opt.input.toString()),
        "input_sha256" to JsonValue.Str(inputSha), "raster_width" to JsonValue.Num(raw.width.toDouble()), "raster_height" to JsonValue.Num(raw.height.toDouble()),
        "status" to JsonValue.Str(outcome.status.name), "message" to JsonValue.Str(outcome.message),
        "preprocess" to JsonValue.Obj(linkedMapOf("skew_deg" to JsonValue.Num(prepared.skewDegrees), "score_bbox" to JsonValue.Arr(prepared.scoreBbox.map { JsonValue.Num(it.toDouble()) }),
            "systems" to JsonValue.Num(prepared.systems.size.toDouble()), "preprocess_ms" to JsonValue.Num(prefMs.toDouble()))),
        "model" to JsonValue.Obj(linkedMapOf("model" to JsonValue.Str(engineCfg.model), "effort_initial" to JsonValue.Str(engineCfg.initialEffort.wire),
            "effort_review" to JsonValue.Str(engineCfg.reviewEffort.wire), "effort_final" to JsonValue.Str(engineCfg.finalEffort.wire),
            "max_tokens" to JsonValue.Num(engineCfg.maxTokens.toDouble()), "max_repair_rounds" to JsonValue.Num(engineCfg.maxRepairRounds.toDouble()))),
        "timing" to JsonValue.Obj(linkedMapOf("wall_ms" to JsonValue.Num(wallMs.toDouble()), "preprocess_ms" to JsonValue.Num(prefMs.toDouble()),
            "model_latency_ms" to JsonValue.Num(total.latencyMs.toDouble()), "calls" to JsonValue.Num(outcome.traces.size.toDouble()))),
        "totals" to total.toJson(),
        "by_stage" to JsonValue.Obj(stagesJson),
        "final_validation_passed" to JsonValue.Bool(outcome.validation.passed),
        "validation_issues" to JsonValue.Arr(outcome.validation.issues.map { issueJson(it) }),
        "unresolved_uncertainties" to JsonValue.Arr(outcome.uncertainties.map { it.toJson() }),
        "changes_count" to JsonValue.Num(outcome.changes.size.toDouble()),
        "calls_file" to JsonValue.Str("calls.json"),
        "pricing" to JsonValue.Obj(linkedMapOf("input_per_million" to JsonValue.Num(pricing.inputPerMillion), "output_per_million" to JsonValue.Num(pricing.outputPerMillion),
            "cache_read_per_million" to JsonValue.Num(pricing.cacheReadPerMillion), "currency" to JsonValue.Str("USD per 1M tokens (DSH price-book source=deepseek), estimate"))),
    )
    Files.writeString(pageOut.resolve("run.json"), Json.stringify(JsonValue.Obj(root)))
}

private fun traceJson(t: ModelCallTrace, idx: Int): JsonValue.Obj = JsonValue.Obj(linkedMapOf(
    "call_index" to JsonValue.Num(idx.toDouble()), "stage" to JsonValue.Str(t.stage), "round" to JsonValue.Num(t.round.toDouble()),
    "system_index" to JsonValue.Num(t.systemIndex.toDouble()), "label" to JsonValue.Str(t.label),
    "model" to JsonValue.Str(t.model), "reasoning_effort" to JsonValue.Str(t.effort.wire),
    "request_system" to JsonValue.Str(t.requestSystem), "request_user" to JsonValue.Str(t.requestUser),
    "image_ids" to JsonValue.Arr(t.imageIds.map { JsonValue.Str(it) }),
    "response_text" to JsonValue.Str(t.responseText), "thinking" to JsonValue.Str(t.thinking),
    "usage" to JsonValue.Obj(linkedMapOf("input_tokens" to JsonValue.Num(t.usage.inputTokens.toDouble()), "output_tokens" to JsonValue.Num(t.usage.outputTokens.toDouble()),
        "cache_read_tokens" to JsonValue.Num(t.usage.cacheReadTokens.toDouble()), "cache_write_tokens" to JsonValue.Num(t.usage.cacheWriteTokens.toDouble()),
        "reasoning_tokens" to JsonValue.Num(t.usage.reasoningTokens.toDouble()))),
    "latency_ms" to JsonValue.Num(t.latencyMs.toDouble()), "request_id" to JsonValue.Str(t.requestId), "stop_reason" to JsonValue.Str(t.stopReason),
    "parsed" to JsonValue.Bool(t.parsed), "parse_error" to (t.error?.let { JsonValue.Str(it) } ?: JsonValue.Null),
))

private fun issueJson(i: com.guitarscore.core.llmomr.ValidationIssue): JsonValue.Obj = JsonValue.Obj(linkedMapOf(
    "code" to JsonValue.Str(i.code), "message" to JsonValue.Str(i.message), "measure" to (i.measure?.let { JsonValue.Num(it.toDouble()) } ?: JsonValue.Null),
    "voice" to (i.voice?.let { JsonValue.Str(it) } ?: JsonValue.Null), "onset" to (i.onset?.let { JsonValue.Str(it) } ?: JsonValue.Null), "blocking" to JsonValue.Bool(i.blocking),
))

private class MutableStage {
    var calls = 0; var latencyMs = 0L; var input = 0L; var output = 0L; var reasoning = 0L; var cacheRead = 0L; var cacheWrite = 0L; var cost = 0.0
    fun add(t: ModelCallTrace, p: Pricing) {
        calls++; latencyMs += t.latencyMs; input += t.usage.inputTokens; output += t.usage.outputTokens; reasoning += t.usage.reasoningTokens
        cacheRead += t.usage.cacheReadTokens; cacheWrite += t.usage.cacheWriteTokens; cost += p.estimate(t.usage)
    }
    fun toJson(): JsonValue.Obj = JsonValue.Obj(linkedMapOf(
        "calls" to JsonValue.Num(calls.toDouble()), "model_latency_ms" to JsonValue.Num(latencyMs.toDouble()),
        "input_tokens" to JsonValue.Num(input.toDouble()), "output_tokens" to JsonValue.Num(output.toDouble()), "reasoning_tokens" to JsonValue.Num(reasoning.toDouble()),
        "cache_read_tokens" to JsonValue.Num(cacheRead.toDouble()), "cache_write_tokens" to JsonValue.Num(cacheWrite.toDouble()),
        "estimated_usd" to JsonValue.Num((kotlin.math.round(cost * 1_000_000.0) / 1_000_000.0)),
    ))
}

/** 写出每个 snapshot 临时 MusicXML；若给真值则调用现有 strict_compare 全量重评。返回最后 snapshot 的 strict root。 */
private fun writeSnapshotsAndScore(
    opt: Options, pageOut: Path, pageId: String, outcome: RecognitionOutcome,
    mapEntries: List<JsonValue>?, root: Path,
): JsonValue? {
    var lastStrict: JsonValue? = null
    val summaries = ArrayList<JsonValue>()
    val snapshotsDir = pageOut.resolve("snapshots"); Files.createDirectories(snapshotsDir)
    for ((idx, snap) in outcome.snapshots.withIndex()) {
        val dir = snapshotsDir.resolve("%02d-%s".format(idx, snap.stage)); Files.createDirectories(dir)
        val xml = snap.provisionalXml
        if (xml != null) Files.writeString(dir.resolve("$pageId.musicxml"), xml)
        var strict: JsonValue? = null
        if (xml != null && opt.truth != null && opt.truthMap != null && mapEntries != null) {
            val range = pageRangeFor(mapEntries, pageId)
            if (range != null) {
                val pm = JsonValue.Arr(listOf(JsonValue.Obj(linkedMapOf(
                    "page" to JsonValue.Str(pageId), "first" to JsonValue.Num(range.first.toDouble()), "last" to JsonValue.Num(range.second.toDouble())
                ))))
                val pmFile = dir.resolve("page-map-one.json"); Files.writeString(pmFile, Json.stringify(pm))
                val outDir = dir.resolve("strict")
                val ok = runStrict(root, opt.truth, pmFile, dir, outDir)
                if (ok) {
                    strict = Json.parse(Files.readString(outDir.resolve("strict-report.json")))
                    lastStrict = selectedStrict(strict, dir)
                }
            }
        }
        summaries += JsonValue.Obj(linkedMapOf(
            "index" to JsonValue.Num(idx.toDouble()), "stage" to JsonValue.Str(snap.stage), "round" to JsonValue.Num(snap.round.toDouble()),
            "musicxml" to (if (xml != null) JsonValue.Str("$pageId.musicxml") else JsonValue.Null),
            "validation_passed" to JsonValue.Bool(snap.validation.passed), "blocking_issues" to JsonValue.Num(snap.validation.blocking.size.toDouble()),
            "note_count" to JsonValue.Num(snap.measures.sumOf { m -> m.events.count { !it.rest }.toDouble() }),
            "uncertainty_count" to JsonValue.Num(snap.uncertainties.size.toDouble()),
            "strict_note_accuracy" to (strict?.let { selectedStrict(it, dir) }?.let { (it as? JsonValue.Obj)?.fields?.get("strict_note_accuracy") } ?: JsonValue.Null),
            "strict_path" to (if (strict != null) JsonValue.Str(dir.resolve("strict/strict-report.json").toString()) else JsonValue.Null),
        ))
    }
    Files.writeString(pageOut.resolve("stage-scores.json"), Json.stringify(JsonValue.Arr(summaries)))
    return lastStrict
}

private fun selectedStrict(root: JsonValue, dir: Path): JsonValue {
    val pages = (root as? JsonValue.Obj)?.fields?.get("pages") as? JsonValue.Arr
    val first = pages?.items?.firstOrNull() ?: root
    val fields = (first as? JsonValue.Obj)?.fields ?: return JsonValue.Null
    val keys = listOf("page_id", "truth_pitched", "pred_pitched", "correct_strict_notes", "wrong_notes", "miss_notes", "extra_notes",
        "strict_note_accuracy", "strict_all_event_accuracy", "strict_full_accuracy", "rhythm_accuracy", "rest_strict_ok", "truth_rests",
        "miss_rests", "extra_rests", "grouping_wrong_notes", "time_mismatch_measures", "key_mismatch_measures", "clef_mismatch_measures", "page_perfect", "page_zero_miss", "page_zero_wrong")
    return JsonValue.Obj(linkedMapOf<String, JsonValue>().apply { for (k in keys) fields[k]?.let { this[k] = it } })
}

private fun runStrict(root: Path, truth: Path, map: Path, omrDir: Path, out: Path): Boolean {
    Files.createDirectories(out)
    val script = root.resolve("tools/omr-corpus/strict_compare.py")
    val cmd = listOf("/usr/bin/python3", script.toString(), "--truth", truth.toString(), "--truth-page-map", map.toString(),
        "--omr-dir", omrDir.toString(), "--out", out.toString())
    val pb = ProcessBuilder(cmd).redirectErrorStream(true)
    val proc = pb.start()
    val log = proc.inputStream.bufferedReader().use { it.readText() }
    val code = proc.waitFor()
    Files.writeString(out.resolve("strict.log"), log)
    if (code != 0) { System.err.println("strict_compare 失败（$code）：${log.take(600)}"); return false }
    return true
}
