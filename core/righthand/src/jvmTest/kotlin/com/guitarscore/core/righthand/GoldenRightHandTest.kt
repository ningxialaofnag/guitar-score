package com.guitarscore.core.righthand

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 黄金集右手标注对照（T-0204）。
 *
 * ## 先说结论：黄金集的右手标注不是独立标注
 *
 * 本测试的第一条断言就是**证据**：五首曲子里每一个 `right_finger` 都严格等于
 * 「6/5/4 弦 → p、3 弦 → i、2 弦 → m、1 弦 → a」这条固定映射（除了连音目标必须是
 * null）。也就是说，黄金集的右手列是**按弦号套规则填出来的**，不是演奏者对着谱一句
 * 一句标的。
 *
 * 后果很直接：
 *
 * - 在这份标注上「一致率高」只证明「我的算法约等于那条固定映射」；
 * - 任何真正的交替/轮指/和弦优化都**必然**与它不一致；
 * - 所以本测试不做「一致率必须 ≥ X%」的验收断言，只用松阈值防回归，并把数字打印
 *   出来如实报告。用它标定权重会把算法拉回固定映射。
 *
 * ## 输入口径
 *
 * 黄金集标注里没有毫秒，但 `hand_shape_id = "hs-m{小节}-t{onset_tick}"`
 * （见 `core-test/golden/tools/build_golden.py`）把 onset tick 编进去了，所以能还原
 * 每个事件的真实起始 tick；时值不参与右手手指选择（只影响空弦冲突检查），这里按 0
 * 处理，避免用错误的时值报出假冲突。
 *
 * 左手弦品直接用标注里的值——本测试要评的是**右手**，左手固定成标注值才能把右手的
 * 贡献单独拆出来。
 */
class GoldenRightHandTest {

    private data class GoldenNote(
        val noteId: String,
        val stringNumber: Int,
        val fret: Int,
        val pitch: Int,
        val onsetTick: Long,
        val measureIndex: Int,
        val golden: String?,
    )

    private data class PieceResult(
        val slug: String,
        val tempo: Double,
        val struckNotes: Int,
        val nullNotes: Int,
        val goldenMatchesPlaceholder: Int,
        val mineMatchesGolden: Int,
        val mineAlternated: Int,
        val goldenSameFinger: Int,
        val mineSameFinger: Int,
        val disagreements: List<String>,
        val violations: Int,
    )

    @Test
    fun goldenRightHandComparison() {
        val results = SLUGS.map { slug -> evaluate(slug) }

        var struck = 0
        var placeholderAgree = 0
        var mineAgree = 0
        var goldenSameFinger = 0
        var mineSameFinger = 0
        var violations = 0
        val categories = LinkedHashMap<String, Int>()
        for (row in results) {
            struck += row.struckNotes
            placeholderAgree += row.goldenMatchesPlaceholder
            mineAgree += row.mineMatchesGolden
            goldenSameFinger += row.goldenSameFinger
            mineSameFinger += row.mineSameFinger
            violations += row.violations
            for (disagreement in row.disagreements) {
                val key = disagreement.substringAfter("黄金=").substringBefore(" ")
                    .let { it } + "→" + disagreement.substringAfter("本实现=")
                categories[key] = (categories[key] ?: 0) + 1
            }
        }

        val report = buildString {
            appendLine("=== 黄金集右手对照（T-0204 · 默认权重 · 本机实测）===")
            appendLine("曲目 | 发声音 | 黄金=固定映射 | 本实现=黄金 | 黄金同弦连击 | 本实现同弦连击")
            for (row in results) {
                appendLine(
                    "${row.slug} | ${row.struckNotes} | ${row.goldenMatchesPlaceholder} | " +
                        "${row.mineMatchesGolden} | ${row.goldenSameFinger} | ${row.mineSameFinger}",
                )
            }
            appendLine(
                "合计 | $struck | $placeholderAgree | $mineAgree | " +
                    "$goldenSameFinger | $mineSameFinger",
            )
            appendLine(
                "黄金集右手 = 固定映射（6/5/4→p, 3→i, 2→m, 1→a）的比例 = " +
                    "${percent(placeholderAgree, struck)}",
            )
            appendLine("本实现与黄金集一致率 = ${percent(mineAgree, struck)}")
            appendLine("本实现违规数 = $violations")
            appendLine("不一致类别（黄金→本实现）：" + categories.entries.joinToString("，") { (k, v) -> "$k $v" })
            for (row in results) {
                if (row.disagreements.isEmpty()) continue
                appendLine("-- ${row.slug} 的前几处不一致：")
                row.disagreements.take(8).forEach { appendLine("   · $it") }
            }
        }
        println(report)

        // 1) 黄金集右手就是固定映射：这是本卡最重要的事实，必须被测试锁住。
        assertEquals(
            struck,
            placeholderAgree,
            "黄金集的 right_finger 应当 100% 等于「弦号→手指」的固定映射；" +
                "如果这条不成立，说明黄金集换过标注口径，报告里的结论要重写。\n$report",
        )

        // 2) 算法输出必须干净（H12 / 空弦冲突 / 漏音）。
        assertEquals(0, violations, "右手分配不应有违规\n$report")

        // 3) 交替确实生效：同弦连击数必须明显少于固定映射。
        assertTrue(
            mineSameFinger < goldenSameFinger,
            "本实现的同弦连击（$mineSameFinger）必须少于固定映射（$goldenSameFinger）\n$report",
        )

        // 4) 与固定映射的差异不能跑到「全都不一致」：松阈值防回归，不是验收。
        assertTrue(
            mineAgree.toDouble() / struck >= 0.55,
            "与黄金集一致率过低（${percent(mineAgree, struck)}），检查是不是权重或枚举坏了\n$report",
        )
    }

