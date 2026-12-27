package com.guitarscore.core.omr

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.PitchStep

/**
 * 谱号 → 五线谱顶线的书写位置与发声音高位移（T-0507 后处理：staffStep 换算音高）。
 *
 * 顶线对应五线谱最上面一条线；`writtenTopStep` / `writtenTopOctave` 是它的**书写音高**
 * （谱面记谱音高），`soundingOctaveShift` 是相对书写音高的八度位移：
 * 古典吉他标准记谱用高音谱号但比实音高八度（[TREBLE_8VB]）。
 *
 * 所有谱号都以同一套 [PitchStep] 顺序（C D E F G A B）推导，不依赖调号。
 */
enum class OmrClef(
    val writtenTopStep: PitchStep,
    val writtenTopOctave: Int,
    val soundingOctaveShift: Int,
) {
    /** 普通高音谱号：顶线 F5。 */
    TREBLE(PitchStep.F, 5, 0),

    /** 吉他高音谱号（高音谱号带下加 8）：谱面顶线 F5，实音 F4。 */
    TREBLE_8VB(PitchStep.F, 5, -1),

    /** 低音谱号：顶线 A3。 */
    BASS(PitchStep.A, 3, 0),

    /** 中音谱号（C 谱号在第三线）：顶线 G4。 */
    ALTO(PitchStep.G, 4, 0),

    /** 次中音谱号（C 谱号在第四线）：顶线 E4。 */
    TENOR(PitchStep.E, 4, 0),
}

/** 一个音高：音名 + 八度 + 变化音（半音数，-2..+2）。 */
data class OmrPitch(
    val step: PitchStep,
    val octave: Int,
    val alter: Int = 0,
) {
    init {
        require(alter in -2..2) { "alter 须在 -2..2：$alter" }
    }

    /** 书写（谱面）音高的 MIDI 编号；不保证在 0..127，由调用方按需要夹取/校验。 */
    val writtenMidi: Int
        get() = 12 * (octave + 1) + SEMITONES[step.ordinal] + alter

    /** 某个谱号下的发声音高 MIDI 编号（吉他 [OmrClef.TREBLE_8VB] 比书写低 12）。 */
    fun soundingMidi(clef: OmrClef): Int = writtenMidi + 12 * clef.soundingOctaveShift

    private companion object {
        /** 与 [PitchStep] 声明顺序一致：C D E F G A B。 */
        val SEMITONES = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    }
}

/**
 * `staffStep` → 音高的换算（T-0507 后处理：符头归属之后的读音层）。
 *
 * 输入是 [OmrNotehead.staffStep]（顶线 0、向下每半格 +1）。规则：
 * 1. 由谱号顶线的书写位置向下退 `staffStep` 个全音阶级数，得到书写音名与八度
 *    （越过 C 自动换八度，例如高音谱号顶线上方第 2 级是 A5）；
 * 2. 变化音先取调号（[keyAlterFor]），若该符头处有临时记号则临时记号**覆盖**调号
 *    （还原记号 = 0，升号 = +1，降号 = -1，重升/重降 = ±2）；
 * 3. 发声音高再按谱号的八度位移换算（见 [OmrPitch.soundingMidi]）。
 *
 * 这不是完整的记谱法：不识别调号究竟写了哪些升/降号（由调用方传入五度圈
 * `keyFifths`），不处理等音重拼（F# 与 Gb 保持谱面拼写），也不做八度移位记号
 * （8va/8vb）与移调乐器。
 */
class OmrPitchDecoder {

    fun decode(
        clef: OmrClef,
        staffStep: Int,
        keyFifths: Int = 0,
        accidental: AccidentalDisplay? = null,
    ): OmrPitch {
        require(keyFifths in -7..7) { "keyFifths 须在 -7..7：$keyFifths" }
        val topDiatonic = clef.writtenTopOctave * 7 + clef.writtenTopStep.ordinal
        val absolute = topDiatonic - staffStep
        val octave = absolute.floorDiv(7)
        val step = STEPS[absolute.mod(7)]
        val alter = when (accidental) {
            null -> keyAlterFor(keyFifths, step)
            AccidentalDisplay.NATURAL -> 0
            AccidentalDisplay.SHARP -> 1
            AccidentalDisplay.FLAT -> -1
            AccidentalDisplay.DOUBLE_SHARP -> 2
            AccidentalDisplay.DOUBLE_FLAT -> -2
        }
        return OmrPitch(step, octave, alter)
    }

