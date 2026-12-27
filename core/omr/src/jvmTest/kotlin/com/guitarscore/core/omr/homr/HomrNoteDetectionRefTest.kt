package com.guitarscore.core.omr.homr

import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Optional parity test against homr 1.0.0 note/bar-line stage output of one real page. */
class HomrNoteDetectionRefTest {
    private val dir: File? = (
        System.getenv("HOMR_STAFF_REF")?.let { File(it) } ?: File("/tmp/homr-staff-ref")
        ).takeIf { File(it, "noteheads_truth.txt").isFile }

    private fun loadMask(name: String, w: Int, h: Int): ByteArray =
        GZIPInputStream(File(dir, "masks/$name.bin.gz").inputStream()).use { it.readBytes() }

    private fun parseBoxes(file: File): List<DoubleArray> =
        file.readLines().drop(1).filter { it.isNotBlank() }.map { line ->
            line.trim().split(Regex("\\s+")).map { it.replace("nan", "NaN").toDouble() }.toDoubleArray()
        }

    @Test
    fun dumpOurNoteheads() {
        val d = dir ?: return
        if (System.getenv("HOMR_DUMP_NOTEHEADS") == null) return
        val (w, h) = File(d, "masks/meta.txt").readText().trim().split(Regex("\\s+")).map { it.toInt() }
        val noteheads = createBoundingEllipses(loadMask("notehead", w, h), w, h, minSize = Pair(4, 4))
        File("/tmp/homr-staff-ref/noteheads_ours.txt").printWriter().use { out ->
            out.println("%d 0".format(noteheads.size))
            for (n in noteheads) out.println("${n.cx} ${n.cy} ${n.width} ${n.height} ${n.angle}")
        }
    }

    @Test
    fun noteheadsMatchReference() {
        val d = dir ?: return
        val (w, h) = File(d, "masks/meta.txt").readText().trim().split(Regex("\\s+")).map { it.toInt() }
        val noteheadMask = loadMask("notehead", w, h)
        val stemsMask = loadMask("stems_rest", w, h)
        val noteheads = createBoundingEllipses(noteheadMask, w, h, minSize = Pair(4, 4))
        println("noteheads ours=${noteheads.size}")
        val lines = File(d, "noteheads_truth.txt").readLines()
        val nTruth = lines[0].split(" ")[0].toInt()
        assertEquals(nTruth, noteheads.size, "notehead count")
        val truth = lines.drop(1).filter { it.isNotBlank() }.map { it.trim().split(Regex("\\s+")).map { v -> v.replace("nan", "NaN").toDouble() }.toDoubleArray() }
        val used = BooleanArray(noteheads.size)
        var maxCenter = 0.0
        var maxSize = 0.0
        for (t in truth) {
            var best = -1
            var bestD = Double.MAX_VALUE
            for (i in noteheads.indices) {
                if (used[i]) continue
                val n = noteheads[i]
                val dist = abs(n.cx - t[0]) + abs(n.cy - t[1])
                if (dist < bestD) { bestD = dist; best = i }
            }
            assertTrue(best >= 0 && bestD < 1.0, "notehead at (${t[0]},${t[1]}) unmatched: bestD=$bestD")
            used[best] = true
            val n = noteheads[best]
            maxCenter = maxOf(maxCenter, bestD)
            maxSize = maxOf(maxSize, abs(n.width - t[2]), abs(n.height - t[3]))
        }
        println("noteheads maxCenterDiff=$maxCenter maxSizeDiff=$maxSize")
        // Stems (merged rotated boxes from stems_rest).
        val stems = HomrContours.createRotatedBoundingBoxes(stemsMask, w, h)
        val stemsTruth = parseBoxes(File(d, "stems_truth.txt"))
        println("stems ours=${stems.size} truth=${stemsTruth.size}")
        assertEquals(stemsTruth.size, stems.size, "stem count")
        // Combined noteheads+stems.
        val combined = HomrNoteDetection.combineNoteheadsWithStems(noteheads, stems)
        val stemmed = combined.count { it.stem != null }
        val stemmedTruth = truth.count { it[10] > 0.5 }
        println("stemmed ours=$stemmed truth=$stemmedTruth")
        assertTrue(abs(stemmedTruth - stemmed) <= 3, "noteheads with stems $stemmed vs $stemmedTruth")
    }

