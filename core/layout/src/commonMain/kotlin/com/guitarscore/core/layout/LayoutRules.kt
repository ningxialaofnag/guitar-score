package com.guitarscore.core.layout

/**
 * 排版规则集：把「断行、两端对齐、分页、六线谱弦距」用到的全部阈值集中在这里。
 *
 * 为什么不是散落在算法函数里的魔数：`docs/process.md` 的「配置即契约」要求
 * 任何硬编码在算法函数里的阈值都算缺陷。于是所有可调参数都变成 [LayoutRules] 的
 * 字段，算法只读字段、不写字面量；换规则版本时只换这个对象。
 *
 * **改任何影响几何的字段（线距、弦距、留白、间距系数）都必须同时改
 * [rules_version]**：`built_from.rules_version` 是缓存失效键，版本没变而几何变了
 * 会让缓存的排版结果串到新规则上。
 *
 * # 单位与换算
 *
 * 排版输出的坐标是**逻辑像素**（契约 `Px`），页面左边缘为 0。音乐排版的一切
 * 纵向尺寸都以 **staff space（线距）** 为单位：
 *
 * - 五线谱 5 条线，线间距 = 1 space → 谱表高 4 space；
 * - 六线谱 6 条弦线，弦距 = [tab_string_spacing_spaces] space；
 * - 文字类字形（品位数字、pima、圈号）按 ~1.35 space 计算，谱表符号按 4 space
 *   （SMuFL 两套尺度，见 `docs/handoff/render-spike.md` §2.3）。
 *
 * 物理尺寸由 [staff_space_mm] × [px_per_mm] 得到 `space_px`。默认 1.50 mm 是
 * 竖屏整页的验收线距；演奏模式 2.88 mm 通过 `copy(staff_space_mm = 2.88)` 切换。
 *
 * # 六线谱弦距向五线谱线距收紧（用户反馈优先）
 *
 * spike T-0005 曾因「1.92 mm 的品位数字会被 1 space 弦距压到」建议 2 space；此后
 * 用户两次在真机看图说「六线谱比五线谱高多了」：12-16 从 2.4 收到 1.6，12-18 再
 * 明确「六线谱两条线的距离应该和五线谱两条线的距离**相等**」→ 最终 **1.0 space**
 * （= 五线谱线距）。字高/字宽与弦距同步降为 0.95 / 0.46，数字仍装得下且不压邻弦；
 * 分页按新的 `content_height_spaces` 算。最终优先级是用户看见的版面，而不是已过时的
 * 2 space 建议。
 *
 * @property rules_version 规则版本；进 [com.guitarscore.contract.BuiltFrom] 与
 *   `layout_id`，用于缓存失效与复现。
 * @property staff_space_mm 五线谱线距的物理尺寸（毫米）。竖屏整页 1.50，演奏模式 2.88。
 * @property px_per_mm 逻辑像素/毫米。默认 5.20 来自 iPad Pro 13" 的竖屏逻辑分辨率
 *   （1032×1376 逻辑 px ≈ 198.6×264.7 mm）。**排版自身不查 DPI**，这是纯常量。
 * @property tab_string_spacing_spaces 六线谱相邻弦线间距（space）。整改 A-1 取 2.40；
 *   12-16 用户反馈太疏 → 1.60；12-18 看真机后仍嫌高，并明确应为 **1.0**，与五线谱
 *   线距相等。品位数字字号同步 1.75 → 1.50 → 0.95（实际字高约 0.665），文字盒不高于
 *   弦距，避免相邻弦数字相撞。
 * @property staff_line_count 五线谱线数，恒为 5。
 * @property tab_string_count 六线谱线数，恒为 6（F-06：特殊调弦改弦音高，不改线数）。
 * @property staff_to_tab_gap_spaces 五线谱末线与六线谱首线之间的空隙（space）。
 *   **默认 4.0**（T-0303 由 2.0 提高）：五线谱下方需要放「2 条加线 + 一个符头」的
 *   低音区（A3 需 2 条加线、G3 落在第 2 条加线之下的空格里），最远到末线下方
 *   2.5 space + 半个符头高 ≈ 3.0 space；2.0 space 时 A3 正好压在六线谱首线上、G3
 *   落进六线谱内部（`docs/handoff/renderer.md` §6.7b 的实测）。取 4.0 后低音区与
 *   六线谱首线之间仍有 ≈1 space 净空。L-D6h 起这只是下限：符干/符杠/加线实际越过
 *   五线谱末线时，按行实测把 gap 撑大（见 `SystemVerticalExtents`）。
 * @property system_padding_top_spaces system 上方的最小额外留白（space），用于谱号/力度/临时记号。
 *   L-D6h 起 `ScoreLayoutEngine` 按本行实际字形实测，只增不减（见 `SystemVerticalExtents`）。
 * @property system_padding_bottom_spaces system 下方的最小额外留白（space），用于 TAB
 *   自身节奏/力度；L-D14 起右手 pima 移到谱表间，不再占这里。同样按本行实际字形实测，
 *   只增不减。
 * @property page_margin_spaces 页面四边距（space）。竖屏整页 6 space。
 * @property spread_gutter_spaces 双页模式两页之间的订口中缝（space）。
 * @property minimum_note_spacing_spaces 相邻事件的最小水平间距（space）。2 space 是
 *   spike 实测「相邻音符间距 2.81 mm ≈ 1.87 space」的取整上界，给品位数字留净空。
 * @property quarter_note_extra_spacing_spaces 时值弹性项：间距 = 最小间距 +
 *   本系数 × sqrt(到下一个事件的四分音符数)。四分音符 = 1 倍系数。
 * @property maximum_note_spacing_spaces 单个间距上限（space），防止数据里超长空隙把谱面拉开。
 * @property minimum_event_width_spaces 每个事件的最小横向宽度下限（space，路线 §4.3 的
 *   `MIN_EVENT_WIDTH`）。默认 1.5：大于当前最宽的单个文字标记（圈号 1.3 space），
 *   让字形宽度都小于下限时事件仍有最基本的占位。它与 [minimum_note_spacing_spaces]
 *   是两件事：前者是事件自身宽度，后者是相邻中心距的地板（L-D2）。
 * @property accidental_width_spaces 临时记号字形的宽度（space），默认 1.0。
 *   L-D2 的 width5 按契约 `Event.accidental_display` 预留，L-D6a 起 [GlyphFactory]
 *   发射同宽的字形；改它同时改变名义宽度与实际左包络。
 * @property accidental_gap_spaces 临时记号与符头之间的水平间隙（space），默认 0.10。
 *   实际左包络 = 符头半宽 + 该间隙 + [accidental_width_spaces]；改它必须同时升
 *   [rules_version]。
 * @property accidental_height_spaces 临时记号字形的避让盒高度（space），默认 2.4。
 *   渲染层用 SMuFL 的 4-space em 并按墨迹居中；这个高度只用于纵向避让/障碍判定，
 *   不决定字体字号。改它必须同时升 [rules_version]。
 * @property pima_width_font_heights 右手 pima 字母的宽度，以文字字号为单位（默认 0.8）。
 *   宽度模型与 [GlyphFactory] 共用同一个值，防止「算的宽度」和「画的字形」各写一份。
 * @property notehead_width_spaces 符头宽（space），整改 A-1 取 1.20（≈1.2 ss 宽）。
 * @property notehead_height_spaces 符头高（space），整改 A-1 取 1.00（1 ss 高）。
 * @property text_font_height_spaces 文字类字形（品位数字/pima/圈号）的 em 高度（space）。
 *   整改 A-1 取 1.75；12-16 收紧到 1.50；12-18 随弦距对齐五线谱再降到 **0.95**
 *   （实际数字高约 0.665 ss），让文字盒低于 1.0 ss 的六线谱弦距，避免相邻弦的
 *   品位数字被避让推开。
 * @property text_char_width_spaces 单个文字字符的估算 advance（space）。**只用于排版
 *   留白，不用于判定字号**（spike：advance 不能用来判字号）；随字号同比
 *   0.84 → 0.72 → **0.46**。
 * @property tab_string_name_gap_spaces 六线谱左侧弦名与弦线起点的水平间隙（space）。
 *   弦名右对齐在这个间隙左侧；不参与 `event_x` 与横向断行。
 * @property measure_number_gap_spaces 行首小节号与谱号占位左缘的水平间隙（space）。
 * @property measure_number_top_gap_spaces 行首小节号盒底与五线谱首线的垂直间隙（space）。
 *   小节号放在行首左侧、五线谱上方；不占 event_x。
 * @property staff_line_thickness_spaces 谱线粗（space），整改 A-1 取 **1/8 = 0.125**。
 * @property barline_thickness_spaces 小节线粗（space）。
 * @property clef_width_spaces 谱号占位宽（space）。**2.8 而不是 2.0**：占位盒的语义是
 *   「渲染层要占住的横向空间」，而 Bravura 的 G 谱号墨迹实宽 2.68 space（`docs/handoff/
 *   renderer.md` §6.8 实测）。2.0 的占位盒即使不打仗也装不下墨迹，谱号会溢到第一列上；
 *   2.8 = 2.68 向上取整，留给抗锯齿 0.12 space。
 * @property clef_inset_spaces 谱号占位盒左边缘与谱线起点之间的水平距离（space）。
 *   0.30 是制谱惯例的「谱号不贴着线头」，也是本仓 T-0207 以来一直画的偏移
 *   （原先写死在 `GlyphFactory` 里，T-0303 挪进规则集，算法里不再有魔数）。
 * @property clef_first_column_gap_spaces 谱号占位盒右边缘到**首列中心**的水平距离（space）。
 *   必须 ≥ 半个符头宽（见 `init` 的 require），否则首列符头会压在谱号上——这正是
 *   T-0303 修的第二处错误（旧实现里首列中心 = 谱线起点，符头左半挂在线外）。
 * @property ledger_line_width_spaces 加线（`ledger_line`）宽（space）。
 *   **1.7 而不是「比符头略宽」的 1.2**：符头墨迹宽 1.18 space（实测 9.20 px），
 *   取 1.2 时加线每侧只出 0.01 space ≈ 0.08 px，而渲染层是「先画线、再画符头」——
 *   于是「坐在加线上的音」（C4、A3）把整条线盖住，图上**完全看不出有加线**（T-0303
 *   出图实测）。制谱惯例是每侧出约 1/4 space，取 1.18 + 2 × 0.26 = 1.70。
 * @property trailing_barline_spaces 末 system 不拉满时，最后一个音符到收尾小节线的距离（space）。
 * @property position_label_gap_spaces 把位号（`position` 字形）底边与本列最高谱面字形
 *   （或五线谱首线）之间的空隙（space），默认 0.40。把位号只有在换把处才会出现，
 *   所以这个值不改变常规谱面几何；调整它必须同时升 [rules_version]。
 * @property chord_symbol_gap_spaces 和弦名（`chord_symbol` 字形）底边与本列最高谱面字形
 *   （含把位号）之间的空隙（space），默认 0.40。没有和弦标记的谱面几何不变；
 *   调整它必须同时升 [rules_version]。
 * @property chord_symbol_char_width_spaces 和弦名每个字符的保守 advance（space），
 *   默认 0.85（大写字母 + `#`/`b`/`/` 比普通文字宽）。只用于重叠检测/叠层，不决定
 *   渲染的落笔点（和弦名左对齐在 `event_x`）；调小会让相邻和弦名压在一起。
 * @property tab_marker_gap_font_heights 左右手标记与第 1 条弦线、TAB 节奏与第 6 条弦线的
 *   最小间距，以「文字字号」为单位（路线 §7.4 / L-12：≥ 0.3 倍字号；默认 0.3）。
 *   它是 L-D8/L-D14 分区的锚点间隙：圈号/pima 盒底在首线之上至少这个距离；首弦有品位
 *   数字时实际保留取 0.5 倍字号（避开数字盒向上 0.65 space 的突出），
 *   由 `VerticalSpacing` 计算。TAB 节奏从末弦数字盒下方起。构造时校验 ≥ 0.3；改它必须同时升 [rules_version]
 *   （进 `layout_id`）。注意它不改变默认 [staff_to_tab_gap_spaces] 的 4.0；低音区 + 圈号
 *   会把该行的 gap 自适应加高（见 `VerticalSpacing`）。
 * @property marker_max_displacement_spaces 单个标记为了避让可以离开自己锚点的最大纵向距离（space）。
 *   默认 4.0 ≈ 两根六线谱弦距：TAB 区的品位数字仍受它约束。L-D14 起 ABOVE_TAB 的
 *   圈号/pima 改用该区自身高度（由 [VerticalSpacing] 预先算好），否则同列多个 pima
 *   会被旧上限误丢。超上限的标记不是硬挤，而是按优先级丢弃并记账（见
 *   `VerticalAvoidance` 文件头 §5）。
 * @property stem_length_spaces 符干从最远符头中心伸出的长度（space），默认 3.5。制谱惯例
 *   3.5 space；和弦按最高/最低音头再伸出这个长度，符杠组则让整组最外端满足它。
 *   改它只影响符干/符尾/符杠的纵向几何，不改变 x，但仍必须同时升 [rules_version]。
 * @property stem_thickness_spaces 符干宽（space），整改 A-1 取 **1/8 = 0.125**。
 * @property flag_width_spaces 符尾墨迹的横向包络（space），默认 1.25（Bravura 最宽约
 *   1.224）。符尾只往符干右侧伸出，因此只进入右包络，不进左包络。
 * @property flag_height_spaces 符尾字形的纵向包络（space），默认 3.9。只用于字形盒与
 *   调试/测试；渲染按真实字体的墨迹高度对齐，不拿它当字号。
 * @property beam_thickness_spaces 符杠粗（space），默认 0.50。
 * @property beam_gap_spaces 相邻两层符杠之间的净空（space），默认 0.25。
 * @property beam_stub_width_spaces 组内只有一根短音符时的次层符杠短桩长度（space），
 *   默认 1.25；短桩方向由该列在组内的位置决定（组首向右、组尾向左、孤立则向左）。
 * @property beam_stub_gap_spaces 符杠短桩的自由端与目标方向相邻符干之间的最小净空
 *   （space），默认 0.50。L-D6k：短桩（只连一根符干的次层符杠）必须停在这根相邻符干
 *   之前留缺口；短桩长度 1.25 能放下时保持原长，放不下时按缺口缩短，可用空间为 0 时
 *   不画这根短桩。该规则不参与横向间距计算（间距已在别处给足，常规 2.0 space 下缺口
 *   天然为 0.75 space，长度不变）。改它必须同时升 [rules_version]。
 * @property beam_slope_limit_spaces_per_space 符杠纵向斜率上限（space 纵向 / space 横向），
 *   默认 0.5。L-D6f：符杠沿首末音符的符干端点倾斜；斜率为 0 时仍画水平矩形，非 0 时
 *   渲染层按 `beam.text = "s:<千分比>"` 画斜带。改它必须同时升 [rules_version]。
 * @property grace_note_scale 装饰音符头/符干相对普通音符的缩放比，默认 0.75。L-D6g 起
 *   装饰音独立成列（排在主音之前），符头、符干、斜杠都按这个比例缩小；L-D6l 起
 *   符尾（按 `Event.grace_type`）与附点也按同一比例缩放；改它必须同时升
 *   [rules_version]。
 * @property grace_note_spacing_spaces 同一 onset 的装饰音列之间、以及最后一个装饰音与
 *   主音列之间的固定间距下限（space），默认 1.2。装饰音不占记谱时间，不能读时间弹性
 *   间距；实际间距仍取它与宽度包络下限的较大值。改它必须同时升 [rules_version]。
 * @property tie_arc_bulge_spaces 延音线弧的拱高（space），默认 0.60。拱高是弧中点相对
 *   两端点连线中点的视觉凸出量；实际控制点偏移是它的两倍。改它只改弧字形，必须同时升
 *   [rules_version]。
 * @property slur_arc_bulge_spaces 连音线弧的拱高（space），默认 0.85。与
 *   [tie_arc_bulge_spaces] 同口径；连音线跨度通常更长，所以默认更深。
 * @property arc_endpoint_offset_spaces 弧端点从符头中心向拱向偏移的距离（space），默认
 *   0.38。端点落在符头侧缘靠上/靠下的位置，不直接穿过符头中心。
 * @property arc_min_span_spaces 跨行半弧的最小水平跨度（space），默认 1.0。行尾的
 *   最后一个符头中心正好在系统右边界上（两端对齐的结果），从符头右缘到行尾会没有
 *   水平空间；此时把半弧向右延伸这个最小跨度，避免「连音线跨行时起点半弧消失」。
 * @property arc_stack_gap_spaces 同侧（同为上拱或同为下拱）重叠弧之间的最小净空
 *   （space），默认 0.35。L-D6c 补记二：多条弧重叠时按跨度从小到大处理，后来（通常
 *   更长、应在外侧）的弧通过**增大拱高**让开已经在里面的弧，端点仍贴符头；弧峰值
 *   之间的距离至少要有这个净空。改它必须同时升 [rules_version]。
 * @property arc_stack_max_shift_spaces 单条弧为错层最多额外增加的拱高（space），
 *   默认 4.0。极端长的弧与极短的弧在端点附近重叠时，避免为拉开净空把弧拉成不可读的
 *   深弧；达到上限后保留剩余重叠，如实记入限制。改它必须同时升 [rules_version]。
 * @property whole_rest_staff_position_steps 全休止符在 SMuFL 里的竖直原点（staff
 *   position，半 space 为一步），默认 2（中线以上 1 space，即第四线）。全休止符从该线
 *   向下悬挂；二分及更短休止符的原点都在中线（0 步）。改它只影响休止符字形 y，
 *   必须同时升 [rules_version]。
 */
