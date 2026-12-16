# 校对结果 / 曲库导出 MusicXML

2026-12-16 · T-0507 校对页与曲库出口

## 背景

到上一批为止，App 里识别并校对好的谱只能「保存到曲库」，之后没有界面能把 MusicXML
再写成文件交给别人：

- 外部验收单 §3 要求真人核对完 2–3 页真实吉他扫描后交回 `pXX-corrected.musicxml`；
  没有导出就只能连 Mac 用 `devicectl` 从 App 容器里取，测试者自己交不回来；
- N-24 测试者也一样，校对完的结果要能被取走核对；
- 里程碑 M3 的「转谱出口可用」此前只有练习模式的「导出转谱到曲库」，不是文件出口。

本批加两条 UI 出口：**校对页保存到曲库后**、以及**曲库中每一首用户曲目行**，都可以
通过系统保存面板导出 MusicXML。导出的字节与曲库里的那份完全相同（不重新排版、不改内容），
用「文件」App / 系统保存位置就能取走。

## 交互

### 校对页

- 点过「保存到曲库」后，「已保存到曲库：mx-…」右侧出现「导出 MusicXML」；
- 点击后弹出系统的「保存到文件」面板，默认文件名 `<名字>.musicxml`（见下）、默认位置由系统决定
  （Android 模拟器上是 Downloads）；
- 成功后下方显示「已导出 <文件名>：在系统保存位置或「文件」App 里可以找到。」；
  在系统面板取消不显示任何提示，按钮恢复可点；写入失败显示「导出失败，请重试。」；
- **保存后再修改**（`savedScoreId` 被清空）时按钮随之消失，避免导出与界面不一致的旧内容；
  再次保存后重新出现；
- 导出的是与曲库相同的一份谱（保存时写入 `MusicXMLWriter.write(score)` 的同一结果），
  不会把未保存的改动带出去。

![校对页保存后出现导出按钮并显示导出成功](assets/android-omr-export-proofreading-2026-12-16.png)
![Android 系统「保存到」面板：默认 Downloads、默认文件名 n24-app-p01.musicxml](assets/android-omr-export-documents-ui-2026-12-16.png)

### 曲库

- 用户曲目行（内置示范曲不显示）右侧「删除」旁新增「导出」；
- 点击后同样走系统保存面板，文件名按乐谱标题生成；成功/取消/失败与校对页一致，
  提示显示在曲库标题下方；
- 导出的是 `UserScoreStore.read(id)` 读出的原始 MusicXML 字节，与曲库里完全一致；
  内置曲目属于随包资源，不提供导出。

![曲库用户曲目行的「导出」与成功提示](assets/android-omr-export-library-2026-12-16.png)

## 数据规则

### 文件名 `musicXmlExportFileName(title, sourceName, fallbackId)`

- 名字依次取：乐谱标题 → 来源文件名去扩展名（`n24-app-p01.png` → `n24-app-p01`）→ 曲库 id；
  前一个清洗后为空才用下一个；全部为空返回 `guitar-score.musicxml`；
- 标题/回退值里已带 `.musicxml` / `.xml` 后缀（大小写不敏感）不重复添加；
  只对「来源文件名」剥离任意短扩展名（标题里的 `Op. 60 No. 1` 保持原样）；
- 路径分隔符与 Windows 不能用的字符（`\ / : * ? " < > |`）和控制字符换成 `_`；
- 去掉首尾空白与首尾的点（不能产生空名、目录或隐藏文件，`../../etc/passwd` 也只会得到
  一个普通文件名）；
- 主体最多 60 个 UTF-16 单元，截断时不会留下孤立的高代理；结尾点/空白会在截断后再清一次。

### `exportMusicXmlFile(fileName, bytes) -> (ScoreExportResult)`

`ScoreExportResult` 三态：`SAVED` / `CANCELLED` / `FAILED`；回调在平台主线程。

- **iOS**：写到 `tmp/musicxml-export/<fileName>` 后弹
  `UIDocumentPickerViewController(forExportingURLs:asCopy:)`；delegate 在「已选位置」或
  「取消」时删掉临时文件并回报 `SAVED` / `CANCELLED`；
- **Android**：`AndroidHost.saveDocument` 用 `ACTION_CREATE_DOCUMENT`（SAF）让用户选目录与文件名，
  选中后在后台线程把字节写进返回的 `Uri`；取消回报 `CANCELLED`、写入失败回报 `FAILED`。
  MIME 用全放开通配（与 `openDocument` 同一个坑：DocumentsUI 对 `.musicxml` 会判不可选或擅自
  追加扩展名）；不需要存储权限；
- **jvm**：只用于单元测试，写临时目录 `guitar-score-export/<name>` 视为已保存。

## 验证

- 新增 `ScoreExportTest` 8 例：标题优先与不重复后缀、空白标题回落来源文件名去扩展名、
  再回落 id 与兜底名、非法/控制字符替换、路径分隔符不能逃出目录（POSIX 与 Windows 两种）、
  首尾空白与点裁剪、超长截断且不劈开代理对、标题里的点保持原样；
- `:ios:app:jvmTest` 249→257，全仓 `jvmTest` 全绿；`:ios:app:compileKotlinIosArm64` 通过，
  `MODE=release DEVICE=1 bash ios/build_app.sh` 链接并组装出真机未签名包（新增 UIKit 导出 API
  能通过编译与链接）；`:android:androidApp:assembleDebug` 通过；
- Android 模拟器（sdk_gphone64_arm64 / API 36 / 2560×1600）真实点击 `n24-app-p01.png`
  （识别 9197 ms、64 音、0 错 0 警）：
  1. 保存前没有「导出 MusicXML」；保存后出现（`mx-cd91957e7a20891a60383eb86ce38526`）；
  2. 点导出 → 系统面板（Downloads、`n24-app-p01.musicxml`）→ 保存 → 显示「已导出 …」；
     取回 `/sdcard/Download/n24-app-p01.musicxml` 共 14989 字节，与
     `files/Library/mx-cd91957e…musicxml` **逐字节相同**；
  3. 再次点导出 → 在系统面板按返回 → 回到校对页无提示、按钮恢复可点；
  4. 回曲库点「Adelita (Mazurca) — 教学改编」行「导出」→ 保存 →
     `/sdcard/Download/Adelita (Mazurca) — 教学改编.musicxml` 共 20701 字节，与
     曲库 `mx-c0bb0d6873b76ee13102fd014a0105d0.musicxml` **逐字节相同**；
- 代码提交 `777e950`（A4）G0 通过：写权边界、视觉回归 29/29 0 px、全部测试通过。

## 限制

- iOS 只做了 `iosArm64` 编译与真机 release 链接组装，**没有在 iOS 模拟器/真机上点验导出面板**
  （系统文件选择器的实际展示与取消路径尚未目视）；Android 只验证了模拟器；
- 导出的是**已保存**的内容：未保存修改需先「保存到曲库」，否则按钮不出现；
- 不支持批量导出、不支持一次导出多页为单个文件、没有直接用分享面板（AirDrop/微信等）
  的入口；用户需要用系统保存面板存到文件后再自发；
- 同名文件是否覆盖/改名由系统面板决定（模拟器未走到覆盖提示）；
- 未在 MuseScore 等其他 MusicXML 软件里打开导出的文件复核（内容与曲库文件相同，
  曲库文件此前已被解析/回读验证）；
- 手机窄屏未走查；内置示范曲不提供导出。
