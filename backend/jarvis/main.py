import os,secrets,time
from pathlib import Path
from fastapi import FastAPI,Header,HTTPException,Request
from pydantic import BaseModel,Field,field_validator
from jarvis.core import BrainDB,plan,authorize
from jarvis.orchestrator import BrainOrchestrator
from jarvis.tools.media_toolchain import inspect_media_toolchain,route_media_task
from jarvis.tools.comfyui_adapter import ComfyUIAdapter, ComfyUIError
from jarvis.tools.professional_skill_catalog import get_professional_skill_catalog
from jarvis.tools.media_workflows import build_audio_mix_plan, build_vfx_graph, validate_render_request
ROOT=Path(__file__).resolve().parents[1];db=BrainDB(os.getenv("JARVIS_DB",str(ROOT/"data"/"jarvis.sqlite3")))
initial_invite=os.getenv("JARVIS_INITIAL_INVITE")
if initial_invite:
    try: db.create_invite(initial_invite,role="owner",uses=1,ttl=31536000)
    except Exception: pass
app=FastAPI(title="JARVIS Brain API",version="1.0.0")
brain=BrainOrchestrator(db)
class PlanIn(BaseModel):goal:str=Field(min_length=1,max_length=4000)
class InviteIn(BaseModel):
 role:str="user";uses:int=1
 @field_validator("role")
 @classmethod
 def valid_role(cls,v):
  if v not in ("user","admin"): raise ValueError("Invites may grant only user or admin roles")
  return v
class RegisterIn(BaseModel):email:str;name:str;password:str;invite_code:str
class LoginIn(BaseModel):email:str;password:str
class MemoryIn(BaseModel):kind:str="preference";content:str=Field(min_length=1,max_length=4000)
class MemoryConsentIn(BaseModel):enabled:bool
class MemoryRestoreItem(BaseModel):kind:str=Field(min_length=1,max_length=40);content:str=Field(min_length=1,max_length=4000)
class MemoryRestoreIn(BaseModel):schema_version:int=1;memories:list[MemoryRestoreItem]=Field(default_factory=list,max_length=200)
class KnowledgeStageIn(BaseModel):source:str=Field(min_length=1,max_length=500);title:str=Field(min_length=1,max_length=300);body:str=Field(min_length=1,max_length=12000);license:str=Field(min_length=1,max_length=80)
class SafetyIn(BaseModel):action:str;package_name:str|None=None
class AskIn(BaseModel):prompt:str=Field(min_length=1,max_length=8000)
class ToolExecuteIn(BaseModel):
 payload:dict=Field(default_factory=dict)
class PluginConsentIn(BaseModel):
 scopes:list[str]=Field(min_length=1,max_length=32)
 ttl_seconds:int=Field(default=2592000,ge=60,le=7776000)
class MediaRouteIn(BaseModel):task:str=Field(min_length=1,max_length=160)
class AudioMixIn(BaseModel):
 tracks:list[dict]=Field(min_length=1,max_length=32)
 target_lufs:float=-14.0
 true_peak_db:float=-1.0
class VfxGraphIn(BaseModel):
 nodes:list[dict]=Field(min_length=2,max_length=64)
 source_duration_ms:int=Field(ge=1,le=3600000)
class RenderValidateIn(BaseModel):
 profile:str
 width:int=Field(ge=1,le=7680);height:int=Field(ge=1,le=4320)
 fps:float=Field(gt=0,le=120);bitrate_mbps:float=Field(gt=0,le=200)
 duration_ms:int=Field(ge=1,le=3600000);source_count:int=Field(default=1,ge=1,le=128)
class ComfySubmitIn(BaseModel):workflow:dict=Field(min_length=1);client_id:str|None=Field(default=None,max_length=128)
class MemoryDeleteIn(BaseModel):memory_id:int
class InviteRevokeIn(BaseModel):invite_code:str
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
def register(r:RegisterIn,request:Request):
 client_ip=request.client.host if request.client else "unknown"
 if not db.allow_auth_attempt(client_ip,"register",5,3600):raise HTTPException(429,"Too many registration attempts. Try again later.")
 try:return {"user_id":db.register(r.email,r.name,r.password,r.invite_code)}
 except Exception as e:raise HTTPException(400,str(e))
@app.post("/v1/auth/login")
def login(r:LoginIn,request:Request):
 client_ip=request.client.host if request.client else "unknown"
 rate_key=client_ip+":"+r.email.strip().lower()
 if not db.allow_auth_attempt(rate_key,"login",5,900):raise HTTPException(429,"Too many login attempts. Try again later.")
 x=db.login(r.email,r.password)
 if not x:raise HTTPException(401,"Invalid credentials")
 return x
@app.post("/v1/auth/logout")
def logout(authorization:str|None=Header(default=None)):
 if not authorization or not authorization.lower().startswith("bearer "):return {"revoked":False}
 token=authorization.split(" ",1)[1].strip()
 return {"revoked":db.revoke_token(token)}
