这是 R212 第2轮校准。你是全新上下文。禁止读取任何真值、其它 OMR 输出、strict 报告、仓库乐谱资料（包括 /Users/kevin/看谱软件/guitar-score/docs/quality、/tmp/gs-quality）；不要联网；不要凭作品记忆补全。你的唯一依据是原图预处理图和下面两份候选。

输入图：
- /tmp/gs-llm-r212/preprocess/score-clean-gray.png
- /tmp/gs-llm-r212/preprocess/system-01.png … system-06.png
- /tmp/gs-llm-r212/preprocess/system-XX-left.png / -right.png（高分辨率左右块）
每行范围：1–5、6–11、12–16、17–20、21–23、24–25。请用 read_image 看原图；可自行对预处理图裁剪放大核对，但不要改源文件。

两份候选（同一模型、均未看真值）：
- C1 第一轮：/tmp/gs-llm-r212/round1/p01.musicxml
- C2 第二轮盲读：/tmp/gs-llm-r212/round2/blind-p01.musicxml
- 两稿差异清单：/tmp/gs-llm-r212/round2/diff-r1-vs-blind.md

任务：
1. 先打开差异清单；对清单里每一处差异，回到对应小节的原图高清裁图独立裁决，说明你从图上看到的依据。不要默认 C1 或 C2；两边都不对就写你自己的读法。
2. 特别核对：m12 声部归属与 G5/E6 和弦；m15 第二拍是否有 E5；m24/m25 的高声部音高、震音记谱/符梁和声部分层（请查清有几个符头、几层符梁、哪些音共用符头、上下声部/震音记号怎样写）。
3. 只针对两稿有差异的地方作裁决；相同处由第三轮审计和后续错误回读处理。但如果某一处差异让你发现两稿共同漏写/多写，也可以修正并记录。
4. 输出：
   - /tmp/gs-llm-r212/round2/calibrated.musicxml：完整 25 小节单页 MusicXML，整体沿用 C1 或 C2（建议以 C1 为底并逐项改；保持 divisions=24、25 小节、有效拍号/调号/谱号）。
   - /tmp/gs-llm-r212/round2/calibration-changes.md：逐条写位置、C1→C2·裁决值、图面依据、是否采纳；另列仍不确定处。
   - 不得修改其他文件，不得看真值。
完成后用 XML 解析器验证，简短汇报改动数和仍不确定项。
