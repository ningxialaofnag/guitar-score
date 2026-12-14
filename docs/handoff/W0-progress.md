# W0 执行进度（自动更新）

> 给「不看代码、只看进展」的人读。机器可读的进度在 [`agents/status.yaml`](../../agents/status.yaml)，渲染页是 [`docs/PROGRESS.md`](../PROGRESS.md)。
> 最后更新：2026-12-14 14:20

## 今天定下的六件事

| # | 决定 | 为什么 | 记录 |
|---|---|---|---|
| 1 | **iPad 首发**，iPad + 安卓 + 鸿蒙 NEXT 三端同构 | 用户明确 iPad 最好用、必须最先上架 | 冻结项 F-13 |
| 2 | 技术栈 **Kotlin Multiplatform + Compose Multiplatform** | 现有 `core/` 已是 Kotlin 模块化；一套逻辑编三端；鸿蒙走 CMP ohos 分支 | [ADR-009](../adr/README.md) |
| 3 | 识别引擎 **oemer 降为原型候选** | 实测 125 秒/页，超预算 8 倍；权重许可受限；无吉他语义 | [ADR-004](../adr/README.md) |
| 4 | 许可证 **维持 Apache-2.0** | oemer 代码是 MIT，与 Apache 兼容；协议本身随时可改 | [ADR-003](../adr/README.md) |
| 5 | **渲染自研**（CMP + Skia + SMuFL） | 实测比 WebView+VexFlow 快 2.2–3.2 倍，且横坐标完全可控 | [ADR-002](../adr/README.md) |
| 6 | **工期 32 周 → 44 周** | 自研渲染 24–30 人周，原估漏算鸿蒙分支与视觉回归 | 冻结项 F-12 |

**坏消息先摆在明处**：工期从 32 周变成 44 周，识别引擎没有一次到位。这两个都是实测逼出来的，不是拍脑袋。宁可现在改口，不要做到一半再改。

## 已完成（可验证，不是「写完了」）

| 卡 | 内容 | 证据 |
|---|---|---|
| T-0001 | 九个接口契约 + 五个数据 schema | `python3 contracts/validate_schemas.py` 通过；契约源码 Kotlin 编译 140 class |
| T-0002 | 定弦与指板表 120 位 | 32 个测试全绿；120 行手写期望表逐点断言；独立脚本重算 0 mismatch |
| T-0004 | KMP 三目标工程骨架 + CI 编译门 | `core:model` 的 jvm 编译、iosArm64 编译、framework 链接、10 个测试全过 |
| T-0005 | CMP 自绘渲染十项验证 | 整页 7.04 ms / 滚动 59.7 fps / 重排 8.15 ms |
| T-0006 | 平台矩阵与许可结论 | 三端可行，Apache-2.0 维持 |
| T-0008 | oemer 实测 | 125 s/页、137 MiB 模型、5417 行后处理待移植 |

## 正在跑

| 卡 | 角色 | 干什么 |
|---|---|---|
| T-0101 | A2 | 演奏顺序展开器 — **已完成**，46 个测试（反复/一二房/D.S./Coda/死循环防护） |
| T-0103 | A2 | MusicXML 导入与往返保真 |
| T-0207 | A3 | 排版骨架（断行、两端对齐、五线六线共用横坐标） |
| T-0104 | A1 | 音高→弦品候选枚举（指法求解的第一步） |

## 需要你知道的判断（我都做了，理由在 ADR 里）

1. **渲染自研而不是用现成库**：现成 JS 库要塞 WebView，在 iPad 上滚动和光标跟随会废。实测差距 2–3 倍，不值得省这个钱。
2. **oemer 不当主引擎**：125 秒一页，用户等不了。产品形态改成「后台导入 1–2 分钟 + 进度条」，同时两周内验证能否压到 2 分钟内，压不到就换自研小模型。
3. **六线谱弦距 2 space**，直接后果是整页行数从 10 降到 7。品位数字太小会看不清，这个妥协必须做。

## 已知的坑

1. 鸿蒙 `ohosArm64` 需要社区工具链，骨架里先用开关关闭，不影响 iPad 与安卓。
2. oemer 模型 137 MiB，不进 git，用 `core/omr/models/FETCH.md` 的脚本取。
3. 本机没有 iPad / 安卓真机，所有「真机耗时」都是 Mac 或模拟器基准，标为待复核。
4. CMP iOS 必须设 `CADisableMinimumFrameDurationOnPhone`，否则直接崩溃（同时是 120Hz 开关）。

## 怎么自己看进度

```bash
cd ~/看谱软件/guitar-score
git log --oneline -20           # 最近做了什么
python3 bin/progress.py --check # 进度页是否漏刷
bash bin/sync.sh --status       # 与 Gitee 差多少
```

每个 spike 的完整报告在 `docs/handoff/`：`kmp-scaffold.md`、`render-spike.md`、`oemer-spike.md`。
