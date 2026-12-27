# 新会话接手说明（2026-12-25）

> **最新状态（2026-12-27 20:50 +0800，D-053 全量复评 R234（truth 3377 + marking 936）完成：事件级 3377/3377、标记级 936/936（100.0000%）、held-out 493/493 + 125/125；与 R233 零输出差异；新 P0/P1/P2=0）**
>
> - **全量复评读数（R234）**：HEAD `fcde8d1ac`；source `919c31e7…8f1b`、release `d7e6cb64…7ba7`（50,986,976 B）；预测 = slice194 QA 独立重放 `after-slice194/audit-qa/replay63`；**事件级 3377/3377 full**（visible-full 3204、p000 173；note 3302、rest 75）；**标记级 936/936 full（100.0000%）**、18 类逐类 full=truth（other_mark 32/32、tuplet 188/188 等）；held-out 493/493 + 125/125；train 2884/2884 + 811/811；**与 R233 零差异**（63/63 line_result_json 逐字节同；observations 45、glissando 33、accidental 12、uncertainties 307、warnings 1164 不变）→ D-120 output-neutral。
> - **已闭环**：D-120 真修并 QA PASS（slice194）→ 规则去除真生效（3,712→247,346px，33 条 glissando bbox 被删 ink 0）、输出与 R233 全同。D-119（slice193）、D-118/AI-CAL-013（slice192）已闭环。
> - **仍挂**：**D-121**（既有未修：reader FULL page-8 文档 left_finger `s0-g323` 框右缘 1037.894 > page_width 1032.0，越界 5.894pt，ink 未越界；slice190–193 基线同值）；保存/显示既有缺口（barline 显式双纵线/终止线样式、slur placement、tie orientation/placement、非零 tick `<words>`）；HELDOUT-LOCK summary sha 锁时值（是否 v2 待用户决定）；D-116 速度独立；12 字段不含 tie/slur 语义。
> - **下一轮**：按台账处理 **D-121** 与保存/显示既有缺口（barline/slur/tie 等）。D-053 仍唯一 running、未验收。
> - 详细：`README §219`、`artifacts/after-slice194/audit-qa/full-reeval/FULL-REEVAL-REPORT.md`。
>
> **历史状态（2026-12-27 20:35 +0800，slice194 / D-120 独立 QA PASS（open P0/P1/P2=0；6 INFO，含新登记 D-121）—— 规则去除真生效、R234 与 R233 逐字节同；R233 全量：事件 3377/3377、标记 936/936 100%、held-out 493/493 + 125/125）**

>
> - **D-053 仍唯一 running、未验收。** slice194 / D-120：`detect_glissando_observations` 新增 `_flat_horizontal_rule` / `_long_rule_mask`（字形先遮、真 bool 掩码 `mask[rule_pixels]=0`、竖线 rect(1,2.2sp) open 全保留、扁平细横线才删）；旧 uint8 no-op 3,712px → 新 247,346px（竖 193,417 63/63 + 扁平细横 53,929 51/63）、33 条 glissando bbox 被删 ink 0；**63/63 line_result_json 与 R233 逐字节相同**（R234）。
> - **QA 独立读数**：source `919c31e7…8f1b`、release `d7e6cb64…7ba7`（50,986,976 B）；Python 306/306、lock 2/2、JVM 1995/1995、validate_schemas 5 OK；事件级 3377/3377 full、标记 936/936 full（other_mark 32/32、tuplet 188/188 等）、held-out 493/493 + 125/125、train 2884/2884 + 811/811；glissando 33（complete 31 + open 2）、accidental 12、uncertainties 307；真 App `D053-QA194` 15/15 READY/SAVED、63/63 HTTP200、live=重放=slice193 QA live 逐字节、保存 XML 16/16 = slice193 QA、重开第 1/28 页；清理 success；冻结 144/144。
> - **新登记 D-121**（既有，未修；QA194-INFO-06）：reader FULL 模式 page-8 文档 `rqp-…-8.musicxml` 的 left_finger `s0-g323` 框右缘 1037.894 > page_width 1032.0 → `focus_out_of_page=1`；`ink_out_of_page=0`；slice190–193 QA 基线同值，非本轮引入；整本 `mx-book` 为 0。
> - **仍挂**：D-121；保存/显示既有缺口（barline/slur/tie 等）；HELDOUT-LOCK summary sha 锁时值（是否出 v2 待用户决定，不阻塞）；D-116 速度独立；12 字段不含 tie/slur 语义。
> - **下一轮**：R234 全量复评（truth 3377 + marking 936，qa-full 只读）→ 之后按台账处理 D-121 与保存/显示既有缺口。D-053 仍唯一 running、未验收。
> - 详细：`README §218`、`artifacts/after-slice194/audit-qa/QA-REPORT-slice194.md`。
>
> **历史状态（2026-12-27 19:35 +0800，D-053 全量复评 R233（truth 3377 + marking 936）完成：事件级 3377/3377、标记级 936/936（100.0000%）、held-out 493/493 + 125/125；新 P0/P1/P2=0）**

