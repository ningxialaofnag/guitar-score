#!/usr/bin/env python3
"""派一张卡给一个角色：开独立工作位（git worktree）+ 打印开工说明。

为什么是 worktree 而不是「大家都改同一个目录」：
九个智能体同在一台机器上，共用一份工作区时，谁把谁的未提交改动覆盖了没人知道，
也不会报冲突。worktree 让每个角色有一份自己的目录、自己的工作树状态，
合并只能经过 A8 —— 冲突在合并时暴露，而不是在半夜变成「文件诡异地变了」。

用法：
  python3 agents/dispatch.py --list              # 看哪些卡还没开工（按波次）
  python3 agents/dispatch.py T-0104              # 开工作位并打印开工说明
  python3 agents/dispatch.py T-0104 --prompt     # 只要系统提示（粘给智能体用）
  python3 agents/dispatch.py T-0104 --base main
  python3 agents/dispatch.py --close T-0104      # 卡合完后删工作位
"""
import argparse
import os
import subprocess
import sys
import unicodedata

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _yaml  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
WT_HOME = os.path.join(os.path.dirname(ROOT), ".wt")


def sh(cmd, cwd=ROOT, check=True):
    r = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)
    if check and r.returncode != 0:
        print(f"命令失败：{' '.join(cmd)}\n{r.stderr.strip()}", file=sys.stderr)
        sys.exit(2)
    return r


def load():
    roles = _yaml.load(os.path.join(HERE, "roster.yaml"))["roles"]
    cards = {c["id"]: c for c in _yaml.load(os.path.join(HERE, "cards.yaml"))["cards"]}
    return roles, cards


def slug(text, limit=24):
    """取标题里前几个中文字或单词，做分支名后缀；分支名只许 ASCII。"""
    out = []
    for ch in text:
        if ch.isascii() and (ch.isalnum() or ch in "-_"):
            out.append(ch.lower())
        elif ch in "（）()、，, 　" and out and out[-1] != "-":
            out.append("-")
    s = "".join(out).strip("-")
    while "--" in s:
        s = s.replace("--", "-")
    return s[:limit].strip("-") or "task"


def branch_for(card):
    return f"feat/{card['role'].lower()}/{card['id'].lower()}-{slug(card['title'])}"


def ready(cards):
    """没被任何已完成卡挡住的卡：这里只按波次排，完成状态以 git 分支是否存在粗判。"""
    rows = []
    for cid, c in cards.items():
        rows.append((c["wave"], cid, c))
    rows.sort()
    return rows


def cmd_list(cards):
    print(f"{'卡号':<9}{'波次':<6}{'角色':<5}{'内容':<44}交付物")
    print("-" * 100)
    for wave, cid, c in ready(cards):
        print(f"{cid:<9}{wave:<6}{c['role']:<5}{c['title'][:42]:<44}{c['deliverable'][:28]}")
    print(f"\n共 {len(cards)} 张。派卡：python3 agents/dispatch.py <卡号>")


def cmd_close(cid):
    d = os.path.join(WT_HOME, cid)
    if not os.path.isdir(d):
        print(f"没有 {cid} 的工作位：{d}", file=sys.stderr)
        return 2
    sh(["git", "worktree", "remove", "--force", d])
    print(f"已删除工作位 {d}（分支保留，等 A8 合并后统一清理）")
    return 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("card", nargs="?")
    ap.add_argument("--list", action="store_true")
    ap.add_argument("--close", default=None, metavar="CARD")
    ap.add_argument("--base", default="main")
    ap.add_argument("--prompt", action="store_true", help="只打印系统提示")
    args = ap.parse_args()

    roles, cards = load()

    if args.list:
        cmd_list(cards)
        return 0
    if args.close:
        return cmd_close(args.close)
    if not args.card:
        ap.print_help()
        return 2

    card = cards.get(args.card)
    if not card:
        print(f"没有这张卡：{args.card}（用 --list 看全量）", file=sys.stderr)
        return 2
    role = roles[card["role"]]
    cid = card["id"]
    wt = os.path.join(WT_HOME, cid)
    br = branch_for(card)

    op = ("worktree add -b " + br + " " + wt + " " + args.base).split()
    if not args.prompt:
        os.makedirs(WT_HOME, exist_ok=True)
        if os.path.isdir(wt):
            print(f"工作位已存在，直接复用：{wt}")
        else:
            r = sh(["git", "rev-parse", "--verify", args.base], check=False)
            if r.returncode != 0:
                print(f"基线分支 {args.base} 不存在，先做一次初始提交或换 --base", file=sys.stderr)
                return 2
            sh(op)
            print(f"已开工作位：{wt}\n分支：{br}　基线：{args.base}")

    body = open(os.path.join(HERE, card["role"], "PROMPT.md"), encoding="utf-8").read()
    card_txt = f"""
---

# 你现在手里的卡：{cid}（{card['wave']}）

- 标题：{card['title']}
- 交付物：{card['deliverable']}
- 依赖：{card['deps']}
- 允许改的目录（只有这些）：{', '.join(role['write'])}
- 分支：{br}
- 工作目录：{wt}
- 卡模板：{os.path.join(wt, 'agents', card['role'], 'CARD.md')}
- 完工要填：{os.path.join(wt, 'agents', card['role'], 'HANDOFF.md')}

先把卡按模板补全（验收断言写到「能跑出红绿」的程度），再写代码。
卡没做完就停：在卡上写清卡在哪，别顺手去做下一张。
"""

    if args.prompt:
        print(body + card_txt)
        return 0

    print(body + card_txt)
    print("\n" + "=" * 60)
    print(f"交给智能体时，cwd 用：{wt}")
    print(f"开工前自检边界：python3 _ci/check_boundary.py --role {card['role']}")
    print(f"合进来之后删工作位：python3 agents/dispatch.py --close {cid}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
