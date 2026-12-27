/*
 * Kotlin port of homr 1.0.0 staff_dewarping.py (DelaunayTriangulation,
 * PiecewiseAffineTransform, calculate_span_and_optimal_points,
 * calculate_dewarp_transformation, dewarp_staff_image).
 *
 * OpenCV Subdiv2D Delaunay is replaced by a Bowyer-Watson triangulation of the
 * same point set (float32 coordinates); cocircular ties can pick the other
 * diagonal, which changes interpolation only marginally. Warping is done by
 * inverse-mapping each destination triangle's bounding box with bilinear
 * sampling instead of per-triangle cv2.warpAffine.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** One affine transform (maps x,y -> a*x + b*y + c, d*x + e*y + f). */
data class HomrAffine(
    val a: Double, val b: Double, val c: Double,
    val d: Double, val e: Double, val f: Double,
) {
    fun apply(x: Double, y: Double): HomrPoint = HomrPoint(a * x + b * y + c, d * x + e * y + f)
}

private fun affineFromTriangles(src: List<HomrPoint>, dst: List<HomrPoint>): HomrAffine? {
    val x0 = src[0].x; val y0 = src[0].y
    val x1 = src[1].x; val y1 = src[1].y
    val x2 = src[2].x; val y2 = src[2].y
    val det = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
    if (abs(det) < 1e-12) return null
    val dx0 = dst[0].x; val dy0 = dst[0].y
    val dx1 = dst[1].x; val dy1 = dst[1].y
    val dx2 = dst[2].x; val dy2 = dst[2].y
    // Solve [x1-x0 x2-x0; y1-y0 y2-y0] * [a d; b e] = [dx1-dx0 dx2-dx0; dy1-dy0 dy2-dy0]
    val inv = 1.0 / det
    val a = ((dx1 - dx0) * (y2 - y0) - (dx2 - dx0) * (y1 - y0)) * inv
    val b = ((x1 - x0) * (dx2 - dx0) - (x2 - x0) * (dx1 - dx0)) * inv
    val c = dx0 - a * x0 - b * y0
    val d = ((dy1 - dy0) * (y2 - y0) - (dy2 - dy0) * (y1 - y0)) * inv
    val e = ((x1 - x0) * (dy2 - dy0) - (x2 - x0) * (dy1 - dy0)) * inv
    val f = dy0 - d * x0 - e * y0
    return HomrAffine(a, b, c, d, e, f)
}

private fun invertAffine(m: HomrAffine): HomrAffine? {
    val det = m.a * m.e - m.b * m.d
    if (abs(det) < 1e-12) return null
    val invDet = 1.0 / det
    val a = m.e * invDet
    val b = -m.b * invDet
    val d = -m.d * invDet
    val e = m.a * invDet
    val c = -(a * m.c + b * m.f)
    val f = -(d * m.c + e * m.f)
    return HomrAffine(a, b, c, d, e, f)
}

private fun isDegenerateTriangle(t: List<HomrPoint>): Boolean {
    val v1x = t[1].x - t[0].x
    val v1y = t[1].y - t[0].y
    val v2x = t[2].x - t[0].x
    val v2y = t[2].y - t[0].y
    val area = abs(v1x * v2y - v1y * v2x) / 2.0
    return area < 1e-6
}