>
> - **全量复评读数（R233）**：HEAD `118a3b9ec`；source `ba164cdc…8afd`、release `101bbdda…2e6f`（50,986,976 B）；预测 = slice193 QA 独立重放 `after-slice193/audit-qa/replay63`；**事件级 3377/3377 full**（visible-full 3204、p000 173；note 3302、rest 75；missing/extra/mismatch 0）；**标记级 936/936 full（100.0000%）**、identity 936、missing/incomplete/wrong/extra 0、other_mark 32/32（28→32）；held-out 493/493 + 125/125；train 2884/2884 + 811/811；相对 R232 仅 4 系统各 +1 完整 descending glissando（events +0，其余 59 系统 line_result_json 逐字节同）；observations 41→45、glissando 29→33、uncertainties 307/warnings 1164 不变。
> - **已闭环**：D-119 4 条 other_mark 保守 FN 全补回（slice193 QA PASS）→ 标记级 936/936（100%）。D-118 / AI-CAL-013 21 个 voice2 half rest 已在 R232 闭环。
> - **仍挂**：**D-120**（uint8 mask no-op，已登记未修；需单独立项重评全 other_mark，不可直接改 bool）；保存/显示既有缺口（barline/slur/tie 等）；HELDOUT-LOCK summary sha 锁时值（是否出 v2 待用户决定，不阻塞）；D-116 速度独立；12 字段不含 tie/slur 语义。
> - **下一轮**：按台账处理 **D-120** 与保存/显示既有缺口。D-053 仍唯一 running、未验收。
> - 详细：`README §216`、`artifacts/after-slice193/audit-qa/full-reeval/FULL-REEVAL-REPORT.md`。
>
> **历史状态（2026-12-27 19:30 +0800，slice193 / D-119 独立 QA PASS（open P0/P1/P2=0；6 INFO）→ 标记 936/936 full（other_mark 32/32）、事件级 3377/3377；新登记 D-120）**
>
> - **D-053 仍唯一 running、未验收。** slice193 / D-119：`detect_glissando_observations` 新增 `_centre_chord_support`（旧几何门失败时中心弦墨点采样回退）补回 4 条 other_mark 保守 FN（p005-T55、p006-T04、p015-T09、p015-T29，全 train）。
> - **QA 独立读数**：source `ba164cdc…8afd`、release `101bbdda…2e6f`（50,986,976 B）；Python 304/304、lock 2/2、JVM 1995/1995、validate_schemas 5 OK；独立 63 重放 63/63、只 4 系统 +1 glissando complete、59 份逐字节同、events 不变 3377；事件级 3377/3377 full；**标记级 936/936 full（100%）**、identity 936、missing/incomplete/wrong/extra 0、other_mark 32/32；held-out 493/493 + 125/125；train 2884/2884 + 811/811；真 App `D053-QA193` 15/15 READY/SAVED、63/63 HTTP200、live=重放、重开第 1/28 页；真实保存 4 新 glissando（+8 标签），页级+整本 28→32 标记；清理 success；冻结 144/144。
> - **新登记 D-120**（未修）：`detect_glissando_observations` 的竖/横线去除 `mask[ext]=0` 是 uint8 花式索引 no-op（只清第 0/1 行）；改 bool 后 63 重跑 11 系统变、丢 13 条既有 glissando → 只登记不修；当前 R233 未触碰。
> - **INFO 6 项 lead 裁定非产品缺陷**：QA193-INFO-01…06 见 README §215。
> - **仍挂**：D-120（已登记未修）；保存/显示既有缺口（barline/slur/tie 等）；HELDOUT-LOCK summary sha 锁时值（是否 v2 待用户决定）；D-116 速度独立；12 字段不含 tie/slur 语义。
> - **下一轮**：R233 全量复评（truth 3377 + marking 936，qa-full 只读）→ 之后按台账处理 D-120（需单独立项重评全 other_mark）与保存/显示既有缺口。详见 `README §215`、`artifacts/after-slice193/audit-qa/QA-REPORT-slice193.md`。
>
> **历史状态（2026-12-27 18:20 +0800，D-053 全量复评 R232（truth 3377 分母）完成：事件级 3377/3377 全 12 字段、标记级 932/936、held-out 493/493 + 125/125；新 P0/P1/P2=0）**
>
> - **全量复评读数（R232 / truth 3377）**：HEAD `9255bbe01`；source `ebb9b1c6…91d5`、release `cb048dde…7b51`（50,986,976 B）；预测 = slice192 QA 独立重放 `after-slice192/audit-qa/replay63`；**事件级 3377/3377 full**（visible-full 3204、p000 173；note 3302、rest 75；missing/extra/mismatch 0）；**标记级 932/936（99.5726%）**、missing 4（全 other_mark：p005-T55、p006-T04、p015-T09、p015-T29）、incomplete 0、wrong 0、extra 0；**held-out 493/493 + 125/125**；train 2884/2884 + 807/811；相对 R230 仅 +18 voice2 half rest（8 train 系统），其余 55 系统与 12 字段无变化。
> - **已闭环**：D-118 / AI-CAL-013 的 21 个 voice2 half rest 全认（slice192 QA PASS），全量复评按 3377 分母通过；excluded_square_glyphs 21 条全部计入、unresolved 0。
> - **仍挂**：HELDOUT-LOCK summary sha 锁时值（是否出 v2 待用户决定，不阻塞）；other_mark 4 missing（全 train）；保存/显示缺口；12 字段不含 tie/slur 语义；D-116 速度独立。
> - **下一轮**：**D-119**（other_mark 4 missing：p005-T55、p006-T04、p015-T09、p015-T29，全 train；已登记，待 slice193 dev 只读 probe→修）→ 独立 QA → 全量复评；再接保存/显示既有缺口。D-053 仍唯一 running、未验收。
> - 详细：`README §213`、`artifacts/after-slice192/audit-qa/full-reeval/FULL-REEVAL-REPORT.md`。
>
> **历史状态（2026-12-27 18:05 +0800，slice192 / D-118 独立 QA PASS（open P0/P1/P2=0；4 INFO lead 裁定非缺陷）→ 下一轮按 truth 3377 全量复评）**
>
> - **D-053 仍唯一 running、未验收。** slice192 / D-118 / AI-CAL-013 完成并独立 **QA PASS**：`_recover_voice2_ledger_half_rests` 几何放宽 + 结构前提（块 x 与 ≥2 个 onset=0 note bbox 相交）+ 同谱位 D4 符头拒 + 只接受 G2 高音谱号；63 系统 21 个 voice2 half rest 全认（p001-s01 3 个 slice191 已有 + 新增 18）。
> - **QA 独立读数**：source `ebb9b1c6…91d5`、release `cb048dde…7b51`（50,986,976 B）；Python 302/302、lock 2/2、JVM 1995/1995、installDist / validate_schemas 5 OK；独立 63 重放 63/63 schema、只 8 系统变、55 份 line_result_json 逐字节同、+18 voice2 half rest、总 3359→**3377**；事件级 **3377/3377 full**（visible-full 3204/3204）、标记 **932/936**、tuplet 188/188、incomplete 0、missing 4（other_mark 全 train）；held-out 493/493 + 125/125 不变；真 App `D053-QA192` 15/15 READY/SAVED、63/63 HTTP200、live=QA 重放、重开第 1/28 页；清理 success；冻结 142/142 未变。
> - **信息项（lead 裁定，非产品缺陷/不计 P）**：QA192-INFO-01 18 条 Voice2LedgerHalfRestTests 无 G2 负向单测（动态探针已证 fail-closed；测试覆盖观察）；INFO-02 clean rebuild 二进制因 build path 不同（d256… 50,986,624 B vs dev 候选 cb048dde…；资源全同，真 App 验的是冻结 dev 候选）；INFO-03 reader 把 18 新 rest 画 whole（既有约定，MusicXML 仍 half）；INFO-04 AI-CAL-013 裁定文档「3186→3207」算术笔误（实际 3204，已更正）。
> - **仍挂**：held-out lock summary sha 锁时值（是否出 v2 待用户决定，不阻塞）；other_mark 4 missing（全 train）；保存/显示缺口；12 字段不含 tie/slur 语义；D-116 速度独立。
> - **下一轮**：按 truth **3377** 分母做 D-053 全量复评（qa-full 只读；事件级 12 字段 + marking 936 + held-out 分项）→ 再接 other_mark 4 missing。详见 `README §212`、`artifacts/after-slice192/audit-qa/QA-REPORT-slice192.md`。
>
> **历史状态（2026-12-27 17:30 +0800，AI-CAL-012：p013-s03/s04/s05 的 8 个方块=第二声部二分休止符 → 事件 truth 3367；登记 D-118 → 下一轮 slice192 dev）**
>
> - **注意**：上一小节的全量复评 3359/3359 是 **AI-CAL-012 之前**的读数。AI-CAL-012 把 p013-s03(+3)/s04(+4)/s05(+1) 的 8 个 10 行方块（其中 p013-s03 m3 即 p014-T63 已裁定的第二声部二分休止符）补进事件 truth → **3367 events（rests 65）**；同一 R230 预测重评分 **3359/3367 full、missing 8**（预测原本仍全对，只缺 8 个 rest）。标记级不受影响（932/936）。
> - **新登记 D-118**：p013-s03/s04/s05 的 8 个第二声部二分休止符现在不输出；slice191 的 `_recover_voice2_ledger_half_rests` 只覆盖 p001-s01，需在 slice192 扩展。仍未裁定：p014-s01（2 块 16×8）、p014-s04（2 块 16×8/14×6）另核（AI-CAL-013 候选）。
> - **下一轮**：slice192 dev 修 D-118 → 独立 QA → 全量复评（分母 3367）。详见 `README §208`、`artifacts/after-slice191/AI-CAL-012-ADJUDICATION.md`。
>
> **历史状态（2026-12-27 17:15 +0800，D-053 全量复评（R230，qa-full 只读）完成：事件级 3359/3359 全 12 字段、标记级 932/936、held-out 493/493 + 125/125；新 P0/P1/P2=0；AI-CAL-012 前读数）**
>
> - **全量复评读数（R230 / 最新 truth）**：source `9a26aa32…bbcdc`、release `4b970a3b…b198`、HEAD `954072d16`；**事件级 3359/3359 全 12 字段**（note 3302/3302、rest 57/57；missing/extra/mismatch 0）；**标记级 932/936（99.5726%）**，missing 4 全 other_mark（p005-T55、p006-T04、p015-T09、p015-T29）、incomplete/wrong/extra 0；**held-out 493/493 事件 + 125/125 标记；train 2866/2866 事件 + 807/811 标记**。旧 R203 3356→3359 仅 p001-s01（AI-CAL-011 加 3 个 voice2 half rest；D-117 删 n064）。**不是 D-053 验收 / 不是 G-A/G-B / 不是真 iPad。**
> - **仍挂**：`HELDOUT-LOCK` summary sha 锁时值（现状 59ab1f1c…b459；是否出 v2 待用户决定，不阻塞）；`p001-s01` 之外 excluded_square_glyphs 12 条未裁定（p013-s03×3、p013-s04×4、p013-s05×1、p014-s01×2、p014-s04×2）；other_mark 4 missing（全 train）；保存/显示缺口；12 字段不含 tie/slur 语义；D-116 速度独立。
> - **下一轮**：按 AI-CAL-010 同法复核 p013-s03/s04/s05（及 p014-s01/s04）同形方块 → 若确属第二声部二分休止符则改 truth 并扩展识别；再接 other_mark 4 missing。D-053 仍唯一 running、未验收。
> - 详细：`README §207`、`artifacts/after-slice191/audit-qa/full-reeval/FULL-REEVAL-REPORT.md`。
>
> **历史状态（2026-12-27 16:40 +0800，slice191 / D-117 独立 QA PASS（open P0/P1/P2=0；4 信息项 lead 裁定非缺陷）→ 下一轮全量复评）**
>
> - **D-053 仍唯一 running、未验收。** 完成：slice187 D-111、slice186 D-112、slice188 D-113 已修 QA PASS；slice189 D-114 经 AI-CAL-009 改判 truth 漏计 shared A3（非产品缺陷，QA PASS）；slice190 D-115 grace_slash（QA PASS）；**slice191 / AI-CAL-010/011 + D-117**：改判 p002-T02 首列中间方块＝第二声部二分休止符（推翻 AI-CAL-004，marking truth 7→6），回退 D-113 误回填 `n064` 并识别 3 个 voice2 half rest（`truth-p001-s01` rev3 68 events），独立 QA PASS。
> - **当前数字**：marking truth 936 / **full 932/936（99.5726%）** / identity 932 / matched 932 / missing 4（other_mark）/ incomplete 0 / wrong 0 / extra 0 / predicted 932；tuplet 188/188 full；事件级 12 字段：p001-s01 68/68 full、全 59 truth 3186/3186（全量复评待做）；全系统事件 3359。
> - **slice191 身份**：commit `2b74a5377`；source `9a26aa3219833c967914312fa41a149621dd88de77f6a05c90d6c65f7d6bbcdc`（lock 2/2）；weights `0d62838e…22cd`、params `20a813f4…9b55`、snapshot `f3019b92…f9da`；release `4b970a3b6c2562bdbf70ce573bad4779159bc5a1c28459b8a78ee34f491cb198`（50,986,976 B；QA 未重建候选）。真 App `D053-QA191` 15/15 READY/SAVED、63/63 HTTP200、live=独立重放、重开第 1/28 页；冻结 142/142。
> - **信息项（lead 裁定，非缺陷）**：QA191-INFO-01 单页 p001 reader 边界 3+3→4+2（整本不变）、INFO-02 FULL 指法全局重解、INFO-03 整小节 rest 画 whole 字形（事件/XML 仍 half）、INFO-04 JVM 并发负载 flake（串行 1995/1995 绿）。
> - **下一轮**：**全量复评**（QA：事件级 12 字段 3359 events + marking 936 + held-out 10 系统分项，只读数不调参）；既有 other_mark 4 missing、p013/p014 同形方块待核、保存/显示缺口、held-out lock summary sha 锁时值（是否 v2 待用户决定）原样保留。
> - **轮次说明**：slice190 及更早见 `README §203` 与本节下方；本轮以 `README §206` 为准。证据见 `artifacts/after-slice191/`。
>
> **历史状态（2026-12-27 15:15 +0800，slice190 / D-115 独立 QA PASS（open P0/P1/P2=0；信息项 QA190-INFO-01 候选切换）→ 下一轮全量复评前 AI 校准）**
>
> - **D-053 仍唯一 running、未验收。** D-111（slice187）、D-112（slice186）、D-113（slice188）已修并独立 QA PASS；D-114 经 AI-CAL-009 改判 truth 漏计 shared A3（非产品缺陷，slice189 QA PASS）；D-115（slice190）已修复并独立 QA PASS。**marking truth 936、full 932/936（99.5726%）、identity 932、matched 932、missing 4（other_mark 4）、incomplete 0、wrong 0、extra 0、predicted 932。**
> - **slice190 / D-115**：commit `984d15593`；source `3491ad7dfeda8214e2a36268d962147531b454ec168082390a6f426033696748`（lock 2/2）；weights `0d62838e…22cd`、params `20a813f4…9b55`、snapshot `f3019b92…f9da`、truth 936 未变。release：dev 首读 `b3b609c6…7c36` → QA clean rebuild 最终被验 `f8eb8d06eeedbd7d119d63e926122fa63ac71bac4d251df657b7d86a2bf050cd`（50,986,976 B，同 source/大小，稳定复现；b3b6 字节被 QA 重建覆盖 = 信息项 QA190-INFO-01，非产品缺陷）。Python 297/297、JVM 1995/1995；独立 63 重放只 3 个目标事件的 `grace_slash` false→true（其余 60 份逐字节同）、ornament 35/35 full、总表 932/936；真 App `D053-QA190` 15/15 READY/SAVED、63/63 HTTP200、live=独立重放、开/重开第 1/28 页；保存 XML `<grace slash>` yes 29→32；reader 5/5；清理 success；冻结 83/83。
> - **slice191 / AI-CAL-010（2026-12-27 15:30）**：原图复核改判 AI-CAL-004→AI-CAL-010，p002-T02 首列中间方块＝第二声部二分休止符（非符头），marking truth 改回 6；重评分 full 931/936、incomplete 1（p002-T02 assigned 7 vs expected 6）；新登记 D-117（回退 D-113 误回填 n064 + 识别 3 个 rest_half + AI-CAL-011 事件 truth 65→68）。证据见 `README §204`、`artifacts/after-slice191/`。
> - **轮次说明**：slice187–189（D-111 / D-113 / D-114 QA PASS）缺本文件顶部快照，以 `README §195–§201` 为准；本轮起以 `README §203` 为准。
> - **待办 / 待决**：全量复评前的 AI 校准事项——`p001-s01` visible-full 事件 truth 65 vs 预测 66（D-113 回填 n064 C4）；之后 QA 全量复评（事件级 12 字段 + marking + held-out 分项）。**待用户决定**：held-out lock 的 summary sha（AI-CAL-009 前）是否出 v2 记录校准后 truth 哈希（不阻塞）。既有 other_mark 4 missing、保存/显示缺口原样保留。
> - **工作树**：HEAD `984d15593`（slice190 dev）＋本轮 QA 证据；README §203 / D-115 验收已由 lead 记账提交；证据见 `artifacts/after-slice190/`（含 `audit-qa/`）。**不要 revert/clean。**
>
> **历史状态（2026-12-27 11:09 +0800，slice186 D-112 below-staff 右手指法 i/m 完成；待独立 QA）**
>
> - **D-053 仍唯一 running、未验收。** slice185 `technique_text`（rank16）已独立 QA PASS；rank17/18 GUARD 复核维持全对（README §192）。本轮按 AI-CAL-003 / D-112 完成 slice186。
> - **slice186 D-112（RFC-2026-024）**：source p004 / app p003 系统 2–4 的 68 条 below-staff 斜体右手指法 **i 34 + m 34** 漏检 + 同处 30 条 dynamic f/fff 误读。只改 `tools/local-pitch-detector/semantic_producer.py` 的像素判别：与 dynamic 共享 180 墨迹 below-staff 首过 → 行内并字按宽分 `i`/`m`（高 1.15..1.95 sp；i 0.60..1.35 sp，m 1.50..2.45 sp）→ **同一行 ≥2 对相邻 i→m（gap ≤0.35 sp）才确认指法行** → 该行上 dynamic 候选不计；`finger_right` 从同一个 combined（crop+context）图读确认行 glyph，沿用既有 voice-1 最近音符头 ≤0.69 sp / 次近差 ≥0.30 sp 绑定。**无契约/Score/schema/snapshot 变更**（仍 `f3019b92…f9da`），无 truth/权重/阈值/params/路线变更；未开始 #06。
> - **身份/构建**：source **`0dc95fd67ac4c3f1fadc75cc97ee32dde628c50d21f12bbd514a8c67d0ad50fc`**（`lock.json` 与 `LocalRecognitionHost.kt` 同步，lock 2/2）；weights `0d62838e…22cd`、params `20a813f4…9b55` 未变；release **`01833d5442ed7aaddb90cb109135d5cbd2e9cef5088eb61ffc19f0708bd5f432`（50,986,976 B）**；validate_schemas 5 OK。
> - **测试/重放/评分**：Python **270/270**（265 + 5 `BelowStaffFingerRowTests`）、lock 2/2；JVM 六套 `--rerun-tasks` **1995/1995**（416/126/333/137/954/29，0 fail/error/skip）；installDist/release exit0。固定 63 重放 63/63 schema；与 R225 比**只**改 `finger_right`（null→i/m 68 = 34 i + 34 m）与 `dynamic`（f/fff→null 30），全在 p003-s02（31：15i/16m，dyn 0）、p003-s03（28：14i/14m，dyn 23）、p003-s04（9：5i/4m，dyn 7）；两字段归零后 **63/63 与 slice185 重放逐字段相等**（60 份整份字节同）。评分 **fingering_right 89/89 full**、**dynamic 131/131 full（extra 0）**；总表 **full 856→924/936（98.7179%）**、**identity 859→927/936（99.0385%）**、matched 863→931、missing 73→**5**（accent 1 + other_mark 4）、incomplete 4、wrong 3、extra 31→**1**（hairpin，D-111）、predicted 894→932；其余 16 类与 R225 逐项相同。
> - **边界**：`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；独立 QA 尚未开始，未做真 App/真保存/reader 实测；判据依赖 “≥2 对紧邻 i→m” 的印刷事实（单个 i/m 或混排孤立字形不恢复；63 系统真值无此形态）。既有 D-111 / D-113 / D-114 / D-115 与 other_mark 4 条原样保留。
> - **下一轮**：独立 QA 在 release `01833d54…f432`（source `0dc95fd6…50fc`）上验证身份、63 重放与评分、finger_right 89/89 / dynamic 131/131 与全表、真实 App 15 页识别→保存→重开及既有载体/显示不回归；之后按台账继续 D-111 / D-113 / D-114 / D-115，再全量复评。
> - **工作树**：HEAD `364dc6be9`（lead 记账 commit），dirty、未 commit；**不要 revert/clean**。本轮证据见 `README §193`、`after-slice186/DEV-REPORT.md`、`after-slice186/current-round-state.json`。
>
> **上一轮状态（2026-12-27 10:25 +0800，slice185 独立 QA PASS；rank17/18 GUARD 复核完成；下一轮 D-112 slice186 开工）**
>
> - **D-053 仍唯一 running、未验收。** checklist 18 个 rank 全部走完：rank1–16 已修并独立 QA PASS；rank17 `clef` / rank18 `time_signature` 为 GUARD，本轮只读复核 `clef` 63/63、`time_signature` 3/3 在 R225 与全证据树 40 份评分中一直全对（0 回归），不改代码（`README §192.2`、`after-slice186-guard/`）。
> - **slice185 `technique_text`（rank16，RFC-2026-023）独立 QA PASS，open P0/P1/P2=0**：被验 release **`51d26c37b81782d7f33e5c1b6bed8e75206a0d0b34fbd4f37bb066ff2e855723`**（50,986,976 B）、source **`581f823b…f4d`**、snapshot **`f3019b92…f9da`**、weights `0d62838e…22cd`、params `20a813f4…9b55`、truth 936。QA 首读 release `e0725724…`，dev 09:40:52 自检修 `GlyphFactory.kt` staffExtent 自包含一处（layout-only）后重跑 JVM 1995/1995、重建为 `51d26c37…5723`；QA 以最终 release 全量独立验证并如实记录切换。
> - **QA185 结果**：static 27/27、Python 265/265、lock 2/2、JVM 六套 `--rerun-tasks` **1995/1995**；独立 63 重放 8/8（63/63 schema、与 dev replay 逐字节同、去 technique_texts 后 63/63=slice184 QA）；独立评分 10/10（technique_text 2/2 full；总表 **full 856/936（91.4530%）**、identity 859、matched 863、missing 73、incomplete 4、wrong 3、extra 31、predicted 894）；全新空模拟器 `D053-QA185` 真实 App 24/24（15/15 READY/SAVED、63/63 HTTP200、63/63 live=独立重放、打开/重开第 1/28 页）；保存 16 XML 8/8（2 对 `<words>P.M.</words>`+`<dashes>` start/stop、measure 124→128 / 129→131、tick 0→2160 / 0→1440；去载体后 canonical=slice184 QA；expression_texts 仍 21）；reader 5/5（28 页/97 系统不变、technique 3 段、ink 0、越界 0）；cleanup success；收尾冻结 77/77。
> - **QA185-INFO-01（信息项，lead 裁定，不改代码）**：新增 technique_text 盒与所跨小节 barline 盒相交（整本 PERFORMANCE 2→7、FULL 7→12，各 +5；page11 standalone 各 0→5；w=1.235 h=13.832）。与 slice184 已接受为信息项的 `left_finger×barline` 同类；technique_text 按设计是跨小节印刷虚线的一个盒，ink=0。**非缺陷、不阻断**。
> - **剩余缺口（AI-CAL，truth 不改）**：full 856/936 之上 missing 73 = accent 1（D-111）+ fingering_right 68（D-112）+ other_mark 4（rank8 已知保守漏报）+ 0；incomplete 4 = D-113×1 + D-114×3（tuplet）；wrong 3 = D-115（ornament slash 3）；extra 31 = dynamic 30（D-112）+ hairpin 1（D-111）。
> - **下一轮**：**D-112**（source p004 / app p003 系统2–4 的 68 条 below-staff 斜体右手指法 i/m 漏检 + 30 条 dynamic 误读，slice186 dev 进行中）。只读探针：i/m 行跨界 crop 底边+context 前 21 行；i↔dynamic `f`、m↔`fff` 像素同形，判别靠排版邻接（同一行 ≥2 对 i→m 紧邻 gap≤0.35sp → 确认右手指法行 → 该行 dynamic 候选不计），逐条复核 68=34i+34m 全对；该判据待 lead 确认后写 RFC-2026-024。之后 D-111 / D-113 / D-114 / D-115，再全量复评。
> - **工作树**：HEAD 仍 `0378c3bdc`，dirty、未 commit；**不要 revert/clean**。本轮证据见 `README §192`、`after-slice185/audit-qa/`、`after-slice186-guard/`。
>

> **最新状态（2026-12-27 09:45 +0800，slice184 QA PASS；AI-CAL truth 936 / full 854；已完成 rank16 technique_text，待独立 QA）**
>
> - **D-053 仍唯一 running、未验收。** slice184 rank15 `fingering_left` 已独立 QA PASS（release `8519f510…162b`、source `2c8b3d7e…b1df`、开放 P0/P1/P2=0）。AI-CAL-001 已补 p015 4 条 tenuto：truth **936**，AI-CAL 后基线 **full 854/936（91.2393%）**、identity 857、missing 75（technique_text 2）、incomplete 4、wrong 3、extra 31、predicted 892。
> - **本轮完成 rank16 `technique_text`（2 条印刷 `P.M.` + 水平虚线 + 右端端杆，RFC-2026-023）**：识别只用 S1 crop + 既有下方 context（实测落在 staff↔TAB 间隙，**不新增请求字段**）；新 `technique_text_producer.py`（短虚线链 ≥8 段 + 右端短竖端杆 + 文字簇；固定 RapidOCR 读出的去空白文本必须恰为 `P.M.`、均值≥0.80；fail-open）→ LineResult 1.1 可选顶层 `technique_texts`（id,text,from/to_measure_index,from_x,to_x,bbox,confidence）→ `Score.technique_texts`（**契约 1.8.0**；TechniqueText：id/text/from,to measure+tick）→ adapter `<words>P.M.</words><dashes type="start" number=N/>` + `<dashes type="stop" number=N/>` → parser 按 number 配对（含 dashes 的 words 不再当 expression_text；unmatched 留 unparsed）→ exporter 写回 → `OmrBookMerger` 偏移/缩放 → layout `technique_text` glyph（文字+虚线+端杆同一盒，跨 layout system 裁剪；`SystemVerticalExtents` 按几何覆盖把 gap 撑足）→ painter。
> - **身份/构建**：source **`581f823b812ccce5191f28255d5c8e54c0f11d0a0201622bfe0d32270ef79f4d`**（lock.json 与 `LocalRecognitionHost.kt` 同步，lock 2/2）；contract snapshot **`f3019b9298060006c789bf7cf7520c7d02055902f3d1569ca2e0107671dbf9da`**；release **`51d26c37b81782d7f33e5c1b6bed8e75206a0d0b34fbd4f37bb066ff2e855723`（50,986,976 B）**；weights `0d62838e…22cd`、params `20a813f4…9b55` 未变。**未改 truth/权重/阈值/params/路线，未开始 #06，未跑真实 App/模拟器。**
> - **测试/重放/评分**：Python **265/265**、lock 2/2；JVM 六套 `--rerun-tasks` **1995/1995**（recognition 416 / musicxml 126 / layout 333 / ui 137 / ios_app 954 / cli 29，0 fail/error/skip）；installDist/release exit0；validate_schemas 5 OK。固定 63 重放 **63/63 schema**；**去掉 technique_texts 后 63/63 逐字节=slice184 重放**（61 份整份字节同、2 份只新增：p010-s02/p010-s03）；两条 truth 的 text 精确、绝对小节 124→128 / 129→131 全对、两端 x 各差 1 px（容差 16 px）；**technique_text 2/2 full、0 extra/wrong**；总表 full **856/936（91.4530%）**、identity **859/936（91.7735%）**、matched 863、missing **73**、incomplete 4、wrong 3、extra 31、predicted 894；其余 18 类与 R224 逐项相同。dev 侧 JVM reader 几何模拟（非独立 QA/非真 App）：28 页/97 系统不变、technique glyph 3 段、PERFORMANCE/FULL 既有关注重叠 7/12 不变、ink 重叠 0、0 越界。
> - **边界**：`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；**下一轮：独立 QA** 在 release `51d26c37…5723` 上（全新空模拟器真实 App 15/15 READY/SAVED、63/63 HTTP200、live=独立重放、真实保存 XML `<dashes>` start/stop 各 2 且配对、去掉后 canonical XML=slice184 r2、reader technique glyph/分页/无新增重叠回归）→ PASS 后 rank17。
> - **工作树**：HEAD 仍 `0378c3bdc`，dirty，**不要 revert/clean**，未 commit。本轮证据见 `README §191`、`after-slice185/DEV-REPORT.md`、`after-slice185/current-round-state.json`。

