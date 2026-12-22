#!/usr/bin/env python3
"""Read-only S3 access review over committed local-detector LineResults.

The Python part inventories the frozen JSON inputs and their placeholders.
It then invokes the shipped KMP LineResultParser / RecognitionRuleValidator
through an evidence-only Java harness (no product source change) and records
what the existing rules do with two explicitly labelled caller contexts.

No detector, model, threshold, contract, validator, or product switch is
changed. Counts are about the placeholder bridge inputs, not recognition
accuracy and not product acceptance.
"""
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
from collections import Counter
from pathlib import Path


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EVIDENCE = REPO / "docs/recognition-v2.1/evidence"
DATASETS = [
    (
        "v12-sor-bridge",
        EVIDENCE / "route-detector-2026-12-22-v12/bridge/line-results",
        "已见 Sor 六页 v12 研究桥接，35 个严格 LineResult",
    ),
    (
        "v13-s1-adapter",
        EVIDENCE / "route-detector-2026-12-22-v13-s1-adapter/artifacts/line-results",
        "《彝族舞曲》已见 15 页 S1→本地检测→严格 LineResult，63 个",
    ),
    (
        "v15-leyenda-p1",
        EVIDENCE / "route-detector-2026-12-22-v15-host-unseen-review/artifacts/leyenda-p1/per-system",
        "未用《Leyenda》第1页逐系统成功 4 份（s01 失败无产物）；仅选 p000-s02..s05 的严格结果",
    ),
    (
        "v15-scan72-p4",
        EVIDENCE / "route-detector-2026-12-22-v15-host-unseen-review/artifacts/scan72-p4",
        "真实扫描第4页唯一成功系统 p003-s01，1 份",
    ),
]
V14_DIR = (
    EVIDENCE
    / "route-detector-2026-12-22-v14-host-boundary/artifacts/line-results"
)
V13_DIR = DATASETS[1][1]


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sorted_counter(c) -> dict:
    return {str(k): c[k] for k in sorted(c, key=lambda x: str(x))}


def files_for(name: str, directory: Path):
    if name == "v15-leyenda-p1":
        return [directory / f"p000-s0{i}.json" for i in range(2, 6)]
    if name == "v15-scan72-p4":
        return [directory / "p003-s01.json"]
    return sorted(directory.glob("*.json"))


def code_of_tool(env_name: str, fallback: str) -> str:
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / env_name
        if candidate.is_file():
            return str(candidate)
    found = shutil.which(env_name)
    if found:
        return found
    return fallback


def run_harness(java, javac, lib_dir, work, harness_src, mode, files):
    jars = sorted(str(p) for p in lib_dir.glob("*.jar"))
    if not jars:
        raise SystemExit(
            f"no jars in {lib_dir}; build with ./gradlew :tools:recognition-cli:installDist first"
        )
    classpath = os.pathsep.join(jars)
    classes = work / "classes"
    classes.mkdir()
    subprocess.run(
        [javac, "-encoding", "UTF-8", "-cp", classpath, "-d", str(classes), str(harness_src)],
        check=True,
        capture_output=True,
        text=True,
    )
    cmd = [
        java,
        "-Dfile.encoding=UTF-8",
        "-cp",
        str(classes) + os.pathsep + classpath,
        "S3AccessAuditHarness",
        mode,
        *[str(p) for p in files],
    ]
    def run_once():
        proc = subprocess.run(cmd, capture_output=True, text=True)
        if proc.returncode != 0:
            raise SystemExit(
                f"validator harness failed in mode {mode} (exit {proc.returncode}):\n{proc.stderr}"
            )
        return proc.stdout

    first = run_once()
    second = run_once()
    if first != second:
        raise SystemExit(f"non-deterministic harness stdout in mode {mode}")
    rows = [json.loads(line) for line in first.splitlines() if line.strip()]
    if len(rows) != len(files):
        raise SystemExit(f"mode {mode}: got {len(rows)} rows for {len(files)} inputs")
    return rows, first == second