    // ── 单曲评估 ──────────────────────────────────────────────────────────

    private fun evaluate(slug: String): PieceResult {
        val json = MiniJson.parse(readResource("/scores/$slug.annotation.json"))
        val root = MiniJson.obj(json, slug)
        val piece = MiniJson.obj(root["piece"], "piece")
        val tempo = MiniJson.double(piece["tempo_bpm"], "tempo_bpm")
        val measureTicks = measureTicksOf(MiniJson.string(piece["time_signature"], "time_signature"))
        val openMidi = LinkedHashMap<Int, Int>()
        for (item in MiniJson.array(MiniJson.obj(root["tuning"], "tuning")["strings"], "strings")) {
            val string = MiniJson.obj(item, "string")
            openMidi[MiniJson.int(string["string_id"], "string_id")] =
                MiniJson.int(string["open_pitch_midi"], "open_pitch_midi")
        }
        val assignments = MiniJson.array(
            MiniJson.array(
                MiniJson.obj(root["fingering_result"], "fingering_result")["candidates"],
                "candidates",
            ).firstOrNull()?.let { MiniJson.obj(it, "candidate")["assignments"] },
            "assignments",
        )

        val notes = assignments.map { raw ->
            val assignment = MiniJson.obj(raw, "assignment")
            val noteId = MiniJson.string(assignment["note_id"], "note_id")
            val stringNumber = MiniJson.int(assignment["string_id"], "string_id")
            val fret = MiniJson.int(assignment["fret"], "fret")
            val shapeId = MiniJson.string(assignment["hand_shape_id"], "hand_shape_id")
            val match = SHAPE_ID.matchEntire(shapeId)
                ?: throw IllegalStateException("$slug/$noteId: 无法解析 hand_shape_id=$shapeId")
            GoldenNote(
                noteId = noteId,
                stringNumber = stringNumber,
                fret = fret,
                pitch = openMidi.getValue(stringNumber) + fret,
                // hand_shape_id 里的 t 是**小节内**相对 tick（build_golden.py 的
                // `e['onset_tick']` 口径），必须加上小节起点才是绝对时间。
                onsetTick = (match.groupValues[1].toInt() - 1) * measureTicks +
                    match.groupValues[2].toLong(),
                measureIndex = match.groupValues[1].toInt() - 1,
                golden = MiniJson.stringOrNull(assignment["right_finger"], "right_finger"),
            )
        }

        // 事件：同一 onset tick 一组；只保留需要右手拨的音（黄金集用 null 表示连音目标）。
        val byOnset = LinkedHashMap<Long, MutableList<GoldenNote>>()
        for (note in notes) {
            if (note.golden == null) continue
            byOnset.getOrPut(note.onsetTick) { mutableListOf() } += note
        }
        val tickToMs = 60_000.0 / (tempo * TICKS_PER_QUARTER)
        val strokes = byOnset.entries.sortedBy { it.key }.mapNotNull { (tick, group) ->
            val rightHandNotes = group.map { note ->
                RightHandNote(
                    noteId = note.noteId,
                    linearIndex = notes.indexOf(note),
                    stringNumber = note.stringNumber,
                    fret = note.fret,
                    pitchMidi = note.pitch,
                    onsetMs = tick * tickToMs,
                    endMs = tick * tickToMs,
                )
            }
            if (rightHandNotes.isEmpty()) return@mapNotNull null
            RightHandStroke(
                onsetMs = tick * tickToMs,
                measureIndex = group.first().measureIndex,
                notes = rightHandNotes.sortedByDescending { it.stringNumber },
            )
        }
        val solution = Fixtures.assigner().assign(
            RightHandInput(strokes = strokes, tempoBpm = tempo),
        )

        var placeholderMatches = 0
        var mineMatches = 0
        var mineAlternated = 0
        val disagreements = ArrayList<String>()
        for (note in notes) {
            if (note.golden == null) continue
            if (note.golden == placeholderOf(note.stringNumber)) placeholderMatches++
            val mine = solution.fingerOf(note.noteId)?.wire
            if (mine == note.golden) {
                mineMatches++
            } else {
                disagreements += "${note.noteId} s${note.stringNumber}f${note.fret} " +
                    "黄金=${note.golden} 本实现=$mine"
            }
            if (mine != note.golden && mine != null) mineAlternated++
        }
        val goldenSame = sameStringSameFingerCount(notes)
        val mineSame = solution.stats.sameFingerRepeatCount
        return PieceResult(
            slug = slug,
            tempo = tempo,
            struckNotes = notes.count { it.golden != null },
            nullNotes = notes.count { it.golden == null },
            goldenMatchesPlaceholder = placeholderMatches,
            mineMatchesGolden = mineMatches,
            mineAlternated = mineAlternated,
            goldenSameFinger = goldenSame,
            mineSameFinger = mineSame,
            disagreements = disagreements,
            violations = solution.violations.size,
        )
    }

