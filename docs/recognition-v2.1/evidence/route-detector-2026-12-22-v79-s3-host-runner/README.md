# v79 · W-C 第二段 App 内部 S3 宿主输入核验 / 逐行 carry runner

日期：2026-12-22。对应报告：[V21-203-S5-S3-HOST-RUNNER-v79.md](../../V21-203-S5-S3-HOST-RUNNER-v79.md)。

## 内容

- `audit_s3_host_runner_v79.py`：纯 stdlib、只读审计。读取仓库源码及已产出的 App JUnit XML；不执行应用代码/测试、不跑 Gradle、不联网/调模型、不写工作区。
- `s3-host-runner-v79-audit.json`：脚本 stdout 的单行 JSON（`sort_keys`、紧凑、末尾一个换行）。

新实现 SHA-256：`7380da6ebd482b3b8b10af6685382855d3c5e2020c349f0f9505540443749118`。

新测试 SHA-256：`9622f31ff06cdbc18a45d129389ea7ac794206f62e364fb2968be227990eb50d`。

脚本 SHA-256：`cf076ec72c56448ebf77ac824d99502553d2cea86cd1189632dc89a010ebac93`。

报告 JSON SHA-256：`54ab53d3b3b320ae44e692ab360a34e5b5f3989c8ec954d4255a52666179e9ae`。

## 固定事实

- 固定 **14** 个输入：本轮 2 个新文件 + 12 个未改文件（S3 `ValidationContext`/规则校验器/`PageManifestJson`/DTO/页 finalizer/S4 引擎/证据 schema/S1 与 S2 宿主/W-B 证据投影/App 构建/上一轮报告），核对 SHA-256、字节数和行数。
- 实读新 App 内部实现 **309 行**、新测试 **593 行**。新符号 `S3HostLineSeed`、`S3HostCarryContinuation`、`S3HostPageStart`、`S3HostPageSeed`、`S3HostValidatedLine`、`S3HostBlockReason`、`S3HostPageRun`、`S3HostPageExecutor` 只在自身 App 内部文件出现，产品调用 0；没有执行代码引用模型/S4/reviewer/页 finalizer/证据/IO/协程，唯一调用是未改动的 `RecognitionRuleValidator.validateLine`。
- 源码核对 **35** 项：seed 字段无默认值、续页令牌私有构造；同页 manifest 原文/哈希/typed 一致；`quality=pass/noStaff=false`/非空系统；S2 必须 Completed；页身份、系统 ID/order/crop 与 LineResult 逐项绑定；seed 数量、续页相邻页/上一行属性、负起始小节、提前终行、页内后继缺上一行属性全部在唯一 `validateLine` 前拒绝；所有 context 字段逐项来自显式 seed；页内 carry 只取上一行 `outcome.carry`；显式起点才直接构造 `RuleCarry()`；非末行 `Completed` 才用实际 `finalCarry` 和页号产生续页令牌。
- 实读 `ios/app/build/test-results/jvmTest/TEST-*.xml`：全 App JVM **108 套件 / 877 测试 / 0 失败 / 0 error / 0 skipped**；新 `S3HostPageExecutionTest` **14 测试**且名称与脚本固定清单一一相等。JUnit XML 是构建产物，不固定其字节哈希；只保留观察到的计数和名称。
- **边界**：全合成/内存夹具，未联网/调真实模型/真实识读/写页证据/切产品；未改冻结契约、规则、S1/S2/W-B、页 finalizer 或 S4；新增依赖 0、新 D 编号 0。`Completed` 只是 S3 校验跑完，仍可含 Violation，不是 AcceptedPage、页包、Score 或 K1–K6。W-G06 的宿主 seed 生产来源、W-G07 的真实 reviewer/最高档、Q-06 自动结案关闭、W-G05 页证据口径仍未闭环。

## 复跑

先按报告跑完 `:ios:app:jvmTest --rerun-tasks`，再运行：

```bash
python3 -m py_compile docs/recognition-v2.1/evidence/route-detector-2026-12-22-v79-s3-host-runner/audit_s3_host_runner_v79.py
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v79-s3-host-runner/audit_s3_host_runner_v79.py
```

脚本不运行 Gradle/测试，不写工作区；仓库根与 `/tmp` 工作目录运行，stdout 应逐字节一致。
