/*
 * Kotlin port of the geometric primitives of homr 1.0.0
 * (bounding_boxes.py, imutils and the OpenCV calls it relies on):
 * minAreaRect, boxPoints, rotated rectangle overlap/intersection,
 * MORPH_ELLIPSE kernels and binary erode/dilate.
 *
 * The angle normalisation reproduces homr's AngledBoundingBox:
 * a cv2 RotatedRect ((cx, cy), (w, h), angle) is folded into the equivalent
 * rectangle with angle in (-45, 45] by swapping the axes when needed.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A 2D point with double precision (the Python reference uses float64). */
data class HomrPoint(val x: Double, val y: Double)

/**
 * Kotlin equivalent of homr's RotatedBoundingBox (an AngledBoundingBox with a
 * cv2.boxPoints polygon). [points] are the contour points used for minAreaRect
 * and for splitting wide fragments.
 */
class HomrRotatedBox(
    val cx: Double,
    val cy: Double,
    val width: Double,
    val height: Double,
    /** Normalised angle in degrees, (-45, 45]. */
    val angle: Double,
    val points: List<HomrPoint> = emptyList(),
    val debugId: Int = 0,
) {
    val size: HomrPoint get() = HomrPoint(width, height)
    val center: HomrPoint get() = HomrPoint(cx, cy)
    val topLeft: HomrPoint get() = HomrPoint(cx - width / 2, cy - height / 2)
    val bottomLeft: HomrPoint get() = HomrPoint(cx - width / 2, cy + height / 2)
    val topRight: HomrPoint get() = HomrPoint(cx + width / 2, cy - height / 2)
    val bottomRight: HomrPoint get() = HomrPoint(cx + width / 2, cy + height / 2)

    /** cv2.boxPoints(box).astype(int64): truncation toward zero. */
    val polygon: List<HomrPoint> = run {
        val rect = HomrGeometry.rotatedRect(cx, cy, width, height, angle)
        HomrGeometry.boxPoints(rect).map { HomrPoint(it.x.toLong().toDouble(), it.y.toLong().toDouble()) }
    }

    /** The box used in key comparisons (homr hashes/compares the (center,size,angle) tuple). */
    val key: String get() = "$cx,$cy,$width,$height,$angle"

    fun getCenterExtrapolated(x: Double): Double =
        (x - cx) * kotlin.math.tan(angle / 180.0 * Math.PI) + cy

    fun isOverlapping(other: HomrRotatedBox): Boolean {
        if (!canShapesPossiblyTouch(other)) return false
        return HomrGeometry.doPolygonsOverlap(polygon, other.polygon)
    }

    fun isOverlappingWithAny(others: List<HomrRotatedBox>): Boolean = others.any { isOverlapping(it) }

    fun isIntersecting(other: HomrRotatedBox): Boolean {
        if (!canShapesPossiblyTouch(other)) return false
        // cv2.rotatedRectangleIntersection on the float32 RotatedRect itself
        // (not the int64-truncated polygon used by isOverlapping).
        return HomrGeometry.rotatedRectsIntersect(cx, cy, width, height, angle, other.cx, other.cy, other.width, other.height, other.angle)
    }

    private fun canShapesPossiblyTouch(other: HomrRotatedBox): Boolean {
        val dx = cx - other.cx
        val dy = cy - other.cy
        val distance = sqrt(dx * dx + dy * dy)
        return distance <= max(width, height) + max(other.width, other.height)
    }

    fun isOverlappingExtrapolated(other: HomrRotatedBox, unitSize: Double): Boolean {
        val left: HomrRotatedBox
        val right: HomrRotatedBox
        if (cx > other.cx) {
            left = other
            right = this
        } else {
            left = this
            right = other
        }
        val centerX = (left.cx + right.cx) * 0.5
        val tolerance = unitSize / 3.0
        val maxGap = 5.0 * unitSize
        if (centerX - left.cx - floor(left.width / 2) > maxGap ||
            right.cx - centerX - floor(right.width / 2) > maxGap
        ) {
            return false
        }
        val leftAngle = kotlin.math.tan(left.angle * Math.PI / 180.0)
        val rightAngle = kotlin.math.tan(right.angle * Math.PI / 180.0)
        val leftY = (centerX - left.cx) * leftAngle + left.cy
        val rightY = (centerX - right.cx) * rightAngle + right.cy
        return abs(leftY - rightY) <= tolerance
    }

    fun makeBoxThicker(thickness: Int): HomrRotatedBox = HomrRotatedBox(
        cx, cy, width + thickness, height + thickness, angle, points, debugId,
    )

    fun makeBoxTaller(thickness: Int): HomrRotatedBox =
        HomrRotatedBox(cx, cy, width, height + thickness, angle, points, debugId)

    fun makeBoxTallerKeepCenter(thickness: Int): HomrRotatedBox =
        HomrRotatedBox(cx, cy - thickness / 2, width, height + thickness, angle, points, debugId)

    fun moveToXHorizontalBy(dx: Int): HomrRotatedBox =
        HomrRotatedBox(cx + dx, cy, width, height, angle, points, debugId)

    fun ensureMinDimension(minWidth: Int, minHeight: Int): HomrRotatedBox =
        HomrRotatedBox(cx, cy, max(width, minWidth.toDouble()), max(height, minHeight.toDouble()), angle, points, debugId)

    override fun equals(other: Any?): Boolean =
        other is HomrRotatedBox && key == other.key

    override fun hashCode(): Int = key.hashCode()

    override fun toString(): String = "RotatedBox($key)"
}

