# 整改 F-3 / F-1 研究：forScore 15.2 的隐藏控制与手势

> 2026-12-16 21:04–21:08，Mac forScore 15.2.6 实机（窗口 1024×768，title
> `80首古典吉他名曲, 258 页中的第 9 页`）+ forScore 15.2 官方 Basics / Settings 文档。
> 这次不用“顶部有哪几个按钮”当结论，而是看它怎样把**控制层**藏起来、用什么手势叫出来。
> 所有截图都是直接观察；官方手册只作交叉验证。

## 1. 先看结论

1. **谱面优先，控制默认隐藏**。官方原文：
   > “To help you get the best view of your music, forScore's controls are hidden by default.”
   实机里点一下谱面，整条顶部工具栏消失，页面立刻向上铺满；再点一下才回来。
   它不是“工具栏本来一直显示、只是可以收起”，而是**常态不显示**。
2. **单击不是到处都一样**。页面横向分成三份：左 1/3 蓝色区上一页，中间 1/3 黄色区
   显示/隐藏控制，右 1/3 蓝色区下一页。官方 tap-zones 图见下。
3. **双击中间不是“开关工具栏”，而是显示选项面板**（显示模式、选项、导航等）。
4. **长按不是菜单，而是直接进批注模式**（官方：tap and hold anywhere on the page
   to annotate）。实机长按约 0.9 秒后出现批注工具条，页面下移让出工具层。
5. **轻扫左右翻页；横屏上下滚动**。官方：swipe left/right 翻页；landscape 页面先按宽
   铺满、向下延伸，上下滑动。
6. **手势本身可在设置里改**：`设置 → 通用 → 手势` 里能看到「轻扫」「连按 ×2 →
   查看显示选项」「点按并按住 → 注解」「角落轻点」。不是写死的几个按钮。
7. **屏幕常亮是设置里的 `自动上锁`**：开启时允许系统锁屏；关闭时只要 forScore 可见
   就不自动锁屏。用户要的“打开开关就一直亮”对应“关闭自动上锁”，我们做成正向命名。

## 2. 官方手册原文（可复查）

- Basics：<https://forscore.co/documentation/basics/>
- Settings：<https://forscore.co/documentation/settings/>
- Auto-lock：<https://forscore.co/kb/auto-lock/>

关键原文：

> “Tap the sides (blue areas) to turn the page, tap the center (yellow area) to show and
> hide the controls, and tap and hold anywhere on the page to annotate.”

> “To help you get the best view of your music, forScore's controls are hidden by default.
> A quick, single tap or click in the middle of the page reveals these controls.”

> “Double tap the center of the page or tap the grid icon in the title bar to show the
> Display Options overlay…”

> “Double-tap while zoomed in to return to the normal size, and double-tap while zoomed
> out to show additional display options.”

> “Double tap the center of the page … Display Options overlay which gives you quick
> access to window-specific options including presentation, layout, and page turning…”

> “In the settings panel you'll find a forScore-specific option called ‘Auto-lock’. If
> enabled, forScore will allow your device's screen to dim then sleep if it's set up to do
> so. If you disable this option, forScore will override the device's settings and prevent
> it from going to sleep as long as forScore is visible on the screen.”

![官方 tap-zones：左右蓝区翻页、中间黄区开关控制](assets/forscore-tap-zones-official-2026-12-16.png)

## 3. 实机直接观察（Mac forScore 15.2.6）

### 3.1 控制隐藏与铺满

- 读取窗口时工具栏在；用真实鼠标点击页面中间后，工具栏整条消失，页面整体上移，
  能看到上一页底部/下一页顶部的连续滚动位置，不再是“页嵌在工具栏下面”。
- 再点中间一次，工具栏回来；窗口标题栏中的 `80首古典吉他名曲, 258 页中的第 9 页`
  保持为标题 + 页码胶囊（Mac 窗口标题即这条）。

![控制隐藏：页面铺满](assets/forscore-controls-hidden-2026-12-16.png)

![控制显示：顶部一条 + 页面](assets/forscore-controls-shown-2026-12-16.png)

### 3.2 双击中间：显示选项

双击中央后出现整屏「显示选项」浮层（模糊/半透明底，图标分组）：
`显示模式`（两个图标）、`选项`、`导航`，下方还有 `第二显示器`。官方把同一个浮层
同时称为 Display Options。

![双击中间：显示选项](assets/forscore-display-options-2026-12-16.png)

### 3.3 长按：进入批注

鼠标按住约 0.9 秒后松开，进入批注模式：顶部出现批注工具栏（笔、颜色、橡皮、文字、
形状、撤销/重做等），页面下移。没有出现“长按菜单”。官方原文也写的是 annotate。

![长按页面：批注工具条](assets/forscore-annotate-longpress-2026-12-16.png)

### 3.4 设置与手势面板

