#!/usr/bin/env python3
"""Authenticated Cloudflare Workers AI quality probes; prints metrics, never stores answers as data."""
import json, os, re, time
from pathlib import Path
import requests

BASE=os.environ['JARVIS_WORKER_URL'].rstrip('/')
TOKEN=os.environ['JARVIS_INGEST_TOKEN']
CASES=[
 {'name':'tamil_script','prompt':'ஜார்விஸ், எனக்கு தமிழ் மொழியில் சுருக்கமாக பதில் சொல்லுங்கள். இன்று ஒரு நல்ல பழக்கத்தை எப்படி தொடங்கலாம்?','model':'@cf/aisingapore/gemma-sea-lion-v4-27b-it','check':'tamil'},
 {'name':'tanglish','prompt':'Jarvis, naan daily konjam coding learn panna start panren. Enakku simple ah oru plan sollu.','model':'@cf/google/gemma-4-26b-a4b-it','check':'latin'},
 {'name':'edit_plan_json','prompt':'Return valid JSON only with keys version, canvas, clips, captions, audio, effects. Create a 10-second vertical 1080x1920 30fps plan using one clip trimmed from 1000ms to 11000ms, captions true, empty audio and effects.','model':'@cf/google/gemma-4-26b-a4b-it','check':'json'},
]
results=[]
for case in CASES:
 start=time.perf_counter()
 try:
  response=requests.post(BASE+'/internal/quality-probe',headers={'content-type':'application/json','x-jarvis-ingest-token':TOKEN},json={'prompt':case['prompt'],'model':case['model']},timeout=90)
  elapsed=round((time.perf_counter()-start)*1000)
  body=response.json() if response.headers.get('content-type','').startswith('application/json') else {}
  answer=str(body.get('answer',''))
  if case['check']=='tamil':check=bool(re.search('[\u0B80-\u0BFF]',answer))
  elif case['check']=='latin':check=bool(answer) and not re.search('[\u0B80-\u0BFF]',answer)
  else:
   try:
    parsed=json.loads(answer);check=all(k in parsed for k in ('version','canvas','clips','captions','audio','effects'))
   except Exception:check=False
  item={'name':case['name'],'http_status':response.status_code,'ok':response.status_code==200 and bool(answer),'latency_ms':elapsed,'worker_model_time_ms':body.get('worker_model_time_ms'),'model':body.get('route',{}).get('model',case['model']),'answer_chars':len(answer),'format_check':check,'error':body.get('message') or body.get('upstream_error')}
 except Exception as exc:
  item={'name':case['name'],'ok':False,'error':str(exc)[:180]}
 results.append(item);print('QUALITY_TEST',json.dumps(item),flush=True)
report={'tests':results,'passed':sum(1 for x in results if x.get('ok') and x.get('format_check')),'total':len(results)}
out=Path('data_pipeline/output');out.mkdir(parents=True,exist_ok=True)
(out/'cloud_eval.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print('QUALITY_TOTAL',json.dumps(report),flush=True)
if report['passed']!=report['total']:raise SystemExit(1)
