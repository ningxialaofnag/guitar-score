package com.guitarscore.app

/** 曲目来源：随包内置（只读）还是用户导入（可删）。 */
enum class LibrarySource { BUNDLED, USER }

/**
 * 曲库（T-0303）的一首曲子。
 *
 * 内置曲目只放「公有领域、随包分发、来源可查」的示范曲：目前五首全部是黄金集里人工
 * 核对过的 MusicXML（见 `core-test/golden/scores/` 里每首的 README.md 公有领域依据）。
 *
 * 元数据写死在代码里而不是读 README：`.md` 不会进应用包，而且标题/作曲家必须
 * 与曲谱文件一起版本化，不能运行时解析 Markdown。
 *
 * 用户导入曲目的元数据不写死：由 [UserLibrary] 从 MusicXML 解析得到（见 ADR-006）。
 */
data class LibraryEntry(
    /**
     * 资源 id：内置曲目是 `Scores/<id>.musicxml` 的文件名主体；
     * 用户曲目是解析器按内容哈希给出的 `score_id`（`mx-<32 hex>`）。
     */
    val id: String,
    /** 曲名（原文标题）。 */
    val title: String,
    /** 作曲家。 */
    val composer: String,
    /** 一行说明：调性 / 拍号 / 小节数。 */
    val summary: String,
    /** 来源：内置（随包只读）或用户导入。默认内置，旧调用点无需改动。 */
    val source: LibrarySource = LibrarySource.BUNDLED,
)

/**
 * 应用内随包曲库：五首公有领域练习曲。
 *
 * 顺序有意排成「先简单后复杂」：Sor Op.60 No.1 与 Giuliani 分解和弦 →
 * Tárrega 两首慢板 → 带八度与换把的 Sor B 小调。
 */
object BundledLibrary {

    val entries: List<LibraryEntry> = listOf(
        LibraryEntry(
            id = "sor-op60-no1-c-major",
            title = "Estudio en Do mayor (Op. 60 No. 1)",
            composer = "Fernando Sor（1778–1839）",
            summary = "C 大调 · 4/4 · 16 小节",
        ),
        LibraryEntry(
            id = "giuliani-op1-no1-c-major",
            title = "Estudio de arpegios en Do mayor (Op. 1)",
            composer = "Mauro Giuliani（1781–1829）",
            summary = "C 大调 · 4/4 · 16 小节",
        ),
        LibraryEntry(
            id = "tarrega-lagrima-e",
            title = "Lágrima (Preludio)",
            composer = "Francisco Tárrega（1852–1909）",
            summary = "3/4 · 16 小节",
        ),
        LibraryEntry(
            id = "tarrega-adelita-e-minor",
            title = "Adelita (Mazurca)",
            composer = "Francisco Tárrega（1852–1909）",
            summary = "3/4 · 16 小节",
        ),
        LibraryEntry(
            id = "sor-b-minor-study",
            title = "Estudio en Si menor (after Sor)",
            composer = "Fernando Sor（1778–1839）",
            summary = "B 小调 · 4/4 · 16 小节",
        ),
    )

    /** 某首曲子在包装里的相对路径：`Scores/<id>.musicxml`。 */
    fun assetPath(entry: LibraryEntry): String = "Scores/${entry.id}.musicxml"

    /**
     * 当前安装包实际携带的随包曲目。手机/平板包里不再随包 Scores，返回空表；
     * jvm 单测仍从 classpath 读黄金集夹具，所以原有单测不受影响。
     */
    fun installedEntries(): List<LibraryEntry> =
        entries.filter { readBundledAsset(assetPath(it)) != null }

    /** 按 id 取条目；未知 id 返回 null（调用方自己决定是 404 还是回曲库）。 */
    fun find(id: String): LibraryEntry? = entries.firstOrNull { it.id == id }
}

/**
 * 平台缝：读取随应用包分发的资源。
 *
 * - iOS：`NSBundle.mainBundle`（应用包根目录下的 `Scores/`，由 `ios/build_app.sh` 拷入）；
 * - jvm：classpath（`jvmProcessResources` 把 `core-test/golden/scores/` 下的 MusicXML 挂到
 *   `Scores/`，与 iOS 包内布局一致），只用于单元测试。
 *
 * 读不到返回 null：由界面显示「找不到曲谱资源」，不崩溃。
 */
expect fun readBundledAsset(relativePath: String): ByteArray?