> **最新状态（2026-12-27 00:55 +0800，rank11 tempo 独立 QA PASS；覆盖 23:50 slice180 dev 快照）**
>
> - **D-053 仍唯一 running、未验收。** 已按 checklist 完成 **rank11 `tempo`（15 条印刷速度/节拍器记号）**：复用 RFC-2026-017 的 S1 上方 16×spacing 独立 OCR 带（不改 crop/finger/dynamics 带、不新增请求字段）→ 新增 `tempo_producer.py`（RapidOCR 3.10.1 固定模型、fail-open；读 `♩ = N` / `Moderate ♩ = 60`，OCR 拆分限定语时合并）→ LineResult 1.1 可选 `measures[].tempo`（`{id,bpm,beat_unit,qualifier,bbox,confidence}`，RFC-2026-018）→ 严格解析/规范 JSON/缓存指纹 → `NewRecognitionAdapter` 写 metronome(+words)+sound → 既有 `MusicXmlParser` 回读 `Score.tempo_map` → `OmrBookMerger` 既有偏移合并 → layout `tempo` glyph / `SystemPainter` 左对齐文本；无新增 Score 字段。**未改 truth/权重/阈值/params/路线，未开始 #06。**
> - **QA 首轮 FAIL（2 P1）→ 修复/裁定 → 第二轮 PASS（无开放 P0/P1）**：P1-02 真实保存只有 1 个 `<metronome>`（14 条只有 `<sound tempo>`）→ 修 `MusicXmlExporter.writeTempo`：每个 `TempoMark` 统一写 `<direction placement="above"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>N</per-minute></metronome>[<words>qualifier</words>]</direction-type><sound tempo="N"/></direction>` 并重出 release；P1-01 新增 15 个 tempo glyph 使整本 reader 由 27 页→28 页（97 系统不变、15 tempo+21 expression glyph 全画出、0 重叠/越界）经 lead 裁定为**正常重排**（informational P2；27 页是 R220 观测基线不是冻结契约；尝试过的缩小行距/字号实验仍 28 页且损字号，已回退）。首轮报告/证据在 `audit-qa/attempt1/`。
> - **QA 第二轮（release `ab33ffef…ccd`，全新空模拟器 `D053-QA180R2`，booted_before=0）**：静态 22/22；Python 228/228、lock 2/2、JVM 六套 **1955/1955**（411/114/317/134/950/29；0 fail/error/skip）；QA 独立 63 重放 10/10（63/63 schema、与 dev replay 逐字节同、去 tempo 63/63=R219）；**XCUITest exit0（828.6s）、15/15 READY、15/15 SAVED、无重试**；63/63 HTTP200 且 **live `line_result_json`=QA replay 逐字节**（15 tempo/13 系统、21 instruction、30 tenuto、21 finger、161 dynamics、29 gliss、2 open uncertainty 不变）；真实保存 16 份 XML：`<metronome>` **15**、`<beat-unit>quarter` **15**、`<per-minute>` **15**、`<sound tempo>` **15**、`<words>` **22**（Moderate 1+expression 21）、`<unparsed>` 0；`Score.tempo_map` 15、`Score.expression_texts` 21；默认 App reader **28 页/97 系统**、15 tempo glyph+21 expression glyph 全画出（drawn 15/21、bind/mismatch/unknown 0）；真实 UI 打开/重开 `第 1 / 28 页`；清理 PASS（仅删 QA 自建模拟器）；live 后 43 个关键文件冻结未变。
> - **身份**：source `921dfe35a13ef8d4b0b3e1daf9aeee9c9a98fac541edd47fa168a9be131bb4f4`（lock/App 同步、`test_lock_identity` 2/2）；最终 release `ab33ffefae709ada6ba6940173c3a8b287a664ffbd777fe982fe56ddf61b4ccd`（50,814,816 B）；首轮 `749fd34e…865e` 留档；snapshot `342d91612182252db56019d6dce12f723b2262ccfc6cbc81a19f7602ac75c6e7`；weights `0d62838e…22cd`、params `20a813f4…9b55` 未变。
> - **固定重放/评分（source 未变，仍有效）**：63 重放去 tempo 后 63/63=R219（50 份逐字节同、13 份只新增 tempo）；15 tempo 全 quarter、bpm 60–196、qualifier 仅 p000-s01 m1=Moderate；评分 **tempo 15/15 full**、predicted 15、extra 0；总表 full **814/932（87.3391%）**、identity **817/932（87.6609%）**、matched 821、missing 111、incomplete 4、wrong 3、extra 34、predicted 855；其余 17 类同 R219。
> - **工作树**：HEAD 仍 `0378c3bdc`，未 commit；不要 revert/clean。恢复以本 HANDOFF、`README §186`、`after-slice180/DEV-REPORT.md`、`after-slice180/current-round-state.json` 为准。
> - **待用户裁定（truth 未改）**：p015 4 条 tenuto truth 缺口、p004 68 条 dynamic/fingering_right 冲突、4 组 tuplet 计数冲突、4 个无括号组跨度、ornament 3 FN、barline/slur/tie 保存显示缺口、非零 tick 第三方 `<words>` 导出不保真（已知边界）原样保留。
> - **下一轮**：按 `marking-repair-checklist.json` **rank12 `hairpin`** 继续；D-053 仍唯一 running、未验收；公开队列 50、新独立缺陷 0；不开始 #06；不宣称 D-053/G-A/G-B/真 iPad。
> **上一轮状态（2026-12-26 23:20 +0800，rank10 expression_text 独立 QA PASS；已被 slice180 QA PASS 快照覆盖）**
>
> - **D-053 仍唯一 running、未验收。** 已按 checklist 在新窗口完成 **rank10 `expression_text`（21 条印刷表情文字）**：S1 额外产 16×spacing 独立上方 OCR 带（原 crop/finger/dynamics 带不改）→ HTTP 可选 `expression_context_png_base64` → worker 可选 `expression_context_png`+sha + RapidOCR 3.10.1（模型 SHA 固定、缺依赖 fail-open）→ 复用 LineResult 1.1 `measures[].texts(kind=instruction)` → S5 `S5ExpressionTextEvidence` → Score 1.6.0 可选 `expression_texts` → MusicXML 独立 `<words>` 保存/回读 → OmrBookMerger 偏移 → layout `expression_text` glyph / SystemPainter 左对齐文本；RFC-2026-017；contract snapshot `7b9acd11…32b4`；**未改 truth/权重/阈值/params/路线，未开始 #06**。
> - **QA 首轮 FAIL → P1 修复 → 第二轮 PASS（无开放 P0/P1）**：首轮 release `3ea176a0…1c35`（source `f6192eab…c5e1f`）live 多出页首署名片段 `物当菲，`（p000-s01），且固定重放带是从 source-pages 重建、非真实 App S1（live 仅 50/63 与重放逐字节相同），归档 `after-slice179/audit-qa/attempt1/`。dev 修复：producer 加 `_MAX_ABOVE_CROP_SPACINGS=8.0` 局部性约束（OCR 前丢 >8×线距的页眉候选；21 条 truth 在 0–6.5×内）；固定重放改用 QA 实捕 **63 张真实 App S1 带** `expression-context-live/`；source → **`b73d8771…4a03`**（lock.json/LocalRecognitionHost 同步，test_lock_identity 2/2）；新 release **`8d6f9043…24d6`**（50,793,952 B）。
> - **修复后最终验收（QA 独立）**：全新空模拟器 `D053-FinalEntry-QA179-R2` / `FCA9BCB8-07D0-453B-90CF-35941FC1EA87`（iPad Pro 13-inch M5 12GB，iOS 27.3）：XCUITest exit0（765.645s）、**15/15 READY、15/15 SAVED、0 重试**、整本与杀进程重开第 1/27 页；**63 请求/63 HTTP 200、63/63 live `line_result_json`=QA 独立固定重放逐字节**；live 21 条 instruction 文本（无 `物当菲，`）；真实保存 16 XML，15 页+整本各 **21 `<words>`**（逐页 1:4/2:2/3:1/6:2/7:1/9:1/11:3/12:3/14:1/15:3），旧 30 tenuto/21 finger/161 dynamics/56 glissando/124 slur/36 tied/380 tuplet 不变；`Score.expression_texts=21`、默认 App reader 27 页/97 系统、21 glyph、21/21 text primitive、0 bind/mismatch/unknown；清理 PASS。**评分 expression_text 21/21 full、0 missing/wrong/extra；全表 full 799/932（85.7296%）、identity 802/932（86.0515%）、matched 806、missing 126、incomplete 4、wrong 3、extra 34、predicted 840；其余 17 类同 R218**。Python **217/217**、JVM 六套 **1944/1944** 全 0 fail/error/skip；installDist/release exit0。
> - **工作树**：HEAD 仍 `0378c3bdc`，未 commit；**不要 revert/clean**。改动/未跟踪文件很多（见 `git status` 实测）；统一 checkpoint 仍不可依赖，恢复以本 HANDOFF、`README §185`、`after-slice179/DEV-REPORT.md`、`after-slice179/current-round-state.json` 为准。
> - **待用户裁定（truth 未改）**：p015 4 条 tenuto truth 缺口、p004 68 条 dynamic/fingering_right 冲突、4 组 tuplet 计数冲突、4 个无括号组跨度、ornament 3 FN、barline/slur/tie 保存显示缺口、非零 tick 的第三方 `<words>` 导出不保真（已知边界）原样保留。
> - **下一轮**：按 `marking-repair-checklist.json` **rank 11 `tempo`（15 条：速度/节拍器）**继续；D-053 仍唯一 running、未验收；公开队列 50、新独立缺陷 0；不开始 #06；不宣称 D-053/G-A/G-B/真 iPad。新机环境：venv `/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python`、`JAVA_HOME=$(bash _ci/jdk-home.sh)`、Gradle 9.7.0、iOS 27.3 runtime。环境旁注：换机后 `_ci/g0.sh --seal` 视觉回归 5/33 超阈值（旧字形抗锯齿级 0.0106%–0.0285%，不含新 glyph），未改基线；未传 ROLE。
>

