package com.guitarscore.app.metronome

/**
 * R37：节拍器的「常用速度」与完整拍号入口。
 *
 * 常用速度不是限定考试曲目，只做一键落点；20..300 的滑条仍可到达任意 BPM。
 * 拍号拆成常用与更多两组，两组合起来必须正好覆盖规格允许的 1..16。
 */
val METRONOME_COMMON_TEMPOS: List<Int> = listOf(60, 72, 84, 96, 108, 120, 132, 144)

val METRONOME_COMMON_BEATS: List<Int> = listOf(2, 3, 4, 5, 6, 8, 12)

val METRONOME_MORE_BEATS: List<Int> =
    (1..MetronomeSpec.MAX_BEATS_PER_BAR).filterNot { it in METRONOME_COMMON_BEATS }

/**
 * 节拍器配置的本机持久化文本。
 *
 * 这只是一条跨重启偏好，不是乐谱数据；版本前缀与严格字段校验让旧版或损坏的值回退到
 * 产品默认，不让 App 在启动时崩掉。格式：
 * `GS-METRO-v1;bpm=96;beats=3;subdivision=2;accent=1`。
 */
private const val METRONOME_PREF_PREFIX: String = "GS-METRO-v1"

fun encodeMetronomeSpec(spec: MetronomeSpec): String =
    "$METRONOME_PREF_PREFIX;bpm=${spec.bpm};beats=${spec.beatsPerBar};" +
        "subdivision=${spec.subdivision};accent=${if (spec.accentFirstBeat) 1 else 0}"

/**
 * 读回上次保存的节拍器配置。没有保存过 / 版本不认识 / 字段缺失 / 数值越界 /
 * 重复字段都返回 null，由调用方回退到 [MetronomeSpec] 默认值。
 */
fun decodeMetronomeSpec(encoded: String?): MetronomeSpec? {
    if (encoded.isNullOrBlank()) return null
    val parts = encoded.split(';')
    if (parts.firstOrNull() != METRONOME_PREF_PREFIX || parts.size != 5) return null
    val fields = HashMap<String, String>()
    for (part in parts.drop(1)) {
        val eq = part.indexOf('=')
        if (eq <= 0) return null
        val key = part.substring(0, eq)
        if (key in fields) return null
        fields[key] = part.substring(eq + 1)
    }
    if (fields.keys != setOf("bpm", "beats", "subdivision", "accent")) return null
    val bpm = fields["bpm"]?.toIntOrNull() ?: return null
    val beats = fields["beats"]?.toIntOrNull() ?: return null
    val subdivision = fields["subdivision"]?.toIntOrNull() ?: return null
    val accent = when (fields["accent"]) {
        "1" -> true
        "0" -> false
        else -> return null
    }
    return runCatching {
        MetronomeSpec(
            bpm = bpm,
            beatsPerBar = beats,
            subdivision = subdivision,
            accentFirstBeat = accent,
        )
    }.getOrNull()
}
