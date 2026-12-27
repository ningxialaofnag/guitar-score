# D-053 外围三线并行 · 所有权与边界（2026-12-27 用户定，主项目线 lead 落档）

> 用户 2026-12-27 批准：主线不变（D-053 继续、一次只修一条、fail-closed、不改阈值/权重/契约/truth、不开 #06），
> 并发只发生在外围：训练数据线、QA 线、文档线各干一件事，谁也不越界。
> 本文件归**主项目线（lead）**，其它线只读；变更须 lead 落笔并注明用户批准。

## 0. 铁律不变

- D-053 仍是唯一 running 缺陷；**同一时刻只有主项目线一个入口在改产品代码与 truth**（开发子代理一次只做一条）。
- 不修新发现的问题（只登记 `docs/DEFECTS.md`）、不绕路、不换目标；要改路线停下报用户。
- `acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false` 一律不得写成 true。
- 任何线都不得修改：识别产品源码、truth 内容、阈值、权重、params、契约/schema/snapshot、`REFINEMENT-REGISTRY.md`、`HELDOUT-LOCK-D053.json`、本文件。

## 1. 四条线（含主线）与写入边界

| 线 | 谁 | 可写（唯一） | 只读 / 禁止 |
|---|---|---|---|
| **主线** | lead + dev-sliceN | 识别 `tools/local-pitch-detector/**` 及必要产品/契约代码、`docs/DEFECTS.md`、`docs/recognition-v2.1/REFINEMENT-REGISTRY.md`、`docs/recognition-v2.1/HELDOUT-LOCK-D053.*`、`docs/recognition-v2.1/PARALLEL-LANES-2026-12-27.md`、本段 evidence `artifacts/after-sliceNNN/**`（QA 子目录除外） | 不再写 `docs/PROGRESS-PLAN.md`（归文档线）；不改 truth；不改 held-out 名单 |
| **训练数据线** | data-line | 仅 `docs/recognition-v2.1/training-data/**` | 只读 truth 与识别输出；**不改识别链路代码、不改 truth 内容、不改阈值/权重**；不训练模型 |
| **QA 线** | qa-line | 仅当段 `artifacts/after-sliceNNN/audit-qa/**`（自己的 evidence 子目录） | 不改产品代码、不改 truth、不替开发修 bug；只跑既有验收、出报告、登记问题 |
| **文档线** | docs-line | 仅 `docs/PROGRESS-PLAN.md`、`docs/PROGRESS-HISTORY.md`、`docs/recognition-v2.1/SCORING-CALIBERS.md` | 只动 docs；不碰代码、truth、evidence、其它文档 |
| **仓库线** | repo-line | `bin/` 同步脚本（repo-*、gitee-slim-sync.py、sync.sh）、`docs/REPO-HYGIENE-*.md`、`docs/GITEE-SLIM-MIRROR.md`、`/Users/kevin/看谱软件/_archive/**` | 产品代码/truth/evidence 只读；不删内容；不动本地 main 历史；不删远端仓库 |

**防打架**：同一条线内也一次只交一段；发现需要写别人的文件，停下来写进自己的报告由 lead 处理。

## 2. 各线交付

### 2.1 训练数据线 · `docs/recognition-v2.1/training-data/`
- 把现有 936 条标记真值 + 63 系统事件真值导出为检测器可吃的训练样本（框 / 类别 / 时值 / 声部 / 坐标），**按系统分文件**落盘。
- 按 `HELDOUT-LOCK-D053.json` 的 split 分目录：`train/`（53 系统）与 `heldout/`（10 系统，只读、`HELDOUT-ONLY-NO-TRAIN`）。
- 必须提供可重跑脚本（确定性、只读 truth），每段收尾重跑导出新样本；不得手改样本。
- 写 `README.md` 说明样本 schema、字段来源、sha256 溯源、条数与重跑命令、held-out 政策。

