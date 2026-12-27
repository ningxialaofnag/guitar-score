# H-16：泛音必须落在泛音点，自然泛音与人工泛音分开

> 日期：2026-12-16。依据《五线谱转六线谱技术路线 v1.0》H-16 与
> [route-diff.md](route-diff.md) 的差异表。对应任务卡 T-0203（指法求解）与
> T-0103（MusicXML 往返）。取舍见 ADR-039。

## 1. 路线要求

H-16：标记为泛音的音必须落在泛音点上；自然泛音在 12/7/5/4 品附近，人工泛音
单独处理。H-04 的「音高 = 空弦 + 品数」明确把泛音列为例外，因此泛音不能按普通
音高的按法候选去解，否则会落到一个普通按弦位置。

本批落两段：引擎候选/硬约束（§2）与 MusicXML 的泛音入口（§3）。契约与
`ALGO_VERSION` 未改。

## 2. 引擎：泛音候选与节点表

### 2.1 节点表

新增 `core/model/HarmonicNodes.kt`（A0），指法引擎与 MusicXML 导入共用：

| 触弦节点 | 弦长比例 | 相对空弦/按弦音高的半音 |
|---|---|---|
| 12 品 | 1/2 | +12（八度） |
| 7 品 | 1/3 | +19（八度 + 五度） |
| 5 品 | 1/4 | +24（两个八度） |
| 4 品 | 1/5 | +28（两个八度 + 大三度） |

- 详细方案 §3.7 原来只列 `node = 5/7/12`；路线 v1.0 H-16 明确写出 12/7/5/4，
  本批按路线加入 4 品节点（1/5 弦长的自然泛音点），节点表注释与 ADR-039 均记录。
- 节点 4 与节点 5 是同一个泛音列的不同分音：12=第 2 分音、7=第 3、5=第 4、
  4=第 5。3 品（第 6 分音）不在本批范围。
- 实际发声音高：自然泛音 = 空弦音 + 节点音程；人工泛音 = 空弦音 + 左手品 + 节点音程。

### 2.2 输入模型与归一化

- `FingeringNote` 新增 `harmonic: HarmonicTechnique? = null`（默认 null，旧问题逐位不变）。
- `FingeringSolverImpl.prepare` 从 `LinearEvent.source_event.techniques.harmonic` 带入；
  字段缺省时按源事件兜底：自然泛音的 `node` 可从源 `fret` 取（仅当它是合法节点），
  人工泛音的 `left_fret` 可从源 `fret` 取、`right_node` 可用「目标音高 −（源弦空弦 +
  左手品）」反推 12/7/5/4。显式给出的非法值保持不变，交由候选生成判无解，不静默改成别的节点。
- 纯延音终点也带泛音信息时，配对成功后把泛音回填给被延音的源音（与 H-15 揉弦回填
  同一处），避免「源音普通按法、延音终点泛音」绕过 H-16。
- `FretCandidate` 新增 `soundingMidi`（实际发声音高，默认等于按弦音高）、
  `harmonicNode`（触弦节点）与 `harmonicKind`；普通候选三个字段分别是
  `position.midi / null / null`，旧数据相等性不变。
- 延音相同音高检查、同音不同弦检查、界面指法候选与编辑校验改用 `soundingMidi`，
  因为自然泛音 7/5/4 品节点的实际音高高于该位置的按弦音高。

### 2.3 候选生成

`HarmonicCandidates.candidatesFor` 同时服务束搜索与旋律线首选档，执行顺序与旧实现
相同：先 H-15 过滤空弦，再应用用户锁定（`forcedPlacements` 只在候选集合内过滤）。

- **自然泛音**：候选品位是触弦节点。枚举 `1..6` 弦 × 节点（未指定时 12/7/5/4，
  指定时只允许该节点），只保留「空弦音 + 节点音程 == 目标音高」的位置。
  - E4=64 只有 `(5 弦, 7 品)` 与 `(6 弦, 5 品)` 两个候选；同为 E4 的 1 弦空弦、
    2 弦 5 品等普通按法**不会**进入候选。
  - 指定节点 12 的 E4 在标准定弦上没有任何弦能发出，返回空 → 该事件物理无解。
  - 节点 8（不是泛音节点）返回空。
  - 自然泛音候选不标为横按候选（轻触节点不能充当横按覆盖其它弦）。
