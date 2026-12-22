#!/usr/bin/env python3
"""Audit D-053's independent per-voice onset clocks.

This is an in-progress slice audit only.  It proves that the same real
p000-s03 voice-2 half note no longer postpones voice 1, that the independent
clocks are internally continuous, that missing raw rows still block rather
than invent onsets, and that untouched systems stayed byte/JSON identical.
It does not close D-053 or claim G-A/G-B/iPad acceptance.
"""
from __future__ import annotations

import hashlib
import json
from fractions import Fraction
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice6"
AFTER = HERE / "artifacts/after-slice7"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
NEW_SOURCE = "84c7ed88c6fdfdfee9ed2c986b84de557779f9b0c134aa6ccd0ab13db64faf72"
OLD_SOURCE = "373103810ee4588cc84262ee383badc4541999a4d7cd159b3a6ba0bde586aa7d"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return [event for measure in doc["measures"] for event in measure["events"]]


def by_id(doc):
    return {event["id"]: event for event in events(doc)}


def changed_event_fields(old_doc, new_doc):
    old_events, new_events = by_id(old_doc), by_id(new_doc)
    changed = []
    for event_id in old_events:
        if old_events[event_id] == new_events[event_id]:
            continue
        fields = [
            key for key in old_events[event_id]
            if old_events[event_id][key] != new_events[event_id].get(key)
        ]
        changed.append({"event_id": event_id, "fields": fields})
    return changed


def changed_non_event_content(old_doc, new_doc):
    """Return whether anything except event onsets differs."""
    stripped_old = json.loads(json.dumps(old_doc))
    stripped_new = json.loads(json.dumps(new_doc))
    for doc in (stripped_old, stripped_new):
        for measure in doc["measures"]:
            for event in measure["events"]:
                event.pop("onset", None)
            # Same-onset order legitimately follows the corrected onsets;
            # compare all remaining event content independently of ordering.
            measure["events"].sort(key=lambda event: event["id"])
    return stripped_old != stripped_new


