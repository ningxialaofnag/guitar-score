package com.guitarscore.core.semantic

import com.guitarscore.contract.AlterSource
import com.guitarscore.contract.Event
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.Jump
import com.guitarscore.contract.JumpKind
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.ResolvedAlteration
import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.Volta

/**
 * 乐理校验器：内容错误是数据，不是程序错误，所以只返回 [Issue]，绝不抛异常。
 *
 * ## 本任务（T-0101）覆盖的检查
 *
 * - 小节结构：`measure_index` 连续、事件的外层小节一致；
 * - 小节时值与当前拍号相符（弱起小节例外），内容不越出小节；
 * - 反复区间合法（越界、`from > to`、`times < 2`、部分重叠、重复声明）；
 * - 一二房：越界、不在反复内、同组重叠、遍数超出反复遍数、缺失某一房；
 * - 跳转：来源/目标越界、D.C./D.S. 没有终止条件、al Coda 缺 To Coda、To Coda 前面
 *   没有 D.C./D.S.、Fine 不可达；
 * - 延音线与连音线的 F-03 断言（终点右手为空、hammer/pull 同弦、两端音高关系）；
 * - 指法字段范围与“同一时刻同弦不同品”冲突。
 *
 * ## 变音作用域（T-0102）
 *
 * 用 [AccidentalResolver] 按契约 R1–R7 把每个音的最终 alter 解出来，再与
 * `Event.alter` 比对。口径写死如下，都写进 [AccidentalResolver] 的 KDoc：
 *
 * - **权威关系**：`Event.alter` 是“这个音实际怎么拼写”的数据权威，`accidental_display`
 *   是谱面上的墨。二者冲突报 [IssueCodes.ACCIDENTAL_ALTER_MISMATCH]；
 *   `alter` 与“调号+作用域”算出来的值冲突且没有临时记号，报
 *   [IssueCodes.ACCIDENTAL_REQUIRED]——包括“同小节前面有 ♯，这里写 ♮ 却没写还原号”
 *   和“调号本来给 F♯，这里要 F 却没写还原号”两种常见错法。
 * - **来源可区分**：[AlterSource] 区分“调号给的 / 本音临时记号写的 / 同小节继承的 /
 *   跨小节延音线带过来的”，校对界面按它显示依据。同一份解析也通过契约
 *   `Semantics.resolveAccidentals` 对外提供（`issues` 就是本方法里
 *   [IssueCodes.ACCIDENTAL_PIPELINE_CODES] 那组条目）。
 * - **记号的“墨”不在解析结果里**：契约 [ResolvedAlteration] 没有 `accidental_display`
 *   字段（消费方按 `note_id` 回查 `Event` 即可），所以“缺记号/多记号”的判定在这里
 *   用 [eventById] 取回谱面记号。
 * - **多写的记号**：临时记号与作用域里的值相同时报 [IssueCodes.ACCIDENTAL_REDUNDANT]
 *   （warn）——包括“无意义的还原号”。提醒性质的记号是合法排版习惯，所以不是 error。
 * - **调号自身**：`fifths` 越界、挂到不存在的小节、同一小节重复声明、列表不按小节
 *   递增，各有一条 error。
 * - **只查拼写，不查发声音高**：不拿 `pitch_midi` 反推拼写。古典吉他的移八度谱号
 *   （R6）与 8va（R7）本来就让“书写音高”和“发声音高”差 12，`capo` 再差几品；
 *   拿 midi 反查会整首误报。R6/R7 因此在本层的体现是“作用域只按书写音名判定”，
 *   有用例（同一书写音高、midi 差 12，解出的 alter 必须相同）。
 * - **缺拼写的音不判定**：`step/octave/alter` 任一为 null（MIDI 导入没有谱面拼写）
 *   单列在 `AccidentalResolution.unresolved_note_ids`，不猜、不补、不报错。
 * - **反复边界**：作用域是记谱级事实，按书写顺序解析一次；状态过小节线即清空，
 *   反复边界一定在小节线上，所以不会互相污染（有用例断言全曲反复时每个线性事件
 *   的 alter 都等于其书写音的解析值）。
 *
 * ## 返回顺序（契约要求稳定）
 *
 * `measure_index → note_id → code → message` 升序；`null` 的小节号排在 `-1`、
 * `null` 的 note_id 排在空串，保证同一份输入的任何两次调用逐条相等。
 *
 * **面向人的小节号**：消息里的“小节 N”“第 N 小节”用 1 起，与 App 的
 * 「第 N 小节生效」和问题卡片「小节 N」标签一致；[Issue.measure_index] 仍是 0 起的结构下标，
 * 消息里明确写出的 `measure_index=...` 也仍保留 0 起原值。
 *
 * 严重度口径：`error` 必须修（展开会错或数据自相矛盾）；`warn` 可疑但可播放；
 * `info` 仅提示。本实现目前不产出 info。
 */
