from pathlib import Path
import copy, json, sys, xml.etree.ElementTree as ET
sys.path.insert(0, '/tmp/r207-step4/evalsrc')
from validation.ned_score import score_sample, ScoreConfig
ROOT=Path('/Users/kevin/看谱软件/guitar-score')
truth_path=ROOT/'docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml'
pm=json.loads((ROOT/'docs/quality/truth/un-sueno-en-la-floresta/page-map.json').read_text())
truth_root=ET.parse(truth_path).getroot(); basepart=truth_root.find('part')
outdir=Path('/tmp/r210-candidates/ned-eval'); outdir.mkdir(parents=True,exist_ok=True)
def page_truth_xml(pg):
    r=copy.deepcopy(truth_root); r.remove(r.find('part')); p=copy.deepcopy(basepart)
    for m in list(p.findall('measure')): p.remove(m)
    for m in basepart.findall('measure'):
        if pg['first']<=int(m.attrib['number'])<=pg['last']: p.append(copy.deepcopy(m))
    r.append(p); return ET.tostring(r,encoding='unicode')
for name,d in [(x.split('=',1)[0],Path(x.split('=',1)[1])) for x in sys.argv[1:]]:
    tot={'distance':0,'kern_len':0,'xml_len':0}; rows=[]; errors=[]
    for pg in pm:
        pgid=pg['page']; tp=outdir/f'truth-{pgid}.musicxml'; tp.write_text(page_truth_xml(pg),encoding='utf-8')
        pred=d/f'{pgid}.musicxml'
        if not pred.is_file(): continue
        try: result,events=score_sample(tp.read_text(encoding='utf-8'),pred.read_text(encoding='utf-8'),ScoreConfig())
        except Exception as e: errors.append({'page':pgid,'error':repr(e)}); continue
        for k in tot: tot[k]+=getattr(result,k)
        rows.append({'page':pgid,'ned':result.ned,'distance':result.distance,'ref':result.kern_len,'pred':result.xml_len})
    denom=max(tot['kern_len']+tot['xml_len'],1)
    summary={'set':name,'ned':tot['distance']/denom,'distance':tot['distance'],'ref':tot['kern_len'],'pred':tot['xml_len'],'pages':rows,'errors':errors}
    print(f'{name} NED={summary["ned"]:.4%} dist={summary["distance"]} ref={summary["ref"]} pred={summary["pred"]} pages={len(rows)} errors={len(errors)}')
    for row in rows: print(f"  {row['page']} NED={row['ned']:.2%} dist={row['distance']} ref={row['ref']} pred={row['pred']}")
    (outdir/f'{name}.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2),encoding='utf-8')