    /**
     * 黄金集里同一根弦上连续两个音的「同指连击」处数。
     *
     * 只看**真正连续发声**的同弦对（按 onset 排序后相邻），这才是连击。
     */
    private fun sameStringSameFingerCount(notes: List<GoldenNote>): Int {
        val struck = notes.filter { it.golden != null }.sortedBy { it.onsetTick }
        var count = 0
        for (index in 1 until struck.size) {
            val previous = struck[index - 1]
            val current = struck[index]
            if (previous.onsetTick == current.onsetTick) continue // 同一和弦，不算连击
            if (previous.stringNumber != current.stringNumber) continue
            if (previous.golden == current.golden) count++
        }
        return count
    }

    /** 一小节多少 tick：`beats * 4 / beatType` 个四分音符。 */
    private fun measureTicksOf(timeSignature: String): Long {
        val parts = timeSignature.split('/')
        require(parts.size == 2) { "拍号格式不对：$timeSignature" }
        val beats = parts[0].trim().toLong()
        val beatType = parts[1].trim().toLong()
        require(beats > 0 && beatType > 0) { "拍号不合法：$timeSignature" }
        return TICKS_PER_QUARTER * beats * 4 / beatType
    }

    private fun placeholderOf(stringNumber: Int): String = when (stringNumber) {
        6, 5, 4 -> "p"
        3 -> "i"
        2 -> "m"
        else -> "a"
    }

    private fun percent(part: Int, total: Int): String =
        if (total == 0) "n/a" else "${(part * 1000.0 / total).toInt() / 10.0}%"

    private fun readResource(path: String): String {
        val stream = javaClass.getResourceAsStream(path)
            ?: error("黄金集资源找不到：$path（jvmTest 的 resources 里应当挂了 core-test/golden）")
        return stream.use { it.readBytes().decodeToString() }
    }

    companion object {
        private const val TICKS_PER_QUARTER = 480
        private val SHAPE_ID = Regex("""hs-m(\d+)-t(-?\d+)""")

        private val SLUGS = listOf(
            "sor-op60-no1-c-major",
            "giuliani-op1-no1-c-major",
            "tarrega-lagrima-e",
            "tarrega-adelita-e-minor",
            "sor-b-minor-study",
        )
    }
}
