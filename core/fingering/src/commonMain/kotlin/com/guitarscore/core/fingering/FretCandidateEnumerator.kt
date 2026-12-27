package com.guitarscore.core.fingering

import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning
import com.guitarscore.core.theory.FretboardTable

/**
 * 「一个音高 → 所有可能按法」的枚举器，T-0104 的唯一入口。
 *
 * 这是束搜索（T-0203）的候选来源，也是手型模型（T-0105）的输入。
 *
 * ## 规则（全部是产品定义，不是实现细节）
 *
 * 1. **唯一的坐标事实来自指板表**：枚举结果直接复用
 *    [FretboardTable.positionsFor]；本模块不自己算 `openMidi + fret`。同一音高可能
 *    落在多根弦上（例如 C4=60 在标准定弦上是 2/1、3/5、4/10、5/15 四个位置），
 *    全部给出。
 * 2. **有效音域 40..83**：低于 E2(40) 或高于 B5(83) 视为不可达，返回空列表；
 *    区间由 [playableRange] 显式持有，见 [PlayablePitchRange]。
 * 3. **一个位置只有一种按法**：同一根弦上的同一个音只出现一次（指板表保证）；
 *    不同弦上的同音是不同候选。
 * 4. **单音不做和弦约束**：同一和弦内「同弦不能按两个不同品位」「最多 6 个音」
 *    「伸展跨度」属于事件级约束，放在 [ChordConstraints] 里，T-0105 组合候选时使用。
 *
 * ## 候选顺序
 *
 * 固定按弦号 1→6、同弦按品位升序（也就是 [FretboardTable.positionsFor] 的顺序）。
 * 这是**确定性**顺序，不随代价排序变化；要按代价取用请调用方自行
 * `sortedBy { it.naiveCost }`，排序键相同再按弦号/品位，保证可复现（契约要求
 * 同输入同输出）。
 *
 * ## 并发与复用
 *
 * 对象不可变，内部按 MIDI 的 128 项索引在首次枚举时一次性构建（`by lazy`），之后
 * [enumerate] 是 O(1) 列表读取。**不要每个音新建一个枚举器**：构造
 * [FretboardTable] 与索引都是有成本的。标准定弦在进程内共享 [FretboardTable.standard]。
 *
 * ## 性能（实测，非估算）
 *
 * 出处：`core/fingering/src/jvmTest/kotlin/com/guitarscore/core/fingering/`
 * `FretCandidateEnumeratorPerformanceTest.kt`，本机实测输出（2026-12-14，
 * JDK 21.0.2 / macOS arm64 / Kotlin 2.4.10）：
 *
 * 连续四次运行的实测（打印值，保留原始精度）：
 *
 * | 场景 | 耗时 | 折算 |
 * |---|---|---|
 * | 冷启动：新建指板表 + 首次枚举 300 音（含 128 项索引构建） | **0.76–0.80 ms / 页** | ≈2.5–2.7 µs/音 |
 * | 预热后（200 页预热，50 页取中位） | **2.42–2.58 µs / 页** | ≈8.1–8.6 ns/音 |
 * | 预热后最好 / 最差一页 | 2.25–2.54 µs / 9.2–13.0 µs | 单页 400 ms 预算的约 0.0006% |
 *
 * 冷启动的大头是指板表构建（`:core:theory` 实测 138–311 µs）与候选索引，**只付一次**；
 * 之后 [enumerate] 是纯列表读取。该测试只对「最好一页 < 40 ms」做防退化守卫，
 * 不把机器相关的阈值当验收；真实数字以测试打印为准。不同设备/JIT 会有量级内波动
 * （同一台机器连续四次：冷启动 760.1 / 762.8 / 789.9 / 799.6 µs，预热中位
 * 2.42 / 2.50 / 2.54 / 2.58 µs），结论是「枚举本身远不是 400 ms 预算的瓶颈」。
 *
 * @property table 指板表；[tuning] 由它给出。默认进程级共享的标准定弦表。
 * @property playableRange 可发声音域，默认 [PlayablePitchRange.ClassicalGuitar]。
 * @property barreCandidateMaxFret 横按候选的最高品位，默认 12，见 [FretCandidate.at]。
 */
