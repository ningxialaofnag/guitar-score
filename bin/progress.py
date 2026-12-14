#!/usr/bin/env python3
"""把进度台账渲染成网页上能看的两处：README 的进度块 + docs/PROGRESS.md。

为什么要有这个脚本：进度写在两处就会不一致，写在三处就一定不一致。
所以只有一份人工维护的输入（agents/status.yaml），其余都是生成物——
README 里那块、进度页整页，都由它算出来。

用法：
  python3 bin/progress.py            # 重写两处生成物
  python3 bin/progress.py --check    # 只看有没有漏刷（CI/提交前），不一致退出 1
  python3 bin/progress.py --stdout   # 把 README 块打到终端，不写文件
"""
import argparse
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "agents"))
import _yaml  # noqa: E402

CARDS = os.path.join(ROOT, "agents", "cards.yaml")
STATUS = os.path.join(ROOT, "agents", "status.yaml")
PROGRESS = os.path.join(ROOT, "docs", "PROGRESS.md")
README = os.path.join(ROOT, "README.md")

BEGIN = "<!-- PROGRESS:BEGIN 由 bin/progress.py 生成，手改无效 -->"
END = "<!-- PROGRESS:END -->"

# 波次与周次、对应的阶段 —— 抄自《开发手册 v1.1》表 9-1，改手册才改这里
WAVES = [
    ("W0", "0–4", "阶段 0a 规范冻结 + 0b 技术验证", "无「待定」项；许可证与渲染方案各有结论"),
    ("W1", "4–9", "阶段 1 前半", "能导入一首真谱并解出合法指法"),
    ("W2", "9–14", "阶段 1 后半 + 阶段 2 前半", "硬约束 0 违反；前三候选 ≥80%"),
    ("W3", "14–18", "阶段 2 后半 + 阶段 3 前半", "x 差 <0.5px；竖屏 16 磅无遮挡"),
    ("W4", "18–22", "阶段 3 完成", "第 22 周达到 MVD"),
    ("W5", "22–28", "阶段 4 实时校准", "延迟与检出达标；10 分钟不脱轨"),
    ("W6", "28–32", "阶段 6 打磨与试用", "第 32 周正式版"),
    # 跨波次的卡（手册表 9-2 里写的是 W4–W6）：识谱线从 W4 起与阶段 3/4 并行
    ("W4–W6", "18–32", "跨波次并行：识谱线（阶段 5）", "识别链路跑通，准确率初值可用"),
]

GLYPH = {
    "done": "✅ 完成",
    "doing": "🟡 进行中",
    "review": "🔍 待评审",
    "todo": "⬜ 待开工",
    "blocked": "⛔ 阻塞",
}
MS_GLYPH = {"done": "✅", "doing": "🟡", "pending": "⬜", "blocked": "⛔"}


def bar(done, total, width=10):
    if total <= 0:
        return "—"
    filled = int(round(width * done / float(total)))
    return "█" * filled + "░" * (width - filled)


def pct(done, total):
    return "0%" if total <= 0 else "%d%%" % int(round(100.0 * done / total))


def load():
    cards = _yaml.load(CARDS)["cards"]
    st = _yaml.load(STATUS)
    state = {}
    for cid, info in (st.get("cards") or {}).items():
        state[cid] = info if isinstance(info, dict) else {"state": info}
    for c in cards:
        s = state.get(c["id"], {})
        c["state"] = (s or {}).get("state") or "todo"
        c["at"] = (s or {}).get("at") or ""
        c["commit"] = (s or {}).get("commit") or ""
        c["note"] = (s or {}).get("note") or ""
    return cards, st


def counts(cards):
    out = {}
    for c in cards:
        d = out.setdefault(c["wave"], {"total": 0, "done": 0, "doing": 0, "review": 0,
                                       "blocked": 0, "todo": 0})
        d["total"] += 1
        d[c["state"]] = d.get(c["state"], 0) + 1
    return out


