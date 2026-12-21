package com.guitarscore.core.recognition.preprocess

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Point
import com.guitarscore.core.recognition.contracts.Transform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * PageManifest 坐标契约的纯数学实现（V21-003）。
 * 仿射：page = offset + diag(scaleX,scaleY) * R(theta) * crop；
 * 透视：H 行优先，[x',y',w]^T = H [cx,cy,1]^T，page=(x'/w,y'/w)，H 为唯一权威。
 * 本对象不做像素取整，round-trip 误差应为浮点误差级。
 */
object PageGeometry {
    fun cropToPage(transform: Transform, crop: Point): Point {
        val h = transform.perspective
        if (h != null) return applyHomography(h, crop)
        val theta = transform.rotationDeg * PI / 180.0
        val c = cos(theta)
        val s = sin(theta)
        val u = transform.scaleX * (crop.x * c - crop.y * s)
        val v = transform.scaleY * (crop.x * s + crop.y * c)
        return Point(u + transform.offsetX, v + transform.offsetY)
    }

    fun pageToCrop(transform: Transform, page: Point): Point {
        val h = transform.perspective
        if (h != null) return applyHomography(invert3(h), page)
        val theta = transform.rotationDeg * PI / 180.0
        val c = cos(theta)
        val s = sin(theta)
        val dx = (page.x - transform.offsetX) / transform.scaleX
        val dy = (page.y - transform.offsetY) / transform.scaleY
        return Point(dx * c + dy * s, -dx * s + dy * c)
    }

    fun cropBoxToPage(transform: Transform, box: BBox): BBox {
        val corners = listOf(
            cropToPage(transform, Point(box.x0, box.y0)),
            cropToPage(transform, Point(box.x1, box.y0)),
            cropToPage(transform, Point(box.x0, box.y1)),
            cropToPage(transform, Point(box.x1, box.y1)),
        )
        return BBox(
            corners.minOf { it.x }, corners.minOf { it.y },
            corners.maxOf { it.x }, corners.maxOf { it.y },
        )
    }

    /** 行裁图归一化 bbox -> 原页 bbox；cropW/H 为裁图像素尺寸。 */
    fun lineBoxToPage(transform: Transform, cropW: Int, cropH: Int, normalized: BBox): BBox {
        val pixelBox = BBox(
            normalized.x0 * cropW, normalized.y0 * cropH,
            normalized.x1 * cropW, normalized.y1 * cropH,
        )
        return cropBoxToPage(transform, pixelBox)
    }

    private fun applyHomography(h: List<Double>, p: Point): Point {
        val x = h[0] * p.x + h[1] * p.y + h[2]
        val y = h[3] * p.x + h[4] * p.y + h[5]
        val w = h[6] * p.x + h[7] * p.y + h[8]
        require(abs(w) > 1e-12) { "透视变换的齐次分量接近 0，点不在可映射域" }
        return Point(x / w, y / w)
    }

    private fun invert3(m: List<Double>): List<Double> {
        require(m.size == 9) { "矩阵必须 9 个数" }
        val a = m[0]; val b = m[1]; val c = m[2]
        val d = m[3]; val e = m[4]; val f = m[5]
        val g = m[6]; val h = m[7]; val i = m[8]
        val A = e * i - f * h
        val B = f * g - d * i
        val C = d * h - e * g
        val det = a * A + b * B + c * C
        require(abs(det) > 1e-12) { "透视矩阵不可逆" }
        return listOf(
            A / det, (c * h - b * i) / det, (b * f - c * e) / det,
            B / det, (a * i - c * g) / det, (c * d - a * f) / det,
            C / det, (b * g - a * h) / det, (a * e - b * d) / det,
        )
    }
}
