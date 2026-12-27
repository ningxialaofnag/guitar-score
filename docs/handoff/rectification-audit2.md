# 整改第二轮审计修复与复核（2026-12-16）

> 范围：第二轮全量缺陷审计报告 [AUDIT-2.md](../rectification/AUDIT-2.md) 所列发现；
> 对象：`b830717` 的发现 + `d254489` 之后的修复工作区。代码提交：
> `0b09528`（19 文件 / 845 行）。该笔先被远端自动收走；本地随后拆成 18 文件/794 行
> 与 1 文件/51 行两笔均通过 G0 A4，但远端最终保留 `0b09528`，故本文按远端口径记录。
> 追加：`cf93cf4`（3 文件 / 120 行，G0 A4 通过）——浮层盖住时停用谱面双指，
> 删除指法谱的清理逻辑抽成 `deleteScoreAndDependents` 并补 1 例单测。
> 再追加：`af1c706`（1 文件 / 103 行，G0 A4 通过）——保存竞态与队列轻量结果往返 2 例。
> 再追加：`8456251`（3 文件 / 128 行，G0 A4 通过）——iOS 选择器/导出读写移出主线程
> 并保留单槽回调；`7861dc6`（1 文件 / 17 行，G0 A4 通过）——Android 选择器/相机/导出
> 重复触发时不覆盖未完成回调。
> 再追加：`9e6df6a`（1 文件 / 4 行，G0 A4 通过）——iOS 相册读取完成前仍占住选择器槽。
> 本轮**不改契约、不改布局/视觉规则、不改 Android 应用与鸿蒙外壳**。

## 一、修复清单

### P0 / P1

| 编号 | 修复 | 证据 |
|---|---|---|
| P0-1 | 队列结果改为 `QueuedProofreading`（不持有 `DecodedPageImage` 的整页 RGB/bitmap）；打开队列项时按原文件/页重新解码，并只在该 file/page 仍是当前状态时落成校对页 | `App.kt` `QueuedProofreading`/`withoutDecoded`/`withDecoded`；打开路径 `Running("正在载入校对页…")`；解码失败落 `Failed`；`OmrSaveRaceTest` 往返 1 例 |
| P1-1 | 保存期间 `saving=true` 禁用按钮并拒绝重入；写盘用点击时的 `savedModel`，完成后仅当当前模型引用未变才标 `savedScoreId`，否则提示“保存期间乐谱已修改…” | `OmrUiState.Ready.finishSave`；`App.kt` `onSave`；`ProofreadingScreen` 按钮“保存中…”；`OmrSaveRaceTest` 同引用/已修改 1 例 |
| P1-2 | 试听合成增加 `playbackGeneration` 与 `playbackStartJob`；停止/改谱/离开会取消合成并释放音频，代次变化不再起播；构造/装载异常也释放 audio | `ProofreadingDirectScreen` `startPreviewPlayback` / `stopPreviewPlayback` |
| P1-3 | 队列任务增加 `attempt`；`startNext`/`retry` 递增，`progress/complete/fail/cancel` 只在 RUNNING（cancel 含 QUEUED）且 attempt 匹配时生效 | `RecognitionQueue.kt`；`RecognitionQueueTest` 2 例 |
| P1-4 | 原乐谱/识别队列改为盖在看谱页上的浮层，**不卸载 `ReaderScreen`**；打开/返回不再重置页码、缩放、对开、演奏/批注/编辑/练习模式，也不重新求解 | `App.kt` 把两个提前 `return` 分支移到根 `Box` 末尾；ReaderScreen 增加 `modalOverlayOpen`；原浮层根节点消费空白处点击，并禁止隐形手势与双指（`cf93cf4`） |
| P1-5 | 翻译批次只在请求间可取消（在途请求仍会完成，见限制）；待翻译数改用 `entriesNeedingMetadataTranslation`，纯中文/已有译文不计；完成文案用本批真正补齐的 `translatedEntries` | `MetadataTranslation.kt`；`MetadataTranslationTest` 1 例；`App.kt` 翻译 effect |
| P1-6 | `UserLibrary.importScore` 在写盘前用 `isSafeScoreId` 校验 `score_id`（ASCII 字母数字 `._-`，1–80 字符，禁首尾点/`..`） | `UserLibrary.kt`；`UserLibraryTest` 1 例 |

