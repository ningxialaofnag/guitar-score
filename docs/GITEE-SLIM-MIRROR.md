# Gitee / GitHub 精简镜像说明（2026-12-22 初建；2026-12-27 起双端同链）

## 当前状态（2026-12-27 11:2x CST）

**GitHub 与 Gitee 现在都是 slim 快照镜像，共享同一条合成增量链，不再有哪个远端保留完整历史。**

- 两端 `main` 都是 `2f2a3ac09a34ae85860c617deb021d2b91e60489`，链长 3：`e7ada723`（源 `364dc6be`）→ `f8fe37a3a`（源 `2e4f3eae`）→ `2f2a3ac`（源 `90adb0c4c`）。
- **1,932 个跟踪文件，内容 46,274,877 字节（44.1 MiB）**；Gitee 新克隆 `.git` 实测 **17.8 MiB**。
- GitHub API `size` 仍显示 **1,318,142 KB**：旧完整历史留下的不可达对象要等 GitHub 自己 GC，现状与下一步见 [REPO-HYGIENE-2026-12-27.md](REPO-HYGIENE-2026-12-27.md) §8。
- **完整历史只保留在本地 + 离线 bundle**：
  - 本地 `main`：**1,567 个提交**（最新 `90adb0c4c`），完整历史，快照工具不改写它。
  - `/Users/kevin/看谱软件/_archive/guitar-score-full-history-2026-12-27.bundle`：**1,382,143,114 字节**，sha256 `b66c7a6ae6000e43c7d3787f5f7dc25cbb95ff5554795cf98ddbe3991a307afc`；2026-12-27 11:05 以 `git bundle create … --all` 生成，含 **58,530 个 refs**（旧 GitHub 分支/tag、checkpoint refs 等），`git bundle verify` 显示 "The bundle records a complete history."。该文件在仓库外的工作区 `_archive/`，不在 Git 里，不随推送。
  - 2026-12-27 11:06 GitHub 已 force 为两快照链，并删除 4 个旧分支 + 标签 `v0.1.0`（旧 refs 清单与 SHA 见 REPO-HYGIENE 文档 §7 与 `_archive/guitar-score-refs-before-slim-2026-12-27.txt`）。**GitHub 不再有完整历史。**
- **每段收尾**：提交后运行 **`bin/repo-close.sh`**（= `--push`）向两端各推一次同一个快照；**旧 `bin/sync.sh` 仍可用**（`--status` / `--push` 转发给 `repo-close.sh`，不带参数只提示）。
- **2026-12-27 事故与硬规则**：本轮本地清理把 `ios/build/` 整目录当缓存删除，**误删了正在 QA 的 `GuitarScore-release.app`，QA 被阻塞；QA 已重建校验**（lead 通报）。此后 **候选 release、`ios/build/*.app`、`dist/`、`installDist` 输出、任何带候选 SHA 的构建输出永不清理**；只清纯可再生缓存且清前逐个 `ls` 确认。详见 REPO-HYGIENE 文档 §5 / §6 及本文末尾。

> 2026-12-27 更正：原版此处写「本地与 GitHub 保留完整历史」——自 GitHub 也改为 slim 后**已不成立**；完整历史只在本地 + 上面的离线 bundle。

## 2026-12-22 初建记录（历史）

**2026-12-22 17:29 CST 的状态：Gitee 已恢复，`https://gitee.com/pcmsc/guitar-score` 可访问。** 用户在 Gitee 网页重建了同名公开空仓库；当时只向这个空仓库推送了近两个精简快照，独立克隆核对为恰好 2 个提交 / 1762 个跟踪文件 / `.git` 约 17 MiB，远端只有 `refs/heads/main`、无其它分支或 tag。随后按同规则更新过两快照。（2026-12-27 起改为双端同链，见上。）

