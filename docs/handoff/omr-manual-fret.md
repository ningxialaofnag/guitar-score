# 校对页人工填写品位

2026-12-16 · T-0507 校对补齐

## 背景

五线谱识别不产出品位（`fret` 恒为 null），校对页的人工指法此前只能写「左手 / 弦号 /
右手」三个通道，弦号写进去了却没有品位，导出谱缺 `<fret>`，TAB 与指法求解拿不到一个
可弹的按位，`ScoreValidator` 的同弦冲突（`STRING_FRET_CONFLICT`）也因缺品位而永远不会
触发。本批把品位补成第四个人工通道。

连带修掉上一批记的限制：「连音线改击弦/勾弦/滑音的方向校验只能依据已有弦号/品位，
界面尚不能改品位」——现在可以手填品位了。

## 交互

- 选中一个非休止、非装饰音，点「改指法」展开人工指法区；
- 新增「品」一行横向滚动按钮 **0–19**，当前值带 ✓；与「左手 1–4」「弦 1–6」
  「右手 p/i/m/a」并列；
- 点任一通道只替换对应通道，其余通道（含品位）把当前值传回去保持原值；
- **品位 0 = 空弦**：按契约「空弦为 `left_finger = null`」，点 0 时左手手指同时
  清空（不是在 0 品上挂手指）；再点任一左手按钮也不会把它变成按弦（当前品位还是 0 时
  左手按钮显示不出 ✓），需要先选一个 ≥1 的品；
- 提示行显示当前 `N弦 · N品 · 左N · 右手X`，未定的通道显示「未定」；
- 「清除本音指法」把四个通道、来源与自动置信度一起清空；
- 所有修改走 `withEditedScore`，与既有撤销/重做、未保存确认、保存校验一致。

![弦 2 品 4 写入，来源变人工](assets/android-omr-manual-fret-string-fret-2026-12-16.png)
![再写左手 2：2 弦 4 品 左 2](assets/android-omr-manual-fret-left-finger-2026-12-16.png)
![品 0 空弦：左手手指按契约被清空](assets/android-omr-manual-fret-open-string-2026-12-16.png)
![撤销回上一状态：品 1 与左手 2 一起恢复](assets/android-omr-manual-fret-undo-2026-12-16.png)

## 数据规则

### `ProofreadingEdits.applyManualFingering(score, noteId, leftFinger, stringNumber, rightLetter, fret = null)`

- `fret` 为 0..19 或 null（缺省 null，**不写品位**；界面每次点击都把当前品位一起传回，
  否则会清掉品位）；越界（负数、>19）返回 null；
- 其余校验不变：`leftFinger` 1..4、`stringNumber` 1..6、`rightLetter` p/i/m/a 或 null，
  未知音、休止、装饰音返回 null；
- **空弦不变式**：`fret == 0` 时左手通道一律写 null，不写传入的手指；四个通道全空即
  清除本音指法（来源也清 null，同时清空位）；
- 人工写入把 `fingering_source` 记为 `FingeringSource.USER` 并清空
  `fingering_confidence`；目标字段、来源与置信度都已一致时原样返回 `score`、不升
  revision；
- 导出沿用 `MusicXmlWriter`：新增 `<fret>`；再解析后 `string`/`fret`/`fingering`/`pluck`
  四个值仍一致；
- 品位写入后，同一时刻同一根弦的多个品由 `ScoreValidator.checkStringConflicts` 报
  `STRING_FRET_CONFLICT`（错误），同弦同品不报；同一时刻同一音的弦品互不校验（不检查
  音高与弦品是否相容），留给求解器。

## 验证

- `ProofreadingFlowTest` 70→72，新增两例：
  - `manualFretWritesFretClearsOpenStringFingerAndRoundTrips`：写入 `fret=5`、来源 USER、
    清空置信度、无 ERROR；导出含 `<fret>5</fret>` 再解析同值；同值 no-op；改右手时保留
    品位；`fret=0` 清掉左手手指而保留弦号/右手；清除本音指法连品位一起清空且导出无
    `<fret>`；越界（-1、20）、未知音、休止符被拒；
  - `manualFretMakesSameStringConflictVisibleToTheAnalyzer`：`insertSimultaneousNote` 造出
    同刻两音，分别写同弦 3 品 5/7 → 报 `STRING_FRET_CONFLICT`（ERROR）；都写 5 品不报。
- `:ios:app:jvmTest` **247→249**（`jvmTest` 全仓 + 三个工具模块 0 失败）、
  `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过。

### Android 模拟器实测

Debug 包，真实 `adb input tap`（sdk_gphone64_arm64 / API 36 / 2560×1600，
`n24-app-p01.png`，识别 64 音、0 错 0 警，耗时 9267 ms）：

| 操作 | 观察 |
|---|---|
| 选 `n1-0-1`（C4）→「改指法」 | 展开人工指法（来源无），四行按钮：左手/弦/右手/品 0–19；提示「当前：弦未定 · 品位未定 · 左手未定 · 右手未定」 |
| 点「弦 2」→「品 4」 | `2 ✓`、`4 ✓`，来源变「人工」，当前 `2弦·4品·左手未定·右手未定`；0 错 0 警 |
| 点「左手 2」 | `2 ✓`，当前 `2弦·4品·左2·右手未定`；0 错 |
| 点「品 0」 | `0 ✓`、左手 `2 ✓` 消失（空弦无手指），当前 `2弦·0品·左手未定·右手未定`；来源仍人工、0 错 |
| 「保存到曲库」→ 取回 | `mx-cd91957e7a20891a60383eb86ce38526`，MusicXML **15133 字节**、16 小节、64 音；第 1 小节首音 `<string>2</string><fret>0</fret>`、无 `<fingering>`、无 `<pluck>`；全文件只有这 1 个 `<fret>` |
| `score-lint check` | 16 小节 / 事件 64（发声 64、休止 0、纯延音终点 0）/ 问题 0 条 / 退出 0 |
| 「撤销」 | 回到 `2弦·4品·左2`、`0 ✓` 消失、标题「尚未保存」、0 错 |

截图：`assets/android-omr-manual-fret-string-fret-2026-12-16.png`、
`android-omr-manual-fret-left-finger-2026-12-16.png`、
`android-omr-manual-fret-open-string-2026-12-16.png`、
`android-omr-manual-fret-undo-2026-12-16.png`。

## 复现

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --console=plain :ios:app:jvmTest --tests "com.guitarscore.app.omr.ProofreadingFlowTest"
./gradlew --console=plain jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

## 限制

- 不校验音高与「弦号+品位」是否相容（例如 C4 写成 2 弦 4 品）——这类矛盾留给指法求解器
  的硬约束，`ScoreValidator` 只报同弦同刻多品；
- 品位 0 会清掉左手手指；如果先选了手指再点 0 格，手指会被清掉且需要重新选；
- 只能改当前选中音，没有多选/批量；不创建和弦指法、不联动同音其它成员；
- 不重绘原图上的品位数字，也不把人工值显示到原图框里；
- `applyManualFingering` 按 `note_id` 写，反复谱里同一 `note_id` 的所有出现会一起改；
- iPad 真机仍锁屏未点验；Android 只验模拟器；手机窄屏未走查；真实老扫描谱未逐页走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
  （`applyManualFingering`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
  （`ManualFingeringControls` 品行与当前值提示）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`（`onSetManualFingering` 传回品位）
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- 相关：[`omr-manual-fingering.md`](omr-manual-fingering.md)、[`omr-slur-kind.md`](omr-slur-kind.md)
