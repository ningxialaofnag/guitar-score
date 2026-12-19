package com.guitarscore.app.tuner

/**
 * R38/R94：调音器的本机偏好——参考音高（A4）、手动锁定的弦与常用定弦。
 *
 * 默认 A4 = 440 Hz、自动选弦。参考音高允许 415–466 Hz（从巴洛克音高标准到较高
 * 的演出标准），只影响目标频率与音分判断，不改采集分析窗；[lockedString] 为 null
 * 表示自动选弦，1..6 表示用户锁定对应编号的弦。调音时正在看一首特殊定弦的谱，
 * 以那首谱的定弦为准（见 [TunerPanel] 的 scoreTuning）；从这个入口手动选过的
 * 常用定弦才写回 [tuningId]，回到曲库顶栏的调音器也沿用。
 */
const val DEFAULT_TUNER_REFERENCE_A4_HZ: Int = 440
const val MIN_TUNER_REFERENCE_A4_HZ: Int = 415
const val MAX_TUNER_REFERENCE_A4_HZ: Int = 466

/** 参考音高的快捷落点：巴洛克 415、常见高标准 432、标准 440、合奏常用 442/444/466。 */
val TUNER_REFERENCE_PRESETS: List<Int> = listOf(415, 432, 440, 442, 444, 466)

data class TunerPreferences(
    val referenceA4Hz: Int = DEFAULT_TUNER_REFERENCE_A4_HZ,
    val lockedString: Int? = null,
    /** 本机记下的常用定弦（[TunerTuning.presets] 的 id）；旧偏好没有这项按标准。 */
    val tuningId: String = TunerTuning.Standard.id,
) {
    /** 只接受有效范围与 1..6 弦号；调用方传入的值来自解码或界面约束，这里再兜底。 */
    fun normalized(): TunerPreferences = TunerPreferences(
        referenceA4Hz = referenceA4Hz.coerceIn(
            MIN_TUNER_REFERENCE_A4_HZ,
            MAX_TUNER_REFERENCE_A4_HZ,
        ),
        lockedString = lockedString?.takeIf { it in 1..6 },
        tuningId = tuningId.takeIf { TunerTuning.preset(it) != null } ?: TunerTuning.Standard.id,
    )
}

private const val TUNER_PREF_PREFIX = "GS-TUNER-v1"

/**
 * 本机偏好的稳定文本：`GS-TUNER-v1;a4=442;lock=4`，lock=0 表示自动选弦。
 *
 * R94：自选过非标准定弦时再接一个可选字段 `;tuning=<id>`。标准定弦仍写旧的三段
 * 形式，旧备份、旧测试与阅读器无需迁移；旧版本读到带 `tuning=` 的新文本会拒绝这项，
 * 但不会丢掉其它设置。未知 id 不会被写出（[TunerPreferences.normalized] 回标准）。
 */
fun encodeTunerPreferences(preferences: TunerPreferences): String {
    val valid = preferences.normalized()
    val base = "$TUNER_PREF_PREFIX;a4=${valid.referenceA4Hz};lock=${valid.lockedString ?: 0}"
    return if (valid.tuningId == TunerTuning.Standard.id) base else "$base;tuning=${valid.tuningId}"
}

/**
 * 解码上次的调音器偏好。没保存过、版本不认识、字段缺失/重复/多出、数值越界
 * 都返回 null，让调用方回退默认（440 自动选弦），不让坏值卡死启动。
 */
fun decodeTunerPreferences(encoded: String?): TunerPreferences? {
    if (encoded.isNullOrBlank()) return null
    val parts = encoded.split(';')
    if (parts.firstOrNull() != TUNER_PREF_PREFIX || parts.size !in 3..4) return null
    val fields = HashMap<String, String>()
    for (part in parts.drop(1)) {
        val eq = part.indexOf('=')
        if (eq <= 0) return null
        val key = part.substring(0, eq)
        if (key in fields) return null
        fields[key] = part.substring(eq + 1)
    }
    if (fields.keys != setOf("a4", "lock") && fields.keys != setOf("a4", "lock", "tuning")) return null
    val a4 = fields["a4"]?.toIntOrNull() ?: return null
    val lock = fields["lock"]?.toIntOrNull() ?: return null
    if (a4 !in MIN_TUNER_REFERENCE_A4_HZ..MAX_TUNER_REFERENCE_A4_HZ) return null
    if (lock !in 0..6) return null
    val tuning = fields["tuning"]?.let { id ->
        TunerTuning.preset(id) ?: return null
    } ?: TunerTuning.Standard
    return TunerPreferences(
        referenceA4Hz = a4,
        lockedString = lock.takeIf { it > 0 },
        tuningId = tuning.id,
    )
}