> **最新停手归档（2026-12-26 21:43 +0800，换新窗口前；覆盖 21:08 状态）**
>
> - **用户决定先归档再开新窗；当前不是继续开发状态。** 已让 rank10 子任务停手，未撤销任何代码；无后台任务、无 booted 模拟器。rank9（上一段）已独立 QA PASS，D-053 仍唯一 running、未验收。
> - **当前进行中的是 rank10 `expression_text`（21 条表情文字），半成品已落盘但未验证。** 新窗口先读 [after-slice179/PROGRESS.md](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice179/PROGRESS.md) 全文；这是唯一权威恢复清单。当前工作树 **HEAD 仍 `0378c3bdc`，87 个已跟踪修改 + 763 个未跟踪/新增（21:42 实测）**；不要 revert/clean，改动未 commit。
> - **rank10 已完成的可复用结论**：21 条 truth 分布与逐字文本已核对（含空格、全角逗号）；RapidOCR 3.10.1 + onnxruntime 1.32.0 + PP-OCRv6_det_small/rec_small 的无 truth 原型在 63 系统 765 次 OCR/85.7s 得 **21/21 逐字精确、0 missing/extra/wrong**；证据在 `after-slice179/prototype/`（脚本、结果、日志、`ocr-deps.json` 含模型 SHA）。生产 `expression_text_producer.py` 已写且 py_compile OK；真实 worker 3 例 smoke 精确。
> - **rank10 已改但尚未最终验证的半成品**：S1 可选 16×spacing 上方文字上下文带 `expressionContextPngs` → HTTP `expression_context_png_base64` → CLI/App/worker 透传；`expression_text_producer` 产出 `measures[].texts(kind=instruction)`；Score 契约 1.6.0 可选 `expression_texts`（暂未写 RFC-2026-017、未重盖 `contracts/.snapshot`）；MusicXML `<words>` 回读/写出、`NewRecognitionAdapter`、`OmrBookMerger`、S5 映射/组装/JSON、`GlyphFactory`/`SystemLayoutEngine`/`SystemVerticalExtents`/`SystemPainter` 及部分测试已改。`lock.json`/`LocalRecognitionHost.kt` sourceSha256 为 `f6192eaa…c5e1f`，`test_lock_identity.py` 2/2 通过；weights/params 未变。
> - **环境**：已在 Copisteria venv 用 uv `--no-deps` 安装固定 17 个 OCR 包（rapidocr 3.10.1、onnxruntime 1.32.0 等，未升级 numpy/opencv/Pillow/torch）；wheel 自带 3 模型 SHA 见 `ocr-deps.json`；生产模块不引用 `~/.cache/homr-venv`，缺失/异常 fail-open；仍需实测旧识别不受影响。用 venv Python；`JAVA_HOME=$(bash _ci/jdk-home.sh)`；Gradle 9.7.0 + 阿里云镜像、iOS 27.3 runtime 已好。
> - **rank10 尚未做（新窗口第一件事）**：先编译最新 Kotlin（`PROGRESS.md` §5 的 compile 命令；S5 最新改动/新测试未编译，可能需修编译错）；然后补 RFC-2026-017、seal/schema validate、Python 全测、最新六套 JVM、完整 63 重放（带 `expression_context_png`）、`installDist`、release 构建、独立 QA 与真实 App。**未跑项不得写成通过；`acceptance_claimed=false`、`D053_closed=false`。** 下一个标记类仍是 rank10 未完成，不是 rank11。
> - **rank9 已验收（见下方 21:08 段）**：R219/articulation，release `eabbf172…53fc`，source `68060139…c75e1`，独立 QA PASS、真实 App 15/15 READY/SAVED，评分 full 778/932（83.4764%）。旧 P0（`272dcb30` 的 lock/App pin 旧 source）已修并复验；4 条 truth-p015 tenuto 缺口作为 extra4 待用户裁定，truth 未改；p004 等旧待裁定项仍在。

