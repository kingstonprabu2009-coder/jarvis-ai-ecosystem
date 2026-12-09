#!/usr/bin/env python3
"""Read-only candidate-model comparison through the authenticated Worker route."""
import json, os, sys, urllib.request, urllib.error
from pathlib import Path
base=os.environ.get('JARVIS_WORKER_URL','https://jarvis-cloud-brain-v2-20261129.kingstonprabu2009.workers.dev').rstrip('/')
token=os.environ.get('JARVIS_BENCH_BEARER','')
if not token:
 print('AUTH NOT VERIFIED: JARVIS_BENCH_BEARER missing; value not printed.'); sys.exit(2)
req=urllib.request.Request(base+'/internal/brain-model-bench',data=json.dumps({'runs':10,'prompt':'வணக்கம், இன்று எப்படி இருக்கிறீர்கள்? ஒரு குறுகிய பதில் சொல்லுங்கள்.'}).encode(),headers={'Authorization':'Bearer '+token,'Content-Type':'application/json','User-Agent':'JARVIS-Brain-Model-Bench/1.0'},method='POST')
try:
 with urllib.request.urlopen(req,timeout=1700) as r: result=json.loads(r.read().decode())
 Path('brain-model-bench.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
 models=result.get('models') or []
 by_model={m.get('model'):m for m in models}
 primary=by_model.get('@cf/zai-org/glm-4.7-flash',{})
 fallback=by_model.get('@cf/meta/llama-3.1-8b-instruct-fast',{})
 primary_quality=primary.get('quality') or []
 fallback_quality=fallback.get('quality') or []
 rows=['# JARVIS main vs fast-fallback style comparison','', '| Prompt | Main (GLM) | Fallback (Llama) | Style check |','|---|---|---|---|']
 for index in range(max(len(primary_quality),len(fallback_quality))):
  a=primary_quality[index] if index<len(primary_quality) else {}
  b=fallback_quality[index] if index<len(fallback_quality) else {}
  kind=str(a.get('kind') or b.get('kind') or f'Prompt {index+1}')
  prompt=str(a.get('prompt') or b.get('prompt') or '').replace('|','\\|').replace('\n',' ')
  answer_a=str(a.get('answer') or a.get('reason') or 'NO RESPONSE').replace('|','\\|').replace('\n',' ')
  answer_b=str(b.get('answer') or b.get('reason') or 'NO RESPONSE').replace('|','\\|').replace('\n',' ')
  status_a=str(a.get('status') or 'missing')
  status_b=str(b.get('status') or 'missing')
  style=f'{kind}: main={status_a}, fallback={status_b}'
  rows.append(f'| {kind}: {prompt} | {answer_a} | {answer_b} | {style} |')
 rows += ['', 'Style check is the Worker heuristic (language/script + expected keyword), not a subjective human-quality score.', '']
 Path('brain-model-style-comparison.md').write_text('\n'.join(rows),encoding='utf-8')
 print(json.dumps(result,ensure_ascii=False,indent=2))
 print('\n'.join(rows))
 if result.get('status')!='ok' or not result.get('models'): sys.exit(1)
except urllib.error.HTTPError as e:
 print('HTTP',e.code,e.read(1000).decode(errors='replace')); sys.exit(1)
except Exception as e:
 print('Benchmark failed:',type(e).__name__,str(e)[:180]); sys.exit(1)
