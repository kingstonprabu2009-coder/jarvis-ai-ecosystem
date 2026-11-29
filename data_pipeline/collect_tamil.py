#!/usr/bin/env python3
"""Collect small, public, openly licensed Tamil/Tanglish text slices and ingest RAG docs.
No model generation, no account-gated sources, no raw social handles or obvious PII.
"""
import hashlib, json, os, re, sys, time
from pathlib import Path
import requests

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'data_pipeline'/'output'
EMAIL=re.compile(r'\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b',re.I)
URL=re.compile(r'https?://\S+|www\.\S+',re.I)
HANDLE=re.compile(r'(?<!\w)@[A-Za-z0-9_]{2,}')
PHONE=re.compile(r'(?<!\d)(?:\+?\d[\d .()\-]{8,}\d)(?!\d)')

SOURCES=[
 {'id':'mozhi-ai/tamil-corpus','license':'CC-BY-SA-4.0','kind':'Tamil public corpus','limit':5000},
 {'id':'community-datasets/offenseval_dravidian','config':'tamil','license':'CC-BY-4.0','kind':'Tanglish romanized Tamil-English corpus','limit':12000,'romanized_only':True},
]

def safe_text(row):
    candidates=[]
    for key in ('text','sentence','content','tanglish','sentence_text','utterance'):
        value=row.get(key)
        if isinstance(value,str) and value.strip(): candidates.append(value)
    if not candidates:
        candidates=[v for v in row.values() if isinstance(v,str) and len(v.strip())>15]
    return max(candidates,key=len).strip() if candidates else ''

def clean(value):
    value=re.sub(r'<[^>]+>',' ',value)
    value=URL.sub(' ',value)
    value=re.sub(r'\s+',' ',value).strip()
    return value

def has_pii(value):
    if EMAIL.search(value) or HANDLE.search(value) or PHONE.search(value): return True
    digits=sum(c.isdigit() for c in value)
    return digits>=9

def tamil_ratio(value):
    chars=[c for c in value if not c.isspace()]
    if not chars:return 0.0
    return sum('\u0b80'<=c<='\u0bff' for c in chars)/len(chars)

def pack(rows,source,license_name,kind):
    docs=[];batch=[];size=0
    def flush():
        nonlocal batch,size
        if len(batch)<5:return
        content='\n'.join(batch).strip()
        if len(content)>=120:
            digest=hashlib.sha256(content.encode()).hexdigest()[:16]
            docs.append({'source':f'{source} · {license_name}','title':f'{kind} language corpus chunk {digest}','content':content[:7800]})
        batch=[];size=0
    for raw in rows:
        text=clean(raw)
        if len(text)<18 or len(text)>1200 or has_pii(text):continue
        batch.append(text);size+=len(text)
        if len(batch)>=16 or size>=6500:flush()
    flush()
    return docs

def main():
    try: from datasets import load_dataset
    except Exception as exc: raise SystemExit('Install datasets first: '+str(exc))
    all_docs=[];examples=[];stats=[]
    # Original, parameterized editing templates are indexed alongside language RAG.
    style_path=ROOT/'editing_style_library'/'styles.json'
    style_catalog=json.loads(style_path.read_text(encoding='utf-8'))
    for style in style_catalog.get('styles',[]):
        all_docs.append({'source':'JARVIS original editing template · internal metadata','title':f"Editing style · {style['name']}",'content':json.dumps(style,ensure_ascii=False)})
    for source in SOURCES:
        print('SOURCE_START',source['id'],source['license'],flush=True)
        rows=[];seen=set();scanned=0;rejected=0
        stream=load_dataset(source['id'],source.get('config'),split='train',streaming=True)
        for row in stream:
            scanned+=1
            value=safe_text(row)
            if not value:continue
            value=clean(value)
            if len(value)<18 or has_pii(value):rejected+=1;continue
            if source.get('romanized_only') and tamil_ratio(value)>0.10:rejected+=1;continue
            digest=hashlib.sha256(value.lower().encode()).hexdigest()
            if digest in seen:continue
            seen.add(digest);rows.append(value)
            if len(rows)>=source['limit']:break
        docs=pack(rows,source['id'],source['license'],source['kind'])
        all_docs.extend(docs)
        # A small, separately labelled set of original corpus sentences. These are
        # retrieval/examples only, not generated instruction-answer pairs.
        for i in range(0,min(len(rows),80),8):
            group=rows[i:i+8]
            if group:
                examples.append({'source':f"{source['id']} · {source['license']}",'title':f"{source['kind']} raw examples {i//8+1}",'content':'\n'.join(group)[:7800]})
        stats.append({'source':source['id'],'license':source['license'],'scanned':scanned,'accepted_sentences':len(rows),'pii_or_short_rejected':rejected,'rag_chunks':len(docs)})
        print('SOURCE_DONE',json.dumps(stats[-1]),flush=True)
    OUT.mkdir(parents=True,exist_ok=True)
    (OUT/'rag_documents.jsonl').write_text(''.join(json.dumps(x,ensure_ascii=False)+'\n' for x in all_docs),encoding='utf-8')
    (OUT/'fewshot_examples.jsonl').write_text(''.join(json.dumps(x,ensure_ascii=False)+'\n' for x in examples),encoding='utf-8')
    report={'sources':stats,'rag_documents':len(all_docs),'editing_style_templates':len(style_catalog.get('styles',[])),'example_documents':len(examples),'model_generated_data':0,'obvious_pii_filtered':True}
    (OUT/'counts.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
    print('COLLECTION_TOTAL',json.dumps(report),flush=True)
    base=os.getenv('JARVIS_WORKER_URL','').rstrip('/')
    token=os.getenv('JARVIS_INGEST_TOKEN','')
    if os.getenv('JARVIS_INGEST','false').lower()=='true':
        if not base or not token:raise SystemExit('Ingest requested but worker URL/token is missing')
        session=requests.Session();session.headers.update({'content-type':'application/json','x-jarvis-ingest-token':token})
        combined=all_docs+examples;inserted=0
        for offset in range(0,len(combined),20):
            response=session.post(base+'/v1/ingest/knowledge',json={'documents':combined[offset:offset+20]},timeout=45)
            if response.status_code!=200:raise SystemExit(f'Ingest failed HTTP {response.status_code}: {response.text[:200]}')
            inserted+=int(response.json().get('inserted',0))
            print('INGEST_BATCH',min(offset+20,len(combined)),'/',len(combined),'inserted_total=',inserted,flush=True)
            time.sleep(.15)
        print('INGEST_COMPLETE',inserted,flush=True)

if __name__=='__main__':main()