/** A cv2 RotatedRect: center, (width, height), angle in degrees. */
data class HomrRotatedRect(
    val cx: Double,
    val cy: Double,
    val width: Double,
    val height: Double,
    val angle: Double,
)

/** cv2.boxPoints: four corners in OpenCV's order. */
fun HomrGeometry_boxPoints(rect: HomrRotatedRect): List<HomrPoint> {
    val a = rect.angle * Math.PI / 180.0
    val cosA = cos(a)
    val sinA = sin(a)
    val ux = rect.width / 2 * cosA
    val uy = rect.width / 2 * sinA
    val vx = -rect.height / 2 * sinA
    val vy = rect.height / 2 * cosA
    return listOf(
        HomrPoint(rect.cx - ux + vx, rect.cy - uy + vy),
        HomrPoint(rect.cx - ux - vx, rect.cy - uy - vy),
        HomrPoint(rect.cx + ux - vx, rect.cy + uy - vy),
        HomrPoint(rect.cx + ux + vx, rect.cy + uy + vy),
    )
}

object HomrGeometry {
    fun rotatedRect(cx: Double, cy: Double, width: Double, height: Double, angle: Double): HomrRotatedRect =
        HomrRotatedRect(cx, cy, width, height, angle)

    /** cv2.boxPoints(rotatedRect) — points in OpenCV order. */
    fun boxPoints(rect: HomrRotatedRect): List<HomrPoint> = HomrGeometry_boxPoints(rect)

