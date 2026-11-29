import os,secrets
from pathlib import Path
from fastapi import FastAPI,Header,HTTPException
from pydantic import BaseModel,Field
from jarvis.core import BrainDB,plan,authorize
ROOT=Path(__file__).resolve().parents[1];db=BrainDB(os.getenv("JARVIS_DB",str(ROOT/"data"/"jarvis.sqlite3")))
initial_invite=os.getenv("JARVIS_INITIAL_INVITE")
if initial_invite:
    try: db.create_invite(initial_invite,role="owner",uses=1,ttl=31536000)
    except Exception: pass
app=FastAPI(title="JARVIS Brain API",version="1.0.0")
class PlanIn(BaseModel):goal:str=Field(min_length=1,max_length=4000)
class InviteIn(BaseModel):role:str="user";uses:int=1
class RegisterIn(BaseModel):email:str;name:str;password:str;invite_code:str
class LoginIn(BaseModel):email:str;password:str
class MemoryIn(BaseModel):kind:str="preference";content:str=Field(min_length=1,max_length=4000)
class SafetyIn(BaseModel):action:str;package_name:str|None=None
def current_user(authorization):
 if not authorization or not authorization.startswith("Bearer "):raise HTTPException(401,"Login required")
 uid=db.user_for_token(authorization[7:])
 if not uid:raise HTTPException(401,"Session expired")
 return uid
@app.get("/health")
def health():return {"status":"ok","service":"jarvis-brain","model":"none","offline_mode":True}
@app.post("/v1/plan")
def make_plan(r:PlanIn):return plan(r.goal)
@app.post("/v1/safety/check")
def safety(r:SafetyIn):
 ok,reason=authorize(r.action,r.package_name);return {"allowed":ok,"reason":reason}
@app.post("/v1/auth/invite")
def create_invite(r:InviteIn,authorization:str|None=Header(default=None)):
 uid=current_user(authorization)
 with db.db() as c:row=c.execute("SELECT email FROM users WHERE id=?",(uid,)).fetchone()
 expected=os.getenv("JARVIS_OWNER_EMAIL","").lower()
 if not expected or not row or row["email"]!=expected:raise HTTPException(403,"Owner authorization required")
 code=secrets.token_urlsafe(16);db.create_invite(code,r.role,max(1,min(r.uses,10)));return {"invite_code":code,"uses":max(1,min(r.uses,10))}
@app.post("/v1/auth/register")
def register(r:RegisterIn):
 try:return {"user_id":db.register(r.email,r.name,r.password,r.invite_code)}
 except Exception as e:raise HTTPException(400,str(e))
@app.post("/v1/auth/login")
def login(r:LoginIn):
 x=db.login(r.email,r.password)
 if not x:raise HTTPException(401,"Invalid credentials")
 return x
@app.post("/v1/memory")
def remember(r:MemoryIn,authorization:str|None=Header(default=None)):
 db.remember(current_user(authorization),r.kind,r.content);return {"saved":True}
@app.get("/v1/memory")
def recall(authorization:str|None=Header(default=None)):return {"items":db.recall(current_user(authorization))}
@app.get("/v1/knowledge/search")
def knowledge(q:str):return {"results":db.search_knowledge(q)}

@app.get("/v1/profile")
def profile(authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    with db.db() as c:
        row=c.execute("SELECT id,email,name,created FROM users WHERE id=?",(uid,)).fetchone()
    if not row: raise HTTPException(404,"Profile not found")
    return dict(row)
@app.post("/v1/auth/logout")
def logout(authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    with db.db() as c: c.execute("DELETE FROM sessions WHERE token_hash=?",(db.token_hash(authorization[7:]),))
    return {"logged_out":True}
@app.get("/v1/data/export")
def export_data(authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    with db.db() as c:
        user=c.execute("SELECT id,email,name,created FROM users WHERE id=?",(uid,)).fetchone()
    return {"profile":dict(user) if user else {}, "memories":db.recall(uid)}
