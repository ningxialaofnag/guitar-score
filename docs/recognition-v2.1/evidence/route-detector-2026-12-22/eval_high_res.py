import sys,json,glob,math,difflib
sys.path.insert(0,'/tmp/route-tab');import try_pos as T,ensemble as E
# tokens mapped raw attr etc; only replace source detection array with ms4096
def eval_ms(mode='G',confmin=0,large=20,vtol=1.5,small=4):
 E.load_all(); pages={str(p):[] for p in range(1,16)};details={}
 for pn in range(1,16):
  for sx in T.meta[str(pn)]:
   s=sx['sys'];top=sx['top'];st=sx['staff_top']-top;sb=sx['staff_bottom']-top;sp=(sb-st)/4
   name=f'page-{pn:02d}-sys{s}';src=json.load(open(f'/tmp/route-tab/ms4096/{name}.json'));cached={a['id']:a for a in E.M[(pn,s)]['arr']}
   arr=[]
   for idx,x in enumerate(src):
    if not x['cls'].startswith('note_'):continue
    x0,y0,x1,y1=x['xyxy'];cx=(x0+x1)/2;cy=(y0+y1)/2
    if not(st-8*sp<=cy<=sb+6*sp):continue
    if x['conf']<confmin:continue
    apos=x.get('attrs',{}).get('staff_position');a=T.pitch_from_pos_token(int(apos),'') if apos is not None else None
    d={'x':cx,'y':cy,'id':idx,'cls':x['cls'],'conf':x['conf'],'ap':apos,'G':T.pitch_from_pos(math.floor((sb-cy)/(sp/2)+0.5)),'A':a,'R':None,'T':None,'src':'4096'}
    arr.append(d)
   arr.sort(key=lambda t:(t['x'],t['y']))
   if mode=='G': seq=[a['G'] for a in arr]
   elif mode=='A':seq=[a['A'] or a['G'] for a in arr]
   elif mode=='hybrid':
    for a in arr:
     # geometry when raw attributes wild? use G default; placeholder
     pass
   elif mode=='vote':
    for a in arr:
     vs=[v for v in [a['G'],a.get('A'),a.get('R'),a.get('T')] if v]
     a['X']=__import__('collections').Counter(vs).most_common(1)[0][0]
    seq,_=E.group_seq(arr,'X',sp,large,vtol,small)
   if mode!='vote':
    # need grouping for multi-note columns: simple grouping with given params on x/y
    n=len(arr);par=list(range(n))
    def find(i):
     while par[i]!=i:par[i]=par[par[i]];i=par[i]
     return i
    for i in range(n):
     for j in range(i+1,n):
      aa,bb=arr[i],arr[j]
      if abs(aa['x']-bb['x'])<=small or (abs(aa['x']-bb['x'])<=large and abs(aa['y']-bb['y'])<=vtol*sp):
       ri,rj=find(i),find(j)
       if ri!=rj:par[rj]=ri
    gr={}
    for i,a in enumerate(arr):gr.setdefault(find(i),[]).append(a)
    seq=[]
    for g in sorted(gr.values(),key=lambda g:min(a['x'] for a in g)):seq += [a[mode] or a['G'] for a in sorted(g,key=lambda a:(a['y'],a['x']))]
   pages[str(pn)]+=seq;details[(pn,s)]=arr
 return pages,details
if __name__=='__main__':
 for mode in ['G','A','vote']:
  for th in ([0] if mode=='vote' else [0,0.1]):
   pages,det=eval_ms(mode,th);print('\nMODE',mode,'th',th);Tt=3151;P=0;M=0
   for pn in range(1,16):
    t=T.truth[str(pn)];p=pages[str(pn)];m=sum(b.size for b in difflib.SequenceMatcher(None,t,p,autojunk=False).get_matching_blocks());M+=m;P+=len(p);print(f'p{pn:02d} T{len(t):3} P{len(p):3} M{m:3} rec{m/len(t):.1%} prec{m/len(p):.1%}')
   print('TOTAL',M,P,f'rec {M/Tt:.2%} prec {M/P:.2%}')
