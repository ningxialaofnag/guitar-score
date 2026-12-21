import json,base64,urllib.request,urllib.error,time,ssl,sys
from pathlib import Path
ROOT=Path('/Users/kevin/看谱软件/guitar-score')
EV=ROOT/'docs/quality/evidence/R213/runs/p01'
OUT=ROOT/'docs/quality/evidence/R213/diagnostics/stage-provenance/prompt-probes'
cfg=json.load(open('/tmp/gs-llm-r213/provider.json'))
calls=json.load(open(EV/'calls.json'))
BASE=calls[5]  # original initial call, system 6, m24-25
tok=cfg['token']; endpoint=cfg['endpoint'].rstrip('/'); url=(endpoint+'/messages') if endpoint.endswith('/v1') else endpoint+'/v1/messages'

def payload(user, ids):
    content=[]
    for iid in ids:
        p=EV/'model-inputs'/(iid+'.jpg'); b=p.read_bytes()
        content.append({'type':'image','source':{'type':'base64','media_type':'image/jpeg','data':base64.b64encode(b).decode()}})
    content.append({'type':'text','text':user})
    body={'model':cfg['model'],'stream':False,'max_tokens':cfg.get('max_tokens',96000),'system':BASE['request_system'],
          'messages':[{'role':'user','content':content}],
          'thinking':{'type':'enabled'},'output_config':{'effort':'high'}}
    return {'url':url,'body':body}

def run(name,user,ids):
    p=payload(user,ids); h={'content-type':'application/json','accept':'application/json','anthropic-version':'2023-01-01',cfg.get('auth_header','x-api-key'):cfg.get('auth_prefix','')+tok}
    for k,v in cfg.get('extra_headers',{}).items(): h[k]=v
    req=urllib.request.Request(p['url'],data=json.dumps(p['body']).encode(),headers=h)
    t=time.time()
    out={'name':name,'started_epoch':int(t),'request_user':user,'image_ids':ids,'request_system':BASE['request_system'],'model':cfg['model'],'effort':'high'}
    try:
        with urllib.request.urlopen(req,timeout=900,context=ssl._create_unverified_context()) as r: d=json.load(r)
        texts=[]; thinks=[]
        for v in d.get('content',[]):
            if v.get('type')=='text': texts.append(v.get('text',''))
            elif v.get('type')=='thinking': thinks.append(v.get('thinking',''))
        out.update(status='ok',elapsed_s=time.time()-t,response_text=''.join(texts),thinking=''.join(thinks),usage=d.get('usage',{}),stop_reason=d.get('stop_reason'),request_id=d.get('id'))
    except Exception as e:
        out.update(status='error',elapsed_s=time.time()-t,error=repr(e))
    (OUT/(name+'.json')).write_text(json.dumps(out,ensure_ascii=False,indent=2))
    print(name,out['status'],out.get('elapsed_s'),out.get('usage'),flush=True)

if __name__=='__main__':
    # 单变量 1：与归档初识完全同一提示、同一三张图、同一参数，仅追加“不要用指法/把位/和弦习惯推断音高”。
    add='\n补充（只改这一条）：弦号、圈号、左右手指法、把位、作品与和弦习惯都不能用来推断音高；音高只看符头与五线谱线/间、加线的位置。'
    run('anti-fingering', BASE['request_user']+add, BASE['image_ids'])
    # 单变量 2：仅把三张图减为一张整行全宽图，并同步改掉图片说明中的左右块描述；其它提示原样。
    old='图片：id=s06-full 4100×739；id=s06-left 2378×739；id=s06-right 2378×739。整行全宽图在第1张；左右块有重叠，不要重复写。'
    new='图片：id=s06-full 4100×739（整行全宽图）。'
    assert old in BASE['request_user']
    run('single-full-image', BASE['request_user'].replace(old,new), ['s06-full'])