/** Bowyer-Watson Delaunay triangulation; returns index triangles into [points]. */
private fun delaunayTriangles(points: List<HomrPoint>): List<IntArray> {
    val n = points.size
    if (n < 3) return emptyList()
    var minX = points[0].x; var maxX = points[0].x
    var minY = points[0].y; var maxY = points[0].y
    for (p in points) {
        if (p.x < minX) minX = p.x
        if (p.x > maxX) maxX = p.x
        if (p.y < minY) minY = p.y
        if (p.y > maxY) maxY = p.y
    }
    val dx = maxX - minX
    val dy = maxY - minY
    val deltaMax = max(dx, dy)
    val midX = (minX + maxX) / 2
    val midY = (minY + maxY) / 2
    val all = ArrayList<HomrPoint>(points)
    val p1 = HomrPoint(midX - 20 * deltaMax, midY - deltaMax)
    val p2 = HomrPoint(midX, midY + 20 * deltaMax)
    val p3 = HomrPoint(midX + 20 * deltaMax, midY - deltaMax)
    all.add(p1); all.add(p2); all.add(p3)
    val triangles = ArrayList<IntArray>()
    triangles.add(intArrayOf(n, n + 1, n + 2))

    fun circumcircle(tri: IntArray, p: HomrPoint): Boolean {
        val a = all[tri[0]]; val b = all[tri[1]]; val c = all[tri[2]]
        val ax = a.x - p.x; val ay = a.y - p.y
        val bx = b.x - p.x; val by = b.y - p.y
        val cx = c.x - p.x; val cy = c.y - p.y
        val d = 2 * (ax * (by - cy) + bx * (cy - ay) + cx * (ay - by))
        if (abs(d) < 1e-12) return false
        val a2 = ax * ax + ay * ay
        val b2 = bx * bx + by * by
        val c2 = cx * cx + cy * cy
        val ux = (a2 * (by - cy) + b2 * (cy - ay) + c2 * (ay - by)) / d
        val uy = (a2 * (cx - bx) + b2 * (ax - cx) + c2 * (bx - ax)) / d
        // Center relative to p is (ux, uy); p is inside if |center - p| <= radius.
        val centerDist2 = ux * ux + uy * uy
        val r2 = (ax - ux) * (ax - ux) + (ay - uy) * (ay - uy)
        return centerDist2 <= r2 + 1e-9
    }

    for (pi in 0 until n) {
        val p = points[pi]
        val bad = ArrayList<IntArray>()
        val keep = ArrayList<IntArray>()
        for (tri in triangles) {
            if (circumcircle(tri, p)) bad.add(tri) else keep.add(tri)
        }
        // boundary of the polygonal hole: edges not shared by two bad triangles
        val edgeCount = HashMap<Long, Int>()
        for (tri in bad) {
            for (e in 0 until 3) {
                val u = tri[e]
                val v = tri[(e + 1) % 3]
                val key = (min(u, v).toLong() shl 32) or max(u, v).toLong()
                edgeCount[key] = (edgeCount[key] ?: 0) + 1
            }
        }
        triangles.clear()
        triangles.addAll(keep)
        for (key in edgeCount.keys) {
            if (edgeCount[key] != 1) continue
            val u = (key ushr 32).toInt()
            val v = (key and 0xFFFFFFFFL).toInt()
            // orient new triangle
            val a = all[u]; val b = all[v]
            val cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
            if (cross > 0) triangles.add(intArrayOf(u, v, pi)) else triangles.add(intArrayOf(v, u, pi))
        }
    }
    return triangles.filter { tri -> tri.all { it < n } }
}

/** homr PiecewiseAffineTransform (mapping source triangles to destination triangles). */
class HomrPiecewiseAffine {
    var srcPoints: List<HomrPoint> = emptyList()
        private set
    var dstPoints: List<HomrPoint> = emptyList()
        private set
    var triangles: List<IntArray> = emptyList()
        private set
    private var affine: List<HomrAffine?> = emptyList()

    fun estimate(srcIn: List<HomrPoint>, dstIn: List<HomrPoint>) {
        srcPoints = srcIn.map { HomrPoint(it.x.toFloat().toDouble(), it.y.toFloat().toDouble()) }
        dstPoints = dstIn.map { HomrPoint(it.x.toFloat().toDouble(), it.y.toFloat().toDouble()) }
        triangles = delaunayTriangles(srcPoints)
        affine = triangles.map { tri ->
            val src = tri.map { srcPoints[it] }
            val dst = tri.map { dstPoints[it] }
            if (isDegenerateTriangle(src) || isDegenerateTriangle(dst)) null
            else affineFromTriangles(src, dst)
        }
    }

    fun transformPoint(point: HomrPoint): HomrPoint {
        if (triangles.isEmpty()) return point
        for (k in triangles.indices) {
            val tri = triangles[k]
            val m = affine[k] ?: continue
            if (pointInTriangle(point, dstPoints[tri[0]], dstPoints[tri[1]], dstPoints[tri[2]])) {
                return m.apply(point.x, point.y)
            }
        }
        return point
    }