@app.get("/v1/memory/consent")
def memory_consent(authorization:str|None=Header(default=None)):
 uid=current_user(authorization)
 return {"enabled":db.memory_consent_enabled(uid),"default":"off"}
@app.post("/v1/memory/consent")
def set_memory_consent(r:MemoryConsentIn,authorization:str|None=Header(default=None)):
 uid=current_user(authorization)
 try:return db.set_memory_consent(uid,r.enabled)
 except ValueError as error:raise HTTPException(400,str(error)) from None
@app.post("/v1/memory")
def remember(r:MemoryIn,authorization:str|None=Header(default=None)):
 uid=current_user(authorization)
 if not db.memory_consent_enabled(uid):raise HTTPException(403,"Enable memory consent before saving personal memory.")
 db.remember(uid,r.kind,r.content);return {"saved":True}
@app.get("/v1/memory")
def recall(authorization:str|None=Header(default=None)):
 uid=current_user(authorization)
 if not db.memory_consent_enabled(uid):return {"items":[],"consent_required":True}
 return {"items":db.recall(uid),"consent_required":False}
@app.put("/v1/memory/{memory_id}")
def update_memory(memory_id:int,r:MemoryIn,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    if not db.memory_consent_enabled(uid):raise HTTPException(403,"Enable memory consent before updating personal memory.")
    try:updated=db.update_memory(uid,memory_id,r.kind,r.content)
    except ValueError as error:raise HTTPException(400,str(error)) from None
    return {"updated":bool(updated)}
@app.get("/v1/knowledge/search")
def knowledge(q:str,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    return {"results":db.search_knowledge(q,uid)}
@app.post("/v1/knowledge/stage")
def stage_knowledge(r:KnowledgeStageIn,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    try:item_id=db.stage_knowledge(uid,r.source,r.title,r.body,r.license)
    except ValueError as error:raise HTTPException(400,str(error)) from None
    return {"staged":True,"id":item_id,"status":"pending_approval"}
@app.get("/v1/knowledge/staged")
def list_staged_knowledge(authorization:str|None=Header(default=None)):
    return {"items":db.list_staged_knowledge(current_user(authorization),include_reviewed=True)}
@app.post("/v1/knowledge/staged/{item_id}/approve")
def approve_staged_knowledge(item_id:int,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    if not db.approve_staged_knowledge(uid,item_id):raise HTTPException(404,"Pending knowledge item not found")
    return {"approved":True,"id":item_id}
@app.post("/v1/knowledge/staged/{item_id}/reject")
def reject_staged_knowledge(item_id:int,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    if not db.reject_staged_knowledge(uid,item_id):raise HTTPException(404,"Pending knowledge item not found")
    return {"rejected":True,"id":item_id}

@app.get("/v1/profile")
def profile(authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    with db.db() as c:
        row=c.execute("SELECT id,email,name,created,role FROM users WHERE id=?",(uid,)).fetchone()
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
        user=c.execute("SELECT id,email,name,created,role FROM users WHERE id=?",(uid,)).fetchone()
    memories=db.recall(uid)
    return {"schema_version":1,"exported_at":int(time.time()),"profile":dict(user) if user else {},
            "memory_consent_enabled":db.memory_consent_enabled(uid),"memories":memories}
@app.post("/v1/data/restore")
def restore_data(r:MemoryRestoreIn,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    if r.schema_version!=1:raise HTTPException(400,"Unsupported restore schema version")
    try:return db.restore_memories(uid,[item.model_dump() for item in r.memories])
    except PermissionError as error:raise HTTPException(403,str(error)) from None
    except ValueError as error:raise HTTPException(400,str(error)) from None

def require_admin(uid):
    with db.db() as c: row=c.execute("SELECT role,email FROM users WHERE id=?",(uid,)).fetchone()
    if not row or row["role"] not in ("owner","admin"): raise HTTPException(403,"Admin authorization required")
    return row
@app.get("/v1/admin/users")
def admin_users(authorization:str|None=Header(default=None)):
    require_admin(current_user(authorization))
    return {"users":db.list_users(),"limit":11}
@app.post("/v1/admin/invites/revoke")
def admin_revoke_invite(r:InviteRevokeIn,authorization:str|None=Header(default=None)):
    require_admin(current_user(authorization))
    return {"revoked":bool(db.revoke_invite(r.invite_code))}
@app.delete("/v1/memory")
def delete_all_memory(authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    return {"deleted_count":db.delete_all_memories(uid)}
@app.delete("/v1/memory/{memory_id}")
def delete_memory(memory_id:int,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    return {"deleted":bool(db.delete_memory(uid,memory_id))}
@app.get("/v1/actions")
def action_history(authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    with db.db() as c: rows=c.execute("SELECT action,outcome,created FROM actions WHERE user_id=? ORDER BY id DESC LIMIT 100",(uid,)).fetchall()
    return {"items":[dict(x) for x in rows]}

@app.post("/v1/brain/ask")
def brain_ask(r:AskIn,authorization:str|None=Header(default=None)):
    return brain.ask(current_user(authorization),r.prompt)
@app.get("/v1/brain/route")
def brain_route(authorization:str|None=Header(default=None)):
    current_user(authorization)
    from jarvis.core.router import ModelRouter
    return brain.router.choose("interactive chat").__dict__

@app.get("/v1/media/toolchain")
def media_toolchain_status(authorization:str|None=Header(default=None)):
    current_user(authorization)
    return inspect_media_toolchain()

@app.post("/v1/media/route")
def media_route(r:MediaRouteIn,authorization:str|None=Header(default=None)):
    current_user(authorization)
    return route_media_task(r.task,inspect_media_toolchain())

@app.post("/v1/media/audio/mix-plan")
def media_audio_mix_plan(r:AudioMixIn,authorization:str|None=Header(default=None)):
    current_user(authorization)
    try: return build_audio_mix_plan(r.tracks,target_lufs=r.target_lufs,true_peak_db=r.true_peak_db)
    except (TypeError,ValueError) as error: raise HTTPException(400,str(error)) from None

@app.post("/v1/media/vfx/graph")
def media_vfx_graph(r:VfxGraphIn,authorization:str|None=Header(default=None)):
    current_user(authorization)
    try: return build_vfx_graph(r.nodes,source_duration_ms=r.source_duration_ms)
    except (TypeError,ValueError) as error: raise HTTPException(400,str(error)) from None

@app.post("/v1/media/render/validate")
def media_render_validate(r:RenderValidateIn,authorization:str|None=Header(default=None)):
    current_user(authorization)
    try: return validate_render_request(r.profile,width=r.width,height=r.height,fps=r.fps,
        bitrate_mbps=r.bitrate_mbps,duration_ms=r.duration_ms,source_count=r.source_count)
    except (TypeError,ValueError) as error: raise HTTPException(400,str(error)) from None

@app.get("/v1/brain/capabilities")
def brain_capabilities(authorization:str|None=Header(default=None)):
    current_user(authorization)
    return brain.capabilities()


@app.get("/v1/brain/tools")
def brain_tools(authorization:str|None=Header(default=None)):
    current_user(authorization)
    return {"status": "ok", "tools": brain.tools.describe()}

@app.get("/v1/plugins/consents")
def list_plugin_consents(authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    return {"items":db.list_plugin_consents(uid),"audit":db.plugin_audit(uid)}

@app.post("/v1/plugins/{plugin_id}/consent")
def grant_plugin_consent(plugin_id:str,r:PluginConsentIn,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    try:return db.grant_plugin_consent(uid,plugin_id,r.scopes,r.ttl_seconds)
    except ValueError as error:raise HTTPException(400,str(error)) from None

@app.delete("/v1/plugins/{plugin_id}/consent")
def revoke_plugin_consent(plugin_id:str,authorization:str|None=Header(default=None)):
    uid=current_user(authorization)
    try:return {"revoked_scopes":db.revoke_plugin_consent(uid,plugin_id)}
    except ValueError as error:raise HTTPException(400,str(error)) from None


@app.post("/v1/brain/tools/{tool_name}")
def execute_brain_tool(tool_name:str, r:ToolExecuteIn, authorization:str|None=Header(default=None)):
    uid = current_user(authorization)
    try:
        return brain.tools.execute(tool_name, uid, r.payload)
    except KeyError:
        raise HTTPException(404, "Unknown JARVIS tool") from None
    except (TypeError, ValueError, KeyError) as error:
        raise HTTPException(400, str(error)) from None


@app.get("/v1/brain/skills")
def brain_skills(authorization:str|None=Header(default=None)):
    """Authenticated, read-only skill catalogue for creator, editing, VFX and AI engineering."""
    current_user(authorization)
    catalog = get_professional_skill_catalog()
    return {
        "status": "ok",
        "source": "versioned_backend_catalog",
        "tracks": catalog,
        "execution_note": "Skills describe planning and quality gates; they do not grant permissions or execute actions.",
    }


@app.post("/v1/creator/comfyui/submit")
def creator_comfyui_submit(r:ComfySubmitIn,authorization:str|None=Header(default=None)):
    current_user(authorization)
    # This endpoint is the explicit user action that authorizes a GPU job.
    try: return ComfyUIAdapter().submit(r.workflow,r.client_id)
    except ComfyUIError as error: raise HTTPException(503,str(error))

@app.get("/v1/creator/comfyui/history/{prompt_id}")
def creator_comfyui_history(prompt_id:str,authorization:str|None=Header(default=None)):
    current_user(authorization)
    try: return ComfyUIAdapter().history(prompt_id)
    except ValueError as error: raise HTTPException(400,str(error))
    except ComfyUIError as error: raise HTTPException(503,str(error))
