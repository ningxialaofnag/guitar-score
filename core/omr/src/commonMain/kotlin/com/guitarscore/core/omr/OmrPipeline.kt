package com.guitarscore.core.omr

import kotlin.math.roundToInt

/**
 * 一页五线谱的整条识别结果（T-0507 整页管线）。
 *
 * - [sourceLayout]：**原图坐标**的版面切分，含五线谱、TAB 与 UNKNOWN 系统，用来告诉调用方
 *   哪些内容被跳过（TAB 不参与识别，六线谱只由算法生成，见详细方案 v1.3 §6.3.1）。
 * - [layout]：模型页面坐标（与两个类别图同一坐标系）的版面切分，只含实际送进五线谱管线的系统。
 * - [unetShapes]/[segShapes]：unet_big（谱线/符号）与 seg_net（符干-休止符-小节线/符头/
 *   谱号-调号-临时记号）的连通域候选。
 * - [barlines]/[measures]：小节线检测与小节映射。
 * - [notes]：带小节号、书写音高与发声音高的音符（已含谱号、调号、临时记号作用域）。
 * - [rhythms]：与 [notes] 同顺序、同数量的符头空心/实心、符干与基础时值。
 * - [rests]：休止符（需要构造时注入 [OmrRestDetector]；未注入为空）。
 * - [symbols]/[symbolReading]：谱号/调号/临时记号的形状分类与落位（需要注入
 *   [OmrSymbolClassifier]；未注入为空 / null）。
 * - [fingerings]：手写圈号指法（①–④）候选（需要注入 [OmrFingeringDetector]；未注入为空），
 *   已按同系统、水平最近挂到 [notes] 下标；它只是候选，不直接决定弦/品。
 * - [circledStringNumbers]：圈内 5–6 的弦号候选（同一 [OmrFingeringDetector]；未注入为空），
 *   与 [fingerings] 一次扫描产出；5–6 不可能是左手指，所以单独成通道，同样是候选。
 * - [rightHandFingerings]：谱表外的右手字母 p/i/m/a 候选（需要注入
 *   [OmrRightHandFingeringDetector]；未注入为空），已按横向最近挂到 [notes] 下标；同样是候选，
 *   不写入音符，也不区分「指法 p」与「力度记号 p」。
 * - [uncircledFingers]：谱表外的未圈数字 0–4 左手手指候选（需要注入
 *   [OmrUncircledFingerDetector]；未注入为空），已按横向最近挂到 [notes] 下标；同样是候选，
 *   不写入音符（0 在契约里对应 `left_finger = null` 的空弦）。
 * - [warnings]：版面与管线的降级说明（例如跳过的 TAB 系统不参与识别）。
 *
 * 识别范围**只有五线谱**：六线谱只由指法算法生成，不识别、不采用原图 TAB（详细方案 v1.3 §6.3.1）。
 */
data class OmrPageReading(
    val sourceLayout: PageLayout,
    val layout: PageLayout,
    val unetShapes: UnetShapes,
    val segShapes: SegShapes,
    val barlines: List<OmrBarline>,
    val measures: OmrMeasureMap,
    val notes: List<OmrNotatedNote>,
    val rhythms: List<OmrNoteRhythm>,
    val rests: List<OmrRest>,
    val symbols: List<OmrClassifiedSymbol>,
    val symbolReading: OmrNotationSymbolReading?,
    val warnings: List<String>,
    val fingerings: List<OmrFingering> = emptyList(),
    val circledStringNumbers: List<OmrCircledStringNumber> = emptyList(),
    val rightHandFingerings: List<OmrRightHandFingering> = emptyList(),
    val uncircledFingers: List<OmrUncircledFinger> = emptyList(),
    /**
     * 整页去倾斜估计出的内容倾斜角（度；正数=内容向右下斜，顺时针）。
     * 默认链路下 [recognize] 先校正再切版，因此 [sourceLayout]/[layout] 都在这张**校正后**的
     * 坐标系里（宽高与原图相同）；未注入去倾斜器或 [deskewApplied] 为 false 时为 0.0。
     */
    val skewAngleDegrees: Double = 0.0,
    /** 本次识别是否真的重采样校正过（角度低于阈值/估计不可靠时为 false，不重采样）。 */
    val deskewApplied: Boolean = false,
)

