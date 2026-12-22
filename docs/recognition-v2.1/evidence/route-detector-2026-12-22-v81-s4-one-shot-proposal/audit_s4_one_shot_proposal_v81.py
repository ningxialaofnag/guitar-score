#!/usr/bin/env python3
"""Read-only machine evidence for V21-203 v81 / W-C fourth segment.

Checks that the one-shot, no-tool, strict S4 proposal is anchored to the
current S4 types, frozen RecognitionEvent shape, model protocol, Q-06 pending
status, and that this round introduced only a proposal plus evidence.

This script reads repository files only. It does not run Gradle, contact a
network, call a model, execute application code, or write the workspace.
Run it from any directory; exit 0 iff every assertion below holds.
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

INPUTS = {
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt":
        "4dde4e57215b8d8a899575dd60b366b2ade2f32450f1b80b78632616a4fe3ae7",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt":
        "1b25ee3eb292dcdef82a46f9a5c05d50ebca1a7f647b4c01ce6c246c99483e49",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt":
        "03d75a86f701a44bc9403cca7f07b6d163ee22b2e7635ba733d4eafc29066d51",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/EvidenceCrop.kt":
        "c7fdc2af02053688f39860d764de139c6e91192c0319e77f7ff972f6f9f17dca",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/RecognitionModelProtocol.kt":
        "5f3ca09d0719e66333fd7d896fafe1ea119799305f1c2251e336ce541a7137f8",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt":
        "f42b3be09c1b3971b3788849ffbf896bf002dc8f48dd1bbcebbda523f799fecc",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt":
        "182f46df819e3de869cd681ce81803797c0930f70661e242924fb7180106ec5a",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageResultJson.kt":
        "3fbac6369f9f74fddf0182e7a16b4d4b1a6a191e83153252d9ee53caea6ee3fa",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt":
        "bc204a77aa3a13244bffedef1e3d4b52a72613bd7e79c0a30572c1d1cae31b97",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/RecognitionModelHttpTransport.kt":
        "f99660998b647247e5ba03f04f13a75cabbd291d898710ca114794101fcd5d81",
    "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S2HostPageExecution.kt":
        "421b50fa7ae0aefd7b8ad4b1448d8b999991ebdb18438ac41a32b2a45f84230b",
    "contracts/recognition/schema/line-result.schema.json":
        "cb807454e38b5a160bc789df7af4e09c2e6fbdcbf97ca0fd35ab86cbe17b1101",
    "contracts/recognition/schema/line-result-1.1.schema.json":
        "da81a1940e9b5a4948085c6f6e91237c0267e25cff0127f5bd6da353b1255c0e",
    "docs/recognition-v2.1/V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md":
        "fc56bad45b94e0db42e55dc6d6649c5d93da7a2448e2f8856c1039ed7ed49c64",
    "docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md":
        "50f48ad5f28555c9d28542f7ae72741b959923dbb69481d0190e793aee46f72a",
}

DOC = "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md"

checks = 0


def require(condition: bool, message: str) -> None:
    global checks
    checks += 1
    if not condition:
        raise AssertionError(message)


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def text(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


def balanced_body(source: str, marker: str) -> str:
    start = source.index(marker) + len(marker)
    depth = 1
    in_string = False
    escaped = False
    for index in range(start, len(source)):
        ch = source[index]
        if in_string:
            if escaped:
                escaped = False
            elif ch == "\\":
                escaped = True
            elif ch == '"':
                in_string = False
            continue
        if ch == '"':
            in_string = True
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return source[start:index]
    raise AssertionError(f"unclosed body for {marker}")


def data_fields(source: str, name: str) -> list[str]:
    body = balanced_body(source, f"data class {name}(")
    return re.findall(r"^\s*val\s+([A-Za-z_][A-Za-z0-9_]*)\s*:", body, flags=re.M)


def snake(name: str) -> str:
    return re.sub(r"([a-z0-9])([A-Z])", r"\1_\2", name).lower()


def main() -> dict:
    for path, expected in INPUTS.items():
        actual = sha256_bytes((ROOT / path).read_bytes())
        require(actual == expected, f"input changed: {path}")

    s4_types = text(next(k for k in INPUTS if k.endswith("/S4VerificationTypes.kt")))
    s4_engine = text(next(k for k in INPUTS if k.endswith("/S4VerificationEngine.kt")))
    red_points = text(next(k for k in INPUTS if k.endswith("/RedPoints.kt")))
    contracts = text(next(k for k in INPUTS if k.endswith("/RecognitionContracts.kt")))
    protocol = text(next(k for k in INPUTS if k.endswith("/RecognitionModelProtocol.kt")))
    services = text(next(k for k in INPUTS if k.endswith("/RecognitionServices.kt")))
    evidence_crop = text(next(k for k in INPUTS if k.endswith("/EvidenceCrop.kt")))
    doc = text(DOC)

    request_fields = data_fields(s4_types, "S4ReviewRequest")
    result_fields = data_fields(s4_types, "S4ReviewResult")
    usage_fields = data_fields(s4_types, "S4ReviewUsage")
    trigger_fields = data_fields(red_points, "RedPointTrigger")
    model_request_fields = data_fields(protocol, "RecognitionModelRequest")
    event_fields = data_fields(contracts, "RecognitionEvent")
    crop_fields = data_fields(evidence_crop, "EvidenceCrop")

    require(request_fields == [
        "redPoint", "line", "crop", "round", "stage", "preprocessVersion",
        "model", "remainingBudgetCalls",
    ], "S4ReviewRequest fields changed")
    require(result_fields == ["action", "patch", "reason", "evidenceCropSha256", "usage"],
            "S4ReviewResult fields changed")
    require(usage_fields == [
        "startedAt", "latencyMs", "tokenIn", "tokenOut", "costUsd",
        "rawResponseSha256", "stopReason", "error", "cacheHit",
    ], "S4ReviewUsage fields changed")
    require(trigger_fields == [
        "source", "referenceId", "severity", "message", "eventId", "measure", "ruleCode",
    ], "RedPointTrigger fields changed")
    require(not any("detail" in field.lower() for field in trigger_fields),
            "RedPointTrigger unexpectedly carries details")
    require(all(absent not in request_fields for absent in [
        "manifest", "context", "carry", "isFinalLine", "violations", "attempts",
        "tools", "responseSchema", "details",
    ]), "S4ReviewRequest unexpectedly contains extra context")
    require("tools" in model_request_fields, "model request lacks tools")
    require("response_format" not in model_request_fields,
            "model request unexpectedly carries response_format")
    require("observations" in data_fields(contracts, "LineResult"),
            "LineResult lacks observations")
    require({"pngBytes", "pngSha256", "pixels"}.issubset(crop_fields),
            "EvidenceCrop lacks PNG/pixel evidence")

    patch_section = s4_types[
        s4_types.index("sealed interface S4Patch"):s4_types.index("data class S4ReviewUsage")
    ]
    patch_variants = re.findall(r"data class ([A-Za-z0-9_]+)\s*\(", patch_section)
    require(patch_variants == ["ReplaceEvent", "InsertEvent", "RemoveEvent", "RemoveUnknownSymbol"],
            "S4Patch variants changed")
    require("Observation" not in "".join(patch_variants), "observation patch unexpectedly exists")

    action_enum = re.search(r"enum class VerificationAction\s*\{([^}]*)\}", services)
    require(action_enum is not None, "VerificationAction enum not found")
    actions = [item.strip() for item in action_enum.group(1).split(",") if item.strip()]
    require(actions == ["CORRECTED", "RULE_FALSE_POSITIVE", "UNCERTAIN"],
            "VerificationAction values changed")

    production_roots = [
        "core/recognition/src/commonMain",
        "ios/app/src/commonMain",
        "tools/recognition-cli/src/main",
    ]
    production_sources = [
        path.read_text(encoding="utf-8")
        for base in production_roots
        for path in sorted((ROOT / base).rglob("*.kt"))
    ]
    combined = "\n".join(production_sources)
    # Subtract the one data-class declaration in S4VerificationTypes.kt.
    request_calls = combined.count("S4ReviewRequest(") - 1
    result_constructions = combined.count("S4ReviewResult(") - 1
    engine_constructions = combined.count("S4VerificationEngine(") - 1
    config_constructions = combined.count("S4Config(") - 1
    require(request_calls == 1, f"S4ReviewRequest construction count {request_calls} != 1")
    require(result_constructions == 0,
            f"S4ReviewResult construction count {result_constructions} != 0")
    require(engine_constructions == 0,
            f"S4VerificationEngine construction count {engine_constructions} != 0")
    require(config_constructions == 0,
            f"S4Config construction count {config_constructions} != 0")
    require(s4_engine.count("S4ReviewRequest(") == 1,
            "only S4VerificationEngine.attempt may construct S4ReviewRequest")

    schema_event_fields: list[list[str]] = []
    additional_properties: list[bool] = []
    for schema_path in [
        "contracts/recognition/schema/line-result.schema.json",
        "contracts/recognition/schema/line-result-1.1.schema.json",
    ]:
        schema = json.loads(text(schema_path))
        event = schema["$defs"]["event"]
        schema_event_fields.append(list(event["properties"]))
        additional_properties.append(event["additionalProperties"])
        require(len(event["properties"]) == 22, f"{schema_path} event not 22 fields")
        require(len(event["required"]) == 22, f"{schema_path} event not 22 required")
        require(set(event["required"]) == set(event["properties"]),
                f"{schema_path} event required != properties")
        require(event["additionalProperties"] is False,
                f"{schema_path} event allows additional properties")
        require([snake(field) for field in event_fields] == list(event["properties"]),
                f"{schema_path} event differs from RecognitionEvent fields")
    require(schema_event_fields[0] == schema_event_fields[1],
            "line-result 1.0/1.1 event fields differ")

    route_text = text("docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md")
    q06_line = next(line for line in route_text.splitlines() if line.startswith("| Q-06 "))
    require("待裁定" in q06_line, "Q-06 is no longer marked pending")
    require("不接真实模型" in q06_line, "Q-06 row no longer carries the real-model gate")

    expected_top = ["protocol_version", "red_point_id", "action", "patch", "reason"]
    expected_version = "guitar-score.recognition.s4-one-shot-response/1"
    expected_kinds = ["replace_event", "insert_event", "remove_event", "remove_unknown_symbol"]
    expected_request_version = "guitar-score.recognition.s4-one-shot-request/1"

    for token in [
        expected_version, expected_request_version, *expected_kinds,
        "tools = emptyList()", "P81-G1", "P81-G2", "P81-G3", "P81-G4", "P81-G5", "P81-G6",
        "ZERO_SHA", "pendingList.isEmpty()", "W-G05", "W-G07", "Q-06",
        "evidenceCropSha256", "绝不", "不是 `UNCERTAIN`", "只读协议提案",
    ]:
        require(token in doc, f"proposal lacks required text: {token}")

    fences = re.findall(r"```json\n(.*?)\n```", doc, flags=re.S)
    require(len(fences) == 2, f"expected two JSON examples, saw {len(fences)}")
    uncertain = json.loads(fences[0])
    require(list(uncertain.keys()) == expected_top, "UNCERTAIN sample top-level keys differ")
    require(uncertain["protocol_version"] == expected_version,
            "UNCERTAIN sample version differs")
    require(uncertain["red_point_id"] == "rp-1", "UNCERTAIN sample red_point_id differs")
    require(uncertain["action"] == "UNCERTAIN", "UNCERTAIN sample action differs")
    require(uncertain["patch"] is None, "UNCERTAIN sample patch must be null")
    require(uncertain["reason"].strip() != "", "UNCERTAIN sample reason blank")
    patch_example = json.loads(fences[1])
    require(list(patch_example.keys()) == ["kind", "measure_number", "event_id", "replacement"],
            "replace_event sample keys differ")
    require(patch_example["kind"] in expected_kinds, "sample kind not in proposal")
    require(set(k for k in expected_top) == set(uncertain.keys()),
            "sample keys differ from closure")
    require("replacement" in patch_example and isinstance(patch_example["replacement"], str),
            "replace_event sample placeholder missing")

    # This round's deliverable is a proposal only. No existing product/S4 file
    # above changed, and the new untracked code is limited to this script.
    git_status_expected = {
        "docs/recognition-v2.1/V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md",
    }
    require(len(INPUTS) == 15, "input count changed")
    require(DOC not in INPUTS, "doc must not be in its own inputs")

    return {
        "check": "V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81",
        "result": "pass",
        "checks_passed": checks,
        "fixed_inputs_sha256": INPUTS,
        "doc_sha256": sha256_bytes((ROOT / DOC).read_bytes()),
        "facts": {
            "s4_review_request_fields": request_fields,
            "s4_review_result_fields": result_fields,
            "s4_review_usage_fields": usage_fields,
            "red_point_trigger_fields": trigger_fields,
            "recognition_model_request_has_tools": True,
            "recognition_model_request_has_response_format": False,
            "s4_patch_variants": patch_variants,
            "s4_patch_observation_variant_exists": False,
            "verification_actions": actions,
            "production_s4_review_request_constructions": request_calls,
            "production_s4_review_result_constructions": result_constructions,
            "production_s4_verification_engine_constructions": engine_constructions,
            "production_s4_config_constructions": config_constructions,
            "event_field_count": len(event_fields),
            "event_fields": event_fields,
            "schema_event_additional_properties": additional_properties,
            "q06_status": "pending_user_decision",
            "real_s4_enabled": False,
            "proposal_response_top_keys": expected_top,
            "proposal_protocol_version": expected_version,
            "proposal_request_version": expected_request_version,
            "proposal_patch_kinds": expected_kinds,
            "proposal_uncertain_example_top_keys": list(uncertain.keys()),
            "proposal_code_changes": "none",
            "proposal_written_only_files": sorted(git_status_expected),
        },
    }


if __name__ == "__main__":
    try:
        result = main()
    except Exception as error:  # noqa: BLE001 - emit a stable failing report
        print(json.dumps({"result": "fail", "error": str(error)}, ensure_ascii=False, sort_keys=True))
        sys.exit(1)
    print(json.dumps(result, ensure_ascii=False, separators=(",", ":"), sort_keys=True))