> **上一阶段状态（2026-12-26 21:08 +0800，rank9 验收完成；已被 21:43 归档快照覆盖）**
>
> - **已在新机完成 rank9 `articulation`（R219 / slice178）**：26 条冻结 truth 全部是 `tenuto`（p002→app p001 14 条、p014→app p013 12 条，均 A3 首和弦最低符头）。按 RFC-2026-016 建立 LineResult 1.1 可选 `event.articulations` → parser/缓存/页面 JSON → S5VerifiedList → `Score.Event.articulations` → MusicXML `<notations><articulations><tenuto/>` → layout `articulation` glyph/SystemPainter 水平实线；复用既有 Score/MusicXML 字段，不改 Slur/Tie/Dynamic/Gliss 语义。**未改 truth/权重/检测阈值/params/路线；未开始 #06。**
> - **最终验收包**：source/replay identity **`68060139a5ac68eca417992f9a2f20152ba3a53a75a7631ba9a3aa9edb2c75e1`**；release **`eabbf1725e4956eb45e9db0d8cb2b06aac582d231586f32a2c464b60d26853fc`**；weights/params 未变；contract snapshot `f325bf32…2186`。固定重放 63：54 份与 R217 逐字节相同、9 系统只新增 articulations；新增 30 个 tenuto 事件（全 A3），**26/26 truth full、30 predicted、extra4**。评分 **full 778/932（83.4764%）、identity 781/932（83.7983%）**；Python **202/202**、JVM 六套 **1934/1934** 全 0 fail/error/skip；installDist/release exit0。
> - **独立 QA：PASS（无开放 P0/P1）**。全新空 iPad 模拟器 D053-FinalEntry-QA178（iOS 27.3）真 App：**XCUITest exit0、15/15 READY、15/15 SAVED、无重试**，整本打开/重启重开第 **1/27** 页；实捕 **63/63 HTTP200 且与独立重放逐字节相同**。真实保存 16 份 XML：15 页+整本各 **30 个 `<tenuto>`**（页内 14/12/4，所在音符全 A3）；整本 **916980 B / SHA-256 `b1e9996c42035164f06e71fed94bdbadacaf75e58ae2bce310015370999aad9f`**。Score.articulations=30、默认 App reader 整本 27 页/97 系统/30 glyph/30 条渲染水平线；旧 21 pluck/161 dynamics/glissando 56/slur 124/tied 36/tuplet 380 不变。QA 报告见 [QA-REPORT-slice178.md](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice178/audit-qa/QA-REPORT-slice178.md)。
> - **本轮 P0 已修并复验**：旧 release `272dcb30…d6b5` 在 lock.json/`LocalRecognitionHost.kt` 仍 pin 旧 source `1ee3804a…b773`，真实 local-host 握手直接失败；已只更新两处 source 摘要到 `68060139…c75e1`，新增 `test_lock_identity.py` 真实启动 worker 校验 lock+App，重出 release `eabbf172…53fc`。旧 release、失败日志与旧锁保留在 `after-slice178/identity-p0-fix-2026-12-26/old-release-272dcb30/`。
> - **待用户裁定（truth 未改）**：`truth-p015-marking.json` 的 articulation 计数为 0，但 PDF p015/app p014 有 4 条真实同形 tenuto：**p014-s01 n002/n017、p014-s04 n020/n031**（均 A3；n002/n017 同度双 A3 共用一横）；dev/QA 原图独立核对确认，检测按实输出为 **extra4**，不为压 extra 关检测或改 truth。旧 p004 68 条 dynamic/fingering_right 冲突、4 组 tuplet 计数冲突、4 个无括号组跨度、ornament 3 保守 FN、barline/slur/tie 历史保存显示缺口仍挂。
> - **新机环境**：MacBook Pro M5 Max，macOS 26.6；已补装 Xcode 27.3 的 **iOS 27.3 模拟器运行时**、**Gradle 9.7.0**（镜像包 SHA-256 `a9ecb5ac…d2bf`）和 `~/.gradle/init.d/cn-mirrors.gradle` 阿里云镜像；Xcode 已登录。**默认 `python3` 与本系统不兼容，统一用 `/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python`**，调用 `python3` 的脚本先把 venv bin 放 PATH 前；JAVA_HOME 用 `bash _ci/jdk-home.sh`。HEAD 仍 `0378c3bdc`，改动未 commit，搬家/备份仍须整目录复制。
> - **下一轮**：按 `marking-repair-checklist.json` **rank 10 `expression_text`**（21 条）继续；D-053 仍唯一 running、未验收，公开队列 50、新独立缺陷 0，不开始 #06，不宣称 D-053/G-A/G-B/真 iPad 通过。完整记录见 [README §184](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md) 与 [最终状态](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice178/current-round-state.json)。

