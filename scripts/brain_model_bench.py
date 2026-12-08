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
 print(json.dumps(result,ensure_ascii=False,indent=2))
 if result.get('status')!='ok' or not result.get('models'): sys.exit(1)
except urllib.error.HTTPError as e:
 print('HTTP',e.code,e.read(1000).decode(errors='replace')); sys.exit(1)
except Exception as e:
 print('Benchmark failed:',type(e).__name__,str(e)[:180]); sys.exit(1)
