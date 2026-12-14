package com.guitarscore.core.semantic

/**
 * 稳定的乐理问题码。
 *
 * 消费方按 [com.guitarscore.contract.Issue.code] 分支，不解析 message——与
 * `contracts/errors.md` 的错误码纪律一致。新增码必须在这里登记，避免字符串散落。
 */
object IssueCodes {
    // 调号（R1）
    const val KEY_SIGNATURE_OUT_OF_RANGE = "KEY_SIGNATURE_OUT_OF_RANGE"
    const val KEY_SIGNATURE_MEASURE_INVALID = "KEY_SIGNATURE_MEASURE_INVALID"
    const val KEY_SIGNATURE_DUPLICATE = "KEY_SIGNATURE_DUPLICATE"
    const val KEY_SIGNATURE_OUT_OF_ORDER = "KEY_SIGNATURE_OUT_OF_ORDER"

    // 小节结构
    const val MEASURE_INDEX_NOT_CONTIGUOUS = "MEASURE_INDEX_NOT_CONTIGUOUS"
    const val EVENT_MEASURE_MISMATCH = "EVENT_MEASURE_MISMATCH"
    const val MEASURE_DURATION_MISMATCH = "MEASURE_DURATION_MISMATCH"
    const val MEASURE_CONTENT_OVERFLOW = "MEASURE_CONTENT_OVERFLOW"
    const val TIME_SIGNATURE_OUT_OF_RANGE = "TIME_SIGNATURE_OUT_OF_RANGE"
    const val TIME_SIGNATURE_INVALID = "TIME_SIGNATURE_INVALID"

    // 反复
    const val REPEAT_OUT_OF_BOUNDS = "REPEAT_OUT_OF_BOUNDS"
    const val REPEAT_INVALID_RANGE = "REPEAT_INVALID_RANGE"
    const val REPEAT_INVALID_TIMES = "REPEAT_INVALID_TIMES"
    const val REPEAT_DUPLICATE = "REPEAT_DUPLICATE"
    const val REPEAT_OVERLAP = "REPEAT_OVERLAP"

    // 一二房
    const val VOLTA_OUT_OF_BOUNDS = "VOLTA_OUT_OF_BOUNDS"
    const val VOLTA_INVALID_RANGE = "VOLTA_INVALID_RANGE"
    const val VOLTA_OUTSIDE_REPEAT = "VOLTA_OUTSIDE_REPEAT"
    const val VOLTA_OVERLAP = "VOLTA_OVERLAP"
    const val VOLTA_PASS_OUT_OF_RANGE = "VOLTA_PASS_OUT_OF_RANGE"
    const val VOLTA_PASS_MISSING = "VOLTA_PASS_MISSING"

    // 跳转
    const val JUMP_SOURCE_MISSING = "JUMP_SOURCE_MISSING"
    const val JUMP_TARGET_MISSING = "JUMP_TARGET_MISSING"
    const val JUMP_TARGET_IS_SOURCE = "JUMP_TARGET_IS_SOURCE"
    const val JUMP_NO_TERMINATION = "JUMP_NO_TERMINATION"
    const val JUMP_TO_CODA_MISSING = "JUMP_TO_CODA_MISSING"
    const val TO_CODA_TARGET_MISSING = "TO_CODA_TARGET_MISSING"
    const val TO_CODA_UNREACHABLE = "TO_CODA_UNREACHABLE"
    const val FINE_UNREACHABLE = "FINE_UNREACHABLE"
    const val FINE_TARGET_MISSING = "FINE_TARGET_MISSING"
    const val CODA_TARGET_MISSING = "CODA_TARGET_MISSING"

    // 变音作用域（R1–R7）
    const val ACCIDENTAL_ALTER_MISMATCH = "ACCIDENTAL_ALTER_MISMATCH"
    const val ACCIDENTAL_REQUIRED = "ACCIDENTAL_REQUIRED"
    const val ACCIDENTAL_REDUNDANT = "ACCIDENTAL_REDUNDANT"
    const val ALTER_OUT_OF_RANGE = "ALTER_OUT_OF_RANGE"
    const val REST_HAS_SPELLING = "REST_HAS_SPELLING"

    // 延音线（F-03）
    const val TIE_UNSTARTED = "TIE_UNSTARTED"
    const val TIE_UNTERMINATED = "TIE_UNTERMINATED"
    const val TIE_CHAIN_BROKEN = "TIE_CHAIN_BROKEN"
    const val TIE_PITCH_MISMATCH = "TIE_PITCH_MISMATCH"
    const val TIE_SPELLING_MISMATCH = "TIE_SPELLING_MISMATCH"
    const val TIE_STOP_RIGHT_FINGER_NOT_NULL = "TIE_STOP_RIGHT_FINGER_NOT_NULL"
    const val TIE_STATE_EMPTY = "TIE_STATE_EMPTY"

    // 连音线（F-03）
    const val SLUR_NOTE_NOT_FOUND = "SLUR_NOTE_NOT_FOUND"
    const val SLUR_NOT_DECLARED = "SLUR_NOT_DECLARED"
    const val SLUR_PITCH_SAME = "SLUR_PITCH_SAME"
    const val SLUR_ORDER = "SLUR_ORDER"
    const val SLUR_TARGET_RIGHT_FINGER_NOT_NULL = "SLUR_TARGET_RIGHT_FINGER_NOT_NULL"
    const val SLUR_STRING_MISMATCH = "SLUR_STRING_MISMATCH"
    const val SLUR_SLIDE_FRET_SAME = "SLUR_SLIDE_FRET_SAME"

    // 指法字段范围与同弦冲突
    const val STRING_OUT_OF_RANGE = "STRING_OUT_OF_RANGE"
    const val FRET_OUT_OF_RANGE = "FRET_OUT_OF_RANGE"
    const val LEFT_FINGER_OUT_OF_RANGE = "LEFT_FINGER_OUT_OF_RANGE"
    const val RIGHT_FINGER_INVALID = "RIGHT_FINGER_INVALID"
    const val STRING_FRET_CONFLICT = "STRING_FRET_CONFLICT"

    // 事件自身
    const val REST_HAS_PITCH = "REST_HAS_PITCH"
    const val GRACE_HAS_DURATION = "GRACE_HAS_DURATION"

    /**
     * 变音管线（R1–R7）产出的问题码：调号自身的问题、临时记号与作用域不符、
     * 缺记号/多记号、alter 越界、休止符带拼写、延音线两端拼写不同。
     *
     * `Semantics.resolveAccidentals` 的 `issues` **就是** `validate` 里这组码的条目，
     * 同序、逐字段相同（`resolveAccidentals` 的实现按本集合过滤 `validate` 的输出，
     * 因此两者不可能不一致）。消费方需要“值 + 问题”时一次调用即可；需要全量问题时
     * 用 `validate`。
     *
     * [TIE_SPELLING_MISMATCH] 由延音线检查产出，但判的是拼写（F♯→G♭ 这类异名同音），
     * 属于同一条变音管线，所以一并登记。
     */
    val ACCIDENTAL_PIPELINE_CODES: Set<String> = setOf(
        KEY_SIGNATURE_OUT_OF_RANGE,
        KEY_SIGNATURE_MEASURE_INVALID,
        KEY_SIGNATURE_DUPLICATE,
        KEY_SIGNATURE_OUT_OF_ORDER,
        ACCIDENTAL_ALTER_MISMATCH,
        ACCIDENTAL_REQUIRED,
        ACCIDENTAL_REDUNDANT,
        ALTER_OUT_OF_RANGE,
        REST_HAS_SPELLING,
        TIE_SPELLING_MISMATCH,
    )
}
