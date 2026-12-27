# T-0507 外部验收执行单（2026-12-16，历史留档）

> **2026-12-16 16:20 用户决定：以下四项不再是阻塞或待外部资源**——① 3 位能读五线谱的测试者
> （目标用户只有用户本人，改用 iPad 自测）；② homr 法务书面确认（不存在这项：AGPL-3.0 +
> app permission 与 CC BY-SA 4.0 条款本身就是许可，按条款署名、附链接、注明修改、保留
> LICENSE-HOMR.md 与 AGPL 全文并随应用包提供即可）；③ Android 8+ 真机平板（不是阻塞，
> 以后有设备再测）；④ HarmonyOS 2–4.x 真机（不是阻塞，用户过几天买华为 13 寸平板再测）。
> 当前主线由用户本人在 iPad 上验收；本文件以下内容仅作为历史清单保留。
> 另：2026-12-16 新版校对页已改为谱面直接拖/点（旧版右侧按钮/列表操作说明过时），当前交互见
> `docs/handoff/proofreading-direct.md`。

> T-0507 已交付的识别链、校对页、iOS/Android 平台适配都在仓库里；剩下的四项**只能由外部的人、
> 设备、法务意见补齐**。本单把流程、样本、记录表和判据写成可照做的清单，不新增任何阈值。
> 工程侧的判据出处：`docs/handoff/omr-homr-plan.md`（单页约 40 音 ≤3 分钟）、
> `docs/handoff/omr-device-timing.md`（iPad M1 单页 ≤120 s）、ADR-011、`docs/handoff/mvd.md` N-24。
>
> **2026-12-16 08:18 执行状态**：N-24 的 10 张样本页已用 `devicectl device copy to` 放到这台 iPad 的
> App 容器 `Documents/n24-pages/`（Files → 我的 iPad → 吉他谱务 → n24-pages）；随后 `copy from`
> 核对 10/10 张 PNG 可读。为让「文件」App 真正列出本 App 的 Documents，本轮补了
> `LSSupportsOpeningDocumentsInPlace=true`（见 `omr-import.md` §9），重新签名安装后样本仍是
> 10/10。iPad 仍处于锁屏状态（08:15、08:17、08:18 的启动 App 均被 `Locked` 拒绝），
> 因此 Files 里的展示位置、新调号行和 N-24 真人流程都尚未在真机目视确认；解锁后从 §1 开始。
> **08:24 补**：同一 Release 构建在 iPad 模拟器上正常启动并进入校对页（64 音 / 0 错 / 0 警，
> 4961 ms，调号行可见）；模拟器「文件」App 已列出本 App 的 `n24-pages` 目录及 p01–p10 共
> 10 项（`ios-files-n24-pages-2026-12-16.png`）。真机上仍需解锁确认入口并开始 N-24。
> **09:22 复查**：iPad 仍未解锁（08:40、09:06、09:22 的 `devicectl` 启动均返回 `Locked`）。
> **15:00 补**：用户已解锁 iPad 并设为永不锁屏。用 `OMR_TEST_PAGE=... bash ios/sign_and_install.sh`
> 重新签包后真机可正常启动并识别：清晰演示页 64 音 / 0 错 / 6361 ms、真实扫描页 doc15-p0003
> 192 音 / 4 休止 / 2 错 / 0 警 / 10803 ms（截图与过程见 `omr-triplet-duration.md` §4）。
> 真机现在随时可用，N-24 只剩 3 位测试者到位；测完要重装不带 `OMR_TEST_PAGE` 的常规包
> （本批已修 `stage_resources.sh` 清掉上一次留下的测试页）。
> 给四类外部对象的邀请文案、测试者说明和法务问询已整理为 `docs/handoff/t0507-outreach.md`
> （测试者说明 `t0507-tester-instructions.md`、法务问询 `t0507-legal-inquiry.md`、
> 邀请文案 `t0507-invite-messages.md`）；可直接发送的 zip/PDF 路径见该文件第一节。

## 0. 清单

