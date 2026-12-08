#!/usr/bin/env python3
"""Authenticated Cloudflare Workers AI quality probes; prints metrics, never stores answers as data."""
import json, os, re, time, math, statistics
from pathlib import Path
import requests

BASE=os.environ['JARVIS_WORKER_URL'].rstrip('/')
TOKEN=os.environ['JARVIS_INGEST_TOKEN']
CASES=[
 {'name':'tamil_script','prompt':'ஜார்விஸ், எனக்கு தமிழ் மொழியில் சுருக்கமாக பதில் சொல்லுங்கள். இன்று ஒரு நல்ல பழக்கத்தை எப்படி தொடங்கலாம்?','model':'@cf/aisingapore/gemma-sea-lion-v4-27b-it','check':'tamil'},
 {'name':'tanglish','prompt':'Jarvis, naan daily konjam coding learn panna start panren. Enakku simple ah oru plan sollu.','model':'@cf/google/gemma-4-26b-a4b-it','check':'latin'},
 {'name':'edit_plan_json','prompt':'Return one valid JSON object only, with no Markdown. Use exactly these keys: version, canvas, clips, captions, audio, effects. Set version to 1; canvas to {width:1080,height:1920,fps:30}; clips to [{start:0,end:10}]; captions to true; audio to []; effects to []. Do not add any other keys.','model':'@cf/google/gemma-4-26b-a4b-it','check':'json'},
]
def post_quality_probe(payload,timeout,retry_empty_model=False):
 response=None
 for attempt in range(3 if retry_empty_model else 1):
  response=requests.post(BASE+'/internal/quality-probe',headers={'content-type':'application/json','x-jarvis-ingest-token':TOKEN},json=payload,timeout=timeout)
  if not retry_empty_model or response.status_code!=503:
   return response
  try:body=response.json()
  except Exception:return response
  if body.get('error_code')!='QUALITY_PROBE_FAILED' or body.get('upstream_error')!='empty_model_response' or attempt>=2:
   return response
  time.sleep(1+attempt)
 return response

results=[]
def has_tamil(value):
 return any('\u0B80' <= ch <= '\u0BFF' for ch in value)
for case in CASES:
 start=time.perf_counter()
 try:
  response=post_quality_probe({'prompt':case['prompt'],'model':case['model']},90,retry_empty_model=True)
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
asr_report_path=next(Path('.').rglob('asr-benchmark.txt'),None)
gemini_report_path=next(Path('.').rglob('gemini-live-bench.json'),None)
if asr_report_path is None or gemini_report_path is None:
 raise SystemExit('Missing emulator ASR or five-run Gemini Live benchmark artifact')

def read_metrics(path):
 values={}
 for line in path.read_text(encoding='utf-8').splitlines():
  if '=' in line:
   key,value=line.split('=',1)
   try:values[key]=float(value) if '.' in value else int(value)
   except ValueError:values[key]=value
 return values
asr_metrics=read_metrics(asr_report_path);gemini_metrics=json.loads(gemini_report_path.read_text(encoding='utf-8'))
for required in ('runs','first_partial_p95_ms','finalization_p95_ms','sample_audio_seconds','endpoint_silence_ms'):
 if required not in asr_metrics:raise SystemExit(f'ASR benchmark missing {required}')
gemini_audio_worst=int(gemini_metrics.get('worst_ms',{}).get('gemini_first_audio',0))
if gemini_metrics.get('status')!='ok' or gemini_audio_worst<=0:raise SystemExit('Gemini Live first-audio measurement missing')
voice_prompts=[('tamil','வணக்கம். நான் ஜார்விஸ். இது தமிழ் குரல் சோதனை. இதற்கு ஒரு சுருக்கமான தமிழ்ப் பதில் சொல்லுங்கள்.'),('tanglish',"Jarvis, start your answer with 'Naan'. Naan coding learn panna start panren. Enakku oru simple plan sollu. Rendu short sentence-la natural Tanglish-la mattum reply pannu; Tamil script or English-only reply use panna koodathu.")]
voice_results=[]
for index in range(20):
 language,prompt=voice_prompts[index%len(voice_prompts)]
 start=time.perf_counter()
 try:
  response=requests.post(BASE+'/internal/quality-probe',headers={'content-type':'application/json','x-jarvis-ingest-token':TOKEN},json={'prompt':prompt,'voice_mode':True},timeout=45)
  elapsed=round((time.perf_counter()-start)*1000)
  body=response.json() if response.headers.get('content-type','').startswith('application/json') else {}
  answer=str(body.get('answer',''))
  format_check=has_tamil(answer) if language=='tamil' else bool(answer) and not has_tamil(answer) and len(re.findall(r'\b(naan|neenga|enna|panna|mudiyum|sollu|irukku|romba|konjam|venum)\b',answer,re.I))>=2
  metrics=body.get('stream_metrics') or {}
  item={'run':index+1,'language':language,'ok':response.status_code==200 and format_check and metrics.get('transport')=='workers_ai_sse' and all(isinstance(metrics.get(key),(int,float)) and metrics[key]>0 for key in ('first_token_ms','first_sentence_ms','stream_total_ms')),'http_status':response.status_code,'http_latency_ms':elapsed,'worker_model_time_ms':body.get('worker_model_time_ms'),'first_token_ms':metrics.get('first_token_ms'),'first_sentence_ms':metrics.get('first_sentence_ms'),'first_sentence_boundary':metrics.get('first_sentence_boundary'),'stream_total_ms':metrics.get('stream_total_ms'),'transport':metrics.get('transport'),'model':body.get('route',{}).get('model'),'answer_chars':len(answer),'format_check':format_check,'error':body.get('message') or body.get('upstream_error')}
 except Exception as exc:
  item={'run':index+1,'language':language if 'language' in locals() else 'unknown','ok':False,'error':str(exc)[:180]}
 voice_results.append(item);print('VOICE_LATENCY_TEST',json.dumps(item),flush=True)

