#!/usr/bin/env python3
"""Expand PDMX tremolo shorthand measures to the print-literal written-out 32nds.

Applicable only to measures matching verified 12-note shorthand:
 six voice-1 eighth notes, each with <tremolo type="single">2</tremolo>, no rests;
 six voice-2 eighth notes, no tremolo.
The printed notation (p01 m24-25, p02-03 m26-49) writes each of the six eighth groups
as four 32nds: moving/sustained bass note then three repetitions of the voice-1 pitch;
the first bass is a sustained dotted half, the remaining five are eighth-note voice 3.
"""
import copy, xml.etree.ElementTree as ET

def _strip_notations(n):
    notations=n.find('notations')
    if notations is not None:
        for ch in list(notations):
            if ch.tag in {'ornaments','slide','fermata','slur','articulations','tuplet'}:
                notations.remove(ch)
        if len(notations)==0:
            for nt in n.findall('notations'): n.remove(nt)

def set_note(n,duration,type_,voice=None,dot=False,beam=None,strip_marks=True):
    d=n.find('duration')
    if d is None: d=ET.SubElement(n,'duration')
    d.text=str(duration)
    t=n.find('type')
    if t is None:
        t=ET.Element('type'); n.insert(list(n).index(d)+1,t)
    t.text=type_
    for c in list(n):
        if c.tag in {'dot'}: n.remove(c)
    if dot:
        # MusicXML order: duration, tie, instrument, footnote, level, voice, type, dot...
        dotel=ET.Element('dot'); n.insert(list(n).index(t)+1,dotel)
    if voice is not None:
        v=n.find('voice')
        if v is None:
            v=ET.Element('voice'); n.insert(0,v)
        v.text=voice
    for b in list(n.findall('beam')): n.remove(b)
    if beam:
        # insert after voice/type; order not important to strict parser, still valid enough
        for num,val in [('1',beam)]:
            b=ET.SubElement(n,'beam',{'number':num}); b.text=val
    for c in list(n.findall('chord')): n.remove(c)
    for c in list(n.findall('accidental')): n.remove(c)
    if strip_marks:
        _strip_notations(n)

def expand_measure(meas):
    ns=meas.findall('note')
    v1=[n for n in ns if n.findtext('voice')=='1']
    v2=[n for n in ns if n.findtext('voice')=='2']
    assert len(v1)==6 and len(v2)==6 and len(ns)==12, (meas.get('number'),len(v1),len(v2),len(ns))
    assert all(n.find('rest') is None for n in ns)
    assert all(n.findtext('duration')=='12' and n.findtext('type')=='eighth' for n in ns)
    assert all(n.find('notations/ornaments/tremolo') is not None for n in v1)
    assert all(n.find('notations/ornaments/tremolo') is None for n in v2)
    # keep non-note/backup head and tail around existing note sequence
    children=list(meas)
    first_note=min(i for i,c in enumerate(children) if c.tag=='note')
    last_note=max(i for i,c in enumerate(children) if c.tag=='note')
    head=[copy.deepcopy(c) for c in children[:first_note] if c.tag not in {'backup','forward'}]
    tail=[copy.deepcopy(c) for c in children[last_note+1:] if c.tag not in {'backup','forward'}]
    for c in list(meas): meas.remove(c)
    for c in head: meas.append(c)
    # voice 1: 6 groups x 4 written 32nds, first note = moving/sustained v2 note
    for g in range(6):
        low=copy.deepcopy(v2[g]); set_note(low,3,'32nd',voice='1',beam={'begin':'begin','continue':'continue','end':'end'}.get('begin'))
        # above beam handling set start below
        for b in list(low.findall('beam')): low.remove(b)
        b=ET.SubElement(low,'beam',{'number':'1'}); b.text='begin'
        meas.append(low)
        for k in range(1,4):
            high=copy.deepcopy(v1[g]); set_note(high,3,'32nd',voice='1',strip_marks=True)
            # remove accidental except first repetition if print would repeat it only once
            if k>1:
                for acc in list(high.findall('accidental')): high.remove(acc)
            b=ET.SubElement(high,'beam',{'number':'1'}); b.text='continue' if k<3 else 'end'
            meas.append(high)
    # MusicXML time cursor: after voice 1, back up to onset 0 for the sustained bass.
    bak=ET.SubElement(meas,"backup"); ET.SubElement(bak,"duration").text="72"
    # voice 2 sustained first note = dotted half
    sus=copy.deepcopy(v2[0]); set_note(sus,72,'half',voice='2',dot=True,strip_marks=True)
    # stem down
    st=sus.find('stem')
    if st is not None: st.text='down'
    meas.append(sus)
    bak2=ET.SubElement(meas,"backup"); ET.SubElement(bak2,"duration").text="72"
    fwd=ET.SubElement(meas,"forward"); ET.SubElement(fwd,"duration").text="12"; ET.SubElement(fwd,"voice").text="3"
    # voice 3: remaining five v2 notes as eighths onset 12..60
    for g in range(1,6):
        e=copy.deepcopy(v2[g]); set_note(e,12,'eighth',voice='3',strip_marks=True)
        st=e.find('stem')
        if st is not None: st.text='down'
        meas.append(e)
    for c in tail: meas.append(c)
    return meas

def is_shorthand(meas):
    ns=meas.findall('note'); v1=[n for n in ns if n.findtext('voice')=='1']; v2=[n for n in ns if n.findtext('voice')=='2']
    return (len(ns)==12 and len(v1)==6 and len(v2)==6 and all(n.find('rest') is None for n in ns)
            and all(n.findtext('duration')=='12' and n.findtext('type')=='eighth' for n in ns)
            and all(n.find('notations/ornaments/tremolo') is not None for n in v1)
            and all(n.find('notations/ornaments/tremolo') is None for n in v2))

def expand_range(root,first,last):
    ms=root.find('part').findall('measure'); changed=[]
    for mi in range(first-1,last):
        m=ms[mi]
        if is_shorthand(m):
            expand_measure(m); changed.append(mi+1)
        else:
            raise SystemExit(f'm{mi+1} does not match verified shorthand pattern')
    return changed