    fun inverseTransformPoint(point: HomrPoint): HomrPoint {
        if (triangles.isEmpty()) return point
        for (k in triangles.indices) {
            val tri = triangles[k]
            val m = affine[k] ?: continue
            if (!pointInTriangle(point, dstPoints[tri[0]], dstPoints[tri[1]], dstPoints[tri[2]])) continue
            val inv = invertAffine(m) ?: return point
            return inv.apply(point.x, point.y)
        }
        return point
    }

    /**
     * Piecewise affine warp of an 8-bit image with fillColor and bilinear
     * sampling (homr warp_image, order=1). Returns a new ByteArray.
     */
    fun warpImage(image: ByteArray, width: Int, height: Int, fillColor: Int = 1): ByteArray {
        val out = ByteArray(width * height) { fillColor.toByte() }
        if (triangles.isEmpty()) return image.copyOf()
        for (k in triangles.indices) {
            val tri = triangles[k]
            val m = affine[k] ?: continue
            val srcTri = tri.map { srcPoints[it] }
            val dstTri = tri.map { dstPoints[it] }
            if (isDegenerateTriangle(srcTri) || isDegenerateTriangle(dstTri)) continue
            val inv = invertAffine(m) ?: continue
            val minX = max(0, floor(dstTri.minOf { it.x }).toInt())
            val maxX = min(width - 1, kotlin.math.ceil(dstTri.maxOf { it.x }).toInt())
            val minY = max(0, floor(dstTri.minOf { it.y }).toInt())
            val maxY = min(height - 1, kotlin.math.ceil(dstTri.maxOf { it.y }).toInt())
            if (minX > maxX || minY > maxY) continue
            for (y in minY..maxY) {
                for (x in minX..maxX) {
                    val px = x.toDouble()
                    val py = y.toDouble()
                    if (!pointInTriangle(HomrPoint(px, py), dstTri[0], dstTri[1], dstTri[2], 1e-9)) continue
                    val src = inv.apply(px, py)
                    out[y * width + x] = sampleBilinear(image, width, height, src.x, src.y, fillColor)
                }
            }
        }
        return out
    }

    private fun sampleBilinear(image: ByteArray, width: Int, height: Int, sxIn: Double, syIn: Double, fill: Int): Byte {
        val x0 = floor(sxIn).toInt()
        val y0 = floor(syIn).toInt()
        val fx = sxIn - x0
        val fy = syIn - y0
        fun at(x: Int, y: Int): Double =
            if (x < 0 || x >= width || y < 0 || y >= height) fill.toDouble()
            else (image[y * width + x].toInt() and 0xFF).toDouble()
        val v00 = at(x0, y0)
        val v10 = at(x0 + 1, y0)
        val v01 = at(x0, y0 + 1)
        val v11 = at(x0 + 1, y0 + 1)
        val top = v00 + (v10 - v00) * fx
        val bottom = v01 + (v11 - v01) * fx
        val v = top + (bottom - top) * fy
        // OpenCV rounds to nearest (cvRound, half to even).
        return roundPython(v).toInt().coerceIn(0, 255).toByte()
    }
}

private fun pointInTriangle(p: HomrPoint, a: HomrPoint, b: HomrPoint, c: HomrPoint, eps: Double = 1e-9): Boolean {
    val denom = (b.y - c.y) * (a.x - c.x) + (c.x - b.x) * (a.y - c.y)
    if (abs(denom) < 1e-12) return false
    val wa = ((b.y - c.y) * (p.x - c.x) + (c.x - b.x) * (p.y - c.y)) / denom
    val wb = ((c.y - a.y) * (p.x - c.x) + (a.x - c.x) * (p.y - c.y)) / denom
    val wc = 1 - wa - wb
    return wa >= -eps && wb >= -eps && wc >= -eps
}

