package com.guitarscore.core.layout

import com.guitarscore.contract.RasgueadoTechnique
import com.guitarscore.contract.TremoloTechnique
import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.Techniques
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 右手 pima 的显示密度：正常音不显示，难处/技法才显示。 */
class PimaLabelPolicyTest {

    private fun pimaEvent(
        finger: String?,
        string: Int?,
        techniques: Techniques? = null,
    ) = event(
        noteId = "n",
        measureIndex = 0,
        onset = 0,
        midi = 60,
        stringId = string,
        fret = 1,
        rightFinger = finger,
    ).copy(techniques = techniques)

    @Test
    fun common_pima_on_usual_strings_are_not_labelled() {
        assertFalse(PimaLabelPolicy.needsLabel(pimaEvent("p", 6)))
        assertFalse(PimaLabelPolicy.needsLabel(pimaEvent("i", 3)))
        assertFalse(PimaLabelPolicy.needsLabel(pimaEvent("m", 2)))
        assertFalse(PimaLabelPolicy.needsLabel(pimaEvent("a", 1)))
    }

    @Test
    fun unusual_finger_string_combinations_are_labelled() {
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("p", 1)), "拇指上高音弦")
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("p", 3)), "拇指上第 3 弦")
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("a", 4)), "无名指上低音弦")
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("a", 6)), "无名指上第 6 弦")
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("i", 6)), "食指上第 6 弦")
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("m", 6)), "中指上第 6 弦")
        assertFalse(PimaLabelPolicy.needsLabel(pimaEvent("i", 5)), "食指上第 5 弦仍算常规")
        assertFalse(PimaLabelPolicy.needsLabel(pimaEvent("m", 5)), "中指上第 5 弦仍算常规")
    }

    @Test
    fun right_hand_techniques_always_keep_their_pima_hint() {
        assertTrue(
            PimaLabelPolicy.needsLabel(
                pimaEvent("a", 1, Techniques(null, TremoloTechnique("pami", 4), null, null, null, null, null)),
            ),
        )
        assertTrue(
            PimaLabelPolicy.needsLabel(
                pimaEvent("a", 1, Techniques(null, null, null, null, RasgueadoTechnique("a"), null, null)),
            ),
        )
        assertTrue(
            PimaLabelPolicy.needsLabel(
                pimaEvent(
                    "i", 1,
                    Techniques(null, null, null, null, null, null, null).copy(
                        harmonic = HarmonicTechnique(HarmonicKind.ARTIFICIAL, null, 12, 12),
                    ),
                ),
            ),
        )
    }

    @Test
    fun missing_or_unusual_assignment_is_shown_conservatively() {
        assertFalse(PimaLabelPolicy.needsLabel(pimaEvent(null, 2)))
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("p", null)))
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("x", 2)))
        assertTrue(PimaLabelPolicy.needsLabel(pimaEvent("p", 9)))
    }
}
