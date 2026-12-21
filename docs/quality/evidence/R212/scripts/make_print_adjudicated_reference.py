#!/usr/bin/env python3
"""Analysis-only p01 source-verified reference. NOT the frozen truth.
Apply D-024 + D-025 source-read corrections, then score the audited candidate."""
import copy, json
from pathlib import Path
import xml.etree.ElementTree as ET
TRUTH=Path('/Users/kevin/看谱软件/guitar-score/docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml')
CAND=Path('/tmp/gs-llm-r212/round4/p01-reread.musicxml')
PAGE=Path('/tmp/gs-llm-r212/truth-print-adjudicated-p01.musicxml')
root=ET.parse(TRUTH).getroot(); cand=ET.parse(CAND).getroot()
tpart=root.find('part'); cpart=cand.find('part')
tms=tpart.findall('measure'); cms=cpart.findall('measure')
# keep only p01 measures 1-25
for m in list(tpart.findall('measure'))[25:]: tpart.remove(m)
tms=tpart.findall('measure')
changes=[]
# m3: remove grace B5 (truth has an extra grace not on print)
m=tms[2]
for n in list(m.findall('note')):
    if n.find('grace') is not None:
        m.remove(n); changes.append('m3 remove grace B5')

def set_pitch_oct(n,octv):
    o=n.find('pitch/octave'); o.text=str(octv)

# m4: undo PDMX dotted-quarter+eighth expansion: D6->quarter, C6->quarter; remove fermata
m=tms[3]
for n in m.findall('note'):
    p=n.find('pitch');
    if p is None: continue
    if p.findtext('step')=='D' and p.findtext('octave')=='6' and n.findtext('duration')=='36':
        n.find('duration').text='24'; n.find('type').text='quarter'
        for dot in n.findall('dot'): n.remove(dot)
        # remove fermata
        for nt in n.findall('notations'):
            for f in nt.findall('fermata'): nt.remove(f)
            if len(nt)==0: n.remove(nt)
        changes.append('m4 D6 dotted-quarter -> quarter')
    if p.findtext('step')=='C' and p.findtext('octave')=='6' and n.findtext('duration')=='12':
        n.find('duration').text='24'; n.find('type').text='quarter'
        changes.append('m4 C6 eighth -> quarter')
# m6: three diamond D4 written in truth -> print D5 (add diamond notehead)
m=tms[5]
cnt=0
for n in m.findall('note'):
    p=n.find('pitch')
    if p is not None and p.findtext('step')=='D' and p.findtext('octave')=='4' and n.findtext('duration')=='24':
        set_pitch_oct(n,5); cnt+=1
        if n.find('notehead') is None:
            nh=ET.SubElement(n,'notehead'); nh.text='diamond'
changes.append(f'm6 {cnt} D4 diamond notes -> D5')

# Replace the remaining source-divergent measures with audited candidate content (R3/R4 source-verified).
for mi in [19,22,23,24]:
    idx=mi
    old=tms[idx]; new=copy.deepcopy(cms[idx])
    pos=list(tpart).index(old); tpart.remove(old); tpart.insert(pos,new)
    changes.append(f'm{mi+1} replaced with source-audited print-literal events')
# Rebuild measure list
ET.indent(root,space='  ')
ET.ElementTree(root).write(PAGE,encoding='utf-8',xml_declaration=True)
Path('/tmp/gs-llm-r212/print-adjudicated-patch.json').write_text(json.dumps({'warning':'analysis-only source-verified reference; not frozen truth','changes':changes},ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(changes,ensure_ascii=False,indent=2))