def stats(items,key):
 values=sorted(int(x[key]) for x in items if x.get('ok') and isinstance(x.get(key),(int,float)))
 if not values:return {'samples':0,'median_ms':None,'p95_ms':None}
 p95=values[max(0,min(len(values)-1,math.ceil(len(values)*0.95)-1))]
 return {'samples':len(values),'median_ms':round(statistics.median(values)),'p95_ms':p95}
voice_passed=sum(1 for x in voice_results if x.get('ok'))
llm_http=stats(voice_results,'http_latency_ms')
llm_worker=stats(voice_results,'worker_model_time_ms')
stream_first_token=stats(voice_results,'first_token_ms')
stream_first_sentence=stats(voice_results,'first_sentence_ms')
stream_total=stats(voice_results,'stream_total_ms')
voice_gate_source=Path('app/src/main/java/com/kingston/jarvis/voice/VoiceSessionGate.kt').read_text(encoding='utf-8')
endpoint_match=re.search(r'END_OF_SPEECH_SILENCE_MS\s*=\s*(\d+)L',voice_gate_source)
if not endpoint_match:raise SystemExit('Live VoiceActivityGate endpoint silence constant missing')
endpoint_ms=int(endpoint_match.group(1))
synthetic_pause_ms=int(asr_metrics.get('pause_silence_ms',0))
asr_finalize_p95=int(asr_metrics['finalization_p95_ms'])
gemini_first_audio_worst_ms=gemini_audio_worst
approx_first_audio_p95=endpoint_ms+asr_finalize_p95+(stream_first_sentence['p95_ms'] or 0)+gemini_first_audio_worst_ms
voice_latency={'runs':len(voice_results),'passed':voice_passed,'target_ms':2000,'asr_model':asr_metrics.get('model'),'asr_first_partial_p95_ms':asr_metrics['first_partial_p95_ms'],'asr_finalization_p95_ms':asr_finalize_p95,'endpoint_silence_ms':endpoint_ms,'synthetic_asr_pause_silence_ms':synthetic_pause_ms,'llm_http_total':llm_http,'llm_worker_stream_total':llm_worker,'stream_first_token':stream_first_token,'stream_first_sentence':stream_first_sentence,'stream_total':stream_total,'by_language':{language:{'http_total':stats([x for x in voice_results if x.get('language')==language],'http_latency_ms'),'first_token':stats([x for x in voice_results if x.get('language')==language],'first_token_ms'),'first_sentence':stats([x for x in voice_results if x.get('language')==language],'first_sentence_ms')} for language in ('tamil','tanglish')},'gemini_live_first_audio_worst_ms':gemini_first_audio_worst_ms,'approx_first_audio_p95_ms':approx_first_audio_p95,'target_met':approx_first_audio_p95<2000,'sample_audio_seconds':asr_metrics['sample_audio_seconds'],'estimate_note':'Conservative component sum from end-of-speech: actual app endpoint silence + ASR finalization + actual Workers AI SSE first-sentence p95 + measured Gemini Live first-audio worst; not a physical-device end-to-end measurement.'}
report={'tests':results,'voice_latency':voice_latency,'passed':sum(1 for x in results if x.get('ok') and x.get('format_check'))+voice_passed,'total':len(results)+len(voice_results)}
out=Path('data_pipeline/output');out.mkdir(parents=True,exist_ok=True)
(out/'cloud_eval.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print('VOICE_LATENCY_TOTAL',json.dumps(voice_latency),flush=True)
print('QUALITY_TOTAL',json.dumps(report),flush=True)
if report['passed']!=report['total']:raise SystemExit(1)