data class LayoutRules(
    val rules_version: String = DEFAULT_RULES_VERSION,
    val staff_space_mm: Double = 1.50,
    val px_per_mm: Double = 5.20,
    val tab_string_spacing_spaces: Double = 1.00,
    val staff_line_count: Int = 5,
    val tab_string_count: Int = 6,
    val staff_to_tab_gap_spaces: Double = 4.0,
    val system_padding_top_spaces: Double = 3.0,
    val system_padding_bottom_spaces: Double = 2.5,
    val page_margin_spaces: Double = 6.0,
    val spread_gutter_spaces: Double = 8.0,
    val minimum_note_spacing_spaces: Double = 2.0,
    val quarter_note_extra_spacing_spaces: Double = 1.6,
    val maximum_note_spacing_spaces: Double = 8.0,
    val minimum_event_width_spaces: Double = 1.5,
    val accidental_width_spaces: Double = 1.0,
    val accidental_gap_spaces: Double = 0.10,
    val accidental_height_spaces: Double = 2.4,
    val pima_width_font_heights: Double = 0.8,
    /**
     * 力度记号（L-D6i，`Event.dynamics` → `dynamic` 字形）。字形盒高默认 2.4 space
     * （Bravura 在 4-space em 下 `f`/`ff` 墨迹高约 2.38 space）；每字符宽度只是**估算**
     * （排版层不知道 SMuFL 的实际 advance，默认 1.4 space），只用于字形盒/Hit-test，
     * 不参与 `event_x` 或最小宽度；与上方 TAB 节奏字形之间留默认 0.5 space。改任一值必须
     * 同时升 [rules_version]。
     */
    val dynamic_height_spaces: Double = 2.4,
    val dynamic_width_per_char_spaces: Double = 1.4,
    val dynamic_gap_below_markers_spaces: Double = 0.5,
    /**
     * 调号/拍号（L-D6j）：系统前缀里每个调号临时记号的盒宽与彼此间隙。Bravura 升/降
     * 记号在 4-space em 下墨迹宽约 0.9–1.0 space，默认 1.0；线位见 [SignatureContext]。
     * 改任一值必须同时升 [rules_version]。
     */
    val key_signature_symbol_width_spaces: Double = 1.0,
    val key_signature_symbol_gap_spaces: Double = 0.25,
    /** 谱号盒右缘到签名组左缘、调号到拍号、以及签名组到首列的实际间隙（space）。 */
    val signature_gap_after_clef_spaces: Double = 0.5,
    val signature_gap_between_key_and_time_spaces: Double = 0.5,
    val signature_gap_to_first_column_spaces: Double = 0.6,
    /** 小节中途签名变化时，签名组左缘到小节线的净间隙（只用于间距下限）。 */
    val signature_gap_after_barline_spaces: Double = 0.3,
    /** 拍号每个数字的盒宽与单个数字的盒高（Bravura 时间签名数字 0.5 em 高）。 */
    val time_signature_digit_width_spaces: Double = 1.8,
    val time_signature_number_height_spaces: Double = 2.0,
    val notehead_width_spaces: Double = 1.20,
    val notehead_height_spaces: Double = 1.00,
    val text_font_height_spaces: Double = 1.40,
    val text_char_width_spaces: Double = 0.67,
    /**
     * R76：正文字体数字/大写字母的墨迹高 ÷ em（本机 Helvetica 实测约 0.70–0.72）。
     * 品位数字要在 1.0 space 的弦距内仍保持近符头大小：文字盒(em)=1.4 space 会大于
     * 弦距，但可见墨迹只有约 0.98 space。纵向避让用这个墨迹高，不用整块 em 盒。
     */
    val text_ink_height_ratio: Double = 0.70,
    /**
     * R76：六线谱左侧竖排 TAB 标头的字号（space）。按用户给的标准 forScore 版式，
     * 三个字母从首线铺到末线：墨迹高≈5/3 个弦距，3 字满铺六线；字体用 SERIF_BOLD。
     * 只影响 TAB 标头，不改品位数字的正文尺寸。
     */
    val tab_label_font_height_spaces: Double = 2.30,
    /** 竖排 TAB 标头左缘距六线谱起线的水平内边距（space）。R76 起在谱线内左侧。 */
    val tab_string_name_gap_spaces: Double = 1.10,
    /**
     * R77：连接五线谱+六线谱的左侧系统括线右缘到起线的间隙（space）。
     * 用户参照 forScore：左线粗、右线细，两者之间留清楚可见的缝，左线两端有斜导角。
     */
    val system_bracket_gap_spaces: Double = 0.55,
    /** R77：系统括线的粗（space）。左≈0.42，明显粗于右侧起线 0.125；参照截图为约 3:1。 */
    val system_bracket_thickness_spaces: Double = 0.42,
    val measure_number_gap_spaces: Double = 0.30,
    val measure_number_top_gap_spaces: Double = 0.25,
    val tab_marker_gap_font_heights: Double = 0.30,
    val staff_line_thickness_spaces: Double = 0.125,
    val barline_thickness_spaces: Double = 0.125,
    val clef_width_spaces: Double = 2.8,
    val clef_inset_spaces: Double = 0.3,
    val clef_first_column_gap_spaces: Double = 1.2,
    val ledger_line_width_spaces: Double = 1.7,
    val trailing_barline_spaces: Double = 2.0,
    val position_label_gap_spaces: Double = 0.40,
    val chord_symbol_gap_spaces: Double = 0.40,
    val chord_symbol_char_width_spaces: Double = 0.85,
    val marker_max_displacement_spaces: Double = 4.0,
    val stem_length_spaces: Double = 3.5,
    val stem_thickness_spaces: Double = 0.125,
    val flag_width_spaces: Double = 1.25,
    val flag_height_spaces: Double = 3.9,
    val beam_thickness_spaces: Double = 0.50,
    val beam_gap_spaces: Double = 0.25,
    val beam_stub_width_spaces: Double = 1.25,
    val beam_stub_gap_spaces: Double = 0.50,
    val beam_slope_limit_spaces_per_space: Double = 0.5,
    val grace_note_scale: Double = 0.75,
    val grace_note_spacing_spaces: Double = 1.2,
    val tie_arc_bulge_spaces: Double = 0.60,
    val slur_arc_bulge_spaces: Double = 0.85,
    val arc_endpoint_offset_spaces: Double = 0.38,
    val arc_min_span_spaces: Double = 1.0,
    val arc_stack_gap_spaces: Double = 0.35,
    val arc_stack_max_shift_spaces: Double = 4.0,
    /**
     * 附点（L-D6d）：半径/离音符（或休止符）右缘的间隙/多个附点的中心间距（space）。
     * 附点只向右伸，因此只扩大右包络；改这些值必须同时升 [rules_version]。
     */
    val augmentation_dot_radius_spaces: Double = 0.25,
    val augmentation_dot_gap_spaces: Double = 0.32,
    val augmentation_dot_spacing_spaces: Double = 0.50,
    /** L-D6e：全休止符原点（SMuFL staff position，半 space 步），2 = 第四线。 */
    val whole_rest_staff_position_steps: Int = 2,
    /**
     * 六线谱弧内 H/P/sl. 技法字母的字号（space）。整改 A-1 把品位数字/圈号放大到
     * 1.75 em 后，若弧内字母也同倍放大，会超出 `2 × slur bulge + endpoint offset`
     * 的弧带（1.3 em + 0.3 倍间距刚够 1.7 ss 的弧高）。技法字母单独保持 1.30，
     * 保证仍在弧内；改它必须同时升 [rules_version]。
     */
    val tab_technique_label_height_spaces: Double = 1.30,

    /**
     * 产品化 R6（整页阅读）：一行最多排几个小节；`Int.MAX_VALUE` 表示不限制（旧的不限
     * 行宽贪心）。限量后每行变短、音符更松，再由「行内两端对齐」拉满可用宽度。
     *
     * 只对整页阅读有意义：演奏模式一行一页、按宽裁切，不应因此改变。
     */
    val max_measures_per_system: Int = Int.MAX_VALUE,

    /**
     * 产品化 R6（整页阅读）：分页后若页面底部有剩余高度，把它**平均**加到同一页相邻
     * system 之间（首行仍从页边距起、末行仍停在页边距），而不是把留白全堆在页脚。
     *
     * 默认 false，保持旧布局与历史基线逐像素不变；[READING] 预设开启。
     */
    val distribute_system_gaps: Boolean = false,

    /**
     * [distribute_system_gaps] 时单个行间最多加多少 space。默认不限（能铺满就铺满）；
     * [READING] 取一个上限，避免只有两三行的页面被拉成大片空档，反而难读。
     */
    val max_extra_system_gap_spaces: Double = Double.MAX_VALUE,

    /**
     * 最后一行也按满宽两端对齐（旧规则默认不拉）。只有最后一行至少 2 个小节时才拉，
     * 单独一个小节的尾巴仍让它短着放——把一个小节硬拉成一整行比留白更难看。
     */
    val justify_last_system: Boolean = false,

    /**
     * 两端对齐的行在最后一条小节线之前留出 [trailing_barline_spaces]（旧行为把最后一列
     * 正好顶在收尾小节线上，品位数字/符头会被小节线压住半截）。
     *
     * 默认 false，保持旧几何与基线；[READING] 开启。
     */
    val justified_trailing_gap: Boolean = false,
) {

    init {
        require(rules_version.isNotBlank()) { "rules_version 不能为空" }
        require(max_measures_per_system >= 1) {
            "max_measures_per_system 必须 >= 1，实际 $max_measures_per_system"
        }
        require(max_extra_system_gap_spaces >= 0.0) {
            "max_extra_system_gap_spaces 不能为负，实际 $max_extra_system_gap_spaces"
        }
        require(staff_space_mm > 0.0) { "staff_space_mm 必须 > 0，实际 $staff_space_mm" }
        require(px_per_mm > 0.0) { "px_per_mm 必须 > 0，实际 $px_per_mm" }
        require(tab_string_spacing_spaces > 0.0) {
            "tab_string_spacing_spaces 必须 > 0，实际 $tab_string_spacing_spaces（spike 要求 2.0）"
        }
        require(staff_line_count >= 2) { "五线谱至少 2 条线，实际 $staff_line_count" }
        require(tab_string_count >= 1) { "六线谱至少 1 条线，实际 $tab_string_count" }
        require(staff_to_tab_gap_spaces >= 0.0) { "staff_to_tab_gap_spaces 不能为负" }
        require(clef_inset_spaces >= 0.0) { "clef_inset_spaces 不能为负" }
        require(clef_width_spaces > 0.0) { "clef_width_spaces 必须 > 0" }
        // 首列符头以「首列中心」为锚、左右各半宽；谱号占位盒到首列中心若不足半个符头宽，
        // 符头必然压在谱号上（T-0303 修的就是这个）。
        require(clef_first_column_gap_spaces >= notehead_width_spaces / 2.0) {
            "clef_first_column_gap_spaces=$clef_first_column_gap_spaces 小于半个符头宽 " +
                "${notehead_width_spaces / 2.0}：首列符头会压在谱号占位盒上"
        }
        require(ledger_line_width_spaces >= notehead_width_spaces) {
            "ledger_line_width_spaces=$ledger_line_width_spaces 小于符头宽 $notehead_width_spaces：" +
                "加线会比符头窄，制谱惯例相反"
        }
        // 坐在加线上的音会把线中段盖住（渲染层先画线、后画符头）：两侧必须留出可见的出边，
        // 否则「有加线」与「没加线」在图上没有区别。
        require(ledger_line_width_spaces >= notehead_width_spaces + MIN_LEDGER_OVERHANG_SPACES * 2.0) {
            "ledger_line_width_spaces=$ledger_line_width_spaces 每侧出边不足 " +
                "$MIN_LEDGER_OVERHANG_SPACES space：符头会把加线整条盖住"
        }
        require(page_margin_spaces >= 0.0) { "page_margin_spaces 不能为负" }
        require(system_padding_top_spaces >= 0.0 && system_padding_bottom_spaces >= 0.0) {
            "system 留白不能为负"
        }
        require(minimum_note_spacing_spaces > 0.0) { "minimum_note_spacing_spaces 必须 > 0" }
        require(maximum_note_spacing_spaces >= minimum_note_spacing_spaces) {
            "maximum_note_spacing_spaces 不能小于 minimum_note_spacing_spaces"
        }
        require(minimum_event_width_spaces > 0.0) {
            "minimum_event_width_spaces 必须 > 0，实际 $minimum_event_width_spaces"
        }
        require(accidental_width_spaces > 0.0) {
            "accidental_width_spaces 必须 > 0，实际 $accidental_width_spaces"
        }
        require(accidental_gap_spaces >= 0.0) {
            "accidental_gap_spaces 不能为负，实际 $accidental_gap_spaces"
        }
        require(accidental_height_spaces > 0.0) {
            "accidental_height_spaces 必须 > 0，实际 $accidental_height_spaces"
        }
        require(pima_width_font_heights > 0.0) {
            "pima_width_font_heights 必须 > 0，实际 $pima_width_font_heights"
        }
        require(notehead_width_spaces > 0.0 && notehead_height_spaces > 0.0) { "符头尺寸必须 > 0" }
        require(text_font_height_spaces > 0.0 && text_char_width_spaces > 0.0) { "文字尺寸必须 > 0" }
        require(text_ink_height_ratio in 0.1..1.0) { "text_ink_height_ratio 必须在 0.1..1.0，实际 $text_ink_height_ratio" }
        require(tab_technique_label_height_spaces > 0.0) {
            "tab_technique_label_height_spaces 必须 > 0，实际 $tab_technique_label_height_spaces"
        }
        require(tab_string_name_gap_spaces >= 0.0) {
            "tab_string_name_gap_spaces 不能为负，实际 $tab_string_name_gap_spaces"
        }
        require(tab_label_font_height_spaces > 0.0) { "tab_label_font_height_spaces 必须 > 0" }
        require(system_bracket_gap_spaces >= 0.0) { "system_bracket_gap_spaces 不能为负" }
        require(system_bracket_thickness_spaces > 0.0) { "system_bracket_thickness_spaces 必须 > 0" }
        require(measure_number_gap_spaces >= 0.0) {
            "measure_number_gap_spaces 不能为负，实际 $measure_number_gap_spaces"
        }
        require(measure_number_top_gap_spaces >= 0.0) {
            "measure_number_top_gap_spaces 不能为负，实际 $measure_number_top_gap_spaces"
        }
        require(dynamic_height_spaces > 0.0) {
            "dynamic_height_spaces 必须 > 0，实际 $dynamic_height_spaces"
        }
        require(dynamic_width_per_char_spaces > 0.0) {
            "dynamic_width_per_char_spaces 必须 > 0，实际 $dynamic_width_per_char_spaces"
        }
        require(dynamic_gap_below_markers_spaces >= 0.0) {
            "dynamic_gap_below_markers_spaces 不能为负，实际 $dynamic_gap_below_markers_spaces"
        }
        require(key_signature_symbol_width_spaces > 0.0) {
            "key_signature_symbol_width_spaces 必须 > 0，实际 $key_signature_symbol_width_spaces"
        }
        require(key_signature_symbol_gap_spaces >= 0.0) {
            "key_signature_symbol_gap_spaces 不能为负，实际 $key_signature_symbol_gap_spaces"
        }
        require(signature_gap_after_clef_spaces >= 0.0 && signature_gap_between_key_and_time_spaces >= 0.0) {
            "签名间隙不能为负"
        }
        require(signature_gap_to_first_column_spaces >= 0.0 && signature_gap_after_barline_spaces >= 0.0) {
            "签名与首列/小节线的间隙不能为负"
        }
        require(time_signature_digit_width_spaces > 0.0 && time_signature_number_height_spaces > 0.0) {
            "拍号数字尺寸必须 > 0"
        }
        // 路线 §7.4 / L-12：圈号/pima 与最近弦线的间距 ≥ 0.3 倍字号；0 会让标记贴线。
        require(tab_marker_gap_font_heights >= 0.30) {
            "tab_marker_gap_font_heights=$tab_marker_gap_font_heights 小于路线下限 0.3 倍字号"
        }
        // 三区至少各放得下一个标记：下方 = 下留白 - gap（默认 2.0 - 0.39 ≥ 1.3）。
        // 上方不需要单看默认 gap：低音区 + 圈号时 `VerticalSpacing` 会按行加高，
        // 只要 gap 本身放得下一个字形即可（默认 4.0 - 0.39 ≥ 1.3）。
        require(staff_to_tab_gap_spaces - tab_marker_gap_font_heights * text_font_height_spaces >= text_font_height_spaces) {
            "staff_to_tab_gap_spaces=$staff_to_tab_gap_spaces 减去标记间隙后放不下一个 ABOVE_TAB 字形"
        }
        require(system_padding_bottom_spaces - tab_marker_gap_font_heights * text_font_height_spaces >= text_font_height_spaces) {
            "system_padding_bottom_spaces=$system_padding_bottom_spaces 减去标记间隙后放不下一个 ABOVE/BELOW 字形"
        }
        require(marker_max_displacement_spaces > 0.0) {
            "marker_max_displacement_spaces 必须 > 0（0 会让任何避让都只能丢弃），实际 $marker_max_displacement_spaces"
        }
        require(position_label_gap_spaces >= 0.0) {
            "position_label_gap_spaces 不能为负，实际 $position_label_gap_spaces"
        }
        require(chord_symbol_gap_spaces >= 0.0) {
            "chord_symbol_gap_spaces 不能为负，实际 $chord_symbol_gap_spaces"
        }
        require(chord_symbol_char_width_spaces > 0.0) {
            "chord_symbol_char_width_spaces 必须 > 0，实际 $chord_symbol_char_width_spaces"
        }
        require(stem_length_spaces > 0.0) {
            "stem_length_spaces 必须 > 0，实际 $stem_length_spaces"
        }
        require(augmentation_dot_radius_spaces > 0.0) {
            "augmentation_dot_radius_spaces 必须 > 0，实际 $augmentation_dot_radius_spaces"
        }
        require(augmentation_dot_gap_spaces >= 0.0) {
            "augmentation_dot_gap_spaces 不能为负，实际 $augmentation_dot_gap_spaces"
        }
        require(augmentation_dot_spacing_spaces > 0.0) {
            "augmentation_dot_spacing_spaces 必须 > 0，实际 $augmentation_dot_spacing_spaces"
        }
        require(whole_rest_staff_position_steps in 0..8) {
            "whole_rest_staff_position_steps 必须在 0..8（0 = 中线，2 = 第四线），实际 $whole_rest_staff_position_steps"
        }
        require(stem_thickness_spaces > 0.0) {
            "stem_thickness_spaces 必须 > 0，实际 $stem_thickness_spaces"
        }
        require(flag_width_spaces > 0.0) {
            "flag_width_spaces 必须 > 0，实际 $flag_width_spaces"
        }
        require(flag_height_spaces > 0.0) {
            "flag_height_spaces 必须 > 0，实际 $flag_height_spaces"
        }
        require(beam_thickness_spaces > 0.0) {
            "beam_thickness_spaces 必须 > 0，实际 $beam_thickness_spaces"
        }
        require(beam_gap_spaces >= 0.0) {
            "beam_gap_spaces 不能为负，实际 $beam_gap_spaces"
        }
        require(beam_stub_width_spaces > 0.0) {
            "beam_stub_width_spaces 必须 > 0，实际 $beam_stub_width_spaces"
        }
        require(beam_stub_gap_spaces >= 0.0) {
            "beam_stub_gap_spaces 不能为负，实际 $beam_stub_gap_spaces"
        }
        require(beam_slope_limit_spaces_per_space in 0.0..2.0) {
            "beam_slope_limit_spaces_per_space 必须在 0..2，实际 $beam_slope_limit_spaces_per_space"
        }
        require(grace_note_scale in 0.4..1.0) {
            "grace_note_scale 必须在 0.4..1.0，实际 $grace_note_scale"
        }
        require(grace_note_spacing_spaces > 0.0) {
            "grace_note_spacing_spaces 必须 > 0，实际 $grace_note_spacing_spaces"
        }
        require(tie_arc_bulge_spaces > 0.0) {
            "tie_arc_bulge_spaces 必须 > 0，实际 $tie_arc_bulge_spaces"
        }
        require(slur_arc_bulge_spaces > 0.0) {
            "slur_arc_bulge_spaces 必须 > 0，实际 $slur_arc_bulge_spaces"
        }
        require(arc_endpoint_offset_spaces >= 0.0) {
            "arc_endpoint_offset_spaces 不能为负，实际 $arc_endpoint_offset_spaces"
        }
        require(arc_min_span_spaces > 0.0) {
            "arc_min_span_spaces 必须 > 0，实际 $arc_min_span_spaces"
        }
        require(arc_stack_gap_spaces >= 0.0) {
            "arc_stack_gap_spaces 不能为负，实际 $arc_stack_gap_spaces"
        }
        require(arc_stack_max_shift_spaces >= 0.0) {
            "arc_stack_max_shift_spaces 不能为负，实际 $arc_stack_max_shift_spaces"
        }
    }

    // ── 由 space 派生的几何（不参与 data class equals，纯函数） ──────────────

    /** 1 staff space 对应的逻辑像素。 */
    val space_px: Double get() = staff_space_mm * px_per_mm

    /** 五线谱谱表高度（首线到末线），单位 space。5 线 → 4 space。 */
    val staff_height_spaces: Double get() = (staff_line_count - 1).toDouble()

    /** 六线谱谱表高度，单位 space：5 个弦距 × [tab_string_spacing_spaces]。 */
    val tab_height_spaces: Double get() = (tab_string_count - 1) * tab_string_spacing_spaces

    /** 一个 system 的谱面内容高度（五线谱 + 空隙 + 六线谱），单位 space。 */
    val content_height_spaces: Double
        get() = staff_height_spaces + staff_to_tab_gap_spaces + tab_height_spaces

    /**
     * system 左端让给谱号的水平宽度（space），**测量到首列中心**：
     * 谱号左边距 + 谱号占位宽 + 谱号到首列的间距。
     *
     * 谱线仍然从页面左边缘（`page_margin`）画起——谱号画在谱线之上、首列之前，
     * 这是制谱惯例；这一段的宽度必须从「可放音符的水平空间」里扣掉，否则首列会压谱号。
     */
    val system_indent_spaces: Double
        get() = clef_inset_spaces + clef_width_spaces + clef_first_column_gap_spaces

    /** 相邻 system 的重复间距（内容高 + 上下留白），单位 space。分页容量由它决定。 */
    val system_pitch_spaces: Double
        get() = content_height_spaces + system_padding_top_spaces + system_padding_bottom_spaces

    val content_height_px: Double get() = content_height_spaces * space_px

    /**
     * L-D4 纯五线谱重排：本标注层级下 system 的谱面内容高（space）。
     *
     * [AnnotationLevel.NONE] 是「只留五线谱」的纯谱，六线谱的间隙与六条弦线高度都
     * 不再占用页面（不再像 L-D5 时期那样留一块空白）；[FULL]/[PERFORMANCE]/[MINIMAL]
     * 仍画六线谱，内容高与 [content_height_spaces] 相同。注释层级切换的重排因此只在
     * NONE 与其余三档之间改动竖向分页，横向断行与 `event_x` 仍完全一致。
     */
    internal fun contentHeightSpaces(annotation: AnnotationLevel): Double = when {
        // L-D4：纯五线谱只占五线谱高度。
        !annotation.showsTab -> staff_height_spaces
        // 整改 A-2：仅六线谱只占六线谱高度（五线谱与其间 gap 都不再预留）。
        !annotation.showsStaff -> tab_height_spaces
        else -> content_height_spaces
    }

    /** [contentHeightSpaces] 的像素版本。 */
    internal fun contentHeightPx(annotation: AnnotationLevel): Double =
        contentHeightSpaces(annotation) * space_px
    val system_pitch_px: Double get() = system_pitch_spaces * space_px
    val page_margin_px: Double get() = page_margin_spaces * space_px

    /** 六线谱相邻弦线的像素间距。测试与渲染层都读这里，不许各自算。 */
    val tab_string_spacing_px: Double get() = tab_string_spacing_spaces * space_px

    /** 装饰音符头宽（space）。 */
    val grace_notehead_width_spaces: Double get() = notehead_width_spaces * grace_note_scale

    /** 装饰音符头高（space）。 */
    val grace_notehead_height_spaces: Double get() = notehead_height_spaces * grace_note_scale

    /** 装饰音符干长（space）：按同一比例缩短，仍从最远符头中心起算。 */
    val grace_stem_length_spaces: Double get() = stem_length_spaces * grace_note_scale

    /** 装饰音符干宽（space）。 */
    val grace_stem_thickness_spaces: Double get() = stem_thickness_spaces * grace_note_scale

    /**
     * 装饰音斜杠的包围盒（space）。斜杠从盒左下到右上，穿过符头/符干；宽度略大于符头，
     * 两端各出一点，高度约为符头高的 3/4。渲染层只负责按盒画线，不重算方向/长度。
     */
    val grace_slash_width_spaces: Double get() = notehead_width_spaces * 1.10
    val grace_slash_height_spaces: Double get() = notehead_height_spaces * 0.75

    companion object {
        /** 加线在符头两侧的最小出边（space）。见 [ledger_line_width_spaces]。 */
        const val MIN_LEDGER_OVERHANG_SPACES: Double = 0.2

        /** 默认规则版本。改任何默认阈值都必须同时升这个版本。 */
        const val DEFAULT_RULES_VERSION: String = "layout-rules/1.25.0"

        /**
         * 竖屏 13 英寸整页的验收线距：1.50 mm（ADR-002 / spike §2.7）。
         * 六线谱弦距按 [tab_string_spacing_spaces] = 1.0 space（R76 用户要求与五线谱线距相等）。
         */
        val PAGE: LayoutRules = LayoutRules()

        /**
         * 产品化 R6：iPad 竖屏整页阅读的规则集。
         *
         * 在默认 PAGE 规则上只加两条版式策略：一行最多 4 小节（同参考谱面每行 4–5 小节），
         * 以及把页面剩余高度平均分给行间。线距、字形、避让都不变；`rules_version` 显式
         * 带后缀，保证旧排版缓存不会命中新几何。
         */
        val READING: LayoutRules = LayoutRules(
            staff_space_mm = 1.90,
            max_measures_per_system = 4,
            distribute_system_gaps = true,
            max_extra_system_gap_spaces = 8.0,
            justify_last_system = true,
            justified_trailing_gap = true,
            rules_version = "layout-rules/1.25.0-reading-4bars",
        )

        /**
         * 演奏模式线距 2.88 mm（spike §2.4 的缩放重排场景）。只改线距，其余规则不变。
         *
         * 注意：这是**线距预设**，与 [com.guitarscore.contract.LayoutMode.PERFORMANCE]
         * （按行裁切的分页行为）是两件正交的事。spike 的「演奏模式」= 两者同时用：
         * `ScoreLayoutEngine(LayoutRules.PERFORMANCE)` + `LayoutMode.PERFORMANCE`。
         *
         * 线距变了，`rules_version` 也必须变（缓存键），所以这里显式带后缀。
         */
        val PERFORMANCE: LayoutRules = LayoutRules(
            staff_space_mm = 2.88,
            rules_version = "layout-rules/1.25.0-space2.88mm",
        )
    }
}