> **搬家停手快照（2026-12-26 18:18 +0800，历史；已被上方 21:08 状态覆盖）**
>
> - **用户已明确叫停：现在停止开发，先搬到另一台笔记本，搬过去后再继续。** 已通知并确认 `dev-articulation-slice178` 停手：rank9 只做只读现状排查，**未改任何文件、未运行构建/测试/App、未生成证据**；当前无在跑子智能体、无 booted 模拟器。D-053 仍唯一 running、未验收；不开始 #06，不宣称 D-053/G-A/G-B/真 iPad。
> - **停手时状态不变（以本文件 18:15 段、README §183、after-slice177 为准）**：R218/rank8 `other_mark` 28/32 full、4 条保守 FN；累计 full **752/932（80.6867%）**；真实 App **15/15 READY + 15/15 SAVED**、63/63 响应=固定重放；整本 28 条 glissando 显示正常，P1 整本合并已修复并由 QA 复验关闭。
> - **恢复开发第一项（rank9）**：`marking-repair-checklist.json` rank9 `articulation` 26 条，全部 `tenuto`（p002 14 条：系统 1–4、第 14–27 小节；p014 12 条：系统 3–5、第 184–195 小节），均在最低和弦符头下方。已完成只读核对：`Event.articulations`（含 tenuto）和 MusicXML 导出/解析已有；缺口是 LineResult→S5→adapter 的写入链路及 layout/UI 字形。建议先写 RFC-2026-016，再按窄门实现；不改 truth/权重/检测阈值/params/路线。
> - **搬家必须完整带走未提交现场**：HEAD `0378c3bdc`；停手时 **83 个已跟踪修改 + 755 个未跟踪/新增**；项目约 15G（`docs/recognition-v2.1/evidence` 约 7.8G）。**不要只做 git clone/commit/push**；完整复制 `/Users/kevin/看谱软件/guitar-score`（含未提交、未跟踪文件），另复制 DSH 的会话、配置、定时任务和必要凭据。换机清单见 `/Users/kevin/Documents/看谱软件-换笔记本交接清单-2026-12-26.md`。
> - **用户待裁定项原样保留**（见下方 18:15 段）：p004 68 条力度/指法冲突、4 组 tuplet 计数冲突、4 个无括号组跨度、ornament 3 条保守 FN；barline/slur/tie 保存显示缺口仍挂。

> **最新接管状态（2026-12-26 18:15 +0800，覆盖 15:53 及更早状态）**
>
> - **D-053仍唯一running、未验收。** 已按 checklist 完成 rank8 `other_mark`（32条印刷短实直滑音/滑奏线）的识别→传输→保存→显示：S1 crop 归一化像素几何检测（去谱线/符干/符梁/事件框→直线拟合→短直斜段→拒绝弧线/装饰斜线→端点邻接），29条 observation（27 complete + p001 跨系统 start/stop 各1，配成 **28个标记**）；RFC-2026-015 新增 LineResult 1.1 可选 `observations kind="glissando"`、Score 1.5.0 可选 `Score.glissandos`、S5 `S5GlissandoEvidence`；保存 `<notations><glissando type=start|stop>`，布局直线 glyph + `SystemPainter.drawGlissando`；未复用/修改 `SlurKind.SLIDE`/`<technical><slide>`/`<slur>` 旧语义。**未改 truth/权重/检测阈值/params/路线；未开始#06。**
> - **R218最终包（独立 QA attempt3）**：source `1ee3804a…b773`、release/实装 **`573ea83ef8c3d2c025592859ab00cb8e9b4a95c386c6c8943d0768cb2bb0cc2e`**（旧失败包 `46f82486…d1f1` 留档）；Python **195/195**；JVM core recognition **402**、core musicxml **109**、iOS app **945**、CLI **29**（合计 **1485**），额外 layout **308**、ui **130**，全0 fail/error/skip；installDist/release exit0。
> - **真实 App attempt3（全新空模拟器 QA177C）**：XCUITest exit0、Passed 1/0/0、**15/15 READY、15/15 SAVED、无重试**；整本打开/重启重开第1/27页；实捕 **63/63 HTTP200 且 line_result_json 63/63=固定重放**；实捕29条 gliss obs（28有效）、finger_right 21、dynamic 161不变。固定重放63：48份与R216逐字节同、15份仅新增 glissando observations+2条open uncertainty，旧字段零回归。
> - **P1 整本合并已修复并复验**：旧 release QA attempt2 页级15页正确（56 glissando节点/28标记）但整本0节点；根因 `OmrBookMerger.merge` 未收集/重映射 `page.glissandos`。仅改 `OmrBookMerger.kt` 按页收集+note_id重映射+去重/裁剪+`first.copy(glissandos=...)`，补 OmrBookMergerTest +4、OmrBookPersistenceTest +1；新包 QA 复验整本 **913500B / SHA `79686fac…f6901d`**、**56 `<glissando>`=28 start+28 stop**、真实解析 Score.glissandos=28、默认 App reader 27页/97系统、28 glyph/28 marks、渲染28/28直线、方向28/28匹配；旧 21 pluck/161 dynamics/旧字段不变；仅页2/3/4/5/6/14/15+整本变。attempt1 page8单tap flaky 与 attempt2 FAIL(P1) 历史均保留；最后清理 PASS。
> - **评分**：full **752/932（80.6867%）**、identity **755/932（81.0086%）**、matched759、missing173、incomplete4、wrong3、extra30、predicted789；**other_mark 28/32 full、missing4**（`p005-T55`、`p006-T04`、`p015-T09`、`p015-T29`，保守FN）、wrong0/extra0；其余17类与R216逐项相同（dynamic131/131+extra30，fingering_right 21/89+missing68 p004冲突）。独立 QA：静态30/30、捕获19/19、保存19/19、通用Parser→Layout→Render 14/14、默认App reader布局/渲染6/6、评分回归10/10、Python195、JVM六套全过、清理PASS。**旧 QA FULL/PAGE 页级驱动的跨系统水平 stub 仅为工具口径；真实 App reader 无此问题（跨系统单一 ascending 斜段），不是当前缺陷。**
> - **用户待裁定（不要擅改 truth/产品硬凑）**：①p004 68条印刷 f/fff→fingering_right 冲突未改（dynamic 30 extras、finger_right missing68 保留）；②4组tuplet计数冲突 p002-T02 / p003-T25/T34 / p005-T09；③4个无括号组跨度；④ornament 3个保守FN；barline/slur/tie保存显示缺口仍挂。
> - **下一步**：按 checklist **rank 9 `articulation`**（26条：tenuto等演奏法，建立识别、传输、保存与显示承载）；不开始#06，不宣称 D-053/G-A/G-B/真iPad。公开修复队列50、新独立缺陷0；真iPad不在手边，整本>99%/G-A、同包≤10.0s/G-B、速度与第13页上下文遗留未变。完整证据见 [README §183](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)、[QA报告](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice177/audit-live/QA-REPORT-slice177.md)、[本轮状态](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice177/current-round-state.json)。
> - **换机提醒**：本轮及此前多轮改动尚未 git commit；换机前完整复制整个项目目录（含未提交/未跟踪文件）+ DSH 会话/配置/调度，不能只拷已提交仓库；新机先读本 HANDOFF。
>
> —— 以下 15:53 状态已被上面覆盖，保留备查。