    /** Convex hull (monotone chain, counter-clockwise in y-down coordinates). */
    fun convexHull(pointsIn: List<HomrPoint>): List<HomrPoint> {
        val points = pointsIn.distinct().sortedWith(compareBy<HomrPoint> { it.x }.thenBy { it.y })
        if (points.size <= 2) return points
        fun cross(o: HomrPoint, a: HomrPoint, b: HomrPoint): Double =
            (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
        val lower = ArrayList<HomrPoint>(points.size)
        for (p in points) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0) {
                lower.removeAt(lower.size - 1)
            }
            lower += p
        }
        val upper = ArrayList<HomrPoint>(points.size)
        for (p in points.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0) {
                upper.removeAt(upper.size - 1)
            }
            upper += p
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }

    /**
     * Minimum-area rotated rectangle, returned directly in homr's normalised
     * convention: angle in (-45, 45], size as (width along angle, height along
     * angle + 90). Only the hull matters, so the O(h^2) scan over hull edge
     * directions is exact for the convex-hull input.
     */
    fun minAreaRect(points: List<HomrPoint>): HomrRotatedRect {
        require(points.isNotEmpty()) { "minAreaRect of empty point set" }
        val hull = convexHull(points)
        if (hull.size == 1) {
            return HomrRotatedRect(hull[0].x, hull[0].y, 0.0, 0.0, 0.0)
        }
        if (hull.size == 2) {
            val dx = hull[1].x - hull[0].x
            val dy = hull[1].y - hull[0].y
            val length = sqrt(dx * dx + dy * dy)
            val raw = atan2(dy, dx) * 180.0 / Math.PI
            val theta = normalizeHalfQuadrant(raw)
            val quarterTurns = ((raw - theta) / 90.0).roundToInt()
            val cx = (hull[0].x + hull[1].x) / 2
            val cy = (hull[0].y + hull[1].y) / 2
            return if (quarterTurns % 2 == 0) {
                HomrRotatedRect(cx, cy, length, 0.0, theta)
            } else {
                HomrRotatedRect(cx, cy, 0.0, length, theta)
            }
        }
        var bestArea = Double.MAX_VALUE
        var bestCx = 0.0
        var bestCy = 0.0
        var bestW = 0.0
        var bestH = 0.0
        var bestAngle = 0.0
        val candidates = LinkedHashSet<Double>()
        for (i in hull.indices) {
            val a = hull[i]
            val b = hull[(i + 1) % hull.size]
            val theta = normalizeHalfQuadrant(atan2(b.y - a.y, b.x - a.x) * 180.0 / Math.PI)
            candidates += round9(theta)
        }
        for (theta in candidates) {
            val rad = theta * Math.PI / 180.0
            val ux = cos(rad)
            val uy = sin(rad)
            val vx = -sin(rad)
            val vy = cos(rad)
            var uMin = Double.MAX_VALUE
            var uMax = -Double.MAX_VALUE
            var vMin = Double.MAX_VALUE
            var vMax = -Double.MAX_VALUE
            for (p in hull) {
                val u = p.x * ux + p.y * uy
                val v = p.x * vx + p.y * vy
                if (u < uMin) uMin = u
                if (u > uMax) uMax = u
                if (v < vMin) vMin = v
                if (v > vMax) vMax = v
            }
            val w = uMax - uMin
            val h = vMax - vMin
            val area = w * h
            if (area < bestArea - 1e-9) {
                bestArea = area
                val cu = (uMin + uMax) / 2
                val cv = (vMin + vMax) / 2
                bestCx = cu * ux + cv * vx
                bestCy = cu * uy + cv * vy
                bestW = w
                bestH = h
                bestAngle = theta
            }
        }
        return HomrRotatedRect(bestCx, bestCy, bestW, bestH, bestAngle)
    }

    /** Fold an angle in degrees into (-45, 45]. */
    private fun normalizeHalfQuadrant(thetaIn: Double): Double {
        var theta = thetaIn
        while (theta > 45.0 + 1e-12) theta -= 90.0
        while (theta <= -45.0 + 1e-12) theta += 90.0
        if (abs(theta) < 1e-12) theta = 0.0
        return theta
    }

    private fun round9(v: Double): Double = kotlin.math.round(v * 1e9) / 1e9

    // ---- exact port of OpenCV 4.x cv::rotatedRectangleIntersection (bool part) ----

    private class FPoint(var x: Float, var y: Float)

    private fun rectPointsFloat(cx: Double, cy: Double, w: Double, h: Double, angle: Double): Array<FPoint> {
        val cf = cx.toFloat()
        val cyf = cy.toFloat()
        val wf = w.toFloat()
        val hf = h.toFloat()
        val af = angle.toFloat()
        val _angle = af.toDouble() * Math.PI / 180.0
        val b = Math.cos(_angle).toFloat() * 0.5f
        val a = Math.sin(_angle).toFloat() * 0.5f
        val ah = a * hf
        val aw = a * wf
        val bh = b * hf
        val bw = b * wf
        return arrayOf(
            FPoint(cf - ah - bw, cyf + bh - aw),
            FPoint(cf + ah - bw, cyf - bh - aw),
            FPoint(cf + ah + bw, cyf - bh + aw),
            FPoint(cf - ah + bw, cyf + bh + aw),
        )
    }

    /**
     * cv::rotatedRectangleIntersection(rect1, rect2)[0] != INTERSECT_NONE,
     * ported operation-for-operation in float32 (OpenCV 4.x intersection.cpp).
     */
    fun rotatedRectsIntersect(
        cx1: Double, cy1: Double, w1: Double, h1: Double, a1: Double,
        cx2: Double, cy2: Double, w2: Double, h2: Double, a2: Double,
    ): Boolean {
        if (w1 <= 0.0 || h1 <= 0.0 || w2 <= 0.0 || h2 <= 0.0) return false
        val pts1 = rectPointsFloat(cx1, cy1, w1, h1, a1)
        val pts2 = rectPointsFloat(cx2, cy2, w2, h2, a2)
        var samePointEps = 1e-6f * Math.max((w1.toFloat() * h1.toFloat()), (w2.toFloat() * h2.toFloat()))
        // same rect fast path: replicate the corner comparison
        var same = true
        for (i in 0 until 4) {
            if (abs(pts1[i].x - pts2[i].x) > samePointEps || abs(pts1[i].y - pts2[i].y) > samePointEps) {
                same = false
                break
            }
        }
        if (same) return true
        val vec1 = Array(4) { i ->
            FPoint(pts1[(i + 1) % 4].x - pts1[i].x, pts1[(i + 1) % 4].y - pts1[i].y)
        }
        val vec2 = Array(4) { i ->
            FPoint(pts2[(i + 1) % 4].x - pts2[i].x, pts2[(i + 1) % 4].y - pts2[i].y)
        }
        for (i in 0 until 4) {
            samePointEps = kotlin.math.min(samePointEps, kotlin.math.sqrt(vec1[i].x * vec1[i].x + vec1[i].y * vec1[i].y))
            samePointEps = kotlin.math.min(samePointEps, kotlin.math.sqrt(vec2[i].x * vec2[i].x + vec2[i].y * vec2[i].y))
        }
        // segment intersection test; any accepted intersection point means non-empty
        for (i in 0 until 4) {
            for (j in 0 until 4) {
                val x21 = pts2[j].x - pts1[i].x
                val y21 = pts2[j].y - pts1[i].y
                val vx1 = vec1[i].x
                val vy1 = vec1[i].y
                val vx2 = vec2[j].x
                val vy2 = vec2[j].y
                val det = vx2 * vy1 - vx1 * vy2
                if (abs(det.toDouble()) < 1e-12) continue
                val detInvScaled = 1f / det
                val t1 = (vx2 * y21 - vy2 * x21) * detInvScaled
                val t2 = (vx1 * y21 - vy1 * x21) * detInvScaled
                if (t1.isInfinite() || t2.isInfinite() || t1.isNaN() || t2.isNaN()) continue
                if (t1 >= 0.0f && t1 <= 1.0f && t2 >= 0.0f && t2 <= 1.0f) return true
            }
        }
        // a vertex of rect1 strictly inside rect2 (all four side tests same sign)
        fun onPositiveSide(lineVec: FPoint, linePt: FPoint, pt: FPoint): Boolean =
            lineVec.y * (linePt.x - pt.x) >= lineVec.x * (linePt.y - pt.y)
        for (i in 0 until 4) {
            var pos = 0
            var neg = 0
            val pt = pts1[i]
            for (j in 0 until 4) {
                if (onPositiveSide(vec2[j], pts2[j], pt)) pos++ else neg++
            }
            if (pos == 4 || neg == 4) return true
        }
        for (i in 0 until 4) {
            var pos = 0
            var neg = 0
            val pt = pts2[i]
            for (j in 0 until 4) {
                if (onPositiveSide(vec1[j], pts1[j], pt)) pos++ else neg++
            }
            if (pos == 4 || neg == 4) return true
        }
        return false
    }

    /** Builds a normalised HomrRotatedBox from a homogeneous (cx,cy,w,h,angle) box. */
    fun box(cx: Double, cy: Double, width: Double, height: Double, angleIn: Double, points: List<HomrPoint> = emptyList(), debugId: Int = 0): HomrRotatedBox {
        var a = angleIn
        var w = width
        var h = height
        // Mirror AngledBoundingBox's angle normalisation for raw cv2 angles.
        if (a > 135) {
            a -= 180
        } else if (a < -135) {
            a += 180
        } else if (a > 45) {
            a -= 90
            val t = w; w = h; h = t
        } else if (a < -45) {
            a += 90
            val t = w; w = h; h = t
        }
        return HomrRotatedBox(cx, cy, w, h, a, points, debugId)
    }

    fun boxOf(points: List<HomrPoint>, debugId: Int = 0): HomrRotatedBox {
        val r = minAreaRect(points)
        return HomrRotatedBox(r.cx, r.cy, r.width, r.height, r.angle, points, debugId)
    }

    // ---- convex polygon tests (mirroring cv2.intersectConvexConvex + pointPolygonTest) ----

    /** Signed area of a polygon (positive for clockwise in y-down images). */
    private fun polygonArea(poly: List<HomrPoint>): Double {
        var sum = 0.0
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum / 2.0
    }

    private fun ensureOrientation(poly: List<HomrPoint>): List<HomrPoint> =
        if (polygonArea(poly) < 0) poly.reversed() else poly

    /**
     * do_polygons_overlap: area of the convex intersection > 0, or any vertex of
     * one polygon contained (boundary included) in the other.
     */
    fun doPolygonsOverlap(poly1: List<HomrPoint>, poly2: List<HomrPoint>): Boolean {
        if (poly1.size < 3 || poly2.size < 3) return false
        val intersection = convexIntersection(poly1, poly2)
        if (intersection.size >= 3 && abs(polygonArea(intersection)) > 1e-9) return true
        for (p in poly1) if (pointInConvexPolygon(p, poly2)) return true
        for (p in poly2) if (pointInConvexPolygon(p, poly1)) return true
        return false
    }

    /** Separating-axis test with inclusive edges (touching counts as intersecting). */
    fun polygonsIntersectInclusive(poly1: List<HomrPoint>, poly2: List<HomrPoint>): Boolean {
        if (poly1.size < 3 || poly2.size < 3) return false
        for (poly in listOf(poly1, poly2)) {
            for (i in poly.indices) {
                val a = poly[i]
                val b = poly[(i + 1) % poly.size]
                val nx = -(b.y - a.y)
                val ny = b.x - a.x
                var min1 = Double.MAX_VALUE
                var max1 = -Double.MAX_VALUE
                var min2 = Double.MAX_VALUE
                var max2 = -Double.MAX_VALUE
                for (p in poly1) {
                    val d = p.x * nx + p.y * ny
                    if (d < min1) min1 = d
                    if (d > max1) max1 = d
                }
                for (p in poly2) {
                    val d = p.x * nx + p.y * ny
                    if (d < min2) min2 = d
                    if (d > max2) max2 = d
                }
                if (max1 < min2 - 1e-9 || max2 < min1 - 1e-9) return false
            }
        }
        return true
    }

    /** Boundary-inclusive point-in-convex-polygon test. */
    fun pointInConvexPolygon(p: HomrPoint, poly: List<HomrPoint>): Boolean {
        if (poly.size < 3) return false
        val oriented = ensureOrientation(poly)
        var sign = 0
        for (i in oriented.indices) {
            val a = oriented[i]
            val b = oriented[(i + 1) % oriented.size]
            val cross = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
            if (abs(cross) < 1e-9) continue
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (sign != s) return false
        }
        return true
    }

    /** Sutherland-Hodgman convex polygon intersection. */
    fun convexIntersection(subject: List<HomrPoint>, clip: List<HomrPoint>): List<HomrPoint> {
        var output = subject.toList()
        val clipOriented = ensureOrientation(clip)
        for (i in clipOriented.indices) {
            val a = clipOriented[i]
            val b = clipOriented[(i + 1) % clipOriented.size]
            val input = output
            output = ArrayList()
            if (input.isEmpty()) break
            fun inside(p: HomrPoint): Boolean =
                (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x) >= -1e-12
            fun intersection(p: HomrPoint, q: HomrPoint): HomrPoint {
                val x1 = p.x; val y1 = p.y; val x2 = q.x; val y2 = q.y
                val x3 = a.x; val y3 = a.y; val x4 = b.x; val y4 = b.y
                val denom = (x1 - x2) * (y3 - y4) - (y1 - y2) * (x3 - x4)
                if (abs(denom) < 1e-15) return q
                val t = ((x1 - x3) * (y3 - y4) - (y1 - y3) * (x3 - x4)) / denom
                return HomrPoint(x1 + t * (x2 - x1), y1 + t * (y2 - y1))
            }
            var prev = input.last()
            var prevInside = inside(prev)
            for (cur in input) {
                val curInside = inside(cur)
                if (curInside) {
                    if (!prevInside) output += intersection(prev, cur)
                    output += cur
                } else if (prevInside) {
                    output += intersection(prev, cur)
                }
                prev = cur
                prevInside = curInside
            }
        }
        return output
    }
}

