package com.guitarscore.tools.scorelint

import com.guitarscore.contract.Event
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.audio.HeardNote
import com.guitarscore.core.audio.ScoreTranscriber
import com.guitarscore.core.audio.TranscriptionConfig
import com.guitarscore.core.audio.TranscriptionResult
import com.guitarscore.core.audio.TempoSource
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter
import java.io.File
import java.io.IOException

/**
 * `transcribe <notes.json> [-o out.musicxml] [--bpm N] [--title T] [--finger]`
 *
 * T-0506 的转谱出口：**听到的音 → 可编辑谱面 → 真的 MusicXML 文件 → 再导入复检**。
 *
 * 输入是一份「检测结果」而不是音频：起音与音高由 core/audio 的 T-0502/T-0503 产出，
 * 这里只负责把它们整理成谱面。这样这个命令就能在没有麦克风的机器上复现与验收。
 *
 * 输入 JSON（字段名与 `docs/handoff/transcription.md` 一致）：
 * ```json
 * {
 *   "title": "练习录音",
 *   "bpm": 100,
 *   "notes": [ { "t": 0.0, "midi": 64, "conf": 0.9 } ]
 * }
 * ```
 * `bpm` 可省（省略则按起音间隔估）；`conf` 可省（默认 1.0）。
 */
internal object TranscribeCommand {

    fun run(args: List<String>): Int {
        var input: String? = null
        var output: String? = null
        var bpm: Double? = null
        var title: String? = null
        var applyFingering = false
        var gridDivision = TranscriptionConfig().gridDivision

        var index = 0
        while (index < args.size) {
            when (val arg = args[index]) {
                "-o", "--output" -> output = args.getOrNull(++index) ?: throw UsageError("-o 需要一个输出路径")
                "--bpm" -> {
                    val raw = args.getOrNull(++index) ?: throw UsageError("--bpm 需要数值")
                    bpm = raw.toDoubleOrNull()?.takeIf { it in 20.0..400.0 }
                        ?: throw UsageError("--bpm 需要 20..400 的数字，实际 $raw")
                }
                "--title" -> title = args.getOrNull(++index) ?: throw UsageError("--title 需要文字")
                "--grid" -> {
                    val raw = args.getOrNull(++index) ?: throw UsageError("--grid 需要整数")
                    gridDivision = raw.toIntOrNull() ?: throw UsageError("--grid 需要整数，实际 $raw")
                }
                "--finger" -> applyFingering = true
                else -> {
                    if (arg.startsWith("-")) throw UsageError("未知选项：$arg")
                    if (input != null) throw UsageError("transcribe 一次只接一份检测结果")
                    input = arg
                }
            }
            index++
        }

        val defaultTicksPerQuarter = TranscriptionConfig().ticksPerQuarter
        if (defaultTicksPerQuarter % gridDivision != 0) {
            throw UsageError(
                "--grid 必须整除每拍 tick 数 $defaultTicksPerQuarter，实际 $gridDivision" +
                    "（可选 1/2/3/4/6/8/10/12/16/20/24/30/32/40/48/60/64 等约数）",
            )
        }

        val inputPath = input ?: throw UsageError("transcribe 缺少输入 JSON（见 --help）")
        val inputFile = inputFile(inputPath)
        val notes = readNotes(inputFile)
        val resolvedOutput = output?.let { File(Cli.resolvePath(it).path) }
            ?: File(inputFile.parentFile, inputFile.nameWithoutExtension + ".musicxml")

        val config = TranscriptionConfig(
            bpm = bpm,
            title = title ?: inputFile.nameWithoutExtension,
            gridDivision = gridDivision,
            scoreId = inputFile.nameWithoutExtension,
        )
        val result = ScoreTranscriber.transcribe(notes, config)

        printHeadline("score-lint transcribe")
        printField("输入", "${inputFile.path}（${notes.size} 个音）")
        printField("拍速", "${formatBpm(result.report.bpm)} BPM（${result.report.tempoSource.note}）")
        val gridMs = 60000.0 / result.report.bpm / config.gridDivision
        printField(
            "量化",
            "网格 ${describeGrid(config.gridDivision)}（${config.ticksPerQuarter / config.gridDivision} tick）· " +
                "平均偏差 ${result.report.meanSnapErrorMs.ms()} ms · 最大 ${result.report.maxSnapErrorMs.ms()} ms" +
                "（网格 ${gridMs.ms()} ms）",
        )
        printField(
            "谱面",
            "${result.report.measures} 小节 · ${result.report.writtenEvents} 个事件" +
                (if (result.report.chordOnsets > 0) "（${result.report.chordOnsets} 处同时发声）" else "") +
                (if (result.report.dropped.isEmpty()) " · 无音被丢弃" else " · 丢弃 ${result.report.dropped.size} 个音"),
        )
        result.report.dropped.take(5).forEach { dropped ->
            println("    · ${dropped.reason.note}：t=${dropped.note.timeSeconds} s midi=${dropped.note.midiPitch}")
        }
        if (result.report.dropped.size > 5) {
            println("    … 其余 ${result.report.dropped.size - 5} 个略")
        }

        val draftBytes = MusicXmlWriter.writeBytes(result.score)
        if (!applyFingering) {
            writeFileOrFail(resolvedOutput, draftBytes)
            printField("指法", "未求解（加 --finger 走 A1 求解器；转谱本身不带指法）")
            printField("导出", "${resolvedOutput.path}（${draftBytes.size} 字节）")
            return finish(result, resolvedOutput, draftBytes)
        }

        // 指法要经过解析→展开→求解，而那条链路的入口是文件：先落一份草稿再复用 solve。
        val draftFile = File(resolvedOutput.parentFile ?: File("."), resolvedOutput.nameWithoutExtension + ".draft.musicxml")
        writeFileOrFail(draftFile, draftBytes)
        printField("草稿", "${draftFile.name}（求解链路只接文件，先落草稿再求解）")
        val solveCode = try {
            SolveCommand.run(listOf(draftFile.path, "-o", resolvedOutput.path))
        } finally {
            draftFile.delete()
        }
        if (solveCode != 0) {
            println()
            println("结果：失败（指法求解未通过，见上面的 ✗）")
            return 1
        }
        return finish(result, resolvedOutput, draftBytes)
    }

