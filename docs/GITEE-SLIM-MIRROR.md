# Gitee 精简镜像说明（2026-12-22）

## 当前恢复状态（2026-12-22 17:15 CST）

清理时已删除超限旧仓库，但本机保存的两枚 Gitee 令牌都是**旧仓库级令牌**，无权调用账号级“新建仓库”，Gitee API 返回 403；旧个人仓库删除后官方不可恢复，所以 `https://gitee.com/pcmsc/guitar-score` **暂时 404**。这是本次清理的失误（应先确认建库权限再删）。本地完整仓库与 GitHub 已先推好，均未丢数据：本地/GitHub `main` 的 `d3cc63bf` 含完整历史。两个精简快照已在 `~/Library/Application Support/guitar-score-gitee-mirror/build` 准备并验证（2 提交、约 17 MiB `.git`）。

**恢复只需用户在 Gitee 网页重新建空公开仓库 `guitar-score` 并提供对该仓库可用的新令牌**（或登录 Gitee 后由 DSH 继续），然后执行 `bin/sync.sh --push`。本页其余内容是恢复后的目标规则，不代表 Gitee 目前已恢复。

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
- 如果 Gitee 容量再次告警：先确认本地和 GitHub 的完整历史完好，再按维护手册重建 Gitee 仓库（删除旧仓库→同名重建公开仓库→用 `bin/sync.sh --push` 推两个精简提交），并保留仓库描述。此次首次清理就是这样做的，避免旧仓库的不可达对象继续占配额。
- 不要再往 Gitee 添加大截图、运行日志、二进制证据或新的历史 tag；这些只进本地/GitHub。仓库公开，所以不要把凭据或私钥提交进任何仓库。
