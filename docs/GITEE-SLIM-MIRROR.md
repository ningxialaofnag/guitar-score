# Gitee 精简镜像说明（2026-12-22）

## 当前恢复状态（2026-12-22 17:29 CST）

**Gitee 已恢复，`https://gitee.com/pcmsc/guitar-score` 可访问。** 用户在 Gitee 网页重建了同名公开空仓库；本轮只向这个空仓库推送了近两个精简快照，独立克隆核对为 **恰好 2 个提交 / 1762 个跟踪文件 / `.git` 约 17 MiB**，远端只有 `refs/heads/main`、无其它分支或 tag，最新 v76 文件可读。随后更新本说明会再构建推送同规则的两快照，不保留旧提交或大证据。

**事故与恢复边界**：清理超限旧仓库时，我未先确认本机旧仓库级令牌能否新建仓库，删除后旧仓库（含其旧历史）不可恢复，重建曾返回 403 / 页面 404；这是操作失误。本地完整历史始终未删，用户重建空仓库后已恢复 Gitee。**本地与 GitHub 保留完整历史**：本地 `main` 现含 1448 个提交（v76 `2f5b4ffe` / 文档 `36142884`，Gitee 恢复后普通快进推送 GitHub）。GitHub 与 Gitee 的提交历史本来就不相同：GitHub 是完整历史，Gitee 是最近两个快照的独立合成历史，不应 fetch/merge 互相同步；GitHub 永远不接收 Gitee 的精简重写，Gitee 永远不接收完整历史强推。完整证据/截图只在本地与 GitHub；Gitee 最新两快照含全部代码、规则、测试、构建配置和文本说明。

**Gitee 仓库简介（2026-12-22 经用户要求完善并公开回读，190 字）**：

> 专为古典吉他手打造的看谱、识谱与练琴软件（工程持续开发中）。可导入并批注 PDF/图片原谱、看谱和按行放大演奏；五线谱与六线谱逐音对照，自动给出可修改的弦位、品位和左右手指法；AI 辅助识谱与人工校对，配节拍器、调音和实时跟谱校准。基于 Kotlin Multiplatform，面向 iPad、Android、鸿蒙 NEXT 同构开发，iPad 优先；实测进度与边界见仓库文档。

## 结论

- **本地仓库和 GitHub 保留完整历史、全部分支/tag 和全部文档/证据/截图**，不改写、不丢历史。
- **Gitee 只保留最近两个版本**：两个合成的精简快照提交（`main` 最新在顶，根提交是上一个），不保留旧提交、旧分支、旧 tag。每个 Gitee 提交的正文写明对应的本地 `main` 原始提交号。
- Gitee 的仓库地址不变：<https://gitee.com/pcmsc/guitar-score>；仍然公开。

## 为什么不能只截短历史

2026-12-22 检查时，当前快照的 `docs/` 约 **1485 MB**，其中主要是历次重设计/交接/评测截图和运行证据：

| 目录 | 当前快照约 |
|---|---:|
| `docs/redesign/assets` | 1083 MB |
| `docs/quality/evidence` | 230 MB |
| `docs/handoff/assets` | 114 MB |
| `docs/recognition-v2.1/evidence` | 37 MB |

整个代码树约 1.5 GB；即使只保留当前一个完整提交，git pack 仍约 1.1 GB，单靠删除旧提交无法让 Gitee 低于 1 GB 配额。因此 Gitee 的两个“版本”是**去掉上述重型旧截图/证据目录后的精简快照**；代码、规则、测试、构建配置、文本说明仍保留。链接到被省略图片的文档在 Gitee 上可能缺图，完整内容看本地或 GitHub。

**不被省略的内容**：`README.md`、`docs/PROGRESS-PLAN.md`、开发手册/实施计划/ROUTE/各阶段文本证据说明、`core/`、`ios/`、`android/`、`ohos/`、`ui/`、`tools/`、`contracts/`、`core-test/`、`rules/`、`agents/`、`bin/`、`docs/spec/` 等。当前只省略下列四个目录（仅 Gitee slim 快照）：

- `docs/redesign/assets`
- `docs/handoff/assets`
- `docs/quality/evidence`
- `docs/recognition-v2.1/evidence`

## 平时怎么用

```bash
cd ~/看谱软件/guitar-score
bin/sync.sh --status     # 看 Gitee 现有 refs + 最近两个本地 main 快照 + 最近 slim 构建
bin/sync.sh --push       # 显式重建两个精简快照并 force 更新 Gitee main
```

- **不再每次提交自动推 Gitee**。`bin/hooks/post-commit` 仍会调用 `bin/sync.sh`，但默认分支现在是提示后安全退出，不会 force、不会上传、不会阻塞提交。
- `python3 bin/gitee-slim-sync.py` 只在本机 `~/Library/Application Support/guitar-score-gitee-mirror/build` 构建，不推远端、不改本地 main。
- 本地完整历史仍在 `main`；GitHub `ningxialaofnag/guitar-score` 仍是完整镜像，由独立的 `com.kevin.guitar-score-github-sync` 直接从本地 `main` 快进同步（不依赖 Gitee）。
- Gitee 的 `gitee/main` 是独立合成历史，**不要**再用 `git push gitee main` 或 `git pull gitee main` 把它当完整分支合并；只用上述脚本显式更新远端。远端 `gh` 也只用于 GitHub 完整历史。

## 配额维护

- 每次 force 更新新的两个合成提交后，Gitee 服务端可能暂时保留不可达旧对象直到 GC；所以 `--push` 必须显式运行，不能放回每次提交钩子。
- 如果 Gitee 容量再次告警：**不要再直接删仓库**。先确认本地与 GitHub 完整历史完好，联系 Gitee 处理不可达对象/容量或确认仍可恢复；只有用户明确同意、且已先验证新仓库写权限时才重建。恢复后用 `bin/sync.sh --push` 只推两个精简提交，并核对远端仅 `main`、提交数 2、容量约 17 MiB。
- 不要再往 Gitee 添加大截图、运行日志、二进制证据或新的历史 tag；这些只进本地/GitHub。仓库公开，所以不要把凭据或私钥提交进任何仓库。
