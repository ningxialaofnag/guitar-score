package com.guitarscore.app

import com.guitarscore.contract.Tuning

/**
 * R76：曲谱顶栏的定弦摘要，全部来自该曲自己的 `Score.tuning`，不假定标准定弦。
 *
 * 六线谱左侧只标通用的 TAB；逐弦音名（E B G D A E）会误导 Drop D / DADGAD 等
 * 特殊定弦。这里把 1..6 弦实际空弦音写成「1=E 2=B …」放在曲名旁；八度省略
 * （常规吉他记法），升降号保留。排序固定按弦号 1→6，与输入 strings 的排列无关。
 */
internal fun tuningSummary(tuning: Tuning): String =
    tuning.strings.sortedBy { it.string_id }.joinToString(" ") { string ->
        val note = string.open_pitch_name.trim().dropLastWhile { it.isDigit() }
        "${string.string_id}=${note.ifEmpty { string.open_string_label.ifBlank { "?" } }}"
    }
