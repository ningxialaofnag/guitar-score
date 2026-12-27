package com.guitarscore.app.omr

import com.guitarscore.app.recognition.v21.V21NewRecognitionEngine

/**
 * 新识别引擎在真实产品入口上的边界。实现只返回新识别自己的结果（v2.1 LineResult 等），
 * 不得回读旧 `RecognitionOutcome`、旧草稿或旧 MusicXML。
 *
 * M1 先固定入口调用方向；实际宿主引擎由后续接入的真实新识别运行时安装。
 */
internal interface NewRecognitionEngine {
    suspend fun recognize(
        file: PickedRecognitionFile,
        pageIndex: Int,
        pageCount: Int,
        decoded: DecodedPageImage,
        onProgress: (String) -> Unit,
    ): NewRecognitionPageDraft
}

internal class NewRecognitionUnavailableException(
    message: String = "新识别引擎尚未接入当前构建；旧识别已停用，不会回退",
) : Exception(message)

internal class NewRecognitionFailedException(message: String) : Exception(message)

internal object NewRecognitionRuntime {
    private var engine: NewRecognitionEngine? = V21NewRecognitionEngine()

    /** 宿主装配层用；传入 null 只在测试清理时使用。 */
    fun install(engine: NewRecognitionEngine?) {
        this.engine = engine
    }

    suspend fun recognize(
        file: PickedRecognitionFile,
        pageIndex: Int,
        pageCount: Int,
        decoded: DecodedPageImage,
        onProgress: (String) -> Unit,
    ): NewRecognitionPageDraft {
        val installed = engine ?: throw NewRecognitionUnavailableException()
        return installed.recognize(file, pageIndex, pageCount, decoded, onProgress)
    }
}
