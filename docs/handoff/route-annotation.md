# L-D5 / L-D7 / F-D3：标注密度四档与 `needsFretLabel`（引擎侧）

> 依据：《双谱表排版技术路线》§6.4、§7.2（`AnnotationLevel`）、§7.3；差异表
> [route-diff.md](route-diff.md) 的 F-D3、L-D5、L-D7、L-D10、C-3。对应任务卡 T-0301。
> 日期：2026-12-16。

## 1. 结论

- 路线 §7.2 的四档标注（`FULL` / `PERFORMANCE` / `MINIMAL` / `NONE`）已作为**排版输入**
  落地到 `core/layout`：`AnnotationLevel` 枚举 + `ScoreLayoutEngine(rules, annotation)`
  构造参数，由 `GlyphFactory` 决定发射哪些字形。**没有改契约**（`LayoutOptions` 不动）；
  这是 ADR-044 选的「排版选项」，不是契约字段。
- `needsFretLabel` 按路线 §6.4 的「一品一指」前提从 `(fret, position, left_finger)`
  在排版层推导：`fret != position + left_finger − 1` 就是伸展 / 横按加特殊指位 /
  保留音非同步指位；空弦恒不标；缺指法/缺 `position` 时保守标。也没有改契约——
  `FingeringAssignment` 不加字段（F-D3、C-3，见 ADR-044）。
- **默认仍是 `FULL`**：与平台接入前的输出逐字形相同（视觉回归 10/10、差异 0 px）。
  路线把 `PERFORMANCE` 定为产品默认层级；本批不动默认值，等客户端有层级切换入口
  （下一批）再改，避免用户没有退路地被切到「只标例外」。
- 四档只改变**字形集合**：`event_x`、列、断行、分页、`system.y_top/y_bottom` 逐项相同
  （`AnnotationLevelTest.annotation_level_does_not_move_coordinates_or_pagination`）。

## 2. 实现

### 2.1 四档语义（路线 §7.2 表）

| 层级 | 弦线 | 品位数字 | 左手圈号 | 右手 pima |
|---|---|---|---|---|
| `FULL` | 显示 | 全标（含空弦 `0`） | 显示 | 显示 |
| `PERFORMANCE` | 显示 | 仅 `needsFretLabel=true` 的音 | 显示 | 显示 |
| `MINIMAL` | 显示 | 不标 | 不标 | 不标 |
| `NONE` | 隐藏（不发射 `string_line`） | 不标 | 不标 | 不标 |

- `AnnotationLevel` 自带 `showsTab` / `showsFretLabel(needsFretLabel)` /
  `showsFingering` / `showsPima`，过滤只发生在 `GlyphFactory` 发射阶段；
  渲染层无感知、也不允许自行判断层级。
- `NONE` 的小节线只画到五线谱末线（不再向下贯穿空的 TAB 区），高度改为
  `staff_height_spaces × space_px`；其他层级小节线不变。
- **把位号（L-D9）未实现**：`GlyphFactory` 还不发 `position` 字形，所以 `MINIMAL` 现在
  等于「弦线 + 五线谱骨架」；表里的「换把处标」留待 L-D9。
- `NONE` 当时仍保留同一套 system 高度/分页（TAB 区变成空白），不改断行与页数；这条
  有意限制已由 2026-12-16 的 L-D4 纯五线谱重排关闭（`route-pure-staff.md`、ADR-066）。

### 2.2 `needsFretLabel` 推导（路线 §6.4 / F-D3）

`FretLabelPolicy.needsFretLabel(fret, position, leftFinger)`：

| 情况 | 判定 | 说明 |
|---|---|---|
| 空弦 `fret = 0` / `fret = null` | `false` | 路线 L-D7「空弦不显示」 |
| `fret == position + leftFinger − 1` | `false` | 由把位号 + 圈号 + 弦线可推出 |
| 伸展（如把位 5、③ 按 8 品） | `true` | `5+3−1=7≠8` |
| 横按加特殊指位（横按 3 品、④ 伸到 7 品） | 伸出的那个音 `true`，横按本身 `false` | `3+4−1=6≠7`；横按食指 `3+1−1=3` |
| 保留音/非同步指位（相对于当前把位不满足一品一指） | `true` | 同一式子覆盖 |
| 没有指法结果或 `position` 缺失 | `true`（保守） | 不把「不知道」当成「可省略」 |

