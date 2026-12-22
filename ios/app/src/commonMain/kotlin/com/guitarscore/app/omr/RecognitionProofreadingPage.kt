package com.guitarscore.app.omr

import com.guitarscore.contract.OmrPageResult

/** 校对页承载的识别页。新识别结果经 [NewRecognitionAdapter] 填入这个既有结构。 */
data class RecognitionProofreadingPage(val page: OmrPageResult)
