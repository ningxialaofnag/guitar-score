# 路线 L-D6k：符杠短桩缺口（beamlet gap）

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-beam-slope.md`](route-beam-slope.md)（L-D6f 斜符杠）、
> [`route-diff.md`](route-diff.md)（L-D6）。

---

## 0. 一句话结论

本批补 L-D6 的「符杠缺口」项：次层只连一根符干的**短桩**（beamlet）在自由端与目标
方向的相邻符干之间留一个水平缺口。组首短桩向右指向下一列，组尾与孤立短桩向左指向
前一列（沿用 L-D6b 的方向）。缺口规则默认 `beam_stub_gap_spaces = 0.50 space`；
短桩名义长度仍是 1.25 space，放不下时按缺口缩短，连一根都放不下时省略该短桩。
跨两根及以上符干的符杠两端本来就接在符干上，几何不变。

新增视觉 `25-beam-stubs`（2 小节、22 事件、99 字形、13 条符杠含 4 根短桩、2 个符尾）；
**旧 24 张逐文件未变**，普通视觉 **25/25 全 0 px**（默认间距下短桩仍 1.25 space，
缺口 0.75 space，既有谱面零变化）。新增 6 例布局测试：`:core:layout:jvmTest`
236→**242**、全仓 `jvmTest` 1431→**1437** 全绿。规则
`layout-rules/1.14.0→1.15.0`（同时把此前滞后的演奏预设
`1.13.0-space2.88mm` 对齐为 `1.15.0-space2.88mm`），引擎
`layout-engine/0.23.0→0.24.0`；契约/schema/MusicXML/`RenderRules` 均未改。

## 1. 设计

### 1.1 缺口规则（`LayoutRules.beam_stub_gap_spaces`）

- 新增字段 `beam_stub_gap_spaces: Double = 0.50`（单位 space，构造期校验 ≥ 0.0）；
  进 `layout_id` 并升 `rules_version`。含义是**短桩自由端**到目标方向**相邻符干**的
  最小净空。
- 为什么不是 0.25：常规事件列的最小间距由 `minimum_event_width_spaces = 1.5 space`
  兜底，短桩 1.25 space 在 1.5 space 间距下只剩 0.25 space；把缺口定成 0.25 永远
  不触发。取 0.50 后，默认 2.0 space 间距（实际还会加弹性项）下保持原长短桩、
  缺口天然约 0.75 space；间距压到 1.5 space 时短桩缩到 1.0 space、正好留 0.50。
- 方向沿用旧实现：次层 run 在**组首**（且不在组尾）向右；**组尾或孤立**向左。
  本批不改方向，避免既有观感跳动。
- 缺口优先于短桩长度：先算「到相邻符干留缺口后的可用宽」，短桩取
  `min(名义长度, 可用宽)`；可用宽 ≤ 0 时**不发射**该短桩（不画 0/负宽字形）。
  参数极端到缺口大于相邻符干间距时，短桩会消失而主符杠仍在——如实记录，不静默
  画出碰符干的短桩。

### 1.2 几何

以 `UP` 符干为例（`DOWN` 同理，符干在符头左侧，几何只差 `stemX` 定义）：

- 组首右指短桩：`x0 = 本符干 x`，`x1 = min(x0 + stub, 下一符干 x − gap)`；
- 组尾/孤立左指短桩：`x1 = 本符干 x + stemThickness`，
  `x0 = max(x1 − stub, 前一符干 x + stemThickness + gap)`；
- 短桩的纵向仍按 L-D6f 斜线在 `x0` 处取外缘，斜率 token 与整组共线；
- 主符杠与跨两列及以上的次层 run 保持 `first.stemX .. last.stemX + stemThickness`，
  不做缺口缩短。

### 1.3 版本与缓存键

- 引擎 `layout-engine/0.23.0→0.24.0`；默认规则 `layout-rules/1.14.0→1.15.0`。
- **顺带修正**：L-D6j 时演奏预设漏升版本，代码仍是
  `layout-rules/1.13.0-space2.88mm`（当时文档写成了 `1.14.0-space2.88mm`）；本批
  代码与文档统一为 `layout-rules/1.15.0-space2.88mm`。这只影响缓存键，不改几何。
- `layout_id` 追加 `beam_thickness_spaces`、`beam_gap_spaces`、
  `beam_stub_width_spaces`、`beam_stub_gap_spaces`：前三个是既有符杠几何字段，
  此前遗漏在哈希之外；第四个是本批新字段。`rules_version` 仍是主键，这里保证
  「同一版本字符串下局部改字段」也换缓存键。
- 契约、`schema`、MusicXML、`RenderRules` 未改；渲染层不新增分支（短桩仍是
  `beam` 字形，宽/位置由布局层决定）。

## 2. 验证

### 2.1 单元测试

`RhythmGlyphTest` 26→**32 例**，新增 6 例：

1. `partial_beam_stubs_leave_a_gap_to_the_adjacent_stem`：16–8–16 在窄间距
   （`minimum_note_spacing_spaces=0.5`、弹性 0，回落 1.5 space 最小宽度）下，两根
   短桩各缩到 1.0 space，自由端到八分符干左右缘各 0.5 space；
2. `default_spacing_keeps_the_full_stub_length`：默认规则下短桩仍 1.25 space，
   自由端缺口大于 0.50 space；
3. `isolated_middle_stub_points_left_and_keeps_its_gap`：8–16–8 中间孤立短桩向左，
   自由端到前一根符干 0.5 space；
4. `stub_is_omitted_when_the_gap_leaves_no_room`：缺口设 1.6 space 时两根短桩都
   不发射，只剩主符杠，且没有 0 宽符杠；
5. `negative_stub_gap_is_rejected`：负缺口构造失败；
6. `stub_gap_rule_participates_in_the_layout_cache_key`：同一 `rules_version` 下
   只改缺口也换 `layout_id`。

`LayoutContractEdgeTest` 的引擎版本断言更新为 `layout-engine/0.24.0`。
结果：`:core:layout:jvmTest` 236→**242**；`:ui:jvmTest` 保持 101；全仓 `jvmTest`
1431→**1437 全绿**（core:audio 111、fingering 303、layout 242、model 10、musicxml 79、
omr 258、righthand 39、semantic 83、theory 32、ios:app 179、ui 101）。

### 2.2 视觉

新增 `25-beam-stubs`：

- m0 三组部分次层符杠：16–8–16（组首向右 + 组尾向左两根短桩，都指向中间八分符干）、
  8–16–8（中间十六分孤立短桩向左）、8–8–16（组尾短桩向左），末尾一个单独八分符尾；
- m1：四个十六分（两层全宽符杠）、16–16–8–8 与 8–16–16（次层跨两根十六分且两端
  都接符干）、单独八分符尾；
- 结构自检：`beam=13`（主 7 + 次层全宽 2 + 短桩 4）、`flag=2`、`stem=22`；
  短桩数 = 4；每根短桩恰好一端接符干，自由端到相邻符干 ≥ 0.5 space；主符杠与
  全宽次层符杠未被缩短；
- 旧 24 张基线**逐文件未变**（`git status` 只有新增 `25-beam-stubs.png` 与
  `manifest.txt` 一行）；普通检查 **25/25 全 0 px**；基线 24→25 张、455→476 KB
  （`wc -c` 合计 488,295 字节，单张 ≤200 KB）；
- 放大目视检查了 m0 的 16–8–16、8–16–8、8–8–16 三组：短桩都在目标符干前留出
  可见缺口，方向未反。

### 2.3 平台编译

`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
`:ios:app:compileKotlinIosArm64` 与 Android `:android:androidApp:assembleDebug`
（`ANDROID_HOME=$HOME/Library/Android/sdk`）通过。

