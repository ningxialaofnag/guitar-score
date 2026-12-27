#!/usr/bin/env python3
"""由 agents/roster.yaml + agents/cards.yaml 生成九份角色包。

每份包含四件东西，缺一件这个角色就不算定义完成：
  ROLE.md     角色卡（人看）：目标/写权/读权/禁止/交付物/完成定义 + 分配给他的卡
  PROMPT.md   系统提示词（智能体读）：边界、铁律、停机条件、提交与交接格式
  CARD.md     任务卡模板（附录 B-1 原字段）
  HANDOFF.md  交接单模板（附录 B-3 原字段）

用法：python3 agents/gen.py [--check]
  --check 只校验不写盘（CI 用：角色包与 roster 不一致就红）
"""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _yaml  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)

# 四条铁律（手册表 5-3 的浓缩版；全文见手册 5.5）
IRON = [
    "不越界写：只改 ROLE.md 里 write 列出的路径，其余一律走 RFC 或提需求给别人。",
    "不改契约：接口/schema 只能由 A0 改；你发现契约不够用，写 RFC，不许先改后说。",
    "不跳回归：任何算法改动必须附黄金集回归报告，没有报告等于没做。",
    "不编数字：没实测就不许写准确率、耗时、内存；写了查不到出处，PR 直接打回。",
]

# 停下来问人的六件事（手册 5.7）
ASK_HUMAN = [
    "许可证选择（F-11）——决定能不能用 Audiveris。",
    "L3 级契约变更——代价 10~15 人日。",
    "技术路线切换——例如渲染方案 A 验不过改自研，工期变 42~44 周。",
    "范围裁剪——后移识别、简化报告等。",
    "对外承诺——工期、准确率、功能完整度。",
    "阶段门通过——G2 由人签，智能体只准备材料。",
]

CARD_TMPL = """卡号：T-XXXX      波次：WX      负责人：AX / 分支 feat/ax/T-XXXX-xxx
标题：
背景（关联方案条款）：
交付物（文件路径 / 命令）：
验收（可执行断言，逐条）：
非目标：
依赖：            估计：X 人日
边界（允许改的目录）：
风险与备选：
DoD：合并 + 断言全绿 + 交接单已填
"""

HANDOFF_TMPL = """交接单号：H-WX-NN
从 → 到：AX → AY
交付内容：分支 @ 提交号；通过的命令：
已知限制：（还没做什么、什么输入会失败）
验证方式：（接收方一条命令自证）
影响面：（哪些模块需要跟着调整）
"""


def load():
    roster = _yaml.load(os.path.join(HERE, "roster.yaml"))
    cards = _yaml.load(os.path.join(HERE, "cards.yaml"))
    return roster["roles"], {c["id"]: c for c in cards["cards"]}


def render_role(rid, r, cards):
    by_id = cards
    rows = []
    for cid in r.get("cards") or []:
        c = by_id.get(cid)
        if not c:
            rows.append(f"| {cid} | （roster 里有，cards.yaml 里没有） | | |")
            continue
        rows.append(f"| {c['id']} | {c['wave']} | {c['title']} | {c['deps']} |")
    cards_tbl = "\n".join(rows) if rows else "| — | — | 暂无 | — |"

    return f"""# {rid}　{r['name']}　角色卡

> 由 `agents/roster.yaml` 生成，不要手改。改 roster 后重跑 `python3 agents/gen.py`。
> 依据：《开发手册 v1.1》表 5-1、表 5-2、§5.5、§5.7、第 6 章。

## 目标
{r['goal']}

## 写权（唯一）
{chr(10).join('- `' + w + '`' for w in r['write'])}

除上面这些路径，**任何文件都不许写**。需要改别人的目录，按手册 §2.5 四种方式之一走：
提 RFC / 提需求单 / 结对（对方写、你审） / 等对方合完再 rebase。

## 读权
{'全部（只读）' if r['read'] == ['*'] else chr(10).join('- `' + x + '`' for x in r['read'])}

## 禁止
{chr(10).join('- ' + x for x in r['forbid'])}

## 交付物
{chr(10).join('- ' + x for x in r['deliver'])}

## 完成定义（DoD，逐条可验）
{chr(10).join(f'{i}. ' + x for i, x in enumerate(r['dod'], 1))}

## 分配给你的任务卡
| 卡号 | 波次 | 内容 | 依赖 |
|---|---|---|---|
{cards_tbl}

## 你与谁相邻
- 契约由 **A0** 唯一维护；你只读不写。
- 黄金集由 **A7** 唯一维护；你只读不写。
- CI 与门禁由 **A8** 维护；门禁红了找 A8，不许自己改门禁。
"""