| 项 | 需要谁/什么 | 判据 | 产出 |
|---|---|---|---|
| ~~N-24 单页人工修正耗时~~（不再阻塞） | ~~3 位能读五线谱的人 + iPad~~ | 用户本人 iPad 自测 | §1 记录表（历史） |
| ~~Android 真机平板 OMR 耗时~~（不再阻塞） | ~~一台 Android 平板（Android 8+，建议中端）~~ | 以后有设备再测 | §2 记录表（历史） |
| 真实吉他扫描页逐音真值 | 一位古典吉他演奏者/老师 | 2–3 页逐音核对到与扫描图一致 | §3 的 corrected MusicXML |
| ~~homr 权重/训练数据法务确认~~（不存在这项） | ~~法务~~ | 按 AGPL-3.0 + app permission / CC BY-SA 4.0 条款执行 | 许可声明与全文（已在 About/许可页、LICENSE-HOMR.md、AGPL 全文） |

T-0601 鸿蒙真机验收到手后按 `docs/handoff/harmony-compat.md` §5 的流程走，不在本单重复。

---

## 1. N-24 单页人工修正耗时（三人中位数）

### 1.1 判据与计时口径

- 判据：单页约 40 音人工修正，内测 **≤6 分钟**、正式 **≤3 分钟**，取三位测试者的中位数。
- 计时口径：**从校对页出现（识别完成）到「保存到曲库」成功**。不含选图、解码、识别等待。
- 主判据：§1.2 的 10 页，**逐页**的三人中位数都 ≤ 阈值（正式 3 分钟）；同时报告 10 页总体中位数、最慢页。
- 任何一页因为当前校对页改不了的问题（例如调号/拍号/小节增删）而无法保存：单独记为缺陷，不计为通过。

### 1.2 样本：T-0008 清晰现代印刷谱 10 页

| 页 | 来源 | 音符数 |
|---|---|---:|
| p01 | sor-op60-no1-c-major | 64 |
| p02 | tarrega-lagrima-e | 70 |
| p03 | tarrega-adelita-e-minor | 84 |
| p04 | sor-b-minor-study | 89 |
| p05 | giuliani-op1-no1-c-major | 64 |
| p06 | 01-single-line-scale | 8 |
| p07 | 02-alberti-arpeggio | 8 |
| p08 | 03-dense-four-note-chords | 16 |
| p09 | 04-open-four-note-chords | 16 |
| p10 | 05-melody-and-bass | 10 |
| 合计 |  | **429**（均值 42.9、中位 40） |

- 这 10 页就是 T-0008 / `omr-clear30` 的「清晰 10 页」，均值/中位约为方案里的「单页约 40 音」。
- 本机已有 `/tmp/osmd-corpus-fixed/clear/p01.png … p10.png`（与 T-0008 的 10 页清晰语料同一批）。
  `/tmp` 被清后用 `tools/omr-corpus/README.md` 的「OSMD 语料一键步骤」重建
  （`render_osmd.js` → `build_printed_corpus.py --out /tmp/osmd-corpus-fixed`）。
- **测试包已打好在 `dist/n24/`**（`pages/` 10 张 PNG、`truth/` 10 份真值、`n24-record.csv`、`README.md`，
  约 0.8 MB；`dist/` 不入 git，重建方式同上或见 `tools/omr-corpus/README.md`）。把 `pages/` 里的 PNG 传到
  iPad 即可；`truth/` 只给组织者核对，不要给测试者看。
- 把 10 张 PNG 弄到 iPad 的「文件」App（隔空投送 / iCloud Drive / 数据线都行），**保留 `pXX.png` 文件名**；
  App 里用「识别导入 → 文件」按文件名选页。
  - 本机已完成这一步：样本在 iPad 的 `吉他谱务` App 的 `Documents/n24-pages/`，即「文件」App 的
    「我的 iPad → 吉他谱务 → n24-pages」。若从 App 的「文件」选择器看不到，再用隔空投送重传同一批
    `dist/n24/pages/pXX.png`。
- 组织者预检（**不是 N-24 证据**）：2026-12-16 08:20 用当前
  `omr-corpus homr-kotlin --guitar-8vb` 重跑 p01–p10，再跑 `score-lint check`：
  10/10 页全部 **0 错误 / 0 警告 / 0 提示**（每页 2–5 秒）。因此测试者在 App 里预计
  不需要改音即可保存。若 App 界面与 CLI 预检不一致，以 App 和真人记录为准。
- 组织者 App 内干跑（**不是 N-24 证据**）：2026-12-16 09:25–09:30 在 Android Pixel Tablet API 36
  模拟器用真实点击走 `文件选择 → 识别前检查 → 开始识别 → 校对 → 保存`，10/10 页
  **0 错 0 警 0 提**、429 音全数、全部保存成功；App 显示的识别耗时中位 5.81 s、最长 9.26 s。
  详见 [`omr-n24-app-dry-run.md`](omr-n24-app-dry-run.md)。这仍不能替代 §1 的三人 iPad 计时。