/** homr calculate_span_and_optimal_points. */
fun calculateSpanAndOptimalPoints(staff: HomrStaff, imageWidth: Int, imageHeight: Int): Pair<List<List<HomrPoint>>, List<List<HomrPoint>>> {
    val spanPoints = ArrayList<List<HomrPoint>>()
    val optimalPoints = ArrayList<List<HomrPoint>>()
    val numberIntervals = 6
    if (imageHeight / numberIntervals == 0) return spanPoints to optimalPoints
    var firstYOffset: Double? = null
    var y = 2
    val step = imageHeight / numberIntervals
    while (y < imageHeight - 2) {
        val linePoints = ArrayList<HomrPoint>()
        var x = 2
        while (x < imageWidth) {
            val yValues = staff.getAt(x.toDouble())
            if (yValues != null) {
                val yOffset = yValues.y[2]
                val yDelta = if (firstYOffset == null || firstYOffset == 0.0) {
                    firstYOffset = yOffset
                    0
                } else {
                    (yOffset - firstYOffset!!).toInt()
                }
                val point = HomrPoint(x.toDouble(), (y + yDelta).toDouble())
                val onImage = point.x >= 10 && point.x <= imageWidth - 10 && point.y >= 10 && point.y <= imageHeight - 10
                if (onImage) linePoints.add(point)
            }
            x += 80
        }
        if (linePoints.size > 2) {
            val avgY = linePoints.sumOf { it.y } / linePoints.size
            spanPoints.add(linePoints)
            optimalPoints.add(linePoints.map { HomrPoint(it.x, avgY.toInt().toDouble()) })
        }
        y += step
    }
    return spanPoints to optimalPoints
}

/** homr calculate_dewarp_transformation (image edges + line start/end points, then estimate). */
fun calculateDewarpTransformation(
    imageWidth: Int,
    imageHeight: Int,
    sourceIn: List<List<HomrPoint>>,
    destinationIn: List<List<HomrPoint>>,
): HomrPiecewiseAffine {
    val source = sourceIn.mapTo(ArrayList()) { it.toMutableList() }
    val destination = destinationIn.mapTo(ArrayList()) { it.toMutableList() }
    for (line in source) {
        line.add(0, HomrPoint(0.0, line[0].y))
        line.add(HomrPoint(imageWidth.toDouble(), line[line.size - 1].y))
    }
    for (line in destination) {
        line.add(0, HomrPoint(0.0, line[0].y))
        line.add(HomrPoint(imageWidth.toDouble(), line[line.size - 1].y))
    }
    source.add(0, mutableListOf(HomrPoint(0.0, 0.0), HomrPoint(imageWidth.toDouble(), 0.0)))
    source.add(mutableListOf(HomrPoint(0.0, imageHeight.toDouble()), HomrPoint(imageWidth.toDouble(), imageHeight.toDouble())))
    destination.add(0, mutableListOf(HomrPoint(0.0, 0.0), HomrPoint(imageWidth.toDouble(), 0.0)))
    destination.add(mutableListOf(HomrPoint(0.0, imageHeight.toDouble()), HomrPoint(imageWidth.toDouble(), imageHeight.toDouble())))
    val tform = HomrPiecewiseAffine()
    tform.estimate(source.flatten(), destination.flatten())
    return tform
}

/** homr StaffDewarping wrapper. */
class HomrStaffDewarping(val tform: HomrPiecewiseAffine?) {
    fun dewarp(image: ByteArray, width: Int, height: Int, fillColor: Int = 1): ByteArray =
        tform?.warpImage(image, width, height, fillColor) ?: image

    fun dewarpPoint(point: HomrPoint): HomrPoint = tform?.transformPoint(point) ?: point
    fun undewarpPoint(point: HomrPoint): HomrPoint = tform?.inverseTransformPoint(point) ?: point
}

/** homr dewarp_staff_image. */
fun dewarpStaffImage(image: ByteArray, width: Int, height: Int, staff: HomrStaff): HomrStaffDewarping {
    return try {
        val (span, optimal) = calculateSpanAndOptimalPoints(staff, width, height)
        HomrStaffDewarping(calculateDewarpTransformation(width, height, span, optimal))
    } catch (e: Exception) {
        // homr logs the failure and continues without dewarping.
        HomrStaffDewarping(null)
    }
}
