# 校对页未保存离开确认 + 识别前检查页翻页

2026-12-16 · T-0507（校对补全）

## 背景

校对页的识别结果和手工修改只在当前 `OmrUiState.Ready` 里；此前点「返回曲库」、按系统
返回键或换页，会直接重新识别/退出，未保存的识别结果和修改没有任何提示。多页 PDF 先停在
「识别前检查」页时也没有翻页入口，只能返回曲库重新选文件，和文档里「PDF 可翻页」不一致。

本批做两件事：离开有未保存内容的校对页前先确认；把多页翻页补到识别前检查页，且换页后
仍停在检查页，不直接跑模型。

## 规则

- `OmrUiState.Ready` 新增 `hasUnsavedChanges`（`savedScoreId == null`）：识别完成尚未保存、
  或保存后又改过乐谱，都为 true；保存成功后 `savedScoreId` 非空，为 false。
  判断抽成纯函数 `omrHasUnsavedChanges(savedScoreId)`，便于脱离完整模型单测。
- 校对页副标题在 `Ready` 且未保存时追加「· 尚未保存」，保存成功后消失。
- App 在 `ProofreadingScreen` 之上覆盖一个确认浮层（`OmrLeaveConfirmDialog`）：
  - 右上角「返回曲库」/ 系统返回键/安卓返回键：有未保存内容时弹出「本页还没保存」，
    可选「继续校对」或「放弃并离开」；已保存或识别失败/检查中直接离开；
  - 多页校对页「上一页/下一页」：有未保存内容时弹出「第 N 页还没保存」，确认后换页并重新识别；
    已保存时直接换页；
  - 浮层消费点击、不穿透到下层；系统返回键先关闭浮层，再按一次才执行离开确认；
  - 只有确认才丢弃；所有离开/换页路径成功执行后清空待确认动作。
- 多页识别前检查页：右栏顶部新增「上一页/下一页」，换页调用同一个页面解码+质量检查入口，
  显示新页的质量指标，**不**直接启动 OMR；上一页/下一页按当前页码禁用。
- 校对页多页翻页提示改为「换页会重新识别；本页未保存时会先确认」。

## 涉及文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
  （`hasUnsavedChanges`、`omrHasUnsavedChanges`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
  （「尚未保存」、检查页翻页、`OmrLeaveConfirmDialog`、`PillButton` 支持自定义底色）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
  （`OmrPendingLeave`、返回/换页/系统返回的确认拦截）
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
  （新增 1 例，见下）

## 测试与验证

- `:ios:app:jvmTest` 187→**188**；全仓 `./gradlew jvmTest` 1478→**1479** 全绿（0 失败）。
- 新增测试：`unsavedChangesDependOnHavingASavedScoreId`（无用例依赖图片解码；
  `null` 需要确认，保存 ID 不需要确认）。
- `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过。
- **Android Pixel Tablet（API 36）模拟器实测（debug 包，真实 adb 点击/返回键，2560×1600）**：
  - 清晰单页 `omr-guard-page.png`：识别校对页 0 错 0 警，`elapsedMs` 显示 15086 ms；
    副标题显示「· 尚未保存」；点「返回曲库」出现「本页还没保存」浮层，点「继续校对」留在
    校对页且识别内容未丢；改按安卓系统返回键同样出现浮层；
  - 点「保存到曲库」后显示「已保存到曲库：mx-…」，副标题不再带「尚未保存」；再按系统返回键
    直接回曲库，**不**再弹确认；
  - 用同一张清晰页合成 2 页 PDF：识别前检查页「第 1/2 页」点「下一页」后显示「第 2/2 页」，
    仍停在检查页（未出现「正在识别…」）；第 1 页识别完成后点「下一页」出现
    「第 1 页还没保存」浮层，点「放弃并换页」后进入第 2 页识别并得到校对页。
  - 截图：`docs/handoff/assets/android-omr-unsaved-ready-2026-12-16.png`（尚未保存）、
    `docs/handoff/assets/android-omr-unsaved-dialog-2026-12-16.png`（返回确认）、
    `docs/handoff/assets/android-omr-unsaved-switch-2026-12-16.png`（换页确认）、
    `docs/handoff/assets/android-omr-gate-pagination-2026-12-16.png`（检查页第 2/2 页）。
- 已用 `ios/sign_and_install.sh` 重装 iPad 真机包；设备锁屏，未能在真机点开新界面。
  iPad 真机界面验证仍等解锁；iOS 与 Android 共用同一份 commonMain 界面与状态代码。
- G0：代码提交 `71e9da0` 以 A4 跑完整 G0（含视觉回归 29/29 0 px）通过；
  文档/状态提交以 A0 通过（`VISUAL_SKIP=1`，仅文档改动）。

## 限制

- 确认只覆盖 `Ready` 的未保存离开：取消识别（Running）、失败页、检查页没有类似确认；
  识别前检查页换页会直接丢弃当前检查结果（本来就未识别）。
- 识别完成但还没点保存也视为「有未保存内容」，即使用户没改任何音；这是为了保护识别结果。
- 「继续校对」只是关闭浮层，不会自动保存；必须先点「保存到曲库」再离开。
- 撤销历史仍是当前页内存态，离开/换页/保存/重启仍不保留；本批不解决跨页草稿。
- 未保存提示只在顶部副标题与离开确认里，没有单独的脏标记图标；Android 做了真实点击验证，
  iPad 真机因锁屏未能操作。