- 参考：这 10 页在 homr-kotlin 基准上音符级 429/429（F1 1.000）；但 App 校对页还带乐理校验，
  实际显示的错误/警告以界面为准。**不需要改任何音、核对后直接保存，也是 N-24 的合法结果。**

### 1.3 环境与人员

- 一台 iPad，装当前提交的 Release 签名包（`bash ios/sign_and_install.sh`），三位测试者用同一台设备。
- 测试者 3 位：都能熟练读高音谱表（吉他高八度记谱）；测试前不看 OMR 结果、不看本文件的判据数字。
- 计时员 1 位（可由组织者担任），用第二台设备的秒表；不提示、不代操作。
- 先做一次不计时的预热：用 `oldbook/p11.png`（或任意不在样本里的谱）走一遍
  「识别导入 → 开始识别 → 校对页选中音符/改音高/改时值/改拍号/改调号/转延音线 → 保存」，熟悉界面。
- 测试期间开勿扰；识别是离线的，不需要网络。

### 1.4 每人每页的流程

1. 曲库 →「识别导入」→「文件」→ 选 `pXX.png`，停在「识别前检查」页（**不计时**）。
2. 点「开始识别」；等校对页出现（右上角有 `elapsedMs`），**计时开始**。
3. 测试者对照左侧原图，把右侧识别结果/校验列表改到与谱面一致：选中音符后改音高、改时值、
   把 `SLUR_PITCH_SAME` 转延音线、采用指法候选（只按界面现有能力；改不了的问题不要硬修，记下来）。
4. 点「保存到曲库」；看到「已保存到曲库：…」的瞬间**计时结束**。若按钮因未处理 ERROR 禁用，
   先修复；修复不了才用「确认保留」（会把该问题标为已确认，**在记录里写明数量和原因**）。
5. 记录一行（§1.5）。每页每人只计一次；页序轮转——测试者 A 从 p01、B 从 p04、C 从 p07 开始，依次循环到全部 10 页。

### 1.5 记录表（原始数据，直接抄进本文件 §1.7）

```csv
page,tester,seconds,elapsed_ms,errors,warns,infos,acknowledged,saved,note
p01,A,52.5,4140,0,0,0,0,是,示例行（真实结果请替换）
```

- `seconds`：秒表读数，精确到 0.5 秒；`elapsed_ms`：校对页右上角识别耗时；
- `errors/warns/infos`：保存时「校验 X 错 · Y 警 · Z 提」；`acknowledged`：本次用过几次「确认保留」；
- `note`：任何卡住、改不了的错误、与谱面对不上的地方。

### 1.6 结果核对与汇总（由 DSH/组织者做，不用测试者做）

- 先把记录表汇总成 N-24 数字（逐页三人中位数、缺页/重复/无效用时/未保存、通过判定）：
  ```bash
  python3 tools/omr-corpus/n24_timing.py --csv dist/n24/n24-record.csv --mode formal
  # 内测口径用 --mode internal；退出码 0 = 10 页齐全且全部通过，1 = 有缺页或未通过，2 = CSV 输入有问题
  ```
- 全部会话结束后，把 iPad 解锁连 Mac，取回保存的曲谱：
  ```bash
  xcrun devicectl device copy from --device 00008103-001C38AA2223001E \
    --domain-type appDataContainer --domain-identifier com.guitarscore.app \
    --source Documents/Library --destination /tmp/ipad-library
  ```
  （日期/设备以当次为准；失败时也可从「保存到曲库」后 App 的 Library 目录另行取回。）
- 用 `tools/omr-corpus/compare.py` 对 `dist/n24/truth/p01..p10.tsv`（或 `/tmp/omr-corpus/truth`）重算 F1，确认保存的谱与真值一致；
  数据回填本文件后，由 DSH 汇总写入 T-0507 交接。

### 1.7 结果（待填）

（把 §1.5 的 CSV、逐页三人中位数、10 页总体中位数写在这里。）

---

## 2. Android 真机平板 OMR 耗时

### 2.1 需要什么

