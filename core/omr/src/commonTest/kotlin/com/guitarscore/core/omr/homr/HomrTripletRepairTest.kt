/*
 * 第 47 批（T-0507）：真实扫描页三连音/幽灵声部修复的单元测试。
 * 对应的实现：HomrMusicXmlPasses.repairTripletMisreads。
 */
package com.guitarscore.core.omr.homr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomrTripletRepairTest {
    private fun xmlNote(
        voice: Int,
        start: Int,
        duration: Int,
        step: String,
        octave: String,
        position: String,
        type: String = "eighth",
        alter: Int? = null,
    ): HomrXmlNote = HomrXmlNote(
        staff = 1,
        voice = voice,
        pitch = HomrXmlPitch(step, octave, alter),
        duration = duration,
        type = type,
        position = position,
        start = start,
    )

    private fun partOf(measures: List<HomrXmlMeasure>, divisions: Int = 6): HomrXmlPart =
        HomrXmlPart("P1", hasTwoStaves = false, measures = measures.toMutableList(), divisions = divisions)

    private fun measureOf(number: Int, vararg items: HomrXmlItem): HomrXmlMeasure =
        HomrXmlMeasure(number, items = items.toMutableList(), divisions = 6)

    @Test
    fun ghostVoiceIsRemovedAndMisreadTripletsAreRevenedInOverlongMeasure() {
        // 对应 doc15-p0003 第 9 小节：3/4、divisions 6；voice 1 被读成
        // 6 个八分 + 1 个四分 + 2 个八分（30 divisions，应 18）；voice 2 是模型多出的
        // upper2 四分（与 voice 1 的组首音同 pitch 同 start）；voice 3 是附点二分低音。
        val pitches = listOf(
            "E" to "5", "B" to "4", "G" to "4",
            "G" to "5", "B" to "4", "G" to "4",
            "B" to "5", "B" to "4", "G" to "4",
        )
        val durations = listOf(3, 3, 3, 3, 3, 3, 6, 3, 3)
        val main = ArrayList<HomrXmlNote>()
        var start = 0
        for (i in pitches.indices) {
            main.add(
                xmlNote(
                    voice = 1, start = start, duration = durations[i],
                    step = pitches[i].first, octave = pitches[i].second, position = "upper",
                    type = if (durations[i] == 6) "quarter" else "eighth",
                ),
            )
            start += durations[i]
        }
        val ghost = listOf(
            xmlNote(2, 0, 6, "E", "5", "upper2", type = "quarter"),
            xmlNote(2, 9, 6, "G", "5", "upper2", type = "quarter"),
            xmlNote(2, 18, 6, "B", "5", "upper2", type = "quarter"),
        )
        val bass = xmlNote(3, 0, 18, "E", "3", "upper2", type = "half")
        val measure = HomrXmlMeasure(
            1,
            items = (listOf<HomrXmlItem>(HomrXmlTime("3", "4")) + main + ghost + listOf(bass)).toMutableList(),
            divisions = 6,
        )
        val part = partOf(listOf(measure))
        val report = ArrayList<HomrAutoRepairItem>()
        repairTripletMisreads(part, partIndex = 2, report = report)

        val notes = measure.notes()
        assertTrue(notes.none { it.voice == 2 }, "幽灵声部应被删除：${notes.map { it.voice }}")
        assertEquals(
            setOf(HomrAutoRepairKind.GHOST_VOICE, HomrAutoRepairKind.TRIPLET_REARRANGE),
            report.map { it.kind }.toSet(),
        )
        assertTrue(report.all { it.partIndex == 2 && it.measureIndex == 0 })
        assertEquals(3, report.first { it.kind == HomrAutoRepairKind.GHOST_VOICE }.noteCount)
        assertEquals(9, report.first { it.kind == HomrAutoRepairKind.TRIPLET_REARRANGE }.noteCount)
        val mainAfter = notes.filter { it.voice == 1 }.sortedBy { it.start }
        assertEquals(9, mainAfter.size)
        assertEquals((0 until 9).map { it * 2 }, mainAfter.map { it.start }, "三连音起点重排")
        assertTrue(mainAfter.all { it.duration == 2 }, "9 个三连音八分：${mainAfter.map { it.duration }}")
        assertTrue(mainAfter.all { it.type == "eighth" })
        assertTrue(mainAfter.all { it.timeModification == 3 to 2 })
        assertEquals(18, measure.end(), "小节长度回到 3/4 的 18 divisions")
        val bassAfter = notes.first { it.voice == 3 }
        assertEquals(18, bassAfter.duration)
        assertNull(bassAfter.timeModification)

        // 后续 pass 能在修复后的时值上标 tuplet start/stop。
        markTuplets(part)
        assertTrue(mainAfter.any { "start" in it.tuplets })
        assertTrue(mainAfter.any { "stop" in it.tuplets })
    }

    @Test
    fun consistentMeasureWithLegitimateSecondVoiceIsNotTouched() {
        // 正常的 3/4 小节：voice 2 只是 voice 1 的部分同度，但小节没有超长、也没有连音，
        // 不应把 voice 2 当幽灵声部删除，也不改任何时值。
        val measure = measureOf(
            1,
            HomrXmlTime("3", "4"),
            xmlNote(1, 0, 6, "C", "4", "upper", type = "quarter"),
            xmlNote(1, 6, 6, "D", "4", "upper", type = "quarter"),
            xmlNote(1, 12, 6, "E", "4", "upper", type = "quarter"),
            xmlNote(2, 0, 6, "C", "4", "upper2", type = "quarter"),
            xmlNote(3, 0, 18, "C", "3", "lower", type = "half"),
        )
        val part = partOf(listOf(measure))
        val before = measure.notes().map { Triple(it.voice, it.start, it.duration) }

        repairTripletMisreads(part)

        val after = measure.notes().map { Triple(it.voice, it.start, it.duration) }
        assertEquals(before, after)
        assertNull(measure.notes().first { it.voice == 1 }.timeModification)
    }

    @Test
    fun legitimateUnisonVoiceIsKeptWhenSupersetIsNotATripletVoice() {
        // GAPS g02 第 2 小节式样：voice 3 的 F3 与 voice 2 的 F3 同 start 同 pitch，
        // 是合法两声部同度；voice 2 带休止（不是三连音、也不能按三连音重排），不能删。
        val measure = measureOf(
            1,
            HomrXmlTime("4", "4"),
            xmlNote(1, 0, 6, "D", "5", "upper", type = "quarter"),
            xmlNote(1, 16, 4, "C", "5", "upper", type = "quarter"),
            xmlNote(1, 20, 4, "A", "4", "upper", type = "quarter"),
            HomrXmlNote(staff = 1, voice = 2, duration = 8, type = "half", start = 0),
            xmlNote(2, 8, 2, "D", "4", "upper2"),
            xmlNote(2, 10, 4, "A", "4", "upper2", type = "quarter"),
            xmlNote(2, 16, 2, "F", "3", "upper2"),
            xmlNote(3, 16, 8, "F", "3", "lower", type = "half"),
        )
        val part = partOf(listOf(measure))

        repairTripletMisreads(part)

        assertTrue(
            measure.notes().any { it.voice == 3 && it.pitch?.key() == "F||3" && it.start == 16 },
            "非三连音声部里的合法同度不能被当幽灵声部删掉",
        )
        assertEquals(4, measure.notes().count { it.voice == 2 })
        assertEquals(1, measure.notes().count { it.voice == 3 })
    }

    @Test
    fun overlongVoiceThatDoesNotQuantizeToTripletsIsLeftAlone() {
        // doc08-p0022 第 13 小节式样：3/8 小节 voice 1 有 4 个音，最小时值 1 division，
        // 4 × (1×2/3) 非整数 / 不等于名义长度 6，不能改。
        val measure = measureOf(
            1,
            HomrXmlTime("3", "8"),
            xmlNote(1, 0, 1, "D", "5", "upper", type = "16th"),
            xmlNote(1, 1, 1, "C", "5", "upper", type = "16th"),
            xmlNote(1, 2, 4, "B", "4", "upper", type = "quarter"),
            xmlNote(1, 6, 2, "D", "4", "upper", type = "eighth"),
            xmlNote(2, 6, 2, "A", "4", "upper2", type = "eighth"),
        )
        val part = partOf(listOf(measure))
        val before = measure.notes().map { Triple(it.voice, it.start, it.duration) }

        repairTripletMisreads(part)

        assertEquals(before, measure.notes().map { Triple(it.voice, it.start, it.duration) })
    }
    @Test
    fun disablingRepairsLeavesMisreadXmlUntouched() {
        // 构造一个会触发两类修复的极简 3/4 小节：voice 1 九个普通八分（超长）+ voice 2 幽灵四分。
        val main = (0 until 9).map { i ->
            xmlNote(1, i * 2, 2, "E", "4", "upper")
        }
        val ghost = listOf(
            xmlNote(2, 0, 6, "E", "4", "upper2", type = "quarter"),
        )
        val measure = HomrXmlMeasure(
            1,
            items = (listOf<HomrXmlItem>(HomrXmlTime("3", "4")) + main + ghost).toMutableList(),
            divisions = 6,
        )
        val part = partOf(listOf(measure))
        val before = measure.notes().map { Triple(it.voice, it.start, it.duration) }
        val report = ArrayList<HomrAutoRepairItem>()
        repairTripletMisreads(
            part,
            options = HomrAutoRepairOptions(deleteGhostVoices = false, rearrangeTriplets = false),
            report = report,
        )
        assertEquals(before, measure.notes().map { Triple(it.voice, it.start, it.duration) })
        assertTrue(report.isEmpty())
    }

}
