# 第一次统一审计 · 第 21 段 A-P18 曲目单（2026-12-23）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P18「曲目单」**：全空首页 → 新建空单/空详情/分层返回 → 从指法谱与原谱长按加入 → 空名/同名拒绝 → 建单与加入已有单 → 混合详情计数、各自打开并回原单 → 调序/杀进程重开 → 移除再加、追加顺序 → 从曲库删除后成员清理/重开为空。只检查、留证据、登记缺陷，不改产品源码，不评分识别准确率或速度。

## 1. 环境与输入

- **被测包**：M5 封存同一 `ios/build/GuitarScore-debug.app`（版本 `0.2.0 (20261219)`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码、模型或阈值。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP18`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `5EFE6BE3-8317-498E-BCE4-4D8086E4B7C4`，竖屏浅色）。见 [device-and-app.txt](artifacts/device-and-app.txt)。
- **起点**：A 前从只读 51 本真实基线 `/private/tmp/r202-start` 硬恢复 `Documents` 与偏好。基线 `Documents` 364 文件 = 51 原谱 PDF、51 本整本稿、219 份校对页、219 条链接、309 个 Library 文件；偏好 plist 字节 1,414、SHA-256 `31aca3f70e26d94308304e2d0b5ff4d425da91e7e82eae7d2e15f73d8c7e1e49`。见 [baseline-and-seed.txt](artifacts/baseline-and-seed.txt)、[preferences-before.txt](artifacts/preferences-before.txt)。
- **两段关系**：测试沿用 R174/R202 的 A→B 连续状态；**只在 A 前硬恢复一次，B 接 A 落盘继续，B 前不重置**。另从保存的 after-A 偏好快照恢复同一前置状态，完整复跑 B 一次。A/B 均只传 `--skip-guide`。
- **脚本适配**：沿用 R174/R202 的操作步骤与原断言，仅做当前审计环境适配：搜索框改为真实 `textViews` 焦点；重开曲目单首页时等待目标卡片实际出现；删除后以有界等待验证“最终消失”而不是固定 3 秒瞬间；添加长列表弹窗 `app.swipeUp()` 后先用受控慢拖停稳惯性再点。未改产品或期望。测试工程与审计代码见 [test/](test/)（不入产品包）。

## 2. 结果

### 2.1 A · 全空入口、新建/加入、混合详情、打开回原单、调序与重开（147.527 秒，30 张）

- 曲库搜「爱的罗曼史」实读两张卡 `爱的罗曼史, 未知作曲家` / `爱的罗曼史, 3 页`；点 `曲目单` 进入全空态 `还没有曲目单`、帮助文案 `把手头要练或要演出的曲子排成一单…` 和 `新建曲目单`（[全空首页](screens/ap18-02-empty-setlists.png)）。
- 首页 `新建曲目单` → 空名 `创建` 前输入 `空单检查` → 空详情 `这一单还没有曲谱`、`点上面的「添加曲谱」…` → `返回曲目单` 回首页 → `返回曲库` 回曲库；分层返回通过（[空详情](screens/ap18-03-empty-detail.png)）。
- 长按指法谱 → 菜单 `加入曲目单…` → 目标写明 `把《爱的罗曼史》排进一张曲目单`；空名称建单+加入被 `请填写名称` 拦截（[空名错误](screens/ap18-07-empty-name-error.png)），填 `晨间练习` 后 `创建并加入`，回执 `已新建「晨间练习」并加入《爱的罗曼史》`。
- 长按原谱 → 同样新建 `晨间练习` 被 `已经有同名的曲目单` 拦截（[同名错误](screens/ap18-11-duplicate-name-error.png)）；清空名称改 `周末演出` 后建单+加入，回执 `已新建「周末演出」并加入《爱的罗曼史》`。
- 再长按指法谱，加入已有单对话框显示 `加入「空单检查」（0 首）`、`晨间练习，已加入（1 首）`、`加入「周末演出」（1 首）`；选周末 → `已加入「周末演出」`。回曲目单首页：`空单检查 / 还没有曲谱`、`晨间练习 / 1 首`、`周末演出 / 2 首`（[三单计数](screens/ap18-16-home-three-lists-counts.png)）。
- 周末详情初始成员逐行读为 `["1, 爱的罗曼史, 原谱 · 3 页", "2, 爱的罗曼史, 未知作曲家"]`，混合类型按 `原谱 · 3 页` / `未知作曲家` 区分（[混合详情](screens/ap18-17-mixed-detail.png)）。
- 从详情打开原谱：进入 `原谱页面`，点中间唤出控件、`返回` 回同一 `周末演出` 详情，成员逐行值与打开前完全相同（[原谱从详情打开](screens/ap18-18-original-opened-from-detail.png)）。再从同一单打开指法谱：唤出读谱控件实读 `第 5 / 11 页`，`返回` 仍回同一详情、成员不变（[指法谱读谱](screens/ap18-21-score-reader-from-detail.png)）。
- 详情 `调整顺序`：两行都有上/下移控件，第一行 `下移《爱的罗曼史》` 可点、最后一行下移禁用；下移第一行后 `完成`，成员实读 `["1, 爱的罗曼史, 未知作曲家", "2, 爱的罗曼史, 原谱 · 3 页"]`（[调序后](screens/ap18-25-reordered-detail.png)）。
- 杀进程普通重开：首页 `晨间练习 1 首`、`周末演出 2 首` 仍在；进周末详情成员与刚才调序结果逐行相同；截图 `25` 与重开后 `27` 整屏同哈希（[重开后同序](screens/ap18-27-reordered-detail-after-relaunch.png)）。
- 宿主实读：A 后 `Documents` 仍 364 文件，偏好 `com.guitarscore.setlists` 解码为 `空单检查=[]`、`晨间练习=[mx-book-cae87de2864ec2ba]`、`周末演出=[mx-book-cae87de2864ec2ba, original:cae87de2864ec2ba]`，与界面顺序一致；偏好 SHA-256 `8bb61710…`（[host-after-A.txt](logs/host-after-A.txt)）。

### 2.2 B · 移除再加、追加顺序、删除生成谱/原谱与曲目单清理（121.661 秒，15 张）

- 接 A 已落盘状态启动，周末成员实读 `["1, 爱的罗曼史, 未知作曲家", "2, 爱的罗曼史, 原谱 · 3 页"]`。`调整顺序` 中移除第一行指法谱，剩 `原谱 · 3 页` 一行、计数 `1 首`；`完成` 后成员 `["1, 爱的罗曼史, 原谱 · 3 页"]`（[移除指法谱后](screens/ap18-29-detail-one-original-after-remove.png)）。
- 点 `添加曲谱`：已被移出的指法谱可再次添加，原谱行显示 `已添加`；51 本长列表滚动到目标后点 `添加《爱的罗曼史》…`，计数回 `2 首`，`完成` 后成员 `["1, 爱的罗曼史, 原谱 · 3 页", "2, 爱的罗曼史, 未知作曲家"]`——原谱保持第一，重加指法谱追加末尾（[重加后详情](screens/ap18-32-after-readd-detail.png)）。杀进程重开，成员与刚才逐行相同，截图 `32` 与重开后 `33` 整屏同哈希。
- 返回曲库，长按指法谱 `删除`：确认弹窗标题 `删除这首指法谱？`，说明含 `及其批注；原谱不受影响。`（[确认文案](screens/ap18-delete-score-confirm.png)）。确认后约 **6.10 秒**指法谱卡从无障碍树撤下，曲库仅剩原谱卡（[删除生成谱后曲库](screens/ap18-34-library-after-score-deleted.png)）；随后首页 `晨间练习 / 还没有曲谱`、`周末演出 / 1 首`；从周末详情只余 `原谱 · 3 页`，指法谱成员被清掉而原谱保留（[原谱仍在周末](screens/ap18-36-weekend-original-survives-score-delete.png)）。
- 再长按原谱 `删除`：标题 `删除这份原谱？`，说明含 `已生成的指法谱保留`（[确认文案](screens/ap18-delete-original-confirm.png)）。原谱卡约 0.01 秒撤下；三张曲目单全成为 `还没有曲谱`（[两单清理后首页](screens/ap18-38-home-after-both-deleted.png)），周末详情 `这一单还没有曲谱`，杀进程重开后三单仍为空；`38` 与重开后 `40` 整屏同哈希。
- 宿主实读：B 后 `Documents` 357 文件（少 7 个：整本 `.musicxml`、3 份 `rqp-*.musicxml`、原谱 PDF、它在 `AudioTracks` 的音频、`Library/Cache` 的指法缓存；`Originals/.links.tsv` 按预期改变），`GSSL1` 三条成员全 `-`，`GSP1`/`GSR1` 为空，偏好 SHA-256 `21383c12…`（[host-after-B.txt](logs/host-after-B.txt)）。
- **B 复跑**：从保存的 after-A 偏好快照恢复（`8bb61710…`）并保持 51 本基线文档，完整重跑 B：**127.551 秒、0 失败**，追加顺序与删除清理再次通过；确认删除生成谱后卡片消失测得 **7.01 秒**（[ap18-B-rerun.log](logs/ap18-B-rerun.log)）。两次独立测量见下一条缺陷。

### 2.3 新登记 D-102（低，未修）

- **产品曲库 · 删除生成的指法谱后卡片延迟约 6–7 秒才消失**：确认删除后固定 3 秒时截图仍同时显示指法谱卡与原谱卡（[3 秒时仍见双卡](screens/ap18-d102-delete-score-still-visible-at-3s.png)；该截图来自同一测试在等待适配前的独立失败运行）；B 首跑确认后 **6.10 秒**指法谱卡才从无障碍树消失，从 after-A 快照复跑 B 为 **7.01 秒**，两次 B 功能均 0 失败。随后曲目单成员/计数、`Documents` 派生文件、偏好清理均正确，无数据丢失；原谱删除约 0.01 秒。无明确删除时限，按低优先级响应/反馈问题登记，不阻断 A-P18 功能；未查根因、未修。详见 [DEFECTS.md](../../../../DEFECTS.md) D-102。
- 既有 D-096–D-101 本段不重测，保持未修。

## 3. 计数与测试脚本说明

| XCUITest | 结果 | 实测秒 | 截图 | 覆盖 |
|---|---|---:|---:|---|
| `R233AP18AuditTests/testAP18A_CreateLongPressOpenReorderPersist` | 通过 | 147.527 | 30 | 全空首页→新建空单/空详情/分层返回；指法谱与原谱长按加入、空名/同名拦截、改名/加入已有单、三单计数；混合详情两种成员分别打开均回原单；调序、杀进程重开仍同序 |
| `R233AP18AuditTests/testAP18B_RemoveReaddAndDeletionCleanup` | 通过 | 121.661 | 15 | 接 A：单内移除→长列表再加回末尾→重开仍同序；删指法谱清成员/清单但保原谱；删原谱清剩余成员并保生成谱；空单重开仍空；记录 D-102 删除延迟 |

- **最终约定运行 A+B：269.188 秒、0 失败、45 张测试截图（42 个不同 SHA-256，全 2064×2752）**；另有 1 张 D-102 的 3 秒诊断截图（不计入测试 45 张）。截图同哈希组：`17=20=22`（混合详情=原谱返回=指法谱返回）、`38=40`（两单清空=重开仍空）；其余不同。
- 原始日志：[A](logs/ap18-A.log)、[B](logs/ap18-B.log)、[B 复跑](logs/ap18-B-rerun.log)；值见 [observed-values.txt](artifacts/observed-values.txt)；逐例与机器摘要见 [summary.json](summary.json)；散列见 [SHA256SUMS](SHA256SUMS)。
- **测试等待适配的透明记录**：首轮 A 在杀进程重开后立刻读标签，卡片尚未挂入无障碍树而断言失败（[ap18-A-initial-harness-race.log](logs/ap18-A-initial-harness-race.log)）；首轮 B 在 `swipeUp` 惯性中紧接 tap 被当作停滚（[ap18-B-initial-harness-inertia.log](logs/ap18-B-initial-harness-inertia.log)）；再一轮 B 在固定 3 秒时读到已删除但尚未撤下的卡，这是上条 D-102 的实际延迟（[ap18-B-initial-harness-delete-latency.log](logs/ap18-B-initial-harness-delete-latency.log)）。只调整测试等待/停稳后，所有原断言均通过；前两项是自动化时序，未登记为产品问题，第三项已登记 D-102。

## 4. 边界

- 只在浅色竖屏 iPad Pro 13-inch (M5) 模拟器上审；未在真机验证触控或性能。本段不验证识别准确率/耗时，不宣称两项硬指标达成。
- 曲目单数据、混合成员打开与回原单、删除后的成员/文件清理均以本机真实 51 本作输入；不构造空库或假书籍。没有覆盖「同名但大小写/空白不同」等历史清单之外的新增输入；沿用的是已冻结的曲目单范围。
- D-102 的 6.10/7.01 秒是 XCUITest 确认后轮询无障碍树测得，含自动化/模拟器开销；只能说明本轮可见延迟及两次可复现，未定位根因，也未声称已经定位为性能缺陷根因。

## 5. 最终基线恢复

- 复跑 B 后宿主再次对账：`Documents` 357 文件，`GSSL1` 三单仍在且全空、`GSP1`/`GSR1` 空，偏好 SHA-256 `21383c12…`（[host-after-B-rerun.txt](logs/host-after-B-rerun.txt)）。
- 最终 `reset_seed.sh` 硬恢复后：`Documents` 364 文件 / 51 原谱 / 51 整本 / 219 页稿 / 219 链接 / 309 Library；对基线 `diff -qr` **0 行**；偏好 SHA-256 回 `31aca3f70…`；Documents 权限 755；被测 App 可执行文件 SHA-256 仍 `789b37bb…40668f`；产品源码/模型/阈值 0 改动。见 [reset-final.log](logs/reset-final.log)、[final-diff.txt](logs/final-diff.txt)、[host-verification-tail.txt](logs/host-verification-tail.txt)。

## 6. 复现

- 测试工程与只读代码：`/private/tmp/ipad-uitest-ap18`（`Tests/R233AP18AuditTests.swift`、`Host/HostApp.swift`、`project.yml`、`reset_seed.sh` 的副本见 [test/](test/)；不入产品包）。
- A 前 `/private/tmp/ipad-uitest-ap18/reset_seed.sh`；先 `xcodebuild build-for-testing -project IPadUITestAP18.xcodeproj -scheme AP18UITests -destination "id=5EFE6BE3-8317-498E-BCE4-4D8086E4B7C4" -derivedDataPath /private/tmp/gs-first-audit-ap18-derived CODE_SIGNING_ALLOWED=NO`，再 `xcodebuild test-without-building … -only-testing:AP18UITests/R233AP18AuditTests/testAP18A_CreateLongPressOpenReorderPersist`；B 不做 reset，只跑 `…/testAP18B_RemoveReaddAndDeletionCleanup`。
- B 复跑：把 A 后保存的 `after-A` 偏好 plist 放回同一数据容器 `Library/Preferences/com.guitarscore.app.plist`、保持基线 `Documents`，不再跑 A，直接运行 B。运行结果与日志显示；本段无 JVM 定向测试（只审纯 UI 曲目单链路，无算法/音频改动）。

## 7. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P18「曲目单」**。
- **完成项**：M5 同一最终包、全新 AP18 专用模拟器、51 本真实基线。A 147.527 秒、B 121.661 秒，**A+B 269.188 秒、0 失败、45 张测试截图（42 个哈希）**；B 复跑 127.551 秒 0 失败。全空首页/新建/空名同名拒绝/建单与加入已有单/三单计数/两类成员各自打开并回原单/调序/杀进程重开、移除再加并追加/重开同序/删生成谱保留原谱并清成员/删原谱清成员并保留生成谱/空单重开仍空均通过。宿主初值、A 后、B 后和最终恢复对账见上。
- **新登记的问题**：**D-102（低，未修）** 删除生成谱确认后卡片约 6–7 秒才消失；已两次实测并登记。其余 D-096–D-101 保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表进入 **A-P19「设置、帮助、关于」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
