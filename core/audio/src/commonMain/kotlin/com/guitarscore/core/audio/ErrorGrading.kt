package com.guitarscore.core.audio

import com.guitarscore.contract.CalibOptions
import com.guitarscore.contract.ConfidenceTier
import com.guitarscore.contract.ErrorType
import com.guitarscore.contract.Judgement
import com.guitarscore.contract.NoteJudgement
import com.guitarscore.contract.PracticeSummary
import com.guitarscore.contract.Strictness
import kotlin.math.abs

/**
 * T-0505：三档严格度 × 契约容差 → **实际判定门限**。
 *
 * ## 为什么档位是「乘在契约容差上的系数」，而不是「另一套容差表」
 *
 * 契约里 `CalibOptions` 同时有 `tolerance` 和 `strictness`，两者如果各自独立生成门限，
 * 就会出现「调用方显式给了 ±120 ms，但档位又把它改成 ±72 ms」这种互相打架的情况，
 * 谁赢都说不清。所以这里把语义钉死：
 *
 * - `CalibOptions.tolerance` 是 **STANDARD 档的基准**；
 * - `strictness` 只是在它上面乘一个系数（严格 0.6×、标准 1.0×、宽松 1.6×）；
 * - 因此显式容差永远不会被悄悄忽略：调用方给 200 ms，严格档就是 120 ms，比例可解释。
 *
 * ## 为什么档位不影响对齐代价，只影响判定
 *
 * 对齐代价（[CalibratorImpl] 的 `timeCost`）与「超时补判」门槛用的是**基准容差**，不是
 * 本类算出的档位门限。理由：游标怎么走是「演奏与谱面的对齐」，与用户选的判定严格度无关。
 * 否则同一次演奏换个档位，光标轨迹都会变，界面上的「跟谱」行为会莫名其妙地漂移。
 *
 * ## 门限只收紧判定，不动 F-10 的 0.6 下限
 *
 * 契约写死「置信度 <0.6 不计入正确率」，也写死三档 `ConfidenceThresholds` 的默认值。
 * 严格档**不会**把 0.6 抬到 0.75 —— 那会让「证据不足」变成「判错」，等于用严格度
 * 掩盖证据不足。档位只作用在**容差**（多少毫秒/多少音分算错），不作用在置信度门限。
 */
data class ToleranceProfile(
    val strictness: Strictness,
    /** 节奏容差（毫秒）。 */
    val rhythmMs: Double,
    /** 音分容差。 */
    val pitchCents: Double,
    /** 时值相对容差（0.30 = ±30%）。 */
    val durationRatio: Double,
) {
    init {
        require(rhythmMs > 0.0) { "rhythmMs must be > 0" }
        require(pitchCents > 0.0) { "pitchCents must be > 0" }
        require(durationRatio > 0.0) { "durationRatio must be > 0" }
    }
}

/** 三档的容差系数：严格收紧、宽松放宽。 */
internal fun Strictness.toleranceScale(): Double = when (this) {
    Strictness.STRICT -> 0.6
    Strictness.STANDARD -> 1.0
    Strictness.LENIENT -> 1.6
}

/** 契约容差 + 档位 → 实际门限。 */
fun CalibOptions.toleranceProfile(): ToleranceProfile {
    val scale = strictness.toleranceScale()
    return ToleranceProfile(
        strictness = strictness,
        rhythmMs = tolerance.rhythm_ms * scale,
        pitchCents = tolerance.pitch_cents * scale,
        durationRatio = tolerance.duration_ratio * scale,
    )
}

// ── 逐小节与整体摘要 ───────────────────────────────────────────────────────

/**
 * 一个小节的判定汇总。
 *
 * `accuracy` 与 [PracticeSummary.accuracy] 同口径：`correct / (total - undetermined)`，
 * 分母为 0 时 null。**口径必须与总表一致**，否则界面会出现「总表 90%、逐小节平均 70%」
 * 这种自相矛盾的数字（对多音/漏音多的小节做简单平均就会这样）。
 */