/**
 * 整页识别编排（T-0507）：把此前各批部件串成「一页灰度图 → [OmrPageReading]」。
 *
 * 流程：
 * 0. 默认先做全局去倾斜（[deskewer]，可传 null 关闭）：角度 ≥ 0.1° 才双线性旋转重采样，
 *    平直页不重采样直接进后续步骤；[OmrPageReading.skewAngleDegrees]/[deskewApplied]
 *    记录这次估计与是否校正，后续所有坐标都在校正后的页面上；
 * 1. 原图版面切分（[detectPageLayout]）；把非五线谱系统（TAB/UNKNOWN）的带涂白
 *    （[notationOnlyPage]），保证 oemer 模型只吃五线谱，原图 TAB 不被当成低音谱表，
 *    也不被识别为任何乐谱结果；
 * 2. 两个注入的 [OmrInference] 分别跑 unet_big 与 seg_net（同一张涂白后页面）；两个类别图
 *    必须同尺寸，否则显式报错而不是错位叠加；
 * 3. 用 unet 的 [OmrPreprocessor.preparePage] 得到与类别图同坐标系的页面并再次切版
 *    （[layout]）；这一次的版面坐标才与类别图/连通域一致；
 * 4. 后处理（[postprocess]）：连通域提取 → 符头归属 → 可选符号分类与落位 → 读音
 *    （小节线/小节/音高/临时记号作用域）→ 节奏 → 可选休止符。
 *
 * 未注入 [OmrSymbolClassifier]/[OmrRestDetector] 时对应结果为空，其余阶段照常执行；
 * 这便于平台侧先接上模型、随后再分发 GSVM 权重。模型会话本身仍由平台适配器实现，
 * `core` 不依赖 onnxruntime。
 */
