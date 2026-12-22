#!/usr/bin/env python3
"""v53 read-only decision-brief evidence for page result encoding and page bundle.

This script:
1. records the current single-line-only KMP surface with source anchors;
2. runs the already installed KMP single-line encoder/bundle builder on
   synthetic values through ProbeEvidenceEncoders.java in two fresh JVMs;
3. builds an ILLUSTRATIVE, explicitly non-contract page-result byte example
   from v52's synthetic lines and independently recomputes its hash and
   lexical sensitivity.

It does NOT implement or call a page result encoder, page finalizer, page
bundle builder, or verifier. It writes no product/KMP/contract files and
calls no model/network.
"""
from __future__ import annotations

import copy
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
FIXTURE_DIR = HERE.parent / "route-detector-2026-12-22-v52-multisystem-aggregation-fixture"
FIXTURE = FIXTURE_DIR / "multisystem-aggregation-fixture-v52.json"
EVIDENCE_JSON = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionEvidenceJson.kt"
EVIDENCE_SCHEMA = REPO / "contracts/recognition/schema/recognition-evidence.schema.json"
INSTALLED_LIB = REPO / "tools/recognition-cli/build/install/recognition-cli/lib"
RECOGNITION_JAR = INSTALLED_LIB / "recognition-cli-0.1.0-SNAPSHOT.jar"
RECOGNITION_IMPL_JAR = INSTALLED_LIB / "recognition-jvm-0.1.0-SNAPSHOT.jar"
PROBE = HERE / "ProbeEvidenceEncoders.java"
OUT = HERE / "page-encoding-options-v53.json"


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def file_sha(path: Path) -> str:
    return sha(path.read_bytes())


def compact_json(value: object) -> str:
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


def jdk_tool(name: str) -> str:
    home = os.environ.get("JAVA_HOME")
    candidates = []
    if home:
        candidates.append(Path(home) / "bin" / name)
    candidates.append(Path("/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home/bin") / name)
    for candidate in candidates:
        if candidate.exists():
            return str(candidate)
    raise RuntimeError(f"JDK 21 {name} not found; set JAVA_HOME")


def parse_probe(stdout: str) -> dict[str, dict[str, str]]:
    result: dict[str, dict[str, str]] = {}
    for line in stdout.splitlines():
        parts = line.split("\t")
        case_id = parts[0]
        values: dict[str, str] = {}
        for part in parts[1:]:
            key, value = part.split("=", 1)
            values[key] = value
        assert case_id not in result
        result[case_id] = values
    return result


