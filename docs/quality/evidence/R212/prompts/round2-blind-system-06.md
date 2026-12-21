这是受控乐谱识别试验（第2轮盲读；你没有前一轮对话，不得读取第1轮任何候选或 uncertainty）（R212，第2轮：独立盲读）第 6 行。你只能使用以下预处理图：
- 整页定位：/tmp/gs-llm-r212/preprocess/score-clean-gray.png （只看版面上下文，不转录其它行）
- 本行全宽：/tmp/gs-llm-r212/preprocess/system-06.png
- 本行左块：/tmp/gs-llm-r212/preprocess/system-06-left.png
- 本行右块：/tmp/gs-llm-r212/preprocess/system-06-right.png
（用 read_image 查看；左右块有重叠，重叠处是同一谱面，不要重复写。）
你要转录的是第 6 行，印刷小节号 m24–m25，共 2 小节；该行开头有效拍号为 6/8。全页调号、谱号约定见下。其它行绝对不要写入。

这是一次受控乐谱识别试验（R212，第2轮：全新上下文盲读），只输出候选，不参与后续评分。

你只能读取下列指定图片；禁止读取或搜索任何真值、其他 OMR 输出、仓库乐谱资料（包括 /Users/kevin/看谱软件/guitar-score/docs/quality、/tmp/gs-quality、任何 truth/omr/round 文件）。不要凭作品记忆补全，只以图上能确认的内容为准；不要联网。

输入是《Un Sueño en la Floresta》p01 的整页预处理谱面。全页 25 小节，按印刷小节号分为 6 行：1–5、6–11、12–16、17–20、21–23、24–25；全页有效调号为 1 个升号，高音谱号带下移八度（<clef-octave-change>-1</clef-octave-change>），拍号依次为 m1 起 2/2、m17 起 3/4、m21 起 6/8。

转录口径：
- 使用 MusicXML 4.0 score-partwise，单个 guitar part、单一谱表、两到多个声部（voice 1 通常为高声部，voice 2 为低声部；和弦成员共享 voice/onset）。
- divisions 固定为 24。按五线谱位置写“记谱音高”，不要自行降八度；高音谱号写 <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>。
- 完整保留每个音符、休止符、声部、和弦成员及分组；准确写 onset（用 backup/forward 或顺序体现）、时值、附点、连音线 tie、倚音 grace、三连音/六连音等 tuplets（time-modification）和弦。小节内各声部时值要合计正确，但总和正确不等于逐音正确。
- 只把图上真实可见的符号写入；弦号/左右手指法/把位/泛音标记不要求进入 XML，不要因它们干扰音高识别。重复记号、第一二房子、pizz.、八度虚线等也只在有把握时编码，优先保证音符/节奏/声部。
- 不确定不要默默编造：仍写最可能值，并在同目录 uncertainties.md 逐条列出小节、声部、位置、两种可能和理由。
- 写完后用 Python XML 解析器验证可解析，并自行核对小节数。

只写 m24–m25 这 2 个小节的 MusicXML（独立合法文档即可；measure 的 number 用印刷号 24…25，但为保证单独解析，请在本片段第一小节写入当前有效的 divisions/key/time/clef attributes，后续小节不必重复）。输出：
- /tmp/gs-llm-r212/round2/blind-system-06.musicxml
- /tmp/gs-llm-r212/round2/uncertainties-blind-system-06.md
完成后只简短回复路径、小节数、音符/休止数、主要不确定处。


附加隔离要求：你绝不能读取 /tmp/gs-llm-r212/round1 或 /tmp/gs-llm-r212/round1-raw 或 /tmp/gs-llm-r212/strict*；只允许自己的预处理图和自己的输出目录。请从原图完整独立重读这一行，不要逐字照抄任何先前尝试。
