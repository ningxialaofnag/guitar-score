package com.guitarscore.core.theory

import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning

/**
 * 一张定弦对应的完整指板表：6 根弦 × 0..19 品 = **120 个位置**。
 *
 * ## 构造一次，之后只读
 *
 * 构造会一次性生成全部 120 个 [FretPosition]（每条弦的 `openMidi + fret`），
 * 之后 [position]、[midiAt] 都是 O(1) 下标查表；[positionsFor] 走首次访问时建立的
 * MIDI 索引，也是 O(1)。对象不可变，可被多线程并发读取。
 *
 * 标准调弦的进程级共享实例是 [standard]（`by lazy`，只构建一次）。其他定弦请
 * 自己持有并复用一张表，不要在每个音上重复构造。
 *
 * 本机实测（JDK 21 / Kotlin 2.4.10 / `:core:theory:jvmTest`，2026-12-14）：
 * 独立单次构建多次落在 **138–311 µs**（受首次调用的 JIT / GC / 调度噪声影响；
 * 单次数字不稳定，以测试输出为准），预热后 1000 次平均 **12–14 µs/次**。
 * 具体测量方式见 `FretboardBuildPerformanceTest`；没有为此引入 benchmark 框架。
 *
 * ## 音名规则
 *
 * 全部用升号拼写（`F#2`，不写 `Gb2`），理由见 [FretPosition] 的 KDoc：数据层
 * `Pitch.name` 只产出升号，等音是同一个 MIDI。降号属于展示层映射。
 *
 * ## 越界与不可达
 *
 * - 弦号不在 1..6、品位不在 0..19：调用方缺陷，抛 [IllegalArgumentException]，
 *   不做静默夹取（契约 `fretPitch` 的越界语义相同）。
 * - 合法 MIDI 但指板上没有位置（低于最低空弦、高于最高弦第 19 品，或落在特殊
 *   定弦的音程空档里）：[positionsFor] 返回空列表，[unreachableReason] 给出原因，
 *   [requireReachable] 直接抛异常。绝不会返回一个“差不多”的音。
 * - MIDI 本身不在 0..127：不是音高，抛 [IllegalArgumentException]。
 *
 * ## 变调夹
 *
 * 主表永远是书写音高（written pitch），**不含 capo**，与契约一致。
 * 需要实际发声音高时用 [soundingMidi] / [soundingPosition] 显式叠加 [Capo]。
 *
 * @property tuning 该表的定弦，按 6 弦（最低）到 1 弦（最高）排列，与
 *   [Tuning] 的约定一致。
 * @property positions 120 个位置，顺序固定为「弦号 1..6，每弦品位 0..19」；
 *   下标公式见 [indexOf]。
 */
class FretboardTable(val tuning: Tuning) {

    /**
     * 120 个位置，顺序：弦 1 品 0..19、弦 2 品 0..19、……、弦 6 品 0..19。
     *
     * 这样排序是为了让 `positions[indexOf(string, fret)]` 成为纯下标访问，
     * 同时打印/导出时按弦分组，和 `contracts` 的 1..6 弦（细→粗）一致。
     */
    val positions: List<FretPosition> = buildList(POSITION_COUNT) {
        for (stringNumber in 1..STRING_COUNT) {
            val open = tuning.pitchOfString(stringNumber)
            for (fret in 0..MAX_FRET) {
                val midi = open.midi + fret
                require(midi <= 127) {
                    "定弦 ${tuning.pitches.map { it.fullName }} 的第 $stringNumber 弦第 $fret 品" +
                        " = MIDI $midi 超出 0..127，无法表示；请降低定弦或缩小品数"
                }
                add(FretPosition(stringNumber, fret, midi, Pitch(midi).fullName))
            }
        }
    }

    init {
        require(positions.size == POSITION_COUNT) {
            "指板表必须恰好 $POSITION_COUNT 个位置，实际 ${positions.size}"
        }
    }