class OmrPageRecognizer(
    private val unetInference: OmrInference,
    private val segInference: OmrInference,
    private val symbolClassifier: OmrSymbolClassifier? = null,
    private val restDetector: OmrRestDetector? = null,
    private val symbolInterpreter: OmrSymbolInterpreter = OmrSymbolInterpreter(),
    private val notationReader: OmrNotationReader = OmrNotationReader(),
    private val rhythmExtractor: OmrRhythmExtractor = OmrRhythmExtractor(),
    private val shapeExtractor: OmrShapeExtractor = OmrShapeExtractor(),
    private val noteAssigner: OmrNoteAssigner = OmrNoteAssigner(),
    private val fingeringDetector: OmrFingeringDetector? = null,
    private val rightHandFingeringDetector: OmrRightHandFingeringDetector? = null,
    private val uncircledFingerDetector: OmrUncircledFingerDetector? = null,
    /**
     * 去倾斜器；默认 [OmrDeskewer] 默认参数（±7°、阈值 0.1°）。传 null 关闭，
     * 等价于旧版行为（调用方若已经自行 deskew 过，务必传 null 避免二次旋转）。
     */
    private val deskewer: OmrDeskewer? = OmrDeskewer(),
) {
    init {
        require(unetInference.preprocessor.spec.outputChannels > OmrUnetChannel.SYMBOL) {
            "unet 推理输出的通道数须大于 ${OmrUnetChannel.SYMBOL}：${unetInference.preprocessor.spec.outputChannels}"
        }
        require(segInference.preprocessor.spec.outputChannels > OmrSegChannel.CLEF_KEY_ACCIDENTAL) {
            "seg 推理输出的通道数须大于 ${OmrSegChannel.CLEF_KEY_ACCIDENTAL}：${segInference.preprocessor.spec.outputChannels}"
        }
    }

    /** 对一页灰度图跑完整识别。取消/超时由两个 [OmrInference] 的 [OmrRunOptions] 协作检查。 */
    fun recognize(image: GrayImage, options: OmrRunOptions? = null): OmrPageReading {
        require(image.width > 0 && image.height > 0) { "空图不能识别：${image.width}x${image.height}" }
        // 默认链路先去倾斜：通直页不重采样（applied=false 原图对象），倾斜页校正后所有坐标
        // 都落在这张同宽高、已回正的页面上。
        val skew = deskewer?.deskew(image)
        val page = skew?.image ?: image
        val sourceLayout = detectPageLayout(page)
        val notationPage = notationOnlyPage(page, sourceLayout)

        val unetMap = unetInference.infer(notationPage, options)
        val segMap = segInference.infer(notationPage, options)
        require(unetMap.width == segMap.width && unetMap.height == segMap.height) {
            "unet 与 seg 的类别图尺寸不一致：${unetMap.width}x${unetMap.height} vs ${segMap.width}x${segMap.height}" +
                "（两者的预处理缩放/补边参数必须一致）"
        }

        val modelPage = unetInference.preprocessor.preparePage(notationPage)
        val layout = detectPageLayout(modelPage)
        var reading = postprocess(layout, sourceLayout, unetMap, segMap)
        if (skew != null && skew.estimate.reliable) {
            val warnings = if (skew.applied) {
                reading.warnings + "页面倾斜 ${formatSkew(skew.estimate.angleDegrees)}° 已校正（双线性旋转，宽高不变）"
            } else {
                reading.warnings
            }
            reading = reading.copy(
                warnings = warnings,
                skewAngleDegrees = skew.estimate.angleDegrees,
                deskewApplied = skew.applied,
            )
        }
        val detector = fingeringDetector
        if (detector != null) {
            // 圈号检测吃 modelPage（与 layout/notes 同一坐标系），一次扫描同时产出
            // 左手 1–4 与弦号 5–6 两条通道，并把候选挂到最近音符下标。
            val circled = detector.detectCircledForReading(modelPage, layout, reading.notes)
            reading = reading.copy(
                fingerings = circled.fingerings,
                circledStringNumbers = circled.stringNumbers,
            )
        }
        val rightHandDetector = rightHandFingeringDetector
        if (rightHandDetector != null) {
            // 右手字母同样吃 modelPage；即使没有检测到音符也保留未匹配候选。
            reading = reading.copy(
                rightHandFingerings = rightHandDetector.detectForReading(modelPage, layout, reading.notes),
            )
        }
        val digitDetector = uncircledFingerDetector
        if (digitDetector != null) {
            // 未圈左手数字 0–4 同样吃 modelPage；只产出候选，不写入音符。
            reading = reading.copy(
                uncircledFingers = digitDetector.detectForReading(modelPage, layout, reading.notes),
            )
        }
        return reading
    }

    private fun formatSkew(angle: Double): String {
        val hundredths = (kotlin.math.abs(angle) * 100.0).roundToInt()
        val sign = if (angle < 0) "-" else ""
        return "$sign${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
    }

    /**
     * 后处理阶段：类别图与版面已经就绪时跳过推理直接得到识别结果。
     *
     * [layout] 必须与 [unetMap]/[segMap] 同坐标系（见 [recognize] 第 3 步）；
     * 便于平台侧分步、流式或复用缓存结果。
     *
     * 本方法拿不到原图，因此 [OmrPageReading.fingerings]、[OmrPageReading.rightHandFingerings] 与
     * [OmrPageReading.uncircledFingers] 恒为空；这些指法只在 [recognize] 里用 modelPage 检测。
     */
    fun postprocess(
        layout: PageLayout,
        sourceLayout: PageLayout,
        unetMap: OmrClassMap,
        segMap: OmrClassMap,
    ): OmrPageReading {
        require(unetMap.width == layout.pageWidth && unetMap.height == layout.pageHeight) {
            "unet 类别图 ${unetMap.width}x${unetMap.height} 与版面 ${layout.pageWidth}x${layout.pageHeight} 不一致"
        }
        require(segMap.width == layout.pageWidth && segMap.height == layout.pageHeight) {
            "seg 类别图 ${segMap.width}x${segMap.height} 与版面 ${layout.pageWidth}x${layout.pageHeight} 不一致"
        }
        require(unetMap.channels > OmrUnetChannel.SYMBOL) {
            "unet 类别图通道数不足：${unetMap.channels}"
        }
        require(segMap.channels > OmrSegChannel.CLEF_KEY_ACCIDENTAL) {
            "seg 类别图通道数不足：${segMap.channels}"
        }

        val unetShapes = shapeExtractor.extractUnet(unetMap)
        val segShapes = shapeExtractor.extractSeg(segMap)
        val noteheads = noteAssigner.assign(segShapes.noteheads, layout)

        val symbols = symbolClassifier?.classify(segShapes, layout, segMap).orEmpty()
        val symbolReading = if (symbolClassifier != null) {
            symbolInterpreter.interpret(symbols, layout, noteheads)
        } else {
            null
        }

        val notation = notationReader.read(
            layout = layout,
            noteheads = noteheads,
            seg = segShapes,
            readings = symbolReading?.readings.orEmpty(),
            accidentals = symbolReading?.accidentalsByNoteId.orEmpty(),
        )
        val rhythms = rhythmExtractor.extract(layout, noteheads, segShapes)
        val rests = restDetector
            ?.detect(segShapes, layout, noteheads, segMap, symbolClassMap = unetMap)
            .orEmpty()

        val warnings = ArrayList<String>()
        warnings += sourceLayout.warnings
        warnings += layout.warnings
        val skippedTabs = sourceLayout.tabSystems()
        if (skippedTabs.isNotEmpty()) {
            warnings += "TAB 系统 ${skippedTabs.size} 个未参与识别（六线谱只由算法生成，不识别原图 TAB）"
        }
        return OmrPageReading(
            sourceLayout = sourceLayout,
            layout = layout,
            unetShapes = unetShapes,
            segShapes = segShapes,
            barlines = notation.barlines,
            measures = notation.measures,
            notes = notation.notes,
            rhythms = rhythms,
            rests = rests,
            symbols = symbols,
            symbolReading = symbolReading,
            warnings = warnings,
        )
    }
}
