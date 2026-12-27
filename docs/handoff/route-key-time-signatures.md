# 路线 L-D6j：调号与拍号（系统前缀）

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-diff.md`](route-diff.md)（L-D6）、[`route-dynamics.md`](route-dynamics.md)（上一批）、
> [`route-position.md`](route-position.md)（系统前缀/谱号占位）。

---

## 0. 一句话结论

本批补 L-D6 的「调号/拍号」项：`Score.key_signatures` 的生效调号在**每个 system 行首**重复，
`Score.time_signatures` 的拍号在**曲首与变化处**显示；小节中途的变化画在该小节线之后。
调号用 `key_signature` 开放 kind（每个升降/还原号一个 SMuFL 临时记号字形，按高音谱号
线位摆放），拍号用 `time_signature` 开放 kind（上下两个数字字形，曲首 `4/4` 等）。
行首签名占用首列前的横向空间；小节中途变化的签名组用**间距下限**撑开，仍不新增第二套
`event_x` 来源。

新增视觉 `24-key-time-signature`（2 小节 7 事件、57 字形、4 调号符号、4 拍号数字）；
普通视觉 **24/24 全 0 px**。**旧 23 张全部重出**——每个既有夹具都在 m0 声明 4/4，现在
曲首会多画拍号、首行缩进加宽；逐张缩略总览并放大检查了 01/07/10/11/15/16/17/23/24。
新增 17 例单元测试：`:core:layout:jvmTest` **226→236**、`:ui:jvmTest` **94→101**、全仓
`jvmTest` **1414→1431** 全绿。引擎 `layout-engine/0.22.0→0.23.0`，规则
`layout-rules/1.13.0→1.14.0`；契约/schema/MusicXML/`RenderRules` 均未改。

## 1. 设计

### 1.1 签名模型（`SignatureModel.kt`）

- `SignatureContext` 从 `Score.key_signatures` / `Score.time_signatures` 按 `measure_index`
  稳定排序，提供：
  - `activeKeyFifths(m)`：m 生效的调号（无条目 = 0，C/Am）；`activeTime(m)`：m 生效的拍号。
  - `systemStartKey(m)`：**每个 system 行首**重复当前生效的非零调号；生效调号为 0 且该
    小节恰是「取消变化」时画还原号。`systemStartTime(m)`：曲首显示生效拍号；之后只有
    本行首小节恰是拍号变化处才显示。
  - `keyChangeAt(m)` / `timeChangeAt(m)`：小节 m 的条目与前一有效值不同才返回变化；
    调号变到 0 时按旧调号线位画**还原号**取消；其它变化只画新调号。
- 调号线位（高音谱号，半 space 步，0 = 最下线 E4）：
  - 升号顺序 `F5,C5,G5,D5,A4,E5,B4` → `[8,5,9,6,3,7,4]`；
  - 降号顺序 `B4,E5,A4,D5,G4,C5,F4` → `[4,7,3,6,2,5,1]`；
  - `fifths>0` 取升号前 n 个、`fifths<0` 取降号前 n 个；`mode` 不改变字形。
- 拍号数字串：分子 `beats`、分母 `beat_type`，支持 `12/8` 两位分子；字形盒宽按上下两行
  中较长的数字串计。
- 宽度函数 `keySignatureWidthSpaces` / `timeSignatureWidthSpaces` /
  `signatureGroupWidthSpaces` 由模型与 `GlyphFactory` 共用，避免两处公式漂移。

### 1.2 布局：行首缩进与断行预算

- 新增 8 个 `LayoutRules` 字段（进 `layout_id`，改任一值必须升 `rules_version`）：
  - `key_signature_symbol_width_spaces=1.0`、`key_signature_symbol_gap_spaces=0.25`；
  - `signature_gap_after_clef_spaces=0.5`、`signature_gap_between_key_and_time_spaces=0.5`；
  - `signature_gap_to_first_column_spaces=0.6`（小节中途，签名组到首列左包络）；
  - `signature_gap_after_barline_spaces=0.3`（小节中途，小节线到签名组）；
  - `time_signature_digit_width_spaces=1.8`、`time_signature_number_height_spaces=2.0`。
- `ScoreLayoutEngine`：
  - 断行预算仍用**全曲最大**行首签名预留（哪一个小节成为行首断行后才知道）；
  - 生成某一 system 时按**本行行首实际签名**计算较小缩进与可用宽；行尾仍贴同一右边界
    （`left + indent + (usable - indent) = 同一边界`），所以后续行仍两端对齐到右边。
  - 行首签名组 = 谱号盒右缘 + `signature_gap_after_clef_spaces` + 调号（若有）+ 调拍间隙
    + 拍号（若有）；首列中心再加 `clef_first_column_gap_spaces`，有临时记号时沿用已有的
    `accidentalClefReserveSpaces` 额外让白。
- **小节中途变化**：引擎对「该小节起有调号/拍号变化」的边界把 `SpacingModel.gaps` 抬高到
  `2 × (首列左包络 + signature_gap_to_first_column + 签名组宽 + signature_gap_after_barline)`
  （`MinWidthModel.extentsSpaces` 与 `SpacingModel` 同源）。`GlyphFactory` 把签名组右对齐到
  「首列 x − 左包络 − 间隙」，小节线仍是相邻两列的中点，因此签名不会跨过小节线或压首列。
  两端对齐只会放大 gap，不会破坏该下限。

### 1.3 发射与渲染

- `GlyphFactory.build` 新增 `signatures: SystemSignatures`：
  - 行首：在谱号占位之后、列块之前发 `key_signature`（每个符号一个；`text` 为
    `sharp`/`flat`/`natural`）与 `time_signature`（上下各一个；`text` 为数字串）；
  - 小节中途：在对应小节线块之后、该列块之前发同样的字形组；
  - 所有签名字形 `event_linear_index = null`（不属任何事件列），x 是显式系统前缀坐标，
    不派生自 `event_x`；四档标注层级（含 `NONE`）都发射。
- `SystemPainter`：`key_signature → drawAccidental`（复用 SMuFL E260–E264 映射、墨迹居中
  与 ♯/♭/♮ 降级）；`time_signature → drawTimeSignature`（SMuFL U+E080–U+E089 逐数字画，
  单个/多位数字按整组墨迹包围盒居中；无音乐字体退回正文字体）。
- `Smufl.timeSignatureDigit` 提供 `'0'..'9' → U+E080..U+E089`；非数字返回 null。

### 1.4 版本与不变式

引擎 `layout-engine/0.23.0`；默认规则 `layout-rules/1.14.0`（演奏预设同步为
`layout-rules/1.14.0-space2.88mm`）；`layout_id` 哈希追加 8 个签名字段。契约、`schema`、
MusicXML、`RenderRules` 均未改。`event_x` 仍只来自列；签名是系统前缀字形，不参与
`VerticalAvoidance`，也不改变断行之外的行内列间距（小节中途变化除外，已写进间距下限）。

## 2. 验证

### 2.1 单元测试

`core/layout` 新增 `SignatureGlyphTest` **10 例**：

1. 曲首拍号为上下两个数字字形、垂直位置（上半部/下半部）、宽度/高度用规则、首列让过拍号；
2. 拍号只在曲首画一次，后续 system 不重复（60 小节多行）；
3. 调号每个 system 行首重复，升号线位 F5/C5，调号在拍号之前；
4. 降号线位 B4/E5/A4（无拍号时首列只让过调号组）；
5. 第 2 小节中途换调号：新调号在小节线之后、首列之前，且边界间距被抬高；
6. 调号变到 0：按旧升号线位画还原号取消；
7. 小节中途换拍号：`4/4 → 3/4`，4 个拍号数字，边界间距被抬高；
8. 无调号/无拍号谱面不发射签名字形，首列仍只让过谱号（兼容旧几何）；
9. 四档标注层级（FULL/PERFORMANCE/MINIMAL/NONE）都发射调号与拍号；
10. `SignatureContext` 的生效值（未排序条目、跨小节沿用、变化检测、行首重复调号）。

`ui` 新增 `SignatureGlyphTest` **7 例**：SMuFL 拍号数字映射（0–9、非法返回 null）；
单个拍号数字墨迹居中；两位数字（"12"）按整组包围盒水平居中且共用基线；无音乐字体退回
正文；调号 `sharp` 用音乐字体墨迹居中；无音乐字体退回 ♭；未知调号 token 跳过不画豆腐块。

结果：`:core:layout:jvmTest` 226→**236**；`:ui:jvmTest` 94→**101**；全仓 `jvmTest`
1414→**1431 全绿**（core:audio 111、fingering 303、layout 236、model 10、musicxml 79、
omr 258、righthand 39、semantic 83、theory 32、ios:app 179、ui 101）。
`LayoutContractEdgeTest` 引擎版本断言更新为 `layout-engine/0.23.0`；
`LayoutLineBreakTest` 的对照视口 330→360（曲首拍号多占 2.3 space，旧宽度装不下 2 小节）；
`LayoutStructureTest` 首行缩进断言改为谱号缩进 + 曲首拍号。

### 2.2 视觉

新增 `24-key-time-signature`：m0 为 D 大调（2 升）4/4 四个四分音符；m1 中途换成
B♭ 大调（2 降）3/4 三个四分音符。共 7 事件、57 字形，其中 `key_signature=4`
（行首 2 升 + 中途 2 降）、`time_signature=4`（行首 4/4 + 中途 3/4）。

- 行首：谱号 → 两个升号 → 4/4 → 首音；中途：小节线 → 两个降号 → 3/4 → 第 2 小节首音；
- 旧 23 张基线**全部重出**（每个夹具都在 m0 声明 4/4；现在曲首会画拍号、首行缩进 +2.3 space）：
  例如 01 字形 36→38、17 202→204、23 57→59；旧清单的 23 张逐张另存于
  `git show HEAD:core-test/visual/baseline/<case>.png` 可对比；
- 普通检查 **24/24 全 0 px**；基线 23→24 张、体积 414→455 KB（新图 18,058 字节）；
  `manifest.txt` 追加一行（24：`glyphs=57`、`key_signature=4`、`time_signature=4`）；
- `core-test/visual/README.md`、`_ci/visual-check.sh`、`core-test/visual/visual.init.gradle`
  与 `VisualMain.kt` 的用例数同步到 24。

### 2.3 平台编译

`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
`:ios:app:compileKotlinIosArm64` 与 Android `:android:androidApp:assembleDebug` 通过
（Android 构建设置 `ANDROID_HOME`）；`_ci/kmp-target-check.sh` 通过。