    @Test
    fun barLinesMatchReference() {
        val d = dir ?: return
        val (w, h) = File(d, "masks/meta.txt").readText().trim().split(Regex("\\s+")).map { it.toInt() }
        val noteheadMask = loadMask("notehead", w, h)
        val stemsMask = loadMask("stems_rest", w, h)
        val noteheads = createBoundingEllipses(noteheadMask, w, h, minSize = Pair(4, 4))
        val stems = HomrContours.createRotatedBoundingBoxes(stemsMask, w, h)
        val combined = HomrNoteDetection.combineNoteheadsWithStems(noteheads, stems)
        val allNoteheads = combined.map { it.notehead }
        val allStems = combined.mapNotNull { it.stem }
        val avgHeight = median(combined.map { it.notehead.height })
        val barLineImg = HomrBarLineDetection.prepareBarLineImage(stemsMask, w, h)
        val barLines = HomrContours.createRotatedBoundingBoxes(barLineImg, w, h, skipMerging = true, minSize = Pair(1, 5))
        val candidates = barLines.filter { !it.isOverlappingWithAnyEllipse(allNoteheads) && !it.isOverlappingWithAny(allStems) }
        val detected = HomrBarLineDetection.detectBarLines(candidates, avgHeight)
        val truth = parseBoxes(File(d, "bar_line_boxes_truth.txt"))
        println("barLines ours=${barLines.size} candidates=${candidates.size} detected=${detected.size} truth=${truth.size} avgHeight=$avgHeight")
        if (System.getenv("HOMR_DUMP_NOTEHEADS") != null) {
            File(d, "bar_line_boxes_ours.txt").printWriter().use { out ->
                out.println(detected.size)
                for (b in detected) out.println("${b.cx} ${b.cy} ${b.width} ${b.height} ${b.angle}")
            }
        }
        // One bar line can cross the 3*unit height threshold differently because the
        // notehead median differs when minAreaRect flips a 45-degree tie; the staff
        // stage tolerates this, so require the sets to agree within one line.
        assertTrue(abs(truth.size - detected.size) <= 1, "bar line count ${detected.size} vs ${truth.size}")
        val used = BooleanArray(detected.size)
        var matched = 0
        for (t in truth) {
            var best = -1
            var bestD = Double.MAX_VALUE
            for (i in detected.indices) {
                if (used[i]) continue
                val b = detected[i]
                val d = abs(b.cx - t[0]) + abs(b.cy - t[1])
                if (d < bestD) { bestD = d; best = i }
            }
            if (best >= 0 && bestD < 2.0) { used[best] = true; matched++ }
        }
        println("barLines matched=$matched/${truth.size}")
        assertTrue(matched >= truth.size - 1, "bar line matches $matched/${truth.size}")
    }

    @Test
    fun ownBarLinesStillYieldTheSameStaffs() {
        val d = dir ?: return
        val (w, h) = File(d, "masks/meta.txt").readText().trim().split(Regex("\\s+")).map { it.toInt() }
        val noteheadMask = loadMask("notehead", w, h)
        val stemsMask = loadMask("stems_rest", w, h)
        val staffMask = loadMask("staff_stronger", w, h)
        val symbolsMask = loadMask("symbols", w, h)
        val clefsMask = loadMask("clefs_keys", w, h)
        val noteheads = createBoundingEllipses(noteheadMask, w, h, minSize = Pair(4, 4))
        val stems = HomrContours.createRotatedBoundingBoxes(stemsMask, w, h)
        val combined = HomrNoteDetection.combineNoteheadsWithStems(noteheads, stems)
        val allNoteheads = combined.map { it.notehead }
        val allStems = combined.mapNotNull { it.stem }
        val avgHeight = median(combined.map { it.notehead.height })
        val barLineImg = HomrBarLineDetection.prepareBarLineImage(stemsMask, w, h)
        val barLineCandidates = HomrBarLineDetection.detectBarLines(
            HomrContours.createRotatedBoundingBoxes(barLineImg, w, h, skipMerging = true, minSize = Pair(1, 5))
                .filter { !it.isOverlappingWithAnyEllipse(allNoteheads) && !it.isOverlappingWithAny(allStems) },
            avgHeight,
        )
        val fragments = HomrStaffDetection.breakWideFragments(
            HomrContours.createRotatedBoundingBoxes(staffMask, w, h, skipMerging = true, minSize = Pair(5, 1), maxSize = Pair(10000, 100)),
        )
        val clefs = HomrContours.createRotatedBoundingBoxes(clefsMask, w, h, minSize = Pair(20, 40), maxSize = Pair(1000, 1000))
        val staffs = HomrStaffDetection.detectStaff(staffMask, w, h, fragments, clefs, barLineCandidates, symbolsMask)
        val truthLines = File(d, "staffs_truth.txt").readLines()
        val n = truthLines[0].trim().toInt()
        println("own bar lines: ${barLineCandidates.size}, staffs=${staffs.size}, truth=$n")
        assertEquals(n, staffs.size, "staff count with our own barlines")
    }

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        if (s.isEmpty()) return 1.0
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2
    }
}