/**
 * OpenCV MORPH_ELLIPSE structuring element, matching cv2.getStructuringElement
 * on the OpenCV 5.1 build used for the homr reference (anchor at (w/2, h/2),
 * half width rounded to nearest with the ±0.5 floor).
 */
class HomrKernel(val width: Int, val height: Int, private val mask: BooleanArray) {
    val anchorX: Int get() = width / 2
    val anchorY: Int get() = height / 2
    operator fun get(x: Int, y: Int): Boolean = mask[y * width + x]

    companion object {
        fun ellipse(width: Int, height: Int): HomrKernel {
            require(width >= 1 && height >= 1)
            val c = width / 2
            val r = height / 2
            val mask = BooleanArray(width * height)
            for (y in 0 until height) {
                val dy = (y - r).toDouble()
                val hw = if (r == 0) c.toDouble() else c * sqrt(max(0.0, 1.0 - dy * dy / (r * r)))
                val half = floor(hw + 0.5).toInt()
                val from = max(0, c - half)
                val to = min(width - 1, c + half)
                for (x in from..to) mask[y * width + x] = true
            }
            return HomrKernel(width, height, mask)
        }

        fun rectangle(width: Int, height: Int): HomrKernel =
            HomrKernel(width, height, BooleanArray(width * height) { true })
    }
}