data class MeasureDigest(
    val measure_index: Int,
    val total: Int,
    val correct: Int,
    val wrong: Int,
    val missed: Int,
    val undetermined: Int,
    val accuracy: Double?,
    /** 键为 [ErrorType.wire]；只含出现过的类型。 */
    val error_counts: Map<String, Int>,
) {
    /** 需要练的音数（错 + 漏）。 */
    val problemNotes: Int get() = wrong + missed
}

/** 对齐质量：报告要能说明「这次判定本身有多可信」。 */
data class AlignmentQuality(
    val final_confidence: Double,
    val mean_confidence: Double,
    val min_confidence: Double,
    /** 已断定的秒/tick；冷启动没学到时为 null。 */
    val seconds_per_tick: Double?,
    val degraded: Boolean,
)

/**
 * T-0505：报告的「可读层」——契约 [com.guitarscore.contract.PracticeReport] 之外的
 * 逐小节汇总与针对性建议。
 *
 * 为什么不塞进 `PracticeReport`：契约冻结，加字段要 A0 盖章 + RFC；而这些数字全部
 * 可以从报告的 `per_note` 纯函数重算，界面/日志各取所需即可。
 */
data class PracticeDigest(
    val summary: PracticeSummary,
    val measures: List<MeasureDigest>,
    /** 错得最多的小节（最多 3 个，只含真的有错的小节），用于「重点练这里」。 */
    val weakest_measures: List<MeasureDigest>,
    val alignment: AlignmentQuality,
    /** 可直接显示给用户的建议，已排序，最多 4 条。 */
    val tips: List<String>,
    val ignored_errors: Int,
    val corrected_notes: Int,
) {
    /** 有错的小节数（用于「全曲有 3 个段落需要单独练」）。 */
    val measuresWithProblems: Int get() = measures.count { it.problemNotes > 0 }
}

// ── 摘要生成 ───────────────────────────────────────────────────────────────

/**
 * 逐小节汇总。**按小节号升序**输出；小节直接取自逐音判定的 `measure_index`
 * （不假设谱面小节连续编号，反复段会重复出现同一小节号时以线性序首次为准）。
 */
fun measureDigests(perNote: List<NoteJudgement>): List<MeasureDigest> {
    if (perNote.isEmpty()) return emptyList()
    val order = ArrayList<Int>()
    val buckets = LinkedHashMap<Int, MutableList<NoteJudgement>>()
    for (judged in perNote) {
        val bucket = buckets.getOrPut(judged.measure_index) {
            order.add(judged.measure_index)
            ArrayList()
        }
        bucket.add(judged)
    }
    return order.sorted().map { measureIndex ->
        val notes = buckets.getValue(measureIndex)
        var correct = 0
        var wrong = 0
        var missed = 0
        var undetermined = 0
        val errors = LinkedHashMap<String, Int>()
        for (judged in notes) {
            when (judged.judgement) {
                Judgement.CORRECT -> correct++
                Judgement.WRONG -> wrong++
                Judgement.MISSED -> missed++
                Judgement.UNDETERMINED, Judgement.EXTRA -> Unit
            }
            if (judged.tier == ConfidenceTier.UNDETERMINED) undetermined++
            judged.error_type?.let { errors[it.wire] = (errors[it.wire] ?: 0) + 1 }
        }
        val denominator = notes.size - undetermined
        MeasureDigest(
            measure_index = measureIndex,
            total = notes.size,
            correct = correct,
            wrong = wrong,
            missed = missed,
            undetermined = undetermined,
            accuracy = if (denominator <= 0) null else correct.toDouble() / denominator,
            error_counts = errors,
        )
    }
}

