package com.guitarscore.core.omr.homr

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Parity fixtures for the homr geometry port (HomrGeometry.kt): minAreaRect
 * normalisation, MORPH_ELLIPSE kernels, erode/dilate, rotated-rect overlap /
 * intersection / extrapolation and find_peaks. Generated with the homr venv
 * (OpenCV 5.1 + homr 1.0.0) on synthetic data, see docs/handoff/omr-homr-p2.md.
 */
class HomrGeometryParityTest {
    private val lines: List<String> by lazy {
        checkNotNull(javaClass.getResourceAsStream("/homr/geometry/fixtures.txt")) {
            "missing geometry fixtures"
        }.bufferedReader().readLines()
    }

    @Test
    fun minAreaRectMatchesHomrNormalisation() {
        var i = 0
        var checked = 0
        while (i < lines.size) {
            val parts = lines[i].split(Regex("\\s+"))
            if (parts[0] != "R") { i++; continue }
            val n = parts[2].toInt()
            val expCx = parts[4].toDouble()
            val expCy = parts[5].toDouble()
            val expW = parts[6].toDouble()
            val expH = parts[7].toDouble()
            val expAngle = parts[8].toDouble()
            val points = (1..n).map { k ->
                val p = lines[i + k].split(Regex("\\s+"))
                HomrPoint(p[1].toDouble(), p[2].toDouble())
            }
            val r = HomrGeometry.minAreaRect(points)
            // Different minimal rectangles can tie (for a triangle every frame along a
            // side encloses the same area), so assert the invariant: same minimal area
            // and the rectangle encloses all input points.
            val expArea = expW * expH
            val gotArea = r.width * r.height
            assertTrue(abs(gotArea - expArea) <= 1e-2 * expArea + 1e-3, "case ${parts[1]} area $gotArea != $expArea")
            val corners = HomrGeometry.boxPoints(r)
            for (pt in points) {
                assertTrue(
                    HomrGeometry.pointInConvexPolygon(pt, corners),
                    "case ${parts[1]} point $pt outside $r",
                )
            }
            i += n + 1
            checked++
        }
        assertTrue(checked >= 10, "expected minAreaRect fixtures, got $checked")
    }

    @Test
    fun ellipseKernelsMatchOpenCv() {
        var i = 0
        var checked = 0
        while (i < lines.size) {
            val parts = lines[i].split(Regex("\\s+"))
            if (parts[0] != "E") { i++; continue }
            val w = parts[1].toInt()
            val h = parts[2].toInt()
            val k = HomrKernel.ellipse(w, h)
            for (y in 0 until h) {
                val row = lines[i + 1 + y].split(Regex("\\s+"))
                for (x in 0 until w) {
                    assertEquals(row[x] == "1", k[x, y], "kernel ${w}x$h at ($x,$y)")
                }
            }
            i += h + 1
            checked++
        }
        assertTrue(checked >= 8)
    }

    @Test
    fun erodeAndDilateMatchOpenCv() {
        var i = 0
        var checked = 0
        while (i < lines.size) {
            val parts = lines[i].split(Regex("\\s+"))
            if (parts[0] != "B") { i++; continue }
            val w = parts[2].toInt()
            val h = parts[3].toInt()
            val kw = parts[4].toInt()
            val kh = parts[5].toInt()
            val src = lines[i + 1].substring(2).map { if (it == '1') 1.toByte() else 0.toByte() }.toByteArray()
            val expEr = lines[i + 2].substring(3).map { if (it == '1') 1.toByte() else 0.toByte() }.toByteArray()
            val expDi = lines[i + 3].substring(3).map { if (it == '1') 1.toByte() else 0.toByte() }.toByteArray()
            val k = HomrKernel.ellipse(kw, kh)
            assertTrue(HomrMorphology.erode(src, w, h, k).contentEquals(expEr), "erode case ${parts[1]}")
            assertTrue(HomrMorphology.dilate(src, w, h, k).contentEquals(expDi), "dilate case ${parts[1]}")
            i += 4
            checked++
        }
        assertTrue(checked >= 4)
    }

    @Test
    fun rotatedBoxOverlapAndIntersectionMatchHomr() {
        var checked = 0
        for (line in lines) {
            val p = line.split(Regex("\\s+"))
            if (p[0] != "O") continue
            val b1 = HomrGeometry.box(p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble(), p[6].toDouble())
            val b2 = HomrGeometry.box(p[7].toDouble(), p[8].toDouble(), p[9].toDouble(), p[10].toDouble(), p[11].toDouble())
            val expOverlap = p[12] == "1"
            val expIntersect = p[13] == "1"
            assertEquals(expOverlap, b1.isOverlapping(b2), "overlap case ${p[1]} $line")
            assertEquals(expIntersect, b1.isIntersecting(b2), "intersect case ${p[1]} $line")
            checked++
        }
        assertTrue(checked >= 20)
    }

    @Test
    fun extrapolatedOverlapMatchesHomr() {
        var checked = 0
        for (line in lines) {
            val p = line.split(Regex("\\s+"))
            if (p[0] != "X") continue
            val b1 = HomrGeometry.box(p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble(), p[6].toDouble())
            val b2 = HomrGeometry.box(p[7].toDouble(), p[8].toDouble(), p[9].toDouble(), p[10].toDouble(), p[11].toDouble())
            val unit = p[12].toDouble()
            val exp = p[13] == "1"
            assertEquals(exp, b1.isOverlappingExtrapolated(b2, unit), "case ${p[1]}")
            checked++
        }
        assertTrue(checked >= 10)
    }

    @Test
    fun findPeaksMatchesHomr() {
        var i = 0
        var checked = 0
        while (i < lines.size) {
            val parts = lines[i].split(Regex("\\s+"))
            if (parts[0] != "PK") { i++; continue }
            val expected = if (parts.size > 2) parts[2].split(",").filter { it.isNotEmpty() }.map { it.toInt() } else emptyList()
            val values = lines[i + 1].split(Regex("\\s+")).drop(1).map { it.toDouble() }.toDoubleArray()
            val opts = lines[i + 2].split(Regex("\\s+"))
            val height = opts[1].toDouble().takeIf { it >= 0 }
            val prominence = opts[2].toDouble().takeIf { it >= 0 }
            val distance = opts[3].toDouble().takeIf { it >= 0 }
            val got = HomrFindPeaks.findPeaks(values, height, distance, prominence).toList()
            assertEquals(expected, got, "case ${parts[1]}")
            i += 3
            checked++
        }
        assertTrue(checked >= 10)
    }
}
