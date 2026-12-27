/*
 * Page-level prediction container (homr InputPredictions) for the homr port.
 * Original integration code in the AGPL homr package.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage

/**
 * InputPredictions equivalent: the preprocessed page and the five 0/1 masks at
 * the same resolution (after resize; see HomrPreprocess/HomrSegnet).
 */
class HomrInputPredictions(
    val preprocessed: GrayImage,
    val staff: GrayImage,
    val symbols: GrayImage,
    val stemsRests: GrayImage,
    val notehead: GrayImage,
    val clefsKeys: GrayImage,
) {
    val width: Int get() = preprocessed.width
    val height: Int get() = preprocessed.height

    companion object {
        fun fromMasks(preprocessed: GrayImage, masks: HomrSegnetMasks): HomrInputPredictions {
            require(preprocessed.width == masks.staff.width && preprocessed.height == masks.staff.height) {
                "preprocessed size ${preprocessed.width}x${preprocessed.height} != masks ${masks.staff.width}x${masks.staff.height}"
            }
            return HomrInputPredictions(
                preprocessed = preprocessed,
                staff = masks.staff,
                symbols = masks.symbols,
                stemsRests = masks.stemsRests,
                notehead = masks.notehead,
                clefsKeys = masks.clefsKeys,
            )
        }
    }
}
