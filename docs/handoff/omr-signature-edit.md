# 校对页签名编辑补全：大小调切换 + 自定义拍号（T-0507）

> 2026-12-16。此前调号编辑器只能选 15 个五度圈位置、大小调模式沿用原声明；拍号只有 10 个
> 预设（见 [omr-key-signature.md](omr-key-signature.md)、[omr-time-signature.md](omr-time-signature.md)）。
> 这两处是 N-24 测试者与真实吉他扫描页逐音核对时已知的「界面改不了」缺口，本批补齐，
> 不改识别、校验、导出与契约。

## 1. 改了什么

### 1.1 大小调模式（`ProofreadingEdits.setKeySignatureMode`）

```kotlin
fun setKeySignatureMode(score: Score, measureIndex: Int, mode: KeyMode): Score?
```

- 目标小节已有调号声明 → 替换该小节声明的 `mode`；没有声明 → 按当前生效调号的
  `fifths`（无生效调号按 C 大调 `0`）在该小节**插入**一条带新模式的声明。
- 只改 `KeyMode` 与声明位置，不动五度圈位置、任何音符的 `pitch_midi` / 拼写 / 临时记号、
  时值与 `start_tick`，也不重读音符。
- 只影响声明的生效范围：后续小节自己的调号声明不变（到了那条声明就回到它自己的模式）。
- 生效模式已经是目标模式时返回原对象（不升 `score_revision`）；没有声明且目标是默认大调时同样 no-op。
- 小节下标越界返回 `null`；模式不影响音高，因此不会产生也不消除校验问题。

### 1.2 自定义拍号

- 新增 `timeSignatureDenominators()`（`[1,2,4,8,16,32]`）与
  `isValidTimeSignature(beats, beatType)`（拍数 1..32、分母在上面的集合里），
  界面与 `setTimeSignature` 共用同一形状校验；`setTimeSignature` 另外仍要求名义长度 > 0
  （依赖 `ticks_per_quarter`，例如极小 TPQ + 32 分母会被拒）。
- 10 个常见预设保留；新增「自定义」区：拍数 `−` / `+`（1–32，步进）、分母按钮
  （1/2/4/8/16/32，当前带 ✓）、`应用 N/D`（非法或已是当前拍号时置灰）。
- 语义与原 `setTimeSignature` 一致：只改声明，不改音符时值、小节长度与 `start_tick`；
  改后立即重算校验；走既有 `withEditedScore` 撤销/重做与未保存提示。

### 1.3 界面

- 右栏调号区在 15 个五度圈按钮下新增「调式」行：`大调` / `小调`，当前带 ✓；
  提示「只改调式（大调/小调），不改音高、临时记号与上面的五度圈位置」。
- 右栏拍号区在 10 个预设下新增两行自定义区：第一行拍数步进，第二行分母与 `应用 N/D`；
  行内横向滚动，窄屏不挤压。提示写明拍数范围与分母集合。
- 两个编辑器都作用在「小节选择」当前定位的小节（空小节也能改）。

## 2. 验证

### 2.1 单元测试

`ProofreadingFlowTest` 新增 2 例（258→**260**）：

- `keySignatureModeEditChangesOnlyModeAndPreservesNotes`：D 小调改大调替换声明、五度圈保持、
  事件与校验问题列表完全一致；同模式 no-op；`keyRangesXml` 在第 2 小节插入新声明且后续声明
  不变；无调号声明时默认大调 no-op、改小调插入 C 小调声明；越界返回 null；导出含
  `<mode>major</mode>` 再解析一致。
- `customTimeSignatureAcceptsSevenSixteenAndKeepsNotes`：两小节页（第 1 小节 4/4 占满 16 个
  十六分、第 2 小节 7 个十六分）校验 1 条 `MEASURE_DURATION_MISMATCH`；第 2 小节改 7/16 后
  清零、音符不变、重复设置 no-op、导出含 `<beats>7</beats>` / `<beat-type>16</beat-type>`
  并再解析一致；形状校验与分母列表断言；非法分母仍在 `setTimeSignature` 被拒。

全仓 `jvmTest` **1554** 项 0 失败（+2）；`:ios:app:compileKotlinIosArm64` 与
`:android:androidApp:assembleDebug` 编译通过。G0：代码提交 `ce136f2`（A4，含视觉回归
29/29 0 px）通过；文档/状态提交以 A0（`VISUAL_SKIP=1`）通过。

### 2.2 Android 模拟器（真实点击）

`sdk_gphone64_arm64 / API 36 / 2560×1600`，debug 包装机后走
「识别导入 → 文件 → n24-app-p01.png → 识别前检查 → 开始识别」：

- 校对页 **64 音 / 0 错 0 警 0 提**、识别 9674 ms；14 个可见小节号芯片、调号行、「调式」行、
  拍号 10 个预设与自定义两行都渲染正常。
- 拍数 `+` 三次到 7、分母点 `16` → 按钮变 `应用 7/16`；应用后拍号行显示
  「第 1 小节生效：7/16」，校验变 **16 错**（每小节期望 7/16 的 840 tick、实际 1920），
  顶栏变「保存到曲库（待处理 16）」禁用；点「撤销」回 4/4、**0 错**。
- 点「小调」：调号行显示「**a 小调**」、`小调 ✓`、`大调` 恢复可点；校验仍 **0 错**、谱面
  音符仍 64 个。保存到曲库 `mx-cd91957e7a20891a60383eb86ce38526`，`run-as` 取回
  MusicXML 14989 字节 / 16 小节 / 64 个 `<note>` / 首条调号 `<mode>minor</mode>`、
  `<beats>4</beats>`；`score-lint check` 16 小节 / 64 事件（发声 64）/ **0 问题**。
- 截图：[android-omr-signature-edit-2026-12-16.png](assets/android-omr-signature-edit-2026-12-16.png)
  （调式行 + 自定义拍号行 + a 小调状态；图上是保存前，故标题仍「尚未保存」）。

## 3. 限制

- 拍号没有文本输入框：拍数只能步进，分母只能点 6 个按钮；不含 C/¢ 等特殊拍号字形，
  也不接受非 2 的幂分母（与既有 `setTimeSignature` 口径一致，1/3 之类本来就不合法）。
- 自定义拍号是「先调拍数/分母，再点应用」两步；应用前顶栏不变，容易漏点「应用 N/D」。
- 改调式只写目标小节的调号声明，不追改后续小节自己的声明；没有全谱调式/调号总表。
- 调式只影响 `KeyMode`；不改音高、临时记号、指法或排版。导出/再导入由既有
  `MusicXmlWriter` / 解析器负责，本批未在其它 MusicXML 软件复核。
- 只改当前页校对状态；换页/返回/重启丢失（沿用既有编辑限制）。
- Android 模拟器点验了自定义拍号与调式切换、撤销、保存与导出文件；iPad 真机仍锁屏未点验，
  iOS 只编译；手机窄屏未走查；真实吉他扫描页未逐页核对。
- T-0507 保持 doing：剩余外部验收项（N-24 三人计时、Android 真机耗时、真实吉他扫描页逐音
  真值、homr 权重/训练数据法务确认）见 [t0507-external-acceptance.md](t0507-external-acceptance.md)。

## 4. 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/android-omr-signature-edit-2026-12-16.png`
- 相关：`docs/handoff/omr-key-signature.md`、`docs/handoff/omr-time-signature.md`