`LayoutEvent.needs_fret_label` 用**指法结果的 `position`** 与选中后的 `fret`/手指计算；
没有指法结果时回退到 `Event` 自己的弦品但 `position` 未知 → true。`PERFORMANCE` 下
这种「无指法」谱面仍显示所有非空弦品位数字（与 `FULL` 的差别只在空弦 `0`）。

### 2.3 版本与缓存键

- `LayoutEvent.needs_fret_label` 是新派生属性；`Glyph` 仍只有原字段（不加
  `needsFretLabel`，也不改 `Glyph.kind` 字符串集合——`position` 是后续新增）。
- `ScoreLayoutEngine.ENGINE_VERSION` `layout-engine/0.4.0` → `0.5.0`。
- `layout_id` 的 FNV 哈希加入 `annotation.wire`：同输入不同层级必须得到不同缓存键。
- `LayoutRules` 与 `layout-rules/1.2.0` 不变（层级不是几何规则；`space_px` 等不动）。
- `built_from.rules_version` 仍只由 `LayoutRules.rules_version` / `LayoutOptions.rules_version`
  决定。

## 3. 测试

- 新增 `FretLabelPolicyTest` 6 例：自然位置不标、伸展、横按+特殊指位（含横按本身不标）、
  保留音/非同步、空弦恒不标、缺指法保守标。
- 新增 `AnnotationLevelTest` 9 例：`FULL` 全标（含空弦 `0`）、`PERFORMANCE` 只标伸展音、
  `MINIMAL` 保留弦线去标记、`NONE` 隐藏弦线且小节线缩短到谱表、四档坐标/分页不变、
  `layout_id` 区分四档、默认构造等于 `FULL`、无指法时 `PERFORMANCE` 保守、档间字形不同。
- 夹具：`fingeringAssignment` 增加可选 `position`/`barreGroupId`/`isHold`；
  `buildLayout` 增加可选 `annotation`。
- `:core:layout:jvmTest` 64 → **79 全绿**；`:core:layout` 的 `LayoutContractEdgeTest`
  同步版本断言 `0.5.0`。
- G0（A3）：`c95cc12 feat(layout): 标注密度四档与 needsFretLabel 推导（T-0301）`
  —— KMP jvm+iosArm64、视觉回归 10/10（10 个用例差异全部 0 px）、写权 9 文件全在
  A3 范围、契约快照未变；规模 9 文件 / 413 行。

## 4. 限制与下一步

- **平台没有切换入口（已由 §7 平台接入解决）**：本批当时 `ScoreDocumentBuilder` 仍用
  `ScoreLayoutEngine(rules)` 默认 `FULL`，四档只在引擎/测试可用；§7 已接 App 层级切换、
  默认 `PERFORMANCE` 并补了模拟器截图。
- **把位号（L-D9）未做**：换把检测、罗马数字字形、五线谱上方定位都在后续；
  `MINIMAL` 的「只留把位」要等它。
- **pima/圈号纵向分区（L-D8）未做**：当前仍是按弦就近标注 + 逐列避让；`ABOVE_TAB` /
  `BELOW_TAB` 固定分区另开批次。
- `NONE` 已由 L-D4 纯五线谱重排（不占 TAB 竖向空间、按纯谱分页，见 `route-pure-staff.md`）；
  弹性空隙显式压缩/字号缩小/横向滚动（L-D4 其余步骤）未做。
- 标注四档的**视觉基线**：当前 10 个视觉用例都是默认 `FULL`；`PERFORMANCE` /
  `MINIMAL` / `NONE` 的视觉效果需在 App 接入后补截图或渲染用例。