/** 错得最多的小节：[limit] 个，按 (错+漏) 降序、正确率升序、小节号升序。 */
fun weakestMeasures(measures: List<MeasureDigest>, limit: Int = 3): List<MeasureDigest> =
    measures.filter { it.problemNotes > 0 }
        .sortedWith(
            compareByDescending<MeasureDigest> { it.problemNotes }
                .thenBy { it.accuracy ?: 1.0 }
                .thenBy { it.measure_index },
        )
        .take(limit.coerceAtLeast(1))

/** 建议里用的错误类型中文名。 */
internal fun errorLabel(wire: String): String = when (wire) {
    ErrorType.WRONG_PITCH.wire -> "音高"
    ErrorType.MISSED_NOTE.wire -> "漏音"
    ErrorType.EXTRA_NOTE.wire -> "多音"
    ErrorType.DURATION_SHORT.wire -> "时值偏短"
    ErrorType.DURATION_LONG.wire -> "时值偏长"
    ErrorType.RHYTHM_EARLY.wire -> "抢拍"
    ErrorType.RHYTHM_LATE.wire -> "拖拍"
    ErrorType.CHORD_MISSING_NOTE.wire -> "和弦缺音"
    ErrorType.CHORD_EXTRA_NOTE.wire -> "和弦多音"
    ErrorType.VOICE_MISSING.wire -> "整声部缺失"
    ErrorType.SUSTAIN_SHORT.wire -> "延音不足"
    ErrorType.SLIDE_ORNAMENT_ANOMALY.wire -> "滑音/装饰音异常"
    ErrorType.UNDETERMINED.wire -> "无法判定"
    else -> wire
}

/**
 * 生成给人看的建议。
 *
 * 顺序即重要度：先「练哪一段」，再「改什么毛病」，最后「设备/检测」类提示。
 * 刻意最多 4 条——练习结束时人说三句才记得住，给十条等于没给。
 */
internal fun practiceTips(
    summary: PracticeSummary,
    weakest: List<MeasureDigest>,
    perNote: List<NoteJudgement>,
    alignment: AlignmentQuality,
    degradationReason: String?,
    ignoredErrors: Int,
): List<String> {
    val tips = ArrayList<String>(5)

    // 1. 先给「练哪里」。
    weakest.firstOrNull()?.let { worst ->
        val dominant = worst.error_counts.maxByOrNull { it.value }?.key?.let(::errorLabel)
        val where = if (dominant != null) "，主要是$dominant" else ""
        tips.add("第 ${worst.measure_index + 1} 小节错得最多（${worst.problemNotes} 个音$where）：先慢速单练这一段")
    }

    // 2. 整体抢拍/拖拍（只有系统性偏移才提，单个错音不提）。
    val timed = perNote.mapNotNull { judged ->
        judged.deviation?.rhythm_ms?.takeIf { judged.judgement != Judgement.UNDETERMINED }
    }
    if (timed.size >= 4) {
        val mean = timed.sum() / timed.size
        if (mean <= -40.0) {
            tips.add("整体偏早约 ${(-mean).toInt()} ms（${timed.size} 个音）：跟着节拍器把每个音压到拍点上")
        } else if (mean >= 40.0) {
            tips.add("整体偏晚约 ${mean.toInt()} ms（${timed.size} 个音）：提前看下一拍，别等听到再动")
        }
    }

    // 3. 音准问题集中时，指向按弦而不是泛泛的「多练」。
    val pitchErrors = summary.error_counts[ErrorType.WRONG_PITCH.wire] ?: 0
    val playedCorrect = summary.correct_notes
    if (pitchErrors >= 3 && pitchErrors * 5 >= playedCorrect) {
        tips.add("音高错了 $pitchErrors 个音：检查调弦、按弦位置与横按压力，别用按偏的品凑音")
    }

    // 4. 整声部缺失——这是「没弹」而不是「弹错」，练习建议完全不同。
    val voiceMissing = perNote.firstOrNull { it.error_type == ErrorType.VOICE_MISSING }
    if (voiceMissing != null) {
        val count = perNote.count { it.error_type == ErrorType.VOICE_MISSING }
        tips.add(
            "第 ${voiceMissing.measure_index + 1} 小节第 ${voiceMissing.voice_index + 1} 声部整段没弹" +
                "（共 $count 个音）：先把两个声部拆开各弹一遍再合",
        )
    }

    // 5. 漏音多说明是「跟不上」而不是「弹错」，指向换把/右手。
    val missed = summary.missed_notes
    if (missed >= 3 && voiceMissing == null) {
        tips.add("漏了 $missed 个音：多为换把或右手交替跟不上，先把这一段降到 60% 速度")
    }

    // 6. 证据不足：这是检测问题，不是演奏问题，必须与错误分开说。
    if (summary.undetermined_notes >= 3 && summary.undetermined_notes * 6 >= summary.judged_notes) {
        tips.add(
            "有 ${summary.undetermined_notes} 个音证据不足、未计入正确率：" +
                "把设备靠近音孔、降低环境噪声后重测这一段",
        )
    }

    // 7. 降级：界面必须明示（契约要求），报告里也要说清哪一段只判了起音。
    if (degradationReason != null) {
        tips.add("检测到轮指/快速分解段（$degradationReason）：该段只判起音，音高未参与评分")
    }

    // 8. 对齐本身不可信时，先说这个——否则上面的数字都会误导。
    if (alignment.mean_confidence < 0.6) {
        tips.add("整体对齐置信度偏低（${formatPercent(alignment.mean_confidence)}）：先弹一个稳定的起始拍再开始")
    }

    if (tips.isEmpty()) {
        val accuracy = summary.accuracy
        tips.add(
            if (accuracy == null || accuracy >= 0.98) {
                "全曲无明显问题：下次把速度提高 5%，或换一首更难的曲目"
            } else {
                "整体完成度不错：把「第 ${(weakest.firstOrNull()?.measure_index ?: 0) + 1} 小节」再过两遍即可"
            },
        )
    }
    if (ignoredErrors > 0 && tips.size < 4) {
        tips.add("已忽略 $ignoredErrors 个误报，它们不计入正确率")
    }
    return tips.take(4)
}