    /** 导出后的复检：文件必须真的能被导入器解析，且音高/位置与转谱结果一致。 */
    private fun finish(result: TranscriptionResult, output: File, sourceBytes: ByteArray): Int {
        val bytes = try {
            output.readBytes()
        } catch (e: IOException) {
            throw InputError("读不了刚写出的文件 ${output.path}：${e.message}", e)
        }
        val reimported = try {
            MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)
        } catch (e: Exception) {
            println("  ✗ 导出复检失败：重新导入抛异常 ${e::class.simpleName}: ${e.message}")
            println()
            println("结果：失败（导出的 MusicXML 不能被真实导入器解析）")
            return 1
        }
        val expected = notesOf(result.score)
        val actual = notesOf(reimported)
        val events = reimported.measures.sumOf { measure -> measure.voices.sumOf { it.events.size } }
        printField(
            "复检",
            "重新导入成功：${reimported.measures.size} 小节 / $events 个事件 / " +
                "${actual.size} 个发声事件",
        )
        if (expected != actual) {
            val missing = expected.toMutableList()
            actual.forEach { missing.remove(it) }
            val extra = actual.toMutableList()
            expected.forEach { extra.remove(it) }
            println("  ✗ 音高/位置与转谱结果不一致：缺 ${missing.take(5)}；多 ${extra.take(5)}")
            println()
            println("结果：失败（往返后音高或起音位置变了）")
            return 1
        }
        printField("草稿大小", "${sourceBytes.size} 字节（转谱草稿）；最终 ${bytes.size} 字节")
        if (result.report.reviewReasons.isNotEmpty()) {
            println()
            println("需要校对：")
            result.report.reviewReasons.forEach { println("  · $it") }
        }
        println()
        println("结果：通过（谱面可编辑：MusicXML 往返后音高与起音位置一致）")
        return 0
    }

    /** 发声事件的身份三元组：小节 + 小节内 tick + 音高。跨小节拆开的延音段各算一个。 */
    private fun notesOf(score: Score): List<String> = score.measures.flatMap { measure ->
        measure.voices.flatMap { voice -> voice.events }
            .filter { !it.is_rest && it.pitch_midi != null }
            .sortedWith(compareBy<Event>({ it.measure_index }, { it.onset_tick }, { it.pitch_midi }))
            .map { "${it.measure_index}:${it.onset_tick}:${it.pitch_midi}" }
    }

    private fun readNotes(file: File): List<HeardNote> {
        val text = try {
            file.readText()
        } catch (e: IOException) {
            throw InputError("读不了文件 ${file.path}：${e.message}", e)
        }
        if (text.isBlank()) throw InputError("文件是空的：${file.path}")
        val root = try {
            JsonParser.parse(text)
        } catch (e: JsonParseException) {
            throw InputError("不是合法的 JSON：${file.path}（${e.message}）", e)
        }
        val view = JsonView(root, "\$")
        val items = try {
            view.array("notes")
        } catch (e: JsonParseException) {
            throw InputError("输入缺少 notes 数组：${e.message}", e)
        }
        if (items.isEmpty()) throw InputError("notes 是空的：${file.path}（没有听到任何音）")
        return items.map { item ->
            val time = try {
                item.double("t")
            } catch (e: JsonParseException) {
                throw InputError("${item.path} 缺少 t（起音绝对秒）：${e.message}", e)
            }
            val midi = try {
                item.int("midi")
            } catch (e: JsonParseException) {
                throw InputError("${item.path} 缺少 midi：${e.message}", e)
            }
            if (midi !in 0..127) throw InputError("${item.path}.midi 必须 0..127，实际 $midi")
            val confidence = try {
                item.doubleOrNull("conf") ?: 1.0
            } catch (e: JsonParseException) {
                throw InputError("${item.path}.conf 必须是数字：${e.message}", e)
            }
            HeardNote(timeSeconds = time, midiPitch = midi, confidence = confidence)
        }
    }

    private fun describeGrid(division: Int): String = when (division) {
        1 -> "四分"
        2 -> "八分"
        3 -> "八分三连"
        4 -> "十六分"
        6 -> "十六分三连"
        8 -> "三十二分"
        else -> "1/$division"
    }

    private fun formatBpm(bpm: Double): String {
        val rounded = Math.round(bpm * 10.0) / 10.0
        return if (rounded == Math.floor(rounded)) rounded.toInt().toString() else rounded.toString()
    }

    /** 供测试直接复用：把 [HeardNote] 转成谱面。 */
    internal fun transcribe(notes: List<HeardNote>, config: TranscriptionConfig): TranscriptionResult =
        ScoreTranscriber.transcribe(notes, config)

    /** 报告里的拍速来源，打印时用得上；测试也据此断言。 */
    internal fun tempoSourceOf(result: TranscriptionResult): TempoSource = result.report.tempoSource
}
