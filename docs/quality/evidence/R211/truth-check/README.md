# R211 原图与冻结真值的局部差异（只登记，不改真值）

## 固定输入

- 300 dpi 原页：`/tmp/gs-quality/sueno/pages/p01.png`
  - SHA-256 `cbb8f6359695b3dd696941bd76b8898b20016f3acb654935b727821796c88f9d`
- 取第一行五小节：`/tmp/gs-llm-r211/p01-m1-5.png`
  - crop `(60, 640, 2420, 1128)`，2360×488 px
  - SHA-256 `9ef900a68d0e6f2287d66746c0613ada11e80a8719dc3b93b2eeebecf4b7faed`
- 对照真值：`truth-m1-5.musicxml`（由仓库
  `docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml` 截取第 1–5 小节，
  SHA-256 `9169564e2c5f7850178ce8d103aec5164581b6a220f38f2b8bb152a485c535f1`）。
  页面范围见 `page-map-m1-5.json`。

## 第 3 小节：真值多出一个倚音

- 真值（m3 上声部）：`A5 quarter, G5 quarter, <grace slash="yes"/> B5 eighth, D6 quarter, D6 quarter`；
  B5 带 `<slide type="start">`，D6 带 `<slide type="stop">`。
- 从同一 PDF 第 6 页重新以 600 dpi 渲染（pypdfium2 5.15.2，scale=600/72；
  全图 SHA-256 `1bdc36b2c6ed85dae38f655a6199c1489e79ab447bec3b61760d0d8ab7bf3030`），
  裁图 `(2140, 1300, 2950, 2200)`（`/tmp/gs-llm-r211/600-m3b.png`）只能读到
  `A5–G5–D6–D6` 四个四分音符；看不到 B5 小音符、斜线或滑音线。裁图 SHA-256
  `815ece0bc33d6090fdfb431a4c9e68c99c718d5898d4831278b87e1582d4c4d3`。

## 第 4 小节：真值节奏与印刷谱不同

- 真值（m4）：上声部 `D6 dotted-quarter(36), C6 eighth(12), B5 eighth(12), A5 eighth(12),
  F♯6 eighth(12), E6 eighth(12)`；D6 和低声部第一个和弦还有 `<fermata>`。
- 同一 600 dpi 页裁图 `(2830, 1300, 3750, 2200)`（`/tmp/gs-llm-r211/600-m4b.png`）显示：
  前两个音 `D6, C6` 各是独立符干的四分音符，没有附点；其后 `B5–A5–F♯6–E6` 共用一层符梁，
  是四个八分音符；没有看到 fermata。裁图 SHA-256
  `558cb1eb2c9b7bbfe660da8f61f1ea38c157629f6cb2daabcc8286f4cb15a5a2`。

## 判定

- 以上是 **PDMX 真值与本地 300 dpi 页、又用源 PDF 600 dpi 重渲染的图面**之间的差异。
  600 dpi 只是锐化同一源页；未发现裁切行错位：小节数为 1–5，与 `page-map.json` 的
  `p01: first=1,last=25` 和下一行从 6 开始相合。
- 真值**未改动**。该差异按 D-024 记入 `docs/DEFECTS.md`，留待确认后再决定是否按
  数据争议流程订正。R211 的正式严格评分仍用原冻结真值，不能偷偷换成候选输出。
- 重新渲染与裁图命令未保存脚本；源页与 PDF 为版权材料，裁图仅留 `/tmp`，不提交进仓库。