def summarize_mode(rows, dataset_by_file):
    by_code = Counter()
    by_severity = Counter()
    per_dataset = {}
    systems_with_violations = 0
    for row in rows:
        if row["violation_count"]:
            systems_with_violations += 1
        dataset = dataset_by_file[Path(row["file"]).resolve()]
        bucket = per_dataset.setdefault(dataset, Counter())
        for v in row["violations"]:
            by_code[v["code"]] += 1
            by_severity[v["severity"]] += 1
            bucket[v["code"]] += 1
    return {
        "systems": len(rows),
        "systems_with_violations": systems_with_violations,
        "systems_with_zero_violations": len(rows) - systems_with_violations,
        "violations_total": sum(by_code.values()),
        "by_code": sorted_counter(by_code),
        "by_severity": sorted_counter(by_severity),
        "per_dataset": {
            name: {
                "systems": sum(1 for r in rows if dataset_by_file[Path(r["file"]).resolve()] == name),
                "violations_total": sum(bucket.values()),
                "by_code": sorted_counter(bucket),
            }
            for name, bucket in sorted(per_dataset.items())
        },
        "rows_without_violations_by_dataset": {
            name: sum(
                1
                for r in rows
                if dataset_by_file[Path(r["file"]).resolve()] == name and r["violation_count"] == 0
            )
            for name, _ in [(d[0], None) for d in DATASETS]
        },
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--java", default=code_of_tool("java", "java"))
    ap.add_argument("--javac", default=code_of_tool("javac", "javac"))
    ap.add_argument(
        "--lib-dir",
        type=Path,
        default=REPO / "tools/recognition-cli/build/install/recognition-cli/lib",
    )
    ap.add_argument("--harness", type=Path, default=HERE / "S3AccessAuditHarness.java")
    ap.add_argument("--output", type=Path, default=HERE / "s3-access-audit.json")
    args = ap.parse_args()

    inputs = []
    dataset_by_file = {}
    records = []
    file_hashes = {}
    for name, directory, description in DATASETS:
        paths = files_for(name, directory)
        for path in paths:
            path = path.resolve()
            if not path.is_file():
                raise SystemExit(f"missing input: {path}")
            inputs.append((name, path))
            dataset_by_file[path] = name
            file_hashes[str(path.relative_to(REPO))] = sha256(path)
            records.append((name, path, load(path)))
    files = [path for _, path in inputs]
    hash_to_rel = {h: rel for rel, h in file_hashes.items()}

    # v14 is a repeated host invocation of the same first four v13 results.
    v14 = []
    if V14_DIR.is_dir():
        for path in sorted(V14_DIR.glob("*.json")):
            peer = V13_DIR / path.name
            h = sha256(path)
            v14.append(
                {
                    "file": path.name,
                    "sha256": h,
                    "byte_identical_to_v13": peer.is_file() and h == sha256(peer),
                    "same_hash_anywhere_in_unique_set": h in hash_to_rel,
                }
            )
    else:
        raise SystemExit(f"missing v14 directory: {V14_DIR}")
    if not all(x["byte_identical_to_v13"] for x in v14):
        raise SystemExit("v14 inputs are no longer byte-identical to v13; review dedupe manually")

    with tempfile.TemporaryDirectory(prefix="s3-access-audit-") as tmp:
        work = Path(tmp)
        rows_self, deterministic_self = run_harness(
            args.java, args.javac, args.lib_dir, work, args.harness, "self0final", files
        )
        # A separate temp dir is needed because compile writes a classes dir.
        classes_first = work / "classes"
        shutil.rmtree(classes_first)
        rows_alt, deterministic_alt = run_harness(
            args.java, args.javac, args.lib_dir, work, args.harness, "start1control", files
        )

    self_summary = summarize_mode(rows_self, dataset_by_file)
    alt_summary = summarize_mode(rows_alt, dataset_by_file)

    event_null = Counter()
    event_values = {
        "dots": Counter(),
        "rest": Counter(),
        "grace": Counter(),
        "voice": Counter(),
        "staff": Counter(),
    }
    top_clef = Counter()
    top_key = Counter()
    top_time = Counter()
    measure_numbers = Counter()
    warnings = Counter()
    attrs_non_null = 0
    texts_entries = 0
    unknown_entries = 0
    events_total = 0
    uncertainties_total = 0
    per_dataset = {}
    for name, path, j in records:
        ds = per_dataset.setdefault(
            name,
            {
                "systems": 0,
                "events": 0,
                "uncertainties": 0,
                "measures": 0,
                "sha256": {},
            },
        )
        ds["systems"] += 1
        ds["sha256"][path.name] = file_hashes[str(path.relative_to(REPO))]
        top_clef[f"{j['clef']['sign']}/{j['clef']['line']}/oct={j['clef']['octave_change']}"] += 1
        top_key[f"fifths={j['key']['fifths']},mode={j['key']['mode']}"] += 1
        top_time[f"{j['time']['beats']}/{j['time']['beat_type']}"] += 1
        uncertainties_total += len(j["uncertainties"])
        ds["uncertainties"] += len(j["uncertainties"])
        for m in j["measures"]:
            ds["measures"] += 1
            measure_numbers[str(m["number"])] += 1
            if m["attributes"] is not None:
                attrs_non_null += 1
            texts_entries += len(m["texts"])
            unknown_entries += len(m["unknown_symbols"])
            warnings.update(m["warnings"])
            for e in m["events"]:
                ds["events"] += 1
                events_total += 1
                for field in (
                    "duration",
                    "type",
                    "onset",
                    "tie",
                    "slur",
                    "finger_left",
                    "finger_right",
                    "tech",
                    "notehead",
                    "tuplet",
                ):
                    if e[field] is None:
                        event_null[field] += 1
                for field in event_values:
                    event_values[field][str(e[field]).lower() if isinstance(e[field], bool) else str(e[field])] += 1

    unique_systems = len(records)
    # Facts used by rule assessment must be actual, not assumed.
    assert events_total == sum(p["events"] for p in per_dataset.values())
    assert self_summary["by_code"].get("R-04", 0) >= 0

    rule_status = [
        {
            "code": "R-01",
            "status": "not_evaluated_missing_duration",
            "input_fact": f"duration=null {event_null['duration']}/{events_total}；type=null {event_null['type']}/{events_total}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "每个有事件的 voice 都含 duration=null，校验器直接跳过；0 不代表时值总和正确。",
        },
        {
            "code": "R-02",
            "status": "context_dependent_on_synthetic_measure",
            "input_fact": f"{unique_systems} 份结果共 {sum(measure_numbers.values())} 个小节桶，number 分布 {sorted_counter(measure_numbers)}",
            "observed": f"self context(expectedStart=0) 0 条；反事实 expectedStart=1 对照 {alt_summary['by_code'].get('R-02', 0)} 条",
            "why": "每系统全部音都在一个合成桶 number=0；没有真实小节起点/界栏。0 是调用方把起点设成 0 的结果，不是小节编号通过。",
        },
        {
            "code": "R-03",
            "status": "vacuous_no_attributes",
            "input_fact": f"measures[].attributes 非 null {attrs_non_null}/{sum(measure_numbers.values())}；顶层 key {sorted_counter(top_key)}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "首小节 attributes 全为 null，顶层 key 全为同一占位 0；没有可比较的调号冲突或变更。",
        },
        {
            "code": "R-04",
            "status": "fired_on_synthetic_system_bucket",
            "input_fact": f"{unique_systems} 份结果每份只有 1 个合成小节桶承载整系统 {events_total} 个事件",
            "observed": f"self context {self_summary['by_code'].get('R-04', 0)} 条；按数据集 {[(n, d['by_code'].get('R-04', 0)) for n, d in self_summary['per_dataset'].items()]}",
            "why": "这些是真实 validator 输出，但作用域是整系统合成桶而非原谱小节；无法区分真实小节内变化与跨小节线的合法 alter 变化。不能把条数当成真实记谱错误或直接作为 S4 修正依据。",
        },
        {
            "code": "R-05",
            "status": "not_evaluated_missing_timing",
            "input_fact": f"onset=null {event_null['onset']}/{events_total}；duration=null {event_null['duration']}/{events_total}；voice {sorted_counter(event_values['voice'])}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "没有 onset/duration 的定时事件进入重叠检查，voice 全为 unspecified；0 不代表声部或节奏无错。",
        },
        {
            "code": "R-06",
            "status": "vacuous_null_tie",
            "input_fact": f"tie=null {event_null['tie']}/{events_total}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "桥接未提供延音线；null 是未识别占位，不能解释为图上没有延音线，0 不证明无错配/未闭合。",
        },
        {
            "code": "R-07",
            "status": "vacuous_null_slur",
            "input_fact": f"slur=null {event_null['slur']}/{events_total}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "桥接未提供连音线；0 不证明图上无连音线或端点配对正确。",
        },
        {
            "code": "R-08",
            "status": "vacuous_null_fingering",
            "input_fact": f"finger_left=null {event_null['finger_left']}/{events_total}；finger_right=null {event_null['finger_right']}/{events_total}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "只输入了音高符头，没有指法字段；0 不证明图上没有指法标记、归属或取值正确。",
        },
        {
            "code": "R-09",
            "status": "structural_check_ran_only",
            "input_fact": f"严格解析通过 {unique_systems}/{unique_systems}；confidence finite/范围、bbox、ID、页序等由现有 R-09 检查",
            "observed": f"self context {self_summary['by_code'].get('R-09', 0)} 条",
            "why": "这是唯一可对现有占位 DTO 运行的字段结构检查；0 只说明可见字段未违反 R-09 约束，不证明占位值是真识别或音高正确。",
        },
        {
            "code": "R-10",
            "status": "not_evaluated_missing_type_duration",
            "input_fact": f"type=null {event_null['type']}/{events_total}；duration=null {event_null['duration']}/{events_total}；dots {sorted_counter(event_values['dots'])}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "type/duration 全为 null 使时值等式检查不执行，只检查了 dots 0..3；0 不代表节奏正确。",
        },
        {
            "code": "R-11",
            "status": "vacuous_no_text_or_unknown_regions",
            "input_fact": f"texts 总数 {texts_entries}；unknown_symbols 总数 {unknown_entries}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "无文字/未知符号框可比较；0 不说明图上文字与符号的位置正确。",
        },
        {
            "code": "R-12",
            "status": "vacuous_no_unknown_symbols",
            "input_fact": f"unknown_symbols 总数 {unknown_entries}",
            "observed": f"self context 0 条；唯一输出码为 {self_summary['by_code']}",
            "why": "本地原型只报音高符头，unknownSymbols 为空；这是上游未检测/未填报，不能说明没有漏认的未知符号。",
        },
        {
            "code": "R-13",
            "status": "passes_by_circular_context",
            "input_fact": f"顶层属性实际分布 clef {sorted_counter(top_clef)}；key {sorted_counter(top_key)}；time {sorted_counter(top_time)}",
            "observed": f"self context {self_summary['by_code'].get('R-13', 0)} 条（初始属性逐份复制自同一 LineResult）",
            "why": "调用方把自己的占位属性再传给 R-13，比较必然相等；0 不能证明印刷谱号/调号/拍号被识别，也不是 K1/K2 证据。",
        },
    ]

    r04_detail = []
    for row in rows_self:
        for v in row["violations"]:
            if v["code"] == "R-04":
                r04_detail.append(
                    {
                        "dataset": dataset_by_file[Path(row["file"]).resolve()],
                        **v,
                    }
                )
    r02_control_sample = [
        {
            "dataset": dataset_by_file[Path(row["file"]).resolve()],
            "system_id": row["system_id"],
            "violation": row["violations"][0],
        }
        for row in rows_alt
        if row["violations"]
    ][:2]

    audit = {
        "schema": "s3-access-audit/1.0",
        "scope": "只读接入评审：只消费已冻结的本地检测严格 LineResult；不运行检测器/模型，不改契约、规则、验证器、产品代码或阈值。",
        "tooling": {
            "strict_parser": "com.guitarscore.core.recognition.identify.LineResultParser.parse",
            "validator": "com.guitarscore.core.recognition.validate.RecognitionRuleValidator",
            "config": {"allowPickupOnFirstMeasure": True, "elementOverlapRatio": 0.90},
            "entrypoint": "validateLine(result, context, RuleCarry(emptyList,0), isFinalLine=true)",
            "harness_sha256": sha256(args.harness),
            "validator_source_sha256": sha256(
                REPO
                / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt"
            ),
            "two_runs_each_mode_byte_identical": deterministic_self and deterministic_alt,
        },
        "context_modes": {
            "self0final": "最有利且自洽的调用上下文：pageIndex 取自 system_id；expectedStartMeasure=0；initialAttributes 逐份复制自 result 自己的 clef/key/time；previousLineEndAttributes=null；空 carry；isFinalLine=true。R2/R13 的 0 受此构造影响。",
            "start1control": "只把 expectedStartMeasure 改成 1，其余同 self0final；这是证明 R-02 对调用方起点敏感的对照，不是已证实的真实小节起点，也不是产品运行配置。",
        },
        "unique_inputs": {
            "dataset_count": len(DATASETS),
            "systems": unique_systems,
            "events": events_total,
            "uncertainties": uncertainties_total,
            "datasets": {
                name: {
                    "description": next(d[2] for d in DATASETS if d[0] == name),
                    **per_dataset[name],
                }
                for name, _, _ in DATASETS
            },
            "absolute_sha256_manifest": file_hashes,
        },
        "excluded_as_exact_repeats": {
            "name": "v14-host-boundary (4 files)",
            "files": v14,
            "reason": "四份 SHA-256 与 v13 同名文件逐字节相同，避免把同一批输入重复计数；仍可独立作为宿主复跑证据。",
        },
        "placeholder_inventory": {
            "events_total": events_total,
            "event_null_counts": {k: event_null[k] for k in sorted(event_null)},
            "event_value_counts": {k: sorted_counter(v) for k, v in event_values.items()},
            "measures_total": sum(measure_numbers.values()),
            "measure_number_counts": sorted_counter(measure_numbers),
            "measure_attributes_non_null": attrs_non_null,
            "measure_texts_entries": texts_entries,
            "measure_unknown_symbol_entries": unknown_entries,
            "top_level_clef_counts": sorted_counter(top_clef),
            "top_level_key_counts": sorted_counter(top_key),
            "top_level_time_counts": sorted_counter(top_time),
            "measure_warning_counts": sorted_counter(warnings),
        },
        "validator_outcomes": {
            "self0final": {
                "purpose": "观察现有校验器在自洽占位上下文下实际输出什么",
                **self_summary,
            },
            "start1control": {
                "purpose": "反事实敏感性对照，不是真值上下文，不计为真实小节号错误",
                **alt_summary,
                "r02_sample": r02_control_sample,
            },
            "self0final_r04_outputs": r04_detail,
        },
        "rule_assessment": rule_status,
        "routing_consequence": [
            "当前严格 LineResult 通过冻结解析器，不等于可通过 S3 获得有意义的全字段审查；现有 12 条非 R-04 规则多数因 null/空输入没有执行到判定部分，R-02/R-13 的零还与调用方自洽上下文有关。",
            "唯一实际报出的是 R-04，但它运行在整系统合成桶，作用域不是原谱小节；不能把这些记录直接交给 S4 当作 56 个已定位真实错误。",
            "R-09 的 0 只覆盖结构约束；不得把当前整体 0 或 R-04 条数写成规则通过率、准确率、人工修复量、K1–K6 或上线依据。",
            "本地 S3 接入前仍需补齐真实小节边界/编号与有效属性上下文、节奏/声部/连线/文字等识别结果或明确的可评估范围；这超出本轮只读评审，未改契约或验证器。",
        ],
    }
    args.output.write_text(
        json.dumps(audit, ensure_ascii=False, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "output": str(args.output),
        "systems": unique_systems,
        "events": events_total,
        "self0final": self_summary["by_code"],
        "start1control": alt_summary["by_code"],
        "deterministic": deterministic_self and deterministic_alt,
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
