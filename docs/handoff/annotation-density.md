# 看谱精简：六线谱全品位数字、隐藏左手圈号、pima 只标难处（T-0301，2026-12-16）

> 用户反馈：校对页截图里，六线谱上方每个音都标了右手 pima（`p i m a` 排成一片），
> 下面又叠着看不懂的圈号，和弦还出现在没有和弦的测试位置，“很密集的信息，实际没啥用”。
> 本批只改显示密度与数据边界，不改指法求解结果。

## 1. 用户看到的三个问题

1. **右手 pima 每个音都有**：截图里一排 `p i m a i m ...`。用户要求只在关键、难的地方偶尔出现。
2. **圈号看不懂**：圈里的 1–4 是左手食指/中指/无名指/小指。用户反馈“看不见、不理解”，
   而且满屏都是。正常看谱不应再出现。
3. **没有和弦的地方出现了和弦**：截图里的 `F#m7b5/E` 是验证人工输入和弦时手点上去的测试数据，
   不是软件猜的；但显示的测试谱并不该带它。软件不应自动给每个音/每小节补和弦。

## 2. 新规则

### 2.1 默认看谱（`PERFORMANCE`）

- **六线谱品位数字全标**（含空弦 `0`）。品位数字是“按哪根弦、哪一品”的唯一承载；
  左手圈号藏掉以后不能再按“把位号 + 圈号”反推品位，否则 TAB 不能照着弹。
- **不显示左手圈号**。需要逐音看/改左右手指法时，进“全部标注”或指法编辑模式（`FULL`）。
- **右手 pima 只在难处出现**。`PimaLabelPolicy` 的判定：
  - 带轮指（tremolo）、轮扫（rasgueado）、泛音（harmonic）等右手技法标记的音；
  - 非常规“手指—弦”组合：拇指 `p` 在 1–3 弦、无名指 `a` 在 4–6 弦、
    食指/中指 `i`/`m` 在 6 弦；
  - 弦号缺失、弦号不在 1..6、或右手字母不是 `p/i/m/a` 的异常数据（保守显示，不把未知当无难度）。
- 换把处仍显示把位号（如 `II`、`V`），见 `PositionLabelPolicy`。
- **和弦名只在源谱显式 `<harmony>` 或人工输入时显示**，不自动生成；同一行里连续的相同和弦名
  只显示一次（切换和弦后再回来仍显示）。显式 `<frame>` 的指板图标记不参与去重。
- 六线谱弦线、TAB 自身节奏字形保持显示。

### 2.2 其他层级

| 层级 | 六线谱品位数字 | 左手圈号 | 右手 pima | 把位号 | 备注 |
|---|---|---|---|---|---|
| `FULL` | 全标（含 0） | 显示 | 全显示 | 换把处 | 校对/编辑用 |
| `PERFORMANCE` | 全标（含 0） | 不显示 | 仅难处 | 换把处 | 产品默认 |
| `MINIMAL` | 不标 | 不标 | 不标 | 换把处 | 弦线 + 把位号 |
| `NONE` | 不标 | 不标 | 不标 | 不标 | 纯五线谱，隐藏六线谱 |

### 2.3 校对页

- “识别校对”页改用 `PERFORMANCE`，不再把一页铺满圈号和 pima。
- 点音符的时值弹层新增“指法”行（按钮“弦 / 品 / 左右手”）：点进去仍可改左手/弦/品/右手；
  六线谱上仍可直点少量保留下来的标记。
- “全部标注”设置与指法编辑模式（`FULL`）不受影响，仍作为显式查看全部指法的入口。

## 3. 代码与版本

- `core/layout/AnnotationLevel.kt`：
  - `showsFretNumbers`：`FULL`/`PERFORMANCE` 为真（含空弦 `0`）；`MINIMAL`/`NONE` 为假；
  - `showsFingering`：仅 `FULL`；
  - `showsPima(...)`：`FULL` 全显示；`PERFORMANCE` 走 `PimaLabelPolicy`；其余不显示。
