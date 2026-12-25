# 新会话接手说明（2026-12-25）

> **最新状态更新：2026-12-25 22:02 +0800（用户决定关掉长对话、重开窗口；已停手并落盘交接）。**
> **D-053 仍唯一 running、未验收；本轮没有冻结任何新的完整标记真值，也没有改产品代码。**
>
> - **刚完成的仅是源页准备**：原 PDF（SHA `36f29a89…70b1`）已重新用 PDFKit 4× 渲染为15页2380×3368，逐页 SHA 和入口在 [源页清单](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/source-page-manifest.json)；同目录有第1–2页无标注阅读带、第1–4页坐标网格、15页 OCR候选及渲染/OCR脚本。**OCR候选不是真值**。
> - **盲读尚未完成**：启动过第1–2页各两名、第3–4页各一名独立盲读员，但宿主两次重启，落盘检查没有任何完整 A/B JSON；[当前停手状态](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/current-round-state.json) 明确 `blind_reads_completed=[]`。先前子智能体的中断尝试不可当证据或真值引用。第1页A读者随后已按要求停下并落盘 [p001-A.partial.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/blind/p001-A.partial.json)（59条，部分结果，不是完成盲读、不是真值；未写完整 p001-A.json），该读者不再继续。
> - **源页准备只读审计 10/10**：[audit-marking-source-setup.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/audit-marking-source-setup.json)，脚本 `audit_d053_slice153_source_setup.py`。审计只证明源页/哈希/准备物一致，不证明任何标记准确率。
> - **下一轮从第1页标记盲读开始**：一页一页做，A/B各一名新独立读者，只读 [p001.png](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/source-pages/p001.png) 或同页中性裁图，不看 R204、首遍清点、OCR、另一读者；先合读、必要仲裁、冻结单页真值并审计，再依次第2–15页。**不要再同时堆8个子智能体**（这次宿主在运行中两次重启）。全部15页冻结后才开评分器/按类修复；不跳步、不开#06。
> - 产品、旧 truth、权重、阈值、契约、路线均未改；新独立缺陷0，公开队列50，真 iPad不在手边、速度/第13页上下文遗留未变。完整本轮记录见 [README §159](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
> - **用户要求： dialogues太长要关掉重开；后续把本文件当恢复入口，不要依赖旧对话上下文。**

> **最新状态更新：2026-12-25 21:30 +0800（11:27停机后已做离线归档；用户确认家里没有iPad，只继续非真机工作；晚间盘点了 G-A 的全部符号口径）。**
> 本文件是跨电脑接手的首选入口。接手后先读本文件，再按 `AGENTS.md`、`docs/process.md`、`docs/recognition-v2.1/REFINEMENT-PLAN.md`、`docs/feature-closure.md` 与 `docs/sidebar-progress.json` 核对；本文件下方保留 04:08 的旧交接与 DSH 稳定性备注，旧进度已过期。

## 21:30 用户最新追加（覆盖下方旧优先级）

- **五线谱准确率包含全部印刷标记**：段落/排练标记、圈字母或数字、速度/节拍器、力度、渐强渐弱、左右手指法、P.M./let ring 等技法、重音/演奏法、反复/跳房子/跳转、连音线/延音线/连音数字等，凡谱上印着的都按“对/漏/多/错配”计入。六线谱只作为自动派生结果核对五线谱对应，不能代替五线谱准确率。
- 已做只读基线（`docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice152/`，审计16/16）：R204 的 63 系统/3356 事件的 `LineResult.texts=0`、`unknown_symbols=0`、`observations` 只有12个 accidental，`finger_left/finger_right/tech` 全为0；保存的16份 MusicXML 没有 direction/words/sound/dynamics/wedge/rehearsal/technical/fingering/repeat/segno/coda 等任何节点。此前的“3356/3356全12字段”只覆盖12个事件字段，**不能签认 G-A**。原谱首遍清点见同目录 `source-marking-inventory-15p.json`（首遍单读，不是双盲真值）。
- **下一轮**：先完成15页逐实例完整标记真值（独立双读+仲裁、含原文与定位/跨度），再按标记类修通用识别→传输→Score/保存/显示缺口；已有 tie/slur/tuplet 也要补独立标记真值。D-053 仍唯一 running、未验收，公开队列50，不开始 #06。速度/真 iPad 问题未消失；无设备继续非真机工作。

## 最新状态（11:27，覆盖下方旧进度）

- 精修 #05 **D-053 仍是唯一 running，未验收**；不要开始 #06，不要宣称整本 >99% / 单页 ≤10 秒 / 真 iPad 通过。公开修复队列仍 50。
- **用户 2026-12-25 晚最新优先级（最高）**：先攻**五线谱识别正确率（音符、节奏、声部、休止、附点、tie/slur、连音数字等各种符号）**；六线谱是自动派生，不另开修复线，只作对应性验收。先用现有**这15页**把准确率和速度标定、闭环，再扩到更多谱子标定。不要因iPad不在就停所有非真机工作；不越界改路线。
- 最后完成的代码阶段是 R205/R206 同包模拟器诊断（`artifacts/after-slice148/`）；R208 起在同一最终候选上首次做了真实 iPad 实点，证据在 `docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice150/`（R208 前 7 页）和 `artifacts/after-slice151/`（第 8–13 页真机复测）。
- 身份：真机（看谱PAD，UDID `00008103-001C38AA2223001E`）App 二进制 `89a43ef2…`；host source `eeee3227…`；权重 `0d62838e…`；params `20a813f4…`；模拟器 release `b0ab0151…`。本轮未改产品、truth、阈值、权重或契约。
- 真机连接是**验收临时桥**：Mac 的 `recognition-cli local-host`（18958）前接 `192.168.1.11:19000`，App 以 `GUITAR_SCORE_RECOGNITION_HOST=http://192.168.1.11:19000` 启动；用户已授权并允许 iPad 本地网络提示。D-110 未修，不是产品化方案。
- 用户 11:26 左右因要登机明确要求暂停，已停止后续操作；Mac 上为本次测试启动的识别宿主/代理进程已关闭。**回家后 iPad 留在另一处，之后不能再做真机测试**；但用户允许继续所有不依赖 iPad 的工作。
- **纠错（21:05 离线核对原始文件发现）**：11:26 点第13页错误页“下一页”后，App 自动开始第14页识别，`after-slice151` 实捕到了 `p013-s01..s04` 共4个HTTP200响应；没有录屏/完整校对截图，但 `p014-preflight.png`（文件名实际是 `p14-preflight.png`）显示识别中，且首请求→末响应为 **11.9917s**，已>10s。**第14页不是完全未测，UI是否完成未观测；第15页确实完全未测。**

### 真 iPad 实测结果与边界

- 第 7 页（p006）是唯一已用 20fps 设备录屏完整定界且达标的页：触点到首个完整可校对帧 **9.80–9.85s ≤10.0s**（证据 `artifacts/after-slice150/`）。
- 第 8–12 页到校对但**全部>10s**：触点→完整校对帧分别为 **11.90–12.00 / 11.55–11.65 / 10.60–10.70 / 10.49–10.51 / 16.85–16.95s**。各页首请求→末响应也已 **11.5271 / 11.0144 / 10.2247 / 10.0211 / 16.3928s**（全部>10s）。汇总已写入 `artifacts/after-slice151/real-ipad-p8-14-summary.json`（SHA `c4748d37…12ed`），独立审计 **147/147**（`8ff7655b…3ec4`）。此前口头报的约11.9/11.6/10.7/10.55/16.9s以本次归档区间为准。
- 第 13 页（系统 `p012-s01`）**识别失败**：真实宿主返回 HTTP 200，但 `line_result_json` 里 `n012`/`n015` 的 `duration/type=null`、`voice="unassigned"`，`n012–n016` 的 `onset=null`；App `NewRecognitionAdapter.kt:145-161` 的 D-053 fail-closed 校验报「新识别事件 p012-s01/n012 缺少可解析时值，拒绝合成占位谱」。录屏约触屏后 **10.65–10.75s** 出现识别失败页；该页未到达校对，不计为速度结果。捕获文件：`artifacts/after-slice151/app-request-capture-ipad-p8-15/023-p012-s01.{crop.png,response.raw.json,manifest.json}`，录屏 `p13-run.mp4`，失败截图 `p13-ready-check.png`。
- **第13页根因已由隔离回放确认**：同一真机p012-s01请求单独送fresh local-host（19158）逐字节复现原来缺字段失败（hash `368ff910…`）；另一fresh host（19159）先送50个R204原始系统使worker继承2/4（50/50逐字节=R204），再送同一真机p012-s01请求，响应41事件、duration/onset/type/voice缺0，time=2/4 inherited（hash `d2571c5d…`）。两host stderr 0字节；回放汇总 `artifacts/after-slice151/p13-context-replay/summary.json` SHA `f3f07f53…814a`，独立审计20/20（`db224467…fa55`）。根因是跨系统上下文只传 observed/inherited、不传 duration-derived拍号，导致该页回退4/4；不是模型输出随机。该回放不冒充真机重测，仍未改产品。
- 其余页（1/2/4/5/6）已达真机校对，但仅属诊断；第 6 页响应 9.452s、可校对 10.372s，不能签认 ≤10.0。整本 15 页 G-B 未达/未完成；G-A 正式签认仍待阶段门。
- **没有新的正式缺陷编号**：第 13 页真实输入失败属于 D-053 验收中的新失败证据，下一轮须在 README/台账正式登记，不能悄悄改模型/阈值后宣称已通过。

### 下一棒先做什么

1. 先核对 `git status --short` 与 `artifacts/after-slice151/`，不要重复已完成的 p7–p13 采集，也不要以为 14/15 有结果。
2. **已完成**：`after-slice150` R208 与 `after-slice151` p8–14 已正式汇总/审计，README §156、`docs/feature-closure.md`、`docs/recognition-v2.1/REFINEMENT-REGISTRY.md`、`docs/sidebar-progress.json`、`docs/DEFECTS.md` D-053 已更新。
3. **待做（无iPad可做）**：继续查第13页上下文失败，重点验证“从非第1页开始/worker无已解析拍号继承→p012-s01 fallback4/4→n012/n015补全失败”的因果；可按 D-053 既定路线做离线受控重现与窄修评估，保留 fail-closed，不能改 truth/权重/阈值/路线，也不能把模拟器结果冒充真机复测。修复后若无真机可测，只能记录“待真机复核”。
4. 速度问题仍成立：同一最终包真机仅第 7 页 ≤10s，8–12 均 >10s；下一步按既定路线继续 D-053 速度收尾，不开启 #06。
5. D-110 的正式设备可达宿主/本地网络说明仍待办；临时桥和 App 环境变量不是交付方案，不擅改网络/安全边界。

## 旧进度（2026-12-25 04:08，已过期，仅供追溯）

- 当时推进到 `p008-s04`（第 139 段），R202 真实 App 复验尚未完成；后续已推进到 R208 真机，故这一段只留历史。细节见下方旧交接与仓库 README §144 及以后段落。

## DSH 稳定性（2026-12-25 04:08 备注）

- `~/Library/Logs/DeepSeek Harness/crash-2026-12-24T19-10-25-355Z-host.log` 等显示：宿主进程 `FATAL ERROR: MarkCompactCollector: young object promotion failed Allocation failed - JavaScript heap out of memory`，V8 堆约 4094 MB。最后一次重启后仅约 38 秒即撞顶。宿主以 Electron 的 Node 模式运行，实测默认堆上限 4192 MB，`--max-old-space-size=8192` 对 Electron 可执行文件不生效（系统 node 则可到 8240 MB）。
- 因此重启电脑/DSH 不管用：重新打开这个很长的旧会话会重新载入逼近 4GB 的状态。**继续开发请在新会话；旧会话不再使用。** 这是 DSH 主进程内存问题，与本项目的识别进程无关。
- 插件更新：`dshmarket` 在更新尝试中已被 `remove_bundle` 卸掉，随后 `install_bundle dshmarket@1.88.11` 因 pnpm 供应链校验并发拉取约 335 个依赖的元数据全部超时（npmmirror 和 npmjs 均失败）未能装回。**新会话或 DSH 重启后优先把 dshmarket 恢复**；其他插件一行未动。其余可更新项（npm 查询值）：dsh-ide-git 0.42.1→0.45.2、dsh-genui 0.21.0→0.22.0、task-board 0.4.33→0.4.35、dsh-context 0.99.0→0.99.1、dsh-mcp-connector 0.2.132→0.134、dsh-dcp 0.17.2→0.20.0、dsh-image-gen 0.14.1→0.14.2、dsh-mnemon 0.5.73→1.0.4（peer 要求与当前 DSH 0.3.0-rc.5 不兼容，不能硬升）、dsh-permission-rules 0.10.5→0.10.6、bottom-info-bar 1.31.3→1.43.0、metaphysics 0.90.6→0.90.9。
- 已在 `~/.npmrc` 写入代理和并发/重试配置，但 `plugin_manager` 的 pnpm 安装仍失败；不要反复重试导致又被 9–16 分钟长输出拖垮。

## 旧中断现场（2026-12-25 04:08，保留供追溯）

- 当时证据目录：`docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice139/`。
- 第一次 R202 整本运行在 `p008-s01` 处收到 HTTP 502：当时捕获代理使用了继承的 `http_proxy`，回环上游被错误交给环境代理；已把脚本改为直连回环上游。失败现场在 `attempt1-infra-502/`。
- 当时新建的隔离模拟器 `D053-FinalEntry-R202-retry1` 及安装相对路径问题已在后续阶段解决/推进；以最新 after-slice150/151 及 README §155–156 为准。
