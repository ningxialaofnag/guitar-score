package com.guitarscore.core.omr

/**
 * 页面里被墨迹完全围住的空白区域（内部空洞）与其环内墨迹（T-0507 第 24 批）。
 *
 * 圈号数字（[OmrFingeringDetector]）与圈内右手字母（[OmrRightHandFingeringDetector]）共用：
 * 真实出版谱里圈号常与谱线、符干、延长线粘连，整块连通域可能是几千像素的谱表；
 * 但圈的内孔仍是被封闭的空白，按空洞找比按「连通域是方环」稳。
 *
 * 纯 `commonMain`，无平台依赖。
 */
internal class OmrClosedHole(
    /** 空洞（内部空白）包围盒，闭区间。 */
    val x0: Int,
    val y0: Int,
    val x1: Int,
    val y1: Int,
    /** 空洞内空白像素数（不含环内墨迹）。 */
    val area: Int,
) {
    val width: Int get() = x1 - x0 + 1
    val height: Int get() = y1 - y0 + 1
    val centerX: Double get() = x0 + width / 2.0
    val centerY: Double get() = y0 + height / 2.0
}

internal object OmrClosedHoleScanner {
    /**
     * 找出页面上所有被墨迹封闭的内部空白空洞。做法是先从页面四边泛洪外部空白，
     * 到不了的空白就是内部空洞（4 邻接，与 [OmrFingeringDetector] 原实现一致）。
     * 复杂度 O(宽×高)，返回按首次遇到的像素顺序（即按行扫描顺序）。
     */
    fun holes(ink: BooleanArray, w: Int, h: Int): List<OmrClosedHole> {
        val total = w * h
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0
        fun seed(p: Int) {
            if (!ink[p] && !visited[p]) {
                visited[p] = true
                queue[tail++] = p
            }
        }
        for (x in 0 until w) {
            seed(x)
            seed((h - 1) * w + x)
        }
        for (y in 0 until h) {
            seed(y * w)
            seed(y * w + w - 1)
        }
        while (head < tail) {
            val p = queue[head++]
            val y = p / w
            val x = p - y * w
            if (x > 0) seed(p - 1)
            if (x < w - 1) seed(p + 1)
            if (y > 0) seed(p - w)
            if (y < h - 1) seed(p + w)
        }

        val holes = ArrayList<OmrClosedHole>()
        for (start in 0 until total) {
            if (ink[start] || visited[start]) continue
            head = 0
            tail = 0
            queue[tail++] = start
            visited[start] = true
            var bx0 = w
            var bx1 = -1
            var by0 = h
            var by1 = -1
            var area = 0
            while (head < tail) {
                val p = queue[head++]
                area++
                val y = p / w
                val x = p - y * w
                if (x < bx0) bx0 = x
                if (x > bx1) bx1 = x
                if (y < by0) by0 = y
                if (y > by1) by1 = y
                fun grow(n: Int) {
                    if (!ink[n] && !visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (x > 0) grow(p - 1)
                if (x < w - 1) grow(p + 1)
                if (y > 0) grow(p - w)
                if (y < h - 1) grow(p + w)
            }
            holes += OmrClosedHole(bx0, by0, bx1, by1, area)
        }
        return holes
    }

    /**
     * 空洞内不与空洞边界连通的墨迹（绝对坐标 x,y 成对）：环内数字/字母本身。
     * 与 bbox 边界连通的墨迹属于圈、谱线等外部结构（或压在圈上的粘连部分）。
     */
    fun innerInk(ink: BooleanArray, w: Int, h: Int, hole: OmrClosedHole): IntArray {
        val bw = hole.width
        val bh = hole.height
        if (bw <= 0 || bh <= 0) return IntArray(0)
        val localInk = BooleanArray(bw * bh)
        for (y in 0 until bh) {
            for (x in 0 until bw) {
                if (ink[(hole.y0 + y) * w + (hole.x0 + x)]) localInk[y * bw + x] = true
            }
        }
        val reach = BooleanArray(bw * bh)
        val localQueue = IntArray(bw * bh)
        var head = 0
        var tail = 0
        fun seedInk(x: Int, y: Int) {
            val i = y * bw + x
            if (localInk[i] && !reach[i]) {
                reach[i] = true
                localQueue[tail++] = i
            }
        }
        for (x in 0 until bw) {
            seedInk(x, 0)
            seedInk(x, bh - 1)
        }
        for (y in 0 until bh) {
            seedInk(0, y)
            seedInk(bw - 1, y)
        }
        while (head < tail) {
            val p = localQueue[head++]
            val y = p / bw
            val x = p - y * bw
            for (dy in -1..1) {
                val ny = y + dy
                if (ny !in 0 until bh) continue
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    if (nx !in 0 until bw) continue
                    val n = ny * bw + nx
                    if (localInk[n] && !reach[n]) {
                        reach[n] = true
                        localQueue[tail++] = n
                    }
                }
            }
        }
        var count = 0
        for (i in localInk.indices) if (localInk[i] && !reach[i]) count++
        val out = IntArray(count * 2)
        var k = 0
        for (y in 0 until bh) {
            for (x in 0 until bw) {
                val i = y * bw + x
                if (localInk[i] && !reach[i]) {
                    out[k++] = hole.x0 + x
                    out[k++] = hole.y0 + y
                }
            }
        }
        return out
    }
}