> **上一轮状态（2026-12-26 15:53 +0800，已被 18:15 状态覆盖）**
>
> - **D-053仍唯一running、未验收。** 已按 `marking-repair-checklist.json` 完成 rank 7 `fingering_right` 的识别→传输→保存→显示：原 S1 crop/模型输入 63/63 字节不变，另产系统裁图上方 5 线距的独立指法上下文带（可选 `finger_context_png_base64`→worker），按原生像素识别 p/i/m/a，排除 `>`、左指法数字与文字，只绑定唯一最近 voice-1 音符；LineResult 1.1 使用既有 `event.finger_right`（无 schema 变更）；RFC-2026-014 新增 S5 内部纯印刷事实 `printedRightFinger`，不伪造弦/品/分配；真实 App 保存 `<notations><technical><pluck>` 并回读/布局显示 21 个 glyph。**未改 truth/权重/检测阈值/params/路线；未开始 #06。**
> - **R216 最终包（独立 QA）**：source `f85538a4…865d0b`、release/实装 `b9881124…e4939b`；Python **191/191**、四套 JVM **1470/1470**（397/106/938/29，0 fail/error/skip）、额外 layout **306/306**；installDist/release exit0。QA 全新空模拟器 attempt1/2 为冷启动 Files picker/DocumentManager 测试夹具失败（0 HTTP/0 saved，已归档，非产品失败）；attempt3 干净通过：**XCUITest exit0/1 passed、15/15 READY、15/15 SAVED、无重试**，整本打开/杀进程重开第1/27页。实捕 **63/63 HTTP200 且 line_result_json 63/63 逐字节=固定重放**，`finger_context_png_base64` 63/63 实际发送/捕获，crop 63/63=R215；实捕 21 条 finger_right（p006-s01 7、p007-s02 5、p007-s03 2、p009-s04 7）与 161 dynamic。固定重放相对 R215 **59份逐字节同、4系统仅新增 finger_right**。
> - **保存/显示/评分**：15页+整本 XML 各 **21 个 `<notations><technical><pluck>`**（i15/a3/m3），21/21 绑定与 truth 目标音符一致；整本 **910530B / SHA `1c8f4fdf…f22775cfd`**，仅页6/7/9与整本变；dynamic 161 不变。回读 Score→布局得 **21 个 Event.right_finger 与 21 个 right_finger glyph**，string/fret 保持 null。重评 **full 724/932（77.6824%）、identity 727/932、matched 731、missing 201、incomplete 4、wrong 3、extra 30、predicted 761**；**fingering_right 21/89 full、missing 68（p004冲突）、wrong/extra 0**；dynamic 131/131 full、extra30；其余17类同R215。独立 QA 静态17/17、捕获UI16/16、保存11/11、Score/布局10/10、评分回归7/7、清理PASS。
> - **用户待裁定（不要擅改 truth/产品硬凑）**：①**p004 真值冲突**：冻结 truth-p004 把 PDF p004 s2–s4 共68条印刷 f/fff 行记为 `fingering_right`（s2=31/s3=28/s4=9）；R216 在 p003 输出 0 finger_right，既有 30 条 dynamic（p003-s03 23/s04 7）仍计 extra、s02 的31条仍 0识别；truth 未改，需用户裁定是否重读该页。②4组 tuplet 计数冲突 `p002-T02`（7 vs6）、`p003-T25/T34`、`p005-T09`（各6 vs7）；③4个无括号组跨度；④ornament 3个保守 FN 保留显式 false。
> - **下一步**：按 checklist **rank 8 `other_mark`**（32条：滑音/滑奏等，建立识别、传输、保存与显示承载）；保留上述待裁定与 barline 显式线型、slur placement、tie orientation/视觉承载缺口；不开始 #06，不宣称 D-053/G-A/G-B/真iPad。公开修复队列50、新独立缺陷0；真 iPad不在手边，整本>99%/G-A、同包≤10.0s/G-B、速度与第13页上下文遗留未变。完整证据见 [README §182](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)、[QA报告](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice176/audit-live/QA-REPORT-slice176.md)、[本轮状态](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice176/current-round-state.json)。
> - **换机提醒**：本轮及此前多轮改动尚未 git commit；换机前需等当前工作落盘，并完整复制整个项目目录（含未提交/未跟踪文件）及 DSH 会话/配置/调度；只拷已提交仓库会丢本轮证据与代码。新机先读本 HANDOFF；DSH/QQ/模型授权可能需重登。
>
> —— 以下 14:15 状态已被上面覆盖，保留备查。

> **上一轮状态（2026-12-26 14:15 +0800，已被 15:53 状态覆盖）**
>
> - **D-053仍唯一running、未验收。** 已按 `marking-repair-checklist.json` 完成 rank 6 `dynamic` 的识别/保存/显示：直接扩高 S1 被证会扰动检测器（visible-full 3143→3041），已回退；最终原 S1 crop/模型输入 63/63 不变，S1 另产独立谱下力度上下文带（15页27带，不进检测器），经可选 `context_png_base64`/`context_png/context_sha256` 贯通；语义层从真实 context 像素识别 f/mf/fff 并绑唯一事件列。RFC-2026-013 给 LineResult 1.1 加可选 `event.dynamic`（p/pp/ppp/mp/mf/f/ff/fff）；S5 `Event.dynamics`、保存 `<direction placement="below"><direction-type><dynamics>`（每onset一次、无和弦重复）和现有 layout `dynamic` 字形已通。**未改 truth/权重/检测阈值/params/路线；未开始 #06。**
> - **R215 最终包**：source `383ef4dd…f6541c6`、release `d2bea9d1…1bd0530`；Python **184/184**、四套 JVM **1462/1462**（391/106/936/29，0 fail/error/skip）；installDist/release exit0。R215 全新空模拟器真实15页 Xcode exit0、**15/15 READY、15/15 SAVED**，整本打开/杀进程重开第1/27页；实捕63/63 HTTP200=固定重放、27 context、R215 vs R214 **45同/18只新增dynamic**（161 dynamic=f83/mf7/fff71）。重评 **full703/932（75.4292%）、identity706、matched710、missing222、incomplete4、wrong3、extra30**；dynamic 对冻结truth **131/131 full、0wrong/missing、extra30**；其余17类同R214；整本908115B/SHA `1e0fb910…f72b8`/210小节/3356note/1002time-mod。独立QA预清理 **60/60**；清理模拟器后同脚本 `--skip-live` 最终审计 **57/60可复核、failed0、3项live不可复核（非产品失败）、all_pass true**，见 [README §181](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)、[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice175/validation-summary.json)、[审计](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice175/audit-dynamic-slice175.json)。
> - **用户待裁定（不要擅改 truth/产品硬凑）**：①**p004 真值冲突**：冻结 truth-p004 把 PDF p004 s2–s4 共68条印刷 f/fff 行记成 `fingering_right`（s2=31/s3=28/s4=9）；R215 在 app p003-s03(23)/s04(7) 给出30条 dynamic 被计 extra；app p003-s02 的31条因 context band_cover=0.3227>0.30 当前0识别；truth 未改，需用户裁定是否重读该页。②4组 tuplet 跨真值计数冲突 `p002-T02`（7 vs6）、`p003-T25/T34`、`p005-T09`（各6 vs7）；③4个无括号组跨度；④ornament 3个保守 FN 保留显式false，不称35/35。
> - **下一步**：按 `marking-repair-checklist.json` **rank 7 `fingering_right`**（89条右手指法建立五线谱识别、传输、保存与显示承载）；保留上述待裁定与 barline 显式线型、slur placement、tie orientation/视觉承载缺口；不开始#06，不宣称 D-053/G-A/G-B/真iPad。公开修复队列50、新独立缺陷0；真 iPad不在手边，整本>99%/G-A、同包≤10.0s/G-B、速度与第13页上下文遗留未变。
>
> —— 以下为 2026-12-25 的历次停手快照，保留备查。

