/*
 * Kotlin port of homr 1.0.0 bounding_boxes.py contour extraction helpers
 * (findContours -> RotatedBoundingBox, overlay merging, TouchFilter).
 *
 * cv2.findContours(RETR_TREE, CHAIN_APPROX_SIMPLE) is approximated by the
 * outer boundary pixels of each 8-connected foreground component. Only the
 * geometry (convex hull -> minAreaRect) and x positions of contour points are
 * used by the reference, so boundary pixels carry the same information.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.hypot

object HomrContours {
    // Counter-clockwise neighbour order (image coords, y down): W, SW, S, SE, E, NE, N, NW.
    private val DIRS = arrayOf(
        intArrayOf(-1, 0), intArrayOf(-1, 1), intArrayOf(0, 1), intArrayOf(1, 1),
        intArrayOf(1, 0), intArrayOf(1, -1), intArrayOf(0, -1), intArrayOf(-1, -1),
    )

    /**
     * Outer contours of the non-zero regions (8-connectivity), mirroring
     * cv2.findContours(RETR_EXTERNAL, CHAIN_APPROX_SIMPLE): Moore-neighbour
     * tracing counter-clockwise from the topmost-leftmost pixel of each
     * component, then collinear intermediate points removed. Holes are not
     * emitted; every consumer either merges overlapping boxes (outer covers the
     * hole) or works on line/note blobs without holes.
     */
    fun findContours(mask: ByteArray, width: Int, height: Int): List<List<HomrPoint>> {
        val total = width * height
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val contours = ArrayList<List<HomrPoint>>()
        fun fg(x: Int, y: Int): Boolean =
            x >= 0 && x < width && y >= 0 && y < height && mask[y * width + x].toInt() != 0
        for (start in 0 until total) {
            if (visited[start] || mask[start].toInt() == 0) continue
            // Mark the whole 8-connected component, find its topmost-leftmost pixel.
            var head = 0
            var tail = 1
            queue[0] = start
            visited[start] = true
            var sx = start % width
            var sy = start / width
            while (head < tail) {
                val p = queue[head++]
                val y = p / width
                val x = p - y * width
                if (y < sy || (y == sy && x < sx)) { sx = x; sy = y }
                for (d in DIRS) {
                    val nx = x + d[0]
                    val ny = y + d[1]
                    if (fg(nx, ny)) {
                        val q = ny * width + nx
                        if (!visited[q]) {
                            visited[q] = true
                            queue[tail++] = q
                        }
                    }
                }
            }
            val pts = traceOuter(mask, width, height, sx, sy)
            contours.add(simplifyChain(pts))
        }
        return contours
    }

    private fun traceOuter(mask: ByteArray, width: Int, height: Int, sx: Int, sy: Int): List<HomrPoint> {
        fun fg(x: Int, y: Int): Boolean =
            x >= 0 && x < width && y >= 0 && y < height && mask[y * width + x].toInt() != 0
        val pts = ArrayList<HomrPoint>()
        pts.add(HomrPoint(sx.toDouble(), sy.toDouble()))
        var first: IntArray? = null
        for (k in 0 until 8) {
            val nx = sx + DIRS[k][0]
            val ny = sy + DIRS[k][1]
            if (fg(nx, ny)) {
                first = intArrayOf(nx, ny)
                break
            }
        }
        if (first == null) return pts
        var px = sx
        var py = sy
        var cx = first[0]
        var cy = first[1]
        val limit = 8 * width * height
        while (cx != sx || cy != sy) {
            if (pts.size > limit) break
            pts.add(HomrPoint(cx.toDouble(), cy.toDouble()))
            val ddx = px - cx
            val ddy = py - cy
            var dirIdx = -1
            for (i in 0 until 8) if (DIRS[i][0] == ddx && DIRS[i][1] == ddy) { dirIdx = i; break }
            if (dirIdx < 0) break
            var next: IntArray? = null
            for (k in 1..8) {
                val d = DIRS[(dirIdx + k) % 8]
                val nx = cx + d[0]
                val ny = cy + d[1]
                if (fg(nx, ny)) {
                    next = intArrayOf(nx, ny)
                    break
                }
            }
            if (next == null) break
            px = cx; py = cy
            cx = next[0]; cy = next[1]
        }
        return pts
    }

    private fun simplifyChain(pts: List<HomrPoint>): List<HomrPoint> {
        val n = pts.size
        if (n <= 2) return pts
        val res = ArrayList<HomrPoint>()
        for (i in 0 until n) {
            val a = pts[(i - 1 + n) % n]
            val b = pts[i]
            val c = pts[(i + 1) % n]
            val d1x = b.x - a.x; val d1y = b.y - a.y
            val d2x = c.x - b.x; val d2y = c.y - b.y
            if (d1x != d2x || d1y != d2y) res.add(b)
        }
        if (res.isEmpty()) res.add(pts[0])
        return res
    }

    fun createRotatedBoundingBox(points: List<HomrPoint>, debugId: Int = 0): HomrRotatedBox =
        HomrGeometry.boxOf(points, debugId)

    /**
     * create_rotated_bounding_boxes: one rotated box per contour, filtered by
     * size, optionally thickened and (unless [skipMerging]) merged where boxes
     * overlap, each merged group re-fitted over all its contour points.
     */
    fun createRotatedBoundingBoxes(
        mask: ByteArray,
        width: Int,
        height: Int,
        skipMerging: Boolean = false,
        minSize: Pair<Int, Int>? = null,
        maxSize: Pair<Int, Int>? = null,
        thickenBoxes: Int? = null,
    ): List<HomrRotatedBox> {
        val contours = findContours(mask, width, height)
        var boxes = ArrayList<HomrRotatedBox>()
        for ((i, contour) in contours.withIndex()) {
            val rect = HomrGeometry.minAreaRect(contour)
            if (rect.width.isNaN() || rect.height.isNaN() || rect.width <= 0.0 || rect.height <= 0.0) continue
            val box = HomrRotatedBox(rect.cx, rect.cy, rect.width, rect.height, rect.angle, contour, i)
            if (minSize != null && (box.width < minSize.first || box.height < minSize.second)) continue
            if (maxSize != null) {
                if (maxSize.first > 0 && box.width > maxSize.first) continue
                if (maxSize.second > 0 && box.height > maxSize.second) continue
            }
            boxes.add(box)
        }
        if (skipMerging) return boxes
        if (thickenBoxes != null) boxes = ArrayList(boxes.map { it.makeBoxThicker(thickenBoxes) })
        val groups = mergeOverlayingBoundingBoxes(boxes)
        return groups.map { group ->
            val points = group.flatMap { it.points }
            HomrGeometry.boxOf(points)
        }
    }

    /** merge_overlaying_bounding_boxes: union-find over overlapping boxes, order preserved. */
    fun mergeOverlayingBoundingBoxes(boxes: List<HomrRotatedBox>): List<List<HomrRotatedBox>> {
        val n = boxes.size
        val parent = IntArray(n) { it }
        val rank = IntArray(n)
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != c) {
                val next = parent[c]
                parent[c] = r
                c = next
            }
            return r
        }
        fun union(x: Int, y: Int) {
            val rx = find(x)
            val ry = find(y)
            if (rx == ry) return
            if (rank[rx] > rank[ry]) parent[ry] = rx
            else if (rank[rx] < rank[ry]) parent[rx] = ry
            else {
                parent[ry] = rx
                rank[rx]++
            }
        }
        val filter = HomrTouchFilter(boxes)
        for (i in 0 until n - 1) {
            for (j in filter.candidates(boxes[i], i + 1)) {
                if (find(i) != find(j) && boxes[i].isOverlapping(boxes[j])) union(i, j)
            }
        }
        val groups = LinkedHashMap<Int, ArrayList<HomrRotatedBox>>()
        for (i in 0 until n) {
            groups.getOrPut(find(i)) { ArrayList() }.add(boxes[i])
        }
        return groups.values.toList()
    }
}

/** Vectorised _can_shapes_possibly_touch (TouchFilter in bounding_boxes.py). */
class HomrTouchFilter(boxes: List<HomrRotatedBox>) {
    private val centersX = DoubleArray(boxes.size) { boxes[it].cx }
    private val centersY = DoubleArray(boxes.size) { boxes[it].cy }
    private val majorAxes = DoubleArray(boxes.size) { maxOf(boxes[it].width, boxes[it].height) }

    fun candidates(box: HomrRotatedBox, start: Int = 0): List<Int> {
        val limit = maxOf(box.width, box.height) + 1.0
        val out = ArrayList<Int>()
        val ys = box.cy
        val xs = box.cx
        for (i in start until centersX.size) {
            val d = hypot(centersX[i] - xs, centersY[i] - ys)
            if (d <= majorAxes[i] + limit) out.add(i)
        }
        return out
    }
}
