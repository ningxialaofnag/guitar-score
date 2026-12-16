# 整改进度与证据

> 只记数字和证据；未验证就写未验证。批次定义见 [PLAN.md](PLAN.md)。

## 起点（2026-12-16 夜，整改前）

- HEAD：`d6fad3a`（G-1 代码；本文档提交随后）
- 契约 1.4.0；布局引擎 0.36.0；规则 1.23.0；渲染规则 1.6.0
- 全仓 `jvmTest`：**1724 项 0 失败**
- 视觉回归：**33/33，0 px**
- iOS arm64 编译通过；Android debug 构建/安装通过
- iPad 实机“看谱PAD”在线；iPad 模拟器可用；Mac 版 forScore 已安装
- 已知：`ChordFrame` 数据层已能解析/导出 MusicXML `<frame>`，但未排版/未渲染；
  当前曲库只含指法谱，原乐谱库未做；校对页直接版未接回部分旧功能。

## 批次记录

| 批次 | 状态 | 提交 | 测试/视觉/G0 | 证据 | 已知限制 |
|---|---|---|---|---|---|
| B0 计划 | 完成 | 9f096c9（A0） | G0 通过（5 文件 / 394 行，docx/图不计） | [执行手册](README.md)、[计划](PLAN.md)、源手册副本 | 日期是目标；P1 可能顺延 |
| B1 A-1 排版基线 | 完成 | ba37ca3（A3）/ 991df71（A7） | 全仓 `jvmTest` **1618 项 0 失败**（layout 291）；视觉 **31/31、0 px**；iOS arm64 / Android debug 编译通过；G0 A3/A7 通过 | [rectification-a1.md](../handoff/rectification-a1.md)、[前后对比图](../handoff/assets/a1-typography-before-after-2026-12-16.png)、31 张新基线 | 符头实际墨迹仍为 Bravura 标准约 1 ss；H/P/sl 技法字母保持 1.30 em 以留在弧带；整页容量 6→5 行；默认 PERFORMANCE 圈号/pima 显示策略未改（A-5 只补图例/开关）；本批无 iPad 界面截图 |
| B2a 弦名/小节号/描边 | 完成 | b9021b2（A3）/ 0c74d51（A7） | 全仓 `jvmTest` **1623 项 0 失败**（layout 294、ui 106）；视觉 **31/31、0 px**；iOS arm64 / Android debug 编译通过；G0 A3/A7 通过 | [rectification-a2a.md](../handoff/rectification-a2a.md)、31 张新基线 | 小节号只标本行首小节、弦名固定标准调弦；A-2 的 TAB 节奏开关/纯 TAB/三连音 `3` 未做；A-4 推弦/预读缺 contracts 字段；A-5 图例/开关未做；描边在 1x 预览偏重；未上 iPad |
| B2b 仅六线谱/三连音/TAB 节奏开关/图例 | 完成 | 1565c9f（A3）/ cd4d051（A7）/ c94ebf0（A4） | 主仓 `jvmTest` **1633 项 0 失败**（layout 301、ui 108、ios/app 288）+ 工具 35 = 1668；视觉 **33/33、0 px**（旧 31 张未变）；iOS arm64 / Android debug 编译通过；G0 A3/A7/A4 通过 | [rectification-a2b.md](../handoff/rectification-a2b.md)、[32-tab-only](../handoff/assets/rectification-32-tab-only.png)、[33-tab-triplet](../handoff/assets/rectification-33-tab-triplet.png)、33 张基线 | A-4 推弦/预读仍缺 contracts 字段；TAB_ONLY 不画调号/拍号；三连音仅按 duration 推断；TAB 节奏开关只在渲染层；A-5 无左右手独立开关；未上 iPad |
| B2c 左手圈内数字放大 | 完成 | 1f74250（A3）/ bb8d600（A7） | 主仓 `jvmTest` **1635 项 0 失败**（ui 108→110）+ 工具 35 = 1670；视觉 **33/33、0 px**（28 张含圈号的基线重出）；iOS arm64 / Android debug 编译通过；G0 A3/A7 通过 | [rectification-a2c.md](../handoff/rectification-a2c.md)、[改前/改后对比](../handoff/assets/rectification-a2c-fingering-before-after.png) | 只放大圈内 1–4 数字（0.78→1.75，SMuFL 墨迹约 0.383 em）；圆环/品位数字不变；正文回退仍 0.78；未上 iPad 真机 |
| A-2 追加：品位数字去方框 | 完成 | e810548（A3/A7 合并提交） | 全仓 `jvmTest` **1720 项 0 失败**（ui 110；改断言：默认无 ink 细边，显式打开仍四边）；视觉 **33/33、0 px**（31 张基线重出）；Android debug 编译通过 | [rectification-a2a.md](../handoff/rectification-a2a.md) 追加纠正节、[33-tab-triplet 新基线](../../core-test/visual/baseline/33-tab-triplet.png) | 用户纠正：品位数字不要方框；`fret_digit_outline` 默认 false，`cut_string_line_under_fret` 保持 true（弦线断口）；Rendering 规则 1.6.0；`contracts/` 未改 |
| B3a 校对页缩放 + 红标解释 | 完成 | 650e50a（A4） | 全仓 `jvmTest` **1709 项 0 失败**（ios/app 288→295，新增 7 例）；视觉 **33/33、0 px**；iOS arm64 / Android debug 编译通过；Android Pixel Tablet API 36 模拟器真实点击 | [rectification-b3a.md](../handoff/rectification-b3a.md)、[318% 平移](../handoff/assets/rectification-b3a-zoom-pan.png)、[红标解释](../handoff/assets/rectification-b3a-red-explanation.png) | 仅校对页：整页/按宽/100%/−/＋、二维滚动、双指缩放/平移（B3b 起已用 sendevent 验证 130→260%）；看谱页当时未改；iPad 未点验 |
| B3b 看谱页缩放 + 双指 | 完成 | c4baba0（A4） | 全仓 `jvmTest` **1715 项 0 失败**（ios/app 295→301，新增 6 例）；视觉 **33/33、0 px**；iOS arm64 / Android debug 编译通过；iPad 模拟器 release + Android 注入两指 | [rectification-b3b.md](../handoff/rectification-b3b.md)、[iPad 按宽 196%](../handoff/assets/rectification-b3b-ipad-reader.png)、[Android 双指 86→151%](../handoff/assets/rectification-b3b-android-pinch.png) | 看谱页整页/按宽/100%/−/＋；双指缩放+平移；100% 改按物理像素口径；高系统负载下 400ms 求解硬预算会让 debug 读谱失败（iPad debug/Android debug 均遇到；release/降负载后成功）；批注在双指下未单独视觉比对；未上 iPad 真机 |
| C-2/3/4 校对操作菜单 | 完成 | 1fd4ee8（A4） | 全仓 `jvmTest` **1715 项 0 失败**；视觉 **33/33、0 px**；iOS arm64 / Android debug 编译通过；Android Pixel Tablet API 36 模拟器真实点击 | [rectification-c234.md](../handoff/rectification-c234.md)、[操作菜单](../handoff/assets/rectification-c234-actions.png)、[后插音](../handoff/assets/rectification-c234-after-insert.png)、[拆分后](../handoff/assets/rectification-c234-after-split.png) | 接入删除/前插后插音/前插后插休止/音换休止/休止换音/拆分/合并/延音线/连音线；C-1/C-5/C-6 由下一行补齐；延音/连音完整点击链路、iPad 真机未验 |
| C-1/5/6 试听与空白调号/拍号 | 完成 | 2975f95 + 02ad0d5（A4） | 全仓 `jvmTest` **1720 项 0 失败**；视觉 **33/33、0 px**；iOS arm64 / Android debug 编译通过；Android Pixel Tablet API 36 调试包真实点击 | [rectification-c156.md](../handoff/rectification-c156.md)、[试听](../handoff/assets/rectification-c156-playback.png)、[从选中音](../handoff/assets/rectification-c156-from-selected.png)、[调号/拍号弹层](../handoff/assets/rectification-c156-signature-popup.png) | 试听接入并从选中音起播；谱首空白打开调号/拍号，C 大调可加调号；试听无暂停/seek/光标、音源为占位合成；空白入口只在系统左端；iPad 真机未验 |
| B4 审计第 1 轮（A/B） | 完成 | c639b1c（A4） | P0 0；P1 4/4 修复；P2 7/10 修复；全仓 `jvmTest` **1716 项 0 失败**（ios/app 301→302）；视觉 **33/33、0 px**；iOS arm64 / Android debug 编译通过；Android release 模拟器复核双指/批注/模式；G0 A4 通过（docs 文件另行 A0） | [AUDIT-1.md](AUDIT-1.md) | 4 项 P1：错处自动回滚、整页/100% 模式、双指重取基线、批注双指串笔；P2 剩余工具栏窄屏宽度与多页翻页纵向复位未实测 |
| E 原乐谱库 / 查看 / SourceLink | 完成 | 2277fc1 + 04a5324（A4，拆两笔；431 + 618 行） | 全仓 `jvmTest` **1720 项 0 失败**（`OriginalLibraryTest` 4 例）；视觉 **33/33、0 px**；iOS arm64 / Android debug 编译通过；Android release 模拟器真实点击图片/84 页 PDF/识别/双向 SourceLink | [rectification-e.md](../handoff/rectification-e.md)、[乐谱页](../handoff/assets/rectification-e-home.png)、[原乐谱筛选](../handoff/assets/rectification-e-original-filter.png)、[PDF 84 页](../handoff/assets/rectification-e-pdf-viewer.png)、[识别链接](../handoff/assets/rectification-e-source-link.png) | 独立 `Originals` 存储 + 链接表；乐谱改名、全部/指法谱/原乐谱筛选、只读查看器、页/缩放、会话内记页、识别入口、双向 SourceLink；PDF 为 2400px 栅格非矢量、页码不跨重启、无相机扫描、查看器无双指、iPad 真机未验 |
| G-1 整库备份 / 恢复 | 基本完成 | d6fad3a（A4；663 行） | 全仓 `jvmTest` **1724 项 0 失败**（`LibraryBackupTest` 4 例）；视觉 **33/33、0 px**；iOS arm64 / Android debug 编译通过；Android 模拟器 `pm clear` 后从 `.gsbk` 恢复 5 指法谱/3 原乐谱/1 链接成功 | [rectification-g1.md](../handoff/rectification-g1.md)、[备份设置页](../handoff/assets/rectification-g1-backup.png)、[恢复成功](../handoff/assets/rectification-g1-restore.png)、[恢复后的乐谱页](../handoff/assets/rectification-g1-library.png) | `.gsbk` 含指法谱/原乐谱/SourceLink/批注/标注层级与 TAB 节奏；系统「文件」/iCloud Drive 手动导出导入；**未做**：iCloud 自动同步、百度 SDK、书签、恢复不做整包预演、iOS 备份选择器未真机点验；备份不含内置曲/匿名统计/会话页号 |
