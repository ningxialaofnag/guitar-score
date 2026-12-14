package com.guitarscore.core.omr

import kotlin.math.roundToInt

/**
 * 一个符头候选被定位到某个五线谱系统、并换算成谱表位置（T-0507 后处理的音符级第一批）。
 *
 * [staffStep] 是**谱表位置**，不是音高：以该系统的顶线为 0，向下每半个行距（一个线间）
 * +1。五线谱的五个线位因此是 0、2、4、6、8；间位是 1、3、5、7；越出谱表为负或 >8。
 * 这个值不依赖谱号与调号，后续拿到谱号/调号后再换算成具体音名与八度。
 *
 * 未定位到五线谱系统的符头保留在结果里（[systemIndex] 与 [staffStep] 都为 null），
 * 不丢弃、不猜一个系统。
 */
data class OmrNotehead(
    val blob: OmrBlob,
    val systemIndex: Int?,
    val staffStep: Int?,
) {
    init {
        require((systemIndex == null) == (staffStep == null)) {
            "systemIndex 与 staffStep 必须同时有值或同时为空：$systemIndex / $staffStep"
        }
    }

    val assigned: Boolean get() = systemIndex != null
    val centroidX: Double get() = blob.centroidX
    val centroidY: Double get() = blob.centroidY
}

/**
 * 把符头连通域定位到五线谱系统并换算成 [OmrNotehead.staffStep]。
 *
 * 输入约定：
 * - [noteheads] 来自 seg_net 的 `NOTEHEAD` 通道（[OmrShapeExtractor.extractSeg] 的 noteheads）；
 * - [layout] 是在**同一坐标系**（缩放后的模型页面，[OmrPreprocessor.preparePage]）上
 *   跑 [detectPageLayout] 得到的版面；TAB 与 UNKNOWN 系统不参与匹配，符头只属于
 *   五线谱系统。
 *
 * 匹配规则：符头质心 y 落在系统内容带 `[band.top, band.bottom)` 内即归该系统。
 * 版面切分的内容带按相邻系统中线裁开，因此不会重复归属；落在所有内容带之外
 * （例如页眉或纯 TAB 区）的符头保持未定位，不强行分配。
 */
class OmrNoteAssigner {
    fun assign(noteheads: List<OmrBlob>, layout: PageLayout): List<OmrNotehead> {
        val systems = layout.notationSystems()
        return noteheads.map { blob ->
            val system = systems.firstOrNull { system ->
                val band = system.band
                blob.centroidY >= band.top && blob.centroidY < band.bottom
            }
            if (system == null) {
                OmrNotehead(blob, null, null)
            } else {
                require(system.linePitchPx > 0.0) {
                    "系统 #${system.index} 的行距必须为正：${system.linePitchPx}"
                }
                val halfSpace = system.linePitchPx / 2.0
                val step = ((blob.centroidY - system.topLineY) / halfSpace).roundToInt()
                OmrNotehead(blob, system.index, step)
            }
        }
    }
}