object HomrMorphology {
    /** cv2.erode on an 8U binary image ([values] hold 0/1) with default border. */
    fun erode(src: ByteArray, width: Int, height: Int, kernel: HomrKernel): ByteArray {
        val out = ByteArray(width * height)
        val ax = kernel.anchorX
        val ay = kernel.anchorY
        for (y in 0 until height) {
            for (x in 0 until width) {
                var minV = 255
                for (ky in 0 until kernel.height) {
                    val sy = y + ky - ay
                    for (kx in 0 until kernel.width) {
                        if (!kernel[kx, ky]) continue
                        val sx = x + kx - ax
                        if (sx < 0 || sx >= width || sy < 0 || sy >= height) continue
                        val v = src[sy * width + sx].toInt() and 0xFF
                        if (v < minV) minV = v
                    }
                }
                out[y * width + x] = minV.toByte()
            }
        }
        return out
    }

    /** cv2.dilate on an 8U binary image with default border (0). */
    fun dilate(src: ByteArray, width: Int, height: Int, kernel: HomrKernel): ByteArray {
        val out = ByteArray(width * height)
        val ax = kernel.anchorX
        val ay = kernel.anchorY
        for (y in 0 until height) {
            for (x in 0 until width) {
                var maxV = 0
                for (ky in 0 until kernel.height) {
                    val sy = y + ky - ay
                    for (kx in 0 until kernel.width) {
                        if (!kernel[kx, ky]) continue
                        val sx = x + kx - ax
                        if (sx < 0 || sx >= width || sy < 0 || sy >= height) continue
                        val v = src[sy * width + sx].toInt() and 0xFF
                        if (v > maxV) maxV = v
                    }
                }
                out[y * width + x] = maxV.toByte()
            }
        }
        return out
    }
}