private fun formatPercent(value: Double): String {
    val percent = (value * 1000).toInt() / 10.0
    return "$percent%"
}

// ── 文本报告（日志/自检/无界面环境用） ──────────────────────────────────────

/**
 * 把 [com.guitarscore.contract.PracticeReport] + [PracticeDigest] 渲染成纯文本。
 *
 * 为什么要有它：契约只定义了结构化报告，而「报告能不能用」要靠人读一遍才知道。
 * 自检页、CI 证据、无界面环境（jvmTest）都用这一个函数，保证看到的是同一份内容。
 */
fun renderPracticeReport(
    report: com.guitarscore.contract.PracticeReport,
    digest: PracticeDigest,
): String {
    val summary = report.summary
    val out = StringBuilder()
    out.appendLine("练习报告 ${report.report_id}")
    out.appendLine("会话 ${report.session_id} · 谱面版本 ${report.timeline_revision} · 契约 ${report.version}")
    out.appendLine("${report.started_at_utc} → ${report.ended_at_utc}（${formatSeconds(report.duration_seconds)}）")
    val accuracy = summary.accuracy?.let { formatPercent(it) } ?: "—（无可计入的音）"
    out.appendLine(
        "正确率 $accuracy（${summary.correct_notes}/${summary.accuracy_denominator} 计入；" +
            "${summary.undetermined_notes} 个证据不足未计入）",
    )
    out.appendLine()
    out.appendLine(
        "判定：正确 ${summary.correct_notes} · 错音 ${summary.wrong_notes} · 漏音 ${summary.missed_notes} · " +
            "多音 ${summary.extra_notes} · 无法判定 ${summary.undetermined_notes}",
    )
    out.appendLine("档位 ${report.thresholds.let { "确定≥${it.confirmed} 疑似≥${it.suspect}" }}")
    if (digest.corrected_notes > 0) out.appendLine("人工纠正 ${digest.corrected_notes} 个音")
    if (digest.ignored_errors > 0) out.appendLine("已忽略误报 ${digest.ignored_errors} 个")
    if (report.degradation.mode != com.guitarscore.contract.DegradationMode.NONE) {
        out.appendLine("降级：${report.degradation.mode.wire}（${report.degradation.reason ?: "未说明"}）")
    }

    if (summary.error_counts.isNotEmpty()) {
        out.appendLine()
        out.appendLine("错误类型")
        val sorted = summary.error_counts.entries.sortedByDescending { it.value }
        for ((wire, count) in sorted) {
            out.appendLine("  ${errorLabel(wire)}（$wire）× $count")
        }
    }

    if (digest.measures.isNotEmpty()) {
        out.appendLine()
        out.appendLine("逐小节")
        for (measure in digest.measures) {
            val acc = measure.accuracy?.let { formatPercent(it) } ?: "—"
            val dominant = measure.error_counts.maxByOrNull { it.value }?.key?.let(::errorLabel) ?: "—"
            out.appendLine(
                "  第 ${measure.measure_index + 1} 小节  ${measure.total} 音 · 对 ${measure.correct} · " +
                    "错 ${measure.wrong} · 漏 ${measure.missed} · 未定 ${measure.undetermined} · " +
                    "正确率 $acc · 主要 $dominant",
            )
        }
    }

    out.appendLine()
    out.appendLine("对齐：均值 ${formatPercent(digest.alignment.mean_confidence)} / " +
        "最低 ${formatPercent(digest.alignment.min_confidence)} / " +
        "末尾 ${formatPercent(digest.alignment.final_confidence)}" +
        (digest.alignment.seconds_per_tick?.let { " · 速度 ${formatSecondsPerTick(it)}" } ?: ""))

    val errorNotes = report.per_note.filter { it.judgement == Judgement.WRONG || it.judgement == Judgement.MISSED }
    if (errorNotes.isNotEmpty()) {
        out.appendLine()
        out.appendLine("逐音（仅错误）")
        for (judged in errorNotes) {
            val pitch = "${judged.expected_pitch_midi ?: "—"}/${judged.observed_pitch_midi ?: "—"}"
            out.appendLine(
                "  第 ${judged.measure_index + 1} 小节 # 第 ${judged.linear_index} 音 · " +
                    "${judged.judgement.wire} · ${judged.error_type?.wire ?: "—"} · " +
                    "音高 $pitch · 置信 ${formatConfidence(judged.confidence)} · " +
                    (judged.suggested_fix ?: "—"),
            )
        }
    }

    out.appendLine()
    out.appendLine("建议")
    for (tip in digest.tips) out.appendLine("  · $tip")
    return out.toString().trimEnd()
}

private fun formatSeconds(seconds: Double): String {
    val rounded = (seconds * 10).toLong() / 10.0
    return "${rounded} s"
}

private fun formatConfidence(value: Double): String {
    val hundredths = (value * 100).toInt()
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}

private fun formatSecondsPerTick(value: Double): String {
    // 1.042e-3 s/tick → 120.0 BPM @ 480 tick/四分音符：给出人更认得的 BPM。
    val bpm = 60.0 / (value * 480.0)
    val rounded = (bpm * 10).toLong() / 10.0
    return "${rounded} BPM"
}

/** 供测试/界面判断一个偏差是否超出档位门限。 */
internal fun NoteJudgement.rhythmExceeds(profile: ToleranceProfile): Boolean =
    deviation?.rhythm_ms?.let { abs(it) > profile.rhythmMs } ?: false

internal fun NoteJudgement.pitchExceeds(profile: ToleranceProfile): Boolean =
    deviation?.pitch_cents?.let { abs(it) > profile.pitchCents } ?: false

internal fun NoteJudgement.durationExceeds(profile: ToleranceProfile): Boolean =
    deviation?.duration_ratio?.let { abs(it) > profile.durationRatio } ?: false