    /** 调号（五度圈，正 = 升号数、负 = 降号数）对某音名的默认变化音。 */
    fun keyAlterFor(keyFifths: Int, step: PitchStep): Int {
        require(keyFifths in -7..7) { "keyFifths 须在 -7..7：$keyFifths" }
        if (keyFifths > 0) return if (step in SHARP_ORDER.take(keyFifths)) 1 else 0
        if (keyFifths < 0) return if (step in FLAT_ORDER.take(-keyFifths)) -1 else 0
        return 0
    }

    private companion object {
        val STEPS: List<PitchStep> = listOf(
            PitchStep.C, PitchStep.D, PitchStep.E, PitchStep.F,
            PitchStep.G, PitchStep.A, PitchStep.B,
        )
        /** 升号调的顺序：F C G D A E B。 */
        val SHARP_ORDER = listOf(
            PitchStep.F, PitchStep.C, PitchStep.G, PitchStep.D,
            PitchStep.A, PitchStep.E, PitchStep.B,
        )
        /** 降号调的顺序：B E A D G C F。 */
        val FLAT_ORDER = listOf(
            PitchStep.B, PitchStep.E, PitchStep.A, PitchStep.D,
            PitchStep.G, PitchStep.C, PitchStep.F,
        )
    }
}

/** 一个谱表系统的读音设定：谱号与调号。吉他默认高音谱号、实音低八度、无升降号。 */
data class OmrSystemReading(
    val clef: OmrClef = OmrClef.TREBLE_8VB,
    val keyFifths: Int = 0,
) {
    init {
        require(keyFifths in -7..7) { "keyFifths 须在 -7..7：$keyFifths" }
    }
}

/**
 * 一个已定位符头的完整读音：所属小节、书写音高与发声音高。
 *
 * 未定位到五线谱系统的符头保留原样，后面的字段都为 null。临时记号由符号分类器
 * 落位后传入（见 [OmrSymbolInterpreter]）；同小节后续同音高（音名 + 八度）会继承
 * 前一个显式临时记号，跨小节恢复调号，见 [OmrNotationReader.read]。
 */
data class OmrNotatedNote(
    val notehead: OmrNotehead,
    /**
     * 页内小节号（从 0 连续）：系统内小节线决定，且跨五线谱系统累加（下位系统接续上位系统的
     * 小节号；TAB/UNKNOWN 系统不计）。未归属系统的符头为 null。
     */
    val measureIndex: Int?,
    val pitch: OmrPitch?,
    val soundingMidi: Int?,
    /**
     * 生效的临时记号（升/降/还原）；没有时为 null。调号不记在这里，已并入音高 alter。
     * 若是同小节内从前一个同音高音符继承而来，[accidentalInherited] 为 true。
     */
    val accidental: AccidentalDisplay? = null,
    /** true 表示 [accidental] 是从同小节内前一个同音高（音名 + 八度）音符继承的，不是本音符自己的记号。 */
    val accidentalInherited: Boolean = false,
) {
    val systemIndex: Int? get() = notehead.systemIndex
    val staffStep: Int? get() = notehead.staffStep
}

data class OmrNotationResult(
    val barlines: List<OmrBarline>,
    val measures: OmrMeasureMap,
    val notes: List<OmrNotatedNote>,
)

/**
 * 把「版面 + 符头候选 + seg 类别候选」串成带小节与音高的音符事件。
 *
 * 步骤：小节线检测（[OmrBarlineDetector]）→ 小节映射（[OmrMeasureMap]）→
 * 符头归属（[OmrNoteAssigner]）→ 临时记号作用域展开（同系统同小节同音高继承，跨小节恢复调号）
 * → 音高换算（[OmrPitchDecoder]）。
 * 输入 [noteheads] 若已是定位后的 [OmrNotehead]（例如调用方已经用
 * [OmrNoteAssigner] 处理过），会沿用其系统与 staffStep；传入原始 blob 与 layout 时
 * 由内部完成归属。[readings] 中缺失的系统使用 [OmrSystemReading] 默认值
 * （吉他高音谱号、实音低八度、无升降号）。
 */
