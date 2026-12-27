package com.guitarscore.app.omr

/**
 * 校对页原图的缩放档位。放大只改变显示与点击坐标换算，不改识别结果。
 *
 * 档位落在 1/1.5/2/3 倍：1 倍是整页适应窗口（与加缩放前的显示一致），
 * 2 倍及以上留给真实扫描页对照小音符/指法；3 倍是上限，再大只会更糊。
 */
internal val PROOFREADING_ZOOM_STEPS: List<Float> = listOf(1f, 1.5f, 2f, 3f)

internal object ProofreadingViewport {
    data class FitRect(val left: Float, val top: Float, val width: Float, val height: Float)

    /** 把原图等比居中放进画布；画布随缩放档位变大，所以放大后图也等比变大。 */
    fun fit(
        imageWidth: Int,
        imageHeight: Int,
        canvasWidth: Float,
        canvasHeight: Float,
    ): FitRect {
        if (imageWidth <= 0 || imageHeight <= 0 || canvasWidth <= 0f || canvasHeight <= 0f) {
            return FitRect(0f, 0f, 0f, 0f)
        }
        val scale = minOf(canvasWidth / imageWidth.toFloat(), canvasHeight / imageHeight.toFloat())
        val w = imageWidth * scale
        val h = imageHeight * scale
        return FitRect((canvasWidth - w) / 2f, (canvasHeight - h) / 2f, w, h)
    }

    /**
     * 画布上的点击位置（左上为原点，单位是画布像素）换成原图归一化坐标。
     * 放大后的画布只是更大，同样的图面位置仍得到同样的归一化坐标。
     */
    fun normalizeTap(
        imageWidth: Int,
        imageHeight: Int,
        canvasWidth: Float,
        canvasHeight: Float,
        x: Float,
        y: Float,
    ): Pair<Float, Float>? {
        val rect = fit(imageWidth, imageHeight, canvasWidth, canvasHeight)
        if (rect.width <= 0f || rect.height <= 0f) return null
        val nx = ((x - rect.left) / rect.width).coerceIn(0f, 1f)
        val ny = ((y - rect.top) / rect.height).coerceIn(0f, 1f)
        return nx to ny
    }
}