    /** 弦数，恒为 [STRING_COUNT]。 */
    val stringCount: Int get() = tuning.stringCount

    /** 全表最低发声音高（最低弦空弦）。 */
    val lowestMidi: Int get() = tuning.pitches.first().midi

    /** 全表最高发声音高（最高弦第 [MAX_FRET] 品）。 */
    val highestMidi: Int get() = tuning.pitches.last().midi + MAX_FRET

    private val positionsByMidi: Map<Int, List<FretPosition>> by lazy {
        positions.groupBy { it.midi }
    }

    /**
     * 位置在 [positions] 里的下标。
     *
     * @throws IllegalArgumentException 弦号或品位越界。
     */
    fun indexOf(stringNumber: Int, fret: Int): Int {
        require(stringNumber in 1..STRING_COUNT) {
            "弦号必须在 1..$STRING_COUNT，实际 $stringNumber"
        }
        require(fret in 0..MAX_FRET) { "品位必须在 0..$MAX_FRET，实际 $fret" }
        return (stringNumber - 1) * FRET_COUNT + fret
    }

    /**
     * 查询「弦号 + 品位」的位置（书写音高，不含 capo）。
     *
     * @throws IllegalArgumentException 弦号或品位越界。
     */
    fun position(stringNumber: Int, fret: Int): FretPosition =
        positions[indexOf(stringNumber, fret)]

    /**
     * 查询「弦号 + 品位」的 MIDI 音高（书写音高，不含 capo）。
     *
     * 与契约 `KnowledgeBase.fretPitch(stringId, fret)` 同语义；越界抛异常。
     */
    fun midiAt(stringNumber: Int, fret: Int): Int = position(stringNumber, fret).midi

    /**
     * 查询「弦号 + 品位」的模型层音高（书写音高，不含 capo）。
     *
     * @throws IllegalArgumentException 弦号或品位越界。
     */
    fun pitchAt(stringNumber: Int, fret: Int): Pitch = position(stringNumber, fret).pitch

    /**
     * 某根弦的全部 20 个位置，品位 0..19 升序。
     *
     * @throws IllegalArgumentException 弦号越界。
     */
    fun positionsOfString(stringNumber: Int): List<FretPosition> {
        require(stringNumber in 1..STRING_COUNT) {
            "弦号必须在 1..$STRING_COUNT，实际 $stringNumber"
        }
        val from = (stringNumber - 1) * FRET_COUNT
        return positions.subList(from, from + FRET_COUNT)
    }

    /**
     * 某一品的全部 6 个位置，弦号 1..6 升序。
     *
     * @throws IllegalArgumentException 品位越界。
     */
    fun positionsAtFret(fret: Int): List<FretPosition> {
        require(fret in 0..MAX_FRET) { "品位必须在 0..$MAX_FRET，实际 $fret" }
        return positions.filter { it.fret == fret }
    }

    /**
     * 某个书写音高在指板上的全部出现位置，按弦号 1..6、品 0..19 升序。
     *
     * 返回空列表表示该音在这张定弦的 0..19 品内**不可达**，不是“没查到”。
     * 用 [unreachableReason] 取可读原因，或用 [requireReachable] 让它直接失败。
     *
     * @throws IllegalArgumentException [midi] 不在 0..127（那不是音高）。
     */
    fun positionsFor(midi: Int): List<FretPosition> {
        require(midi in 0..127) { "MIDI 音高必须在 0..127，实际 $midi" }
        return positionsByMidi[midi].orEmpty()
    }

    /**
     * 某个书写音高是否可达（至少存在一个 0..19 品内的位置）。
     *
     * @throws IllegalArgumentException [midi] 不在 0..127。
     */
    fun isReachable(midi: Int): Boolean = positionsFor(midi).isNotEmpty()

