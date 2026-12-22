#!/usr/bin/env python3
"""Extract printed noteheads + written pitches from Sibelius vector PDFs.

Ground truth comes from the PDF's embedded Opus glyph positions, not from
r218 and not from any model output.  In this Sibelius/Opus edition:
  - OpusSpecial f066/f046 are filled/hollow noteheads;
  - Opus f077 is the stemless whole-note glyph;
  - Opus f023 is sharp, f06e natural, and f062 flat (pass --flat-code 0xf062
    for the edition that uses that code).
The paired MIDI is only an independent sanity check.  It can contain
repeat-unrolled duplicates, unison voices doubling a shared printed notehead,
tied notes without a new MIDI attack, and a performed final chord omitted by
the engraving.  Validation therefore reports an LCS alignment and unmatched
printed notes instead of forcing a one-to-one sequence match.
"""
import argparse, collections, json, os, sys
import fitz

SHARP_ORDER='FCGDAEB'
NAMES=['C','C#','D','D#','E','F','F#','G','G#','A','A#','B']

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('pdf');ap.add_argument('midi');ap.add_argument('--out-prefix',required=True)
    ap.add_argument('--truth',required=True);ap.add_argument('--meta',required=True)
    ap.add_argument('--key-sharps',type=int,default=None)
    ap.add_argument('--max-pages',type=int,default=None)
    ap.add_argument('--flat-code',type=lambda s:int(s,16),default=None)
    args=ap.parse_args()
    doc=fitz.open(args.pdf)
    truth={};vmeta=[];all_groups=[];all_note_details=[]
    global_ks=None
    n_pages=len(doc) if args.max_pages is None else min(len(doc),args.max_pages)
    for pi in range(n_pages):
        pg=doc[pi]
        ys=[]
        for path in pg.get_drawings():
            for it in path['items']:
                if it[0]=='l':
                    a,b=it[1],it[2]
                    if abs(a.y-b.y)<0.05 and abs(a.x-b.x)>100:
                        ys.append(round(a.y,2))
        ys=sorted(set(ys)); staves=[]
        for y in ys:
            if not staves or y-staves[-1][-1]>7: staves.append([y])
            else: staves[-1].append(y)
        staves=[s for s in staves if len(s)==5 and 15 <= s[-1]-s[0] <= 25]
        raw=pg.get_text('rawdict');texts=[];notes=[]
        for b in raw['blocks']:
            for l in b.get('lines',[]):
                for s in l.get('spans',[]):
                    fn=s['font']
                    if fn not in ('Opus','OpusSpecial'): continue
                    for c in s['chars']:
                        code=ord(c['c']);x,y=c['origin']
                        texts.append((fn,code,x,y,c['bbox']))
                        if (fn=='OpusSpecial' and code in (0xf066,0xf046)) or (fn=='Opus' and code==0xf077):
                            notes.append({'x':x,'y':y,'hollow':code in (0xf046,0xf077)})
        # Sibelius can emit two glyph draws at the exact same coordinates for
        # unison voices sharing one visible notehead.  The raster contains one
        # printed oval there, so count it once (record the dropped overlay).
        seen_xy=set(); unique_notes=[]
        overlay_dups=0
        for n in notes:
            k=(round(n['x'],2),round(n['y'],2))
            if k in seen_xy:
                overlay_dups+=1
                continue
            seen_xy.add(k); unique_notes.append(n)
        notes=unique_notes
        if overlay_dups:
            print(f'PAGE {pi+1}: removed {overlay_dups} exact-coordinate overlay glyph draws',flush=True)
        # assign staff and pitch class/octave
        for n in notes:
            i,s=min(enumerate(staves),key=lambda t:abs(n['y']-(t[1][0]+t[1][-1])/2))
            n['staff']=i;n['staves']=s
            sp=(s[-1]-s[0])/4.0
            dd=round((n['y']-s[0])/(sp/2)); ns=(5*7+3)-dd
            n['letter']='CDEFGAB'[ns%7];n['octave']=ns//7;n['natural_midi']={'C':0,'D':2,'E':4,'F':5,'G':7,'A':9,'B':11}[n['letter']]+12*(n['octave']+1)
        # key signature sharp count inferred from first staff page 1 unless supplied
        if global_ks is None:
            s0=staves[0];f0=min(n['x'] for n in notes if n['staff']==0)
            ks=sum(1 for t in texts if t[0]=='Opus' and t[1]==0xf023 and s0[0]-5<=t[3]<=s0[-1]+20 and t[2]<f0-1)
            global_ks=args.key_sharps if args.key_sharps is not None else ks
        # vector barylines per staff
        staff_meta=[]
        page_groups=[]
        for i,s in enumerate(staves):
            bx=[]
            for path in pg.get_drawings():
                for it in path['items']:
                    if it[0]=='l':
                        a,b=it[1],it[2]
                        if (abs(a.x-b.x)<0.05 and min(a.y,b.y)>=s[0]-0.6 and max(a.y,b.y)<=s[-1]+0.6
                            and abs(a.y-b.y)>=s[-1]-s[0]-2 and a.x>=45):
                            bx.append(round(a.x,1))
            bars=[]
            for x in sorted(set(bx)):
                if not bars or x-bars[-1]>4: bars.append(x)
            staff_texts=[t for t in texts if t[0]=='Opus' and s[0]-25<=t[3]<=s[-1]+28]
            sharp_events=sorted([t for t in staff_texts if t[1]==0xf023],key=lambda t:t[2])
            key_ev=sharp_events[:global_ks]   # key signature glyphs at staff start
            local_sharps=sharp_events[global_ks:]
            local_nats=sorted([t for t in staff_texts if t[1]==0xf06e],key=lambda t:t[2])
            if args.flat_code is not None:
                local_flats=sorted([t for t in staff_texts if t[1]==args.flat_code],key=lambda t:t[2])
            else: local_flats=[]
            nstaff=[n for n in notes if n['staff']==i]
            # map symbol y -> letter+oct via staff position
            def y_to_letter_oct(y):
                sp=(s[-1]-s[0])/4.0
                dd=round((y-s[0])/(sp/2)); ns=(5*7+3)-dd
                return 'CDEFGAB'[ns%7]+str(ns//7)
            events=[]
            for kind,arr in [('sharp',local_sharps),('natural',local_nats),('flat',local_flats)]:
                for fn,code,x,y,bbox in arr:
                    end=min([b for b in bars if b>x+2],default=1e9)
                    events.append({'x':x,'y':y,'kind':kind,'pitch':y_to_letter_oct(y),'end':end})
            for n in nstaff:
                nat=n['letter']+str(n['octave'])
                cand=[e for e in events if e['x']<n['x']-0.5 and n['x']<e['end'] and e['pitch']==nat]
                acc=None
                if cand:
                    e=max(cand,key=lambda e:e['x']);acc=e['kind'];n['acc']=e['kind']
                elif n['letter'] in SHARP_ORDER[:global_ks]:
                    acc='key';n['acc']='key'
                else:
                    acc=None;n['acc']='none'
                n['midi']=n['natural_midi']+ (1 if acc in ('sharp','key') else -1 if acc=='flat' else 0)
                n['name']=n['letter']+({'sharp':'#','key':'#','flat':'b'}.get(acc,''))+str(n['octave'])
            ns=sorted(nstaff,key=lambda n:(n['x'],n['y']))
            groups=[]
            for n in ns:
                if groups and n['x']-groups[-1][-1]['x']<=1.8: groups[-1].append(n)
                else: groups.append([n])
            for g in groups:
                g.sort(key=lambda n:n['y'])
                page_groups.append((i,g))
            staff_meta.append({'staff':i+1,'top':s[0],'bottom':s[-1],'bars':bars,'notes':len(nstaff),'groups':len(groups)})
        # flatten page groups in reading order
        page_names=[]
        for i,g in page_groups:
            mids=[n['midi'] for n in g]
            page_names.extend(n['name'] for n in g)
            all_groups.append(tuple(sorted(mids,reverse=True)))
            for j,n in enumerate(g):
                all_note_details.append({'page':pi+1,'staff':n['staff']+1,'x':round(n['x'],2),'y':round(n['y'],2),
                    'name':n['name'],'midi':n['midi'],'letter':n['letter'],'octave':n['octave'],'acc':n['acc'],
                    'hollow':n['hollow'],'group':len(all_groups)-1,'in_group':j})
        truth[str(pi+1)]=page_names
        vmeta.append({'page':pi+1,'staves':staff_meta,'notes':len(page_names)})
        print(f'PAGE {pi+1}: staves={len(staves)} notes={len(page_names)} key_sharps={global_ks}',flush=True)
    # validate against paired MIDI (repeat-unrolled sequence is a superset)
    import mido
    m=mido.MidiFile(args.midi);mgroups=[]
    for tr in m.tracks:
        tick=0;d=collections.defaultdict(list)
        for msg in tr:
            tick+=msg.time
            if msg.type=='note_on' and msg.velocity>0:d[tick].append(msg.note+12)
        for t in sorted(d): mgroups.append(tuple(sorted(d[t],reverse=True)))
    # MIDI differs from the printed page in three expected ways: unison
    # voices can duplicate a note-on, tied destinations are printed noteheads
    # without a new attack, and a performed final chord may not be engraved
    # as separate attacked notes.  Use an LCS (not a greedy earliest-pitch
    # match) and report the aligned fraction and the unmatched printed notes.
    import difflib
    vflat=[m for g in all_groups for m in g]
    mflat=[m for g in mgroups for m in g]
    sm=difflib.SequenceMatcher(None,vflat,mflat,autojunk=False)
    mb=[x for x in sm.get_matching_blocks() if x.size]
    matched=sum(x.size for x in mb)
    matched_v=set()
    for x in mb: matched_v.update(range(x.a,x.a+x.size))
    unmatched_v=[i for i in range(len(vflat)) if i not in matched_v]
    print('VECTOR GROUPS',len(all_groups),'NOTES',len(vflat),'MIDI GROUPS',len(mgroups),'MIDI NOTEONS+12',len(mflat))
    print('VALIDATION LCS matched',matched,'of',len(vflat),'printed notes; unmatched',len(unmatched_v),unmatched_v[:20])
    # save the meta before deciding; exit status only gates whether it is a
    # clean full alignment.  A small unmatched set must be adjudicated by hand.
    clean=(matched==len(vflat))
    json.dump(truth,open(args.truth,'w'),ensure_ascii=False,indent=1)
    json.dump({'pdf':args.pdf,'midi':args.midi,'key_sharps':global_ks,'pages':vmeta,
               'note_details':all_note_details,'midi_validation':{'vector_groups':len(all_groups),'vector_notes':sum(len(x) for x in truth.values()),
               'midi_groups':len(mgroups),'lcs_matched':matched,'unmatched_vector_indices':unmatched_v,'clean_full_alignment':clean}},
              open(args.meta,'w'),ensure_ascii=False,indent=1)
    if not clean:
        print('UNMATCHED PRINTED NOTES (inspect before using truth):',unmatched_v[:20])
if __name__=='__main__':main()
