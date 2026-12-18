package com.guitarscore.app.annotation

/**
 * R62：一次批注会话内的撤销 / 重做历史。
 *
 * 历史只由本次会话里真正做过的落笔、擦除产生。打开一份已经保存过笔迹的谱时历史为空，
 * 不能把重开后的「撤销」当成删掉旧笔——旧版没有会话快照时会退回 `undoOnPages`。
 * 撤销后可以重做；一旦有了新编辑，旧的重做分支就被丢掉。
 *
 * 快照只活在当前批注会话内（不进 `.msa`，也不跨重启）；最多各保留 [LIMIT] 份。
 */
data class AnnotationHistory(
    val undo: List<AnnotationDocument> = emptyList(),
    val redo: List<AnnotationDocument> = emptyList(),
) {
    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    /** 在把 [current] 改成新内容之前记一份旧文档；新编辑开启一条新分支。 */
    fun record(current: AnnotationDocument): AnnotationHistory =
        AnnotationHistory(
            undo = (undo + current).takeLast(LIMIT),
            redo = emptyList(),
        )

    /** 返回撤销前的文档和新的历史；没有本次会话的历史时返回 null，绝不回退删旧笔。 */
    fun undo(current: AnnotationDocument): AnnotationHistoryStep? =
        undo.lastOrNull()?.let { previous ->
            AnnotationHistoryStep(
                history = AnnotationHistory(
                    undo = undo.dropLast(1),
                    redo = (redo + current).takeLast(LIMIT),
                ),
                document = previous,
            )
        }

    /** 返回重做后的文档和新的历史；没有可重做的分支时返回 null。 */
    fun redo(current: AnnotationDocument): AnnotationHistoryStep? =
        redo.lastOrNull()?.let { next ->
            AnnotationHistoryStep(
                history = AnnotationHistory(
                    undo = (undo + current).takeLast(LIMIT),
                    redo = redo.dropLast(1),
                ),
                document = next,
            )
        }

    companion object {
        const val LIMIT = 64
    }
}

data class AnnotationHistoryStep(
    val history: AnnotationHistory,
    val document: AnnotationDocument,
)