    /**
     * 音高不可达时返回可读原因；可达返回 null。
     *
     * 明确区分三种情况：低于最低空弦、高于最高弦第 [MAX_FRET] 品、落在特殊定弦的
     * 音程空档里（例如相邻弦音程超过 20 个半音时中间会有缝）。
     *
     * @throws IllegalArgumentException [midi] 不在 0..127。
     */
    fun unreachableReason(midi: Int): String? {
        require(midi in 0..127) { "MIDI 音高必须在 0..127，实际 $midi" }
        if (isReachable(midi)) return null
        return buildString {
            append("MIDI $midi 在定弦 ${tuning.pitches.map { it.fullName }} 上不可达：")
            append("可发声范围为 $lowestMidi..$highestMidi（每弦 0..$MAX_FRET 品）")
            when {
                midi < lowestMidi -> append("；低于最低空弦")
                midi > highestMidi -> append("；高于最高弦第 $MAX_FRET 品")
                else -> append("；落在定弦音程的空档里，没有任何弦在 0..$MAX_FRET 品内发出这个音")
            }
        }
    }

    /**
     * 某个书写音高必须可达，返回全部出现位置。
     *
     * @throws IllegalArgumentException 不可达（消息由 [unreachableReason] 给出），
     *   或 [midi] 不在 0..127。
     */
    fun requireReachable(midi: Int): List<FretPosition> {
        val found = positionsFor(midi)
        require(found.isNotEmpty()) { unreachableReason(midi) ?: "MIDI $midi 不可达" }
        return found
    }

    /**
     * 叠加变调夹后的**实际发声音高**：`书写 MIDI + capo.fret`。
     *
     * 本方法只做音高换算，不判断 capo 之后空弦是否还能按；主表 [position] 不变。
     * 若叠加后超过 127，抛 [IllegalArgumentException]，不静默回绕。
     *
     * @throws IllegalArgumentException 弦号/品位越界、[capo] 越界，或叠加后超出 MIDI 范围。
     */
    fun soundingMidi(stringNumber: Int, fret: Int, capo: Capo = Capo.None): Int {
        val sounding = midiAt(stringNumber, fret) + capo.fret
        require(sounding <= 127) {
            "弦 $stringNumber 第 $fret 品（书写 MIDI ${midiAt(stringNumber, fret)}）" +
                "叠加 capo ${capo.fret} 品后 = MIDI $sounding，超出 0..127"
        }
        return sounding
    }

    /**
     * 叠加变调夹后的实际发声位置：弦号/品数是物理坐标，[FretPosition.midi] 与
     * [FretPosition.pitchName] 是实际发声音高。
     *
     * @throws IllegalArgumentException 同 [soundingMidi]。
     */
    fun soundingPosition(stringNumber: Int, fret: Int, capo: Capo = Capo.None): FretPosition {
        val sounding = soundingMidi(stringNumber, fret, capo)
        return FretPosition(stringNumber, fret, sounding, Pitch(sounding).fullName)
    }

    override fun toString(): String =
        "FretboardTable(tuning=${tuning.pitches.map { it.fullName }}, positions=${positions.size})"

    companion object {
        /** 弦数，F-06：六线谱恒为 6 线。 */
        const val STRING_COUNT: Int = Tuning.STANDARD_STRING_COUNT

        /** 品位数量：0..19 共 20 个。 */
        const val FRET_COUNT: Int = 20

        /** 最高品位：19。 */
        const val MAX_FRET: Int = FRET_COUNT - 1

        /** 总位置数：6 × 20 = 120。 */
        const val POSITION_COUNT: Int = STRING_COUNT * FRET_COUNT

        /**
         * 标准定弦（E2/A2/D3/G3/B3/E4）的进程级共享指板表。
         *
         * `by lazy` 保证只构建一次；多个 [StandardGuitarKnowledgeBase] 实例共享同一张表，
         * 避免启动时重复生成 120 个 [FretPosition]。
         */
        val standard: FretboardTable by lazy { FretboardTable(Tuning.Standard) }
    }
}