class OmrNotationReader(
    val barlineDetector: OmrBarlineDetector = OmrBarlineDetector(),
    val pitchDecoder: OmrPitchDecoder = OmrPitchDecoder(),
    private val assigner: OmrNoteAssigner = OmrNoteAssigner(),
) {
    fun read(
        layout: PageLayout,
        noteheads: List<OmrNotehead>,
        seg: SegShapes,
        readings: Map<Int, OmrSystemReading> = emptyMap(),
        /**
         * 显式临时记号：键是符头 blob id、值是该符头的临时记号
         * （见 [OmrNotationSymbolReading.accidentalsByNoteId]）。
         *
         * 按记谱法作用域展开：**同一系统、同一小节**内，同一音高（音名 + 八度）的后续音符
         * 继承前一个显式临时记号，直到出现新的显式临时记号；小节线之后恢复调号。
         * 谱表系统之间互不影响（每个系统从小节开头重新开始）。
         */
        accidentals: Map<Int, AccidentalDisplay> = emptyMap(),
    ): OmrNotationResult {
        val barlines = barlineDetector.detect(seg, layout)
        val measures = OmrMeasureMap(barlines)
        // 页内小节号：`measures.measureIndexOf` 是「系统内第几小节」，而一页的印刷小节号
        // 跨系统连续（第 2 行接着第 1 行数）。按版面从上到下把所有五线谱累加：TAB 行不计，
        // 这样 `OmrNotatedNote.measureIndex` 与乐谱小节顺序一致（下位系统的小节号加前缀）。
        val globalMeasureOffset = HashMap<Int, Int>()
        var runningMeasures = 0
        for (system in layout.notationSystems().sortedBy { it.index }) {
            globalMeasureOffset[system.index] = runningMeasures
            runningMeasures += measures.measureCount(system.index)
        }
        fun pageMeasureIndex(systemIndex: Int, x: Double): Int =
            (globalMeasureOffset[systemIndex] ?: 0) + measures.measureIndexOf(systemIndex, x)

        data class Placed(
            val index: Int,
            val notehead: OmrNotehead,
            val clef: OmrClef,
            val keyFifths: Int,
            val staffStep: Int,
            val measureIndex: Int,
            val explicit: AccidentalDisplay?,
        )

        data class Resolved(
            val pitch: OmrPitch,
            val accidental: AccidentalDisplay?,
            val inherited: Boolean,
        )

        val placed = ArrayList<Placed>()
        for ((index, notehead) in noteheads.withIndex()) {
            val systemIndex = notehead.systemIndex ?: continue
            val staffStep = notehead.staffStep ?: continue
            val reading = readings[systemIndex] ?: OmrSystemReading()
            placed += Placed(
                index = index,
                notehead = notehead,
                clef = reading.clef,
                keyFifths = reading.keyFifths,
                staffStep = staffStep,
                measureIndex = pageMeasureIndex(systemIndex, notehead.centroidX),
                explicit = accidentals[notehead.blob.id],
            )
        }

        val resolved = arrayOfNulls<Resolved>(noteheads.size)
        for ((_, systemNotes) in placed.groupBy { it.notehead.systemIndex }) {
            // 小节 → 横向位置；同一位置显式记号优先，保证同音高的重影符头也能继承。
            val ordered = systemNotes.sortedWith(
                compareBy(
                    { it.measureIndex },
                    { it.notehead.centroidX },
                    { if (it.explicit != null) 0 else 1 },
                    { it.index },
                ),
            )
            val active = HashMap<Triple<Int, PitchStep, Int>, AccidentalDisplay>()
            for (item in ordered) {
                val base = pitchDecoder.decode(item.clef, item.staffStep, item.keyFifths, null)
                val key = Triple(item.measureIndex, base.step, base.octave)
                val explicit = item.explicit
                val effective = if (explicit != null) {
                    active[key] = explicit
                    explicit
                } else {
                    active[key]
                }
                val pitch = pitchDecoder.decode(item.clef, item.staffStep, item.keyFifths, effective)
                resolved[item.index] = Resolved(pitch, effective, effective != null && explicit == null)
            }
        }

        val notes = noteheads.mapIndexed { index, notehead ->
            val done = resolved[index]
            if (done == null) {
                OmrNotatedNote(notehead, null, null, null)
            } else {
                val reading = readings[notehead.systemIndex] ?: OmrSystemReading()
                OmrNotatedNote(
                    notehead = notehead,
                    measureIndex = pageMeasureIndex(notehead.systemIndex!!, notehead.centroidX),
                    pitch = done.pitch,
                    soundingMidi = done.pitch.soundingMidi(reading.clef),
                    accidental = done.accidental,
                    accidentalInherited = done.inherited,
                )
            }
        }
        return OmrNotationResult(barlines, measures, notes)
    }

    /** 便捷重载：直接传原始符头 blob，内部先做 [OmrNoteAssigner] 归属。 */
    fun readBlobs(
        layout: PageLayout,
        noteheads: List<OmrBlob>,
        seg: SegShapes,
        readings: Map<Int, OmrSystemReading> = emptyMap(),
        accidentals: Map<Int, AccidentalDisplay> = emptyMap(),
    ): OmrNotationResult = read(layout, assigner.assign(noteheads, layout), seg, readings, accidentals)
}