def main() -> int:
    fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
    assert fixture["synthetic_only"] is True and fixture["not_contract"] is True
    manifest = fixture["page_manifest"]
    lines = fixture["lines"]
    assert [line["system_id"] for line in lines] == ["p000-s01", "p000-s02"]
    assert [s["system_id"] for s in sorted(manifest["systems"], key=lambda x: x["order"])] == [
        "p000-s01", "p000-s02"
    ]
    assert all(line["schema_version"] == "recognition.line_result/1.1" for line in lines)
    assert lines[0]["observations"][0]["kind"] == "accidental"
    assert lines[1]["observations"] == []

    # --- Static facts: existing surface is single-line; no page API exists. ---
    encoder_text = EVIDENCE_JSON.read_text(encoding="utf-8")
    encoder_lines = encoder_text.splitlines()
    builder_signature = [
        i + 1 for i, line in enumerate(encoder_lines)
        if line.strip() == "line: LineResult,"
    ]
    assert builder_signature, "expected single LineResult parameter in bundle builder"
    map_writer = [
        i + 1 for i, line in enumerate(encoder_lines)
        if "for ((k, v) in value)" in line
    ]
    assert map_writer, "expected arbitrary map writer in evidence encoder"
    page_symbols: dict[str, int] = {}
    common_main = REPO / "core/recognition/src/commonMain"
    files = sorted(p for p in common_main.rglob("*.kt"))
    all_main = "\n".join(p.read_text(encoding="utf-8") for p in files)
    for symbol in [
        "RecognitionPageFinalizer",
        "RecognitionPageEvidenceAssembler",
        "RecognitionPageResultJson",
        "RecognitionPageBundleBuilder",
    ]:
        count = all_main.count(symbol)
        assert count == 0, (symbol, count)
        page_symbols[symbol] = count
    schema_names = sorted(p.name for p in (REPO / "contracts/recognition/schema").glob("*.json"))
    assert not any("page-result" in n or "page_result" in n for n in schema_names)

    schema = json.loads(EVIDENCE_SCHEMA.read_text(encoding="utf-8"))
    before_after = schema["$defs"]["correction"]["properties"]
    assert "object" in before_after["before"]["anyOf"][1]["type"]
    assert "object" in before_after["after"]["anyOf"][1]["type"]

    # --- Dynamic probe against installed jars, two separate JVM processes. ---
    jars = sorted(INSTALLED_LIB.glob("*.jar"))
    assert jars
    cp = os.pathsep.join(str(p) for p in jars)
    probe_outputs: list[str] = []
    with tempfile.TemporaryDirectory(prefix="gs-v53-") as tmp_name:
        tmp = Path(tmp_name)
        classes = tmp / "classes"
        classes.mkdir()
        javac = subprocess.run(
            [jdk_tool("javac"), "-cp", cp, "-d", str(classes), str(PROBE)],
            text=True, capture_output=True, check=False,
        )
        assert javac.returncode == 0, javac.stderr
        line_paths: list[str] = []
        for i, line in enumerate(lines):
            path = tmp / f"line{i + 1}.json"
            path.write_text(json.dumps(line, ensure_ascii=False), encoding="utf-8")
            line_paths.append(str(path))
        for _ in range(2):
            run = subprocess.run(
                [jdk_tool("java"), "-cp", f"{cp}{os.pathsep}{classes}",
                 "ProbeEvidenceEncoders", *line_paths],
                text=True, capture_output=True, check=False,
            )
            assert run.returncode == 0, run.stderr
            assert run.stderr == ""
            probe_outputs.append(run.stdout)
    assert probe_outputs[0] == probe_outputs[1]
    probe = parse_probe(probe_outputs[0])
    assert set(probe) == {"MAP_INSERTION_ORDER", "OPAQUE_RESULT_ACCEPTED", "HASH_MISMATCH_REJECTED"}
    m = probe["MAP_INSERTION_ORDER"]
    assert m["beforeMapEquals"] == "true" and m["dtoEquals"] == "true"
    assert m["encodedEqual"] == "false" and m["ascendingLen"] == m["descendingLen"]
    assert m["ascendingSha256"] != m["descendingSha256"]
    opaque = probe["OPAQUE_RESULT_ACCEPTED"]
    assert opaque["resultText"] == "{}"
    assert opaque["line1SystemId"] == "p000-s01" and opaque["line2SystemId"] == "p000-s02"
    assert opaque["line1Accepted"] == "true" and opaque["line2Accepted"] == "true"
    assert opaque["lineFingerprintsDiffer"] == "true"
    assert opaque["evidenceActuallyContainsLine1Id"] == "false"
    assert opaque["evidenceActuallyContainsLine1EventId"] == "false"
    assert opaque["fileNames"] == "evidence.json,result.json,checksums.json"
    rejected = probe["HASH_MISMATCH_REJECTED"]
    assert rejected["rejected"] == "true" and rejected["exceptionClass"] == "java.lang.IllegalArgumentException"
    assert rejected["bundleShaDependsOnLineFingerprint"] == "true"

    # --- Illustrative candidate result bytes. NOT a contract, NOT a real result. ---
    def make_candidate(manifest_obj: dict, line_objs: list[dict]) -> dict:
        manifest_bytes = compact_json(manifest_obj).encode("utf-8")
        return {
            "schema_version": "recognition.page_result/1.0",
            "page_index": manifest_obj["page_index"],
            "page_id": manifest_obj["page_id"],
            "source_hash": manifest_obj["source"]["file_hash"],
            "preprocess_version": manifest_obj["preprocess_version"],
            "manifest_sha256": sha(manifest_bytes),
            "lines": line_objs,
        }

    candidate = make_candidate(copy.deepcopy(manifest), copy.deepcopy(lines))
    assert list(candidate) == [
        "schema_version", "page_index", "page_id", "source_hash",
        "preprocess_version", "manifest_sha256", "lines",
    ]
    result_text = compact_json(candidate)
    result_bytes = result_text.encode("utf-8")
    result_sha = sha(result_bytes)
    # Re-read the stored illustrative text and compare the DTO-shaped value;
    # this is only a Python JSON round trip, not a product strict parser.
    assert json.loads(result_text) == candidate
    second = compact_json(make_candidate(json.loads(FIXTURE.read_text())["page_manifest"], json.loads(FIXTURE.read_text())["lines"]))
    assert second == result_text

    # Lexical changes that do not alter the parsed JSON value.
    pretty = json.dumps(candidate, ensure_ascii=False, indent=2)
    trailing_newline = result_text + "\n"
    bom_bytes = b"\xef\xbb\xbf" + result_bytes
    # Same numeric value with a different JSON token spelling (0.9 -> 0.900).
    number_spelling = result_text.replace('"confidence":0.9', '"confidence":0.900', 1)
    assert number_spelling != result_text and json.loads(number_spelling) == candidate
    lexical = {
        "repeatSameConstruction": {"bytesEqual": True, "sha256": result_sha},
        "prettyPrintedSameValue": {"bytesEqual": pretty.encode() == result_bytes, "sha256": sha(pretty.encode())},
        "trailingNewline": {"bytesEqual": trailing_newline.encode() == result_bytes, "sha256": sha(trailing_newline.encode())},
        "utf8BomPrefix": {"bytesEqual": bom_bytes == result_bytes, "sha256": sha(bom_bytes)},
        "number0_9Spelled0_900": {"bytesEqual": number_spelling.encode() == result_bytes, "sha256": sha(number_spelling.encode()), "parsedJsonEqual": True},
    }
    assert lexical["prettyPrintedSameValue"]["bytesEqual"] is False
    assert lexical["trailingNewline"]["bytesEqual"] is False
    assert lexical["utf8BomPrefix"]["bytesEqual"] is False
    assert lexical["number0_9Spelled0_900"]["bytesEqual"] is False

    # Semantic changes that must change the result hash.
    changed_obs = copy.deepcopy(candidate)
    assert changed_obs["lines"][0]["observations"][0]["glyph"] == "sharp"
    changed_obs["lines"][0]["observations"][0]["glyph"] = "natural"
    changed_field = copy.deepcopy(candidate)
    changed_field["lines"][0]["measures"][0]["events"][0]["confidence"] = 0.8
    reordered = copy.deepcopy(candidate)
    reordered["lines"] = list(reversed(reordered["lines"]))
    dropped = copy.deepcopy(candidate)
    dropped["lines"] = dropped["lines"][:1]
    extra = copy.deepcopy(candidate)
    extra["lines"].append(copy.deepcopy(extra["lines"][0]))
    semantic = {}
    for name, value in [
        ("observationGlyphSharpToNatural", changed_obs),
        ("eventConfidence0_9To0_8", changed_field),
        ("linesReversed", reordered),
        ("oneLineDropped", dropped),
        ("duplicateExtraLine", extra),
    ]:
        bytes_ = compact_json(value).encode("utf-8")
        assert bytes_ != result_bytes
        semantic[name] = {"bytesEqual": False, "sha256": sha(bytes_), "shaChanged": sha(bytes_) != result_sha}

    report = {
        "audit": "V21-203/S5-Q-02 v53 page result encoding and page bundle options",
        "status": "read-only decision brief; candidate shapes are not contracts and are not implemented",
        "plan_source": "IMPLEMENTATION-PLAN V21-203 v52 next item; AC-21/AC-22; POL-01; Q-02-G3 still pending",
        "scope": {
            "modified_product_or_kmp_or_contracts": False,
            "page_result_encoder_implemented": False,
            "page_finalizer_implemented_or_called": False,
            "page_bundle_implemented_or_called": False,
            "real_recognition_or_model_calls": 0,
            "new_d_warranting": "D-089 (existing single-line evidence encoder map-order sensitivity; registered not fixed)",
        },
        "inputs": {
            "v52_fixture": {"path": str(FIXTURE.relative_to(REPO)), "sha256": file_sha(FIXTURE)},
            "existing_evidence_encoder": {"path": str(EVIDENCE_JSON.relative_to(REPO)), "sha256": file_sha(EVIDENCE_JSON)},
            "frozen_evidence_schema": {"path": str(EVIDENCE_SCHEMA.relative_to(REPO)), "sha256": file_sha(EVIDENCE_SCHEMA)},
            "installed_recognition_cli_jar": {"path": str(RECOGNITION_JAR.relative_to(REPO)), "sha256": file_sha(RECOGNITION_JAR)},
            "installed_recognition_impl_jar": {"path": str(RECOGNITION_IMPL_JAR.relative_to(REPO)), "sha256": file_sha(RECOGNITION_IMPL_JAR)},
            "probe_source": {"path": str(PROBE.relative_to(REPO)), "sha256": file_sha(PROBE)},
        },
        "existing_surface": {
            "contract_schema_files": schema_names,
            "page_result_schema_present": False,
            "page_symbol_occurrences_in_core_main": page_symbols,
            "bundle_builder_single_line_parameter_anchor": {
                "file": str(EVIDENCE_JSON.relative_to(REPO)), "lines": builder_signature,
                "fact": "RecognitionEvidenceBundleBuilder.build accepts RecognitionEvidence + one LineResult + optional resultJson; it computes lineResultFingerprint(line).",
            },
            "arbitrary_object_writer_anchor": {
                "file": str(EVIDENCE_JSON.relative_to(REPO)), "lines": map_writer,
                "fact": "writeAny iterates a Map in its iteration order; correction before/after schema allows object.",
            },
            "evidence_schema_correction_before_after_allow_object": True,
        },
        "dynamic_probe_existing_single_line_kmp": {
            "executed": True,
            "jvm_runs": 2,
            "two_fresh_jvm_outputs_byte_equal": True,
            "synthetic_only": True,
            "cases": probe,
            "interpretation": [
                "MAP_INSERTION_ORDER: two equal Kotlin DTOs (before maps equal, evidence DTO equals=true) encode to different bytes solely from nested Map insertion order. The existing S4 construction uses linkedMapOf/associateWith and is currently stable; this probe synthetically attacks the public encoder's arbitrary before/after input, not a real result.",
                "OPAQUE_RESULT_ACCEPTED: the existing single-line builder accepts result text {} with matching declared hash for both distinct parsed lines; it checks hash agreement and computes a line fingerprint from a separately supplied line, but does not parse result or compare it to the line.",
                "HASH_MISMATCH_REJECTED: a declared hash not equal to supplied result text is rejected with IllegalArgumentException. This is the check that does exist.",
            ],
        },
        "illustrative_candidate_NOT_CONTRACT": {
            "synthetic_only": True,
            "not_contract": True,
            "implemented": False,
            "candidate_schema_version": "recognition.page_result/1.0",
            "envelope_field_order": list(candidate),
            "manifest_compact_bytes_sha256": candidate["manifest_sha256"],
            "result_utf8_bytes_length": len(result_bytes),
            "result_sha256": result_sha,
            "result_text": result_text,
            "python_json_roundtrip_equal": True,
            "note": "Python compact JSON preserving the v52 fixture's nested key order is used ONLY to illustrate envelope bytes and hashing. It is not a KMP canonical codec. The exact nested LineResult 1.0/1.1 field order, scalar/string rules and strict decoder are still for A0 to fix in a contract before implementation.",
            "lexical_sensitivity": lexical,
            "semantic_sensitivity": semantic,
            "manifest_membership": {
                "manifest_line_ids": ["p000-s01", "p000-s02"],
                "result_line_ids": [line["system_id"] for line in lines],
                "ordered_exact_match": True,
                "note": "A candidate result is expected to contain every manifest system exactly once in order; reversed/dropped/extra variants above are negative acceptance examples, not successful encodings.",
            },
        },
        "policy_recommendations_not_approved": {
            "POL-01_encoding": {
                "recommended": "C1 typed fixed-field-order compact UTF-8 JSON of a page envelope + per-line canonical 1.0/1.1 LineResult DTOs; SHA-256 over exact bytes; no BOM/trailing newline/insignificant whitespace.",
                "alternatives_rejected_now": ["embed caller-provided pretty JSON", "generic JCS/canonical map serializer", "reuse lineResultFingerprint as result hash"],
                "still_for_A0": "publish exact nested field order/scalar/string rules and implement strict decoder; cross-target byte goldens; do not claim AC-21 executed by this illustration.",
            },
            "manifest_binding": {
                "recommended": "page result includes manifest_sha256; page bundle includes exact manifest.json bytes; compare result fields and line membership/order to parsed manifest.",
                "why": "evidence.page_id/source_hash/preprocess_version and calls alone do not prove which manifest bytes/order/crops were accepted.",
            },
            "page_bundle": {
                "recommended": "distinct recognition.page_evidence_bundle/1 with exactly manifest.json, result.json, evidence.json, checksums.json; versioned checksums hashes the three payload files; bundle_sha256 computed over version+ordered file names+hashes including checksums.json.",
                "compatibility": "leave existing single-line recognition.evidence_bundle/1 builder unchanged and do not add line_fingerprint to the page bundle.",
                "still_for_A0": "choose final checksum field names/version string and add pure verifier; raw crop bytes stay outside minimal bundle.",
            },
            "evidence_canonicalization": {
                "recommended": "decide whether evidence.json is canonical and how correction before/after object keys are ordered; D-089 demonstrates existing encoder alone does not canonicalize equal maps.",
                "constraint": "do not silently change frozen evidence schema; if canonical evidence bytes are required, A0 revisits encoder behavior as its own tracked item after closure, not as part of this read-only round.",
            },
            "pol_02_to_06": "still open; finalizer only consumes explicit measured inputs and preserves given ledger/pending semantics; no fabricated zero/unknown defaults or reinterpretation of Q-06.",
        },
        "planned_acceptance_not_executed": {
            "note": "These are candidate conditions for AC-21/AC-22 after Q-02 approval and A0 contract; none is counted as executed in v53. Only the 3 existing-KMP probe cases above executed.",
            "ENC": [
                "ENC-01 two independently constructed equal synthetic pages produce identical compact bytes and SHA-256.",
                "ENC-02 stored bytes reparse to equal typed page DTO and re-encode to identical bytes; semantic loss or noncanonical bytes rejected.",
                "ENC-03 both LineResult 1.1 observations present and 1.0 lines without observations round-trip per their own version.",
                "ENC-04 any event/uncertainty/observation/null/array-order change changes result SHA; null is not omitted or changed to empty string.",
                "ENC-05 pretty whitespace, CRLF, trailing newline, BOM, key reordering and equivalent number spellings are not accepted as canonical stored result bytes.",
                "ENC-06 unknown fields/missing required/wrong line schema/1.0 with observations are rejected.",
                "ENC-07 lone surrogate or non-finite number if representable is rejected, not lossy-replaced.",
                "ENC-08 JVM/iOS/Android common tests pin identical UTF-8 bytes for non-ASCII, escapes, nulls and boundary numeric values.",
            ],
            "BND": [
                "BND-01 valid synthetic page bundle builds with exact four names/version; checksums/payload hashes and bundle_sha256 recompute.",
                "BND-02 changing result/evidence/manifest bytes or checksum alone is rejected on verify.",
                "BND-03 semantic tamper with matching internal hash changes the expected external bundle_sha256; no signature/authenticity claim without an external trusted anchor.",
                "BND-04 line order/membership, missing/failed/extra line, cross-page line or wrong crop hash is rejected.",
                "BND-05 result/evidence/manifest disagree on page index/id/source/preprocess/manifest/result hash is rejected.",
                "BND-06 extra/duplicate/traversal filename, missing file or wrong bundle version is rejected.",
                "BND-07 result is ready only after strict typed parsing and canonical-byte equality; opaque JSON matching a declared hash is insufficient.",
                "BND-08 no result file when result hash null; a page is not built from partial/failed outcomes or a runner completed flag alone.",
                "BND-09 unknown cost remains null and given unresolved pending/observations remain present; only provider-issued stage timings/wall time are copied.",
                "BND-10 independent helper in audit recomputes the whole hash chain from stored bytes; manifest/result/evidence round-trip equality checked.",
            ],
        },
        "limits": [
            "No recognition accuracy, latency, K1-K6, S5 completion or finalizer acceptance is claimed.",
            "The v52 fixture lines are synthetic and their warnings say they were not read from an image; candidate example is not a real page result.",
            "No complete illustrative RecognitionEvidence or evidence bundle is fabricated; POL-02..06 and Q-06 remain unresolved.",
            "D-089 is a synthetic probe of the public single-line evidence encoder; current S4 linkedMap calls were not shown to produce unstable bytes and no real data is shown corrupted.",
        ],
    }
    OUT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "output": str(OUT.relative_to(REPO)),
        "sha256": file_sha(OUT),
        "probe_cases": sorted(probe),
        "illustrative_result_sha256": result_sha,
        "illustrative_result_bytes": len(result_bytes),
        "page_encoder_or_bundle_implemented": False,
    }, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
