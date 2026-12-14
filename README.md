# guitar-score　施工骨架

《古典吉他智能谱务系统-开发手册 v1.1》的**可执行部分**。
手册说「谁改什么、怎么合」，这个仓库把这套规则变成能跑的脚本。

## 四件东西，各管一段

| 文件 | 是什么 | 谁用 |
|---|---|---|
| `agents/roster.yaml` | 九个角色的唯一来源（写权、禁止、DoD） | 人改这一份 |
| `agents/gen.py` | 生成九份角色包（ROLE / PROMPT / CARD / HANDOFF） | 人跑一次 |
| `agents/dispatch.py` | 派一张卡：开 worktree + 打印开工说明 | 派活的人 |
| `_ci/check_boundary.py` | 越界检查：改的文件是否在写权内 | CI，每次 PR |
| `_ci/g0.sh` | G0 八条提交门 | 每次 PR 前 |

## 现在就能跑

```bash
cd ~/看谱软件/guitar-score

python3 agents/gen.py          # 改了 roster 之后重生成角色包
python3 agents/gen.py --check  # CI：角色包与 roster 是否一致
python3 agents/dispatch.py --list          # 42 张卡
python3 agents/dispatch.py T-0005          # 开工作位 + 打印开工说明
python3 agents/dispatch.py --close T-0005  # 卡合完删工作位

ROLE=A1 bash _ci/g0.sh         # 提交前自检（边界、契约快照、提交信息…）
```

## 三条不写在文档里、写在机器里的规矩

1. **写权只有 roster.yaml 里那份**。不在列表里的目录，改一行也算越界，`check_boundary.py` 直接拒。
2. **契约变更必须带 RFC 编号**，且只有 A0 能改；`contracts/.snapshot` 是哈希锁，改了不盖章 G0 就红。
3. **黄金集只有 A7 能改**。算法角色改不了考卷，这是防「改测试让它变绿」的最后一道锁。

## 同步与回溯

本地 git 是唯一真相，Gitee 是异地备份。仓库地址：https://gitee.com/pcmsc/guitar-score

```bash
git sync            # 推当前分支（含 tag）
git sync --status   # 与 Gitee 差几个提交
```

`post-commit` 钩子会在每次提交后后台自动推送，失败只写 `.git/gitee-sync.log`，不阻塞提交。
凭据在 `~/.config/gitee/`（600），说明文档在 `~/Documents/看谱软件-Gitee同步说明.md`。

回溯：`git tag` 看里程碑；`git revert <号>` 撤销单次提交；每个波次结束打 `v0.X.0`。

## 目录

```
contracts/    契约（IDL + schema + 错误码）       只 A0 写
core/         纯逻辑，零平台依赖                  A1/A2/A3/A5 分区写
core-test/    黄金集与回归                        只 A7 写
android/      第一版唯一的端                       只 A4 写
rules/        版本化知识库（YAML + Schema）        A0 定稿、A2 维护
tools/        score-lint / golden-build / lint-deps
docs/adr/     决策记录（开工前八条 ADR 见手册 §10.4）
docs/handoff/ 交接单归档
agents/       角色包（生成物）+ roster/cards（源）
_ci/          G0 与边界检查
```

## 还没做的（等 0a 定语言/渲染/许可证）

- `tools/lint-deps/`：依赖方向矩阵检查（W0 · T-0004）
- `tools/golden-build/`：从标注生成黄金集（W0 · T-0003 配套）
- `Makefile` 的 `lint / test / deps / build` 四个目标：语言定了再接
- GitHub Actions 工作流：本机先跑 `_ci/g0.sh`，远端 CI 等仓库建好再接

语言没定之前，这四件事不猜着做——手册 §10.4 的 ADR-001～ADR-008 是它们的上游。
