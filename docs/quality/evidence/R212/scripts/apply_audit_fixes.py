#!/usr/bin/env python3
"""Apply only audit-confirmed, source-visible corrections to calibrated candidate."""
import copy, json
from pathlib import Path
import xml.etree.ElementTree as ET
SRC=Path('/tmp/gs-llm-r212/round2/calibrated.musicxml')
OUT=Path('/tmp/gs-llm-r212/round4/p01-reread.musicxml'); OUT.parent.mkdir(exist_ok=True)
tree=ET.parse(SRC); root=tree.getroot(); ms=root.find('part').findall('measure')
log=[]

def pitch(n):
    return (n.findtext('pitch/step'), n.findtext('pitch/alter') or '0', n.findtext('pitch/octave'))

def note_voice(n): return n.findtext('voice') or '1'
def new_quarter(step,octave,voice):
    n=ET.Element('note'); p=ET.SubElement(n,'pitch'); ET.SubElement(p,'step').text=step; ET.SubElement(p,'octave').text=str(octave)
    ET.SubElement(n,'duration').text='24'; ET.SubElement(n,'voice').text=str(voice); ET.SubElement(n,'type').text='quarter'; ET.SubElement(n,'stem').text='down'
    return n

# m12: source shows voice1 chord E6+G5 (shared stem), voice2 A4+E5 -> C5 -> C#5.
m=ms[11]; children=list(m)
e6=next(n for n in children if n.tag=='note' and pitch(n)==('E','0','6'))
g5=next(n for n in children if n.tag=='note' and pitch(n)==('G','0','5') and note_voice(n)=='2')
# remove G5 from v2 and its following redundant backup/forward; voice3 -> voice2
m.remove(g5)
# Find the C5/C#5 after the G5 and set voice 2. Remove the backup+forward just before them.
c5=[n for n in m.findall('note') if pitch(n)==('C','0','5')]
cs5=[n for n in m.findall('note') if pitch(n)==('C','1','5')]
for n in c5+cs5:
    v=n.find('voice'); v.text='2'
# remove the backup element that precedes the voice3 segment and the forward
# locate forward voice3
fw=next(x for x in m.findall('forward') if (x.findtext('voice')=='3'))
# remove forward, and the immediately preceding backup
idx=list(m).index(fw)
prev=list(m)[idx-1]
assert prev.tag=='backup', prev.tag
m.remove(fw); m.remove(prev)
# Prepare G5 as chord note in voice1, insert after E6
g5c=copy.deepcopy(g5)
g5c.set('default-x', e6.get('default-x','0')) if False else None
for x in list(g5c):
    if x.tag in ('chord',): g5c.remove(x)
g5c.insert(0,ET.Element('chord'))
g5c.find('voice').text='1'
st=g5c.find('stem')
if st is not None: st.text='up'
# remove staff child to match E6 style? E6 has staff 1; keep if present
idx=list(m).index(e6); m.insert(idx+1,g5c)
log.append({'measure':12,'change':'moved G5 half into voice1 chord with E6; C5/C#5 voice3->voice2, removed empty voice3 forward'})

# m20: retain pitch/rhythm/voice; mark the hollow diamond as diamond notehead per R3 audit.
m=ms[19]
half=next(n for n in m.findall('note') if pitch(n)==('D','0','5'))
if half.find('notehead') is None:
    nh=ET.Element('notehead'); nh.text='diamond'
    # insert after stem if present, else append
    stem=half.find('stem')
    if stem is not None: half.insert(list(half).index(stem)+1,nh)
    else: half.append(nh)
log.append({'measure':20,'change':'added <notehead>diamond</notehead> to D5 half (audit finding)'})

# m21,22: replace voice2 dotted-half G3 with three quarters G3,B4,D5 (shared heads present in source).
for mi in (20,21):
    m=ms[mi]
    backup=next(x for x in m.findall('backup') if (x.findtext('duration')=='72'))
    idx=list(m).index(backup)
    rest=list(m)[idx+1:]
    # the voice2 G3 dotted half must be the only following note before end
    gnotes=[n for n in rest if n.tag=='note' and note_voice(n)=='2' and pitch(n)==('G','0','3')]
    if len(gnotes)!=1: raise SystemExit(f'm{mi+1}: unexpected v2 notes {len(gnotes)}')
    old=gnotes[0]
    pos=list(m).index(old); m.remove(old)
    new=[new_quarter('G',3,2),new_quarter('B',4,2),new_quarter('D',5,2)]
    for k,n in enumerate(new): m.insert(pos+k,n)
    log.append({'measure':mi+1,'change':'voice2: G3 dotted-half -> G3/B4/D5 quarter notes on visible shared noteheads'})

ET.indent(root, space='  ')
ET.ElementTree(root).write(OUT,encoding='utf-8',xml_declaration=True)
(OUT.parent/'audit-fixes.json').write_text(json.dumps(log,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(log,ensure_ascii=False,indent=2))
