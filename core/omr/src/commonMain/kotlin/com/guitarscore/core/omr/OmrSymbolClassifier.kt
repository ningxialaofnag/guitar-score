package com.guitarscore.core.omr

/**
 * 符号类别（T-0507 后处理：符号类别分类第一批）。
 *
 * 词表与 oemer==0.1.8 的 2 个分类器一致：谱号只有 G / F 两种（模型里没有 C 谱号，
 * 中音/次中音谱号会被归到最接近的一类，吉他谱用不到）；变音记号只有升/降/还原三种
 * （没有重升/重降，也没有休止符——休止符走 `rests.model` / `rests_above8.model`，
 * 需要先有休止符候选框，见文档「仍未做」）。
 */
enum class OmrSymbolType {
    /** 高音谱号（G 谱号）。 */
    G_CLEF,

    /** 低音谱号（F 谱号）。 */
    F_CLEF,

    /** 升号。 */
    SHARP,

    /** 降号。 */
    FLAT,

    /** 还原号。 */
    NATURAL,

    /** 几何上既不像谱号也不像变音记号，或模型没给出可映射的标签。 */
    UNKNOWN,
}

/**
 * 一个已归属到五线谱系统并被分类的符号。
 *
 * [prediction] 是 SVM 的原始判决（标签、得票、成对决策值）；几何上被直接判为
 * [OmrSymbolType.UNKNOWN] 的符号没有跑模型，[prediction] 为 null。
 */
data class OmrClassifiedSymbol(
    val placed: OmrPlacedBlob,
    val type: OmrSymbolType,
    val prediction: OmrSvmPrediction?,
) {
    val blob: OmrBlob get() = placed.blob
    val systemIndex: Int? get() = placed.systemIndex
    val staffStep: Int? get() = placed.staffStep
}

/**
 * 对 seg_net 的「谱号 / 调号 / 变音记号」通道做几何筛选 + SVM 分类
 * （T-0507 后处理：符号类别分类）。
 *
 * 规则照 oemer==0.1.8 的 `symbol_extraction.parse_clefs_keys`：
 * - 候选先由 [OmrSymbolAssigner] 归属到 [StaffKind.NOTATION] 系统并换算 `staffStep`，
 *   不在任何五线谱系统内容带内的候选（TAB 区、页边）直接跳过；
 * - `areaSizeRatio = 宽×高 / 行距²`；`areaSizeRatio > [clefSizeRatio]` 且填充率
 *   `< [maxClefFillRatio]` 判为**谱号候选**，送 `clef` 模型（gclef / fclef）；
 * - 否则若宽、高都大于 [minKeySizeInPitches] 个行距，判为**调号/变音记号候选**，
 *   送 `sfn` 模型（sharp / flat / natural）；
 * - 两者都不满足的候选保留在结果里、类型为 [OmrSymbolType.UNKNOWN]（不丢弃，也不送模型）。
 *
 * 这里只做**形状类别**：同一个 `SHARP` 既可能是调号里的升号，也可能是音符前的临时升号；
 * 「是调号还是临时记号」要靠它相对小节/符头的位置在后续（临时记号落位 / 调号拼装）里决定。
 *
 * 模型由调用方提供（权重不进仓库，见 `core/omr/models/FETCH.md` 与 `export_gsvm.py`）：
 * `clef` 模型必须含 `gclef`、`fclef`；`sfn` 模型必须含 `sharp`、`flat`、`natural`，
 * 否则构造时即失败。裁剪区域由 blob 包围盒在该通道的类别图上取二值 mask 得到
 * （见 [OmrGlyphClassifier]）。
 */
class OmrSymbolClassifier(
    val clefModel: OmrSvmModel,
    val sfnModel: OmrSvmModel,
    val clefSizeRatio: Double = 3.5,
    val maxClefFillRatio: Double = 0.45,
    val minKeySizeInPitches: Double = 0.5,
    private val assigner: OmrSymbolAssigner = OmrSymbolAssigner(),
) {
    init {
        require(clefSizeRatio > 0.0) { "clefSizeRatio 必须为正：$clefSizeRatio" }
        require(maxClefFillRatio in 0.0..1.0) { "maxClefFillRatio 须在 [0, 1]：$maxClefFillRatio" }
        require(minKeySizeInPitches >= 0.0) { "minKeySizeInPitches 不能为负：$minKeySizeInPitches" }
        require("gclef" in clefModel.classNames && "fclef" in clefModel.classNames) {
            "clef 模型缺少 gclef/fclef 类别：${clefModel.classNames}"
        }
        require("sharp" in sfnModel.classNames && "flat" in sfnModel.classNames && "natural" in sfnModel.classNames) {
            "sfn 模型缺少 sharp/flat/natural 类别：${sfnModel.classNames}"
        }
    }

    private val clefClassifier = OmrGlyphClassifier(clefModel)
    private val sfnClassifier = OmrGlyphClassifier(sfnModel)

    fun classify(
        seg: SegShapes,
        layout: PageLayout,
        classMap: OmrClassMap,
    ): List<OmrClassifiedSymbol> {
        val placed = assigner.assign(seg.clefsKeysAccidentals, layout)
        val systemsByIndex = layout.systems.associateBy { it.index }
        val result = ArrayList<OmrClassifiedSymbol>()
        for (item in placed) {
            val systemIndex = item.systemIndex ?: continue
            if (item.staffStep == null) continue
            val system = systemsByIndex[systemIndex] ?: continue
            if (system.kind != StaffKind.NOTATION) continue
            val pitch = system.linePitchPx
            require(pitch > 0.0) { "系统 #${system.index} 的行距必须为正：$pitch" }
            val blob = item.blob
            val widthPitches = blob.width / pitch
            val heightPitches = blob.height / pitch
            val areaSizeRatio = widthPitches * heightPitches
            if (areaSizeRatio > clefSizeRatio && blob.fillRatio < maxClefFillRatio) {
                val prediction = clefClassifier.predict(classMap, blob)
                result += OmrClassifiedSymbol(item, mapClef(prediction.label), prediction)
            } else if (widthPitches > minKeySizeInPitches && heightPitches > minKeySizeInPitches) {
                val prediction = sfnClassifier.predict(classMap, blob)
                result += OmrClassifiedSymbol(item, mapSfn(prediction.label), prediction)
            } else {
                result += OmrClassifiedSymbol(item, OmrSymbolType.UNKNOWN, null)
            }
        }
        return result
    }

    private fun mapClef(label: String): OmrSymbolType = when (label) {
        "gclef" -> OmrSymbolType.G_CLEF
        "fclef" -> OmrSymbolType.F_CLEF
        else -> OmrSymbolType.UNKNOWN
    }

    private fun mapSfn(label: String): OmrSymbolType = when (label) {
        "sharp" -> OmrSymbolType.SHARP
        "flat" -> OmrSymbolType.FLAT
        "natural" -> OmrSymbolType.NATURAL
        else -> OmrSymbolType.UNKNOWN
    }
}
