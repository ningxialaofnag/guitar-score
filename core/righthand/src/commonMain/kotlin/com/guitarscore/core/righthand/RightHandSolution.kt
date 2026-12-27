package com.guitarscore.core.righthand

/**
 * 一个音的右手分配结果。
 *
 * @property noteId 契约 `note_id`。
 * @property linearIndex 契约 `linear_index`。
 * @property stringNumber 弦号（来自左手结果）。
 * @property fret 品位（来自左手结果）。
 * @property finger 分到的手指；`null` 表示**不需要右手拨**（连音目标/延音终点），
 *   这类音不会进 [RightHandAssigner] 的输入。算法输出里本字段永远非 null。
 * @property strokeIndex 所属事件下标。
 * @property noteIndex 在事件内的下标（按弦号降序）。
 */
data class RightHandAssignment(
    val noteId: String,
    val linearIndex: Int,
    val stringNumber: Int,
    val fret: Int,
    val finger: RightHandFinger?,
    val strokeIndex: Int,
    val noteIndex: Int,
) {

    init {
        require(noteId.isNotBlank()) { "note_id 不能为空" }
        require(linearIndex >= 0) { "linear_index 不能为负：$linearIndex" }
        require(stringNumber in 1..6) { "弦号必须在 1..6：$stringNumber" }
        require(fret in 0..19) { "品位必须在 0..19：$fret" }
        require(strokeIndex >= 0) { "strokeIndex 不能为负：$strokeIndex" }
        require(noteIndex >= 0) { "noteIndex 不能为负：$noteIndex" }
    }

    /** 契约 `right_finger` 的字符串值。 */
    val wire: String? get() = finger?.wire
}

/**
 * 一个事件的分配结果与解释。
 *
 * @property strokeIndex 事件下标。
 * @property onsetMs 起始毫秒。
 * @property measureIndex 谱面小节下标。
 * @property fingers 音 id → 手指；顺序与 `RightHandStroke.notes` 一致（用 [LinkedHashMap]）。
 * @property cost 本事件的六项代价（原始值）。
 * @property costTotal 本事件加权后的代价（0..1）。
 * @property cumulativeCost 到本事件为止的累计加权代价。
 * @property tremoloSegmentIndex 本事件是否是轮指段的旋律音；不是为 null。
 * @property explanation 一句话解释「为什么这么分」。
 */
data class RightHandStrokeResult(
    val strokeIndex: Int,
    val onsetMs: Double,
    val measureIndex: Int,
    val fingers: Map<String, RightHandFinger>,
    val cost: RightHandCost,
    val costTotal: Double,
    val cumulativeCost: Double,
    val tremoloSegmentIndex: Int?,
    val explanation: String,
)

/**
 * 右手分配的统计字段，用于报告与回归（不进契约）。
 *
 * @property strokeCount 事件数（需要拨弦的同时发声组）。
 * @property chordCount 和弦事件数（两个音以上）。
 * @property noteCount 需要右手拨的音数。
 * @property alternationCount 同一根弦上连续两个音**换了手指**的处数。
 * @property sameFingerRepeatCount 同一根弦上连续两个音**没换手指**的处数。
 * @property samePitchRepeatCount 其中「同一个音重复」的处数（同音重复）。
 * @property bassThumbCount 低音弦（4–6）由 p 拨的音数。
 * @property bassNoteCount 低音弦上的音数。
 * @property tremoloSegmentCount 识别出的轮指段数。
 * @property tremoloNoteCount 轮指段里被拨的旋律音数。
 * @property maxFingerTravelStrings 六项里出现过的最大「同一手指跨弦」弦数差。
 */
data class RightHandStats(
    val strokeCount: Int,
    val chordCount: Int,
    val noteCount: Int,
    val alternationCount: Int,
    val sameFingerRepeatCount: Int,
    val samePitchRepeatCount: Int,
    val bassThumbCount: Int,
    val bassNoteCount: Int,
    val tremoloSegmentCount: Int,
    val tremoloNoteCount: Int,
    val maxFingerTravelStrings: Int,
) {

    /** 低音弦由拇指承担的比例；没有低音音时为 0。 */
    val bassThumbRatio: Double
        get() = if (bassNoteCount == 0) 0.0 else bassThumbCount.toDouble() / bassNoteCount

    /** 同弦连续处数（含交替与连击）。 */
    val sameStringPairCount: Int get() = alternationCount + sameFingerRepeatCount
}

