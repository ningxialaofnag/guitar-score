# W0 执行进度（自动更新）

> 这份文件给「不看代码、只看进展」的人读。每次派工与合并后更新。
> 机器可读的进度在 [`agents/status.yaml`](../../agents/status.yaml)，渲染页是 [`docs/PROGRESS.md`](../PROGRESS.md)。

## 2026-12-14 定下的四件事

| # | 决定 | 为什么 | 记录 |
|---|---|---|---|
| 1 | **iPad 首发**，平台为 iPad + 安卓 + 鸿蒙 NEXT 三端同构 | 用户明确 iPad 最好用、必须最先上架 | 冻结项 F-13 |
| 2 | 技术栈 **Kotlin Multiplatform + Compose Multiplatform** | 现有 `core/` 已是 Kotlin 模块化；一套业务逻辑编到三端；鸿蒙走 CMP 官方 ohos 分支 | [ADR-009](../adr/README.md) |
| 3 | 识别引擎 **oemer（MIT）**，ONNX 模型 + 三端原生 onnxruntime | iPad 无 JVM，Java 系（Audiveris）出局；oemer 专为拍照谱设计且许可宽松 | [ADR-004](../adr/README.md) |
| 4 | 许可证 **维持 Apache-2.0** | oemer 是 MIT，完全兼容，不需要改协议；协议本身随时可改 | [ADR-003](../adr/README.md) |

## 正在跑的三条线（第一批）

| 卡 | 角色 | 干什么 | 进度 |
|---|---|---|---|
| T-0004 | A8 | KMP 工程骨架：九个 core 模块、jvm/iosArm64 目标、`kmp-target-check` | 进行中 |
| T-0008 | A6 | oemer 模型验证：模型多大、单页多久、后处理多少行 | 进行中 |
| T-0001 | A0 | 九个接口 IDL + 五个数据 schema + 符合性测试骨架 | 进行中 |

三条线写不同目录，互不冲突：`core/` 与 `_ci/`（骨架）、`core/omr/`（模型）、`contracts/`（契约）。

## 已知的坑（先说在前面）

1. **鸿蒙目标 `ohosArm64` 标准 Kotlin 插件不认**，骨架里先用开关关闭，接鸿蒙时再启用。这不影响 iPad 与安卓先跑起来。
2. **oemer 后处理约 5000 行 Python 要重写成 Kotlin**，这是识别通道最大的工作量，不是「接个库」那么简单。
3. **模型文件可能有几十 MB**，不进 git 仓库，用下载脚本或 Release 分发。
4. **本机没有 iPad / 安卓真机**，所有「真机耗时」类验证只能先给出 Mac 上的基准值，标为待真机复核。

## 下一步（骨架合入后）

- T-0002 指板表与定弦生成器（纯逻辑，可独立验证 120 位全对）
- T-0003 黄金集标注协议与首批五首
- T-0005 渲染方案 spike（十项验证）

## 怎么自己看进度

```bash
cd ~/看谱软件/guitar-score
git log --oneline -20          # 最近做了什么
python3 bin/progress.py --check # 进度页是否漏刷
bash bin/sync.sh --status       # 与 Gitee 差多少
```
