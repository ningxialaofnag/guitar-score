#!/usr/bin/env python3
"""Build the精修 0 registry from the single defect ledger.

This is a read-only projection of docs/DEFECTS.md plus the triage decisions made
in精修 0.  It does not modify product code, tests, models or expected values.
"""
from __future__ import annotations

import json
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
LEDGER = ROOT / "docs/DEFECTS.md"
OUT_JSON = ROOT / "docs/recognition-v2.1/refinement-registry.json"
OUT_MD = ROOT / "docs/recognition-v2.1/REFINEMENT-REGISTRY.md"

CLOSED = {
    1: "R177 真界面复验",
    2: "R178 真界面复验",
    3: "R179 真界面复验",
    4: "R180 真界面复验",
    5: "R181 真界面复验",
    6: "R182 真界面复验",
    7: "R183 真界面复验",
    8: "R184 真界面复验",
    9: "R185 真界面复验",
    10: "R186 真界面复验",
    23: "路线决定：停用旧开源 OMR，改走重写的识别层；不恢复旧参考路线",
    24: "R213 独立仲裁后订正真值并重评",
    25: "R213 独立仲裁后订正真值并重评",
    27: "R213 独立仲裁后重建并订正真值",
    36: "P-02a A：版本化 v2 只订正该格，p04 304/304；旧 v1 保留",
    38: "P-04 A 第一项：假界栏修复，p07–p09 各 12 段，三处伪界消失",
    39: "P-04 A 第二项：filled 不配非横向 hollow 白隙，五处登记假配清理",
    41: "P-04 A 第三项：菱形头补检 7 枚、外沿 tiny 去重；D-042 另留",
    106: "精修 0 当场恢复：D-094 原行原样回填，新增只读登记册校验；非产品代码修复",
}

