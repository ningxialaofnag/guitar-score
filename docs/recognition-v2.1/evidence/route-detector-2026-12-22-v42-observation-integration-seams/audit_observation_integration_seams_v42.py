#!/usr/bin/env python3
"""Read-only Q-01 1.1 observations integration-seam audit on current KMP source.

This script only reads existing Kotlin source. It does not edit contracts, DTOs,
parsers, validators, S4, caching, evidence or any product code.
"""
import hashlib
import json
import os
import re
import sys
from pathlib import Path

ROOT = (Path(os.environ["V42_ROOT"]).resolve() if os.environ.get("V42_ROOT")
        else Path(__file__).resolve().parents[4])
BASE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition"
OUT = (Path(sys.argv[1]).resolve() if len(sys.argv) > 1
       else Path(__file__).resolve().parent / "observation-integration-seams-v42.json")
SOURCES = {
    "contracts": f"{BASE}/contracts/RecognitionContracts.kt",
    "parser": f"{BASE}/identify/LineResultParser.kt",
    "validator": f"{BASE}/validate/RecognitionRuleValidator.kt",
    "s4_types": f"{BASE}/verify/S4VerificationTypes.kt",
    "s4_engine": f"{BASE}/verify/S4VerificationEngine.kt",
    "cache": f"{BASE}/evidence/RecognitionCache.kt",
    "evidence_json": f"{BASE}/evidence/RecognitionEvidenceJson.kt",
    "services": f"{BASE}/RecognitionServices.kt",
    "agent": f"{BASE}/agent/AgentSystemRecognizer.kt",
}
text = {k: (ROOT / p).read_text(encoding="utf-8") for k, p in SOURCES.items()}


def block(txt, start, end=None):
    a = txt.index(start)
    b = txt.index(end, a) if end else len(txt)
    return txt[a:b]


def sha(path):
    return hashlib.sha256((ROOT / path).read_bytes()).hexdigest()


def file_sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


version = re.search(r'const val LINE_RESULT = "([^"]+)"', text["contracts"]).group(1)
line_block = block(text["contracts"], "data class LineResult(", "\ndata class ViolationEvidence(")
line_fields = re.findall(r"\bval\s+(\w+):", line_block)
root_keys_block = block(text["parser"], "private val ROOT_KEYS = setOf(", "\n    )\n")
root_keys = re.findall(r'"([^"]+)"', root_keys_block)
parser_decode = block(text["parser"], "internal fun decode(root: RJson)", "private fun decodeClef")
rules = sorted(set(re.findall(r'"R-(\d{2})"', text["validator"])))
r09 = block(text["validator"], "private fun checkR09RequiredFields", "private fun checkR10Durations")
patches_block = block(text["s4_types"], "sealed interface S4Patch", "data class S4ReviewUsage")
patch_names = re.findall(r"data class (\w+)\(", patches_block)
s4_engine = text["s4_engine"]
cache_key_block = block(text["cache"], "object S4ReviewCacheKeys", "data class CachedS4Review")
canonical_line = block(text["cache"], "private fun canonicalLine(line: LineResult)", "private fun StringBuilder.f")
assembler = block(text["services"], "interface ScoreAssembler", "\n}")

# Current source facts used as the audit baseline; drift makes the audit fail.
assert version == "recognition.line_result/1.0"
assert line_fields[-2:] == ["schemaVersion", "coordinateSpace"]
assert "uncertainties" in line_fields
assert "observations" not in line_fields
assert root_keys == [
    "schema_version", "system_id", "crop_sha256", "model_id", "model_version",
    "prompt_version", "coordinate_space", "clef", "key", "time", "measures", "uncertainties",
]
assert "observations" not in root_keys
assert 'val m = exactObject(root, "$", ROOT_KEYS)' in parser_decode
assert 'if (schemaVersion != RecognitionSchemaVersions.LINE_RESULT)' in parser_decode
assert parser_decode.index("exactObject(root") < parser_decode.index("schemaVersion !=")
assert 'if (result.schemaVersion != RecognitionSchemaVersions.LINE_RESULT)' in r09
assert rules == [f"{i:02d}" for i in range(1, 14)], rules
assert "observation" not in text["validator"].lower()
assert patch_names == ["ReplaceEvent", "InsertEvent", "RemoveEvent", "RemoveUnknownSymbol"]
assert "observations" not in s4_engine
assert s4_engine.count("line = line.copy(measures = newMeasures)") == 4
assert "lineResultFingerprint(request.line)" in cache_key_block
assert "lineResultFingerprint(line)" in text["evidence_json"]
assert "observation" not in canonical_line.lower()
assert "measure_count" in canonical_line and "uncertainty_count" in canonical_line
assert "fun assembleScore(pages: List<AcceptedPage>): AssembledDraft" in assembler
assert not re.search(r"class\s+\w+[^\n]*:\s*ScoreAssembler", text["services"] + s4_engine)
assert "RecognitionSchemaVersions.LINE_RESULT" in text["agent"]