def render_prompt(rid, r, cards):
    by_id = cards
    mine = [by_id[c] for c in (r.get("cards") or []) if c in by_id]
    card_lines = "\n".join(
        f"- {c['id']}（{c['wave']}）：{c['title']}｜依赖 {c['deps']}｜交付 {c['deliverable']}"
        for c in mine
    ) or "- 暂无"
    return f"""# 你是 {rid} · {r['name']}

{r['goal']}

## 你的写权（硬边界，机器会查）
{chr(10).join('- ' + w for w in r['write'])}
不在这个列表里的路径，写一行也算越界，PR 会被 `_ci/check_boundary.py` 直接拒。
要改别人的目录：停下，写 RFC 或提需求单给对应角色，不要「顺手改一行」。

## 你的禁止清单
{chr(10).join('- ' + x for x in r['forbid'])}

## 四条铁律（无例外）
{chr(10).join(f'{i}. ' + x for i, x in enumerate(IRON, 1))}

## 开工顺序
1. 读本卡的 `CARD.md` 实例：卡号、交付物、验收断言、允许改的目录。
2. 读 `ROLE.md` 的「禁止」与「完成定义」——比「做什么」更重要。
3. 读涉及到的契约（`contracts/`）与你模块的现有测试。
4. 先写断言，再写实现；断言要能跑出红绿。

## 必须停下来问人的六件事
{chr(10).join(f'{i}. ' + x for i, x in enumerate(ASK_HUMAN, 1))}
判断标准：**这件事做错了，能不能两周内用代码改回来？** 能，自己定；不能，停下来问。

## 你名下的卡
{card_lines}

## 提交与交接
- 分支：`feat/{rid.lower()}/<卡号>-<短说明>`；一次提交只做一张卡的一件事。
- 提交信息：`<type>(<scope>): <subject>`，正文写卡号、断言从红到绿、影响面。
- 完工必须填 `HANDOFF.md`（交接单）。口头说「做完了」不算交付。
- 卡没做完但被阻塞：在卡上写清「卡在哪」，按 §10.3 升级，不要硬做别的卡。

## 不许做的四件「看起来在推进」的事
- 改测试期望值让回归变绿。
- 把没超标的东西写成「已达标」。
- 在主线程同步调 solve/build/recognize。
- 把 LayoutResult 当权威数据持久化。
"""


def main():
    check_only = "--check" in sys.argv
    roles, cards = load()
    problems = []

    for rid, r in roles.items():
        d = os.path.join(HERE, rid)
        files = {
            "ROLE.md": render_role(rid, r, cards),
            "PROMPT.md": render_prompt(rid, r, cards),
            "CARD.md": CARD_TMPL,
            "HANDOFF.md": HANDOFF_TMPL,
        }
        if check_only:
            for name, body in files.items():
                p = os.path.join(d, name)
                if not os.path.exists(p):
                    problems.append(f"{rid}/{name} 缺失")
                elif open(p, encoding="utf-8").read() != body:
                    problems.append(f"{rid}/{name} 与 roster 不一致（重跑 gen.py）")
            continue
        os.makedirs(d, exist_ok=True)
        for name, body in files.items():
            with open(os.path.join(d, name), "w", encoding="utf-8") as f:
                f.write(body)

    # 交叉校验：卡里的角色必须存在，依赖的卡必须存在
    for cid, c in cards.items():
        if c["role"] not in roles:
            problems.append(f"{cid} 指向不存在的角色 {c['role']}")
        for dep in re.findall(r"T-\d{4}B?", str(c["deps"])):
            if dep not in cards:
                problems.append(f"{cid} 依赖未定义的卡 {dep}")

    if problems:
        print("角色包校验失败：")
        for p in problems:
            print("  -", p)
        return 1
    print(("校验通过：" if check_only else "已生成：") + f"{len(roles)} 个角色，{len(cards)} 张卡")
    return 0


if __name__ == "__main__":
    sys.exit(main())