# Ordered public queue.  Each item is (id, priority, owner, impact, acceptance).
# The order is the plan: hard-metric blockers first, then user-facing product
# defects, then engineering gates that protect the final package.
QUEUE = [
    (98, "P0", "产品识别 / 本机检测器宿主 / v13 适配器", "真实两页原谱两页都在首系统失败；产品当前入口无法出谱，直接挡硬指标实测。", "同一封存基线的真实入口重跑 r160-lagrima 两页；两页都从识别开始到达可操作校对页并保存、重开可读；零失败且不靠改样本、阈值、期望或绕开真实入口。"),
    (100, "P0", "产品原谱整理 / 补页重排 / 新识别", "相册真实页补入 PDF，A4 重渲染后与原始 PNG 像素不同；整本重建识别失败且 Pending 未消费。", "同一补页流程保存后从新第 1 页识别成功；整本重建、旧校对稿/链接、书签/续读迁移与 Pending 消费全部真实完成并重开验证；不靠改原图或跳过重渲染。"),
    (47, "P0", "v12 检测器 / v13 适配器", "未用印刷版《Leyenda》p1 s01 越界崩溃，整页无 LineResult；检测器边界缺陷。", "复原 Leyenda p1 600dpi 宿主路径；s01 不再越界并产出通过严格 schema/身份绑定的 LineResult，p1 全页可处理；保留 s02–s05 不回归。"),
    (50, "P0", "v13 S1 适配器 / 当前检测器", "真实扫描裁图 p002-s01 明明可见五线谱，适配器却找不到五条规则谱线；与 D-098 同类，验收时一并复查。", "复原 scan72 p3 p002-s01 裁图；适配器找到谱线并通过真实宿主产出严格 LineResult；同时复跑 r160-lagrima 两页确认与 D-098 的同根问题未只修单例。"),
    (53, "P0", "识别输出 / 完整记谱字段", "当前本地适配器只产音高与变音观测，时值/拍号/小节/声部/连音等大量为空或合成占位；不能把它当完整 Score 来宣称整谱 >99%。", "最终真实入口产出的 Score/MusicXML 含真实可核对的时值、小节归属、声部、拍号/调号和约定记谱语义；严禁合成默认值或把占位当已识别；通过严格 schema 与同一固定真值逐字段评分。"),
    (26, "P1", "质量评测 / 严格对照器", "严格对照器不解析震音/符头奏法语义，可能误判合法印刷写法；影响最终准确率口径可信度。", "以印刷字面事件为准补齐震音/菱形符头等语义对照，给出回归用例与等价判据；不能删事件、改真值或把复杂记谱排除出分母来抬分。"),
    (16, "P1", "六线谱一致性 / 输出硬门", "没有从最终六线谱独立读回音高/弦品/节奏/位置再对照五线谱的硬门，不能声称生成六线谱 100% 对应。", "实现不依赖求解器中间对象的独立反向核对；在同一最终输出上逐音对照五线谱，任何不一致阻断保存/输出，正反用例覆盖且无误放行。"),
    (54, "P1", "v12 raw / 小节边界", "低置信原始 barLine 假边界使 45/1100 匹配音高的小节桶错位，含空段。", "同六页 Sor 真值上消除三处假边界且不丢 159 个真边界；空段与错桶回归核验，不能只按置信度筛掉后把空桶算对。"),
    (55, "P1", "v12 raw / 时值类别", "845 条无歧义带梁音中 5 条时值类别与独立 PDF 符梁真值不一致。", "同一 845 条真值逐条重评，5 条错类全部改正且 840 条正确保持；明确覆盖范围，不把其余歧义音符混入宣称全量。"),
    (56, "P1", "v12 raw / 附点", "note.attrs.dots 只命中 114/167 个真附点；dots_1 有 1 条未匹配候选。", "以独立 PDF 附点真值复核，不再把 attrs 缺省当无附点；真附点绑定达到逐项可核，低置信孤立 dots_1 不冒充真附点。"),
    (57, "P1", "v12 raw / 休止符", "96 条 raw rest 中 85 条有真字形、11 条无可见休止支持，假候选精确率 85/96。", "同 PDF 真值下 85 个真休止字形保持命中，11 条无支持候选不再作为确定休止；不按阈值误删真字形。"),
    (58, "P1", "v12 raw / 三连音", "raw tupletNum 漏 2/20 真数字、7 条假；tuplet_3 混杂不能当组范围。", "20 个独立三连音数字逐项识别正确且假候选清除；组归属/比例/onset/duration 只按可证证据输出，不以杂框猜三连音范围。"),
    (59, "P1", "v12 raw / 弧线", "raw curve 92 框只 69 条命中，75 条实心新月弧漏 6；单类不能分 tie/slur。", "同 75 弧真值复核，误报不再作确定弧且真弧覆盖改善；tie/slur 须有独立语义证据，不用单类别或猜测代替。"),
    (61, "P1", "v12 raw / 符干归属", "列式符干归属把跨列共享符干的邻二度头误判成无符干，x 聚类列不等于节奏槽。", "对 p004-s03-m02 等共享符干位置，三个共享头都取得正确八分节奏；修正归属模型且不以 x 列数替代 onset 列。"),
    (62, "P1", "v12 raw / 同位置双声部", "两处同位置上下叠印音头被去重；一八分一十六分不能压成一个头一个值。", "两个叠印位置都保留两个可分别归属的事件/时值/符干证据，不擅自指定唯一 voice；全册 1109 次绘制不再被静默压成 1107 个单值。"),
    (63, "P1", "v12 raw / note 行对账", "raw note 只一一覆盖 1095/1107 个位置：12 个单值位置缺行，另有 10 条无位置行。", "以 1107 位置为标尺重评，12 个漏位与 10 个多余行逐条归因并处理；17 grace 与 2 叠印另列，不能牺牲独立真值对齐。"),
    (64, "P1", "v12 raw / 叠印声部", "两处同位置叠印被 raw 压成单个 note_16th、stem_dir=both、voice_slot=1，无法承载两个时值。", "两处叠印在 raw/LineResult 中都保留两个声部事件或明确未决，不能再以单一 note_16th 和单 voice 覆盖；与 D-062 联合防止下游再次合并。"),
    (65, "P1", "v12 raw / 休止语义", "4 个块状字形被高置信标为 mRest_measure，但其小节另有普通音符，不是全小节休止。", "四处的全休止语义撤回或降为明确未决，不将块状字形直接写 mRest_measure；一钩/两钩 81 条既有正确匹配不回归。"),
    (66, "P1", "v12 raw / 符尾", "raw flag 35 行只有 17 行有独立符尾字形支持；18 条无支持且 12 条置信度 ≥0.9。", "17 个真符尾全部保留，18 个无字形支持候选不再作确定 flag；高置信误检也清除，不靠简单提高门槛丢掉真符尾。"),
    (67, "P1", "v12 raw / 符梁", "raw beam 219 行含 13 个已覆盖组件上的重复/局部层候选，不能直接当组件或梁层数。", "206 个独立 beam_components 完整保留，13 个重复碎片不再独立计数或当梁层；重评后 raw 与组件/层数口径明确。"),
    (68, "P1", "v12 raw / 拍号", "raw meterSig 多出 2 条无独立印刷数字对支持的 3/4、4/4。", "同六页只保留两个真实 3/8 对的支持证据；无印刷依据的 3/4、4/4 不再作为确定拍号，其他 31 系统不造值。"),
    (69, "P1", "v12 raw / 拍号框", "两个真 3/8 raw 框只覆盖局部，p002-s01 的 8 原点在框外 0.14pt。", "真实拍号框完整包含分子和分母字形；以独立字形真值核对覆盖，不把一个局部数字框当整体拍号框。"),
    (70, "P1", "v12 raw / 调号计数", "p002-s04 的 ##n 槽把 2 个有效升号报成 keySig_3s；38 组中只此 1 组计数错。", "38 组调号逐组对照独立字形与有效变音，##n 不得报 3 个升号；其余正确组保持且不改变其语义。"),
    (71, "P1", "v12 raw / 调号位置", "raw 不区分 35 个系统首调号和 3 个末尾 courtesy，直接当行首调号会重复/误用。", "3 个末尾预告组与 35 个系统首组被正确区分；LineAttributes 只采用当前系统行首调号，预告组不触发错误变更。"),
    (72, "P1", "v12 raw / 调号框", "raw keySig 框平均只覆盖真字形组局部，p006-s07 第一 sharp 原点在框外。", "调号框覆盖整组实际字形并逐组核对；不能把局部框当完整调号组来源几何。"),
    (73, "P1", "v12 raw / 八度记号", "23 条 raw octave_8a 实际全是柱标虚线误报，六页无 8va/8vb 文本支持。", "同 24 条柱标真值下，柱标虚线不再被报为 octave_8a，音高不被错误移八度；显式 octave 记号仍按真实证据保留。"),
    (74, "P1", "v12 raw / 柱标检测", "24 条柱标中有 1 条 II 全无 raw 框，且旧错误类不能承载柱标语义。", "24 条柱标都有正确类别、位置和范围证据；p005-s05 的 II 不再漏，单钩 spanEnd 不算已检测柱标。"),
    (75, "P1", "v12 raw / 括号端点", "spanEnd_* 混柱标、三连音、volta 三类父对象且无父关联，框常只盖钩的一部分。", "端点若输出须带正确父对象/类型和完整范围；不能由孤立 spanEnd_* 猜柱标、三连音、反复路径或括号范围。"),
    (76, "P1", "v12 raw / 演奏法", "4 条 artic_stacciss 实为印刷数字 1，4/4 误类。", "同六页数字 1 不再被当 staccatissimo；该四框不再贡献奏法语义，真 staccatissimo 有独立证据才输出。"),
    (77, "P1", "v12 raw / 演奏法", "唯一 artic_ten 是 7.63pt 斜线，不是水平 tenuto。", "该斜线不再输出为确定 tenuto；tenuto 需水平线或独立真字形证据，避免把演奏法写给错误音。"),
    (78, "P1", "v12 raw / 延音/演奏法", "唯一 fermata 框是圈 4 指法标注，不是 fermata 弧。", "圈数字标注不再被当 fermata；全六页无真 fermata 证据时不输出确定 fermata，并保留独立判断依据。"),
    (79, "P1", "v12 raw / 变音号", "raw accid_flat 5/5 都是数字/弧线误报；六页真 flat 字形为 0（15 个是 aring）。", "5 条假 flat 全部清除，不再作为降号或指法语义；按 D-086 勘误不虚构真 flat 召回指标。"),
    (80, "P1", "v12 raw / 变音号", "raw accid_dsharp 只命中 1/7 个真 x 形重升，另有 2 条数字/短斜线假报。", "7 个真实双重升号全部有正确类别，2 条假报到纯数字/斜线的候选清除；不推作用域。"),
    (81, "P1", "v12 raw / 变音号", "raw accid_sharp 41/41 真但多 7 条数字区域假候选。", "41 个真升号全保留，7 条印刷数字区域误报清除；假阳性不再进入音高/指法语义。"),
    (82, "P1", "v12 raw / 变音号", "raw accid_natural 8 条真外有 1 条只框印刷数字 4 的假报。", "8 个真还原号完整保留，数字 4 的假报清除；数字不得被当 natural 或已识别指法。"),
    (83, "P1", "v12 raw / 小节框", "raw measure 总数 151 与真值巧合相等，但 21 个真小节完全无框、主框几何质量差。", "151 个真实小节边界逐一定位；不得有真小节无框，也不得用数量巧合掩盖边界误差；主框覆盖真实小节且量化误差。"),
    (84, "P1", "v12 raw / 小节框", "raw measure 含 9 个越界空框、12 个重复碎片，71 框跨多个真区间且部分边误差巨大。", "9 空框与 12 重复碎片不再作真实小节，71 个跨区间框修正；逐小节区间一致性回归，不能用总数相同宣称通过。"),
    (97, "P1", "产品识别 / 失败回执", "真实失败页直接露 INFERENCE_FAILED、Python traceback 与本机绝对路径，隐私和可读性差。", "同失败路径的真实入口截图/无障碍文本不再含内部异常、traceback、绝对路径或协议码；有白话原因与可操作重试/返回，并覆盖单页与队列。"),
    (96, "P1", "产品看谱 / 指法生成", "真实识别稿保存重开后 2 个音无指法（三页整本 6 个），部分音符不可按指法弹。", "真实单页与整本复现样本的所有有音高音符取得有效弦品/指法，或对确实不可解音给出符合契约的明确处理；不能靠隐藏提示或把跳过算对。"),
    (99, "P2", "产品原谱阅读 / 重试", "原文件恢复后同一失败页点重试仍用旧字节失败，必须返回重开。", "同 AP05 注入：恢复原字节后不离开失败页点重试即恢复正确页数与可读内容；原始字节与失败卡回归通过。"),
    (104, "P2", "产品曲库 / 冷启动", "有 51 本真实谱时冷启动先显虚假「还没有指法谱」约 6 秒；原样 A/B 用例因它失败。", "同一 51 本真实基线冷启动，加载完成前不出现误导空态（显示真实加载态或延迟空态）；首卡出现后 A/B 原样用例通过，无数据丢失。"),
    (103, "P2", "产品关于与许可 / 文案", "关于页仍把已退出 DeepSeek Flash 云端模型写成当前识谱模型，还称可接其他兼容模型。", "真实关于与许可页只陈述当前 v12 本地检测器、实际运行方式与真实许可/权重信息；不得把旧模型写为默认或可配置；版本仍可读，不改真实许可。"),
    (101, "P3", "产品看谱 / 自动翻页倒计时", "自动翻页换页首帧短暂显示旧周期 0 秒，约 0.15s 后才恢复 15 秒。", "到点真实换页后首次可读文本即属于新页的新周期，不再出现旧 0 秒；连续多页与末页停仍正确。"),
    (102, "P3", "产品曲库 / 删除反馈", "确认删除生成指法谱后卡片仍留 6–7 秒才消失，3 秒截图仍见双卡；最终清理正确。", "同一删除流程确认后立即撤卡或有明确处理中反馈；3 秒快照不再同时列出已删除卡；原谱保留与全部清理/重开结果不回归。"),
    (105, "P3", "产品原谱整理 / 新识别回执", "当前新识别失败队列被成功回执称为旧识别队列任务；失败说明还写旧识别不会兜底。", "同 E-05 真界面复现：当前入口新建任务失败后整理保存，回执只描述当前新识别队列且无旧识别误称/内部回退说明；失败说明为白话，功能成功仍保留。"),
    (92, "P1", "工程门禁 / 冻结 Score schema", "score.schema.json 引用不存在的 $defs/pitch_step，带和弦 Score 无法严格验证。", "修复冻结 schema 的本地引用或定义（走批准流程）；含合法 harmonies 的候选通过 Draft 2020-12 严格验证，既有最小/全字段候选不回归。"),
    (88, "P1", "识别证据 runner / 来源绑定", "RecognitionBookRunner 只校页索引/页 id 一部分，10 个合成负例仍被判 allCompleted 或续用。", "同 v51 17 例矩阵重跑，N04–N11、N15、N16 对应身份/哈希/预处理错位均被拒绝且不得记完成；基线正例通过，不改测试期望。"),
    (95, "P1", "S1 manifest / 页 finalizer", "S1 内存 manifest 全精度与规范 JSON 六位小数不等，直接交 finalizer 会被 manifest_mismatch 拒绝。", "对真实倾斜/高精度页证明 typed manifest 与规范编码读回逐值/逐字节相等或由边界统一规范；finalizer 接受真实的规范配对，负例仍拒绝。"),
    (93, "P1", "识别证据 / 持久化来源", "产品 MusicXML 回读丢 OMR 来源/原图资产/修订历史，不能充当整谱 S5 来源证据。", "持久化回读保留或显式重接原始 OMR 来源、原图资产及修订证据；不得把 IMPORT 静默改标 OMR，凭据不完整时下游仍拒绝。"),
    (94, "P1", "产品识别 / 多页 PDF 页资产", "多页 PDF 每页 RawAsset 都用整份 PDF 哈希配页宽高当页资产，哈希不证明页图。", "多页 PDF 每页资产哈希来自该页真实栅格字节并与分解后资产一一验证；整份 PDF 哈希不再用于页哈希，宽高与页图一致。"),
    (85, "P2", "工程门禁 / G0 规模统计", "G0 的 DATA_GLOB 双反斜杠导致数据文件未从代码行数排除，纯文档/数据提交误报改动过大。", "修正 G0 规则并用含 .schema.json/证据数据的纯文档提交回归，数据行被正确豁免；真实代码超限仍被拦。"),
    (87, "P2", "工程门禁 / 角色写权", "tools/local-pitch-detector 无任何角色写权，A6 G0 对该目录判越界。", "由 A0 更新所有权表把该现有目录明确归给合适角色；同 v45 提交在对应单角色 G0 下不再因未认领目录失败，其他边界仍生效。"),
    (89, "P2", "识别证据 JSON / 编码稳定性", "correction before/after 的 Map 插入顺序不同导致语义相等证据编码字节/SHA 不同。", "对 Map 键做确定规范的稳定编码；不同插入顺序但 equals=true 的 DTO 产出相同字节/哈希，并保留字段内容与旧有效路径回归。"),
    (90, "P2", "工程门禁 / KMP commonTest", "旧测试使用 JVM-only String.format，iosSimulatorArm64 commonTest 编译失败，三端测试不能全跑。", "去除测试的 JVM-only 用法或提供可移植写法；iOS simulator/arm64 测试目标编译并实际执行，JVM 测试不回归，不删测试蒙混。"),
]

