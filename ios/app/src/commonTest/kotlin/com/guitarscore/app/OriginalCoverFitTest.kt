package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** R8：原谱卡首页等比适配 3:4 卡面，不裁切；无效输入不画。 */
class OriginalCoverFitTest {
    @Test
    fun portraitPageFillsHeightAndCentersHorizontally() {
        assertEquals(
            OriginalCoverFit(left = 50, top = 0, width = 200, height = 400),
            originalCoverFit(containerWidth = 300f, containerHeight = 400f, imageWidth = 100, imageHeight = 200),
        )
    }

    @Test
    fun landscapePageFillsWidthAndCentersVertically() {
        assertEquals(
            OriginalCoverFit(left = 0, top = 125, width = 300, height = 150),
            originalCoverFit(containerWidth = 300f, containerHeight = 400f, imageWidth = 1000, imageHeight = 500),
        )
    }

    @Test
    fun degenerateSizesProduceNoRect() {
        assertNull(originalCoverFit(0f, 400f, 100, 200))
        assertNull(originalCoverFit(300f, 400f, 0, 200))
    }
}