### 2.2 QA 线 · 每段交付后
- 只在 dev 交付后跑既有验收：12 字段评分、63 重放、独立审计（评分/身份/契约/快照/构建门禁/真机或模拟器真实 App，按既有 QA 模板）。
- 产出 `QA-REPORT-sliceNNN.md` + 机器报告（放 `artifacts/after-sliceNNN/audit-qa/`）。
- 问题只登记、报出来；不许改产品代码、truth，不许替开发修 bug。
- 独立判定：PASS 必须 open P0/P1/P2 = 0；有开放问题就 FAIL / 待修。
- 每段 QA 门禁沿用 slice185 QA 模板（936 标记级评分 + 63 重放 + 静态/测试/构建/真实 App/保存/reader/冻结）；**事件级 12 字段评分不做每段门禁**，留待 D-112–D-115 全部修完后的全量复评（仍由 QA 线负责）。

### 2.3 文档线
- 把 `docs/PROGRESS-PLAN.md` 顶部堆的历史段落搬进 `docs/PROGRESS-HISTORY.md`（**历史不删**，留链接可查）；顶部只留 **一句话现状 + 最近三段**。
- 把两套评分口径并列写清：**事件级 12 字段**（范围 63 系统 3356 事件，分子各自已裁定字段全对）与 **标记级 checklist**（范围 15 页冻结真值 936 条，分子全字段正确 full），各自分母/测量包分开，不得混读，都不等于 D-053 验收 / G-A / G-B。
- **从 2026-12-27 起 PROGRESS-PLAN 只有文档线能写**；主线每段收尾把新的「一句话现状」发给 docs-line 由它落笔；文档线不得自行编造进度。

## 3. 报告格式（三条线各自单独报，不许合并）

每条线单独一段（lead 转报时也不合并），固定三栏：
1. **做了什么**（一句话，带段号）
2. **产物落在哪**（绝对/相对路径）
3. **有没有越界**（写明改了几个文件、是否只在自己目录；没有就写「未越界」）

外加：做不了的直接写原因；**不许写 `acceptance_claimed=true`**。

## 4. 留出集锁（先做的一秒钟）

见 `docs/recognition-v2.1/HELDOUT-LOCK-D053.md` / `.json`（主项目线 2026-12-27 10:50 建立，`LOCKED`）：
63 系统按 `sha256('D053-HELDOUT-v1|' + app_system_id)` 升序取前 10 为 held-out（p000-s03、p002-s04、p004-s02、p005-s02、p006-s03、p007-s02、p007-s04、p008-s04、p010-s05、p011-s03），
其余 53 为 train。**永不参与训练、永不用于调参**；仅作最终考试读数，不驱动修改。
诚实声明：此前精修已看过全部真值，本锁只约束 2026-12-27 之后；不是干净泛化估计。

**已登记缺陷与 held-out 的关系**：D-111…D-115 是锁前（AI-CAL-002–008）已登记缺陷，修复按既有 D-053 单条规则走，但若其证据涉 held-out 系统，只允许引用锁前已存在的记录，不得拿 held-out 新读数当调参依据；新规则须有 train 系统同类证据支撑。全量验收评分仍覆盖 936 条全部真值，并在报告里单列 held-out 分项（只读数，不驱动修改）。

## 5. 每段收尾固定动作（2026-12-27 用户定）

1. 主线：本段单测/回归/评分/审计 → commit。
2. 仓库线：跑每段收尾脚本（`bin/repo-close.sh` 或等价）→ GitHub 快照 + Gitee 快照各推一次（每段收尾顺手推一次），打印两边提交号/文件数/体积。
3. 文档线：主线把新「一句话现状」发给 docs-line 落笔 PROGRESS-PLAN。
4. 需要独立验收时：qa-line 只在 dev 交付后跑既有验收、出报告。

## 6. 当前状态（主项目线维护，2026-12-27 10:50）
- D-053 唯一 running；slice186 / D-112（p004 下方右手指法 i/m 68 漏 + dynamic 30 误读）dev 进行中。
- 之后依次 D-111 / D-113 / D-114 / D-115，再全量复评。