ARCHIVE = {
    11: "旧开源 homr 识别路线已停用并从产品入口移除；只在旧质量证据可复现，不排当前产品修复。",
    12: "旧 homr 跨页拍号上下文路线；当前识别入口不调用，历史证据。",
    13: "旧 homr 识别过检/节奏/关系；当前产品不是该引擎，旧数字不能当本轮 UI/硬指标成绩。",
    14: "旧《Un Sueño》真值的连音 lint；属历史真值治理，不是当前产品缺陷。",
    15: "旧 homr 真值链求解失败；当前本地识别替代后未复现为产品缺陷，保留历史证据。",
    17: "旧 homr 在 App 的 TAB 跳过/八度写死；homr 已移除，不再修该引擎。",
    18: "旧 homr autoRepair 默认偏离官方；随旧引擎停用，不再调其参数。",
    19: "旧 homr keepDuplicatePitchNotes 开关；随旧引擎停用。",
    20: "旧 homr normalizeClefOctaves 写死；随旧引擎停用。",
    21: "旧 homr Kotlin 移植与官方 CPU 数值不齐；旧研究证据，不是当前 v12 检测器成绩。",
    22: "旧 homr 官方 CoreML/CPU 参考不固定；随旧路线停用，历史评测说明保留。",
    28: "旧 core/llmomr 的拍号属性合并缺陷；旧 LLM 识谱入口已删除、路线停止，非当前产品调用。",
    29: "旧 LLM validatePage 去重漏 voice；旧引擎路线，归档不改历史实现。",
    30: "旧 LLM UNCERTAIN 阻塞与继承；旧引擎路线已停止。",
    31: "旧 LLM 高推理一次性生成/测量替代的观察证据；路线已换，历史分析保留。",
    32: "旧 JVM 模型传输 temperature=0 未发送；旧 LLM 研究工具，不再是产品通路。",
    33: "旧 LLM bbox/裁图错切与图片角色；旧引擎路线已停止。",
    34: "旧 LLM 未重列 uncertainty 视作解决；旧引擎路线已停止。",
    35: "旧《Un Sueño》p04/p05 页界；P-03 A 已接受物理页界、旧真值不再作评分基准，规范重建另案，不排产品修复。",
    37: "旧真值 p05 m76 小号倚音字形争议，需人工复核且不得暗改期望；不是当前产品行为缺陷。",
    40: "旧《Un Sueño》p10 页表；P-03 A 已接受物理 12 小节、旧真值停用，规范重建另案。",
    42: "旧 v2 观察原型经 D-041 修复后暴露的 raw flat 误读；原路线已停止，留档不改原型。",
    43: "旧 v2.1 整行 LLM 探针质量/速度未达里程碑；路线已被 M1–M5 替代，作为停止依据保留。",
    44: "旧 v2.1 S3 冻结契约缺少可观察字段；校核旧路线已停，不改冻结契约或不宣称覆盖。",
    45: "旧 V21-202 证据 model_id 元数据不一致；历史证据不改写，不据此推断新识别模型。",
    46: "旧 recognition-cli prepare 600dpi 紧密排版拒收；属旧 CLI 研究入口，当前封存 App 路径未复现，留作输入泛化风险。",
    48: "旧 CLI PDFBox 对 JBIG2 扫描页渲染全白；研究 CLI 依赖缺口，不是当前 App 解码失败证据。",
    49: "旧 S1 CLI 对真实扫描混排页严重漏切系统；旧研究入口，当前产品路径未复现，保留作召回风险。",
    51: "旧 v2.1 S3 规则接入评审：占位 LineResult 让规则空转；旧校核路线停止，不改规则或验证器。",
    52: "旧 v2.1 S4 接入评审：红点折叠/整行裁图/缺 manifest；旧路线停止，不接该 S4。",
    60: "v23 弧真值 start_pt/end_pt 的元数据错误已由 v24 另存 tips_pt 补证；历史 JSON 不改，无产品缺陷。",
    86: "v34/v38 aring/flat 真值元数据误计已由 v39 勘误纠正；历史 JSON 保留，无产品代码需修。",
    91: "历史提交 a0e7a432 混角色/超规模 G0；不重写历史，后续按角色拆分小提交，非当前产品缺陷。",
}


