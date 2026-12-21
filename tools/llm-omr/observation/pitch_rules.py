"""Pitch rules for the observation-first prototype.

The model only reports visible noteheads (approximate x/y, kind, accidental).
The program measures the notehead centre and converts staff position to written
pitch.  Guitar treble clef here is written pitch F5 on the top line; no
transposition is invented here (the frozen truth stores written pitch too).
"""

from __future__ import annotations

from typing import Iterable

LETTERS = "CDEFGAB"
SHARP_ORDER = "FCGDAEB"
FLAT_ORDER = "BEADGCF"
# Top line of a treble staff = F5 = 5 * 7 + 3 in C-major diatonic coordinates.
TOP_LINE_ABSOLUTE = 5 * 7 + 3


def staff_position_to_step(staff: int) -> tuple[str, int]:
    """staff=0 is the top line; downward line/space steps add 1, upward subtract."""
    absolute = TOP_LINE_ABSOLUTE - int(staff)
    octave, index = divmod(absolute, 7)
    return LETTERS[index], octave


def key_alters(key_fifths: int) -> dict[str, int]:
    if not -7 <= key_fifths <= 7:
        raise ValueError(f"invalid key fifths: {key_fifths}")
    if key_fifths > 0:
        return {letter: 1 for letter in SHARP_ORDER[:key_fifths]}
    if key_fifths < 0:
        return {letter: -1 for letter in FLAT_ORDER[:-key_fifths]}
    return {}


def convert_snapped_notes(
    notes: Iterable[dict], staff_top: float, staff_bottom: float, key_fifths: int = 1
) -> list[dict]:
    """Measure ``cy`` in pixels using the five known staff lines, then apply key
    signature and measure-local accidental state.  Input order is preserved.
    """
    step = (staff_bottom - staff_top) / 8.0
    if step <= 0:
        raise ValueError("staff_bottom must be below staff_top")
    base = key_alters(key_fifths)
    local: dict[tuple[str, int], int] = {}
    out: list[dict] = []
    for original in notes:
        note = dict(original)
        if "cy" not in note or note["cy"] is None:
            out.append(note)
            continue
        position = int(round((float(note["cy"]) - staff_top) / step))
        letter, octave = staff_position_to_step(position)
        accidental = (note.get("accidental") or "none").strip().lower()
        if accidental not in {"none", "sharp", "flat", "natural"}:
            accidental = "none"
        key = (letter, octave)
        if accidental == "sharp":
            alter = 1
            local[key] = alter
        elif accidental == "flat":
            alter = -1
            local[key] = alter
        elif accidental == "natural":
            alter = 0
            local[key] = 0
        elif key in local:
            alter = local[key]
        else:
            alter = base.get(letter, 0)
        accident = "#" if alter == 1 else "b" if alter == -1 else ""
        note.update(
            staff_position=position,
            step=letter,
            octave=octave,
            alter=alter,
            pitch=f"{letter}{accident}{octave}",
        )
        out.append(note)
    return out