`设置` 浮层顶部是 `通用 → 自动上锁`，开关默认开（红/紫底）。`导航` 组有
`下一个 / 手势 / 翻页员及快速指令 / 翻页效果 / 乐谱之间翻阅 / 双页前进`。
`外观` 组有 `控制 / 菜单` 等。

![设置：通用里的自动上锁](assets/forscore-settings-auto-lock-2026-12-16.png)

`手势` 子页（标签和当前值原样）：

| 组 | 名称 | 当前值/说明 |
|---|---|---|
| 导航 | 轻扫 | 开 |
| 通用 | 连按 ×2 | 查看显示选项 |
| 通用 | 点按并按住 | 注解 |
| Shortcuts | 角落轻点 | 开；点击页面左上角或右上角可访问工具栏该侧最近使用的项目 |

![手势设置：可配置的轻扫/连按×2/长按/角落轻点](assets/forscore-gestures-settings-2026-12-16.png)

### 3.5 其他直接看到的结构

- 顶部控制条中央显示当前曲名和页数，左右是库/书签/列表 + 搜索/音频工具/工具箱；
  次要图标可以长按改功能（官方：“tap and hold either of these icons to change their
  functions”）。
- 底部有 seek bar（拖到任意页；有书签时显示书签名）。控制隐藏时它不出现。
- 左侧栏有「库 / 最近 / 书签 / 标签 / 曲目列表」图标条；本机停在「标记」页
  （`无标记 · 15 项目`）。

## 4. 我们按什么取舍（F-1 落地）

| forScore 行为 | 我们的做法 | 说明 |
|---|---|---|
| 控制默认隐藏，单击中间显示/收起 | 看谱页 `chromeVisible` 默认 false；单击中间开关顶栏/工具条/翻页条 | 不再常驻「显示工具栏」提示；看谱时没有常驻可见控件 |
| 左右 1/3 点击翻页 | 接入 `readerTapZone`：左右各 1/3 翻页，中间 1/3 开关控制 | 纯函数 + 测试；双页时每页各自三分 |
| 轻扫左右翻页 | `readerSwipeZone`：横向 >20% 页宽、且横向明显大于纵向时翻页；横向可滚时让位给平移 | 纯函数 + 测试；上下滑动不翻页 |
| 双击中间显示选项 | 双击中间打开“显示选项”浮层：页面布局（单/双页）、缩放（整页/按宽/100%/−/＋）、谱面标注、提示 | 文字选项，不伪造未实现的图标功能；双击两侧翻一页 |
| 长按页面进批注 | 长按任意页面进入批注模式并显示工具条 | 真实点击验证：adbd sendevent 长按 0.9 s，出现「批注中」 |
| 自动上锁 | 设置 → 乐谱显示 → **屏幕常亮**（正向开关，默认关） | forScore 是反向的 Auto-lock；用户要的是“打开=一直亮”，我们用正向文案；Android 实测 KEEP_SCREEN_ON 标志随开/关出现/消失，重启仍保留 |
| 单页横屏尽量铺满 | `ReaderSpread.wantsSpread`：未显式双页时，单页谱横屏也单页铺满；多页才双页 | 修正横屏单页谱右半空白；用户显式双页仍服从 |
| 顶部标题 + 页码 | 顶栏左返回/原乐谱，中间标题 + `第 x / y 页` 胶囊，右调音器/节拍器/演奏 | 与 forScore 的标题胶囊对齐；不再显示作曲家（看谱页） |
| 库/长按管理 | 乐谱库顶部只留「识别导入」+调音器/节拍器/更多；长按用户谱：打开/导出/删除；长按原谱：打开/识别/导出/删除；删除二次确认；更多里放导入 MusicXML/导入原乐谱/听音自检/设置 | 对齐 forScore 隐藏次级入口；原谱「识别」直接进识别前检查 |
| 设置分组 | 乐谱显示 / 识别 / 备份与文件 / 隐私与关于 | 不搬账号/商店/订阅/Pro |

## 5. 我们这一批没有照搬的

- 没有做**角落轻点**（左上/右上角最近工具），没有做**长按工具栏图标改功能**，也没有做
  可配置手势页；这些都在 forScore 里有，但本阶段先保证核心看谱/编辑/识别链路可用。
- 显示选项是文字面板，不是 forScore 的图标九宫格/背景模糊；没有第二显示器、Face
  Gestures、Reflow、视频输出。
- 没有底部 seek bar / 书签 / 标签 / 曲目单；没有双页时的分别页面边界手势。
- 没有复刻 forScore 的“双击放大后恢复原大小 vs 双击缩小后显示选项”的具体分支；
  我们双击中间一律开显示选项（整页/按宽/100% 可快速恢复）。
- Mac 版与 iPad 版可能有个别手势差异；本清单直接依据官方 15.2 文档 + Mac 实机，
  iPad forScore 未直接点验。
- Mac 窗口标题显示了标题+页码；iPad 的 UI 结构不完全等同于 Mac 版。