findings = [
    {
        "id": "S-01", "stage": "contracts + S2 strict parser",
        "current": "Only recognition.line_result/1.0 exists; LineResult DTO has no observations; parser has a fixed 12-key root set and checks the version only after exactObject rejects extra keys.",
        "consequence": "A valid draft 1.1 document is rejected; with observations added to the DTO, decoding must still remain strict per version instead of accepting arbitrary fields.",
        "required_after_approval": [
            "Keep 1.0 schema/DTO behavior byte-compatible; add explicit 1.1 version constant and typed observation DTOs",
            "Choose root key set and decoder by explicit schema_version before exact root validation",
            "Decode strict oneOf kinds, required nullable fields, ranges, unique ids, and event_ids references",
            "Keep unknown versions, arbitrary maps and extra fields rejected",
        ],
    },
    {
        "id": "S-02", "stage": "S3 validator",
        "current": "R-09 accepts only the 1.0 schema constant; validation covers 13 rules but contains no observation id/event_id checks; R-04/R-05/R-08 inspect only event.alter/voice/finger fields.",
        "consequence": "A syntactically valid 1.1 line would get R-09; after S4 mutation, no current rule detects dangling observation event_ids; adding observations alone does not activate printed-evidence rule semantics.",
        "required_after_approval": [
            "Make R-09 version-aware (accept 1.0 and 1.1) without weakening 1.0",
            "Validate observation id uniqueness, reference existence and per-kind reference constraints on initial and post-S4 lines",
            "Do not claim R-04/R-05/R-08 evidence semantics until explicit observation-consuming rules are defined and tested",
        ],
    },
    {
        "id": "S-03", "stage": "S4 patch/revalidation lifecycle",
        "current": "S4Patch has ReplaceEvent/InsertEvent/RemoveEvent/RemoveUnknownSymbol only. applyPatch copies LineResult four times; RemoveEvent drops an event without touching observations, and no patch can delete or retarget an observation.",
        "consequence": "If an event referenced by observations is removed, a retained top-level observations array dangles; if ReplaceEvent changes a referenced note into an incompatible event, semantic constraints may be violated. Revalidation rollback is fail-closed only after S3 checks references.",
        "required_after_approval": [
            "Decide O-05: reject removing referenced events, or add an explicit audited observation patch path; no silent cascade",
            "Decide O-06: per-kind event_ids subject constraints and how ReplaceEvent changing note/rest or fields affects them",
            "Ensure rejected/reverted patches preserve original observations and ledger still records proposal outcome",
        ],
    },
    {
        "id": "S-04", "stage": "S4 cache + evidence fingerprint",
        "current": "S4 cache key uses lineResultFingerprint(request.line); canonicalLine enumerates all DTO fields manually. Evidence bundle builder also uses lineResultFingerprint(line). The enumerator has no observations branch.",
        "consequence": "After adding observations to LineResult, two lines with identical legacy fields but different observations would share cache context and same line fingerprint unless canonicalLine is extended; this can reuse stale review results or hash evidence without binding observation facts.",
        "required_after_approval": [
            "Include every observation field in deterministic canonicalLine, preserving 1.0 fingerprint behavior",
            "Add test that two 1.1 lines differing only in observations have different fingerprints/cache keys",
            "Ensure evidence result hash/fingerprint includes observations and cache does not co-mingle 1.0/1.1",
        ],
    },
    {
        "id": "S-05", "stage": "S5 assembly",
        "current": "ScoreAssembler is an interface only; assembleScore(pages) returns score/pending/evidence/warnings. No production implementation exists and AssembledDraft has no observation output.",
        "consequence": "After Q-01, observations travel inside AcceptedPage.lines but no approved S5 layer consumes or preserves them; global event-id renaming/rewriting is not implemented and remains blocked by Q-02.",
        "required_after_approval": [
            "Do not implement S5 in this audit; Q-02 must define page/evidence boundary and observation preservation/consumption",
            "Any global id rewrite must update observations.event_ids simultaneously",
        ],
    },
]

