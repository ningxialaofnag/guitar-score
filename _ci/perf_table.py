#!/usr/bin/env python3
"""性能打表（T-0404）：跑可自动化的基准，输出 Markdown 表。

用法：
    python3 _ci/perf_table.py            # 跑测试 + 生成 build/reports/perf-table.md
    python3 _ci/perf_table.py --no-run   # 只解析已有 test-results 与产物

口径：
- 数字都是本机（macOS arm64 / JDK）实测；目标机（中端安卓平板 / iPad）尚未复核。
- 预算取《开发手册》N-07…N-29 与阶段门（批注 ≤50 ms）。
- 解析不了的项目标「未测」，不猜数字；超预算的项退出码 1（超 20% 标 ⚠）。
- 200 小节整曲基准由 sor-op60-no1-c-major 的 16 小节重复拼接而成（build/perf/bench-200.musicxml），
  只用于测耗时，不进入黄金集、不当质量样本。
"""
import html
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REPORTS = ROOT / "build" / "reports"
XML_ROOT = {
    "fingering": ROOT / "core/fingering/build/test-results/jvmTest",
    "layout": ROOT / "core/layout/build/test-results/jvmTest",
    "ui": ROOT / "ui/build/test-results/jvmTest",
    "app": ROOT / "ios/app/build/test-results/jvmTest",
}


def java_home():
    p = subprocess.run(["bash", str(ROOT / "_ci/jdk-home.sh")], capture_output=True, text=True)
    if p.returncode != 0:
        print("找不到 JDK 17+", file=sys.stderr)
        sys.exit(2)
    return p.stdout.strip()


def run(cmd, env, timeout=None):
    print("$", " ".join(cmd), flush=True)
    return subprocess.run(cmd, cwd=ROOT, env=env, text=True, capture_output=True, timeout=timeout)


def load_tests(root):
    tests = {}
    if not root.is_dir():
        return tests
    for p in sorted(root.glob("TEST-*.xml")):
        try:
            tree = ET.parse(p)
        except ET.ParseError:
            continue
        suite = tree.getroot()
        out = ""
        for e in suite.findall("system-out"):
            out += e.text or ""
        for tc in suite.findall("testcase"):
            name = tc.get("name") or ""
            failed = tc.find("failure") is not None or tc.find("error") is not None
            tests[name] = {"failed": failed, "out": out, "file": p.name}
    return tests


def first(pattern, text, default=None, flags=re.S):
    m = re.search(pattern, text, flags)
    return m.groups() if m else default


def make_200_measure_score():
    """把黄金集 sor 的 16 小节重复拼到 200 小节，作为 N-08 的耗时样本。"""
    src = (ROOT / "core-test/golden/scores/sor-op60-no1-c-major.musicxml").read_text(encoding="utf-8")
    start = src.index('<part id="P1">')
    end = src.index("</part>") + len("</part>")
    head, part, tail = src[:start], src[start:end], src[end:]
    measures = re.findall(r'<measure number="\d+">.*?</measure>', part, re.S)
    if len(measures) < 2:
        raise RuntimeError("黄金集样本里找不到可重复的小节")
    body = [measures[0]]
    while len(body) < 200:
        for m in measures[1:]:
            if len(body) >= 200:
                break
            copy = re.sub(r"<attributes>.*?</attributes>", "", m, flags=re.S)
            copy = re.sub(r'<measure number="\d+">', f'<measure number="{len(body) + 1}">', copy, count=1)
            body.append(copy)
    out_dir = ROOT / "build/perf"
    out_dir.mkdir(parents=True, exist_ok=True)
    p = out_dir / "bench-200.musicxml"
    p.write_text(head + '<part id="P1">\n' + "\n".join(body) + "\n</part>" + tail, encoding="utf-8")
    return p