def recent_commits(n=6):
    try:
        out = subprocess.run(["git", "-C", ROOT, "log", "--oneline", "-%d" % n],
                             capture_output=True, text=True)
        if out.returncode == 0:
            return [l for l in out.stdout.splitlines() if l.strip()]
    except OSError:
        pass
    return []


def render_block(cards, st):
    cnt = counts(cards)
    total = len(cards)
    done = sum(1 for c in cards if c["state"] == "done")
    doing = sum(1 for c in cards if c["state"] == "doing")
    rev = sum(1 for c in cards if c["state"] == "review")
    cur = ""
    for wid, _, _, _ in WAVES:
        d = cnt.get(wid, {})
        if d.get("doing") or d.get("review"):
            cur = wid
            break
    if not cur:
        for wid, _, _, _ in WAVES:
            if cnt.get(wid, {}).get("done", 0) < cnt.get(wid, {}).get("total", 0):
                cur = wid
                break

    lines = [BEGIN]
    head = "**总进度 %d / %d 张卡（%s）**" % (done, total, pct(done, total))
    if cur:
        head += "　当前波次 **%s**" % cur
    if doing:
        head += "　进行中 %d 张" % doing
    if rev:
        head += "　待评审 %d 张" % rev
    lines.append(head)
    lines.append("")
    lines.append("| 波次 | 周次 | 卡数 | 完成 | 进行中 | 进度 |")
    lines.append("|---|---|---|---|---|---|")
    for wid, weeks, _, _ in WAVES:
        d = cnt.get(wid, {"total": 0, "done": 0, "doing": 0})
        mark = "**%s**" % wid if wid == cur else wid
        lines.append("| %s | %s | %d | %d | %d | `%s` %s |"
                     % (mark, weeks, d["total"], d["done"], d["doing"],
                        bar(d["done"], d["total"]), pct(d["done"], d["total"])))
    lines.append("| **合计** | 0–32 | **%d** | **%d** | **%d** | `%s` %s |"
                 % (total, done, doing, bar(done, total), pct(done, total)))
    lines.append("")
    if st.get("note"):
        lines.append("> %s" % st["note"])
        lines.append(">")
    lines.append("> 更新：%s · 逐卡明细见 [docs/PROGRESS.md](docs/PROGRESS.md)"
                 % (st.get("updated") or "—"))
    lines.append(END)
    return "\n".join(lines) + "\n"


