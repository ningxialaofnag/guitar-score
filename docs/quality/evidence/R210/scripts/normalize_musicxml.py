#!/usr/bin/env python3
"""Candidate-only normalization; does not modify inputs or the repo comparator.
- merge_multi_part: overlay candidate parts measure-by-measure (for strict_compare single-part input).
- guitar8vb: diagnostic only: make G2 read as sounding an octave lower per classical-guitar notation.
"""
import argparse, copy, glob, os, xml.etree.ElementTree as ET

def dur(el): return float(el.findtext('duration') or 0)
def end_cursor(measure):
    cur = 0.0
    for ch in list(measure):
        if ch.tag == 'backup': cur -= dur(ch)
        elif ch.tag == 'forward': cur += dur(ch)
        elif ch.tag == 'note' and ch.find('chord') is None and ch.find('grace') is None:
            cur += dur(ch)
    return cur

def merge_multi(root):
    parts = root.findall('part')
    if len(parts) == 1: return root
    out = copy.deepcopy(root)
    base = parts[0]
    p0id = base.get('id','P1')
    maxm = max(len(p.findall('measure')) for p in parts)
    newpart = ET.Element('part', {'id': p0id})
    for i in range(maxm):
        ms = [p.findall('measure')[i] if i < len(p.findall('measure')) else ET.Element('measure') for p in parts]
        number = next((m.get('number') for m in ms if m.get('number')), str(i+1))
        nm = ET.SubElement(newpart,'measure',{'number':number})
        for pi,m in enumerate(ms):
            if pi == 0:
                # preserve attributes/dynamics? strict parser only reads attrs + notes/time; keep attrs and notes.
                for ch in list(m):
                    if ch.tag not in ('barline','print'): nm.append(copy.deepcopy(ch))
            else:
                # overlay at time zero using backup to start
                start = end_cursor(parts[0].findall('measure')[i]) if i < len(parts[0].findall('measure')) else 0.0
                if start > 0:
                    b=ET.SubElement(nm,'backup'); ET.SubElement(b,'duration').text=str(int(round(start)))
                for ch in list(m):
                    if ch.tag in ('barline','print','direction','attributes'): continue
                    nm.append(copy.deepcopy(ch))
    for ch in list(out):
        if ch.tag == 'part': out.remove(ch)
    # single score-part
    pl = out.find('part-list')
    if pl is not None:
        keep = pl.findall('score-part')[0]
        for x in list(pl): pl.remove(x)
        pl.append(keep)
    out.append(newpart)
    return out

def guitar8vb(root):
    for part in root.findall('part'):
        has_clef_before_note = False
        for mi, measure in enumerate(part.findall('measure')):
            inserted=False
            for ch in list(measure):
                if ch.tag == 'attributes':
                    for clef in ch.findall('clef'):
                        sign = (clef.findtext('sign') or '').upper()
                        line = clef.findtext('line')
                        oc = clef.find('clef-octave-change')
                        if sign == 'G' and (line in (None,'2')) and (oc is None or int(oc.text or 0)==0):
                            if oc is None:
                                oc=ET.SubElement(clef,'clef-octave-change')
                            oc.text='-1'; inserted=True
                        has_clef_before_note=True
                elif ch.tag == 'note':
                    if not has_clef_before_note:
                        at=ET.Element('attributes'); cl=ET.SubElement(at,'clef')
                        ET.SubElement(cl,'sign').text='G'; ET.SubElement(cl,'line').text='2'; ET.SubElement(cl,'clef-octave-change').text='-1'
                        # insert before the first note
                        measure.insert(list(measure).index(ch),at)
                        has_clef_before_note=True; inserted=True
                    break
        return root

def main():
    ap=argparse.ArgumentParser(); ap.add_argument('--in',dest='inp',required=True); ap.add_argument('--out',required=True)
    ap.add_argument('--merge-multi-part',action='store_true'); ap.add_argument('--guitar8vb',action='store_true'); a=ap.parse_args()
    os.makedirs(a.out,exist_ok=True)
    for f in sorted(glob.glob(os.path.join(a.inp,'*.musicxml'))):
        root=ET.parse(f).getroot()
        if a.merge_multi_part: root=merge_multi(root)
        if a.guitar8vb: root=guitar8vb(root)
        ET.ElementTree(root).write(os.path.join(a.out,os.path.basename(f)),encoding='utf-8',xml_declaration=True)
if __name__=='__main__': main()
