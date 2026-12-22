import fitz, os, sys, json, collections
PDF=os.path.expanduser('~/Downloads/古典吉他谱全集/索尔 12首圆舞曲 [Eythor Thorlaksson修订指法].pdf')
NAMES=['C','D','E','F','G','A','B']; SEMI={'C':0,'D':2,'E':4,'F':5,'G':7,'A':9,'B':11}
PCS={0:('C',0),1:('C',1),2:('D',0),3:('D',1),4:('E',0),5:('F',0),6:('F',1),7:('G',0),8:('G',1),9:('A',0),10:('A',1),11:('B',0)}
def find_staves(page):
 out=[]
 for d in page.get_drawings():
  if d['type']!='s' or len(d['items'])!=5: continue
  pts=[]; ok=True
  for it in d['items']:
   if it[0]!='l' or abs(it[1].y-it[2].y)>0.01 or abs(it[1].x-it[2].x)<100: ok=False;break
   pts.append(it[1].y)
  if not ok: continue
  ys=sorted(set(round(y,1) for y in pts))
  if len(ys)==5 and abs((ys[-1]-ys[0])-20)<0.5:
   xs=[it[1].x for it in d['items']]+[it[2].x for it in d['items']]
   out.append((min(xs),max(xs),ys))
 return sorted(out,key=lambda s:s[2][0])
def find_barlines(page,staff):
 top,bot=staff[2][0],staff[2][-1]; xs=set()
 for d in page.get_drawings():
  if d['type']!='s' or (d.get('width') or 0)>1: continue
  for it in d['items']:
   if it[0]=='l' and abs(it[1].x-it[2].x)<0.05 and abs(it[1].y-it[2].y)>=18.5:
    x=it[1].x; y0=min(it[1].y,it[2].y); y1=max(it[1].y,it[2].y)
    if y0>=top-1 and y1<=bot+1 and staff[0]-3<=x<=staff[1]+3: xs.add(round(x,1))
 return sorted(xs)