/**
 * 右手分配发现的违规（不影响算法继续产出，但必须让调用方看见）。
 *
 * 错误码是稳定字符串，UI/工具按码分支，不解析 message（与契约错误模型同口径）。
 */
data class RightHandViolation(
    val code: String,
    val message: String,
    val noteId: String? = null,
    val strokeIndex: Int? = null,
) {

    companion object {

        /** 一个事件里超过 4 个需要拨的音；契约 H13 只允许 4 个。 */
        const val TOO_MANY_NOTES: String = "TOO_MANY_NOTES"

        /** 手指不够分（超过 4 个音且无法两两不同）。 */
        const val NO_VALID_ASSIGNMENT: String = "NO_VALID_ASSIGNMENT"

        /** 锁定/保留的手指与和弦内其它手指冲突，只能忽略锁定值。 */
        const val PINNED_FINGER_CONFLICT: String = "PINNED_FINGER_CONFLICT"

        /** 指定保留的右手手指不合法（不是 p/i/m/a）。 */
        const val INVALID_PINNED_FINGER: String = "INVALID_PINNED_FINGER"

        /** 同一事件里出现两个同弦音（物理不可能）。 */
        const val DUPLICATE_STRING_IN_STROKE: String = "DUPLICATE_STRING_IN_STROKE"

        /** 左手的连音/延音目标被要求拨弦（F-03 冲突）。 */
        const val SLUR_TARGET_MUST_BE_SILENT: String = "SLUR_TARGET_MUST_BE_SILENT"

        /** 非连音目标却没有右手手指（F-03 的另一半）。 */
        const val MISSING_RIGHT_FINGER: String = "MISSING_RIGHT_FINGER"

        /** 同一和弦里 i/m/a 重复（契约 H12）。 */
        const val DUPLICATE_FREE_FINGER: String = "DUPLICATE_FREE_FINGER"

        /** 同一根弦同一时刻既空弦发声又有按弦音（左右手冲突）。 */
        const val OPEN_STRING_CONFLICT: String = "OPEN_STRING_CONFLICT"
    }
}

/**
 * 一次右手分配的完整结果。
 *
 * @property assignments 逐音分配，顺序与输入事件、事件内音序一致。
 * @property strokes 逐事件结果（含代价与解释）。
 * @property tremoloSegments 识别出的轮指段。
 * @property totalCost 全曲加权总代价 = 各事件代价之和。
 * @property stats 统计字段。
 * @property violations 违规列表；空表示这次分配在契约与物理上都干净。
 * @property algoVersion 算法版本，供复现。
 * @property tempoBpm 本次计算用的速度（轮指判定依赖它，必须记录）。
 */
data class RightHandSolution(
    val assignments: List<RightHandAssignment>,
    val strokes: List<RightHandStrokeResult>,
    val tremoloSegments: List<TremoloSegment>,
    val totalCost: Double,
    val stats: RightHandStats,
    val violations: List<RightHandViolation>,
    val algoVersion: String,
    val tempoBpm: Double,
) {

    /** 音 id → 手指的快速索引。 */
    val fingerByNoteId: Map<String, RightHandFinger> =
        assignments.mapNotNull { assignment ->
            assignment.finger?.let { assignment.noteId to it }
        }.toMap()

    /** 取某个音的右手手指；没有分配返回 null。 */
    fun fingerOf(noteId: String): RightHandFinger? = fingerByNoteId[noteId]

    /** 是否存在 ERROR 级问题（目前所有违规都算需要处理）。 */
    val hasViolations: Boolean get() = violations.isNotEmpty()

    companion object {
        /** 本模块的算法版本，拼进契约 `algo_version`。 */
        const val ALGO_VERSION: String = "righthand-dp/1.0.0"
    }
}
