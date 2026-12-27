# 整改 E：原乐谱库 / 只读查看 / SourceLink（2026-12-16）

> 范围：第五章 P0。独立于 `UserLibrary` 的 `Library/<score_id>.musicxml` 与
> `contracts/`；原乐谱字节只读归档，查看器不改原文件。

![乐谱页：全部 / 指法谱 / 原乐谱筛选](assets/rectification-e-home.png)

## 存储

- 新 `OriginalLibrary` + `OriginalScoreStore`（common 接口），平台实现：
  - iOS：`Documents/Originals/`
  - Android：`filesDir/Originals/`
  - JVM 测试：临时目录
- 文件名为 `<sha256 前 16 位>__<原文件名>`，id 由内容哈希生成，同一内容重复导入幂等。
- 链接表独立存 `.links.tsv`（原乐谱 id → 指法谱 score_id），实现 SourceLink；
  删除原乐谱时同步删链接。
- 不修改 `UserLibrary`、MusicXML 存根与任何 `contracts/` 类型。

## 乐谱页（原「曲库」）

- 标题改为「乐谱」；顶部新增「导入原乐谱」，复用现有文件选择器，可归档图片和 PDF。
- 顶部统计显示内置/用户/原乐谱数量；筛选条 **全部 / 指法谱 / 原乐谱**。
- 原乐谱行显示：原文件名、PDF/图片、页数、只读、是否已识别 → 指法谱；可删除。

![原乐谱筛选与行信息](assets/rectification-e-original-filter.png)

## 只读查看器

![单页原乐谱（C141 扫描图）](assets/rectification-e-viewer.png)

- 顶部：返回乐谱、原文件名、PDF/图片 · 页数 · 只读；有链接时显示
  「打开指法谱 · 标题」，否则显示「识别成指法谱」；已有链接时也可「识别此页」。
- 多页 PDF：页号芯片一行、上一页/下一页；点芯片跳页；底部再显示页码与翻页。
- 页面适配：按可用区域整页适配（宽高同时放进视口），下面/右面可滚动放大；
  「适应 / − / 当前百分比 / ＋」，范围 0.5×–4×（相对适应比例）。
- 页码在**本次会话内**按原乐谱 id 记住，返回再进入停在上次页；退出 App 不持久化。
- 解码复用 `decodeRecognitionPage`：图片按原像素 + EXIF 方向；PDF 每页栅格到 2400 px 宽。

![84 页 PDF 第 1 页](assets/rectification-e-pdf-viewer.png)

## SourceLink 与识别入口

- 查看器「识别成指法谱 / 识别此页」→ 进入同一个识别质量门 → 校对 → 保存；
  保存时自动把当前原文件归档（若已归档则同 id）并写 `links.tsv`。
- 排查与验证：`n24-app-p01.png` 归档 → 查看器识别 → 0 错保存 → 乐谱原乐谱行显示
  「已识别 → 指法谱」；再次打开查看器出现「打开指法谱 · n24-app-p01」，
  点开进入看谱页，看谱页顶栏出现「原乐谱」按钮，点回查看器。

![识别保存后原乐谱列表出现已识别链接](assets/rectification-e-source-link.png)

![看谱页顶栏的原乐谱反向链接](assets/rectification-e-reader-link.png)

## 验证

- 新增 `OriginalLibraryTest` 4 例：按内容幂等/名称与页数、PDF 分类、SourceLink 写入与删除、
  空文件拒绝与缺失读取。
- 全仓 `./gradlew jvmTest`：**1720 项 0 失败**（`OriginalLibraryTest` 4 例）；
  视觉回归 **33/33、0 px**；iOS arm64 / Android debug 编译通过。
- Android release 模拟器（2560×1600，绕开 debug 的 400ms 求解预算）真实点击：
  - 导入 `C141_0-p1.jpg`（1 页）和 `omr-test.pdf`（84 页），原乐谱计数 1→2→3；
  - 图片查看器整页适配，`＋` 后读数 100%→125%；
  - PDF 第 1 页显示 `第 1 / 84 页`，显示 1–29 号页芯片，点 10 跳到 `第 10 / 84 页`；
    返回乐谱再打开 PDF 仍为第 10 页（会话内记忆）；
  - 上条 SourceLink 全链路真实点击成功。
- G0：代码提交见 STATUS；本文件为 A0 文档提交。

## 已知限制

- **PDF 不是矢量缩放**：当前复用识别链的 2400 px 栅格图，放大到较高倍率会变糊；
  手册要求的 PDF 矢量渲染与原像素分块未实现。
- **图片/PDF 整页一次性解码**：大图/多页 PDF 只保留当前页内存，未做分块加载；
  84 页 PDF 已验证页数与跳页，未做 84 页逐页解码巡检。
- 页码只在本会话记忆；杀进程/重启后从第 1 页开始。
- 没有相机扫描入口；原乐谱导入走文件选择器（图片/PDF）。
- 查看器没有双指缩放，只有适应/−/＋按钮；双指只在看谱/校对页实现。
- 原文件名中会被文件系统拒绝的字符被替换为 `_`，列表显示的是替换后的文件名。
- 原乐谱删除无二次确认；删除会移除只读归档与链接，但不会删除已生成的指法谱。
- 未在 iPad 真机/模拟器上点验原乐谱库；iPad 仅编译通过。
