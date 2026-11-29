#!/usr/bin/env python3
"""Chunked, failure-tolerant public metadata/corpus collector. Never commits raw data."""
import argparse, hashlib, json, os, re, sys, time
from pathlib import Path
from urllib.parse import quote
import requests

ROOT=Path(__file__).resolve().parents[1]
OUT=Path(os.getenv("JARVIS_PIPELINE_OUT",ROOT/"data_pipeline"/"output"))
RAW=Path(os.getenv("JARVIS_RAW_DIR","/content/jarvis-raw"))
SESSION=requests.Session()
SESSION.headers.update({"User-Agent":"JARVIS-Research-Pipeline/1.0 (public dataset metadata; respectful rate limits)"})
COUNTS={"collected":0,"cleaned":0,"deduplicated":0,"quality_passed":0,"rag":0,"sft":0,"eval":0,"failures":[]}
def log(msg): print(msg,flush=True)
def digest(text): return hashlib.sha256(text.encode("utf-8","ignore")).hexdigest()
def clean(text):
    text=re.sub(r"<[^>]+>"," ",str(text or ""))
    text=re.sub(r"https?://\S+"," ",text)
    text=re.sub(r"\s+"," ",text).strip()
    return text
def quality(text):
    if len(text)<120 or len(text)>12000:return False
    if len(set(text.split()))<12:return False
    if text.count("{")>len(text)//3:return False
    return True
def add_doc(source,title,text,url=""):
    text=clean(text);COUNTS["collected"]+=1
    if not text:return
    COUNTS["cleaned"]+=1
    key=digest(text.lower())
    if key in seen:return
    seen.add(key);COUNTS["deduplicated"]+=1
    if not quality(text):return
    COUNTS["quality_passed"]+=1
    rag.append({"id":key,"source":source,"title":clean(title)[:240],"content":text[:8000],"url":url})
def safe_get(url,headers=None,params=None,auth=None):
    for attempt in range(3):
        try:
            r=SESSION.get(url,headers=headers,params=params,auth=auth,timeout=35)
            if r.status_code==429:
                wait=min(30,2**attempt*5);log(f"RATE_LIMIT {url.split('/')[2]} wait={wait}s");time.sleep(wait);continue
            r.raise_for_status();return r
        except Exception as e:
            if attempt==2:COUNTS["failures"].append({"source":url.split('/')[2],"error":str(e)[:240]})
            else:time.sleep(2**attempt)
    return None
def collect_hf():
    try:catalog=json.loads((ROOT/"data_pipeline"/"sources.json").read_text())
    except Exception as e:COUNTS["failures"].append({"source":"sources.json","error":str(e)});return
    try:
        from datasets import load_dataset
    except Exception as e:
        COUNTS["failures"].append({"source":"datasets","error":str(e)});return
    token=os.getenv("HF_TOKEN")
    for item in catalog["huggingface_datasets"]:
        name=item["id"];config=item.get("config")
        try:
            kwargs={"split":"train","streaming":True}
            if config:kwargs["name"]=config
            if token:kwargs["token"]=token
            stream=load_dataset(name,**kwargs)
            count=0
            for row in stream:
                fields=[]
                for k,v in row.items():
                    if isinstance(v,str) and len(v)>40:fields.append(v)
                text="\n".join(fields[:5])
                if text:add_doc(name,name+" · "+item["kind"],text,"https://huggingface.co/datasets/"+name)
                count+=1
                if count>=int(os.getenv("JARVIS_MAX_ROWS_PER_SOURCE","3000")):break
                if count%250==0:log(f"HF_STREAM {name}: {count} rows")
            log(f"HF_DONE {name}: streamed={count}")
        except Exception as e:COUNTS["failures"].append({"source":name,"error":str(e)[:300]});log(f"SKIP {name}: {str(e)[:180]}")
def collect_github():
    token=os.getenv("GITHUB_TOKEN")
    headers={"Accept":"application/vnd.github+json"}
    if token:headers["Authorization"]="Bearer "+token
    catalog=json.loads((ROOT/"data_pipeline"/"sources.json").read_text())
    for q in catalog["github_repository_searches"]:
        r=safe_get("https://api.github.com/search/repositories",headers=headers,params={"q":q+" in:name,description,readme","sort":"stars","order":"desc","per_page":30})
        if not r:continue
        for item in r.json().get("items",[]):
            text=" | ".join([item.get("description") or "",item.get("full_name") or "",item.get("topics") and " ".join(item["topics"]) or ""])
            add_doc("GitHub public repository",item.get("full_name",""),text,item.get("html_url",""))
        time.sleep(2)
