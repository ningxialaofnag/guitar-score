# W0 执行进度（自动更新）

> 给「不看代码、只看进展」的人读。机器可读的进度在 [`agents/status.yaml`](../../agents/status.yaml)，渲染页是 [`docs/PROGRESS.md`](../PROGRESS.md)。
> 最后更新：2026-12-14 15:00 · 8/42 卡完成

## 今天定下的七件事

| # | 决定 | 为什么 | 记录 |
|---|---|---|---|
| 1 | **iPad 首发**，iPad + 安卓 + 鸿蒙 NEXT 三端同构 | 用户明确 iPad 最好用、必须最先上架 | 冻结项 F-13 |
| 2 | 技术栈 **Kotlin Multiplatform + Compose Multiplatform** | 现有 `core/` 已是 Kotlin 模块化；一套逻辑编三端 | [ADR-009](../adr/README.md) |
| 3 | 识别引擎 **oemer 降为原型候选** | 实测 125 秒/页，超预算 8 倍；权重许可受限；无吉他语义 | [ADR-004](../adr/README.md) |
| 4 | 许可证 **维持 Apache-2.0** | oemer 代码是 MIT，与 Apache 兼容；协议随时可改 | [ADR-003](../adr/README.md) |
| 5 | **渲染自研**（CMP + Skia + SMuFL） | 实测比 WebView+VexFlow 快 2.2–3.2 倍，横坐标完全可控 | [ADR-002](../adr/README.md) |
| 6 | **工期 32 周 → 44 周** | 自研渲染 24–30 人周，原估漏算鸿蒙分支与视觉回归 | 冻结项 F-12 |
| 7 | **排版按记谱顺序，反复段落只印一遍** | 按演奏顺序排会把反复段印两遍，32 小节的曲子印成 160 小节 | RFC-2026-003 |

第 7 条是今天最有价值的一次纠错：它是在渲染层还没铺开时被发现的，晚两天就要返工整个排版引擎。

## 已完成（可验证，不是「写完了」）

| 卡 | 内容 | 证据 |
|---|---|---|
| T-0001 | 九个接口契约 + 五个数据 schema | schema 校验通过；契约源码 Kotlin 编译 140 class |
| T-0002 | 定弦与指板表 120 位 | 32 个测试；120 行手写期望表逐点断言；独立脚本重算 0 mismatch |
| T-0003 | 黄金集标注协议与首批五首 | 进行中 |
| T-0004 | KMP 三目标骨架 + contracts 模块 + CI 门禁 | jvm / iosArm64 / framework 链接 / 10 个测试全过 |
| T-0005 | CMP 自绘渲染十项验证 | 整页 7.04 ms / 滚动 59.7 fps / 重排 8.15 ms |
| T-0006 | 平台矩阵与许可结论 | 三端可行，Apache-2.0 维持 |
| T-0008 | oemer 实测 | 125 s/页、137 MiB 模型、5417 行后处理 |
| T-0101 | 演奏顺序展开器 | 46 个测试；JVM 线程 join(2000) 真验证不挂死 |
| T-0102 | 变音作用域 R1–R7 | 75 个测试；AlterSource 四值区分来源 |
| T-0103 | MusicXML 导入与导出 | 41 个测试；200 小节解析 6 ms；未解析节点按路径回填 |
| T-0104 | 音高→弦品候选枚举 | 38 个测试；300 音热态 2.5 µs/页 |
| T-0207 | 排版骨架 | 40 个测试；event_x 差 0.0；200 小节重排约 1 ms |

## 正在跑

| 卡 | 角色 | 干什么 |
|---|---|---|
| T-0105 | A1 | 手型模型（横按、部分横按、手指分配） |
| T-0207 | A3 | 按「记谱顺序」重构排版引擎（第 7 条决定的落地） |
| T-0003 | A7 | 黄金集五首 + 标注协议 + 校验器 |
| T-0102 | A2 | 把变音解析暴露成契约方法 |

## 需要你知道的判断（都做了，理由在 ADR / 提交信息里）

1. **渲染自研而不是用现成库**：JS 库要塞 WebView，iPad 上滚动和光标跟随会废。实测差 2–3 倍，不值得省。
2. **oemer 不当主引擎**：产品形态改成「后台导入 1–2 分钟 + 进度条」，两周内验证能否压到 2 分钟，压不到换自研小模型。
3. **六线谱弦距 2 space**：品位数字太小看不清，代价是整页行数从 10 降到 7。
4. **反复段落只印一遍**：排版按记谱顺序，timeline 只用来做光标映射。

## 已知的坑

1. 鸿蒙 `ohosArm64` 需要社区工具链，骨架里先用开关关闭。
2. oemer 模型 137 MiB，不进 git，用 `core/omr/models/FETCH.md` 取。
3. 本机没有 iPad / 安卓真机，所有「真机耗时」都是 Mac 或模拟器基准。
4. CMP iOS 必须设 `CADisableMinimumFrameDurationOnPhone`，否则崩溃（同时是 120Hz 开关）。
5. **多角色并行共用 git 暂存区**会互相污染提交，收口时一律先 `git reset` 再精确 `git add`。

## 怎么自己看进度

```bash
cd ~/看谱软件/guitar-score
git log --oneline -30           # 最近做了什么
python3 bin/progress.py --check # 进度页是否漏刷
bash bin/sync.sh --status       # 与 Gitee 差多少
```

每个 spike 的完整报告在 `docs/handoff/`：`kmp-scaffold.md`、`render-spike.md`、`oemer-spike.md`、`layout-skeleton.md`、`W0-progress.md`。
