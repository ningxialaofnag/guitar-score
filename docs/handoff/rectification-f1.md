# 整改 F-1：forScore 对齐（隐藏控制、手势、长按菜单、屏幕常亮）

> 依据用户 2026-12-16 21:00 的纠正：**能看见的地方要让给谱面；菜单默认隐藏，
> 用单点/双击/长按/滑动等手势叫出来**。研究过程、官方原文与实机截图见
> [rectification-f3.md](rectification-f3.md)。本批没有把“工具栏常驻”当默认。
> 不改 `contracts/`、`UserLibrary` 与 `OriginalLibrary` 的存储语义。

## 1. 落地

### 1.1 看谱页：默认只看谱

- `chromeVisible` 默认 **false**；打开乐谱后顶栏、工具条、翻页条全部不显示，页面
  直接铺满可用宽度（实测单页横屏不再在右边留半屏空白）。
- 单点页面**中间 1/3**：显示/隐藏工具栏；**左 1/3**上一页、**右 1/3**下一页
  （三分区按 forScore 官方 tap-zones 图）。
- 单指横向轻扫（> 20% 页宽且横向明显大于纵向）：翻页；纵向滑动仍滚动页面；
  横向有滚动余量（缩放后）时让位给平移，不误翻页。
- **双击中间**：打开「显示选项」浮层（页面布局 单页/双页、缩放 整页/按宽/100%/−/＋、
  谱面标注五档及提示）；双击两侧翻一页。
- **长按页面**：进入批注模式并显示批注工具条（forScore：tap and hold anywhere to
  annotate）。
- 手势只在纯看谱时生效；批注、指法编辑、实时校准各自沿用原有触摸，不叠加。
- 双页/单页规则：`ReaderSpread.wantsSpread` —— 横屏多页默认双页；**单页谱横屏也单页
  铺满**；用户显式 `--spread`/点「双页」时无条件服从。
- 顶栏（轻点中间后才出现）：左侧返回/原乐谱，中间标题 + `第 x / y 页` 胶囊，
  右侧调音器/节拍器/演奏。

![iPad 实机：打开即只看谱，控制隐藏](assets/rectification-f1-reader-ipad.png)

![Android release：单点中间显示控制](assets/rectification-f1-reader-chrome.png)

![Android release：双击中间显示选项](assets/rectification-f1-display-options.png)

![Android release：长按页面进入批注](assets/rectification-f1-annotate-longpress.png)

### 1.2 乐谱库：主动作与更多、长按菜单

- 顶部只保留 `识别导入` 主按钮 + 调音器/节拍器图标 + `···` 更多；`导入 MusicXML`、
  `导入原乐谱`、`听音自检`、`设置` 收进更多。识别导入里的文件/相册/相机来源页不变。
- 长按用户指法谱：`打开 / 导出 / 删除`；长按原乐谱：`打开 / 识别 / 导出 / 删除`；
  长按内置示范曲只有 `打开`。原谱的「识别」直接进识别前检查。
- 删除统一二次确认（脚本/列表行的既有「删除」也走同一确认，不再一处直删一处确认）。
- 按 Android 返回键先关闭菜单/确认框，不会直接退出 App。
- 面板是应用内模态（统一 iOS/Android），不是原生上下文菜单；没有震动反馈。

![iPad 实机：库顶部收敛](assets/rectification-f1-library-ipad.png)

![更多：导入 MusicXML / 原乐谱 / 听音自检 / 设置](assets/rectification-f1-library-more.png)

![长按用户谱](assets/rectification-f1-menu-score.png)

![长按原乐谱](assets/rectification-f1-menu-original.png)

![删除二次确认](assets/rectification-f1-delete-confirm.png)

### 1.3 设置分组 + 屏幕常亮

`设置` 按 `乐谱显示 / 识别 / 备份与文件 / 隐私与关于` 分组（不搬账号/商店/订阅/Pro）。
`乐谱显示` 第一项新增 **屏幕常亮**（正向开关，默认关）：

- 打开：`setKeepScreenOn(true)`，App 可见期间不自动锁屏；
- 关闭：恢复系统自动锁定；进入演奏模式仍临时保持常亮，退出时按该设置恢复；
- 该开关随 `.gsbk` 备份/恢复，旧备份（`SETTINGS` 只有两个字段）仍能解码。