def collect_stock():
    catalog=json.loads((ROOT/"data_pipeline"/"sources.json").read_text())
    pexels=os.getenv("PEXELS_API_KEY")
    pixabay=os.getenv("PIXABAY_API_KEY")
    for q in catalog["stock_media_queries"]:
        if pexels:
            r=safe_get("https://api.pexels.com/videos/search",headers={"Authorization":pexels},params={"query":q,"per_page":40})
            if r:
                for v in r.json().get("videos",[]):
                    text=" ".join([q,v.get("url",""),str(v.get("duration",""))," ".join(str(x.get("quality","")) for x in v.get("video_files",[])[:4])])
                    add_doc("Pexels public video metadata",q,text,v.get("url",""))
        if pixabay:
            r=safe_get("https://pixabay.com/api/videos/",params={"key":pixabay,"q":q,"per_page":40})
            if r:
                for v in r.json().get("hits",[]):
                    add_doc("Pixabay public video metadata",q," ".join([q,v.get("tags",""),str(v.get("duration",""))]),v.get("pageURL",""))
def collect_research():
    import xml.etree.ElementTree as ET
    catalog=json.loads((ROOT/"data_pipeline"/"sources.json").read_text())
    ns={"a":"http://www.w3.org/2005/Atom"}
    for q in catalog.get("arxiv_queries",[]):
        r=safe_get("https://export.arxiv.org/api/query",params={"search_query":"all:"+q,"start":0,"max_results":25,"sortBy":"relevance"})
        if r:
            try:
                root=ET.fromstring(r.text)
                for entry in root.findall("a:entry",ns):
                    title=clean(entry.findtext("a:title","",ns));abstract=clean(entry.findtext("a:summary","",ns));url=entry.findtext("a:id","",ns)
                    add_doc("arXiv open abstract",title,abstract,url)
            except Exception as e:COUNTS["failures"].append({"source":"arxiv:"+q,"error":str(e)[:200]})
        time.sleep(3)
    for q in catalog.get("semantic_scholar_queries",[]):
        r=safe_get("https://api.semanticscholar.org/graph/v1/paper/search",params={"query":q,"limit":20,"fields":"title,abstract,url,openAccessPdf"})
        if r:
            for paper in r.json().get("data",[]):
                add_doc("Semantic Scholar open metadata",paper.get("title",""),paper.get("abstract","") or "",paper.get("url",""))
        time.sleep(2)
\ndef collect_kaggle():
    user=os.getenv("KAGGLE_USERNAME");key=os.getenv("KAGGLE_KEY")
    if not(user and key):log("KAGGLE_SKIP missing optional KAGGLE_USERNAME/KAGGLE_KEY");return
    catalog=json.loads((ROOT/"data_pipeline"/"sources.json").read_text())
    for q in catalog["kaggle_queries"]:
        r=safe_get("https://www.kaggle.com/api/v1/datasets/list",params={"search":q,"pageSize":30},auth=(user,key))
        if r:
            for d in r.json():
                add_doc("Kaggle public dataset metadata",d.get("title","")," ".join([d.get("title",""),d.get("subtitle",""),d.get("description","")]),"https://www.kaggle.com/datasets/"+d.get("ref",""))
def save():
    (OUT/"rag").mkdir(parents=True,exist_ok=True);(OUT/"sft").mkdir(parents=True,exist_ok=True);(OUT/"eval").mkdir(parents=True,exist_ok=True)
    with (OUT/"rag"/"documents.jsonl").open("w",encoding="utf-8") as f:
        for x in rag:f.write(json.dumps(x,ensure_ascii=False)+"\n")
    mini=ROOT/"training"/"mini_dataset.jsonl"
    rows=[json.loads(x) for x in mini.read_text(encoding="utf-8").splitlines() if x.strip()]
    train=[x for x in rows if x.get("split")=="train"];ev=[x for x in rows if x.get("split")=="eval"]
    with (OUT/"sft"/"train.jsonl").open("w",encoding="utf-8") as f:
        for x in train:f.write(json.dumps(x,ensure_ascii=False)+"\n")
    with (OUT/"eval"/"heldout.jsonl").open("w",encoding="utf-8") as f:
        for x in ev:f.write(json.dumps(x,ensure_ascii=False)+"\n")
    COUNTS["rag"]=len(rag);COUNTS["sft"]=len(train);COUNTS["eval"]=len(ev)
    (OUT/"counts.json").write_text(json.dumps(COUNTS,ensure_ascii=False,indent=2))
    log("COUNTS "+json.dumps(COUNTS,ensure_ascii=False))
def main():
    global seen,rag
    ap=argparse.ArgumentParser();ap.add_argument("--no-hf",action="store_true");ap.add_argument("--no-github",action="store_true");args=ap.parse_args()
    seen=set();rag=[]
    if not args.no_hf:collect_hf()
    if not args.no_github:collect_github()
    collect_research();collect_stock();collect_kaggle();save()
if __name__=="__main__":main()
