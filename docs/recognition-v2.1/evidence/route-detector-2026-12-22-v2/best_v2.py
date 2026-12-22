import sys,json,collections,difflib,re,os
sys.path.insert(0,'/tmp/route-tab');import ensemble as E, accidental_layer as A
C=json.load(open('/tmp/route-tab/candidates.json'))
truthsys={pn:[s['notes'] for s in json.load(open(f'/Users/kevin/Documents/musvit-eval/out/readers/p{pn:02d}.json'))['systems']] for pn in range(1,16)}
acc_by_sys={(p,s):(ac,bars) for p,s,ac,bars in A.detect_acc(E.T.base)}
def mm(t,p):return sum(b.size for b in difflib.SequenceMatcher(None,t,p,autojunk=False).get_matching_blocks())
def base_pitch(a,top,bot,sp):
 maj2=collections.Counter([a.get(k) for k in ['G','R','T','C'] if a.get(k)]).most_common(1)[0][0]
 if a['y']<top-sp*.5 or a['y']>bot+sp*.5:return a['S']
 return maj2
def build(bconf=0.1,dy=10,hconf=.25,morph=True):
 pages={str(p):[] for p in range(1,16)};seqs={}
 for key,v in C.items():
  pn,s=v['pn'],v['s'];top=v['staff_centers'][-1];bot=v['staff_centers'][0];sp=v['sp'];arr=[]
  for a in v['base']:
   if a['conf']<bconf:continue
   b=dict(a);b['X']=base_pitch(a,top,bot,sp);b['_src']='base';arr.append(b)
  for a in v['hi']:
   if a['conf']<hconf or any(abs(a['x']-b['x'])<=9 and abs(a['y']-b['y'])<=dy for b in arr):continue
   b=dict(a);b['X']=b['S'];b['_src']='hi';arr.append(b)
  if morph:
   for a in v['morph']:
    ok=(a['x']>=120 and 13<=a['h']<=20 and a['w']<=34 and a['fill']>=.62 and a['area']>=200 and a['w']/a['h']<=2.2 and (a['y']<top-.4*sp or a['y']>bot+.4*sp))
    if not ok:continue
    if any(abs(a['x']-b['x'])<=9 and abs(a['y']-b['y'])<=dy for b in arr):continue
    b=dict(a);b['X']=b['S'];b['_src']='morph';arr.append(b)
  ac,bars=acc_by_sys[(pn,s)]
  for sign in ac:
   bs=[x for x in bars if x>sign['x']+2];border=bs[0] if bs else 1e9;target=A.extract_pitch_letter_oct(sign['pitch'])
   for a in arr:
    if a['x']<=sign['x']-2 or a['x']>=border:continue
    nat=a['X'];mine=A.extract_pitch_letter_oct(nat)
    if nat.endswith('#') or nat.endswith('b'):continue
    if mine==target:a['X']=nat[:-1]+'#'+nat[-1]
  seq,gr=E.group_seq(arr,'X',sp);seqs[(pn,s)]=seq;pages[str(pn)]+=seq
 return pages,seqs
if __name__=='__main__':
 pages,seqs=build();M=P=0
 for pn in range(1,16):
  t=E.T.truth[str(pn)];p=pages[str(pn)];m=mm(t,p);M+=m;P+=len(p);print(f'p{pn:02d} T{len(t):3d} P{len(p):3d} M{m:3d} rec{m/len(t):.3%} prec{m/len(p):.3%}')
 print('TOTAL',M,P,round(M/3151*100,3),round(M/P*100,3))
