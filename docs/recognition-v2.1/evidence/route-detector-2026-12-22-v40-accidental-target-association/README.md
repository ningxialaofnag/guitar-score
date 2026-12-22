# v40 校正后 56 个 inline 变音号：几何上各有一个唯一最近同音位音头，仍非正式 event_id

2026-12-22。计划出处：`ROUTE-v2.3` §45 下一步、V21-203。只读消费 v39 校正审计、v25 逐音头位置真值、v34 原始字形与 raw 匹配账；没有重读 PDF/重跑检测器或模型，没有改草案、冻结契约、KMP、桥接、规则、阈值或产品，没有写 `LineResult`、Score、MusicXML、`AcceptedPage` 或证据包。

## 1. 结果：几何候选 56/56，唯一 56/56

以 v39 更正后的 56 个真 inline 字形（sharp41/natural8/double_sharp7；15 个 `å` aring 已排除）为起点，在 v25 的 151 小节 / 714 可见槽 / 1107 个不同音头位置里，同页同谱表、位于字形右侧且 y 与字形 origin y 相同的候选中取 x 最近者：

- **56/56** 至少有一个同 y 右侧音头；**56/56** 最近同 y 位置唯一（并列 0），y 差最大 **0.0 pt**，x 距 origin **4.73–13.98 pt**，距字体字框右缘 **1.26–8.54 pt**。
- 21 个字形右侧没有重复同 y 音头；另 35 个有更远重复音（右侧同 y 数 2/3/4/5/6 = 21/4/8/1/1），最近目标与下一个同 y 位置相隔 **17.95–242.62 pt**。最近者之所以 uniquely 选取仅按 x 顺序，不把更远重复当同候选。
- **56 个目标是 56 个不同音头位置**（无两字形共享一个目标）；全部 `evidence_role=ordinary_regular_notehead`，不是 17 个 grace 头、也不是 2 个叠印声部位置。全部 56 个字形 origin 与目标落在同一物理小节区间，且 origin 在该小节右边界之前 29.09–129.47 pt。
- 分 kind：sharp 41、natural 8、double_sharp 7 全部有唯一几何候选。50/56 同时有 v34 的同 kind raw 候选（sharp41、natural8、dsharp1，raw conf 0.514–0.999）；**6 个 double_sharp 无 raw 同类行**（D-080 已记），但 7 个 double_sharp 都各有几何目标候选。没有新增产品缺陷。

## 2. 这仍不等于 `event_ids` 已可填

每个候选键是审计坐标 `measure_id:x=…:y=…`，只用来表示“最近同 y 的 PDF 真值音头位置”，**不是**接受后的 `LineResult` 事件 ID，也不等于已批准事件清单里的对象。v39 校正没有新增已接受事件；因此本审计报告：

- 正式 event_id 可用 **0**；可合法写为 `event_ids` 的几何候选 **0**。
- 50 个字形有同 kind raw 候选分，6 个没有；同 kind 候选是否可用于新字段、是否要独立标定仍是 O-01，不能把 raw 分当校准概率或拿真值填 1.0。
- 最近同 y 右向只证几何候选，不证变音作用域、最终音高、alter、声部或小节内有效性；完整对象框（尤其无 raw 的 6 个）及 span/bbox 口径仍属 Q-01/O-02，不在本轮擅自补。
- 因此 **0/8 类完整诚实观察对象仍不变**；本审计只把 `accidental` 从“无目标候选”推进为“56 个几何目标候选、0 个正式事件引用”，不解锁正式写出。

## 3. 边界与复现

六页是已见 Sor 切片，不是新盲测/随机样本，不报准确率或 K1–K6。未新增 D，D-046–D-086 保持未修（D-086 仅证据元数据错误），Q-01/Q-02 及 O-01–O-04 仍待用户决定，Q-03–Q-05 不变。下一步仍在 V21-203 未批前只读边界内：逐类清点 Q-01 草案 O-01/O-02 对象级字段的现有主证据（同 kind 分数、完整对象框、事件引用）是否有来源，并明确哪些只能待批准后由正式检测/解析器生产。

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v40-accidental-target-association/audit_accidental_targets_v40.py
```

仓库、`/tmp/v40-alt-a.json`、`/tmp/v40-alt-b.json` 三次输出 `cmp` 逐字节相同。脚本 SHA-256 `383d7b0436ac3fcabefd87bcb5435a1b4b6095d0e2298541f00b856e5199e20d`；报告 SHA-256 `f91e355aab5d2d0b9ec53e3448842a868277c177b18d62167991abcc97e9c2ef`。

## 4. G0 实跑

提交 `64d90fc4` 后执行 `JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ROLE=A0 VISUAL_SKIP=1 bash _ci/g0.sh`：KMP jvm/iosArm64 编译、A0 写权、依赖方向/platform、core 无平台依赖、契约快照未变、提交格式、改动规模 **6 文件 / 278 行**、无写权目录均通过；视觉按 `VISUAL_SKIP=1` 跳过。**总门禁只卡既定 `T-XXXX` 卡号检查**（沿用 V21 文档/证据提交惯例，未伪造卡号）；D-085 的 DATA_GLOB 排除问题未修，本轮未触发。G0 不改变上述事实，也未修任何既有缺陷。