internal class ScoreValidator(private val score: Score) {
    private val measures = score.measures
    private val measureCount = measures.size
    private val measureIndices = 0 until measureCount
    private val issues = ArrayList<Issue>()

    /** 谱面顺序（小节 → 声部 → onset）的事件；用于建索引与稳定遍历。 */
    private val eventsInScoreOrder: List<Event> = measures.flatMap { measure ->
        measure.voices.flatMap { voice ->
            voice.events.sortedWith(compareBy({ it.onset_tick }, { it.note_id }))
        }
    }

    private val eventById: Map<String, Event> =
        eventsInScoreOrder.associateBy { it.note_id }

    private val noteOrder: Map<String, Int> =
        eventsInScoreOrder.withIndex().associate { (index, event) -> event.note_id to index }

    fun validate(): List<Issue> {
        if (measureCount == 0) return emptyList()

        checkKeySignatures()
        checkMeasureStructure()
        checkMeasureDurations()
        checkRepeats()
        checkVoltas()
        checkJumps()
        checkTies()
        checkAccidentals()
        checkSlurs()
        checkEventFields()
        checkStringConflicts()

        return issues.sortedWith(ISSUE_ORDER)
    }

    // ── 小节结构与时值 ──────────────────────────────────────────────────────

    private fun checkMeasureStructure() {
        measures.forEachIndexed { position, measure ->
            if (measure.measure_index != position) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.MEASURE_INDEX_NOT_CONTIGUOUS,
                    "第 ${position + 1} 个小节的 measure_index=${measure.measure_index}；要求从 0 起连续递增",
                    measure.measure_index,
                )
            }
            for (voice in measure.voices) {
                for (event in voice.events) {
                    if (event.measure_index != measure.measure_index) {
                        report(
                            IssueSeverity.ERROR,
                            IssueCodes.EVENT_MEASURE_MISMATCH,
                            "事件 ${event.note_id} 的 measure_index=${event.measure_index}，" +
                                "与外层小节 ${measure.measure_index + 1} 不一致",
                            event.measure_index,
                            event.note_id,
                        )
                    }
                }
            }
        }
    }

    private fun checkMeasureDurations() {
        val signatures = score.time_signatures.sortedBy { it.measure_index }
        for (signature in signatures) {
            if (signature.measure_index !in measureIndices) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.TIME_SIGNATURE_OUT_OF_RANGE,
                    "拍号声明的 measure_index=${signature.measure_index} 超出小节范围",
                    signature.measure_index,
                )
            }
        }

        for (measure in measures) {
            for (voice in measure.voices) {
                val contentEnd = voice.events.maxOfOrNull { it.onset_tick + it.duration_tick } ?: 0L
                if (contentEnd > measure.duration_ticks) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.MEASURE_CONTENT_OVERFLOW,
                        "小节 ${measure.measure_index + 1} 声部 ${voice.voice_index} 的内容结束于 tick " +
                            "$contentEnd，超过小节长度 ${measure.duration_ticks}",
                        measure.measure_index,
                    )
                }
            }

            val signature = signatures.lastOrNull { it.measure_index <= measure.measure_index } ?: continue
            if (signature.beats < 1 || signature.beat_type < 1) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.TIME_SIGNATURE_INVALID,
                    "小节 ${measure.measure_index + 1} 生效的拍号 ${signature.beats}/${signature.beat_type} 非法",
                    measure.measure_index,
                )
                continue
            }
            val expected =
                score.ticks_per_quarter.toLong() * 4L / signature.beat_type.toLong() * signature.beats.toLong()
            if (expected <= 0L) continue

            val actual = measure.duration_ticks
            // 弱起小节：0 号小节短于名义长度是合法的，不报。
            val isPickup = measure.measure_index == 0 && actual in 1 until expected
            if (!isPickup && actual != expected) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.MEASURE_DURATION_MISMATCH,
                    "小节 ${measure.measure_index + 1} 长度 ${actual} tick，与拍号 " +
                        "${signature.beats}/${signature.beat_type} 要求的 $expected tick 不符",
                    measure.measure_index,
                )
            }
        }
    }

    // ── 反复 ────────────────────────────────────────────────────────────────

    private fun checkRepeats() {
        val repeats = score.playback_map.repeats
        val usable = ArrayList<Repeat>()

        for (repeat in repeats) {
            val fromOk = repeat.from_measure_index in measureIndices
            val toOk = repeat.to_measure_index in measureIndices
            if (!fromOk || !toOk) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.REPEAT_OUT_OF_BOUNDS,
                    "反复 ${repeat.from_measure_index + 1}–${repeat.to_measure_index + 1} " +
                        "超出小节范围 1..$measureCount",
                    repeat.from_measure_index,
                )
                continue
            }
            if (repeat.from_measure_index > repeat.to_measure_index) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.REPEAT_INVALID_RANGE,
                    "反复的起点 ${repeat.from_measure_index + 1} 在终点 ${repeat.to_measure_index + 1} 之后",
                    repeat.from_measure_index,
                )
                continue
            }
            if (repeat.times < 2) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.REPEAT_INVALID_TIMES,
                    "反复遍数必须 ≥ 2，实际 ${repeat.times}",
                    repeat.from_measure_index,
                )
            }
            usable += repeat
        }

        repeats
            .groupBy { Triple(it.from_measure_index, it.to_measure_index, it.times) }
            .values
            .filter { it.size > 1 }
            .forEach { duplicates ->
                val repeat = duplicates.first()
                report(
                    IssueSeverity.WARN,
                    IssueCodes.REPEAT_DUPLICATE,
                    "反复 ${repeat.from_measure_index + 1}–${repeat.to_measure_index + 1} " +
                        "（${repeat.times} 遍）被声明了 ${duplicates.size} 次",
                    repeat.from_measure_index,
                )
            }

        for (i in usable.indices) {
            for (j in i + 1 until usable.size) {
                val a = usable[i]
                val b = usable[j]
                val overlaps = a.from_measure_index <= b.to_measure_index &&
                    b.from_measure_index <= a.to_measure_index
                if (!overlaps) continue
                val nested = (a.from_measure_index <= b.from_measure_index && b.to_measure_index <= a.to_measure_index) ||
                    (b.from_measure_index <= a.from_measure_index && a.to_measure_index <= b.to_measure_index)
                if (!nested) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.REPEAT_OVERLAP,
                        "反复 ${a.from_measure_index + 1}–${a.to_measure_index + 1} 与 " +
                            "${b.from_measure_index + 1}–${b.to_measure_index + 1} 部分重叠；" +
                            "反复只能完全分开或严格嵌套",
                        maxOf(a.from_measure_index, b.from_measure_index),
                    )
                }
            }
        }
    }

    // ── 一二房 ──────────────────────────────────────────────────────────────

    private fun checkVoltas() {
        val repeats = score.playback_map.repeats
        val voltas = score.playback_map.voltas

        for (volta in voltas) {
            val fromOk = volta.from_measure_index in measureIndices
            val toOk = volta.to_measure_index in measureIndices
            if (!fromOk || !toOk) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.VOLTA_OUT_OF_BOUNDS,
                    "二房 ${volta.from_measure_index + 1}–${volta.to_measure_index + 1} 超出小节范围",
                    volta.from_measure_index,
                )
                continue
            }
            if (volta.from_measure_index > volta.to_measure_index) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.VOLTA_INVALID_RANGE,
                    "二房起点 ${volta.from_measure_index + 1} 在终点 ${volta.to_measure_index + 1} 之后",
                    volta.from_measure_index,
                )
                continue
            }
            if (volta.pass_number < 1) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.VOLTA_PASS_OUT_OF_RANGE,
                    "二房的遍数必须 ≥ 1，实际 ${volta.pass_number}",
                    volta.from_measure_index,
                )
            }
            val owner = owningRepeat(volta, repeats)
            if (owner == null) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.VOLTA_OUTSIDE_REPEAT,
                    "二房 ${volta.from_measure_index + 1}–${volta.to_measure_index + 1}" +
                        "（组 ${volta.volta_group_id}）不在任何反复区间内",
                    volta.from_measure_index,
                )
            } else if (volta.pass_number > owner.times) {
                report(
                    IssueSeverity.WARN,
                    IssueCodes.VOLTA_PASS_OUT_OF_RANGE,
                    "二房组 ${volta.volta_group_id} 声明了第 ${volta.pass_number} 房，" +
                        "但所属反复只走 ${owner.times} 遍",
                    volta.from_measure_index,
                )
            }
        }

        voltas.groupBy { it.volta_group_id }.forEach { (groupId, group) ->
            for (i in group.indices) {
                for (j in i + 1 until group.size) {
                    val a = group[i]
                    val b = group[j]
                    if (a.from_measure_index <= b.to_measure_index && b.from_measure_index <= a.to_measure_index) {
                        report(
                            IssueSeverity.ERROR,
                            IssueCodes.VOLTA_OVERLAP,
                            "二房组 $groupId 的第 ${a.pass_number} 房与第 ${b.pass_number} 房区间重叠",
                            minOf(a.from_measure_index, b.from_measure_index),
                        )
                    }
                }
            }

            val owner = group.firstNotNullOfOrNull { owningRepeat(it, repeats) }
            if (owner != null) {
                val declaredPasses = group.map { it.pass_number }.toSet()
                for (pass in 1..owner.times) {
                    if (pass !in declaredPasses) {
                        report(
                            IssueSeverity.WARN,
                            IssueCodes.VOLTA_PASS_MISSING,
                            "反复 ${owner.from_measure_index + 1}–${owner.to_measure_index + 1} " +
                                "走 ${owner.times} 遍，" +
                                "但二房组 $groupId 没有第 $pass 房",
                            group.minOf { it.from_measure_index },
                        )
                    }
                }
            }
        }
    }

    /** 二房归属的反复：起点包住二房起点、区间最小的那个；允许二房紧接反复终点（第 2 房常见写法）。 */
    private fun owningRepeat(volta: Volta, repeats: List<Repeat>): Repeat? =
        repeats
            .filter {
                it.from_measure_index <= volta.from_measure_index &&
                    volta.from_measure_index <= it.to_measure_index + 1
            }
            .minWithOrNull(
                compareBy({ it.to_measure_index - it.from_measure_index }, { it.from_measure_index }),
            )

    // ── 跳转 ────────────────────────────────────────────────────────────────

    private fun checkJumps() {
        val jumps = score.playback_map.jumps
        val hasReplayJump = jumps.any { it.kind == JumpKind.DC || it.kind == JumpKind.DS }
        val usableToCodaTargets = jumps
            .filter { it.kind == JumpKind.TO_CODA }
            .mapNotNull { it.target_measure_index ?: it.coda_measure_index }
            .filter { it in measureIndices }

        for (jump in jumps) {
            if (jump.from_measure_index !in measureIndices) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.JUMP_SOURCE_MISSING,
                    "跳转记号所在小节 ${jump.from_measure_index + 1} 超出小节范围",
                    jump.from_measure_index,
                )
            }

            when (jump.kind) {
                JumpKind.DC, JumpKind.DS -> checkReplayJump(jump, usableToCodaTargets)
                JumpKind.TO_CODA -> checkToCoda(jump, hasReplayJump)
                JumpKind.FINE -> if (!hasReplayJump) {
                    report(
                        IssueSeverity.WARN,
                        IssueCodes.FINE_UNREACHABLE,
                        "Fine 所在小节 ${jump.from_measure_index + 1} 前面没有 D.C./D.S.，展开时不会在此终止",
                        jump.from_measure_index,
                    )
                }
                // Coda 记号只是 Coda 段的定位标记，本身不产生跳转；来源越界上面已查。
                JumpKind.CODA -> Unit
            }
        }
    }

    private fun checkReplayJump(jump: Jump, usableToCodaTargets: List<Int>) {
        val target = jump.target_measure_index
        if (target == null) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.JUMP_TARGET_MISSING,
                "D.C./D.S. 没有目标小节，展开时会被忽略",
                jump.from_measure_index,
            )
        } else if (target !in measureIndices) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.JUMP_TARGET_MISSING,
                "D.C./D.S. 的目标小节 ${target + 1} 不存在",
                jump.from_measure_index,
            )
        } else if (target == jump.from_measure_index) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.JUMP_TARGET_IS_SOURCE,
                "D.C./D.S. 的目标就是自己，展开会死循环（由 4× 上限兜底抛 ExpandLoopException）",
                jump.from_measure_index,
            )
        }

        jump.fine_measure_index?.let { fine ->
            if (fine !in measureIndices) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.FINE_TARGET_MISSING,
                    "D.C./D.S. al Fine 声明的终止小节 ${fine + 1} 不存在",
                    jump.from_measure_index,
                )
            }
        }
        jump.coda_measure_index?.let { coda ->
            if (coda !in measureIndices) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.CODA_TARGET_MISSING,
                    "D.C./D.S. al Coda 声明的 Coda 小节 ${coda + 1} 不存在",
                    jump.from_measure_index,
                )
            }
        }

        if (jump.fine_measure_index == null && jump.coda_measure_index == null) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.JUMP_NO_TERMINATION,
                "D.C./D.S. 既没有 Fine 也没有 Coda，展开会绕回自身；请补 Fine 或 To Coda",
                jump.from_measure_index,
            )
        }
        if (jump.coda_measure_index != null && usableToCodaTargets.isEmpty()) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.JUMP_TO_CODA_MISSING,
                "声明了 al Coda，但谱面没有可用的 To Coda 记号，展开时会一直重复到 4× 上限",
                jump.from_measure_index,
            )
        }
    }

    private fun checkToCoda(jump: Jump, hasReplayJump: Boolean) {
        val target = jump.target_measure_index ?: jump.coda_measure_index
        if (target == null) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.TO_CODA_TARGET_MISSING,
                "To Coda 没有目标小节，展开时会被忽略",
                jump.from_measure_index,
            )
        } else if (target !in measureIndices) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.TO_CODA_TARGET_MISSING,
                "To Coda 的目标小节 ${target + 1} 不存在",
                jump.from_measure_index,
            )
        }
        if (!hasReplayJump) {
            report(
                IssueSeverity.WARN,
                IssueCodes.TO_CODA_UNREACHABLE,
                "To Coda 前面没有 D.C./D.S.，第一遍不会触发；若谱面确无 D.C./D.S. 则这条是噪声",
                jump.from_measure_index,
            )
        }
    }

    // ── 延音线（F-03） ──────────────────────────────────────────────────────

    private fun checkTies() {
        val tieEvents = eventsInScoreOrder.filter { it.tie != null }

        for (event in tieEvents) {
            val tie = event.tie ?: continue
            if (!tie.is_tie_start && !tie.is_tie_stop) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.TIE_STATE_EMPTY,
                    "事件 ${event.note_id} 有 tie 但既不是起点也不是终点",
                    event.measure_index,
                    event.note_id,
                )
            }
        }

        tieEvents.groupBy { event -> event.tie?.tie_group_id ?: "" }.forEach { (groupId, members) ->
            val ordered = members.sortedWith(
                compareBy({ it.measure_index }, { it.onset_tick }, { it.voice_index }, { it.note_id }),
            )
            ordered.forEachIndexed { index, event ->
                val tie = event.tie ?: return@forEachIndexed

                if (tie.is_tie_stop) {
                    val previous = ordered.getOrNull(index - 1)
                    if (previous == null) {
                        report(
                            IssueSeverity.ERROR,
                            IssueCodes.TIE_UNSTARTED,
                            "延音链 $groupId 的终点 ${event.note_id} 没有起点",
                            event.measure_index,
                            event.note_id,
                        )
                    } else {
                        if (previous.pitch_midi != event.pitch_midi) {
                            report(
                                IssueSeverity.ERROR,
                                IssueCodes.TIE_PITCH_MISMATCH,
                                "延音链 $groupId：${previous.note_id}(${previous.pitch_midi}) → " +
                                    "${event.note_id}(${event.pitch_midi}) 音高不同；同音相连才能用延音线，否则应改用连音线",
                                event.measure_index,
                                event.note_id,
                            )
                        }
                        val spellingDiffers = previous.step != null &&
                            event.step != null &&
                            (
                                previous.step != event.step ||
                                    previous.octave != event.octave ||
                                    previous.alter != event.alter
                                )
                        if (previous.pitch_midi == event.pitch_midi && spellingDiffers) {
                            report(
                                IssueSeverity.ERROR,
                                IssueCodes.TIE_SPELLING_MISMATCH,
                                "延音链 $groupId：${previous.note_id}(" +
                                    "${previous.step}${previous.alter?.let { alterSuffix(it) }}" +
                                    "${previous.octave}) → ${event.note_id}(" +
                                    "${event.step}${event.alter?.let { alterSuffix(it) }}" +
                                    "${event.octave}) 发声音高相同但拼写不同；延音线必须连同一个" +
                                    "书写音高，异名同音要用连音线",
                                event.measure_index,
                                event.note_id,
                            )
                        }
                        if (previous.tie?.is_tie_start != true) {
                            report(
                                IssueSeverity.ERROR,
                                IssueCodes.TIE_CHAIN_BROKEN,
                                "延音链 $groupId：${event.note_id} 的前一个音 ${previous.note_id} 不是延音起点",
                                event.measure_index,
                                event.note_id,
                            )
                        }
                    }
                    if (event.right_finger != null) {
                        report(
                            IssueSeverity.ERROR,
                            IssueCodes.TIE_STOP_RIGHT_FINGER_NOT_NULL,
                            "延音终点 ${event.note_id} 右手必须为空（F-03），实际 ${event.right_finger}",
                            event.measure_index,
                            event.note_id,
                        )
                    }
                }

                if (tie.is_tie_start) {
                    val next = ordered.getOrNull(index + 1)
                    if (next == null || next.tie?.is_tie_stop != true) {
                        report(
                            IssueSeverity.ERROR,
                            IssueCodes.TIE_UNTERMINATED,
                            "延音链 $groupId 的起点 ${event.note_id} 没有终点",
                            event.measure_index,
                            event.note_id,
                        )
                    }
                }
            }
        }
    }

    // ── 连音线（F-03） ──────────────────────────────────────────────────────

    /**
     * 连音线的一致性是**两个方向**都要查的，缺一个方向就只查了一半：
     *
     * - 正向（事件 → 声明）：`Event.slur_ids` 里每个 id 都必须在 `Score.slurs` 里
     *   有声明，否则报 [IssueCodes.SLUR_NOT_DECLARED]（悬挂引用）；
     * - 反向（声明 → 事件）：`Score.slurs` 里每条连音线的起点事件都必须在自己的
     *   `slur_ids` 里列上这个 id，否则报 [IssueCodes.SLUR_ID_NOT_REFERENCED]。
     *
     * 反向这条为什么也是 error：`LinearEvent.slur_kinds` 的键只能取自
     * `Event.slur_ids`，起点不引用就填不出种类，击勾弦“同把位”、滑音 `is_slide`
     * 这些演奏法要求会静默失效（T-0206 实测到的“导出谱不可弹”就是这条链的末端）。
     * 起点事件本身不存在时这里不重复报——[validateSlur] 的
     * [IssueCodes.SLUR_NOTE_NOT_FOUND] 已经说明问题了。
     */
    private fun checkSlurs() {
        val declared = score.slurs.map { it.slur_id }.toSet()
        for (event in eventsInScoreOrder) {
            for (slurId in event.slur_ids) {
                if (slurId !in declared) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.SLUR_NOT_DECLARED,
                        "事件 ${event.note_id} 引用了未声明的连音线 $slurId",
                        event.measure_index,
                        event.note_id,
                    )
                }
            }
        }

        for (slur in score.slurs) {
            val start = eventById[slur.from_note_id]
            if (start != null && slur.slur_id !in start.slur_ids) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.SLUR_ID_NOT_REFERENCED,
                    "连音线 ${slur.slur_id} 声明起点 ${slur.from_note_id}，" +
                        "但该事件的 slur_ids=${start.slur_ids} 里没有它；" +
                        "起点不引用，种类（${slur.kind.wire}）就无法随线性事件带出，" +
                        "击勾弦/滑音的演奏法要求会失效",
                    start.measure_index,
                    start.note_id,
                )
            }
            validateSlur(slur)
        }
    }

    private fun validateSlur(slur: Slur) {
        val from = eventById[slur.from_note_id]
        val to = eventById[slur.to_note_id]
        if (from == null || to == null) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.SLUR_NOTE_NOT_FOUND,
                "连音线 ${slur.slur_id} 的端点不在谱面里（from=${slur.from_note_id}，" +
                    "to=${slur.to_note_id}）",
                (from ?: to)?.measure_index,
                (from ?: to)?.note_id,
            )
            return
        }

        if (from.pitch_midi == to.pitch_midi) {
            report(
                IssueSeverity.ERROR,
                IssueCodes.SLUR_PITCH_SAME,
                "连音线 ${slur.slur_id} 两端音高相同（${from.pitch_midi}）；" +
                    "同音相连属于延音线，必须用 tie 而不是 slur（F-03）",
                from.measure_index,
                from.note_id,
            )
        }

        val fromOrder = noteOrder[from.note_id] ?: 0
        val toOrder = noteOrder[to.note_id] ?: 0
        if (fromOrder > toOrder) {
            report(
                IssueSeverity.WARN,
                IssueCodes.SLUR_ORDER,
                "连音线 ${slur.slur_id} 的终点 ${to.note_id} 在起点 ${from.note_id} 之前",
                from.measure_index,
                from.note_id,
            )
        }

        when (slur.kind) {
            SlurKind.HAMMER_ON, SlurKind.PULL_OFF -> {
                if (to.right_finger != null) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.SLUR_TARGET_RIGHT_FINGER_NOT_NULL,
                        "连音线 ${slur.slur_id} 的目标 ${to.note_id} 右手必须为空（F-03），" +
                            "实际 ${to.right_finger}",
                        to.measure_index,
                        to.note_id,
                    )
                }
                val fromString = from.string_id
                val toString = to.string_id
                if (fromString != null && toString != null && fromString != toString) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.SLUR_STRING_MISMATCH,
                        "hammer/pull 两端必须同弦：${from.note_id} 在 $fromString 弦，" +
                            "${to.note_id} 在 $toString 弦",
                        to.measure_index,
                        to.note_id,
                    )
                }
            }

            SlurKind.SLIDE -> {
                val fromString = from.string_id
                val toString = to.string_id
                if (fromString != null && toString != null && fromString != toString) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.SLUR_STRING_MISMATCH,
                        "滑音两端必须同弦：${from.note_id} 在 $fromString 弦，" +
                            "${to.note_id} 在 $toString 弦",
                        to.measure_index,
                        to.note_id,
                    )
                }
                val fromFret = from.fret
                val toFret = to.fret
                if (fromFret != null && toFret != null && fromFret == toFret) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.SLUR_SLIDE_FRET_SAME,
                        "滑音两端品位相同（$fromFret），不构成滑音",
                        to.measure_index,
                        to.note_id,
                    )
                }
            }

            SlurKind.LEGATO -> Unit
        }
    }

    // ── 调号（R1） ──────────────────────────────────────────────────────────

    private fun checkKeySignatures() {
        val keys = score.key_signatures

        for (key in keys) {
            if (key.fifths !in MIN_FIFTHS..MAX_FIFTHS) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.KEY_SIGNATURE_OUT_OF_RANGE,
                    "调号的 fifths=${key.fifths} 超出 -7..7；五度圈最多 7 个升号或 7 个降号",
                    key.measure_index,
                )
            }
            if (key.measure_index !in measureIndices) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.KEY_SIGNATURE_MEASURE_INVALID,
                    "调号挂在不存在的小节 ${key.measure_index + 1}（有效范围 1..$measureCount）",
                    key.measure_index,
                )
            }
        }

        keys.groupBy { it.measure_index }.forEach { (measureIndex, declared) ->
            if (declared.size > 1) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.KEY_SIGNATURE_DUPLICATE,
                    "小节 ${measureIndex + 1} 声明了 ${declared.size} 个调号" +
                        "（fifths=${declared.map { it.fifths }}）；同一个小节只能有一个生效调号",
                    measureIndex,
                )
            }
        }

        keys.zipWithNext().forEach { (previous, current) ->
            if (current.measure_index < previous.measure_index) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.KEY_SIGNATURE_OUT_OF_ORDER,
                    "调号列表不是按小节递增：${previous.measure_index + 1} → ${current.measure_index + 1}；" +
                        "R1 要求“生效到下一调号”，无序列表会让生效区间不确定",
                    current.measure_index,
                )
            }
        }
    }

    // ── 变音作用域（R1–R7） ─────────────────────────────────────────────────

    private fun checkAccidentals() {
        for (event in eventsInScoreOrder) {
            if (event.is_rest && (event.step != null || event.octave != null || event.alter != null || event.accidental_display != null)) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.REST_HAS_SPELLING,
                    "休止符 ${event.note_id} 不应有谱面拼写" +
                        "（step=${event.step} octave=${event.octave} alter=${event.alter}" +
                        " accidental=${event.accidental_display?.wire}）",
                    event.measure_index,
                    event.note_id,
                )
            }
        }

        val resolution = AccidentalResolver(score).resolve()
        for (resolved in resolution.alterations) {
            // resolver 只把“有谱面拼写”的音放进 alterations，这里的 null 走不到；
            // 判空是为了不让一次数据演进把 null 当成“越界 alter”误报。
            val writtenAlter = resolved.written_alter ?: continue
            if (writtenAlter !in MIN_ALTER..MAX_ALTER) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.ALTER_OUT_OF_RANGE,
                    "事件 ${resolved.note_id} 的 alter=$writtenAlter 超出 " +
                        "-2..+2；谱面只能写重升/重降，更极端的拼写请用等音改写",
                    resolved.measure_index,
                    resolved.note_id,
                )
                continue
            }

            // 契约 ResolvedAlteration 不带谱面记号（消费方按 note_id 回查 Event），
            // “缺记号/多记号”的判定在这里取回 Event.accidental_display。
            val display = eventById[resolved.note_id]?.accidental_display
            if (display == null) {
                if (resolved.resolved_alter != writtenAlter) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.ACCIDENTAL_REQUIRED,
                        missingAccidentalMessage(resolved, writtenAlter),
                        resolved.measure_index,
                        resolved.note_id,
                    )
                }
            } else {
                val symbolAlter = absoluteAlterOf(display)
                if (symbolAlter != writtenAlter) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.ACCIDENTAL_ALTER_MISMATCH,
                        "事件 ${resolved.note_id} 写着 ${display.wire}（绝对 alter=$symbolAlter），" +
                            "但 alter=$writtenAlter；记号和音高拼写必须一致" +
                            "（重升/重降必须是 ±2）",
                        resolved.measure_index,
                        resolved.note_id,
                    )
                } else if (symbolAlter == resolved.prior_alter) {
                    report(
                        IssueSeverity.WARN,
                        IssueCodes.ACCIDENTAL_REDUNDANT,
                        "事件 ${resolved.note_id} 的 ${display.wire} 没有改变任何东西：" +
                            "作用域里本来就被 ${describeScope(resolved)} 定成 alter=$symbolAlter；" +
                            "提醒性质的记号合法，但如果是误写请删掉",
                        resolved.measure_index,
                        resolved.note_id,
                    )
                }
            }
        }
    }

    private fun missingAccidentalMessage(resolved: ResolvedAlteration, writtenAlter: Int): String {
        val spelling = "${resolved.step}${alterSuffix(writtenAlter)}${resolved.octave}"
        val scope = describeScope(resolved)
        return when (resolved.source) {
            AlterSource.INHERITED_IN_MEASURE ->
                "事件 ${resolved.note_id}（$spelling）没有临时记号，但同小节前面 " +
                    "${resolved.inherited_from} 的临时记号仍生效（alter=${resolved.prior_alter}）；" +
                    "要还原必须显式写还原号"
            AlterSource.TIE_CARRIED ->
                "事件 ${resolved.note_id}（$spelling）没有临时记号，但跨小节延音线把 " +
                    "${resolved.inherited_from} 的 alter=${resolved.prior_alter} 带进了本小节；" +
                    "要改音高必须显式写临时记号"
            AlterSource.KEY_SIGNATURE ->
                "事件 ${resolved.note_id}（$spelling）没有临时记号，按" + 
                    "$scope 应为 alter=${resolved.prior_alter}，数据却是 alter=$writtenAlter"
            AlterSource.WRITTEN_ACCIDENTAL ->
                "事件 ${resolved.note_id}（$spelling）的临时记号缺失；按" + 
                    "$scope 应为 alter=${resolved.prior_alter}"
        }
    }

    private fun describeScope(resolved: ResolvedAlteration): String = when (resolved.source) {
        AlterSource.KEY_SIGNATURE ->
            "调号 fifths=${resolved.key_fifths}（${resolved.step} 的 alter=${resolved.key_alter}）"
        AlterSource.INHERITED_IN_MEASURE, AlterSource.TIE_CARRIED ->
            "前面已生效的 alter=${resolved.prior_alter}"
        AlterSource.WRITTEN_ACCIDENTAL -> "本音自己的临时记号"
    }

    // ── 事件字段与同弦冲突 ──────────────────────────────────────────────────

    private fun checkEventFields() {
        for (event in eventsInScoreOrder) {
            if (event.is_rest && event.pitch_midi != null) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.REST_HAS_PITCH,
                    "休止符 ${event.note_id} 不应有音高 ${event.pitch_midi}",
                    event.measure_index,
                    event.note_id,
                )
            }
            if (event.is_grace && event.duration_tick != 0L) {
                report(
                    IssueSeverity.ERROR,
                    IssueCodes.GRACE_HAS_DURATION,
                    "装饰音 ${event.note_id} 的时值必须为 0，实际 ${event.duration_tick}",
                    event.measure_index,
                    event.note_id,
                )
            }
            event.string_id?.let { stringId ->
                if (stringId !in 1..6) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.STRING_OUT_OF_RANGE,
                        "事件 ${event.note_id} 的弦号 $stringId 超出 1..6（F-06 恒为 6 弦）",
                        event.measure_index,
                        event.note_id,
                    )
                }
            }
            event.fret?.let { fret ->
                if (fret !in 0..19) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.FRET_OUT_OF_RANGE,
                        "事件 ${event.note_id} 的品位 $fret 超出 0..19",
                        event.measure_index,
                        event.note_id,
                    )
                }
            }
            event.left_finger?.let { finger ->
                if (finger !in 1..4) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.LEFT_FINGER_OUT_OF_RANGE,
                        "事件 ${event.note_id} 的左手手指 $finger 超出 1..4（F-07 只用 ⓵⓶⓷⓸）",
                        event.measure_index,
                        event.note_id,
                    )
                }
            }
            event.right_finger?.let { finger ->
                if (finger !in RIGHT_FINGERS) {
                    report(
                        IssueSeverity.ERROR,
                        IssueCodes.RIGHT_FINGER_INVALID,
                        "事件 ${event.note_id} 的右手手指 \"$finger\" 不是 p/i/m/a（F-07）",
                        event.measure_index,
                        event.note_id,
                    )
                }
            }
        }
    }

    private fun checkStringConflicts() {
        val slots = eventsInScoreOrder
            .filter { !it.is_rest && !it.is_grace && it.string_id != null && it.fret != null }
            .groupBy { Triple(it.measure_index, it.onset_tick, it.string_id ?: 0) }

        for ((slot, members) in slots) {
            val frets = members.mapNotNull { it.fret }.distinct()
            if (frets.size <= 1) continue
            val first = members.minBy { it.note_id }
            report(
                IssueSeverity.ERROR,
                IssueCodes.STRING_FRET_CONFLICT,
                "小节 ${slot.first + 1} 同一时刻的 ${slot.third} 弦出现多个品位 $frets" +
                    "（${members.map { it.note_id }}），同一根弦同一时刻只能按一个品",
                slot.first,
                first.note_id,
            )
        }
    }

    // ── 辅助 ────────────────────────────────────────────────────────────────

    private fun report(
        severity: IssueSeverity,
        code: String,
        message: String,
        measureIndex: Int? = null,
        noteId: String? = null,
        linearIndex: Int? = null,
    ) {
        issues += Issue(
            severity = severity,
            code = code,
            message = message,
            measure_index = measureIndex,
            note_id = noteId,
            linear_index = linearIndex,
        )
    }

    private companion object {
        val RIGHT_FINGERS: Set<String> = setOf("p", "i", "m", "a")

        const val MIN_FIFTHS: Int = -7
        const val MAX_FIFTHS: Int = 7
        const val MIN_ALTER: Int = -2
        const val MAX_ALTER: Int = 2

        /** alter 的书写后缀，只用于 message。 */
        fun alterSuffix(alter: Int): String = when {
            alter > 0 -> "#".repeat(alter)
            alter < 0 -> "b".repeat(-alter)
            else -> ""
        }

        /** 契约要求稳定顺序：measure_index → note_id → code；null 排最前。 */
        val ISSUE_ORDER: Comparator<Issue> = compareBy(
            { it.measure_index ?: -1 },
            { it.note_id ?: "" },
            { it.code },
            { it.message },
        )
    }
}
