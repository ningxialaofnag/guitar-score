package com.guitarscore.core.omr

import kotlin.math.roundToInt

/**
 * 一个连通域被定位到某个五线谱系统后的结果（T-0507 后处理：谱线语义化）。
 *
 * [staffStep] 与 [OmrNotehead.staffStep] 同口径：以该系统顶线为 0，向下每半个行距 +1
 * （线位 0/2/4/6/8、间位 1/3/5/7，越出谱表为负或 >8）。[systemIndex] 与 [staffStep]
 * 同时为 null 表示质心不在任何 [StaffKind.NOTATION] 系统的内容带内（例如 TAB 区的
 * 符号、页眉装饰、页脚）。
 */
data class OmrPlacedBlob(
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
}

/** 在五线谱系统列表里按内容带定位 y 所属系统；TAB / UNKNOWN 不参与。 */
internal fun locateNotationSystem(y: Double, systems: List<StaffSystem>): StaffSystem? =
    systems.firstOrNull { system -> y >= system.band.top && y < system.band.bottom }

/** 把系统内的 y 换算为 [OmrNotehead.staffStep] 同口径的谱表位置（半格单位，顶线 0）。 */
internal fun staffStepAt(y: Double, system: StaffSystem): Int {
    require(system.linePitchPx > 0.0) { "系统 #${system.index} 的行距必须为正：${system.linePitchPx}" }
    return ((y - system.topLineY) / (system.linePitchPx / 2.0)).roundToInt()
}

/**
 * 把任意通道的连通域候选（谱号/调号/变音记号、符干/休止符/小节线、unet 的符号候选）
 * 归属到五线谱系统并换算谱表位置。
 *
 * 与 [OmrNoteAssigner] 的区别：只做几何定位、不做类别判断；输入里的每个 blob 都保留
 * （未定位的 [systemIndex]、[staffStep] 为 null），因此调用方可以继续按通道与形状做
 * 符号分类，而不会因为某类候选落在 TAB 区就丢失。
 */
class OmrSymbolAssigner {
    fun assign(blobs: List<OmrBlob>, layout: PageLayout): List<OmrPlacedBlob> {
        val systems = layout.notationSystems()
        return blobs.map { blob ->
            val system = locateNotationSystem(blob.centroidY, systems)
            if (system == null) {
                OmrPlacedBlob(blob, null, null)
            } else {
                OmrPlacedBlob(blob, system.index, staffStepAt(blob.centroidY, system))
            }
        }
    }
}