def base_name(y,staff):
 top,bottom=staff[2][0],staff[2][-1]; sp=(bottom-top)/4; step=(bottom-y)/(sp/2); n=round(step)
 idx=30+n; return NAMES[idx%7]+str(idx//7),n
def pitch_with(nm,acc):
 if acc == '#': return nm[0]+'#'+nm[1:]
 if acc == 'b': return nm[0]+'b'+nm[1:]
 return nm
def extract_page(pdf,page_index):
 pg=fitz.open(pdf)[page_index]; staves=find_staves(pg)
 chars=[]
 for b in pg.get_text('rawdict')['blocks']:
  for l in b.get('lines',[]):
   for s in l.get('spans',[]):
    if not (s['font'].startswith('T') and not s['font'].startswith('Times')): continue
    for c in s['chars']:
     if c['c'] in 'œä#bnI': chars.append({'c':c['c'],'x':round(c['origin'][0],2),'y':round(c['origin'][1],2)})
 ev=[]
 for c in chars:
  ds=[abs(c['y']-(s[2][0]+s[2][-1])/2) for s in staves]; i=min(range(len(staves)),key=lambda i:ds[i])
  top,bot=staves[i][2][0],staves[i][2][-1]
  if not (top-45<=c['y']<=bot+35): continue
  c['sys']=i+1; ev.append(c)
 for c in ev:
  if c['c']=='I': c['c']='#'
 notes=[c for c in ev if c['c'] in 'œä']; accs=[c for c in ev if c['c'] in '#bn']
 # dedupe visual glyphs drawn twice for two voices (same sys/x/y) and sort by physical column
 bykey={}
 for n in notes:
  k=(n['sys'],round(n['x'],1),round(n['y'],1))
  if k not in bykey: bykey[k]=n
 notes=list(bykey.values())
 # key signature is per system: consecutive accidental glyphs starting just
 # after the clef, following the standard sharp/flat order and ~7.18pt pitch.
 SHARP_ORDER='FCGDAEB'; FLAT_ORDER='BEADGCF'
 key_maps={}; sig_glyphs=[]
 for s in range(1,len(staves)+1):
  st=staves[s-1]; top,bot=st[2][0],st[2][-1]
  cand=[]
  for a in accs:
   if a['sys']==s and 68<=a['x']<=100 and top-16<=a['y']<=bot+16:
    nm,_=base_name(a['y'],st); cand.append((a['x'],a['c'],nm[0],a))
  cand.sort(key=lambda z:z[0])
  km={}
  if cand and 69.0<=cand[0][0]<=80.0:
   typ=cand[0][1]; order=SHARP_ORDER if typ=='#' else FLAT_ORDER
   if cand[0][2]==order[0]:
    first_x=cand[0][0]; used=set()
    for k in range(7):
     ex=first_x+7.18*k
     hit=None
     for x,t,let,a in cand:
      if id(a) in used: continue
      if abs(x-ex)<=1.6 and t==typ and let==order[k]: hit=(x,t,let,a); break
     if hit is None: break
     x,t,let,a=hit; a['key_sig']=True; km[let]=typ; used.add(id(a))
     if s==1: sig_glyphs.append((t,let,x,a['y']))
  key_maps[s]=km
 # bind accidental to next notehead to the right at same staff position
 for a in accs:
  if a.get('key_sig'): continue
  cand=[n for n in notes if n['sys']==a['sys'] and 0<n['x']-a['x']<=14 and abs(n['y']-a['y'])<=1.6]
  if not cand:
   a['unbound']=True; continue
  t=min(cand,key=lambda n:n['x']); t.setdefault('accs',[]).append(a['c']); a['target']=t
 # assign columns by x: tolerance 2pt (old engraving offsets chord heads by ~0.02–0.1pt)
 for s in range(1,len(staves)+1):
  sn=sorted([n for n in notes if n['sys']==s],key=lambda n:n['x'])
  cols=[]; cur=[]; last=None
  for n in sn:
   if last is None or n['x']-last<=2.0: cur.append(n)
   else: cols.append(cur); cur=[n]
   last=n['x']
  if cur: cols.append(cur)
  colid=0
  for col in cols:
   col.sort(key=lambda n:n['y'])
   colid+=1
   for j,n in enumerate(col): n['col']=colid; n['in_col']=j; n['col_x']=round(min(x['x'] for x in col),2)
 # accidentals within measure: initial probe direct plus propagate through following same-name/octave notes until barline
 for s in range(1,len(staves)+1):
  sn=sorted([n for n in notes if n['sys']==s],key=lambda n:(n['col'],n['in_col']))
  bl=[x for x in find_barlines(pg,staves[s-1])]
  # segment index = number of barlines left of note (at same x as barline belongs to boundary after left notes)
  state=dict(key_maps[s])
  # group by col for state updates
  bycol=collections.OrderedDict()
  for n in sn: bycol.setdefault(n['col'],[]).append(n)
  prev_seg=0
  for col,ns in bycol.items():
   x=ns[0]['col_x']; seg=sum(1 for b in bl if b<x-0.5)
   if seg!=prev_seg: state=dict(key_maps[s]); prev_seg=seg
   # update state from all accidentals attached in this column before applying
   for n in ns:
    for a in n.get('accs',[]):
     nm,_=base_name(n['y'],staves[s-1]); state[nm[0]]=a
   for n in ns:
    nm,_=base_name(n['y'],staves[s-1]); acc=state.get(nm[0])
    n['pitch']=pitch_with(nm,acc) if acc else nm
    n['base']=nm; n['effective_acc']=acc
 rows=[]
 for s in range(1,len(staves)+1):
  ns=sorted([n for n in notes if n['sys']==s],key=lambda n:(n['col'],n['in_col']))
  for n in ns: rows.append({'pitch':n['pitch'],'x':n['x'],'y':n['y'],'sys':s,'base':n['base'],'accs':n.get('accs'),'effective_acc':n.get('effective_acc')})
 unbound=[]; courtesy=[]
 for a in accs:
  if not a.get('unbound'): continue
  lastx=max((n['x'] for n in notes if n['sys']==a['sys']),default=-1)
  label=a['c']+'@'+str(a['x'])+','+str(a['y'])
  if a['x']>lastx+10: courtesy.append(label)
  else: unbound.append(label)
 return staves,rows,unbound,(key_maps,sig_glyphs),courtesy
if __name__=='__main__':
 src=sys.argv[1]; pages=[int(x) for x in sys.argv[2].split(',')]; outpdf=sys.argv[3]; outtruth=sys.argv[4]
 d=fitz.open(src); new=fitz.open(); truth={}; details={}
 for k,pi in enumerate(pages,1):
  new.insert_pdf(d,from_page=pi-1,to_page=pi-1)
  st,rows,unbound,sig,courtesy=extract_page(src,pi-1)
  truth[str(k)]=[r['pitch'] for r in rows]; details[str(k)]=rows
  print('new page',k,'orig',pi,'staves',len(st),'notes',len(rows),'keysig',sig,'sharps',sum(r['effective_acc']=='#' for r in rows),'flats',sum(r['effective_acc']=='b' for r in rows),'unbound',unbound[:5],len(unbound),'courtesy_right',len(courtesy))
 new.save(outpdf); json.dump(truth,open(outtruth,'w'),ensure_ascii=False); json.dump(details,open(outtruth+'.details.json','w'),ensure_ascii=False)