**事故与恢复边界（2026-12-22；2026-12-27 更新）**：清理超限旧 Gitee 仓库时，我未先确认本机旧仓库级令牌能否新建仓库，删除后旧仓库（含其旧历史）不可恢复，重建曾返回 403 / 页面 404；这是操作失误。本地完整历史始终未删，用户重建空仓库后已恢复 Gitee。**2026-12-27 起 GitHub 也改为 slim 快照，完整历史只在本地 + 离线 bundle**（此前 GitHub 曾保留完整历史，现在不再如此）。GitHub 与 Gitee 现在是**同一条合成快照链**，与本地真实历史不同；不应 fetch/merge 互相同步，也不要把本地 `main` 直接推给任一端。完整证据/截图只在本地与 bundle；两端的快照含全部代码、规则、测试、构建配置和文本说明（只省略下面列出的 4 个重型目录）。

**Gitee 仓库简介（2026-12-22 经用户要求完善并公开回读，190 字）**：

> 专为古典吉他手打造的看谱、识谱与练琴软件（工程持续开发中）。可导入并批注 PDF/图片原谱、看谱和按行放大演奏；五线谱与六线谱逐音对照，自动给出可修改的弦位、品位和左右手指法；AI 辅助识谱与人工校对，配节拍器、调音和实时跟谱校准。基于 Kotlin Multiplatform，面向 iPad、Android、鸿蒙 NEXT 同构开发，iPad 优先；实测进度与边界见仓库文档。

## 结论

- **本地仓库保留完整历史、全部分支/tag 和全部文档/证据/截图**（完整历史只在这里和离线 bundle）；不改写、不丢历史。
- **GitHub 与 Gitee 都只保留最近一小段 slim 快照链**，两端共享同一条合成历史：当前 3 个快照提交（2026-12-27 11:18 后，tip `2f2a3ac`）。每段收尾追加 1 个（快进）；链长到 12 自动压回最近两个（一次 force-with-lease）。旧分支/旧 tag 已不在两远端上，保存在本地 + bundle。
- 仓库地址不变：<https://github.com/ningxialaofnag/guitar-score>、<https://gitee.com/pcmsc/guitar-score>；仍然公开。
- 每个快照提交的正文写明对应的本地 `main` 原始提交号；tree = 本地 `main` 去掉 4 个重型目录（脚本建后校验）。

## 为什么不能只截短历史

2026-12-22 检查时，当前快照的 `docs/` 约 **1485 MB**，其中主要是历次重设计/交接/评测截图和运行证据：

| 目录 | 当前快照约 |
|---|---:|
| `docs/redesign/assets` | 1083 MB |
| `docs/quality/evidence` | 230 MB |
| `docs/handoff/assets` | 114 MB |
| `docs/recognition-v2.1/evidence` | 37 MB |

整个代码树约 1.5 GB；即使只保留当前一个完整提交，git pack 仍约 1.1 GB，单靠删除旧提交无法让远端低于 1 GiB 量级配额。因此两端的“版本”是**去掉上述重型旧截图/证据目录后的精简快照**；代码、规则、测试、构建配置、文本说明仍保留。链接到被省略图片的文档在远端可能缺图，**完整内容看本地或离线 bundle**（GitHub 自 2026-12-27 起同样省略这 4 个目录）。

**不被省略的内容**：`README.md`、`docs/PROGRESS-PLAN.md`、开发手册/实施计划/ROUTE/各阶段文本证据说明、`core/`、`ios/`、`android/`、`ohos/`、`ui/`、`tools/`、`contracts/`、`core-test/`、`rules/`、`agents/`、`bin/`、`docs/spec/` 等。当前只省略下列四个目录（GitHub 与 Gitee 的 slim 快照相同）：

- `docs/redesign/assets`
- `docs/handoff/assets`
- `docs/quality/evidence`
- `docs/recognition-v2.1/evidence`

## 平时怎么用

```bash
cd ~/看谱软件/guitar-score

bin/repo-close.sh              # 每段收尾（= --push）：本地 main 有新提交时，向 gh + gitee 各追加 1 个快照
bin/repo-close.sh --status     # 只查询（不推送）：本地 main / 两端快照 / 体积
bin/repo-close.sh --only gitee # 只推一端（调试；下一次两端收尾会先对齐，再按阈值处理）

# 旧入口仍可用：
bin/sync.sh --status           # → repo-close.sh --status
bin/sync.sh --push             # → repo-close.sh
```

