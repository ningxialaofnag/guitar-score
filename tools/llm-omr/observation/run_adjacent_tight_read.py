#!/usr/bin/env python3
"""Caller for the r5 tight single-target accidental screen (cached by default).

The frozen target list is evidence, not truth: one entry per baseline
automatic head.  Existing response files are reused; pass --provider only to
fill missing calls.  The actual screen is disabled reasoning.  Follow-up
thinking calls for the disagreements were separately archived under
tight-thinking-attempts/{4096,8192}; far-followup holds the three wide-left
reads for the two audit-flagged low notes.  All are replayed without network
by run_adjacent_recovery.py.
"""
from __future__ import annotations
import argparse, base64, hashlib, json, time, urllib.request
from pathlib import Path
import cv2, numpy as np

PROMPT = '''这是从五线谱原图紧贴单个目标符头裁出的放大片段。目标音符是位于画面水平约三分之二、垂直正中的印刷实心或空心符头。请只检查它左侧、可能相隔最多约一个符头宽度的临时记号；它不一定碰到符头。还要排除只属于更靠左的另一个音符的记号，以及指法数字0/1/2/3/4、圈号、谱号、符干、连线、休止符、文字等非变音形状。

请仔细区分三种形状：sharp 是♯（常见四条笔画交叉，有上下两个近方形的空腔）；flat 是♭；natural 是♮（常见两条平行竖笔配斜向粗笔，像小梯子）。扫描目标左侧后，回答紧邻该目标符头、对它起作用的那个印刷记号是什么；没有就 none。不要根据调号、音名、和弦、重复规律推断，只按可见字形。若有两种字形靠得很近，选离目标符头最近且作用于它的变音号。

只输出JSON：{"target_kind":"filled|hollow|not_notehead","accidental":"none|sharp|flat|natural","uncertain":false,"doubt":""}'''
SYSTEM = '你是严谨的乐谱印刷符号观察员。只依据图像中可见的墨迹形状，不猜。只输出一个合法 JSON。'

def main():
    root = Path(__file__).resolve().parents[3]
    ap = argparse.ArgumentParser(); ap.add_argument('--out', type=Path, default=root/'docs/quality/evidence/R213/observation-first-adjacent-r5-audit-recovery'); ap.add_argument('--provider', type=Path); args = ap.parse_args()
    targets = json.loads((args.out/'tight-targets.json').read_text(encoding='utf-8'))
    provider = json.loads(args.provider.read_text(encoding='utf-8')) if args.provider else None
    calls = hits = 0
    for item in targets:
        cache = args.out/'tight-responses'/f"{item['name']}.json"; crop = args.out/item['crop']
        if cache.exists():
            hits += 1; continue
        if provider is None: raise FileNotFoundError(cache)
        if not crop.exists():
            rec = next(r for r in json.loads((root/'docs/quality/evidence/R213/observation-first-adjacent-r4-guarded/prediction.json').read_text())['records'] if r['page']==item['page'] and r['measure']==item['measure'])
            left,top,right,bottom=rec['source_rect_in_page_preprocess']; sysno=rec['system']
            im=cv2.imread(str(root/f"docs/quality/evidence/R213/runs/{item['page']}/preprocess/{item['page']}-system-{sysno:02d}.png"),cv2.IMREAD_GRAYSCALE)[top:bottom,left:right]
            x,y=int(round(item['cx'])),int(round(item['cy'])); L,R,T,B=170,85,70,70
            canvas=np.full((T+B,L+R),255,np.uint8); x0=max(0,x-L); y0=max(0,y-T); x1=min(im.shape[1],x+R); y1=min(im.shape[0],y+B)
            canvas[y0-(y-T):y1-(y-T),x0-(x-L):x1-(x-L)]=im[y0:y1,x0:x1]
            crop.parent.mkdir(parents=True,exist_ok=True); cv2.imwrite(str(crop),cv2.resize(canvas,None,fx=2,fy=2,interpolation=cv2.INTER_CUBIC))
        p=provider; img=crop; encoded=base64.b64encode(img.read_bytes()).decode('ascii')
        body={'model':p.get('model','deepseek-flash'),'stream':False,'max_tokens':1024,'system':SYSTEM,'messages':[{'role':'user','content':[{'type':'image','source':{'type':'base64','media_type':'image/png','data':encoded}},{'type':'text','text':PROMPT}]}],'thinking':{'type':'disabled'}}
        if p.get('temperature') is not None: body['temperature']=p['temperature']
        endpoint=p['endpoint'].rstrip('/'); url=endpoint+('/messages' if endpoint.endswith('/v1') else '/v1/messages')
        headers={'content-type':'application/json','anthropic-version':'2023-06-01','x-api-key':'unused'}; headers[p.get('auth_header','x-api-key')]=p.get('auth_prefix','')+p.get('token',''); headers.update(p.get('extra_headers',{}))
        req=urllib.request.Request(url,data=json.dumps(body).encode(),headers=headers,method='POST'); t=time.time()
        with urllib.request.urlopen(req,timeout=provider.get('request_timeout_ms',120000)/1000.0) as rr: out=json.loads(rr.read())
        text=''.join(b.get('text','') for b in out.get('content',[]) if b.get('type')=='text')
        cache.write_text(json.dumps({'prompt_sha256':hashlib.sha256(PROMPT.encode()).hexdigest(),'image_sha256':hashlib.sha256(img.read_bytes()).hexdigest(),'response':{'text':text,'usage':out.get('usage',{}),'stop_reason':out.get('stop_reason',''),'latency_s':round(time.time()-t,3)}},ensure_ascii=False,indent=1),encoding='utf-8'); calls+=1
    print(json.dumps({'targets':len(targets),'cache_hits':hits,'calls_made':calls}))

if __name__=='__main__': main()