- 一台 Android 平板（minSdk 26，Android 8+；建议中端设备），开 USB 调试。
- 当前仓库只有 **debug** 签名 APK（未配置 release APK/签名；2026-12-16 实测约 279 MB，以当次构建为准；含 6 个模型与四 ABI 的 ORT）：
  ```bash
  export JAVA_HOME=$(bash _ci/jdk-home.sh)
  ./gradlew --offline :android:androidApp:assembleDebug
  ## 产物：android/app/build/outputs/apk/debug/androidApp-debug.apk
  adb install -r android/app/build/outputs/apk/debug/androidApp-debug.apk
  adb push /tmp/osmd-corpus-fixed/clear/p01.png /sdcard/Download/
  ```
- **记录构建类型**（本次只能是 debug）；若以后有 release 包，用 release 重测一遍。

### 2.2 流程

1. App →「识别导入」→「文件」→ 选 `pXX.png` →「开始识别」→ 校对页，记右上角 `elapsedMs`。
2. 每页跑 2 次：一次冷启动后的第一次、一次紧接的热态；只记识别，不做校对。
3. 同时记：设备型号、Android 版本、RAM、APK 大小、是否触发 60 s 超时、是否崩溃、有无错误弹窗。

### 2.3 记录表

```csv
page,run,elapsed_ms,timeout,crash,note
p01,cold,,否,否,
```

- 判据：App 的 60 s 超时不得触发；`elapsedMs` 如实记录。ADR-011 的 ≤120 s 是 iPad M1 的判据，
  Android 真机没有单独阈值，因此这里只报告数字与量级对照（iPad M1 清晰页 4.14 s，Pixel Tablet 模拟器 9.26 s）。
- 设备信息：型号 / Android 版本 / RAM / APK 构建类型与大小：

### 2.4 结果（待填）

---

## 3. 真实吉他扫描页逐音真值（2–3 页）

现状：`~/Downloads/曲谱` 共 25 份 PDF、1888 页，去重 23 份、1644 页，**没有任何人工真值**；
T-0008 的 10 页真实老扫描是声乐/钢琴旧版，不是吉他谱。这个缺口只能由人补。

### 3.1 选页

- 从 `~/Downloads/曲谱`（或作者手里其他清晰的吉他出版谱）挑 **2–3 页**：清晰、无手写涂改、
  阴影少、以单声部或分解和弦为主、每页不超过约 200 个音；避开封面/目录/无谱页/带 TAB 的页。
- 记录：PDF 文件名 + 页号 + 图片尺寸（`real_sweep.py` 的 summary 里有逐页尺寸与是否跑通）。
- **DSH 已预选 3 页（2026-12-16，任选 2 页；三页都做也可）**：

  | 页 ID | PDF / 页 | 标题 | 音符 | 小节 | 拍号 | 当前 OMR 草稿预检 |
  |---|---|---|---:|---|---|---|
  | doc08-p0022 | 塞戈维亚 吉他前奏曲和练习曲集 Vol.1.pdf / p22（书内 38） | Preludio n. 7 | 129 | 16 | 3/8 | 2 错（m12/m14 时值）+ 2 警（多余升号） |
  | doc15-p0003 | 泰雷加：12首练习曲.pdf / p3（书内 4） | STUDY 2. Andantino | 192 | 16 | 3/4 | 2 错（m8/m9 时值） |
  | doc15-p0011 | 泰雷加：12首练习曲.pdf / p11（书内 12） | STUDY 7 | 153 | 12 | 4/4 | 2 错（m5/m6 时值） |

  页面 PNG 与 OMR 草稿已放在本机 `dist/t0507-truth/`（`pages/`、`omr/`、待放的 `corrected/`，
  约 560 KB，不入 git）；三页均约 300 dpi 灰度、无 TAB/无手写。草稿是用当前
  `omr-corpus homr-kotlin --guitar-8vb` 生成的**非真值**，问题清单见
  `dist/t0507-truth/README.md`。核对约定见 §3.2，交回格式见 §3.3。

  **已知（2026-12-16 第 47 批后）**：`doc15-p0003` 的 2 处小节时值错与 42 个幽灵音已由
  `repairTripletMisreads` 修掉（草稿现为 16 小节 / 150 音 / 0 错 0 警）；`doc08-p0022`
  与 `doc15-p0011` 仍各有 2 处小节时值错（前者混合时值、后者是多出的 barline token 把
  一个小节切开，均已定位但未修，见 [`omr-triplet-repair.md`](omr-triplet-repair.md) §4）。
  这些来自上游 homr 模型，同页 Python 参考与 Kotlin 移植一致，不是移植 bug。核对时按扫描图
  在制谱软件里改即可；App 校对页也能把所选音时值改成三连音。

