import json, shutil, subprocess, tempfile
from pathlib import Path
ROOT=Path('/Users/kevin/看谱软件/guitar-score')
TRUTH=ROOT/'docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml'
MAP=json.loads((ROOT/'docs/quality/truth/un-sueno-en-la-floresta/page-map.json').read_text())
outroot=Path('/tmp/gs-llm-r213/truth-rescore')
outroot.mkdir(parents=True,exist_ok=True)
(outroot/'p01-map.json').write_text(json.dumps([x for x in MAP if x['page']=='p01']))
items=[
 ('r212_raw_300dpi_full','/tmp/gs-llm-r212/round1-raw/p01.musicxml'),
 ('r212_round1_preprocessed','/tmp/gs-llm-r212/round1/p01.musicxml'),
 ('r212_round2_blind','/tmp/gs-llm-r212/round2/blind-p01.musicxml'),
 ('r212_round2_calibrated','/tmp/gs-llm-r212/round2/calibrated.musicxml'),
 ('r212_round4_reread','/tmp/gs-llm-r212/round4/p01-reread.musicxml'),
 ('r206_app_homr_baseline','/tmp/gs-quality/sueno/app1-omr/p01.musicxml'),
 ('r206_cli_homr_baseline','/tmp/gs-quality/sueno/omr/p01.musicxml'),
 ('r212_same_input_official_homr_default','/tmp/gs-llm-r212/omr-same-input/p01-clean.musicxml'),
]
summary={}
for name,src in items:
 srcp=Path(src)
 if not srcp.exists(): print('MISSING',name,src); continue
 inp=outroot/'inputs'/name; inp.mkdir(parents=True,exist_ok=True)
 shutil.copy2(srcp,inp/'p01.musicxml')
 out=outroot/name
 subprocess.run(['/usr/bin/python3',str(ROOT/'tools/omr-corpus/strict_compare.py'),'--truth',str(TRUTH),'--truth-page-map',str(outroot/'p01-map.json'),'--omr-dir',str(inp),'--out',str(out)],check=True,stdout=subprocess.DEVNULL)
 r=json.loads((out/'strict-report.json').read_text())['pages'][0]
 keep={k:r[k] for k in ['truth_pitched','pred_pitched','correct_strict_notes','wrong_notes','miss_notes','extra_notes','strict_note_accuracy','rhythm_accuracy','rest_strict_ok','truth_rests','grouping_wrong_notes','page_perfect','page_zero_wrong','page_zero_miss']}
 summary[name]={'source':src,'corrected_truth':keep}
 print(f"{name:42s} {keep['correct_strict_notes']}/{keep['truth_pitched']} acc={keep['strict_note_accuracy']:.4f} rest={keep['rest_strict_ok']}/{keep['truth_rests']} group_wrong={keep['grouping_wrong_notes']}")
(outroot/'summary.json').write_text(json.dumps({'truth_sha256':__import__('hashlib').sha256(TRUTH.read_bytes()).hexdigest(),'runs':summary},ensure_ascii=False,indent=2))