### 2.4 G0

`ROLE=A3`（实现 + 测试提交）、`ROLE=A7`（视觉提交）、`ROLE=A0`（ADR/差异表/进度）
分别通过写权边界检查；整批运行 `_ci/g0.sh` 通过（KMP 目标编译、视觉回归、提交规模等）。

## 3. 限制（如实列出）

1. **拍号不逐行重复**：只在曲首与变化处画；部分出版谱习惯每行重复拍号，本批未做。
2. **调号非零→非零变化只画新调号**：不补中间的还原号；只有变为 0 才按旧调号线位画
   还原号取消。`mode`（大/小调）不影响字形。
3. **线位固定为高音谱号**：按 G 谱号调号位置表；当前引擎只画 G 谱号，不支持换谱号。
4. **拍号只用数字**：不画 `C`/`¢`（普通拍/切分拍）符号；两位数字（如 12/8）已支持。
5. **断行预算保守**：按全曲最大行首签名宽度断行；没有签名的行会用较小缩进，但可能比
   实际可容纳的更早断行（只影响排版美观，不丢内容）。
6. **小节中途变化依赖间距下限**：签名组右对齐首列左包络；临时记号带出的左包络已计入，
   但同列二度符头右移等极端情况沿用既有宽度模型口径，未单独为签名另加余量。
7. **首列无临时记号时紧贴签名盒**：沿用 `clef_first_column_gap` 的既有口径（与声部谱号
   一样），视觉放大图上拍号与首音间距偏紧但不相交；如需更松要另调首列间隙。
8. **真实谱未逐页复核**：真实出版谱的调号变化/拍号变化、行首重复习惯与缩进观感尚未
   逐页比对；OMR 生成的调号/拍号条目可能缺失，缺失时本批不画对应签名。
9. **无编辑入口**：没有调号/拍号编辑 UI；导入/导出路径不变。
   （2026-12-16 补记：校对页拍号入口见 [`omr-time-signature.md`](omr-time-signature.md)，
   调号入口见 [`omr-key-signature.md`](omr-key-signature.md)。）

## 4. 下一步

1. L-D6 剩余：符杠缺口、装饰音类型/符尾；
2. 拍号是否逐行重复的编辑/风格选项；调号非零→非零补还原号；`C`/`¢` 拍号符号；
3. 真实出版谱逐页视觉抽查（重点看调号/拍号增减与拍号变化）；
4. 同向声部跨列统一 voice lane、TAB 是否跟随的裁决；
5. 力度横向分区/发夹线、弧参与 `SystemVerticalExtents`。
