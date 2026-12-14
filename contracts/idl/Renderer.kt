@file:Suppress("unused")

package com.guitarscore.contract

/**
 * L7 渲染：只画，不算横向坐标。
 *
 * 线程：必须在渲染线程/主线程调用；不得在 draw 内做布局、求解、文本 reshaping 等重活。
 * 幂等：同 SystemLayout + 同 Transform + 同帧 → 同一像素输出（字体缓存允许）。
 * 平台相关：这是九个接口里唯一允许依赖平台绘图 API 的接口；实现放各端目录，
 *           `core/` 只保留本声明与纯数据结果。
 * 性能：单行绘制 ≤4 ms（目标 50 fps 预算内）；不得分配大对象。
 *
 * **隐性条款 H5（eventX 唯一来源）**：draw 不许重新计算任何事件的 x。
 * 必须读 `sys.event_x`（以及 glyph 自带坐标）；按时间比例、按音符序号、
 * 按 text advance 反推 x 都属于第二套坐标，一律判缺陷（F-04）。
 */
interface Renderer {

    /**
     * 绘制一个 system。
     *
     * 前置：`sys` 来自 [LayoutEngine.build]；`xform` 由排版层/视口层给出，
     *       渲染层不得自行改缩放。
     * 后置：
     * - 只读 `sys`，不得修改它；
     * - 五线谱与六线谱共用 `sys.event_x`，不得按各自内容微调 x；
     * - 指法圈号/品位数字/右手字母只消费 glyph 坐标；
     * - 不发生网络/文件访问。
     * 失败：绘制异常不得吞掉；由平台层统一上报。
     */
    fun draw(sys: SystemLayout, xform: Transform)

    /**
     * 返回最近一次 [draw] 使用的逻辑→设备变换。
     *
     * 用途：手写笔批注层必须使用与渲染层相同的逻辑坐标（`event_x + y_baseline`），
     * 变换参数由渲染层每帧回传，覆盖层不得自行推算（方案 9.3）。
     * 前置：至少调用过一次 [draw]；否则返回单位变换。
     * 线程：渲染线程。
     */
    fun currentTransform(): Transform
}
