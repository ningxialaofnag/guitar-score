# R212 round 1 — system 06 (printed measures 24–25) uncertainties

Only the permitted preprocessed images (`system-06.png`, `system-06-left.png`, `system-06-right.png`, and the page overview) were used.

1. **m24, all voices — shared/double-stem noteheads and voice partition.**
   - The opening low note has one hollow, dotted head with both a downward stem (dotted-half bass) and a very long upward stem reaching the top beams. I treated it as a voice-2 dotted-half **G3** plus the first 32nd **G3** of voice 1.
   - At the first note of each subsequent top group (m24 voice 1 onsets 12, 24, 36, 48, 60), the head also carries a downward stem and a single beam joins those downward stems (a 2-note beam followed by a 3-note beam). I treated them as a separate inner voice 3 of five eighth notes (**B5–D5 | B5–G5–B5**).
   - Alternative: these double stems could be a special polyphonic engraving of one shared rhythmic layer rather than three independently counted voices; then a MusicXML encoder might merge some of the duplicated sounding notes. The chosen layout preserves both visible stems, both beams, and all onsets.

2. **m24, voice 3 — implicit silence before its first note.**
   - No printed rest is visible at onset 0 in the downward-stem inner voice. Because its first visible note is vertically aligned with the second top group, I placed it at onset 12 with an implicit `<forward>` of 12 divisions, not a printed rest.
   - Alternative: an omitted/invisible eighth rest at onset 0, which would sound the same; or the voice might be considered to enter only later with no notated rest.

3. **m25, all voices — same shared-head/three-voice issue.**
   - The opening low note is read as dotted-half **D3** (voice 2) sharing its head with the first 32nd **D3** (voice 1). The inner single-beamed line is read as five eighth notes **C6–D5 | C6–F#5–C6** at onsets 12, 24, 36, 48, 60, after an implicit `<forward>` of 12.
   - Alternative: same caveat as item 1 (shared heads might be treated as one polyphonic event, or voice numbering changed). The vertical position of the bass note is clearly on the D ledger line, but I could not fully exclude a different octave-label convention in downstream tools; I wrote literal treble-staff octave numbers as instructed.

4. **m24, voice 1, groups 5–6 (onsets 48–71) — repeated E6 or D6?**
   - Best reading: the repeated top notes are **D6** (one staff step lower than the preceding **E6** groups 1–4). The noteheads visibly sit lower and their stems start at a lower beam level; head centers are near the D6 space.
   - Alternative: **E6** throughout if the lower placement is attributed to engraving slant; pitch position on the supplied image favors D6. This is a moderate, not high, uncertainty.

5. **m25, voice 1, group 5 (onset 48) — accidentals.**
   - Best reading: first note **F#5** (top-line F, sharp supplied by key signature), then three repeated **C#6** notes (one ledger-line C6 plus the visible sharp sign before them). The following group-6 first note is read **C6 natural** because a natural sign precedes it.
   - Alternative: if the sharp sign is intended as a courtesy/shape belonging to a different note or the ledger-line head is read as D6 with no applicable alteration, those repeated notes could be read differently (e.g. C6/D6). Pixel placement is on the C ledger line, one step below the neighboring D6 heads, so C#6 is preferred. All three repeated C#6 notes receive `<alter>1</alter>`; the printed sharp accidental is attached only to the first one, and the printed natural to the following C6.

6. **m24, voice 1, group 3 first note (onset 24) and m25 group 3 first note (onset 36) — D5.**
   - Best reading: **D5**, on the second-from-top staff line.
   - Alternative: **E5** if the notehead is judged to sit in the space above that line; the measured vertical center is on the line, so D5 is preferred.

7. **m24, voice 1, group 1 and group 5 first notes — G3 / G5; m25 group 1 first note — D3.**
   - Low m24 note: read **G3** in the space between the A3 and F#3 ledger positions (with the visible open-string `0`). Alternative **F#3** if the hollow tilted head is taken lower; it is clearly above the ledger line, so G3 is preferred.
   - Low m25 note: read **D3** on the ledger line, with several ledger lines above and a dotted half head. Alternative **C3** or **E3** is unlikely but the hollow tilted head makes the exact line center somewhat noisy.
   - No printed augmentation dots were found on the inner eighth notes; only the two long bass notes have visible dots.
