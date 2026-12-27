package com.guitarscore.core.fingering

/**
 * T-0201 测试用的手型/序列构造助手。
 *
 * 这些助手只构造**合法**的 [HandShape]（T-0105 的构造器会校验）；测试要构造非法输入时
 * 自己调 `HandShape(...)` 或 `FingerSequence(...)`，不要在这里绕开校验。
 */

internal val t0201Enumerator = FretCandidateEnumerator()

internal fun t0201Candidate(stringNumber: Int, fret: Int): FretCandidate =
    t0201Enumerator.requireCandidate(stringNumber, fret)

internal fun t0201Placement(
    noteIndex: Int,
    stringNumber: Int,
    fret: Int,
    finger: LeftFinger?,
): FingerPlacement = FingerPlacement(noteIndex, t0201Candidate(stringNumber, fret), finger)

internal fun t0201Shape(vararg placements: FingerPlacement): HandShape =
    HandShape(placements.toList())

internal fun t0201Step(
    shape: HandShape,
    onsetMs: Double,
    durationMs: Double = 500.0,
): HandShapeStep = HandShapeStep(shape, onsetMs, durationMs)

/** C 大调开放和弦：5:3⓷ / 4:2⓶ / 3:0 / 2:1⓵ / 1:0。 */
internal fun cMajorShape(): HandShape = t0201Shape(
    t0201Placement(0, 5, 3, LeftFinger.RING),
    t0201Placement(1, 4, 2, LeftFinger.MIDDLE),
    t0201Placement(2, 3, 0, null),
    t0201Placement(3, 2, 1, LeftFinger.INDEX),
    t0201Placement(4, 1, 0, null),
)

/** F 大横按 1 品：⓵ 1 品盖 6 弦，⓶ 3 弦 2 品，⓷ 5 弦 3 品，⓸ 4 弦 3 品。 */
internal fun fBarreShape(): HandShape = t0201Shape(
    t0201Placement(0, 6, 1, LeftFinger.INDEX),
    t0201Placement(1, 5, 3, LeftFinger.RING),
    t0201Placement(2, 4, 3, LeftFinger.PINKY),
    t0201Placement(3, 3, 2, LeftFinger.MIDDLE),
    t0201Placement(4, 2, 1, LeftFinger.INDEX),
    t0201Placement(5, 1, 1, LeftFinger.INDEX),
)

/** F 大横按的部分版：省略 6 弦，⓵ 只盖 1..2 弦。 */
internal fun fPartialShape(): HandShape = t0201Shape(
    t0201Placement(0, 5, 3, LeftFinger.RING),
    t0201Placement(1, 4, 3, LeftFinger.PINKY),
    t0201Placement(2, 3, 2, LeftFinger.MIDDLE),
    t0201Placement(3, 2, 1, LeftFinger.INDEX),
    t0201Placement(4, 1, 1, LeftFinger.INDEX),
)

/** 任意把位的 F 型大横按（⓵ 按 6/2/1 弦，⓷ 5 弦 p+2，⓸ 4 弦 p+2，⓶ 3 弦 p+1）。 */
internal fun fBarreAt(position: Int): HandShape = t0201Shape(
    t0201Placement(0, 6, position, LeftFinger.INDEX),
    t0201Placement(1, 5, position + 2, LeftFinger.RING),
    t0201Placement(2, 4, position + 2, LeftFinger.PINKY),
    t0201Placement(3, 3, position + 1, LeftFinger.MIDDLE),
    t0201Placement(4, 2, position, LeftFinger.INDEX),
    t0201Placement(5, 1, position, LeftFinger.INDEX),
)

/** 满 6 弦横按：⓵ 同时按 1..6 弦，全部由它按响。 */
internal fun fullBarreAt(position: Int): HandShape = t0201Shape(
    *(1..6).map { stringNumber ->
        t0201Placement(stringNumber - 1, stringNumber, position, LeftFinger.INDEX)
    }.toTypedArray(),
)

/** 全空弦（六根弦）的手型：把位 0，没有按弦音。 */
internal fun allOpenShape(): HandShape = t0201Shape(
    *(1..6).map { stringNumber ->
        t0201Placement(stringNumber - 1, stringNumber, 0, null)
    }.toTypedArray(),
)

/** 单音手型：⓵ 按在 stringNumber 弦 fret 品（不是空弦）。 */
internal fun singleNoteShape(stringNumber: Int, fret: Int): HandShape =
    t0201Shape(t0201Placement(0, stringNumber, fret, LeftFinger.INDEX))

/** 单音空弦手型（finger = null）。 */
internal fun openStringShape(stringNumber: Int): HandShape =
    t0201Shape(t0201Placement(0, stringNumber, 0, null))

/**
 * 伸展手型：⓵ 在 [lowFret]、⓸ 在 [highFret]，默认低音弦在 2 弦、高音弦在 1 弦。
 *
 * 要求 `lowFret <= highFret`，且低编号手指在低品（HandShape 不变式 3）。
 */
internal fun stretchShape(
    position: Int,
    lowFret: Int,
    highFret: Int,
    lowString: Int = 2,
    highString: Int = 1,
): HandShape = t0201Shape(
    t0201Placement(0, lowString, lowFret, LeftFinger.INDEX),
    t0201Placement(1, highString, highFret, LeftFinger.PINKY),
)

/** 两指手型：⓵ 在 [indexFret]、⓶ 在 [middleFret]，用于手指对/权重测试。 */
internal fun indexMiddleShape(indexFret: Int, middleFret: Int): HandShape = t0201Shape(
    t0201Placement(0, 2, indexFret, LeftFinger.INDEX),
    t0201Placement(1, 1, middleFret, LeftFinger.MIDDLE),
)

/** 两指手型：⓷ 在 [ringFret]、⓸ 在 [pinkyFret]，用于手指对/权重测试。 */
internal fun ringPinkyShape(ringFret: Int, pinkyFret: Int): HandShape = t0201Shape(
    t0201Placement(0, 2, ringFret, LeftFinger.RING),
    t0201Placement(1, 1, pinkyFret, LeftFinger.PINKY),
)

/** 目标手型：1 品横按覆盖 1..6 弦（按响 6 弦与 1 弦），2 弦没有单独落位。 */
internal fun barreHoldingShape(): HandShape = t0201Shape(
    t0201Placement(0, 6, 1, LeftFinger.INDEX),
    t0201Placement(1, 5, 3, LeftFinger.RING),
    t0201Placement(2, 1, 1, LeftFinger.INDEX),
)

/** 同一弦品换手指的目标手型：2 弦 1 品由 [finger] 按。 */
internal fun samePositionWithFinger(finger: LeftFinger): HandShape =
    t0201Shape(t0201Placement(0, 2, 1, finger))