![iPad 实机：设置分组与屏幕常亮](assets/rectification-f1-settings-ipad.png)

![Android release：打开屏幕常亮](assets/rectification-f1-settings-keepawake.png)

## 2. 验证

- 新增 7 例应用测试：`LibraryMenuTest` 3（用户谱/内置谱/原谱菜单）、
  `ReaderGestureTest` 3（三分区/越界/轻扫）、`ReaderSpreadTest` +1（单页横屏不留半屏）；
  另改 `LibraryBackupTest`（三项设置 + 旧三字段兼容）。
- `:ios:app:jvmTest`：**323 项 0 失败**；全仓 `./gradlew jvmTest`：**1670 项 0 失败**；
  三个工具模块另 **35 项 0 失败**；视觉回归 **33/33、0 px**。
- `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过。
- Android 16 `guitar-tablet`（2560×1600）release 签名包真实注入：
  - 打开 1 页谱：控制默认隐藏、页面铺满；单点中间显示控制；再点隐藏；
  - 双击中间：出现「显示选项」浮层（截图）；
  - 长按 0.9 秒：进入批注，出现「批注中 / 撤销 / 清除本页」；
  - 3 页测试谱（临时导入 96 小节）：右 1/3 点击从 `第 1–2 / 3 页` 到 `第 3 / 3 页`，
    左 1/3 返回 `第 1–2 / 3 页`；左扫/右扫同样翻页；上下滑动不翻页；双指缩放可放大
    （放大后单点中间可再显示控制，做了一次注入复核）；
  - 长按用户谱/原谱、更多菜单、删除确认、Android 返回键关闭菜单均通过；
  - 屏幕常亮：关闭时窗口 `fl` 无 `KEEP_SCREEN_ON`，打开后出现 `KEEP_SCREEN_ON`；
    杀进程重开仍为 `KEEP_SCREEN_ON`；设置值走 SharedPreferences 持久化。
- iPad：iPad Pro 12.9 第 5 代真机 `看谱PAD`（2048×2732）安装最新包，截图确认默认隐藏、
  页面铺满、设置页「屏幕常亮」；iPad Pro 13 模拟器（2064×2752）同样渲染。真机没有
  触摸注入工具，手势只在 Android 上用 sendevent 做了实际注入验证。
- forScore 深挖证据（Mac 15.2.6 + 官方手册）：见
  [rectification-f3.md](rectification-f3.md)；包含控制隐藏/显示、双击显示选项、
  长按批注、手势设置页、自动上锁设置页 7 张直接截图。

## 3. 已知限制

- 未做 forScore 的**角落轻点**、**长按工具栏图标改功能**、**手势自定义页**、
  **双击缩放恢复原大小 vs 缩小显示选项的细分分支**；双击中间一律打开显示选项。
- 未做底部 seek bar/书签/标签/曲目单/Face Gestures/Reflow/第二显示器；显示选项是
  文字面板而不是图标九宫格/背景模糊。
- 双页时两页之间约 10dp 的间隙不属于任何页，点在正中间间隙不翻页；双页手势细节与
  forScore 不完全一致。
- 同时识别双击导致单击中间需等双击判定超时（Compose 标准行为，本批未测主观延迟）。
- 看谱页顶栏不再显示作曲家（forScore 中央显示标题/作曲家/页码；我们只保留标题+页码）。
- 屏幕常亮：Android 只验到 `KEEP_SCREEN_ON` 窗口标志与重启持久化；没有做数十分钟
  真实灭屏计时。iOS 只验证设置项渲染/编译与真机安装，未做长时间 idle 观察。
- 乐谱库长按是应用内模态，无触感反馈；列表行内仍保留删除/导出快捷按钮（与长按菜单
  重复，为了不让老用户找不到）；更多菜单在导入中会临时隐藏「导入 MusicXML」。
- 手势只在纯看谱模式；校对页/编辑/校准/演奏沿用原来的交互。
- 真实老扫描识别、D 识别缺口、G-3 翻译、第二轮全量审计仍未做；iPad 真机手势未点验。
