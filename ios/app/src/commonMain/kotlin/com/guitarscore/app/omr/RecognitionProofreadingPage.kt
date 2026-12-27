package com.guitarscore.app.omr

import com.guitarscore.app.BoundaryCurveHint
import com.guitarscore.contract.OmrPageResult

/** 校对页承载的识别页。新识别结果经 [NewRecognitionAdapter] 填入这个既有结构。 */
data class RecognitionProofreadingPage(
    val page: OmrPageResult,
    /**
     * D-053：仅本页首/末系统边界上有唯一像素与节奏证据的开口弧端点。它不进入冻结
     * OmrPageResult；同本相邻页配对成功后才由整本合并写入成对延音线。
     */
    val boundaryCurveHints: List<BoundaryCurveHint> = emptyList(),
)