> **最新状态更新：2026-12-25 22:02 +0800（用户决定关掉长对话、重开窗口；已停手并落盘交接）。**
> **D-053 仍唯一 running、未验收；本轮没有冻结任何新的完整标记真值，也没有改产品代码。**
>
> - **刚完成的仅是源页准备**：原 PDF（SHA `36f29a89…70b1`）已重新用 PDFKit 4× 渲染为15页2380×3368，逐页 SHA 和入口在 [源页清单](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/source-page-manifest.json)；同目录有第1–2页无标注阅读带、第1–4页坐标网格、15页 OCR候选及渲染/OCR脚本。**OCR候选不是真值**。
> - **盲读尚未完成**：启动过第1–2页各两名、第3–4页各一名独立盲读员，但宿主两次重启，落盘检查没有任何完整 A/B JSON；[当前停手状态](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/current-round-state.json) 明确 `blind_reads_completed=[]`。先前子智能体的中断尝试不可当证据或真值引用。第1页A读者随后已按要求停下并落盘 [p001-A.partial.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/blind/p001-A.partial.json)（59条，部分结果，不是完成盲读、不是真值；未写完整 p001-A.json），该读者不再继续。
> - **源页准备只读审计 10/10**：[audit-marking-source-setup.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/audit-marking-source-setup.json)，脚本 `audit_d053_slice153_source_setup.py`。审计只证明源页/哈希/准备物一致，不证明任何标记准确率。
> - **下一轮从第1页标记盲读开始**：一页一页做，A/B各一名新独立读者，只读 [p001.png](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/source-pages/p001.png) 或同页中性裁图，不看 R204、首遍清点、OCR、另一读者；先合读、必要仲裁、冻结单页真值并审计，再依次第2–15页。**不要再同时堆8个子智能体**（这次宿主在运行中两次重启）。全部15页冻结后才开评分器/按类修复；不跳步、不开#06。
> - 产品、旧 truth、权重、阈值、契约、路线均未改；新独立缺陷0，公开队列50，真 iPad不在手边、速度/第13页上下文遗留未变。完整本轮记录见 [README §159](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
> - **用户要求： dialogues太长要关掉重开；后续把本文件当恢复入口，不要依赖旧对话上下文。**

> **最新状态更新：2026-12-25 21:30 +0800（11:27停机后已做离线归档；用户确认家里没有iPad，只继续非真机工作；晚间盘点了 G-A 的全部符号口径）。**
> 本文件是跨电脑接手的首选入口。接手后先读本文件，再按 `AGENTS.md`、`docs/process.md`、`docs/recognition-v2.1/REFINEMENT-PLAN.md`、`docs/feature-closure.md` 与 `docs/sidebar-progress.json` 核对；本文件下方保留 04:08 的旧交接与 DSH 稳定性备注，旧进度已过期。

## 21:30 用户最新追加（覆盖下方旧优先级）

- **五线谱准确率包含全部印刷标记**：段落/排练标记、圈字母或数字、速度/节拍器、力度、渐强渐弱、左右手指法、P.M./let ring 等技法、重音/演奏法、反复/跳房子/跳转、连音线/延音线/连音数字等，凡谱上印着的都按“对/漏/多/错配”计入。六线谱只作为自动派生结果核对五线谱对应，不能代替五线谱准确率。
- 已做只读基线（`docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice152/`，审计16/16）：R204 的 63 系统/3356 事件的 `LineResult.texts=0`、`unknown_symbols=0`、`observations` 只有12个 accidental，`finger_left/finger_right/tech` 全为0；保存的16份 MusicXML 没有 direction/words/sound/dynamics/wedge/rehearsal/technical/fingering/repeat/segno/coda 等任何节点。此前的“3356/3356全12字段”只覆盖12个事件字段，**不能签认 G-A**。原谱首遍清点见同目录 `source-marking-inventory-15p.json`（首遍单读，不是双盲真值）。
- **下一轮**：先完成15页逐实例完整标记真值（独立双读+仲裁、含原文与定位/跨度），再按标记类修通用识别→传输→Score/保存/显示缺口；已有 tie/slur/tuplet 也要补独立标记真值。D-053 仍唯一 running、未验收，公开队列50，不开始 #06。速度/真 iPad 问题未消失；无设备继续非真机工作。

## 最新状态（11:27，覆盖下方旧进度）

- 精修 #05 **D-053 仍是唯一 running，未验收**；不要开始 #06，不要宣称整本 >99% / 单页 ≤10 秒 / 真 iPad 通过。公开修复队列仍 50。
- **用户 2026-12-25 晚最新优先级（最高）**：先攻**五线谱识别正确率（音符、节奏、声部、休止、附点、tie/slur、连音数字等各种符号）**；六线谱是自动派生，不另开修复线，只作对应性验收。先用现有**这15页**把准确率和速度标定、闭环，再扩到更多谱子标定。不要因iPad不在就停所有非真机工作；不越界改路线。
- 最后完成的代码阶段是 R205/R206 同包模拟器诊断（`artifacts/after-slice148/`）；R208 起在同一最终候选上首次做了真实 iPad 实点，证据在 `docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice150/`（R208 前 7 页）和 `artifacts/after-slice151/`（第 8–13 页真机复测）。
- 身份：真机（看谱PAD，UDID `00008103-001C38AA2223001E`）App 二进制 `89a43ef2…`；host source `eeee3227…`；权重 `0d62838e…`；params `20a813f4…`；模拟器 release `b0ab0151…`。本轮未改产品、truth、阈值、权重或契约。
- 真机连接是**验收临时桥**：Mac 的 `recognition-cli local-host`（18958）前接 `192.168.1.11:19000`，App 以 `GUITAR_SCORE_RECOGNITION_HOST=http://192.168.1.11:19000` 启动；用户已授权并允许 iPad 本地网络提示。D-110 未修，不是产品化方案。
- 用户 11:26 左右因要登机明确要求暂停，已停止后续操作；Mac 上为本次测试启动的识别宿主/代理进程已关闭。**回家后 iPad 留在另一处，之后不能再做真机测试**；但用户允许继续所有不依赖 iPad 的工作。
- **纠错（21:05 离线核对原始文件发现）**：11:26 点第13页错误页“下一页”后，App 自动开始第14页识别，`after-slice151` 实捕到了 `p013-s01..s04` 共4个HTTP200响应；没有录屏/完整校对截图，但 `p014-preflight.png`（文件名实际是 `p14-preflight.png`）显示识别中，且首请求→末响应为 **11.9917s**，已>10s。**第14页不是完全未测，UI是否完成未观测；第15页确实完全未测。**

### 真 iPad 实测结果与边界

- 第 7 页（p006）是唯一已用 20fps 设备录屏完整定界且达标的页：触点到首个完整可校对帧 **9.80–9.85s ≤10.0s**（证据 `artifacts/after-slice150/`）。
- 第 8–12 页到校对但**全部>10s**：触点→完整校对帧分别为 **11.90–12.00 / 11.55–11.65 / 10.60–10.70 / 10.49–10.51 / 16.85–16.95s**。各页首请求→末响应也已 **11.5271 / 11.0144 / 10.2247 / 10.0211 / 16.3928s**（全部>10s）。汇总已写入 `artifacts/after-slice151/real-ipad-p8-14-summary.json`（SHA `c4748d37…12ed`），独立审计 **147/147**（`8ff7655b…3ec4`）。此前口头报的约11.9/11.6/10.7/10.55/16.9s以本次归档区间为准。
- 第 13 页（系统 `p012-s01`）**识别失败**：真实宿主返回 HTTP 200，但 `line_result_json` 里 `n012`/`n015` 的 `duration/type=null`、`voice="unassigned"`，`n012–n016` 的 `onset=null`；App `NewRecognitionAdapter.kt:145-161` 的 D-053 fail-closed 校验报「新识别事件 p012-s01/n012 缺少可解析时值，拒绝合成占位谱」。录屏约触屏后 **10.65–10.75s** 出现识别失败页；该页未到达校对，不计为速度结果。捕获文件：`artifacts/after-slice151/app-request-capture-ipad-p8-15/023-p012-s01.{crop.png,response.raw.json,manifest.json}`，录屏 `p13-run.mp4`，失败截图 `p13-ready-check.png`。
- **第13页根因已由隔离回放确认**：同一真机p012-s01请求单独送fresh local-host（19158）逐字节复现原来缺字段失败（hash `368ff910…`）；另一fresh host（19159）先送50个R204原始系统使worker继承2/4（50/50逐字节=R204），再送同一真机p012-s01请求，响应41事件、duration/onset/type/voice缺0，time=2/4 inherited（hash `d2571c5d…`）。两host stderr 0字节；回放汇总 `artifacts/after-slice151/p13-context-replay/summary.json` SHA `f3f07f53…814a`，独立审计20/20（`db224467…fa55`）。根因是跨系统上下文只传 observed/inherited、不传 duration-derived拍号，导致该页回退4/4；不是模型输出随机。该回放不冒充真机重测，仍未改产品。
- 其余页（1/2/4/5/6）已达真机校对，但仅属诊断；第 6 页响应 9.452s、可校对 10.372s，不能签认 ≤10.0。整本 15 页 G-B 未达/未完成；G-A 正式签认仍待阶段门。
- **没有新的正式缺陷编号**：第 13 页真实输入失败属于 D-053 验收中的新失败证据，下一轮须在 README/台账正式登记，不能悄悄改模型/阈值后宣称已通过。

### 下一棒先做什么

1. 先核对 `git status --short` 与 `artifacts/after-slice151/`，不要重复已完成的 p7–p13 采集，也不要以为 14/15 有结果。
2. **已完成**：`after-slice150` R208 与 `after-slice151` p8–14 已正式汇总/审计，README §156、`docs/feature-closure.md`、`docs/recognition-v2.1/REFINEMENT-REGISTRY.md`、`docs/sidebar-progress.json`、`docs/DEFECTS.md` D-053 已更新。
3. **待做（无iPad可做）**：继续查第13页上下文失败，重点验证“从非第1页开始/worker无已解析拍号继承→p012-s01 fallback4/4→n012/n015补全失败”的因果；可按 D-053 既定路线做离线受控重现与窄修评估，保留 fail-closed，不能改 truth/权重/阈值/路线，也不能把模拟器结果冒充真机复测。修复后若无真机可测，只能记录“待真机复核”。
4. 速度问题仍成立：同一最终包真机仅第 7 页 ≤10s，8–12 均 >10s；下一步按既定路线继续 D-053 速度收尾，不开启 #06。
5. D-110 的正式设备可达宿主/本地网络说明仍待办；临时桥和 App 环境变量不是交付方案，不擅改网络/安全边界。

## 旧进度（2026-12-25 04:08，已过期，仅供追溯）

- 当时推进到 `p008-s04`（第 139 段），R202 真实 App 复验尚未完成；后续已推进到 R208 真机，故这一段只留历史。细节见下方旧交接与仓库 README §144 及以后段落。

## DSH 稳定性（2026-12-25 04:08 备注）

- `~/Library/Logs/DeepSeek Harness/crash-2026-12-24T19-10-25-355Z-host.log` 等显示：宿主进程 `FATAL ERROR: MarkCompactCollector: young object promotion failed Allocation failed - JavaScript heap out of memory`，V8 堆约 4094 MB。最后一次重启后仅约 38 秒即撞顶。宿主以 Electron 的 Node 模式运行，实测默认堆上限 4192 MB，`--max-old-space-size=8192` 对 Electron 可执行文件不生效（系统 node 则可到 8240 MB）。
- 因此重启电脑/DSH 不管用：重新打开这个很长的旧会话会重新载入逼近 4GB 的状态。**继续开发请在新会话；旧会话不再使用。** 这是 DSH 主进程内存问题，与本项目的识别进程无关。
- 插件更新：`dshmarket` 在更新尝试中已被 `remove_bundle` 卸掉，随后 `install_bundle dshmarket@1.88.11` 因 pnpm 供应链校验并发拉取约 335 个依赖的元数据全部超时（npmmirror 和 npmjs 均失败）未能装回。**新会话或 DSH 重启后优先把 dshmarket 恢复**；其他插件一行未动。其余可更新项（npm 查询值）：dsh-ide-git 0.42.1→0.45.2、dsh-genui 0.21.0→0.22.0、task-board 0.4.33→0.4.35、dsh-context 0.99.0→0.99.1、dsh-mcp-connector 0.2.132→0.134、dsh-dcp 0.17.2→0.20.0、dsh-image-gen 0.14.1→0.14.2、dsh-mnemon 0.5.73→1.0.4（peer 要求与当前 DSH 0.3.0-rc.5 不兼容，不能硬升）、dsh-permission-rules 0.10.5→0.10.6、bottom-info-bar 1.31.3→1.43.0、metaphysics 0.90.6→0.90.9。
- 已在 `~/.npmrc` 写入代理和并发/重试配置，但 `plugin_manager` 的 pnpm 安装仍失败；不要反复重试导致又被 9–16 分钟长输出拖垮。

## 旧中断现场（2026-12-25 04:08，保留供追溯）

- 当时证据目录：`docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice139/`。
- 第一次 R202 整本运行在 `p008-s01` 处收到 HTTP 502：当时捕获代理使用了继承的 `http_proxy`，回环上游被错误交给环境代理；已把脚本改为直连回环上游。失败现场在 `attempt1-infra-502/`。
- 当时新建的隔离模拟器 `D053-FinalEntry-R202-retry1` 及安装相对路径问题已在后续阶段解决/推进；以最新 after-slice150/151 及 README §155–156 为准。