def voice_sequences(doc):
    """Exactly one measure's complete voices: starts at 0, contiguous, end."""
    out = {}
    for measure in doc["measures"]:
        per_voice = {}
        for voice in sorted({event["voice"] for event in measure["events"]}):
            ordered = sorted(
                (event for event in measure["events"] if event["voice"] == voice),
                key=lambda event: (Fraction(event["onset"]), event["id"]),
            )
            cursor = Fraction(0)
            contiguous = True
            for event in ordered:
                if Fraction(event["onset"]) != cursor:
                    contiguous = False
                cursor += Fraction(event["duration"])
            per_voice[voice] = {
                "events": len(ordered),
                "starts_at_zero": Fraction(ordered[0]["onset"]) == 0,
                "contiguous_without_gaps_or_overlap": contiguous,
                "end": str(cursor),
            }
        out[str(measure["number"])] = per_voice
    return out


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    lock = load(LOCK)
    identity = load(AFTER / "logs/worker-identity.json")
    old_identity = load(OLD / "logs/identity-p000.json")
    identity_keys = (
        "protocol_version", "model_id", "model_version", "prompt_version",
        "source_sha256", "weights_sha256", "params_hash", "device",
    )

    run_names = ("p000", "d050", "r160-p000", "r160-p001")
    run_checks = {}
    for run in run_names:
        stdout = load(AFTER / "logs" / f"{run}.stdout")
        result_hashes_ok = True
        for system in stdout["systems"]:
            result = AFTER / run / f"{system['system_id']}.json"
            result_hashes_ok = result_hashes_ok and sha(result) == system["result_sha256"]
        run_checks[run] = {
            "stderr_empty": (AFTER / "logs" / f"{run}.stderr").stat().st_size == 0,
            "identity_matches_lock": all(
                stdout.get(key) == lock.get(key) for key in identity_keys
            ),
            "result_files": len(stdout["systems"]),
            "result_sha256_all_match_stdout": result_hashes_ok,
        }

    new = {
        group: {path.name: load(path) for path in sorted((AFTER / group).glob("p*-s*.json"))}
        for group in run_names
    }
    old = {
        group: {path.name: load(path) for path in sorted((OLD / group).glob("p*-s*.json"))}
        for group in run_names
    }
    schema_rows = []
    for docs in new.values():
        for doc in docs.values():
            errors = list(validator.iter_errors(doc))
            schema_rows.append({
                "system_id": doc["system_id"], "valid": not errors, "errors": len(errors),
            })

    old_s03, new_s03 = old["p000"]["p000-s03.json"], new["p000"]["p000-s03.json"]
    s03_changed = changed_event_fields(old_s03, new_s03)
    s03_changed_ids = {row["event_id"] for row in s03_changed}
    s03_m3 = new_s03["measures"][2]
    s03_v1 = sorted(
        (event for event in s03_m3["events"] if event["voice"] == "1"),
        key=lambda event: Fraction(event["onset"]),
    )
    s03_v2 = [event for event in s03_m3["events"] if event["voice"] == "2"]
    old_s03_v1 = sorted(
        (event for event in old_s03["measures"][2]["events"] if event["voice"] == "1"),
        key=lambda event: Fraction(event["onset"]),
    )
    old_s03_v1_end = max(
        Fraction(event["onset"]) + Fraction(event["duration"]) for event in old_s03_v1
    )
    old_s03_v2_end = max(
        Fraction(event["onset"]) + Fraction(event["duration"])
        for event in old_s03["measures"][2]["events"] if event["voice"] == "2"
    )
    s03_v1_end = max(
        Fraction(event["onset"]) + Fraction(event["duration"]) for event in s03_v1
    )
    s03_v2_end = max(
        Fraction(event["onset"]) + Fraction(event["duration"]) for event in s03_v2
    )
    s03_unassigned = [
        event for event in events(new_s03) if event["voice"] == "unassigned"
    ]

    old_s04, new_s04 = old["p000"]["p000-s04.json"], new["p000"]["p000-s04.json"]
    s04_changed = changed_event_fields(old_s04, new_s04)
    s04_order_changed_measures = [
        old_measure["number"]
        for old_measure, new_measure in zip(old_s04["measures"], new_s04["measures"])
        if [event["id"] for event in old_measure["events"]]
        != [event["id"] for event in new_measure["events"]]
    ]
    s04_sequences = voice_sequences(new_s04)
    expected_s04_ends = {
        "1": {"1": "2", "2": "15/8"},
        "2": {"1": "5/2", "2": "5/2"},
        "3": {"1": "2", "2": "2"},
    }
    s04_ends_match = {
        measure: {voice: data["end"] for voice, data in by_voice.items()}
        for measure, by_voice in s04_sequences.items()
    } == expected_s04_ends

    raw_sys3 = AFTER / "raw-evidence/page-01-sys3.json"
    raw = load(raw_sys3)
    raw_sys3_old = OLD.parent / "after-slice4/raw-evidence/page-01-sys3.json"
    raw_png = AFTER / "raw-evidence/page-01-sys3.png"
    raw_png_old = OLD.parent / "after-slice4/raw-evidence/page-01-sys3.png"
    validation = load(AFTER / "validation-summary.json")

    expectations = {
        "source_identity_is_new_lock": (
            lock.get("source_sha256") == NEW_SOURCE
            and identity.get("source_sha256") == NEW_SOURCE
        ),
        "weights_and_params_unchanged": (
            identity.get("weights_sha256") == old_identity.get("weights_sha256")
            and identity.get("params_hash") == old_identity.get("params_hash")
            and old_identity.get("source_sha256") == OLD_SOURCE
        ),
        "all_four_real_runs_have_clean_stderr_and_bound_result_hashes": (
            all(
                row["stderr_empty"] and row["identity_matches_lock"]
                and row["result_sha256_all_match_stdout"] for row in run_checks.values()
            )
            and {run: row["result_files"] for run, row in run_checks.items()}
            == {"p000": 4, "d050": 1, "r160-p000": 4, "r160-p001": 4}
        ),
        "strict_line_result_1_1_schema_13_of_13": (
            len(schema_rows) == 13 and all(row["valid"] for row in schema_rows)
        ),
        "only_p000_s03_and_s04_changed": (
            old["p000"]["p000-s01.json"] == new["p000"]["p000-s01.json"]
            and old["p000"]["p000-s02.json"] == new["p000"]["p000-s02.json"]
            and old["d050"] == new["d050"]
            and old["r160-p000"] == new["r160-p000"]
            and old["r160-p001"] == new["r160-p001"]
        ),
        "s03_only_15_voice1_m3_onsets_changed": (
            len(s03_changed) == 15
            and all(row["fields"] == ["onset"] for row in s03_changed)
            and s03_changed_ids
            == {event["id"] for event in s03_v1 if event["id"] not in ("n032",)}
        ),
        "s03_nothing_but_event_onsets_changed": (
            not changed_non_event_content(old_s03, new_s03)
            and old_s03["measures"][0] == new_s03["measures"][0]
            and old_s03["measures"][1] == new_s03["measures"][1]
        ),
        "s03_m3_voice1_is_16_32nds_at_eighth_spaced_onsets": (
            len(s03_v1) == 16
            and [event["type"] for event in s03_v1] == ["32nd"] * 16
            and [event["duration"] for event in s03_v1] == ["1/8"] * 16
            and [Fraction(event["onset"]) for event in s03_v1]
            == [Fraction(index, 8) for index in range(16)]
        ),
        "s03_m3_voice2_half_stays_at_zero": (
            len(s03_v2) == 1
            and [(event["type"], event["duration"], event["onset"])
                 for event in s03_v2] == [("half", "2", "0")]
        ),
        "s03_old_voice1_end_31_8_new_both_voices_end_at_2_quarters": (
            old_s03_v1_end == Fraction(31, 8)
            and old_s03_v2_end == 2
            and s03_v1_end == 2 and s03_v2_end == 2
        ),
        "s03_missing_rows_still_have_no_fabricated_duration_or_onset": (
            len(s03_unassigned) == 8
            and all(
                event["type"] is None and event["duration"] is None
                and event["onset"] is None for event in s03_unassigned
            )
            and sum(event["onset"] is None for event in events(new_s03)) == 29
            and sum(event["onset"] is None for event in events(old_s03)) == 29
        ),
        "s04_only_55_onsets_changed_nothing_else": (
            len(s04_changed) == 55
            and all(row["fields"] == ["onset"] for row in s04_changed)
            and not changed_non_event_content(old_s04, new_s04)
            and all(event["onset"] is not None for event in events(new_s04))
        ),
        "s04_each_voice_is_contiguous_from_zero_independently": (
            all(
                by_voice[voice]["starts_at_zero"]
                and by_voice[voice]["contiguous_without_gaps_or_overlap"]
                for by_voice in s04_sequences.values() for voice in by_voice
            )
            and s04_ends_match
        ),
        "raw_sys3_evidence_is_unchanged_and_shows_real_dense_measure": (
            sha(raw_sys3) == sha(raw_sys3_old)
            and raw_png.read_bytes() == raw_png_old.read_bytes()
            and sum(str(row.get("cls", "")).startswith("note_") for row in raw) == 40
            and len(raw) == 101
            and any(row.get("cls") == "note_half"
                    and isinstance(row.get("attrs"), dict)
                    and row["attrs"].get("voice_slot") == "2" for row in raw)
        ),
        "validation_summary_matches_this_slice_and_counts": (
            validation["python_unittest"] == {"ran": 52, "status": "OK"}
            and validation["app_jvmTest"]["tests"] == 884
            and validation["app_jvmTest"]["failures"] == 0
            and validation["app_jvmTest"]["errors"] == 0
            and validation["app_jvmTest"]["skipped"] == 0
            and validation["recognition_cli_test"]["tests"] == 28
            and validation["recognition_cli_test"]["failures"] == 0
            and validation["recognition_cli_test"]["errors"] == 0
            and validation["recognition_cli_test"]["skipped"] == 0
            and validation["ios_simulator_compile"]["status"] == "BUILD SUCCESSFUL"
            and validation["source_identity"] == NEW_SOURCE
            and validation["acceptance_claimed"] is False
        ),
    }

    report = {
        "scope": "D-053 seventh slice: independent per-voice onset clocks",
        "acceptance_claimed": False,
        "status": "running; D-053 not closed",
        "source_identity": NEW_SOURCE,
        "identity_checks": {
            "worker_matches_lock": all(
                identity.get(key) == lock.get(key) for key in identity_keys
            ),
            "weights_sha256_unchanged": identity.get("weights_sha256")
            == old_identity.get("weights_sha256"),
            "params_hash_unchanged": identity.get("params_hash")
            == old_identity.get("params_hash"),
            "runs": run_checks,
        },
        "schema_rows": schema_rows,
        "p000_s03": {
            "changed_event_count": len(s03_changed),
            "changed_fields": sorted({field for row in s03_changed for field in row["fields"]}),
            "changed_events": sorted(s03_changed_ids),
            "old_m3_voice1_end": str(old_s03_v1_end),
            "old_m3_voice2_end": str(old_s03_v2_end),
            "new_m3_voice1_end": str(s03_v1_end),
            "new_m3_voice2_end": str(s03_v2_end),
            "new_m3_voice1_onsets": [event["onset"] for event in s03_v1],
            "new_m3_voice2": [
                {"id": event["id"], "type": event["type"], "duration": event["duration"],
                 "onset": event["onset"]}
                for event in s03_v2
            ],
            "missing_raw_row_events": len(s03_unassigned),
            "null_onsets_before_after": [29, 29],
        },
        "p000_s04": {
            "changed_event_count": len(s04_changed),
            "changed_fields": sorted({field for row in s04_changed for field in row["fields"]}),
            "event_order_changed_measures": s04_order_changed_measures,
            "old_all_voices_ended_at_measure_duration_not_separate_clocks": True,
            "new_voice_sequences": s04_sequences,
            "still_not_accepted": [
                "m1 voice2 ends at 15/8 while voice1 and inherited 2/4 reach 2 quarters",
                "m2 both voices end at 5/2 while inherited 2/4 implies 2 quarters",
                "tuplets are still unprojected; voice totals only prove independent clocks, not truth",
            ],
        },
        "unchanged_regressions": {
            "p000-s01": True, "p000-s02": True, "d050": True, "r160_8_systems": True,
        },
        "expectations": expectations,
        "expectations_pass": all(expectations.values()),
        "still_open": [
            "p000-s03 m1/m2 still have 8 missing raw rows and 29 null onsets",
            "p000-s04 m1/m2 measured voice totals still disagree with printed meter",
            "tuplets/tie/slur remain unprojected; key fallback and cross-page context remain",
            "fixed independent truth per-field scoring and final simulator/iPad entry not done",
            "G-A >99% and G-B <=10.0s remain unmeasured on one final package",
        ],
    }
    print(json.dumps(report, ensure_ascii=False, indent=2))
    if not report["expectations_pass"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