- **人工泛音**：候选品位是左手按弦品，`harmonicNode` 记右手触弦节点。只有
  `left_fret` 在 1..19、`right_node` 在节点表内且「空弦 + left_fret + 节点音程 ==
  目标音高」的位置才有候选。
  - 2 弦左手 5 品 + 12 品节点 → E5，候选 `(2 弦, 5 品)`、节点 12、食指；
  - 3 弦左手 5 品 + 7 品节点 → G5，候选 `(3 弦, 5 品)`、节点 7；
  - 缺 `right_node`、`left_fret`、节点非法 → 空候选，不猜普通按法。
- 候选为空时走既有物理无解路径（`unsolvable`），不退回普通音高候选。
- `SoftCostModel.hasOpenAlternative` 对泛音候选直接返回 false：泛音的实际发声音高
  不等于按弦位置音高，不能拿「同音高有没有空弦」算机会成本。
- `FingeringEditSession` 的 `optionsFor` / `apply` / 同和弦校验对泛音事件只接受该
  事件自己的泛音候选集合；界面上不能把泛音改到非节点品位。非法泛音位置返回
  `WRONG_PITCH` 并说明「不是这个泛音可用的触弦节点/按弦品」。

## 3. MusicXML 导入/导出

`MusicXmlImporter` 把 `<technical><harmonic>` 的 kind 与 `<fret>/<string>` 合并：

- **自然泛音**：`<fret>` 是合法节点（12/7/5/4）时写 `harmonic.node = fret`；
  不是节点或没有 `<fret>` 时写 null，让引擎枚举全部节点。`<fret>` 本身仍保留在
  `Event.fret`，所以导出再导入不会丢。
- **人工泛音**：`<fret>` 是左手按弦品，写 `harmonic.left_fret`；触弦节点 MusicXML
  没有数值字段，导入用「实际发声音高 −（该弦空弦 + 左手品）」反推 12/7/5/4，
  写 `harmonic.right_node`。没有 `<string>` 或 `<fret>` 时只能留 null。
- `harmonicKind` 仍是 `NATURAL` / `ARTIFICIAL`，两者不会混用字段：自然泛音只填
  `node`，人工泛音只填 `left_fret/right_node`。
- 导出：`writeTechnical` 在 `Event.fret == null` 时用 `harmonic.node`（自然）或
  `harmonic.left_fret`（人工）补一个 `<fret>`，否则往返会丢掉节点/左手品。
  `right_node` 仍无法直接写进 MusicXML，只能靠再次导入时的音高反推（需要
  `<string>` 与 `<fret>`）。

## 4. 验证

- 引擎新增 `HarmonicConstraintTest` **13 例**：
  1. 自然泛音只枚举真实节点（E4 → 5/7 与 6/5，不含 1 弦空弦）；
  2. 指定节点 5 只留 6/5；指定节点 12 无候选；
  3. 非法节点 8 无候选；
  4. 自然泛音求解读数为节点，不是空弦；
  5. 节点 12 的 E4 物理无解；
  6. 人工泛音左手 5 品 + 12 品节点固定到 2 弦 5 品，节点单独保留；
  7. 人工泛音节点 7 固定到 3 弦 5 品；
  8. 人工泛音缺触弦节点无候选；
  9. 人工泛音求解读数为左手 5 品；
  10. 普通 E4 仍走 1 弦空弦（旧路径不变）；
  11. 契约入口由源 `fret=12` 推出自然节点 12；
  12. 契约入口由目标音高推出人工节点 12；
  13. 泛音只写在延音终点时回填源音并限制到节点。
- MusicXML 新增 `MusicXmlHarmonicTest` **8 例**：自然 12 品/7 品节点、人工
  12 品/7 品节点反推、无节点的自然泛音保持 null、裸人工泛音保持 null、两种泛音
  的导出+往返逐字段相等。
