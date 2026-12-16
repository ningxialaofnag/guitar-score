# 校对页原图缩放、平移与选中自动定位（T-0507）

> 2026-12-16 · A4 · 接在 [人工指法](omr-manual-fingering.md) 之后。
> 只改校对页原图的查看方式；识别、校验、保存与导出均不变。

## 1. 为什么

校对页左栏原图此前只有一种显示方式：整页等比放进卡片。真实的扫描谱上，
指法数字和符头可能很小；用户无法放大对照，只能凭右侧列表和校验提示判断。
编辑区展开后原图还会进一步变小。

本批给原图增加 4 个固定档位和拖动平移，并在放大时把选中的音带回视野。
不引入双指捏合，不改变任何识别坐标；原图框、点选框和右侧列表仍是同一套数据。

## 2. 交互与规则

- 原图上方新增一行：`缩小`、当前百分比、`放大`、`适应`。
  档位是 **100% / 150% / 200% / 300%**，默认 100%；100% 时「缩小」「适应」
  禁用，300% 时「放大」禁用。
- 100% 是整页适应卡片；放大后画布和原图一起等比放大，可在原图区域内上下左右拖动。
  换页会重新识别，档位回到 100%；改音高、时值、撤销/重做等只换乐谱，档位保持。
- 点原图音符框选中音符的行为不变：仍然按最近的识别框中心匹配，
  阈值仍是原来那一套（归一化距离 ≤ 0.015×2）。放大只是画布更大，
  点击先换算回原图的归一化坐标再匹配。
- 换档时把视野放到当前选中的音（没有选中就放整页中心），不留在原图左上角。
- 放大后从右侧列表选中一个**按当前视野看不完整**的音时，自动把它滚到视野中间；
  已经完整可见的音不动，避免在手指下点选时页面跳走。
- 100% 时不做自动滚动；缩放按钮的禁用状态只由档位决定。

## 3. 实现

- 新增 `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingViewport.kt`：
  - `PROOFREADING_ZOOM_STEPS`：`1f, 1.5f, 2f, 3f`；
  - `ProofreadingViewport.fit`：原图等比居中放进画布（从原 `fitRect` 抽出，
    质量检查页也共用）；
  - `ProofreadingViewport.normalizeTap`：画布点击位置 → 原图归一化坐标，供放大后的
    音符框命中。
- `ProofreadingScreen.kt` 的 `PageOverlay`：
  - 用 `BoxWithConstraints` 拿可视区域，画布尺寸 = 可视区域 × 档位；
  - 双向 `horizontalScroll`/`verticalScroll` 支持拖动平移，`Canvas` 仍按
    `ProofreadingViewport.fit` 画原图、音符框与未映射符号框；
  - `LaunchedEffect(zoom)` 负责换档后的居中；
    `LaunchedEffect(selectedNoteId, zoom, viewportWidth, viewportHeight)` 负责选中
    视野外的音时自动滚动。
- `ReadyPanel` 增加 `pageZoomIndex`（按 `model.decoded` 记住，换页重置）与缩放按钮行。
- 未改 `ProofreadingEdits`、校验器、MusicXML 导出、契约或任何 `core/`。

## 4. 验证

- 新增 `ProofreadingViewportTest` 5 例：
  - 1000×2000 图放进 400×400 画布，得到左 100、上 0、宽 200、高 400（居中）；
  - 非法尺寸返回空矩形；
  - 同一张图在 1 倍（400×400）和 2 倍（800×800）画布上，同一相对位置的点击
    换算到相同归一化坐标（0.5 / 0.25）；
  - 画布外点击夹到 0/1，零尺寸画布返回 null；
  - 档位从 1 开始、递增、不重复、末档大于 1。
- `:ios:app:jvmTest` **230 → 235**，全仓 `jvmTest` **1522 → 1527** 全绿；
  `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- Android Pixel Tablet API 36 模拟器真实点击 `n24-app-p01.png`
  （清晰页 64 音、0 错 0 警 0 提）：
  - 初始 100%，`缩小`/`适应` 禁用、`放大` 可用；点两次放大到 200%，
    按钮状态与提示文字正确；再点到 300% 时 `放大` 禁用；缩小、适应可回到 100%；
    全程 64 音、0 错。
  - 200% 选中 `n1-0-1`（原图框 14%,31%），其选中框中心在屏幕 (770,464)。
    在右栏改选 `n1-0-2` 后点原图的 (770,464)，又选中 `n1-0-1`；
    说明放大后的点击仍落在同一音符上。
  - 向左拖动 250 px 后，同一选中框中心从 770 移到 537；再从列表选 `n1-0-2`、
    点原图新位置 (537,464)，仍选中 `n1-0-1`。
  - 把原图拖到第一个音完全不可见（向上、向左各三次），再从列表选 `n1-0-2`，
    0.8 s 后其选中框出现在屏幕 (769,464)，即视野中间；仍 64 音/0 错。
  - 200% 下对 `n1-0-1` 点「＋半音」，记谱 C4→C#4；点撤销回 C4；
    两步后缩放仍显示 200%，64 音/0 错。
  - 截图：`assets/android-omr-zoom-100-2026-12-16.png`、
    `android-omr-zoom-200-2026-12-16.png`（放大的整页与档位按钮）、
    `android-omr-zoom-far-pan-2026-12-16.png`（拖到看不见选中音）、
    `android-omr-zoom-auto-center-2026-12-16.png`（选 `n1-0-2` 后自动滚回中间）。
- G0：代码提交 A4（含视觉回归 29/29 0 px）、测试提交 A4（`VISUAL_SKIP=1`）、
  文档提交 A0（`VISUAL_SKIP=1`）。

## 5. 限制

- 只做 4 个固定档位和拖动平移，没有双指捏合、双击缩放或滚轮/键盘缩放；
  300% 已到上限，再大只会暴露源图分辨率。
- 换页回 100%；档位不会跨页或跨会话保留；只影响校对页，识别前检查页不能缩放。
- 编辑区展开时原图可视高度仍会随编辑控件变矮（既有布局），
  放大和自动滚动只是在这个更矮的窗口里工作；本次没有重排左栏。
- 自动滚动只在选中音不完整可见时触发；在列表里重复点同一个已选中但不在视野里的音
  不会触发（选中状态没有变化）。点原图命中音符时也不会额外居中。
- 只在 Android 模拟器走查；iPad 真机仍锁屏未点验，iOS 模拟器未自动点击，
  手机窄屏未走查。
- 未加载真实扫描页做放大清晰度/对齐的人工走查；识别与导出没有任何改动。

## 6. 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingViewport.kt`（新）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingViewportTest.kt`（新）
- `docs/adr/README.md`（ADR-072）
