package com.guitarscore.core.layout

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 品位数字例外判定（路线 §6.4 / F-D3，ADR-044）。
 *
 * 判定式是 `fret != position + left_finger − 1`；这里逐条钉住路线列的三类例外与
 * 「空弦不标」「指法缺失保守标」两条例外口径。
 */
class FretLabelPolicyTest {

    @Test
    fun natural_one_finger_per_fret_positions_do_not_need_a_label() {
        // 把位 3：食指 3、中指 4、无名指 5、小指 6 —— 都能由把位 + 圈号推出。
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 3, position = 3, leftFinger = 1))
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 4, position = 3, leftFinger = 2))
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 5, position = 3, leftFinger = 3))
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 6, position = 3, leftFinger = 4))
    }

    @Test
    fun open_position_zero_is_normalised_to_physical_position_one() {
        // 契约 position=0（开放把位）与 1 同属第一把位（ADR-031）：把位号显示 I，
        // 所以公式必须用物理把位 max(1, position)。⓶ 按 1 品 / ⓷ 按 2 品在「I」下
        // 不是自然落点（I+②−1=2），必须标品位数字，否则读者会推出高 1 品的错音。
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 1, position = 0, leftFinger = 2))
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 2, position = 0, leftFinger = 3))
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 3, position = 0, leftFinger = 4))
        // 同一物理把位写成 1 时判定相同（position 0/1 没有语义分叉）。
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 1, position = 1, leftFinger = 2))
        // 第一把位的自然落点照旧不标：①→1 品、②→2 品。
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 1, position = 1, leftFinger = 1))
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 2, position = 1, leftFinger = 2))
    }

    @Test
    fun stretch_hand_shape_needs_a_label() {
        // 路线例子：食指按第 5 品、无名指按第 8 品（跳过 6、7 品）。
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 8, position = 5, leftFinger = 3))
        // 1 品把位里小指伸到 5 品。
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 5, position = 1, leftFinger = 4))
    }

    @Test
    fun barre_with_a_special_finger_needs_a_label_on_the_extension_note() {
        // 路线例子：食指横按第 3 品、小指伸到第 7 品（3 + 4 − 1 = 6 ≠ 7）。
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 7, position = 3, leftFinger = 4))
        // 横按本身（食指按在把位品）能由把位 + ① 推出，不标。
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 3, position = 3, leftFinger = 1))
    }

    @Test
    fun held_or_unsynced_finger_placement_needs_a_label() {
        // 保留音手指相对当前把位不再满足一品一指：把位 4、中指却按 6 品。
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 6, position = 4, leftFinger = 2))
        // 同一音位但按自然落点（4 + 2 − 1 = 5）时仍不需要标。
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 5, position = 4, leftFinger = 2))
    }

    @Test
    fun open_strings_are_never_labelled() {
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 0, position = 0, leftFinger = null))
        assertFalse(FretLabelPolicy.needsFretLabel(fret = 0, position = 5, leftFinger = 3))
        assertFalse(FretLabelPolicy.needsFretLabel(fret = null, position = 5, leftFinger = 3))
    }

    @Test
    fun missing_fingering_is_conservatively_labelled() {
        // 没有指法结果就没有 position：不能把「不知道」当成「能推出来」。
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 5, position = null, leftFinger = 3))
        assertTrue(FretLabelPolicy.needsFretLabel(fret = 5, position = 3, leftFinger = null))
    }
}