def split_row(line: str) -> list[str]:
    # Backslash escapes a literal pipe inside a Markdown data cell.
    cells = re.split(r"(?<!\\)\|", line.strip())[1:-1]
    return [c.strip() for c in cells]


def main() -> None:
    raw_rows = [l for l in LEDGER.read_text(encoding="utf-8").splitlines() if re.match(r"^\| D-\d{3} ", l)]
    parsed = {}
    for line in raw_rows:
        cells = split_row(line)
        assert len(cells) == 7, (line[:80], len(cells))
        did = int(cells[0][2:])
        assert did not in parsed
        parsed[did] = {
            "id": f"D-{did:03d}",
            "date": cells[1],
            "source": cells[2],
            "title": cells[3],
            "phenomenon": cells[4],
            "evidence": cells[5],
            "ledger_status": cells[6],
        }
    all_ids = set(range(1, 107))
    assert set(parsed) == all_ids, sorted(all_ids - set(parsed))
    q_ids = [q[0] for q in QUEUE]
    assert len(q_ids) == len(set(q_ids))
    assert set(CLOSED).isdisjoint(q_ids) and set(ARCHIVE).isdisjoint(q_ids)
    assert set(CLOSED) | set(q_ids) | set(ARCHIVE) == all_ids
    assert not (set(CLOSED) & set(ARCHIVE))

    entries = []
    for did in sorted(parsed):
        rec = parsed[did]
        if did in CLOSED:
            rec.update({"class": "closed", "priority": None, "queue_position": None, "disposition": CLOSED[did]})
        elif did in ARCHIVE:
            rec.update({"class": "archive", "priority": None, "queue_position": None, "disposition": ARCHIVE[did]})
        else:
            q = next(item for item in QUEUE if item[0] == did)
            rec.update({
                "class": "queue",
                "priority": q[1],
                "owner": q[2],
                "impact": q[3],
                "acceptance": q[4],
                "disposition": "进入公开修复队列，按验收通过才关闭",
                "queue_position": q_ids.index(did) + 1,
            })
        entries.append(rec)

    counts = Counter(e["class"] for e in entries)
    data = {
        "schema_version": "refinement-registry/1.0",
        "date": "2026-12-23",
        "basis": "docs/recognition-v2.1/REFINEMENT-PLAN.md step 2-3",
        "ledger": "docs/DEFECTS.md",
        "frozen_product_commit": "a8c42d864cc60245f646d8a7535b6906df85548b",
        "counts": {"total": len(entries), **counts},
        "first_queue_item": "D-098",
        "entries": entries,
    }
    OUT_JSON.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    lines = [
        "# 识别精修 · 缺陷登记册与公开修复队列（精修 0）",
        "",
        "> 日期：2026-12-23。依据：[识别精修计划](REFINEMENT-PLAN.md) §1 第 2–3 步。",
        "> 本册只做审计后的现态归类、定级、定验收并排队；**本轮不改产品源码、模型、阈值或期望，不开始修复**。",
        "",
        "## 1. 口径与总数",
        "",
        f"- 唯一原始台账：[DEFECTS.md](../DEFECTS.md)。本次逐号核对 **D-001–D-106 共 106 条**，每号出现一次；D-094 曾遗失，已按 375d6256 的原行原样恢复（该文档事故本身登记为 D-106，已在造册中恢复）。",
        f"- 分类：**已关闭 {counts['closed']} 条 / 进入修复队列 {counts['queue']} 条 / 归档不排修 {counts['archive']} 条**。三类互斥并覆盖全部 106 号；机器可读副本见 [refinement-registry.json](refinement-registry.json)。",
        "- **当前产品基线**：a8c42d86（M5 同一封存包 0.2.0 / 20261219）；从该提交到工作树的 `ios/app/src`、`tools/local-pitch-detector`、`core/recognition` 改动为空。因此审计实测的未修产品缺陷仍是当前现态，不是旧包问题。",
        "- **产品能力边界**：M5 的本地适配器自述只产出音高（LineResult 1.0）并附加变音观测（1.1），不是全字段识别；已保存稿有 38 小节/150 音/2 休止占位。认证/速度门槛远未宣布通过；登记册不把旧研究数字或占位当最终成绩。",
        "- **优先级**：P0 先解真实入口无法出谱/整本回写失败/检测器崩溃与完整记谱字段；P1 为准确率和评测可信度、输出一致性、隐私及持久化/契约；P2/P3 为其余用户影响与工程门禁。依赖/重复关系在具体验收中写明，仍按一条一卡。",
        "",
        "## 2. 公开修复队列（先修 #1；一次只领一条）",
        "",
        "| 顺序 | 缺陷 | 优先级 | 归属 / 影响 | 验收口径（通过才可标 done） |",
        "|---:|---|---|---|---|",
    ]
    for i, (did, pr, owner, impact, acc) in enumerate(QUEUE, 1):
        lines.append(f"| {i} | D-{did:03d} | {pr} | {owner}：{impact} | {acc} |")
    lines += [
        "",
        "队列规则：仅当前第 1 条可标 `running`；本条在真实包/真实入口/原复现路径验收通过并留 before/after 证据后才 `done`，随后才把下一条标 `running`。修复中新问题先登记，挡当前条的并入当前条，独立的紧接当前条后；不得跳号跳条。",
        "",
        f"## 3. 已关闭（{counts['closed']} 条）",
        "",
        "| 缺陷 | 关闭依据（历史验收/决策） |",
        "|---|---|",
    ]
    for did in sorted(CLOSED):
        lines.append(f"| D-{did:03d} | {CLOSED[did]} |")
    lines += [
        "",
        "说明：D-023 是路线决定关闭，D-036 是版本化对照真值订正，D-106 是本次造册的记录恢复；其余为 R177–R186 的真界面修复验收或 R213/P-04 的专项处理。关闭只对被检验范围有效，不冒充整个产品通过。",
        "",
        "## 4. 归档不排修（33 条）",
        "",
        "| 缺陷 | 处置与不排修理由 |",
        "|---|---|",
    ]
    for did in sorted(ARCHIVE):
        lines.append(f"| D-{did:03d} | {ARCHIVE[did]} |")
    lines += [
        "",
        "归档不等于「已修」。这些条目是已停止的 homr / 旧 LLM / v2.1 S3–S4 / 旧研究证据或历史评测争议；保留编号、证据和限制，不作为当前产品的修复任务，不拿它们冒充已通过。若当前产品最终实测复现其中某项，再以新证据决定是否改派入队。",
        "",
        "## 5. 本轮核对与下一轮",
        "",
        "- 本轮只做：恢复 D-094、登记 D-106、逐条造册、排 54 项公开队列，并把队列落到 DSH 任务看板与侧栏；未改产品、模型、阈值、真值，未开始修复。",
        "- 硬指标未通过：G-A 严格 >99% 与 G-B 最慢 ≤10.0 秒都还没有同一最终包的完整实测，不能写达标。当前首要阻塞是真实样本识别失败（D-098/D-100）与只产音高/缺完整记谱字段（D-053）。",
        "- **下一轮计划项**：只启动队列第 1 张 **D-098**：按原复现真实两页 PDF 走新识别入口，查根因、修当前条、用真实包验收；通过前不开始 #2。",
        "- 复核：`evidence/refinement-0-2026-12-23/README.md` 与 `audit_registry.py` 的可复跑输出。",
    ]
    OUT_MD.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(json.dumps({"counts": data["counts"], "first": "D-098", "json": str(OUT_JSON), "md": str(OUT_MD)}, ensure_ascii=False))


if __name__ == "__main__":
    main()
