# G-3 外文谱面信息翻译（2026-12-16）

> 范围：只翻译乐谱库里的标题与作曲家；原文不改，谱面、MusicXML、导出与识别链路均不受影响。
> 手动翻译源不可用时保留原文；内置五首用人工核对译文，用户导入曲目才走在线服务。

## 1. 交付

- 三种显示模式：`原文`（默认）/ `中英对照` / `只中文`；设置 → 乐谱显示 → **谱面信息翻译**。
- 原文仍在 `LibraryEntry.title/composer`；译文独立缓存在 `Translation` 的 `MTR2` 文本（NSUserDefaults /
  SharedPreferences 的 `com.guitarscore.translation.cache` / `score_translation_cache`），不写 MusicXML。
- 中英对照：原文在上、译文在下；只中文：没有译文或翻译失败时逐字段退回原文；译文与原文完全相同
  （例如 `C141_0-p1`）时不重复显示。
- 内置五首随包给人工核对译文（例如 `Estudio en Si menor (after Sor)` → **B小调练习曲（据索尔）**），
  不再让机器把「Si menor」误译成「降B小调」；人工译文在合并缓存时覆盖旧缓存。
- 用户导入曲目：只对标题/作曲家中**只含拉丁字母**的文本调用 MyMemory；英文/西班牙文等用
  `langpair=autodetect|zh-CN`。生卒年括号（`Fernando Sor（1778–1839）`）只发姓名，成功后再把年份拼回。
- 失败回退：HTTP 非 2xx、`responseStatus` 非 200、MyMemory 的 `PLEASE SELECT TWO DISTINCT LANGUAGES` /
  `INVALID LANGUAGE PAIR` / 限流提示、坏 JSON 或空译文都视为失败；失败项不写缓存，原文照常显示。
  某首任一字段失败则整首本次不缓存，下次进入非原文模式重试。
- 搜索匹配原文、译文和原文件名；排序仍按原文（已知限制）。
- 加载/翻译在根作用域 `LaunchedEffect` 中执行；切到原文模式会取消正在进行的批次。

## 2. 代码

| 文件 | 作用 |
|---|---|
| `ios/app/.../commonMain/.../MetadataTranslation.kt` | 模式、译文模型、内置人工译文、请求 URL、MyMemory JSON 解析、缓存编解码、显示拼装 |
| `.../MetadataTranslation.ios.kt` | iOS `NSData.dataWithContentsOfURL` 同步 GET（后台线程） |
| `.../MetadataTranslation.android.kt` / `.jvm.kt` | `HttpURLConnection` GET，8 s 连接 / 12 s 读取超时 |
| `.../App.kt` | 根状态、非原文模式补齐缺失译文、缓存合并、库/设置传参、搜索与显示 |
| `.../SettingsScreen.kt` | 三模式切换、状态/失败提示、在线服务说明 |
| `.../ScoreAnnotationPreference.kt` + 三个 actual | 模式与缓存文本持久化；默认 `original` |
| `android/app/src/main/AndroidManifest.xml` | 新增 `android.permission.INTERNET` |

提交：`e7a854e`（实现，G0 A4：11 文件 / 622 行，视觉 33/33 **0 px**）、`dd99bc7`（测试，G0 A4，
VISUAL_SKIP=1，1 文件 / 203 行）、`bffe02b`（内置五首人工核对译文，G0 A4：3 文件 / 49 行，视觉通过）。

## 3. 验证

- 全仓 `jvmTest`：**1679 项 0 失败**（`:ios:app:jvmTest` **332 项 0 失败**，新增 `MetadataTranslationTest` 9 例）；
  三个工具模块另 **35 项 0 失败**；视觉回归 **33/33，0 px**；iOS arm64 / Android debug 编译通过。
- MyMemory 真实请求（2026-12-16）：`Estudio en Do mayor (Op. 60 No. 1)` → `C大调练习曲（作品60号第1首）`；
  响应的 `responseStatus=200` 与 `translatedText` 被解析；`Fernando Sor（1778–1839）` 拆出 `Fernando Sor`
  后成功译回「费尔南多·索尔（1778–1839）」；带混合中文的 `Adelita (Mazurca) — 教学改编` 不发请求。
- Android 模拟器 `sdk_gphone64_arm64/API 36`（2560×1600，debug）真实点击：乐谱页 → `···` → 设置 →
  中英对照；首次 `翻译完成：已补齐 13 首（19 项）`，随后核对 `原文 / 中英对照 / 只中文` 三模式；
  内置 5 首显示人工核对译文，用户导入的 `Adelita ... — 教学改编` / `C141_0-p1` 等按规则保留原文或译文。
- iOS 模拟器 `iPad Pro 13-inch (M5)`（2064×2752，debug）：`defaults` 设 `bilingual` 后启动，首次联网
  补齐 **9 首（10 项）**，内置曲目显示正确译文（含 B 小调）；第二次启动只剩中文用户曲目，
  显示「没有需要翻译的外文标题」。截图均为真实运行。
- 证据：[Android 中英对照](assets/rectification-g3-library-bilingual.png)、
  [Android 只中文](assets/rectification-g3-library-zh-only.png)、
  [Android 设置](assets/rectification-g3-settings-bilingual.png)、
  [iOS 中英对照](assets/rectification-g3-ios-library-bilingual.png)。

## 4. 已知限制

- 只翻译标题与作曲家；MusicXML `source_note` 等「说明」字段尚未进入 `LibraryEntry`，未翻译。
- 用户导入的混合中文+拉丁标题（如 `Adelita (Mazurca) — 教学改编`）按规则跳过，保留原文。
- 依赖 MyMemory 在线服务；首次按条目串行请求，无缓存时 13 首/19 项在模拟器上约数秒到十几秒，
  超时最坏为每项 20 秒；没有离线翻译引擎、批量并发、限流重试/退避和逐项进度。
- 机器翻译对用户曲目仍可能不准确（音乐术语、调名、opus 编号等）；内置五首用人工译文规避，
  但没有用户逐条覆盖/编辑译文的入口。
- 翻译缓存不进入 `.gsbk` 备份（只随本机重算）；切换设备或清缓存后会重新联网翻译。
- 搜索同时匹配原文与译文，排序仍按原文；看谱页顶栏仍显示原文标题。
