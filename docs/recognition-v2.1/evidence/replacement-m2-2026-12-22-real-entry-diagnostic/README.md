# 识别替代 · M2 真入口诊断（2026-12-22）

计划出处：[REPLACEMENT-CLOSURE-PLAN.md](../../REPLACEMENT-CLOSURE-PLAN.md) M2「单页闭环」。本轮目标是先在构建好的 app 真实识别入口走一页，确认 M1 新识别是否真的可运行；结果发现 M1 接错对象的阻断项，尚未进入保存/重开/看谱/指法验收。

## 1. 实做什么

- 在提交 `b5199eb2` 的代码上，以 `bash ios/build_app.sh` 重新构建模拟器包，并安装到已启动的 iPad Pro 13-inch (M5) 模拟器。
- 输入是仓库内真实排印页 `docs/handoff/prototype/proofreading-v1/original.png`（STUDY 2，6 行），经构建脚本既有的 `OMR_TEST_PAGE` 仅用于把图放进 `TestPages/omr-page.png`。没有改图、改模型、改阈值或重跑准确率实验。
- 用 App 既有调试启动参数 `--skip-guide --omr-demo --omr-preview --omr-preview-auto`，走产品的 `startRecognition` 真实入口（不是单测替身）。模拟器无点击注入，因此使用仓库已有的无头验收入口。
- 应用私有配置中放本机已有 DeepSeek 凭据（只写模拟器数据容器 `Documents/llm-provider.json`，模式 600；不写仓库/证据/回复）；直接请求参数只打印日志级别，不采集 token。
- 截图：`01-real-entry-new-recognition-running.png` 显示 App 已进入「正在识别」并显示“新识别：逐行读取（6 行）”；`02-real-endpoint-tool-round-limit.png` 是第一行真实端点返回后的失败页。

## 2. 实际结果：第一行在工具轮上限失败

- 真实请求由模拟器 App 发往 DeepSeek Anthropic Messages 端点，模型 `deepseek-v4-flash`，`thinking=enabled`、`output_config.effort=high`、`max_tokens=8192`，带 4 个工具 `crop_zoom/get_line_hint/symbol_table_lookup/report_uncertain`。
- 首次请求收到 HTTP 200；未完成第 1 行，界面显示：`新识别在 p000-s01 行失败（TOOL_ROUND_LIMIT）：本行工具调用超过 4 轮上限，未接受带工具调用的响应`。
- 为只读确认模型到底返回了什么，在主机启动一次性 HTTP 中继：App 指向 `http://127.0.0.1:18777`，中继把**原样请求体**转给同一个真实模型端点（仅由中继注入真实凭据，凭据不落盘），原样返回响应。中继只保存去图/去思考正文的摘要到 `relay-summaries/`，不把含图请求或原始响应纳入仓库；诊断后已停止中继并把 App 配置指回真实端点。中继不是产品路径，不作为生产实现。
- 中继实读：**连续 5 次模型响应全部 `stop_reason=tool_use`，正文 `text` 长度为 0，调用全是白名单内的 `crop_zoom`**；次数和调用依次为：第 1 轮 2 次、第 2 轮 1 次、第 3 轮 4 次、第 4 轮 2 次、第 5 轮 1 次。第 1–4 轮执行工具，第 5 轮在 `maxToolRounds=4` 处被 `AgentSystemRecognizer` 正确拒绝。摘要中的 `roles` 依次从只有 user 增长为带 tool_result；说明工具闭环本身在执行，不是 HTTP/协议解析失败。
- 这证明：在**当前 S2 大模型提示词 + deepseek-v4-flash + 默认工具轮上限 4** 下，真实 App 单页不能产出第一行结果。不能把原因说成“模型不行”或擅自增轮数/改提示词/换模型来让它过。

## 3. 根因：M1 接的 S2 大模型不是已验证的新识别

- M1 当前入口 `ios/app/.../recognition/v21/V21NewRecognitionEngine.kt` 调 `S1RealPageProducer` → `S2HostPageExecutor` → `currentV21ModelTransport` → `PitchLinePromptFactory`，即 **LLM S2 音高里程碑提示词**。
- 但计划要求复用的是已验证的新识别成果。v14 真实身份与结果在 `../route-detector-2026-12-22-v14-host-boundary/artifacts/worker-identity.json`：`protocol_version=local-pitch-detector/1.0`、`model_id=copisteria/copista-28m+v12-geometry`、`model_version=v12`、`prompt_version=no-llm-prompt/v2.3-v12-s1-adapter`、device=cpu；v14 README 明确写“本地检测器正式宿主组件边界（JVM 宿主；仍非产品 S2）”。v14 的 4 份 LineResult 也是这个本地检测器 worker 产出的，不是 S2 大模型。
- M1 的适配层能消费这种 LineResult、固定输入测试通过，这点成立；但把运行时接到 S2 大模型是接错对象。S2 的这轮真实请求在之前证据里也从未走过端点（v75/v76 README 均写“离线、未联网、未调模型”）。因此 **M1 不能算“用已验证的新识别替换了产品入口”**；真实产品入口现在调用的是一个未验证且当前失败的 LLM 路径。

## 4. 本轮边界、收尾与下一步

- 不把本轮当作 M2 完成：没有产生可校对页，所以没有做保存、重开、看谱、指法验证；没有准确率声明；没有改 S2 提示词/模型/工具轮阈值。
- M2 仍进行中。下一步是按计划把产品新识别运行时改为调用已验证的**本地检测器**（`tools/local-pitch-detector` + `tools/recognition-cli/.../localdetector` 的冻结身份/协议边界），并在构建好的 App 真入口重走一页；如果模拟器无法直接承载 Python/权重，只在 M2 处理这条挡路的宿主承载接线，不改识别方法/模型/阈值/真值，不先做 M3–M5 或统一审计。
- 本轮没有新增产品 D 编号；M1 接错路径作为 M2 阻断项记在本文件与本轮汇报，待下一步修正后补 M1 更正记录。M1 的原证据文件保留，不篡改历史。

## 5. 证据清单

- `01-real-entry-new-recognition-running.png`：新识别已进入真实逐行阶段（6 行）。
- `02-real-endpoint-tool-round-limit.png`：直连真实端点后在 `p000-s01` 因 4 轮工具上限失败。
- `03-relay-tool-round-limit.png`：中继诊断同一失败。
- `relay-summaries/001…007-{req,resp}-summary.json`：五轮请求/响应摘要；为便于审计保留 `input/output/cache` token 计数与每次工具名/参数，绝无凭据；文件编号有跳跃是因为中继以目录文件数编号，不是丢轮次。
- `SHA256SUMS`：本目录文件 SHA-256。
