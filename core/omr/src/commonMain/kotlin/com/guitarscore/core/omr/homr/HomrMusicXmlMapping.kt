/*
 * Kotlin port of homr's MusicXML token tables.
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/music_xml/mapping.py` (ARTICULATIONS, BEAMS, BEAMS_PER_TYPE, DURATION_NAMES,
 * LIFT_TO_ALTER, ALTER_TO_ACCIDENTAL, BAR_STYLES).
 * Copyright (c) the homr contributors.
 *
 * This file is part of a derivative work of the homr Library and is licensed
 * under the GNU Affero General Public License v3.0 or later WITH the homr app
 * permission. See core/omr/LICENSE-HOMR.md and core/omr/LICENSE-AGPL-3.0.txt.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

internal val HOMR_DURATION_NAMES: Map<Int, String> = mapOf(
    0 to "breve",
    1 to "whole",
    2 to "half",
    4 to "quarter",
    8 to "eighth",
    16 to "16th",
    32 to "32nd",
    64 to "64th",
    128 to "128th",
)

internal val HOMR_BEAMS_TO_XML: Map<String, String> = mapOf(
    "beamStart" to "begin",
    "beamContinue" to "continue",
    "beamStop" to "end",
)

internal val HOMR_BEAMS_PER_TYPE: Map<String, Int> = mapOf(
    "eighth" to 1,
    "16th" to 2,
    "32nd" to 3,
    "64th" to 4,
    "128th" to 5,
)

/** articulation token -> (container, tag); container "" means directly under <notations>. */
internal val HOMR_ARTICULATIONS: Map<String, Pair<String, String>> = mapOf(
    "fermata" to ("" to "fermata"),
    "arpeggiate" to ("" to "arpeggiate"),
    "accent" to ("articulations" to "accent"),
    "accentStrong" to ("articulations" to "strong-accent"),
    "mordent" to ("articulations" to "mordent"),
    "staccato" to ("articulations" to "staccato"),
    "staccatissimo" to ("articulations" to "staccatissimo"),
    "tenuto" to ("articulations" to "tenuto"),
    "breathMark" to ("articulations" to "breath-mark"),
    "caesura" to ("articulations" to "caesura"),
    "doit" to ("articulations" to "doit"),
    "trill" to ("ornaments" to "trill-mark"),
    "turn" to ("ornaments" to "inverted-turn"),
    "tremolo" to ("ornaments" to "tremolo"),
)

internal val HOMR_LIFT_TO_ALTER: Map<String, Int> = mapOf(
    "N" to 0,
    "#" to 1,
    "##" to 2,
    "b" to -1,
    "bb" to -2,
)

internal val HOMR_BAR_STYLES: Map<String, String> = mapOf(
    "bolddoublebarline" to "heavy-heavy",
    "doublebarline" to "light-light",
)

/** The generator writes the first spelling of each alter. */
internal val HOMR_ALTER_TO_ACCIDENTAL: Map<Int, String> = mapOf(
    0 to "natural",
    1 to "sharp",
    2 to "double-sharp",
    -1 to "flat",
    -2 to "flat-flat",
)
