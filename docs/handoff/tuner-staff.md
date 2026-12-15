# 调音器五线谱参照（C 调高音谱号 + 当前音高）

2026-12-16 · T-0303 工具补强（按用户当日要求）

## 背景

用户希望调音时多一个「谱面参照」：调音器上给一个 C 调的高音谱号，五条线，把当前检测到的
音画成符头，拨弦时能一眼看到「现在是什么音、在五线谱哪条线/间」。原调音器只有六根弦的
音名与音分读数、音孔里的当前弦名，没有五线谱。位置按用户建议放在弦列/音孔的后面（下方），
不挤掉原有读数。

## 决定（详见 ADR-070）

- **谱表**：C 调（无调号）高音谱号，五条线；在谱号下方画一个小 `8`（8vb），表示
  **吉他记谱音高比实际音高高八度**。低音 E2 画成 E3（谱表下方三条加线），六根空弦的音
  才都能收进同一个高音谱表。音名读数仍用实际音高（`TunerReading.noteName`，如 E2）。
- **当前音**：取 `NoteNames.nearest(frequencyHz)` 的最近十二平均律音（与 `noteName` 同口径，
  用平滑后的 `frequencyHz`）；音名用升号体系（C♯/D♯/F♯/G♯/A♯），因为 C 调无调号；黑键音在
  符头左侧画升号。
- **位置表**（实际音高 → 记谱音高 → 相对高音谱表第一线 E4 的线/间步数，0 = 第一线）：

  | 弦 | 实际音高 | 记谱音高 | 谱表位置 |
  |---|---|---|---|
  | 6 | E2 | E3 | −7（三条下加线之下） |
  | 5 | A2 | A3 | −4（下加二线） |
  | 4 | D3 | D4 | −1（下加一间） |
  | 3 | G3 | G4 | +2（第二线） |
  | 2 | B3 | B4 | +4（第三线） |
  | 1 | E4 | E5 | +7（第四间） |

- **加线**：`steps <= -2` 时从 −2 起每隔 2 个线/间步补一条下加线；`steps >= 10` 时从 10 起
  补上加线（A5 需要一条上加线）。标准定弦六根弦落在 −7..+7，全部在一个谱表内。
- **颜色**：读数在 ±5 音分内（`inTune`）时符头和右上方「当前 G3 · 准了」变绿；否则符头为墨色，
  音分/调紧调松仍由音孔内原有大字与左列弦格颜色表达。
- **放置**：`TunerPanel` 的弦列/音孔 `Row` 下面，整宽一行（标题行 + 112dp 画布 + 一行说明）。
  画布不依赖 `core/layout` / `Score`，不产生 Glyph/布局数据，不进入视觉回归基线。
- **降级**：音乐字体不可用时，谱号退化为正文 `G`、符头退化为椭圆、升号退化为 `#`，仍能显示
  当前音的位置。

## 代码落点

- `ios/app/.../tuner/TunerNotation.kt`（新）：`StaffPitch`、`staffPitchForSoundingMidi`、
  `staffPitchForReading`、字母/升号/八度换算。
- `ios/app/.../tuner/TunerPanel.kt`：`TunerStaff` 可组合项、`drawTunerStaff`（用
  `rememberMusicFont` + `ComposeRenderTarget` 画 SMuFL `G_CLEF`/`NOTEHEAD_BLACK`/`ACCIDENTAL_SHARP`
  与谱线、加线），以及主面板底部的调用。
- 调音算法、`TunerReading`、契约、schema、layout 规则/引擎版本、视觉基线均未改。

## 测试与验证

- 新增 `TunerStaffTest` 4 例：标准定弦六根弦的记谱音高与线/间步数；黑键升号与位置
  （C♯4→记谱 C♯5 第三间、A♯2→记谱 A♯3 下加二线、自然 C 同位置无升号）；B3→C4 跨八度
  的线间移动（实际 B3→记谱 B4 第三线，实际 C4→记谱 C5 第三间）；读数用最近实际音高
  （440 Hz → A4 → 记谱 A5，上加一线）。
- `:ios:app:jvmTest` 181→**185**；全仓 `./gradlew jvmTest` 1472→**1476** 全绿（0 跳过）。
- `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过
  （Android 需设 `ANDROID_HOME`）。
- iPad Pro 13 模拟器 Release 包（`--tuner-demo`，不启麦克风）：
  - `--tuner-demo -12`：调音器可见五线谱参照，第 3 弦 G3 → 记谱 G4 落在第二线，
    谱号下有 `8`；右上方「当前 G3」；截图 `assets/ios-tuner-staff-2026-12-16.png`、
    局部 `assets/ios-tuner-staff-zoom-2026-12-16.png`。
  - `--tuner-demo 0`：符头与「当前 G3 · 准了」变绿；局部
    `assets/ios-tuner-staff-intune-2026-12-16.png`。
- 真机：已用 `ios/sign_and_install.sh` 把新包签名安装到 iPad（日志 `App installed`、
  `BUILD SUCCEEDED`）；因设备锁屏，`devicectl` 启动被拒（Locked），未能在真机看界面。
  解锁后可直接启动 `--tuner-demo -12` / `--tuner` 复核；脚本不代输锁屏密码。模拟器验证的
  是同一套 commonMain 绘制代码。Android 未点验。
- G0：代码提交 `d0f79d9` 以 A4 跑完整 G0（含视觉回归，29/29 0 px）通过；文档/状态提交
  以 A0 通过（`VISUAL_SKIP=1`，仅文档改动）。

## 限制

- 只画最近音的**音高位置**，不把 ±几十音分画成音符的上下偏移（音分仍看原有文字/颜色）；
  不画目标弦的虚线/空心参照音；谱号固定 C 调，不随乐曲调号变化；黑键只用升号，不画降号。
- 符头带升号时只按水平间隔错开，不参与加线/谱表的纵向碰撞计算；极端音域（超出一个八度）的
  加线可能超出 112dp 画布。
- `--tuner-demo` 固定第 3 弦，无法用现有参数目视低音 E 的三条下加线；该位置由
  `TunerStaffTest` 的步数断言覆盖。
- 真机实时拨弦、Android 真实触摸未验；无音频时的空谱表只显示谱号/五线谱和「等待拨弦」。