/**
 * Port of homr find_peaks.py (1D peak detection with plateau handling,
 * height/prominence/distance filters).
 */
object HomrFindPeaks {
    fun findPeaks(
        x: DoubleArray,
        height: Double? = null,
        distance: Double? = null,
        prominence: Double? = null,
    ): IntArray {
        if (x.size < 3) return IntArray(0)
        val values = x
        val n = values.size
        val peaksList = ArrayList<Int>()
        var i = 1
        while (i < n - 1) {
            if (values[i] > values[i - 1]) {
                var j = i
                while (j < n - 1 && values[j] == values[j + 1]) j++
                if (j < n - 1 && values[j] > values[j + 1]) {
                    peaksList.add((i + j) / 2)
                    i = j + 1
                } else {
                    i = j + 1
                }
            } else if (values[i] == values[i - 1]) {
                var j = i
                while (j < n - 1 && values[j] == values[j + 1]) j++
                if (j < n - 1 && values[j] > values[j + 1]) {
                    peaksList.add((i + j) / 2)
                }
                i = j + 1
            } else {
                i++
            }
        }
        var peaks = peaksList.toIntArray()
        if (peaks.isEmpty()) return peaks
        if (height != null) {
            peaks = peaks.filter { values[it] >= height }.toIntArray()
        }
        if (peaks.isEmpty()) return peaks
        if (prominence != null) {
            val valid = ArrayList<Int>()
            for (peak in peaks) {
                var leftMin = values[peak]
                for (k in peak - 1 downTo 0) {
                    if (values[k] > values[peak]) break
                    if (values[k] < leftMin) leftMin = values[k]
                }
                var rightMin = values[peak]
                for (k in peak + 1 until n) {
                    if (values[k] > values[peak]) break
                    if (values[k] < rightMin) rightMin = values[k]
                }
                val p = values[peak] - max(leftMin, rightMin)
                if (p >= prominence) valid.add(peak)
            }
            peaks = valid.toIntArray()
        }
        if (peaks.isEmpty()) return peaks
        if (distance != null && peaks.size > 1) {
            val sorted = peaks.sortedByDescending { values[it] }
            val keep = ArrayList<Int>()
            for (peak in sorted) {
                var far = true
                for (k in keep) {
                    if (abs(k - peak) < distance) {
                        far = false
                        break
                    }
                }
                if (far) keep.add(peak)
            }
            peaks = keep.toIntArray()
        }
        return peaks
    }
}
