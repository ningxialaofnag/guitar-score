# 第一次统一审计 · 第 18 段 A-P15 播放、速度、循环、伴奏、自动翻页（2026-12-23）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P15「播放、速度、循环、伴奏、自动翻页」**：看谱底栏播放、三档速度、关/整曲/本页循环、六档自动翻页、本机伴奏音频的关联/录制翻页点/自动跟页/播放/进度条/自然播完/移除，以及工具、后台、批注、合成试听、六种模式中的自动翻页暂停与 `无事件页` 的播放中手动跳页停播告知。只检查、留证据、登记缺陷，不改产品源码，不评分识别准确率。

## 1. 环境与输入

- **被测包**：M5 封存同一 `ios/build/GuitarScore-debug.app`（版本 `0.2.0 (20261219)`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码、模型或阈值。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP15`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `0010B2EC-FFE7-48BB-9EFD-B03C4A0A3935`，竖屏浅色）。包与设备见 [device-and-app.txt](logs/device-and-app.txt)。
- **A–E、G 的 clean 起点**：从 AP14 已验收种子逐字节复制 Documents，再去掉 `AudioTracks` 目录、`reader.audioTracks` 备用关联/旧翻页点及 playback speed/loop 偏好键，使用播放默认 `1.0× / 循环关`、伴奏 `未关联`；Documents 共 14 个文件，`Annotations` 空，`GSP1` 索引 4（显示第 5 / 11 页），`GSF1` 仍仅基线 `R bjEtMjYtMQ== i`。R146 的 28 秒 WAV 保留在 Documents 根供系统 Files 真实选入。
- **F 的补充夹具**：A–E/G 的 clean 种子里没有合法的无事件页；为把历史唯一未实点边界补齐，F 在 **同一 AP15 模拟器、同一最终包** 上改用 `seed-F`（只读复制自真实 51 本原谱 / 364 文件基线 `/private/tmp/r202-start`），在真实 35 页整本《梦中的森林》`mx-book-09487897e05aba74` 上验证第 19 页无播放事件的失败分支；与 A–E/G 的 clean 种子分开，不混用，F 测后不用作其它例结果。种子和哈希见 [fixture-and-seed.txt](logs/fixture-and-seed.txt)。
- **方式**：每例前整份重置其种子；只传 `--skip-guide`；所有入口、点按、拖动、长按/翻页、杀进程重开都走 App 真实界面。A–E/G 每次重置；F 单独 `reset_F_seed.sh`。

## 2. 结果

### 2.1 A · 播放 / 三档速度 / 暂停 / 重开 / 播放中手动跳页（119.491 秒，10 张）

- 工具根页真实值 `播放速度, 1.0×`、`循环, 关`、`伴奏音频, 未关联`、`自动翻页, 关`（[根页](screens/ap15-a02-tools-root-defaults.png)）。速度子页三档 `1.0× 原速 / 0.75× 稍慢 / 0.5× 半速` 全列、原速 `已选` 并带白话说明（[速度三档](screens/ap15-a03-speed-choices.png)）。
- 从第 5 页按播放：按钮变 `暂停`，出现 `从第 5 页开始播放`（[起播](screens/ap15-a04-playing-from-page5-at-1x.png)）。1.0× 从按播放到同一反复处 `第 3 / 11 页` 墙钟 **5.394 秒**、仍播放（[1.0× 到第3页](screens/ap15-a05-page3-after-1x.png)）；暂停后按钮回 `播放`，再等 1.2 秒页不动（[暂停保持](screens/ap15-a06-paused-page-holds.png)）。
- 回第 5 页选 0.5×，根页显示 `0.5×`（[半速根页](screens/ap15-a07-tools-root-half-speed.png)）；同一起点墙钟 **10.302 秒**到同一 `第 3 / 11 页`（约 1.91 倍，[半速到第3页](screens/ap15-a08-page3-after-half-speed.png)），再暂停。
- 杀进程普通重开：页码仍 `第 3 / 11 页`，工具根页速度回 `1.0×`、循环 `关`（[重开速度回默认](screens/ap15-a09-relaunch-speed-reset.png)）。
- 重开后从第3页播放，播放中真实页码面板跳第7页：仍 `暂停`，出现 `从第 7 页开始播放`，再等1.5秒仍第7页不被旧光标拉回（[播放中跳第7页](screens/ap15-a10-jump-while-playing-page7.png)）；最后暂停。

### 2.2 B · 本页/整曲循环、首圈提速、仅本次会话（113.518 秒，7 张）

- 循环子页三档 `关 / 整曲 / 本页` 与白话说明全列（[循环选择](screens/ap15-b01-loop-choices.png)）；先选 `0.5×` 再选 `本页`，根页 `播放速度, 0.5×`、`循环, 本页` 与「每绕一遍提速 0.05×，最高到原速」提示（[根页本页+半速](screens/ap15-b02-root-page-loop-half-speed.png)）。
- 本页循环真实播放 **11.2 秒**（约每0.18秒读页）集合仅 `第 5 / 11 页`，仍播放，跨过了普通 0.5× 的约10.3秒边界（[仍第5页播放](screens/ap15-b03-page5-looping-after-wrap.png)）；此时开工具读到 `播放速度, 0.55×`、`循环, 本页`（[首圈提速0.55×](screens/ap15-b04-page-loop-speed-raised-to-0-55.png)）。
- 暂停后杀进程重开：仍第5页，工具回 `1.0×`、`循环, 关`（[重开复位](screens/ap15-b05-relaunch-loop-speed-reset.png)）。
- 新会话选 `整曲`，跳第11页起播：墙钟 **13.334 秒**后绕回 `第 1 / 11 页` 仍播放（[整曲绕回第1页](screens/ap15-b06-whole-loop-wrapped-page1-playing.png)）；再等2秒仍第1页仍播放（[2秒后仍播](screens/ap15-b07-page1-still-playing-2s.png)），暂停成功。

### 2.3 C · 自动翻页六档、暂停/后台/末页停止、会话回默认（165.916 秒，10 张）

- 六档 `关 / 15 / 30 / 45 / 60 / 90 秒` 全列，初始关 `已选`，15秒带「每 15 秒翻一页」（[六档](screens/ap15-c01-auto-turn-choices.png)）。选15秒后根页写15秒及 `已暂停：本页还剩 15 秒。关闭工具回读谱后重新计，本曲末页停止。`（[根页15秒暂计](screens/ap15-c02-root-auto-turn-15-paused.png)）。
- 关工具后 `自动翻页 · 15 秒后翻下一页`（[走表](screens/ap15-c03-countdown-running.png)），2.2秒后12秒。开工具倒计时隐藏，提示实测 `已暂停：本页还剩 10 秒。…`（[工具暂停保留剩余](screens/ap15-c04-tools-paused-remaining.png)）；等15.2秒仍第5页。关闭工具后回满 15 秒（[关闭重计](screens/ap15-c05-countdown-restarts-after-tools.png)）。
- 按 Home 切后台等 **16.5 秒**返回：仍第5页，倒计时重新 `15 秒后…`（[后台返回重计](screens/ap15-c06-after-background-countdown-restarts.png)）。杀进程重开工具根页 `自动翻页, 关`（[重开回关](screens/ap15-c07-relaunch-auto-turn-off.png)）。
- 第10页重选15秒，约 **14.137 秒**真实翻到 `第 11 / 11 页` 并重新计时（[末页重新倒计时](screens/ap15-c08-last-page-countdown.png)）；再等到期后倒计时消失、仍第11页、写 `已是最后一页，自动翻页已停止`（[末页停说明](screens/ap15-c09-last-page-stopped-notice.png)），开工具根页回 `关`（[停后回关](screens/ap15-c10-after-stop-auto-turn-off.png)）。
- 换页瞬间实测出现 **D-101**：页刚到第11页后的第一次读取是 `自动翻页 · 0 秒后翻下一页`，下一次约0.15秒内已稳定为 `15 秒后…`；不影响计时、翻页或末页停止，只登记未修。

### 2.4 D · 自动翻页在批注中暂停 / 合成试听被批注安全停止（65.257 秒，4 张）

- 自动翻页走表中进 `批注`：倒计时隐藏（[批注中暂停](screens/ap15-d01-annotation-pauses-auto-turn.png)），等15.2秒仍第5页；完成回读谱后倒计时回 `14 秒后…`（[完成重计](screens/ap15-d02-auto-turn-resumes-after-annotation.png)）。
- 自动翻页开着时按底栏播放：变 `暂停` 但自动翻页倒计时隐藏（[播放时不叠加自动翻页](screens/ap15-d03-synth-playing-auto-turn-hidden.png)）。
- 合成试听中点 `批注`，等1.2秒再 `完成`：底栏显示 `播放`、没有 `暂停`，仍第5页（[批注停合成播](screens/ap15-d04-after-annotation-synth-stopped.png)）→ 安全停播、退出不自动续播。

### 2.5 E · 伴奏选择/更换取消/持久化/录制翻页点/自动跟页/批注停播/拖动/自然完/清点/移除（247.746 秒，26 张）

- clean 起点 `伴奏音频, 未关联`（[未关联](screens/ap15-e01-tools-audio-unlinked.png)）、空面板 + `选择音频文件…`（[空面板](screens/ap15-e02-audio-empty-panel.png)）。系统 Files 初始在「最近项目」无最近项；真实点 `我的iPad` → `吉他谱务` 可见 `R146_伴奏验收_28秒`（[picker](screens/ap15-e03-file-picker-before-cancel.png)）。取消后回空态、无文件不改关联（[取消仍空](screens/ap15-e04-after-picker-cancel-still-empty.png)）。
- 再选并点中 WAV：显示文件名、`0:00 / 0:28`、播放/从头/速度1.0×/记录翻页/更换/移除（[选后载入](screens/ap15-e05-picked-audio-loaded.png)）。`更换音频…`再取消：原文件与0:00/0:28仍在（[更换取消保留](screens/ap15-e06-after-cancel-replace-keeps-track.png)）。
- 完成→杀进程重开：根页 `伴奏音频, R146_伴奏验收_28秒.wav`（[重开仍关联](screens/ap15-e07-relaunch-tools-track-persisted.png)），开面板仍 `0:00 / 0:28`（[重开已载入](screens/ap15-e08-relaunch-audio-loaded.png)）→ 关联写谱偏好。
- 点 `记录翻页`：第1页起播（[起始](screens/ap15-e09-recording-page1.png)）；真实右缘轻点4次，顶栏原始 banner 依次 `第1页·0:02 → 第2页·0:04 → 第3页·0:06 → 第4页·0:09 → 第5页·0:11`（[finish前](screens/ap15-e10-recording-page5-before-finish.png)）。点 `完成记录`：回执 `已保存 4 个翻页点。`，面板列表 `第2页 0:03 / 第3页 0:05 / 第4页 0:08 / 第5页 0:10`（[4点已存](screens/ap15-e11-four-turn-points-recorded.png)）。
- 真实页码面板跳第4页：到第4/11并出现 `伴奏跟页：第 4 页`（[手动跳4页](screens/ap15-e12-jump-page4-audio-seek-notice.png)）。杀进程重开恢复第4页，开伴奏面板状态真实 `0:08 / 0:28 · 速度 1.0×`，与该页翻页点一致而非0:00（[重开对齐8秒](screens/ap15-e13-relaunch-page4-audio-aligned-to-cue.png)）。
- 面板点播放伴奏：约0.3秒后迷你条 `暂停伴奏`；从点击到自动跟到第5页 **2.691 秒**，页5且仍播、回执 `伴奏跟页：第 5 页`、`伴奏 0:10 / 0:28`（[自动跟页5](screens/ap15-e14-audio-auto-follows-page5.png)）。
- 播放中进 `批注`：`暂停伴奏`立即消失（[批注停伴奏](screens/ap15-e15-annotation-stops-accompaniment.png)）；等1.2秒完成，仍无 `暂停伴奏`、只有 `播放伴奏`（[退出不续播](screens/ap15-e16-after-annotation-audio-stays-stopped.png)）。
- 伴奏选项开面板，标签 `伴奏进度条，0:12 / 0:28，可点按或左右拖动`（[拖动前](screens/ap15-e17-panel-before-drag.png)）；真实慢拖30%→12%松手，标签变 `0:03 / 0:28`、回执 `已跳到 0:03 · 第 1 页`，仍 `播放伴奏`、不偷播（[拖动后仍暂停](screens/ap15-e18-after-drag-seek-paused.png)）。
- 点80%→ `0:22 / 0:28`（[22秒](screens/ap15-e19-seeked-0-22.png)）；播放到自然收表 **5.850 秒**，页仍5，迷你条 `伴奏 0:28 / 0:28` + `播放伴奏` + `伴奏选项`、无 `暂停伴奏`（[自然完](screens/ap15-e20-audio-natural-end-mini.png)）；开面板 `0:28 / 0:28`（[面板末点](screens/ap15-e21-panel-at-audio-end.png)）。
- `清除翻页点`→回执 `已清除翻页点。`、面板回「还没有翻页点」、按钮回 `记录翻页`（[清点](screens/ap15-e22-cleared-turn-points.png)）。点 `从头播放`→第1/11页播放（[从头回第1页](screens/ap15-e23-restart-page1-after-clear.png)）；按记录最大提示0:10+2.5=观察 **12.5秒**仍只见第1/11页且仍播放（[旧点不再翻](screens/ap15-e24-old-cue-no-turn-after-clear.png)）。
- 暂停→伴奏选项→`移除音频`：回执 `已移除伴奏音频。`、空态（[移除空](screens/ap15-e25-removed-audio-empty.png)）；完成→杀进程重开根页 `伴奏音频, 未关联`（[重开未关联](screens/ap15-e26-relaunch-audio-unlinked.png)）。宿主实读偏好 `reader.audioTracks` 为空、AudioTracks 空目录（[prefs-after-E](logs/preferences-after-E.txt)）。

### 2.6 F · 无事件页：播放中手动跳第19页立即停播并白话告知（35.132 秒，4 张）

在 `seed-F` 的真实 51 本基线里搜索并打开真实35页整本《梦中的森林》（[搜索真实书](screens/ap15-f01-search-real-forest-book.png)），加载到 `第 1 / 35 页`。真实页码面板跳第17/35页（[第17页](screens/ap15-f02-page17-before-play.png)）→按播放，`暂停`按钮出现（[第17页播放中](screens/ap15-f03-page17-playing.png)）→播放中打开页码面板并滚到第19页点 `跳到第19页`：页立即到 `第 19 / 35 页`，出现 `第 19 页没有可播放的内容，已暂停`，底栏回 `播放`、无 `暂停`；等1.5秒仍第19页且不播（[无事件页停播告知](screens/ap15-f04-jump-no-event-page19-paused-with-notice.png)）。补齐历史上「无合法空白页夹具」的 UI 边界，不靠单测冒充实点。

### 2.7 G · 手动翻页重置 + 显示选项/调音器/节拍器/指法编辑/实时校准/演奏模式都会暂停自动翻页（214.628 秒，14 张）

- 15秒自动翻页等到剩4秒，右缘手动翻页到第6/11页：5秒内读到 `自动翻页 · 15 秒后翻下一页`（[手翻重置](screens/ap15-g02-manual-turn-reset.png)）。
- 六种模式每轮先等到剩余≤4秒才进入，停5.2秒跨过原到期时刻；模式中倒计时隐藏。退出后页仍第6/11，从新周期重计：显示选项/调音器/节拍器/指法编辑/实时校准均读到12秒（[显示选项暂停](screens/ap15-g03-display-options-paused.png)、[显示选项回12秒](screens/ap15-g-01-display-options-resumed-countdown.png)；对应调音器/节拍器/指法编辑/实时校准的暂停与恢复截图在 screens）；演奏模式见 `第 1 / 81 行 · 含反复 · 自动推进中`（[演奏模式暂停](screens/ap15-g08-performance-paused.png)），退出后仍第6页、回8秒（[演奏模式回8秒](screens/ap15-g-06-performance-resumed-countdown.png)）。
- 六模式走完后继续等：真实翻到 `第 7 / 11 页` 并重新起算15秒（[六模式后真翻到7](screens/ap15-g09-really-turned-to-page7-after-six-modes.png)）。该轮换页后同样立即读到0秒、随后稳定15秒，D-101 再复现一次。

## 3. 计数、试跑与边界

| XCUITest | 结果 | 实测秒 | 截图 | 覆盖 |
|---|---|---:|---:|---|
| `R231AP15AuditTests/testAP15A_PlaybackSpeedPauseRelaunchJump` | 通过 | 119.491 | 10 | 默认根页、三档速度、1.0×/0.5×时长、暂停不动、重开速度回默认、播放中跳第7页继续 |
| `R231AP15AuditTests/testAP15B_LoopsAndSessionReset` | 通过 | 113.518 | 7 | 本页循环0.5×转0.55×仍第5页、重开循环/速度回默认、整曲13.334秒绕回第1页仍播 |
| `R231AP15AuditTests/testAP15C_AutoTurnChoicesPauseBackgroundAndStopAtLast` | 通过 | 165.916 | 10 | 六档、走表、工具暂停/关闭重计、后台16.5秒暂停、重开回关、末页自动停说明、D-101瞬显 |
| `R231AP15AuditTests/testAP15D_AutoTurnPausesInAnnotationAndSynthStopsSafely` | 通过 | 65.257 | 4 | 批注中15.2秒不翻/完成重计、播放时自动翻页隐藏、批注安全停合成播 |
| `R231AP15AuditTests/testAP15E_AccompanimentPickRecordFollowSeekClearRemove` | 通过 | 247.746 | 26 | 选/取消/更换取消/重开关联、录4点、重开对齐第4页、跟页第5、批注停播、真实拖动、自然完、清点不再翻、移除回未关联 |
| `R231AP15AuditTests/testAP15F_NoEventPageManualJumpPausesAndExplains` | 通过 | 35.132 | 4 | 真实35页书第17页起播、手动跳无事件第19页即停并白话告知、1.5秒不动 |
| `R231AP15AuditTests/testAP15G_AutoTurnManualResetAndPausesInSixModes` | 通过 | 214.628 | 14 | 手翻重置、显示选项/调音器/节拍器/指法编辑/实时校准/演奏模式均暂停自动翻页、退出重计、最终仍真翻到第7页 |

- **7 个 XCUITest 全部通过：961.688 秒、0 失败、75 张截图、71 个不同 SHA-256，全部 2064×2752。** 原始日志 [A](logs/ap15-A.log) / [B](logs/ap15-B.log) / [C](logs/ap15-C.log) / [D](logs/ap15-D.log) / [E](logs/ap15-E.log) / [F](logs/ap15-F.log) / [G](logs/ap15-G.log)；逐项值 [observed-values.txt](logs/observed-values.txt)、逐例结果 [test-results.txt](logs/test-results.txt)。三组同像素截图：E取消前后空面板、E取消更换与重开未选面板、G调音器/节拍器/指法编辑三张恢复同为12秒状态；散列见 [SHA256SUMS](SHA256SUMS)。
- **试跑与脚本修正（都不是产品失败，最终计入上面的通过结果）**：
  1. C 第一次在页刚变到第11页时立刻断言倒计时为12–15秒，读到旧周期的 `0 秒`；改为等新页面计数稳定后判断，并把这个可复现的瞬态保留为 **D-101** 而不是测试通过时抹掉。
  2. E 第一次不知道全新模拟器的系统 Files 选择器初始停在「最近项目」，脚本改为真实浏览 `我的iPad → 吉他谱务`；第二次把顶栏读者告知误期待为 `已跳到`，实际读者回执是 `伴奏跟页：第 4 页`（`已跳到…` 位于伴奏面板里），按真实界面文案改正断言。
  3. G 初次把手翻后的期望仍写第5页/把浮层中不可见的页标签当失败；改为用手翻后的真实起始页第6/11并在退出浮层后断言页未动，最终通过。G 最终轮调音器麦克风权限已在更早一次试跑弹窗点了「允许」，最终日志是权限已决策、浮层正常打开。
- **边界**：
  - 只在浅色竖屏 iPad Pro 13-inch (M5) 模拟器上审；未在真机按键/触感/音频路由/耳听判断；只验播放控制状态、计时、自动跟页/翻页与界面告知。
  - 「出声」只从 AVAudioPlayer/合成实时钟、按钮状态、页面跟随和 WAV 时间线可观察量确认，不声称已录音分析或伴奏音质；WAV 是验证夹具，不是音乐伴奏。
  - **D-101**（低）：换页瞬间极短暂显示上一周期 0 秒倒计时；随后稳定15秒，不阻断功能。**新登记 1 条（D-101），未修**。
  - 既有 **D-096** 在 A–E/G 多张截图仍见《爱的罗曼史》第5/6页「9 个音暂时排不出指法，其余音已生成六线谱」；未修、不另编号。D-097–D-100 本段未重验、保持未修。
  - 准确率 >99% 与单页识别 ≤10 秒两条硬指标不在本段宣称达标；审计尚未结束，仍不修。

## 4. 复现

- 测试工程与只读审计代码：`/private/tmp/ipad-uitest-ap15`（`Tests/R231AP15AuditTests.swift`、`Host/HostApp.swift`、`project.yml`、`reset_seed.sh`、`reset_F_seed.sh` 的副本见 [test/](test/)；不入产品包）。XcodeGen 后逐例 `reset_seed.sh`（F 用 `reset_F_seed.sh`）再单跑 `-only-testing:AP15UITests/R231AP15AuditTests/<方法名>`；证据均为最终通过轮日志/附件。
- `xcodebuild test -project /private/tmp/ipad-uitest-ap15/IPadUITestAP15.xcodeproj -scheme AP15UITests -destination "id=0010B2EC-FFE7-48BB-9EFD-B03C4A0A3935" -derivedDataPath /tmp/gs-first-audit-ap15-derived -resultBundlePath <result-X.xcresult> -only-testing:AP15UITests/R231AP15AuditTests/<方法> CODE_SIGNING_ALLOWED=NO`
- 机器摘要：[summary.json](summary.json)；哈希清单：[SHA256SUMS](SHA256SUMS)；偏好快照在 [artifacts/](artifacts)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P15「播放、速度、循环、伴奏、自动翻页」**。
- **完成项**：M5 同一最终包、全新 AP15 专用模拟器。7 个 XCUITest **961.688 秒、0 失败、75 张截图（71 个 SHA-256）**。播放/三档速度及实际时长/暂停/重开速度回原速/播放中跳页继续；本页循环首圈0.50→0.55×且仍第5页、整曲从末页绕回第1页仍播、速度/循环/自动翻页会话后回默认；六档自动翻页、末页停说明；工具/手动翻页/播放/批注/后台/六种模式中停表、退出重计；伴奏取消/选中/更换取消/跨重开关联与0:00/0:28；录4翻页点并重开第4页对齐0:08、2.691秒自动跟到第5页；批注立即停合成与伴奏且退出不续播；真实拖动0:12→0:03保持暂停、自然播完0:28按钮回播放；清点后旧点不再翻页、移除重开未关联；真实35页书第19页无事件手动跳页立即暂停并告知。补开 D-101 之外无新增稳定问题。
- **新登记的问题**：**1 条，D-101（低；自动翻页换页瞬间极短暂显示上一周期 `0 秒后翻下一页`，随后稳定为 15 秒，不阻断播放）**。既有 D-096 再现未修；D-097–D-100 保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表进入 **A-P16「节拍器 / 调音器」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