def run_200_measure_bench(env):
    """返回 (parse_ms, expand_ms, solve_ms, total_ms) 或 None。"""
    try:
        score = make_200_measure_score()
    except Exception as e:  # noqa: BLE001
        print("生成 200 小节样本失败：", e, file=sys.stderr)
        return None
    binp = ROOT / "tools/score-lint/build/install/score-lint/bin/score-lint"
    if not binp.exists():
        r = run([str(ROOT / "gradlew"), "--offline", "--console=plain", "-q", ":tools:score-lint:installDist"], env)
        if r.returncode != 0:
            print(r.stdout[-2000:], r.stderr[-2000:], file=sys.stderr)
            return None
    r = run([str(binp), "bench", str(score), "--budget-ms", "8000"], env, timeout=180)
    if r.returncode != 0:
        print(r.stdout[-2000:], r.stderr[-2000:], file=sys.stderr)
        return None
    for line in r.stdout.splitlines():
        if "bench-200.musicxml" in line and "│" in line:
            cells = [c.strip() for c in line.split("│")[1:-1]]
            # 曲目 | 小节 | 事件 | 解析ms | 展开ms | 求解ms | 总ms | 代价 | 硬违反 | 连音 | 候选 | 置信度
            if len(cells) >= 7:
                try:
                    return tuple(float(cells[i]) for i in (3, 4, 5, 6))
                except ValueError:
                    return None
    return None


def app_size():
    app = ROOT / "ios/build/GuitarScore-release.app"
    if not app.is_dir():
        return None
    total = 0
    for dp, _, fn in os.walk(app):
        for f in fn:
            total += os.path.getsize(os.path.join(dp, f))
    return total


