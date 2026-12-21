from pathlib import Path
import copy, json, sys, xml.etree.ElementTree as ET
sys.path.insert(0, '/tmp/r207-step4/evalsrc')
from validation.ned_score import score_sample, ScoreConfig

ROOT=Path('/Users/kevin/看谱软件/guitar-score')
truth_path=ROOT/'docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml'
pm=json.loads((ROOT/'docs/quality/truth/un-sueno-en-la-floresta/page-map.json').read_text())
truth_root=ET.parse(truth_path).getroot()
parts=truth_root.findall('part')
assert len(parts)==1
basepart=parts[0]
outdir=Path('/tmp/r207-step4/ned-eval'); outdir.mkdir(parents=True,exist_ok=True)

def page_truth_xml(pg):
    r=copy.deepcopy(truth_root)
    old=r.find('part'); r.remove(old)
    p=copy.deepcopy(basepart)
    for m in list(p.findall('measure')): p.remove(m)
    for m in basepart.findall('measure'):
        n=int(m.attrib['number'])
        if pg['first']<=n<=pg['last']: p.append(copy.deepcopy(m))
    r.append(p); return ET.tostring(r,encoding='unicode')

sets={
 'official_default': ROOT/'docs/quality/evidence/R207/official/omr',
 'official_cpu': Path('/tmp/r207-official-cpu/input'),
 'official_cpu_guitar': Path('/tmp/r207-official-cpu-guitar'),
 'official_coreml_guitar': Path('/tmp/r207-official-guitar'),
 'official_coreml_encoder': Path('/tmp/r207-step4/coreml-encoder/input'),
}
for name,d in sets.items():
    if not d.is_dir(): continue
    for cfgname,cfg in [('full',ScoreConfig()),('notes_rests',ScoreConfig(notes_and_rests_only=True))]:
        tot={'distance':0,'kern_len':0,'xml_len':0}
        comps={k:0 for k in ('rhythm_ned','pitch_ned','lift_ned','articulation_ned','slur_ned')}
        rows=[]
        for pg in pm:
            pgid=pg['page']; tp=outdir/f'truth-{pgid}.musicxml'; tp.write_text(page_truth_xml(pg),encoding='utf-8')
            pred=d/f'{pgid}.musicxml'
            if not pred.is_file(): pred=d/f'input/{pgid}.musicxml'
            result,events=score_sample(tp.read_text(encoding='utf-8'),pred.read_text(encoding='utf-8'),cfg)
            for k in tot: tot[k]+=getattr(result,k)
            page_denom=max(result.kern_len+result.xml_len,1)
            for k in comps:
                comps[k] += getattr(result,k)*page_denom
            row={'page':pgid,'ned':result.ned,'distance':result.distance,'ref':result.kern_len,'pred':result.xml_len,
                 **{k:getattr(result,k) for k in comps}}
            rows.append(row)
        denom=max(tot['kern_len']+tot['xml_len'],1)
        # component denominator is same as total token denominator in native path
        summary={'set':name,'config':cfgname,'ned':tot['distance']/denom,'distance':tot['distance'],
                 'ref':tot['kern_len'],'pred':tot['xml_len'],**{k:comps[k]/denom for k in comps},'pages':rows}
        print(f'\n{name} [{cfgname}] NED={summary["ned"]:.4%} dist={summary["distance"]} ref={summary["ref"]} pred={summary["pred"]} '
              f'rhythm={summary["rhythm_ned"]:.2%} pitch={summary["pitch_ned"]:.2%} lift={summary["lift_ned"]:.2%} art={summary["articulation_ned"]:.2%} slur={summary["slur_ned"]:.2%}')
        for row in rows: print(f"  {row['page']} NED={row['ned']:.2%} dist={row['distance']} ref={row['ref']} pred={row['pred']} pitch={row['pitch_ned']:.2%} rhythm={row['rhythm_ned']:.2%}")
        (outdir/f'{name}-{cfgname}.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2),encoding='utf-8')