### P2

| 编号 | 处理 |
|---|---|
| P2-1 | 显示选项改为 `onSelectSpread(Boolean)`；单页/双页分别传 `false/true`，目标与当前一致时不改 `spreadOverride` |
| P2-2 | 看谱“显示选项”与校对页时值/指法/和弦/调号/小节错/操作弹层增加更高优先级 `PlatformBackHandler`（仅 Android 生效） |
| P2-3 | 删除指法谱时同时 `annotationStore.clear` 与 `originalLibrary.unlinkScore`，并刷新原乐谱列表；与原删除确认文案一致；清理逻辑抽出便于单测（`LibraryDeletionTest` 1 例） |
| P2-4/P2-5 | 队列完成不再覆盖 `lastOmrFile`；翻译缺失数不再计入纯中文（随 P0-1/P1-5） |
| P2-6 | 原乐谱落盘文件名按 UTF-8 字节预算（255 字节）截断，保留扩展名，不劈开代理对 |
| P2-10 | 原乐谱查看器页码条改为 `LazyRow`，不再一次组合 300+ 个 chip |
| P2-11 | 原乐谱写入改为先写临时文件再原子替换；Android 临时文件不含 `__` 且 `.tmp` 不进列表；链接表写入同样原子替换 |
| P2-13 | `OriginalLibrary.link` 对 `originalId`/`scoreId` 做安全 ID 校验（拒绝 Tab/换行/路径）；备份恢复遇到非法 LINK 记失败并继续其它记录 |
| P2-7 | iOS 文档选择器（曲谱/备份/识别文件）在后台队列读文件，导出在后台写临时文件；结果回主线程。Android 对应路径原本已在后台线程 |
| P2-8 | iOS 曲谱/备份/识别/相册/相机/导出单槽回调增加进行中保护；Android 同 requestCode 的 openDocument/openImagePicker/saveDocument/camera 增加重复触发保护（选择器本身允许重叠打开的场景未做排队） |
| R-3/R-4 | 队列重开解码时标题显示“正在载入校对页…”；试听构造异常释放 audio/player |

## 二、验证（2026-12-16 22:40–23:00）

命令均在仓库根目录执行，JDK 由 `bash _ci/jdk-home.sh` 提供：

- `./gradlew :ios:app:jvmTest`：**343 项 0 失败**（上一版 332；本轮 +11 例）。
- `./gradlew jvmTest`：**1690 项 0 失败**（各模块：core/audio 111、fingering 303、
  layout 301、model 10、musicxml 92、omr 265、righthand 39、semantic 84、theory 32、
  ui 110、ios/app 343）。
- `./gradlew :tools:score-lint:test :tools:omr-onnx:test :tools:omr-corpus:test`：
  **35 项 0 失败**。
- `bash _ci/visual-check.sh`：**33/33，0 px**；基线未重出。
- `./gradlew :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug`：通过
  （`ANDROID_HOME=$HOME/Library/Android/sdk`）。
- `MODE=release bash ios/build_app.sh`：通过；`xcrun simctl install/launch booted`：
  `com.guitarscore.app: 32000` 启动成功，`docs/handoff/assets/rectification-audit2-ios-launch-2026-12-16.png`
  为 iPad Pro 13" 模拟器（2064×2752）曲库截图。

## 三、未验证与已知限制（不要当作已通过）

- 本机 Mac 处于锁屏状态且 Xcode 27 没有可打开的 `Simulator.app` 窗口；只有无头
  `simctl` 截图/启动，**没有做任何点击/手势 UI 验收**。P1-4 状态保持、P2-1 单双页
  选择、P2-2 Android 返回、P2-3 删除后清批注/链接均只经代码审查 + 编译/单测验证。
- iPad 真机用户已外出 3–4 天，本轮未安装/未点验；Android 真机/模拟器也未再跑。
- P2-9（多页 PDF SourceLink 仍是单链接，后保存页会覆盖）未改数据模型；
  P2-12（`OriginalLibrary.entries()` 全量读解析）未做索引缓存。