def render_page(cards, st):
    cnt = counts(cards)
    total = len(cards)
    done = sum(1 for c in cards if c["state"] == "done")
    doing = sum(1 for c in cards if c["state"] == "doing")
    L = []
    L.append("# 开发进度")
    L.append("")
    L.append("> 本页由 `bin/progress.py` 从 [`agents/status.yaml`](../agents/status.yaml) 生成，"
             "**不要手改**——改了下次生成就没了。")
    L.append("> 最后更新：**%s**" % (st.get("updated") or "—"))
    L.append("")
    if st.get("note"):
        L.append("**当前状态**：%s" % st["note"])
        L.append("")

    L.append("## 一眼看全")
    L.append("")
    L.append("| 波次 | 周次 | 对应阶段 | 卡数 | 完成 | 进行中 | 进度 |")
    L.append("|---|---|---|---|---|---|---|")
    for wid, weeks, stage, _ in WAVES:
        d = cnt.get(wid, {"total": 0, "done": 0, "doing": 0})
        L.append("| %s | %s | %s | %d | %d | %d | `%s` %s |"
                 % (wid, weeks, stage, d["total"], d["done"], d["doing"],
                    bar(d["done"], d["total"]), pct(d["done"], d["total"])))
    L.append("| **合计** | 0–32 | 七个阶段 | **%d** | **%d** | **%d** | `%s` %s |"
             % (total, done, doing, bar(done, total), pct(done, total)))
    L.append("")

    ms = st.get("milestones") or []
    if ms:
        L.append("## 里程碑")
        L.append("")
        L.append("| | 里程碑 | 计划 | 状态 |")
        L.append("|---|---|---|---|")
        for m in ms:
            L.append("| %s | %s | %s | %s |"
                     % (m.get("id"), m.get("name"), m.get("target"),
                        MS_GLYPH.get(m.get("state") or "pending", "⬜")))
        L.append("")

    live = [c for c in cards if c["state"] in ("doing", "review", "blocked")]
    L.append("## 正在做的")
    L.append("")
    if live:
        L.append("| 状态 | 卡号 | 角色 | 内容 | 开工 | 说明 |")
        L.append("|---|---|---|---|---|---|")
        for c in live:
            L.append("| %s | %s | %s | %s | %s | %s |"
                     % (GLYPH.get(c["state"], c["state"]), c["id"], c["role"],
                        c["title"], c["at"] or "—", c["note"] or "—"))
    else:
        L.append("（此刻没有进行中的卡。）")
    L.append("")

    L.append("## 全部任务卡")
    L.append("")
    for wid, weeks, stage, exitc in WAVES:
        d = cnt.get(wid, {"total": 0, "done": 0})
        L.append("### %s · 第 %s 周 · %s" % (wid, weeks, stage))
        L.append("")
        L.append("**出口判据**：%s" % exitc)
        L.append("")
        L.append("| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |")
        L.append("|---|---|---|---|---|---|")
        for c in [x for x in cards if x["wave"] == wid]:
            L.append("| %s | %s | %s | %s | %s | %s |"
                     % (GLYPH.get(c["state"], c["state"]), c["id"], c["role"],
                        c["title"], c.get("deps") or "—", c.get("deliverable") or "—"))
        L.append("")

    commits = recent_commits()
    if commits:
        L.append("## 最近提交")
        L.append("")
        L.append("```")
        for line in commits:
            L.append(line)
        L.append("```")
        L.append("")
    L.append("---")
    L.append("")
    L.append("图例：✅ 完成　🟡 进行中　🔍 待评审　⬜ 待开工　⛔ 阻塞")
    L.append("")
    L.append("口径：完成率 = 已完成卡数 / 卡总数。卡清单与出口判据来自"
             "《开发手册 v1.1》表 9-1、9-2；改卡清单改 `agents/cards.yaml`，"
             "改状态只改 `agents/status.yaml`。")
    L.append("")
    return "\n".join(L)


def splice(readme_text, block):
    i = readme_text.find(BEGIN)
    j = readme_text.find(END)
    if i < 0 or j < 0 or j < i:
        return None
    return readme_text[:i] + block.rstrip("\n") + readme_text[j + len(END):]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true", help="只检查是否漏刷，不写文件")
    ap.add_argument("--stdout", action="store_true", help="只把 README 块打到终端")
    args = ap.parse_args()

    cards, st = load()
    block = render_block(cards, st)
    page = render_page(cards, st)

    if args.stdout:
        sys.stdout.write(block)
        return 0

    with open(README, encoding="utf-8") as f:
        old_readme = f.read()
    new_readme = splice(old_readme, block)
    if new_readme is None:
        print("README.md 里找不到进度块的起止标记，先放上：\n%s\n%s" % (BEGIN, END),
              file=sys.stderr)
        return 2

    old_page = ""
    if os.path.exists(PROGRESS):
        with open(PROGRESS, encoding="utf-8") as f:
            old_page = f.read()

    stale = (new_readme != old_readme) or (page != old_page)
    if args.check:
        if stale:
            print("进度页与 agents/status.yaml 不一致，跑一次：python3 bin/progress.py",
                  file=sys.stderr)
            return 1
        print("进度页已是最新")
        return 0

    if not stale:
        print("进度页没有变化")
        return 0
    with open(README, "w", encoding="utf-8") as f:
        f.write(new_readme)
    with open(PROGRESS, "w", encoding="utf-8") as f:
        f.write(page)
    print("已刷新：README.md 进度块、docs/PROGRESS.md（%d/%d 完成）"
          % (sum(1 for c in cards if c["state"] == "done"), len(cards)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