report = {
    "schema": "guitar-score.recognition.q01-integration-seams-audit/1",
    "scope": "Read-only integration seam audit for proposed LineResult 1.1 observations against current KMP source. No contract change, no parser/DTO/S3/S4/S5 implementation, no LineResult/Score/evidence emitted.",
    "source_sha256": {k: sha(v) for k, v in SOURCES.items()},
    "current_facts": {
        "line_result_constant": version,
        "line_result_dto_fields": line_fields,
        "observations_in_dto": False,
        "parser_root_keys": root_keys,
        "parser_observations_in_root_keys": False,
        "parser_exact_root_before_version_check": True,
        "parser_accepts_1_1": False,
        "validator_rules": [f"R-{r}" for r in rules],
        "validator_contains_observation_logic": False,
        "r09_accepts_only_1_0": True,
        "s4_patch_types": patch_names,
        "s4_line_copy_sites": s4_engine.count("line = line.copy(measures = newMeasures)"),
        "s4_cache_key_uses_line_fingerprint": True,
        "line_fingerprint_includes_observations": False,
        "score_assembler_implementations": 0,
    },
    "summary": {
        "seams": len(findings), "new_review_points": ["O-05", "O-06"],
        "contract_or_kmp_modified": False,
        "q01_blocked": True,
        "statement": "Adding observations requires version-aware parser/DTO, observation-aware S3 validation, explicit S4 mutation policy, canonical fingerprint inclusion, and later Q-02/S5 handling. None exists today; no schema-only change can close those seams.",
    },
    "seams": findings,
    "new_review_points": [
        {
            "id": "O-05", "topic": "S4 lifecycle of observation.event_ids",
            "evidence": "RemoveEvent drops an event and top-level observations would survive in line.copy; S4Patch has no observation patch.",
            "options": [
                "A minimal fail-closed: reject RemoveEvent (and semantically invalid ReplaceEvent) if an observation depends on the event; require separate future policy to resolve",
                "B explicit audited observation patch/delete/retarget action with before/after, reason and crop evidence",
                "Silent cascade deletion is not recommended: it would erase visible-evidence observations without a decision record",
            ],
            "needed_from_user": "decide policy or explicitly allow conservative rejection until a separate patch design is approved",
        },
        {
            "id": "O-06", "topic": "per-kind event_ids subject constraints",
            "evidence": "Draft requires non-empty event_ids for some kinds but only validates existence; e.g. finger/accidental should not reference rest events, while tuplet membership may include rest positions and draft event_ids semantically means events; ReplaceEvent can alter fields while id stays.",
            "needed_from_user": "state whether event_ids may reference only notes for each kind, whether rests count for tuplet_group, and whether a semantic change to a referenced event requires observation review/revalidation",
        },
    ],
    "post_approval_tests": [
        "1.0 stream corpus and new 1.0 lines still parse/validate/fingerprint unchanged; a 1.1 document with observations cannot sneak through 1.0",
        "1.1 empty observations and each kind valid/invalid union cases; duplicate observation ids and dangling event_ids rejected",
        "S4 RemoveEvent on a referenced event cannot emit a dangling 1.1 line; patch acceptance/rejection and rollback preserve original observations",
        "canonicalLine fingerprint differs when only observations differ; S4 cache context differs and evidence bundle binds it",
        "R-04/R-05/R-08 behavior remains unchanged until separate explicit observation rules are implemented and tested",
    ],
    "boundary": {
        "contract_changed": False, "kmp_product_changed": False,
        "parser_or_validator_or_s4_changed": False,
        "line_result_written": False, "score_or_musicxml_written": False,
        "evidence_bundle_written": False, "defects_closed": 0,
        "Q-01_approved": False, "Q-02_approved": False,
    },
}
OUT.write_text(json.dumps(report, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
print(json.dumps({"report": OUT.name, "report_sha256": file_sha(OUT),
                  "script_sha256": file_sha(Path(__file__).resolve()),
                  "seams": len(findings)}, ensure_ascii=False))