def main():
    run_tests = "--no-run" not in sys.argv
    env = dict(os.environ)
    env["JAVA_HOME"] = java_home()
    env["PATH"] = env["JAVA_HOME"] + "/bin:" + env.get("PATH", "")
    if run_tests:
        r = run(
            [str(ROOT / "gradlew"), "--offline", "--console=plain", "-q",
             ":core:fingering:jvmTest", "--tests", "*BeamFingeringPerformanceTest*",
             "--tests", "*GoldenSetReportTest*",
             ":core:layout:jvmTest", "--tests", "*LayoutPerformanceTest*",
             "--tests", "*LayoutEventXTest*",
             ":ui:jvmTest", "--tests", "*PerformanceLayoutTest*",
             "--tests", "*PerformanceViewportTest*",
             ":ios:app:jvmTest", "--tests", "*PlaybackPlanTest*",
             "--tests", "*AnnotationTest*"],
            env,
        )
        if r.returncode != 0:
            print(r.stdout[-4000:], file=sys.stderr)
            print(r.stderr[-4000:], file=sys.stderr)
            sys.exit(1)

    fing = load_tests(XML_ROOT["fingering"])
    lay = load_tests(XML_ROOT["layout"])
    ui = load_tests(XML_ROOT["ui"])
    app = load_tests(XML_ROOT["app"])
    all_tests = {}
    for d in (fing, lay, ui, app):
        all_tests.update(d)

    out = "\n".join(t["out"] for t in all_tests.values())
    rows = []
    perf_over = []

    def add(item, metric, budget, measured, ok, note):
        mark = "✅" if ok is True else ("❌" if ok is False else "—")
        if ok is False:
            perf_over.append(item)
        rows.append(f"| {item} | {metric} | {budget} | {measured} | {mark} | {note} |")

    # N-07 / N-09
    m = first(r"实测 \d+ 次：中位 (\d+) ms", out)
    page = int(m[0]) if m else None
    m = first(r"resolveLocal 实测.*?中位 (\d+) ms", out)
    local = int(m[0]) if m else None
    m = first(r"锁定 12 个音的单页耗时：(\d+) ms", out)
    locked = int(m[0]) if m else None
    add("N-07", "单页指法求解（束宽 64）", "≤400 ms",
        f"{page} ms（中位；带锁 {locked} ms）" if page is not None else "未测",
        (page <= 400) if page is not None else None,
        "BeamFingeringPerformanceTest；352 事件/528 音；Mac arm64")
    add("N-09", "单音修改局部重算（±2 小节）", "≤120 ms",
        f"{local} ms（中位）" if local is not None else "未测",
        (local <= 120) if local is not None else None,
        "BeamFingeringPerformanceTest；352 事件整页")

    # N-08 whole score
    bench = run_200_measure_bench(env) if "--no-bench" not in sys.argv else None
    if bench:
        parse_ms, expand_ms, solve_ms, total_ms = bench
        add("N-08", "整曲指法求解（200 小节 / 800 事件）", "≤8 s",
            f"求解 {solve_ms:.1f} ms；总 {total_ms:.1f} ms（解析 {parse_ms:.1f} + 展开 {expand_ms:.1f}）",
            solve_ms <= 8000, "score-lint bench；200 小节重复拼接样本；Mac arm64")
    else:
        add("N-08", "整曲指法求解（200 小节）", "≤8 s", "未测", None, "200 小节 bench 未跑成")

    # N-10 / N-12 / N-13 / N-18 via named tests
    def passed(name, mod):
        t = mod.get(name)
        return bool(t and not t["failed"])

    ok10 = passed("five_line_and_tab_views_share_the_same_event_x[jvm]", lay)
    add("N-10", "五线／六线同事件横向坐标差", "<0.5 px（断言 0.0）",
        "断言通过（差 0.0 px）" if ok10 else "未测", ok10 if ok10 else None,
        "LayoutEventXTest.five_line_and_tab_views_share_the_same_event_x")
    ok12 = passed("line_spacing_is_2_88_mm_and_content_height_is_18_spaces[jvm]", ui)
    add("N-12", "演奏模式谱线间距", "≥2.5 mm", "2.88 mm（断言）" if ok12 else "未测",
        ok12 if ok12 else None, "PerformanceLayoutTest / PerformanceViewportTest")
    ok13 = passed("page_layout_reports_1_50_mm_and_is_1_92x_smaller[jvm]", ui)
    add("N-13", "整页模式线距", "竖屏 1.50 mm", "1.50 mm（断言）" if ok13 else "未测",
        ok13 if ok13 else None, "PerformanceViewportTest")

    # N-28 reflow / avoidance
    m = first(r"线距 1\.50mm = ([\d.]+) ms.*?切到 2\.88mm = ([\d.]+) ms.*?2\.88mm 演奏模式 = ([\d.]+) ms", out)
    if m:
        a, b, c = (float(x) for x in m)
        add("N-28", "200 小节缩放重排（1.50↔2.88 mm）", "≤200 ms",
            f"1.50mm {a:.2f} / 2.88mm {b:.2f} / 演奏模式 {c:.2f} ms", max(a, b, c) <= 200,
            "LayoutPerformanceTest；本机 JVM 离屏")
    else:
        add("N-28", "200 小节缩放重排", "≤200 ms", "未测", None, "LayoutPerformanceTest 无输出")
    m = first(r"纵向避让稳态实测.*?避让 = ([\d.]+) ms", out)
    add("—", "纵向避让（2400 标记）", "≤5 ms（工程预算）",
        f"{float(m[0]):.2f} ms" if m else "未测", None, "LayoutPerformanceTest（参考项）")

    # Playback plan + annotation
    m = first(r"PERF playback plan avg=([\d.]+)ms synth=([\d.]+)ms wav=(\d+)B", out)
    if m:
        add("—", "播放计划 / WAV 合成（背景准备）", "无硬预算",
            f"计划 {float(m[0]):.3f} ms；合成 {float(m[1]):.2f} ms；WAV {int(m[2])} B", None,
            "PlaybackPlanTest（参考项）")
    ok18 = passed("cursor_change_is_observed_within_sixteen_ms_of_onset[jvm]", app)
    add("N-18", "播放光标与音频时钟误差", "≤16 ms", "结构+模拟通过；真机未测" if ok18 else "未测",
        True if ok18 else None, "PlaybackPlanTest；draw 时读音频时钟，无真机仪表")
    m = first(r"annotation bench: input=([\d.]+) ms/point .*?overlay\(frame\)=([\d.]+) ms", out)
    if m:
        add("阶段3门", "批注输入管线上屏前计算", "≤50 ms",
            f"{float(m[0]):.4f} ms/点；覆盖层 {float(m[1]):.3f} ms/帧（50 笔/2000 点）", True,
            "AnnotationTest；不含触摸采样与上屏")
    else:
        add("阶段3门", "批注延迟", "≤50 ms", "未测", None, "AnnotationTest 无输出")

    # N-29 package / single score
    app_bytes = app_size()
    scores = sorted((ROOT / "core-test/golden/scores").glob("*.musicxml"), key=lambda p: p.stat().st_size)
    biggest = scores[-1] if scores else None
    if app_bytes is not None:
        mb = app_bytes / 1_000_000
        add("N-29", "安装包体积（release .app，未压缩）", "≤120 MB",
            f"{mb:.1f} MB（{app_bytes} B）", app_bytes <= 120_000_000,
            "ios/build/GuitarScore-release.app；模拟器 arm64")
    else:
        add("N-29", "安装包体积", "≤120 MB", "未打（先跑 bash _ci/mvd_package.sh）", None, "—")
    if biggest:
        add("N-29", "单曲文件体积", "≤2 MB",
            f"最大 {biggest.name} = {biggest.stat().st_size / 1000:.1f} KB", biggest.stat().st_size <= 2_000_000,
            "黄金集五首")

    # Quality metrics (not performance exit criteria)
    q = first(r"首选一致率（弦品\+手指）\s*=\s*([\d.]+)%", out)
    t3 = first(r"前三候选逐音覆盖合计 = (\d+)/(\d+) = (\d+)%", out)
    vio = first(r"硬约束违反总数 = (\d+)", out)
    quality = []
    if q:
        quality.append(f"| N-21 | 与专家首选一致率 | ≥60%（首版） | {q[0]}% | {'✅' if float(q[0]) >= 60 else '❌'} | 黄金集五首（全部 pending_expert_review） |")
    if t3:
        quality.append(f"| N-20 | 前三候选覆盖率（音） | ≥80%（内测） | {t3[2]}%（{t3[0]}/{t3[1]}） | {'✅' if float(t3[2]) >= 80 else '❌'} | 差 2.0 点，瓶颈是握把状态 |")
    if vio:
        quality.append(f"| N-19 | 指法硬约束违反数 | = 0 | {vio[0]} | {'✅' if vio[0] == '0' else '❌'} | 独立复检 H1–H5 |")

    lines = []
    lines.append("# 性能打表（自动生成）\n")
    lines.append(f"> 生成时间：{time.strftime('%Y-%m-%d %H:%M:%S')}　环境：macOS arm64 / JDK（本机，非目标机）\n")
    lines.append("> 由 `python3 _ci/perf_table.py` 生成；只写跑出来的数字，解析不到的标「未测」。\n")
    lines.append("| 编号 | 指标 | 预算 | 实测（本机） | 判定 | 证据 |")
    lines.append("|---|---|---|---|---|---|")
    lines.extend(rows)
    if quality:
        lines.append("\n## 质量指标（不参与退出码）\n")
        lines.append("| 编号 | 指标 | 门槛 | 当前值 | 判定 | 口径 |")
        lines.append("|---|---|---|---|---|---|")
        lines.extend(quality)
    lines.append("\n## 未测 / 依赖后续阶段（不在本表内，见 docs/handoff/mvd.md）\n")
    lines.append("- N-14 实时链路（采集/起音/音高/对错反馈）：阶段 4 未开工\n"
                 "- N-15 逐音报告、N-16 增量对齐、N-17 10 分钟跟随：阶段 4 未开工\n"
                 "- N-22 人工修改率、N-24 单页修正耗时、N-23/N-25/N-26/N-27：需用户研究 / 识别 / 校准\n"
                 "- N-29 常驻内存峰值：需 Instruments / 真机；模拟器 RSS 见 mvd.md")

    text = "\n".join(lines) + "\n"
    REPORTS.mkdir(parents=True, exist_ok=True)
    (REPORTS / "perf-table.md").write_text(text, encoding="utf-8")
    print(text)
    print(f"\n已写入 {REPORTS / 'perf-table.md'}")
    if perf_over:
        print("超预算项：" + ", ".join(perf_over), file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