- **不再每次提交自动推**。`bin/hooks/post-commit` 仍会调用 `bin/sync.sh`，但无参数时只打印提示后安全退出，不 force、不上传、不阻塞提交。**推送是每段收尾的显式一步：提交后运行 `bin/repo-close.sh`。**
- 本地 `main` 没变时脚本是幂等的（`已是最新快照，无需推送（幂等）`）；有已跟踪未提交文件时会提醒（快照只取已提交的 `main`）。
- `python3 bin/gitee-slim-sync.py` 已降级为 legacy：无参数只在本机 `~/Library/Application Support/guitar-score-gitee-mirror/build` 构建，不推远端、不改本地 main；`--push` 转发到 `repo-snapshot-push.py --push --only gitee`（不再单独 force 重建两提交链）。
- 本地完整历史仍在 `main`；快照脚本不改本地 main，也不改写它的历史。
- **两端共享同一条合成历史**：不要 `git push gh main` / `git push gitee main` 把本地完整 main 推上去，也不要 `git pull gitee main` / `git merge` 把合成链合进本地；只用 `bin/repo-close.sh` 显式更新远端。
- 链长到 12（默认 `MAX_CHAIN`）时，下一次收尾把链压回「最近两个快照」并做一次 `--force-with-lease`；应急 `bin/repo-close.sh --max-chain 2` 或 `--reset-two`（从最近两个本地 main 快照重建 2 提交链并 force-with-lease 推两端）。

## 配额维护

- 平时是**链尾追加快照、快进 push**（每次 1 个提交），不会每段 force；只有链长到阈值压回两快照时才 force-with-lease 一次，避免服务端反复堆积不可达对象。
- force 后服务端**可能暂时保留不可达旧对象直到 GC**。GitHub API `size` 会滞后（2026-12-27 11:2x 仍是旧值 1,318,142 KB，而链内容只有 44.1 MiB）；Gitee 以新克隆 `.git` 实测为准（17.8 MiB）。**观察即可，不要为了降体积反复 force**（会新增不可达对象）。数周不降或接近上限时，联系 GitHub / Gitee Support 请求回收不可达对象；不要删仓库重建。
- 如果容量再次告警：先确认本地完整历史与 bundle（REPO-HYGIENE §7）完好；联系平台处理不可达对象/容量或确认仍可恢复；只有用户明确同意、且已先验证新仓库写权限时才重建。恢复后跑 `bin/repo-close.sh`（或 `--reset-two`）只推快照链，并核对两端仅 `refs/heads/main`、链长、文件数与体积。
- 不要再往任一端添加大截图、运行日志、二进制证据或新的历史 tag；这些只在本地与 bundle。仓库公开，所以不要把凭据或私钥提交进任何仓库。

## 清理本地缓存时的硬规则（2026-12-27 事故后）

- **永不清理**：候选 release（准备交付/正在 QA/已交付的 app、apk、aab、ipa、zip、dmg 等）及其目录；**`ios/build/*.app`**（含 `GuitarScore-release.app`，`ios/build/` 不整目录删）；**`dist/`**；**`installDist` 输出**；**任何带候选 SHA 的构建输出**；已跟踪文件、`docs/**` 证据、真值、模型权重、git 历史/refs/stash/worktree。
- **只清纯可再生缓存**（`.gradle/`、`.kotlin/`、Gradle/KMP 模块 `build/` 等），**清前逐个 `ls` 确认**没有 `.app/.apk/.aab/.ipa/.zip` 或候选 SHA；用显式清单，不用通配符；记录清单与大小。gitignored ≠ 可删，`tracked=0` ≠ 无价值。
- 事故与完整规则：[REPO-HYGIENE-2026-12-27.md](REPO-HYGIENE-2026-12-27.md) §5 / §6（iOS 候选 release 被误删导致 QA 阻塞，QA 已重建校验）。
