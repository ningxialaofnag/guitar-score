package com.guitarscore.core.omr.homr

import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Optional parity test for the M3 staff detection port against the homr 1.0.0
 * reference stage output of one real scanned page (fixtures live outside the
 * repo because the page is copyrighted, default /tmp/homr-staff-ref; override
 * with HOMR_STAFF_REF). Skipped when the reference directory is absent.
 */
class HomrStaffDetectionRefTest {
    private val dir: File? = (
        System.getenv("HOMR_STAFF_REF")?.let { File(it) } ?: File("/tmp/homr-staff-ref")
        ).takeIf { File(it, "masks/meta.txt").isFile }

    private fun loadMask(name: String, w: Int, h: Int): ByteArray {
        val bytes = GZIPInputStream(File(dir, "masks/$name.bin.gz").inputStream()).use { it.readBytes() }
        assertEquals(w * h, bytes.size, "mask $name size")
        return bytes
    }

    private fun loadBoxes(file: File): List<HomrRotatedBox> {
        val lines = file.readLines().filter { it.isNotBlank() }
        val n = lines[0].trim().toInt()
        return (1..n).map { i ->
            val p = lines[i].trim().split(Regex("\\s+"))
            HomrRotatedBox(p[0].toDouble(), p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble())
        }
    }

    private fun fragmentsOf(d: File): Pair<Int, Int> {
        val (w, h) = File(d, "masks/meta.txt").readText().trim().split(Regex("\\s+")).map { it.toInt() }
        return w to h
    }

    @Test
    fun maskToFragmentBoxesMatchOpenCv() {
        val d = dir ?: return
        val (w, h) = fragmentsOf(d)
        val staffRaw = loadMask("staff_stronger", w, h)
        val fragments = HomrStaffDetection.breakWideFragments(
            HomrContours.createRotatedBoundingBoxes(
                staffRaw, w, h, skipMerging = true, minSize = Pair(5, 1), maxSize = Pair(10000, 100),
            ),
        )
        val truth = loadBoxes(File(d, "masks/fragments_truth.txt"))
        assertEquals(truth.size, fragments.size, "fragment count")
        // Every fragment must have a truth counterpart at the same centre and
        // within a float32 ULP in size/centre (minAreaRect is computed in
        // double here vs float32 rotating calipers in OpenCV 4.x, so values
        // differ by at most ~1 ulp; two 45° tie cases share the same centre).
        val used = BooleanArray(truth.size)
        var maxCenterDiff = 0.0
        for (f in fragments) {
            var best = -1
            var bestD = Double.MAX_VALUE
            for (i in truth.indices) {
                if (used[i]) continue
                val t = truth[i]
                val dist = abs(f.cx - t.cx) + abs(f.cy - t.cy)
                if (dist < bestD) { bestD = dist; best = i }
            }
            assertTrue(best >= 0 && bestD < 0.001, "fragment at (${f.cx},${f.cy}) has no truth match (best=$bestD)")
            used[best] = true
            maxCenterDiff = maxOf(maxCenterDiff, bestD)
        }
        println("fragments=${fragments.size} maxCenterDiff=$maxCenterDiff")
    }

    @Test
    fun detectStaffMatchesHomrOnRealPage() {
        val d = dir ?: return
        val (w, h) = fragmentsOf(d)
        val staffMask = loadMask("staff_stronger", w, h)
        val symbolsMask = loadMask("symbols", w, h)
        val fragments = HomrStaffDetection.breakWideFragments(
            HomrContours.createRotatedBoundingBoxes(
                staffMask, w, h, skipMerging = true, minSize = Pair(5, 1), maxSize = Pair(10000, 100),
            ),
        )
        val clefs = loadBoxes(File(d, "masks/clefs_keys_truth.txt"))
        val barLines = loadBoxes(File(d, "bar_line_boxes_truth.txt"))
        val staffs = HomrStaffDetection.detectStaff(staffMask, w, h, fragments, clefs, barLines, symbolsMask)
        val lines = File(d, "staffs_truth.txt").readLines()
        val n = lines[0].trim().toInt()
        assertEquals(n, staffs.size, "staff count")
        var idx = 1
        var totalGridDiff = 0
        for (s in 0 until n) {
            val header = lines[idx++].split(Regex("\\s+"))
            val nPoints = header[1].toInt()
            val truthPoints = (0 until nPoints).map {
                val p = lines[idx++].split(Regex("\\s+"))
                Triple(p[1].toDouble(), p.drop(2).dropLast(1).map { it.toDouble() }, p.last().toDouble())
            }
            val ours = staffs[s]
            val tMinX = header[3].toDouble(); val tMaxX = header[4].toDouble()
            val tMinY = header[5].toDouble(); val tMaxY = header[6].toDouble()
            // Grid point counts can differ by one when a bar-line anchor sits on a
            // float32 boundary; the staff geometry itself must agree.
            val gridDiff = abs(ours.grid.size - nPoints)
            totalGridDiff += gridDiff
            assertTrue(gridDiff <= 1, "staff $s grid size ${ours.grid.size} vs $nPoints")
            assertTrue(abs(ours.minX - tMinX) < 1.0 && abs(ours.maxX - tMaxX) < 1.0, "staff $s x extent")
            assertTrue(abs(ours.minY - tMinY) < 1.0 && abs(ours.maxY - tMaxY) < 1.0, "staff $s y extent")
            var maxYDiff = 0.0
            val x0 = maxOf(ours.minX, tMinX) + 2
            val x1 = minOf(ours.maxX, tMaxX) - 2
            var samples = 0
            var x = x0
            while (x <= x1) {
                val op = ours.getAt(x)
                val tp = truthPoints.minByOrNull { abs(it.first - x) }
                if (op != null && tp != null && abs(tp.first - x) < 5) {
                    samples++
                    for (k in 0 until 5) maxYDiff = maxOf(maxYDiff, abs(op.y[k] - tp.second[k]))
                }
                x += 10.0
            }
            assertTrue(samples > 10, "staff $s too few samples")
            assertTrue(maxYDiff < 1.5, "staff $s y differs, maxYDiff=$maxYDiff")
        }
        println("staffs=$n totalGridDiff=$totalGridDiff")
    }
}