### 2.4 G0

`_ci/g0.sh` 整批通过（角色 A3 实现/测试、A7 视觉、A0 记账）；写权边界与提交规模
检查通过。

## 3. 限制（如实列出）

1. **缺口只约束同组相邻符干**：不检查其它声部或插在中间的装饰音列符干；跨列统一
   voice lane 仍归后续批次。
2. **不参与横向间距**：缺口不反推间距，只缩短短桩；极端窄间距下短桩会变短甚至
   消失（参数可调）。默认谱面间距足够，不受影响。
3. **方向沿用旧口径**：孤立短桩一律向左；没有按节拍位置/离组中心远近选择方向。
4. **缺口是水平距离**：不考虑短桩斜度带来的视觉末端变化；按斜线外缘在 `x0` 处
   取值，渲染层不再二次裁切。
5. **跨多声部位移**：相邻列若因同向声部错位导致符干左右次序颠倒，按几何算出的
   可用宽 ≤ 0 时直接省略短桩，不做方向翻转。
6. **真实出版谱未逐页复核**；没有音符级编辑入口。

## 4. 下一步

1. L-D6 剩余：128 分及更短休止（装饰音类型/符尾已由 L-D6l 补，见 [`route-grace-types.md`](route-grace-types.md)、ADR-064；休止符随后由 L-D6m 补，见 [`route-short-rests.md`](route-short-rests.md)、ADR-065）；
2. 128 分及更短休止（随后由 L-D6m 补上，见 [`route-short-rests.md`](route-short-rests.md)）；
3. 拍号逐行重复风格选项、`C`/`¢`、调号非零→非零还原号；
4. 同向声部跨列统一 voice lane、TAB 是否跟随的裁决；
5. 力度横向分区/发夹线、弧参与 `SystemVerticalExtents`；
6. 真实出版谱逐页视觉抽查。