- 新增 `core/layout/PimaLabelPolicy.kt`：纯显示策略，不改 `FingeringAssignment`。
- `GlyphFactory.insertChordSymbols`：同一行连续相同和弦名去重；显式 `<frame>` 保留。
- `ScoreLayoutEngine.ENGINE_VERSION`：`layout-engine/0.32.0 → 0.33.0`。
  `LayoutRules` 数值不变（仍 `layout-rules/1.21.0`）、`RenderRules` 不变。
- `ios/app`：
  - `ProofreadingDirectScreen` 的排版引擎从 `FULL` 改为 `PERFORMANCE`；
  - 时值弹层加“指法”入口，复用原有指法弹层；
  - `ScoreAnnotationPreference` 的四档说明同步为新口径。

## 4. 与指板图数据层的关系

本批同时完成了指板图的数据层（**契约 1.4.0**，RFC-2026-007）：`HarmonyMark` 增加可选
`frame: ChordFrame?`，MusicXML `<frame>` 的弦/品/手指/横按可解析并导出（见
`docs/adr/README.md` 的 ADR-081）。当前**尚未接入排版/渲染**，所以屏幕上还不会画出指板网格。
这里的边界与用户要求一致：

- 指板图只认源谱显式 `<frame>`，不按根音/性质自动推导，也不在人工输入时自动补；
- 没有显式 `<frame>` 的和弦仅显示和弦名；
- `<degree>`、`<staff>`、非六弦 `<frame>` 等仍整条 `<harmony>` 进 `unparsed_nodes`。

## 5. 验证

- 测试：
  - `core:layout` 283→**289**（新增 `PimaLabelPolicyTest` 4、`AnnotationLevelTest` +1、
    `ChordSymbolGlyphTest` +1）；
  - `core:musicxml` 88→**92**（`MusicXmlHarmonyTest` +4，`<frame>` 往返）；
  - `:ui` 104、`:ios:app` 287 不变；全仓 `jvmTest` **1616 项，0 失败**。
- 视觉：31/31 逐像素通过（`FULL` 视觉基线不变；视觉用例未覆盖新的 `PERFORMANCE` 密度策略，
  由单测与 Android 模拟器截图覆盖）。
- 平台：Android debug 构建安装；iOS arm64 编译通过。
- Android Pixel Tablet API 36 模拟器：重新识别 `n24-app-p01.png`（16 小节/64 音）；
  - 识别校对页现在显示全部六线谱品位数字、无圈号、无 pima、无和弦（原图本来就没有和弦）；
  - 点第一个音 → 时值弹层出现“指法 / 弦 / 品 / 左右手”，点击可进指法面板；
  - 截图：`assets/android-annotation-proofreading-2026-12-16.png`（整页）、
    `assets/android-annotation-proofreading-crop-2026-12-16.png`（谱面）、
    `assets/android-annotation-note-popup-2026-12-16.png`（弹层）。
  - 上一轮验证人工输入和弦时手点的 `F#m7b5/E` 已从模拟器演示谱中删除；这不是软件自动添加的。

![Android 识别校对页：六线谱品位数字全在，无圈号/pima](assets/android-annotation-proofreading-crop-2026-12-16.png)

## 6. 限制

- pima“难处”是显示启发式，不是乐句难度分析：不会按速度、织体或教师标注重排；
  求解器仍为每个音算 pima，只是默认不显示。
- 左手圈号仍存在于 `FULL`/“全部标注”/指法编辑模式；本轮没有改圈号的画法（矢量圆环 + 数字）。
  “圈是什么”的解释已写进此文档和设置说明；若仍嫌难懂，可再决定是否把 `FULL` 也去掉或改成普通数字。
- 和弦名去重只在同一 system 内生效；跨行仍会在新行首次出现（提醒作用）。显式 `<frame>` 不参与去重。
- 指板图的排版/渲染尚未接线；数据层已通，显示见后续批次。
- 未重新在 iPad 真机/模拟器上点验；Android 仅在 Pixel Tablet API 36 模拟器上验证。

## 7. 提交

- 契约 1.4.0：`f93d631`（A0，RFC-2026-007）
- MusicXML `<frame>`：`32fd7c9`（A2）；横按配对 commonMain 修正：`a73445e`（A2）
- 密度策略：`e7da938`、`094656c`（A3）；引擎升版：`3ff9b36`（A3）
- 校对页/设置说明：`83bfd5d`、`aa9cca2`（A4）
