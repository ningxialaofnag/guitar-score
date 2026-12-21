#!/usr/bin/env python3
"""Merge six system-level MusicXML fragments into one p01 page in measure order."""
import argparse, copy, sys
from pathlib import Path
import xml.etree.ElementTree as ET

EXPECTED = {1: range(1,6), 2: range(6,12), 3: range(12,17), 4: range(17,21), 5: range(21,24), 6: range(24,26)}

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--fragments', required=True, help='directory with p01-system-01.musicxml ...')
    ap.add_argument('--out', required=True)
    ap.add_argument('--prefix', default='p01-system-')
    args=ap.parse_args()
    in_dir=Path(args.fragments)
    roots=[]; parts=[]
    for i in range(1,7):
        p=in_dir/f'{args.prefix}{i:02d}.musicxml'
        root=ET.parse(p).getroot()
        if root.tag!='score-partwise':
            raise SystemExit(f'{p}: root is {root.tag}, not score-partwise')
        part=root.find('part')
        if part is None: raise SystemExit(f'{p}: no part')
        ms=part.findall('measure')
        exp=list(EXPECTED[i])
        if len(ms)!=len(exp):
            raise SystemExit(f'{p}: expected {len(exp)} measures, got {len(ms)}')
        roots.append(root); parts.append(part)
        print(f'fragment {i}: measures={len(ms)} numbers={[m.get("number") for m in ms]}')
    # New root from fragment 1, preserving part-list and metadata; append measures in order.
    out_root=copy.deepcopy(roots[0])
    out_part=out_root.find('part')
    for m in list(out_part.findall('measure')): out_part.remove(m)
    for i,part in enumerate(parts,1):
        for j,m in enumerate(part.findall('measure')):
            mc=copy.deepcopy(m)
            mc.set('number', str(list(EXPECTED[i])[j]))
            out_part.append(mc)
    # Explicitly preserve version 4.0 if missing.
    if not out_root.get('version'): out_root.set('version','4.0')
    ET.indent(out_root, space='  ')
    out=Path(args.out); out.parent.mkdir(parents=True,exist_ok=True)
    ET.ElementTree(out_root).write(out, encoding='utf-8', xml_declaration=True)
    # Validate parse with strict comparator's parser.
    sys.path.insert(0,'/Users/kevin/看谱软件/guitar-score/tools/omr-corpus')
    import strict_compare as sc
    parsed=sc.parse_musicxml(out)
    print('merged measures',len(parsed.measures),'events',sum(len(m.events) for m in parsed.measures))
    print('pitched',sum(1 for m in parsed.measures for e in m.events if not e.is_rest),
          'rests',sum(1 for m in parsed.measures for e in m.events if e.is_rest),
          'times',sorted({str(m.time_sig) for m in parsed.measures}),
          'keys',sorted({m.key_fifths for m in parsed.measures}),
          'clefs',sorted({str(m.clef) for m in parsed.measures}))
if __name__=='__main__': main()