- `needsFretLabel` 是排版层推导，未写回 `FingeringResult`/`FingeringAssignment`，
  指法阶段不知道它；这与路线「由指法阶段输出」的实现位置不同（计算值相同）。
- 无专家/演奏者标定：`PERFORMANCE` 下「哪些算例外」完全依赖指法输出的 `position`
  是否按契约填写；若上游 `position=0` 但实际有按弦音，会把大量音判成需要标。

## 5. 证据位置

- 类型与规则：`core/layout/src/commonMain/kotlin/com/guitarscore/core/layout/AnnotationLevel.kt`、
  `FretLabelPolicy.kt`；
- 发射过滤：`GlyphFactory.kt`（`showsTab` / `showsFretLabel` / `showsFingering` /
  `showsPima`、`barlineDraft`）；
- 引擎与缓存键：`ScoreLayoutEngine.kt`（构造参数、`GlyphFactory` 接线、`buildLayoutId`、
  `ENGINE_VERSION`）；派生态：`LayoutModel.kt` 的 `LayoutEvent.needs_fret_label`；
- 测试：`FretLabelPolicyTest.kt`、`AnnotationLevelTest.kt`，夹具 `TestScores.kt`、
  `LayoutContractEdgeTest.kt`；
- 决策：`docs/adr/README.md` 的 ADR-044；差异表 `route-diff.md` 的 F-D3/L-D5/L-D7/L-D10/C-3；
- 状态：`agents/status.yaml` 的 T-0301。

## 6. 提交与 G0

- `c95cc12 feat(layout): 标注密度四档与 needsFretLabel 推导（T-0301）`
  — A3 G0 通过（KMP jvm+iosArm64、视觉回归 10/10 全 0 px、写权 9 文件全在 A3 范围、
  契约快照未变；规模 9 文件 / 413 行）。
- `90c8ab9 docs(adr): ADR-044 标注四档与 needsFretLabel 推导（T-0301）`
  — A0 G0 通过（4 文件 / 206 行；ADR-044、route-diff、route-annotation、status）。
- `:core:layout:jvmTest` 79 例全绿（新 15 例）；平台编译由 G0 的 KMP 目标
  （jvm+iosArm64）覆盖，完整全仓 `jvmTest` 本批未跑。
- 本小节 `docs(handoff)` 提交只补 G0 结果（T-0301）。


## 7. 平台接入（T-0301 补，2026-12-16）

- **产品默认改为 `PERFORMANCE`**：`ScoreDocumentBuilder.build` / `buildEditHost` /
  `rebuildDocument` 增加 `annotation` 参数（默认 `DEFAULT_ANNOTATION_LEVEL =
  AnnotationLevel.PERFORMANCE`），整页与演奏模式两套排版同时按层级生成。引擎
  `ScoreLayoutEngine` 的默认仍是 `FULL`（视觉回归与引擎测试不受影响）。
- **`ScoreEditHost`** 保存最近一次参与排版的指法结果与当前层级：
  `setAnnotationLevel(level)` 换层级时用同一份指法重排整页+演奏模式并返回新文档
  （指法、播放表、行时间、音符数都不变）；改指法/`reSolveAll` 后沿用当前层级；
  同层级是幂等 no-op。改指法后的重建也带层级。
- **App 偏好**：`ScoreAnnotationSettings` 平台缝——iOS `NSUserDefaults`
  （`com.guitarscore.annotation.level`）、Android SharedPreferences（`display` 文件）、
  JVM 内存实现；未设置时 `PERFORMANCE`，未知/损坏值退回 `PERFORMANCE`。
- **界面**：设置页新增「谱面标注」四档卡片（说明随档变化）；看谱工具栏新增
  「标注·全部/演奏/极简/纯谱」按钮按 `FULL → PERFORMANCE → MINIMAL → NONE → FULL`
  循环切换（记住到偏好）；**进入指法编辑模式强制 `FULL`**（校对场景，含空弦 `0`），
  此时工具栏按钮禁用，退出后恢复用户偏好；层级变化经 `LaunchedEffect` 在
  `Dispatchers.Default` 重排当前文档，不重新求解指法。