- `:core:fingering:jvmTest` **273 → 286**；`:core:musicxml:jvmTest` **67 → 75**；
  全仓 `jvmTest` **1186 → 1207** 全绿。
- route-metrics（代码层只对泛音分支有变化；语料无泛音）：五首
  72.4/99.7/96.7/0.49，十段 68.0/91.8/95.1/0.46，硬约束 0/0，逐项不变。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- 提交拆成 A0（节点表/ADR/文档）、A1（引擎）、A2（MusicXML）三个独立提交，
  分别用对应角色跑 `_ci/g0.sh`：A0 `148b884`、A1 `d206b4e`、A2 `62bc554`
  均通过（KMP 目标编译、视觉回归 10/10、依赖方向、契约快照、写入边界、提交信息/规模）。

## 5. 限制与未交付

- 详细方案 §3.7 曾把人工泛音列为「降级：不参与优化」；本批按路线 H-16
  「人工泛音单独处理」实现为独立候选通道（参与求解，但只接受合法节点与匹配音高）。
  若作者要求严格降级为仅保留源指法，可再收紧为单弦/单指法，不影响本批的
  节点硬约束与测试。
- MusicXML 的 `<base-pitch/>`、`<touching-pitch/>`、`<sounding-pitch/>` 仍未换算；
  本批按「书写音高 = 实际发声音高」推断节点与人工泛音。若乐谱用 base/touching
  记谱，节点会被判无解或推错，导入器仍会把这些子元素记为未解析节点。
- 自然泛音节点 4 是路线 v1.0 新增的口径；详细方案只列 5/7/12。3 品（第 6 分音）
  不在本批。
- 自然泛音在 `FingeringAssignment` 上没有单独的「泛音标志」字段：引擎用源事件
  `Event.techniques.harmonic` 标记，assignment 只记弦号/品位/手指；因此导出谱面
  是否显示泛音菱形仍由上层根据源事件决定，不在本批 UI 范围。
- 自然泛音按「左手在节点轻触」建模：`left_finger` 非空（节点品 > 0），手型模型
  把它当作一个按弦落位（只是关闭了横按候选）；轻触与实按的力度/保留音差异、
  泛音段的特殊右手分配都未细分。
- 人工泛音的 `right_node` 不进 MusicXML 导出；若源乐谱没有 `<string>`/`<fret>`，
  导入后为无解，不会猜节点。
- OMR 侧尚未识别泛音符号；homr 的 TAB/泛音标记不在本批。
- H-23 已于 2026-12-16 落引擎侧（[route-large-jump.md](route-large-jump.md)、ADR-040）；
  §6.4 空弦按乐句/时值加权仍是后续项。

## 6. 证据位置

- 节点表：`core/model/HarmonicNodes.kt`
- 引擎：`core/fingering/FretCandidate.kt`（`soundingMidi/harmonicNode/harmonicKind`）、
  `HarmonicCandidates.kt`、`FingeringProblem.kt`、`FingeringSolverImpl.kt`、
  `BeamFingeringSolver.kt`、`MelodyLine.kt`、`HardConstraints.kt`、
  `SoftCostModel.kt`、`FingeringEditSession.kt`
- MusicXML：`core/musicxml/MusicXmlParser.kt`、`MusicXmlExporter.kt`
- 测试：`HarmonicConstraintTest.kt`（13）、`MusicXmlHarmonicTest.kt`（8）
- 实跑：`./gradlew jvmTest`、`./gradlew :ios:app:compileKotlinIosArm64
  :android:androidApp:assembleDebug`、`route-metrics` 默认与
  `--dir core-test/route-segments/scores`
- G0：`G0_RANGE=148b884^..148b884 ROLE=A0 bash _ci/g0.sh`、
  `G0_RANGE=d206b4e^..d206b4e ROLE=A1 bash _ci/g0.sh`、
  `G0_RANGE=62bc554^..62bc554 ROLE=A2 bash _ci/g0.sh` 均通过。
