package com.guitarscore.core.theory

import com.guitarscore.core.model.Tuning

/**
 * T-0002 的知识库实现：标准定弦 + 内置特殊调弦的查询入口。
 *
 * ## 与契约的对齐
 *
 * `contracts/idl/KnowledgeBase.kt` 的 `KnowledgeBase` 是完整接口，包含
 * `load` / `tuning` / `fretPitch` / `weights` 四个方法。本类只覆盖 T-0002 卡内的
 * 前三个中的两个，刻意**不**伪造 `load` / `weights`：
 *
 * | 契约方法 | 本类 | 说明 |
 * |---|---|---|
 * | `tuning(id): Tuning` | [tuning]：返回 `core/model` 的 [Tuning] | 语义一致：恰好 6 根、未知 id 回退 `standard`、不抛。契约类型 `contract.Tuning` 是带 `version/tuning_id/name/strings` 的快照；用 [GuitarTunings] 的 id + 本表按 1..6 弦展开即可逐字段映射（`open_pitch_midi = Pitch.midi`，`open_pitch_name = Pitch.fullName`）。 |
 * | `fretPitch(stringId, fret): MidiPitch` | [fretPitch]：返回 `Int` | 同名同参、同越界语义；`fretPitch(1,0) == 64`、`fretPitch(6,0) == 40`，不含 capo。 |
 * | `load(version): KbHandle` | 未实现 | 依赖版本化配置的加载与注入，属后续卡；按 H1 应回退内置默认，不抛。 |
 * | `weights(ver): WeightTable` | 未实现 | 权重默认值来自方案 7.7，需 A0/A1 给出版本化配置后再实现，不能在本卡猜。 |
 *
 * 因此，把本类直接声明为 `: KnowledgeBase` 还缺两块；`contracts/` 目前也不是
 * Gradle 模块（没有任何模块把它作为源码目录或依赖）。等 A0/A8 决定如何把
 * `contracts/idl` 接入编译后，本类可以作为 delegate 包一层，方法语义无需改动。
 *
 * ## 线程与性能
 *
 * 每个实例不可变；[standardFretboard] / [dropDFretboard] / [dadgadFretboard]
 * 都是 `by lazy`，只建一次，可并发读。标准表同时是 [FretboardTable.standard]
 * 的同一实例，多个知识库实例不重复构建 120 个位置。
 *
 * ## 任意定弦
 *
 * 生成器本身（[FretboardTable]）接受任意 [Tuning]；本类只负责 id → 内置定弦的
 * 解析与回退。调用 [fretboardFor] 的 Tuning 重载可直接为外部注入的特殊调弦建表。
 */
class StandardGuitarKnowledgeBase {

    /** 标准定弦的共享指板表；进程内只构建一次。 */
    val standardFretboard: FretboardTable get() = standardFretboardLazy

    private val standardFretboardLazy: FretboardTable by lazy { FretboardTable.standard }

    private val dropDFretboardLazy: FretboardTable by lazy { FretboardTable(GuitarTunings.dropD) }

    private val dadgadFretboardLazy: FretboardTable by lazy { FretboardTable(GuitarTunings.dadgad) }

    /** 本类可解析的定弦 id 集合。 */
    val tuningIds: Set<String> get() = GuitarTunings.all.keys

    /**
     * 取定弦定义。
     *
     * 与契约一致：未知 id（包括空字符串）**回退标准定弦**，不抛异常；特殊调弦只改
     * 音高、不改变 6 根弦的数量。
     *
     * @param id 定弦 id，大小写/空格/连字符不敏感。
     */
    fun tuning(id: String): Tuning = GuitarTunings.byId(id) ?: GuitarTunings.standard

    /** [id] 是否是内置定弦；未知 id 会走 [tuning] 的标准定弦回退。 */
    fun isKnownTuning(id: String): Boolean = GuitarTunings.byId(id) != null

    /**
     * 标准定弦下「弦号 + 品位 → MIDI 音高」。
     *
     * 与契约 `KnowledgeBase.fretPitch` 同语义：
     * - `fretPitch(1, 0) == 64`（E4），`fretPitch(6, 0) == 40`（E2）；
     * - 每升一品 +1 半音，0..19 品共 120 位；
     * - 不含变调夹（capo 由 `Score.capo` 的消费方叠加，见 [FretboardTable.soundingMidi]）；
     * - 越界（弦号不在 1..6、品位不在 0..19）抛 [IllegalArgumentException]。
     */
    fun fretPitch(stringId: Int, fret: Int): Int = standardFretboardLazy.midiAt(stringId, fret)

    /**
     * 按 id 取指板表；未知 id 回退标准定弦（与 [tuning] 的回退规则一致，不抛）。
     */
    fun fretboardFor(tuningId: String): FretboardTable =
        when (GuitarTunings.normalizeId(tuningId)) {
            GuitarTunings.DROP_D_ID -> dropDFretboardLazy
            GuitarTunings.DADGAD_ID -> dadgadFretboardLazy
            else -> standardFretboardLazy
        }

    /**
     * 为任意 [Tuning] 建表。内置定弦直接复用缓存实例，其他定弦新建一张 120 位的表。
     *
     * 生成器不写死标准调弦：Drop D、DADGAD 或外部 rules 注入的任意 6 音定弦都走这里。
     */
    fun fretboardFor(tuning: Tuning): FretboardTable =
        when (tuning) {
            GuitarTunings.standard -> standardFretboardLazy
            GuitarTunings.dropD -> dropDFretboardLazy
            GuitarTunings.dadgad -> dadgadFretboardLazy
            else -> FretboardTable(tuning)
        }
}