- R-1：翻译取消只在请求之间生效，在途请求仍跑完；已成功但被取消的批次可能不写缓存；
  iOS 翻译请求无超时/不可取消。R-2：`score_id` 白名单与大小写不敏感文件系统冲突、
  旧备份中的非白名单 id 会恢复失败；本轮未做迁移。R-5：保存期间改谱又撤销回原内容
  仍按引用判为已修改。
- 队列重开校对页的耗时等于一次 2400px 解码；队列结果/进度仍只在内存，退出 App 不续跑。
- D-2（贴符干/符梁数字）未合并；D-3 无手写样本；D-4 无 `photo-1797410850573.jpg`。
- A-4 推弦/预读、A-5 左右手独立开关、E PDF 矢量分块、G-1 iCloud 自动同步/百度 SDK、
  G-3 说明字段翻译/离线引擎仍是已声明的限制。

## 四、快速复核命令

```bash
cd guitar-score
J=$(bash _ci/jdk-home.sh)
JAVA_HOME="$J" ./gradlew :ios:app:jvmTest
JAVA_HOME="$J" ./gradlew jvmTest
JAVA_HOME="$J" ./gradlew :tools:score-lint:test :tools:omr-onnx:test :tools:omr-corpus:test
bash _ci/visual-check.sh
JAVA_HOME="$J" ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```


## 后续补记（2026-12-17 00:10）

- **R-5 已修**：`cc69b12`（A4，2 文件 / 23 行，G0 通过）。`Ready.finishSave` 改为比较
  `model.score` 内容而不是对象引用；保存期间改谱后又撤销回原内容（新的 Score 实例、
  结构相等）会正确标为已保存，内容真的变了仍提示「保存期间乐谱已修改」。
  `OmrSaveRaceTest` 改为「同内容新对象」与「内容真改」两例。
- **P2-12 已修（会话内缓存）**：`f3829ce`（A4，2 文件 / 50 行，G0 通过）。
  `OriginalLibrary` 按 `(id, 文件名)` 缓存原谱页数；缓存命中时 `entries()` 不再
  `store.read` 整份文件重新解析。导入用已读字节预热，删除按 id 失效。新增测试断言
  连续列条目不会增加 `store.read` 次数。**限制**：跨进程重启后的首次扫描仍要解析每份
  原谱一次；未写持久化页数索引文件。
- 全仓 `jvmTest` **1691 项 0 失败**（`ios/app` 343）；视觉 33/33、0 px。
- 仍未修：P2-9（多页 PDF 的 SourceLink 仍单链接，手工保存每页互相覆盖）、
  R-1（翻译在途请求取消/超时）、R-2（`score_id` 大小写与旧备份非白名单 id 迁移）。

## 后续补记二（2026-12-17 00:20）

- **P2-9 已修**：`b5f8b6b`（A4）。链接表改为按页记录（页 0 用旧键，页 n 用
  `原谱id#n`）；队列每页、校对页手工保存都按页写链接；查看器优先打开当前页的指法谱，
  回退时标明页码；从指法谱回原谱跳到对应页；备份/恢复支持复合键。旧单链接仍按第 1 页读取。
- **R-1 已修**：`b5f8b6b`（A4）。翻译器改为可取消接口，Android/JVM 取消时断开
  HttpURLConnection，iOS 改用 NSURLSession（15 秒超时 + 取消 task）；每完成一首
  立即回传快照并落盘，取消/切模式后从偏好存储恢复已完成译文。未完成的那一首不缓存。
- **R-2 已修**：`b5f8b6b`（A4）。新导入拒绝仅大小写不同的 score_id；旧备份中
  非白名单/大小写冲突的 id 迁移为 `legacy-<内容哈希>`，SourceLink 与批注按映射重指向，
  恢复报告计数并在设置页提示。设备上已存在的旧文件不做启动时主动改名。
- 全仓 `jvmTest` **1697 项 0 失败**（`ios/app` 349）；工具 35；视觉 33/33、0 px；
  iOS arm64/iosSimulatorArm64、Android debug 编译通过；G0 A4 通过。
- 未验证：iPad 真机仍锁屏；多页 PDF 逐页保存/翻译取消/旧备份迁移未做真机或真实网络
  自动化点验。详见 [rectification-b12c.md](rectification-b12c.md)。
