# 校对页人工填写与清除指法

2026-12-16 · T-0507 P3 校对补齐

## 背景

OMR 的指法通道只把原谱上的圈号/未圈数字/右手字母识别成**候选**，需要用户点「左N」
「弦N」「p/i/m/a」才写入。若原谱没有印、识别漏检，或想改成一个候选里没有的值，校对页
无法手工填写；误点候选后也只能再点另一个候选覆盖，不能把本音指法清掉。本批给每个
非休止、非装饰音加「改指法」入口，可手工写/清三个通道。

## 交互

- 选中一个音后，「已选」行右侧出现 `改指法`。默认收起，不占左侧编辑区高度；
- 点 `改指法` 展开「人工指法（当前来源：…）」：一行横向滚动按钮，分「左手 1–4」、
  「弦 1–6」「右手 p/i/m/a」三组，另带 `清除本音指法`；
- 点任一按钮只替换对应通道，另外两个通道保持当前值；当前值带 ✓；
- 人工写入后来源变为「人工」；`清除本音指法` 把三个通道、来源和自动置信度一起清空，
  来源回到「无」，清除按钮置灰；
- 换选另一个音时人工指法区自动收起；再次展开仍是当前音的实际值；
- 现有候选行（圈号、圈内弦号、未圈左手、右手字母）保留，候选「采用」仍记 `原谱`；
- 所有修改走 `withEditedScore`，与既有撤销/重做、未保存确认、保存校验一致。

![改指法入口收起](assets/android-omr-manual-fingering-collapsed-2026-12-16.png)
![人工指法展开](assets/android-omr-manual-fingering-expanded-2026-12-16.png)
![人工写入左手 2、弦 3、右手 i](assets/android-omr-manual-fingering-set-2026-12-16.png)
![清除本音指法](assets/android-omr-manual-fingering-cleared-2026-12-16.png)

## 数据规则

### `ProofreadingEdits.applyManualFingering(score, noteId, leftFinger, stringNumber, rightLetter)`

- `leftFinger` 为 1..4 或 null，`stringNumber` 为 1..6 或 null，`rightLetter` 为
  p/i/m/a 或 null；三者**原样**写入 `left_finger` / `string_id` / `right_finger`；
- 只改命中 `noteId` 的非休止、非装饰音事件；未知音、休止、装饰音和任何越界值返回 null；
- 写入时把 `fingering_source` 记为 `FingeringSource.USER`，并清空
  `fingering_confidence`；三通道全空时来源也清为 null，即清除本音指法；
- 目标字段、来源和置信度都已与目标一致时原样返回 `score`，不升修订号，避免产生空的
  撤销步骤；其他情况返回 revision+1 的新 Score；
- 不校验音高与弦号是否相容；矛盾和排序留给既有乐理校验提示；
- 导出沿用 `MusicXmlWriter`：`<string>` / `<fingering>` / `<pluck>`；再解析后三个值仍
  一致（`fingering_source` 本身不入 MusicXML，解析为 null，和既有候选采用一致）。

### 与候选采用的关系

- `applyLeftHandFinger` / `applyStringNumber` / `applyRightHandFingering` 仍把来源记
  `ORIGINAL_PRINT`，本次未改；
- 人工行直接调用 `applyManualFingering`，来源记 `USER`；由于契约一个音只有一个
  `fingering_source`，人工改任一通道会把该音整体来源记为 `USER`。

## 验证

- `ProofreadingFlowTest` 57→58，新增
  `manualFingeringSetsAllThreeChannelsWithUserSourceAndClears`：三通道同时写入、来源
  `USER`、清空置信度、其他事件不变、无 ERROR；导出 `<fingering>2</fingering>`、
  `<string>3</string>`、`<pluck>a</pluck>` 并再解析同值；只改右手时左手/弦保留；
  清除后三通道、来源、置信度全空且导出无三种标记；重复清除不升 revision；越界值、
  未知音、休止符被拒。
- `:ios:app:jvmTest` **229→230**、全仓 `jvmTest` **1521→1522**、三个工具模块 35 个全绿。
- `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，真实 `adb input tap`（`n24-app-p01.png`，识别/校验状态 64 音、0 错 0 警 0 提）：

| 操作 | 观察 |
|---|---|
| 选中 `n1-0-1` | 人工行默认收起；「已选」行右侧有 `改指法` |
| 点 `改指法` | 展开人工指法行；来源 `无`；`清除本音指法` 禁用；校验仍 0 错 |
| 点左手 2 | 显示 `2 ✓`，来源变 `人工`；仍 0 错 |
| 点弦 3 | 显示 `3 ✓`，2 与 3 同时在；仍 0 错 |
| 点右手 i | 显示 `i ✓`；三通道同时在；仍 0 错 |
| 点撤销 / 重做 | 撤销去掉 `i ✓` 而保留 2/3；重做恢复 `i ✓`；来源保持 `人工` |
| 保存并取回 | `mx-cd91957e7a20891a60383eb86ce38526`，MusicXML **15172** 字节、16 小节、64 音；第一音 technical 为 `string=3`、`fingering=2`、`pluck=i` |
| 清除本音指法 | 三个 ✓ 全消失、来源 `无`、清除按钮禁用、校验仍 0 错 |
| 再保存并取回 | MusicXML **14989** 字节；第一音无 technical 指法字段；仍 64 音 |
| `score-lint check` | 两版都 16 小节 / 事件 64（发声 64、休止 0）/ 问题 0 条，退出 0 |
| 撤销清除 | 三通道与来源 `人工` 恢复；仍 0 错 |
| 换选 `n1-0-2` | 人工指法行自动收起；`改指法` 仍在 |

另外重跑了上一批的延音线逐段断开 E2E：四音链 3 个 `断开此段` 都可点、前缀/后缀链、
保存/撤销/重做/整条删除全部通过，确认人工指法默认收起没有挡住延音线区。

截图：`assets/android-omr-manual-fingering-collapsed-2026-12-16.png`、
`android-omr-manual-fingering-expanded-2026-12-16.png`、
`android-omr-manual-fingering-set-2026-12-16.png`、
`android-omr-manual-fingering-cleared-2026-12-16.png`。

## 限制

- 空弦 0 仍按契约不写入（`left_finger=null`），人工行没有 0 按钮；
- 一个音只有一个 `fingering_source`，人工改任一通道会把整音来源标 `USER`；
- 只能编辑当前选中音，没有多选批量；不创建和弦指法、不做音高与弦品相容性校验；
- 不重绘原图上的指法数字，也不把人工值显示到原图框里；
- iPad 真机仍锁屏，未能点验；Android 只验模拟器；手机窄屏未走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
  （`applyManualFingering`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
  （`ManualFingeringControls`、`改指法` 入口与展开状态）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`（`onSetManualFingering` 接线）
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