class FretCandidateEnumerator(
    val table: FretboardTable = FretboardTable.standard,
    val playableRange: PlayablePitchRange = PlayablePitchRange.ClassicalGuitar,
    val barreCandidateMaxFret: Int = FretCandidate.DEFAULT_BARRE_CANDIDATE_MAX_FRET,
) {

    init {
        require(barreCandidateMaxFret in 0..FretboardTable.MAX_FRET) {
            "横按候选最高品位必须在 0..${FretboardTable.MAX_FRET}，实际 $barreCandidateMaxFret"
        }
    }

    /**
     * 直接按定弦构造：标准定弦复用 [FretboardTable.standard]，特殊定弦新建一张表。
     *
     * 等价的显式写法是 `FretCandidateEnumerator(FretboardTable(tuning), ...)`；本构造函数
     * 让「给定 Tuning 枚举」这件事不用调用方自己管理指板表。同一个特殊定弦仍应只构造
     * 一次枚举器并复用，不要每个音新建。
     */
    constructor(
        tuning: Tuning,
        playableRange: PlayablePitchRange = PlayablePitchRange.ClassicalGuitar,
        barreCandidateMaxFret: Int = FretCandidate.DEFAULT_BARRE_CANDIDATE_MAX_FRET,
    ) : this(
        table = if (tuning == Tuning.Standard) {
            FretboardTable.standard
        } else {
            FretboardTable(tuning)
        },
        playableRange = playableRange,
        barreCandidateMaxFret = barreCandidateMaxFret,
    )

    /** 本枚举器使用的定弦（来自 [table]）。 */
    val tuning: Tuning get() = table.tuning

    /**
     * MIDI 0..127 的完整索引：每一项是该音高的候选列表，不可达为 `emptyList()`。
     *
     * 一次性把 128 项都算出来（最多约 600 个候选），换取之后严格 O(1) 的枚举；
     * 对一整页 300 个音来说，这比为每个音做 map 查找/过滤更稳定，也避免枚举过程中
     * 分配临时集合。
     */
    private val candidatesByMidi: List<List<FretCandidate>> by lazy {
        List(MIDI_COUNT) { midi ->
            if (midi !in playableRange) {
                emptyList()
            } else {
                // 直接复用指板表的 MIDI 索引；本模块不重算弦品。
                table.positionsFor(midi).map { position ->
                    FretCandidate.at(position, barreCandidateMaxFret)
                }
            }
        }
    }

    /** 全部可达候选（按 MIDI 升序，同 MIDI 内按弦号/品位），首次访问时拼接并缓存。 */
    val allCandidates: List<FretCandidate> by lazy { candidatesByMidi.flatten() }

    /**
     * 枚举某个书写音高（MIDI）的全部按法。
     *
     * - 返回空列表表示**不可达**：低于 [playableRange] 下界、高于上界，或特殊定弦的
     *   音程空档；不是「没查到」。原因用 [unreachableReason] 取。
     * - 返回列表按弦号 1→6 升序；是只读 `List` 且被本对象缓存复用，调用方**不要**向下
 *   转型修改（会污染后续枚举结果）。
     * - 不含变调夹：与指板表一致，输入是书写音高；capo 由消费方显式叠加。
     *
     * @throws IllegalArgumentException [midi] 不在 0..127（那不是音高）。
     */
    fun enumerate(midi: Int): List<FretCandidate> {
        require(midi in 0..127) { "MIDI 音高必须在 0..127，实际 $midi" }
        return candidatesByMidi[midi]
    }

    /** [enumerate] 的 [Pitch] 重载。 */
    fun enumerate(pitch: Pitch): List<FretCandidate> = enumerate(pitch.midi)

    /**
     * 该音高是否有至少一个按法（= [enumerate] 非空）。
     *
     * @throws IllegalArgumentException [midi] 不在 0..127。
     */
    fun isReachable(midi: Int): Boolean = enumerate(midi).isNotEmpty()

    /**
     * 不可达原因；可达返回 null。
     *
     * 与 [FretboardTable.unreachableReason] 同风格，但先判断本枚举器的音域，
     * 所以能区分「产品音域之外」与「定弦音程空档」。
     *
     * @throws IllegalArgumentException [midi] 不在 0..127。
     */
    fun unreachableReason(midi: Int): String? {
        require(midi in 0..127) { "MIDI 音高必须在 0..127，实际 $midi" }
        if (candidatesByMidi[midi].isNotEmpty()) return null
        return when {
            midi < playableRange.lowestMidi ->
                "MIDI $midi 低于可发声下限 ${playableRange.lowestMidi}" +
                    "（${Pitch(playableRange.lowestMidi).fullName}）"

            midi > playableRange.highestMidi ->
                "MIDI $midi 高于可发声上限 ${playableRange.highestMidi}" +
                    "（${Pitch(playableRange.highestMidi).fullName}）"

            else -> table.unreachableReason(midi)
                ?: "MIDI $midi 在定弦 ${tuning.pitches.map { it.fullName }} 上不可达"
        }
    }

    /**
     * 反查「弦号 + 品位」的候选；该位置发声超出 [playableRange] 时返回 null。
     *
     * 越界（弦号/品位）仍按指板表语义抛 [IllegalArgumentException]，不返回 null，
     * 因为那是调用方缺陷而不是「不可达」。
     */
    fun candidateAt(stringNumber: Int, fret: Int): FretCandidate? {
        val position = table.position(stringNumber, fret)
        if (position.midi !in playableRange) return null
        return FretCandidate.at(position, barreCandidateMaxFret)
    }

    override fun toString(): String =
        "FretCandidateEnumerator(tuning=${tuning.pitches.map { it.fullName }}, " +
            "range=$playableRange, barreMaxFret=$barreCandidateMaxFret)"

    companion object {
        /** MIDI 音高总数，索引长度。 */
        const val MIDI_COUNT: Int = 128

        /**
         * 候选枚举的算法版本，供契约 `algo_version` 记录/复现。
         *
         * 只要「候选集合、顺序、手指初判、横按标记、朴素代价」任一定义变化，就必须升版。
         */
        const val ALGO_VERSION: String = "fingering-candidates/1.0.0"

        /**
         * 为任意定弦构造枚举器；标准定弦共享 [FretboardTable.standard]。
         *
         * 与 `FretCandidateEnumerator(tuning, ...)` 等价，保留这个命名是为了让
         * 「为某定弦建枚举器」在调用处读起来更直白。同一个特殊定弦请构造一次并复用。
         */
        fun forTuning(
            tuning: Tuning,
            playableRange: PlayablePitchRange = PlayablePitchRange.ClassicalGuitar,
            barreCandidateMaxFret: Int = FretCandidate.DEFAULT_BARRE_CANDIDATE_MAX_FRET,
        ): FretCandidateEnumerator = FretCandidateEnumerator(
            tuning,
            playableRange,
            barreCandidateMaxFret,
        )
    }
}
