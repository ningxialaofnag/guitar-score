import sys,json,glob,difflib,collections
sys.path.insert(0,'/tmp/route-tab');import try_pos as T, try_refine as RF
from PIL import Image
import numpy as np
M={}
def load_all():
 tokens=json.load(open('/tmp/route-tab/tokens_mapped.json'))
 for pn in range(1,16):
  for sysx in T.meta[str(pn)]:
   s=sysx['sys'];top=sysx['top'];st=sysx['staff_top']-top;sb=sysx['staff_bottom']-top;sp=(sb-st)/4
   name=f'page-{pn:02d}-sys{s}';d=json.load(open(glob.glob(f'{T.base}/{name}.dets_v7_*.json')[0]));im=np.array(Image.open(f'{T.base}/{name}.png').convert('L'))
   # token lookup by det raw index (choose token whose det_cls is note and det==idx; if multiple pref note final)
   tl=collections.defaultdict(list)
   for t in tokens.get(name,[]): tl[t.get('det')].append(t)
   arr=[]
   for idx,x in enumerate(d):
    if not x['cls'].startswith('note_'):continue
    x0,y0,x1,y1=x['xyxy'];cx=(x0+x1)/2; cy=(y0+y1)/2
    if not(st-8*sp<=cy<=sb+6*sp):continue
    g=T.pitch_from_pos(round((sb-cy)/(sp/2)))
    apos=x.get('attrs',{}).get('staff_position');a=T.pitch_from_pos_token(int(apos),'') if apos is not None else None
    rc=RF.refined_cy(im,x0,y0,x1,y1);r=T.pitch_from_pos(round((sb-rc)/(sp/2)))
    tt=None
    c=[t for t in tl.get(idx,[]) if t.get('pos') is not None and str(t.get('cls','')).startswith('note_')]
    if c: tt=T.pitch_from_pos_token(c[0]['pos'],'')
    arr.append({'x':cx,'y':cy,'id':idx,'cls':x['cls'],'conf':x['conf'],'ap':x.get('attrs',{}).get('staff_position'),'G':g,'A':a,'R':r,'T':tt})
   arr.sort(key=lambda t:(t['x'],t['y']))
   M[(pn,s)]={'arr':arr,'sp':sp}
 return M
def group_seq(arr,key,sp,large=20,vtol=1.5,small=4):
 ar=[dict(a, p=a[key] if a.get(key) is not None else a['G']) for a in arr]
 n=len(ar);parent=list(range(n))
 def find(i):
  while parent[i]!=i: parent[i]=parent[parent[i]];i=parent[i]
  return i
 for i in range(n):
  for j in range(i+1,n):
   a,b=ar[i],ar[j];dx=abs(a['x']-b['x']);dy=abs(a['y']-b['y'])
   if dx<=small or (dx<=large and dy<=vtol*sp):
    ri,rj=find(i),find(j)
    if ri!=rj:parent[rj]=ri
 gr={}
 for i,a in enumerate(ar):gr.setdefault(find(i),[]).append(a)
 groups=sorted(gr.values(),key=lambda g:min(a['x'] for a in g))
 seq=[]
 for g in groups: seq += [a['p'] for a in sorted(g,key=lambda a:(a['y'],a['x']))]
 return seq,groups
def eval_key(key,getter=None):
 pages={str(p):[] for p in range(1,16)}
 for pn in range(1,16):
  for sysx in T.meta[str(pn)]:
   s=sysx['sys'];arr=M[(pn,s)]['arr']
   if getter: arr=[dict(a, **{key:getter(a)}) for a in arr]
   seq,_=group_seq(arr,key,M[(pn,s)]['sp']);pages[str(pn)]+=seq
 return pages
def report(name,pages,verbose=False):
 mt=0;Tt=0;P=0;pp=[]
 for pn in range(1,16):
  t=T.truth[str(pn)];p=pages[str(pn)];m=sum(b.size for b in difflib.SequenceMatcher(None,t,p,autojunk=False).get_matching_blocks());mt+=m;Tt+=len(t);P+=len(p);pp.append(m/len(t))
  if verbose: print(f'p{pn:02d} T{len(t):3} P{len(p):3} M{m:3} rec{m/len(t):.1%} prec{m/len(p):.1%}')
 print(f'{name:20s} rec {mt/Tt:.4%} prec {mt/P:.4%} match {mt}/{Tt} pred {P} minpage {min(pp):.1%} pages>=99 {sum(x>=.99 for x in pp)}')
 return mt/Tt,mt/P
if __name__=='__main__':
 load_all()
 for k in ['G','A','R','T']:
  report(k,eval_key(k))
 report('majority',eval_key('X',lambda a: collections.Counter([v for v in [a['G'],a['A'],a['R'],a['T']] if v]).most_common(1)[0][0]))
 report('G_or_R',eval_key('X',lambda a: a['G'] if a['G']==a['R'] else (a['A'] if a['A'] in (a['G'],a['R']) else a['G'])))
 report('agreement',eval_key('X',lambda a: (collections.Counter([v for v in [a['G'],a['A'],a['R']] if v]).most_common(1)[0][0])))