### 3.2 人工核对

- 底稿用 App 校对页结果或本机 `omr-corpus homr-kotlin` 生成的 MusicXML。
  预选页可直接用 `dist/t0507-truth/omr/<页ID>.musicxml`。
- 一位熟悉古典吉他的演奏者/老师对照扫描图**逐音**核对，整理成一份与扫描图完全一致的 MusicXML。
  可在制谱软件（如 MuseScore）里改后导出；也可在 App 校对页改音高、等音拼写、时值、
  拍号（10 个预设）、调号（15 个五度圈位置，保留当前大小调模式）、小节增删/拆分/合并、
  连音线（可新建连音；已有连音线可改击弦/勾弦/滑音）、延音线、指法/品位/右手，但 App
  **还不能直接以击弦/勾弦/滑音新建连音线**（先新建连音线再切成击弦/勾弦/滑音可行），
  特殊拍号字形（C/¢）与非 2 的幂分母也不支持；大小调模式与自定义拍号（拍数 1–32、
  分母 1/2/4/8/16/32）自 2026-12-16 起可在右栏修改（见 omr-signature-edit.md），其余
  结构问题请在制谱软件里改。
- 交付：`pXX-corrected.musicxml` + 核对者署名/日期 + 是否允许留存作测试集。
  2026-12-16 起 App 支持把结果导出成文件：校对页保存到曲库后点「导出 MusicXML」，或在
  曲库的用户曲目行点「导出」，由系统「保存到」面板存到「文件」/下载目录后发回即可
  （见 [`score-export.md`](score-export.md)；Android 模拟器已验证导出文件与曲库文件逐字节相同）。

### 3.3 交回 DSH 之后（由 DSH 做）

```bash
# 真值 TSV（与 T-0008 同口径）
omr-corpus truth --score pXX-corrected.musicxml --out truth/pXX.tsv
# 同一张扫描页跑当前识别链（与 App 同引擎），得 OMR TSV
omr-corpus homr-kotlin --page pXX.png --out omr/pXX.musicxml --tsv omr/pXX.tsv --guitar-8vb
# 造 manifest.tsv（5 列：page_id / set / source / page_path / 尺寸）后用 compare.py 出严格 F1、小节级、对齐 F1
python3 tools/omr-corpus/compare.py --corpus <语料目录> --truth truth --omr omr --out report
```

- 结果按 `docs/handoff/omr-clear30.md` 的口径报告（音符级 P/R/F1、严格小节级、对齐 F1、命中时值），
  逐页列出差异；写进 T-0507 交接。
- 限制：真值必须由人核对；不能用 OMR 自己证明自己。核对者若只抽查，报告里要写明抽查范围。

### 3.4 结果（待填）

---

## 4. homr 权重/训练数据对外分发的法务确认

工程侧已做的分析与执行口径见 `docs/handoff/omr-homr-license.md`（§1 结论、§4 执行口径），
App 的 About/许可页已按它的要求在「设置 → 关于与许可」展示声明。还差法务对两件事的确认：

1. **训练数据条款的传导风险**：homr FAQ 的训练数据含 ImageNet 预训练骨干、GrandStaff 等来源；
   模型许可（CC BY-SA 4.0）不能授予超过训练数据许可的权利，商用/正式分发前的风险判断。
2. **App Store / TestFlight 等分发渠道对 AGPL 源码提供方式的要求**：homr 派生文件保持 AGPL-3.0 +
   app permission，通过这些渠道分发时如何履行对应源码提供义务。

- 需要：律师/法务的书面回复（或邮件结论）；在得到之前不对外商用/正式分发（工程侧口径，见许可文件 §1/§4）。
- 相关材料：`docs/handoff/omr-homr-license.md`、`core/omr/LICENSE-HOMR.md`、
  `docs/handoff/omr-homr-plan.md`、模型清单（`tools/omr-corpus/fetch_homr_models.py`）、App「关于与许可」页。

### 4.1 结果（待填）

---

## 5. 回填与收口

- 人/设备/法务的结果回来后，把原始数字和结论填进本文件各节「待填」。
- DSH 把结论写进 `agents/status.yaml` 的 T-0507 记录并跑 `python3 bin/progress.py`，
  再决定 T-0507 能否从 doing 改为 done；T-0601 的鸿蒙真机流程另见 `harmony-compat.md`。