- **启动参数**：`--annotation-level <full|performance|minimal|none>`（iOS 模拟器/真机
  验收用）；缺值或未知值返回 null，不覆盖已保存偏好；`--settings` 可直达设置页。
- **测试**：新增 `ScoreAnnotationPreferenceTest` 8 例（wire 回退与默认、内存偏好、
  默认 `PERFORMANCE` 比 `FULL` 少标、四档坐标/分页不变、`NONE` 隐藏弦线与全部标记、
  宿主切换幂等且不改播放表/坐标、改指法/重算保留层级、启动参数解析）；`EditIntegrationTest`
  的 `loadHost` 显式用 `FULL`（它断言全标下的品位/手指字形）。`:ios:app:jvmTest`
  171 → **179 全绿**；`:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug`
  通过。
- **模拟器实测**（iPad Pro 13-inch (M5) / iPadOS 26.5，release 包）：`--open
  sor-op60-no1-c-major` 默认页显示 `标注·演奏`（档位标签在工具栏），品位数字只在
  例外处出现、圈号与 pima 仍在；四档截图
  `assets/ios-annotation-{performance,full,minimal,none}-2026-12-16.png`、
  `assets/ios-settings-annotation-2026-12-16.png`（设置页选中「演奏默认」）；用
  `xcrun simctl spawn booted defaults write com.guitarscore.app com.guitarscore.annotation.level minimal`
  后不带参数启动，显示 `标注·极简`（`assets/ios-annotation-pref-minimal-2026-12-16.png`），
  验证 NSUserDefaults 读取路径。
- **限制**：iOS 模拟器无点击注入，设置页/工具栏点击切换与 NSUserDefaults 写入路径
  未在模拟器点验（读取路径与单元测试已验证）；Android 模拟器本批未起，Android 只过
  编译；把位号（L-D9）未做，`PERFORMANCE` 藏掉自然位置的品位数字却没有把位号可推导
  （这是当前最主要的演奏可读性缺口）；`NONE` 的 TAB 区留白；换层级不重算指法与播放表。

## 8. 提交与 G0（平台接入补）

- `155a220 feat(app): 谱面标注四档接入 App，产品默认 PERFORMANCE（T-0301）` —— A4 G0
  通过（KMP jvm+iosArm64、视觉回归 10/10 全 0 px、17 个改动文件全在 A4 写权内、契约
  快照未变；改动规模 11 文件 / 516 行）。
- 本 docs 提交（ADR-044 补记、route-diff、route-annotation、status）走 A0 G0。


## 9. 后续修订：把位号（L-D9）与物理把位（ADR-045，2026-12-16）

- §2.1 的「把位号（L-D9）未实现」已由后续批次解决：`GlyphFactory` 在换把处发射
  `kind = "position"` 的大写罗马数字，`ui/SystemPainter` 新增绘制；除 `NONE` 外的
  `FULL`/`PERFORMANCE`/`MINIMAL` 都显示，`MINIMAL` 因此成为
  「弦线 + 换把处把位号」。见 [route-position.md](route-position.md)。
- §2.2 的 `needsFretLabel` 公式改用**物理把位** `max(1, position)`（ADR-031、ADR-045）：
  契约 `position=0` 与 `1` 同属第一把位、把位号统一显示 `I`，所以 `position=0` 的
  按弦音（如 ⓶ 按 1 品）在 `I` 下不是自然落点，`PERFORMANCE` 会补标品位数字；
  `FretLabelPolicyTest` 的对应断言已更新，`bundled` 五首共补标 23 个音。
- §4/§7 的「把位号未做、`PERFORMANCE` 无把位可推导」不再适用；其余限制（`NONE`
  仍占 TAB 竖向空间、极端高音+宽把位号可能进入上一行留白、无专家标定）见
  [route-position.md](route-position.md) §4.3。
