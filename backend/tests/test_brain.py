import pytest
from jarvis.core import BrainDB,plan,authorize,blocked_package
def test_plan_splits_steps():assert len(plan("cut intro, add captions, then export")["steps"])==3
def test_plan_rejects_empty():
 with pytest.raises(ValueError):plan(" ")
def test_memory_is_user_scoped(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 with d.db() as c:
  c.execute("INSERT INTO users(email,name,salt,password_hash,created) VALUES('a@x.test','A','00','x',1)")
  c.execute("INSERT INTO users(email,name,salt,password_hash,created) VALUES('b@x.test','B','00','x',1)")
 d.set_memory_consent(1,True);d.set_memory_consent(2,True)
 d.remember(1,"style","cyan");d.remember(2,"style","amber")
 assert [x["content"] for x in d.recall(1)]==["cyan"]
 assert [x["content"] for x in d.recall(2)]==["amber"]
def test_financial_action_block():
 for x in ("UPI payment","transfer money","withdraw money"):assert not authorize(x)[0]
def test_bank_package_block():
 for x in ("com.phonepe","com.google.android.apps.walletnfcrel","com.sbi.SBIFreedom"):assert blocked_package(x)
def test_nonfinancial_edit_allowed():assert authorize("trim video and add captions")[0]
def test_invite_single_use(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"));d.create_invite("abc",uses=1);d.register("one@x.test","One","LongPass!123","abc")
 with pytest.raises(ValueError):d.register("two@x.test","Two","LongPass!123","abc")
def test_login_session(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"));d.create_invite("abc");d.register("one@x.test","One","LongPass!123","abc");x=d.login("one@x.test","LongPass!123")
 assert x and d.user_for_token(x["token"])==1 and d.user_for_token("invalid") is None

def test_account_cap_and_owner_role(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"));d.create_invite("owner",role="owner")
 d.register("owner@x.test","Owner","LongPass!123","owner")
 for i in range(10):
  code=f"invite-{i}";d.create_invite(code)
  d.register(f"user{i}@x.test",f"User {i}","LongPass!123",code)
 with pytest.raises(ValueError,match="limited"):
  d.create_invite("overflow");d.register("overflow@x.test","Overflow","LongPass!123","overflow")
 assert len(d.list_users())==11
 assert d.login("owner@x.test","LongPass!123")["role"]=="owner"
def test_memory_delete_is_user_scoped(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 for email in ("a@x.test","b@x.test"):
  d.create_invite(email);d.register(email,email,"LongPass!123",email)
 d.set_memory_consent(1,True);d.set_memory_consent(2,True)
 d.remember(1,"note","private A");d.remember(2,"note","private B")
 assert d.delete_memory(1,2)==0
 assert d.delete_memory(1,1)==1
 assert d.recall(2)[0]["content"]=="private B"
def test_orchestrator_reports_missing_model_and_runs_selfcheck(tmp_path):
 from jarvis.orchestrator import BrainOrchestrator
 d=BrainDB(str(tmp_path/"db.sqlite"));d.create_invite("abc");d.register("a@x.test","A","LongPass!123","abc")
 result=BrainOrchestrator(d).ask(1,"Help me plan a video edit")
 assert result["status"]=="model_unavailable"
 assert result["self_check"]["success"] and len(result["plan"]["steps"])>=2
 assert result["route"]["provider"]=="none"
def test_orchestrator_blocks_financial_requests(tmp_path):
 from jarvis.orchestrator import BrainOrchestrator
 d=BrainDB(str(tmp_path/"db.sqlite"));d.create_invite("abc");d.register("a@x.test","A","LongPass!123","abc")
 result=BrainOrchestrator(d).ask(1,"Please make a UPI payment")
 assert result["status"]=="blocked"
 assert result["pipeline"]==["intent","plan","policy_blocked"]
 assert result["creator_plan"] is None and result["phone_control_plan"] is None


def test_financial_requests_blocked_in_tanglish_and_tamil():
 for action in ("kaasu anuppu", "panam transfer", "send panam", "பணம் அனுப்பு", "காசு மாற்று"):
  assert not authorize(action)[0]


def test_creator_brain_returns_full_pipeline_without_starting_generation():
 from jarvis.tools.creator_director import build_creator_plan, is_creator_request
 assert is_creator_request("Create an AI film storyboard")
 result=build_creator_plan("Create an AI film with a consistent lead character")
 assert result["status"]=="planned"
 assert result["deliverable"]=="video_project"
 assert len(result["steps"])==7
 assert result["generation_started"] is False
 assert result["steps"][4]["status"]=="blocked_until_requested"
 assert "senior_creator_director" in result["professional_skill_tracks"]


def test_brain_orchestrator_connects_creator_plan(tmp_path):
 from jarvis.orchestrator import BrainOrchestrator
 d=BrainDB(str(tmp_path/"db.sqlite"));d.create_invite("abc");d.register("creator@x.test","Creator","LongPass!123","abc")
 result=BrainOrchestrator(d).ask(1,"Create an AI video storyboard")
 assert result["creator_plan"]["deliverable"]=="video_project"
 assert result["creator_plan"]["generation_started"] is False


def test_phone_control_brain_creates_bounded_verified_action_plan():
 from jarvis.tools.phone_control_director import build_phone_control_plan, is_phone_control_request
 assert is_phone_control_request("Open YouTube and scroll down")
 result=build_phone_control_plan("Open YouTube and scroll down")
 assert result["status"]=="planned"
 assert result["execution_started"] is False
 assert all(step["status"]=="ready_for_device_executor" for step in result["steps"])
 assert result["safety"]["fresh_screen_snapshot_required_for_taps"] is True


def test_phone_control_brain_blocks_banking_and_credentials():
 from jarvis.tools.phone_control_director import build_phone_control_plan
 for prompt in ("Open banking app", "Make UPI payment", "type OTP"):
  result=build_phone_control_plan(prompt)
  assert result["status"]=="blocked"
  assert result["steps"]==[]


def test_phone_control_brain_requires_confirmation_for_external_actions():
 from jarvis.tools.phone_control_director import build_phone_control_plan
 result=build_phone_control_plan("Send this message")
 assert result["steps"][0]["requires_confirmation"] is True
 assert result["steps"][0]["status"]=="awaiting_confirmation"


def test_orchestrator_unifies_creator_editing_and_phone_control_planners(tmp_path):
 from jarvis.orchestrator import BrainOrchestrator
 d=BrainDB(str(tmp_path/"db.sqlite"));d.create_invite("abc");d.register("unified@x.test","Unified","LongPass!123","abc")
 brain=BrainOrchestrator(d)
 result=brain.ask(1,"Create an AI video storyboard and edit a reel, then open YouTube")
 assert result["creator_plan"] is not None
 assert result["editing_plan"] is not None
 assert result["phone_control_plan"] is not None
 assert result["specialist_dispatch"]=={"creator":True,"editing":True,"phone_control":True}
 assert result["pipeline"]==["intent","plan","policy","memory","model_routing","tools"]
 assert brain.capabilities()["orchestrator"]=="unified_specialist_router"


def test_cloudflare_workers_ai_adapter_uses_server_credentials_and_glm_primary():
 import json
 from jarvis.core.cloudflare_inference import CloudflareWorkersAI, DEFAULT_MODEL
 class Response:
  status=200
  def __enter__(self): return self
  def __exit__(self,*args): pass
  def read(self): return json.dumps({"success":True,"result":{"response":"JARVIS ready"}}).encode()
 seen={}
 def opener(request,timeout):
  seen["url"]=request.full_url;seen["auth"]=request.get_header("Authorization");seen["body"]=json.loads(request.data);return Response()
 adapter=CloudflareWorkersAI({"CLOUDFLARE_ACCOUNT_ID":"acct","CLOUDFLARE_API_TOKEN":"secret","JARVIS_CLOUDFLARE_MODEL":DEFAULT_MODEL},opener)
 assert adapter.ask("Hello")=="JARVIS ready"
 assert DEFAULT_MODEL in seen["url"] and seen["auth"]=="Bearer secret"
 assert seen["body"]["messages"][-1]["content"]=="Hello"


def test_cloudflare_workers_ai_adapter_requires_server_credentials():
 from jarvis.core.cloudflare_inference import CloudflareWorkersAI, CloudflareInferenceError
 adapter=CloudflareWorkersAI({},lambda *args,**kwargs:None)
 assert adapter.configured is False
 with pytest.raises(CloudflareInferenceError): adapter.ask("Hello")


def test_comfyui_adapter_submits_only_when_explicitly_called():
 import json
 from jarvis.tools.comfyui_adapter import ComfyUIAdapter
 class Response:
  def __enter__(self): return self
  def __exit__(self,*args): pass
  def read(self): return b'{"prompt_id":"job-123","number":4}'
 seen={}
 def opener(request,timeout): seen["url"]=request.full_url;seen["body"]=json.loads(request.data);return Response()
 adapter=ComfyUIAdapter({"JARVIS_COMFYUI_URL":"http://gpu.example"},opener)
 assert adapter.configured
 assert adapter.submit({"1":{"class_type":"SaveImage"}})["prompt_id"]=="job-123"
 assert seen["url"].endswith("/prompt") and "prompt" in seen["body"]


def test_comfyui_adapter_refuses_unconfigured_or_invalid_workflow():
 from jarvis.tools.comfyui_adapter import ComfyUIAdapter, ComfyUIError
 import pytest
 with pytest.raises(ComfyUIError): ComfyUIAdapter({}).submit({"1":{}})
 with pytest.raises(ValueError): ComfyUIAdapter({"JARVIS_COMFYUI_URL":"http://gpu.example"}).submit({})


def test_capabilities_report_native_editing_and_client_side_phone_execution(tmp_path):
 from jarvis.orchestrator import BrainOrchestrator
 d=BrainDB(str(tmp_path/"db.sqlite"))
 capabilities=BrainOrchestrator(d).capabilities()
 assert capabilities["brains"]["editing"]["rendering"]=="android_media3_in_app"
 assert capabilities["brains"]["editing"]["export_confirmation"]=="required"
 assert capabilities["brains"]["phone_control"]["execution"]=="client_side_android_accessibility_executor"
 assert capabilities["brains"]["phone_control"]["real_device_verification"]=="pending"


def test_knowledge_is_staged_until_user_approval_and_scoped(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 for email in ("a@x.test","b@x.test"):
  d.create_invite(email);d.register(email,email,"LongPass!123",email)
 item=d.stage_knowledge(1,"https://example.test/doc","Safe editing guide","Use non-destructive edits.","CC-BY-4.0")
 assert d.search_knowledge("non-destructive edits",1)==[]
 assert len(d.list_staged_knowledge(1))==1
 assert d.list_staged_knowledge(2)==[]
 assert d.approve_staged_knowledge(2,item) is False
 assert d.approve_staged_knowledge(1,item) is True
 assert d.approve_staged_knowledge(1,item) is False
 assert d.search_knowledge("non-destructive edits",1)[0]["source"]=="https://example.test/doc"
 assert d.search_knowledge("non-destructive edits",1)[0]["license"]=="CC-BY-4.0"
 assert d.search_knowledge("non-destructive edits",2)==[]
 assert d.list_staged_knowledge(1,include_reviewed=True)[0]["status"]=="approved"


def test_knowledge_stage_rejects_empty_or_oversized_fields(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 with pytest.raises(ValueError):d.stage_knowledge(1,"","title","body","CC-BY-4.0")
 with pytest.raises(ValueError):d.stage_knowledge(1,"https://example.test/source","title","x"*12001,"CC-BY-4.0")


def test_knowledge_rejection_never_enters_retrieval(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"));item=d.stage_knowledge(1,"https://example.test/source","private draft","never approved","MIT")
 assert d.reject_staged_knowledge(1,item)
 assert d.search_knowledge("never approved",1)==[]
 assert not d.approve_staged_knowledge(1,item)


def test_primary_model_cannot_be_overridden_by_environment_or_local_model(monkeypatch):
 from jarvis.core.router import ModelRouter, PRIMARY_MODEL
 from jarvis.core.cloudflare_inference import CloudflareWorkersAI, DEFAULT_MODEL
 monkeypatch.setenv("JARVIS_CLOUDFLARE_MODEL", "@cf/other/model")
 monkeypatch.setenv("JARVIS_LOCAL_MODEL", "local/custom-model")
 adapter=CloudflareWorkersAI({"CLOUDFLARE_ACCOUNT_ID":"acct","CLOUDFLARE_API_TOKEN":"token","JARVIS_CLOUDFLARE_MODEL":"@cf/other/model"},lambda *args,**kwargs:None)
 assert adapter.model==DEFAULT_MODEL==PRIMARY_MODEL
 route=ModelRouter(local_model="local/custom-model",cloudflare_model="@cf/other/model").choose("test")
 assert route.provider=="cloudflare_workers_ai" and route.model==PRIMARY_MODEL


def test_memory_retention_is_200_and_update_is_user_scoped(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 for email in ("a@x.test","b@x.test"):
  d.create_invite(email);d.register(email,email,"LongPass!123",email)
 d.set_memory_consent(1,True);d.set_memory_consent(2,True)
 for i in range(205):d.remember(1,"note",f"entry-{i}")
 d.remember(2,"note","private-b")
 rows=d.recall(1)
 assert len(rows)==200 and rows[0]["content"]=="entry-204" and rows[-1]["content"]=="entry-5"
 target=rows[0]["id"]
 assert d.update_memory(2,target,"note","cross-account") == 0
 assert d.update_memory(1,target,"correction","corrected") == 1
 assert d.recall(1)[0]["content"]=="corrected"
 assert d.recall(2)[0]["content"]=="private-b"
 with pytest.raises(ValueError):d.remember(1,"note","x"*4001)


def test_knowledge_requires_https_and_allowlisted_licence_and_records_hash(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 with pytest.raises(ValueError):d.stage_knowledge(1,"http://example.test/doc","Title","Body","MIT")
 with pytest.raises(ValueError):d.stage_knowledge(1,"https://example.test/doc","Title","Body","Unknown")
 item=d.stage_knowledge(1,"https://example.test/doc","Title","Body","MIT")
 assert d.approve_staged_knowledge(1,item)
 with d.db() as c:
  row=c.execute("SELECT license,content_sha256,approved_at FROM knowledge WHERE owner_user_id=1").fetchone()
 assert row["license"]=="MIT" and len(row["content_sha256"])==64 and row["approved_at"]>0


def test_plugin_scopes_are_user_scoped_expiring_revocable_and_audited(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 for email in ("a@x.test","b@x.test"):
  d.create_invite(email);d.register(email,email,"LongPass!123",email)
 grant=d.grant_plugin_consent(1,"calendar",["calendar.read"],ttl_seconds=3600)
 assert grant["scopes"]==["calendar.read"]
 assert d.authorize_plugin(1,"calendar","calendar.read") is True
 assert d.authorize_plugin(1,"calendar","calendar.write") is False
 assert d.authorize_plugin(2,"calendar","calendar.read") is False
 assert d.revoke_plugin_consent(1,"calendar")==1
 assert d.authorize_plugin(1,"calendar","calendar.read") is False
 actions=[row["action"] for row in d.plugin_audit(1)]
 assert "GRANT" in actions and "CALL" in actions and "REVOKE" in actions
 assert d.list_plugin_consents(2)==[]
 with pytest.raises(ValueError):d.grant_plugin_consent(1,"../calendar",["calendar.read"])
 with pytest.raises(ValueError):d.grant_plugin_consent(1,"calendar",["calendar.read"],ttl_seconds=90*24*60*60+1)


def test_tool_registry_fails_closed_without_scoped_plugin_consent():
 from jarvis.tools.registry import ToolRegistry
 calls=[]
 registry=ToolRegistry()
 registry.register("external_calendar",lambda uid,payload:calls.append(uid),"Read calendar",required_scope="calendar.read")
 denied=registry.execute("external_calendar",1,{})
 assert denied["blocked"] is True and calls==[]
 registry=ToolRegistry(consent_checker=lambda uid,name,scope:uid==1 and scope=="calendar.read")
 registry.register("external_calendar",lambda uid,payload:{"user":uid},"Read calendar",required_scope="calendar.read")
 assert registry.execute("external_calendar",1,{})["ok"] is True
 assert registry.execute("external_calendar",2,{})["blocked"] is True
 with pytest.raises(ValueError):registry.execute("external_calendar",1,{"blob":"x"*17000})


def test_auth_attempts_are_rate_limited_without_storing_raw_identifiers(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 for attempt in range(5):assert d.allow_auth_attempt("192.0.2.10:user@example.test","login",5,900)
 assert d.allow_auth_attempt("192.0.2.10:user@example.test","login",5,900) is False
 assert d.allow_auth_attempt("192.0.2.11:user@example.test","login",5,900) is True
 with d.db() as c:
  rows=c.execute("SELECT key_hash FROM auth_rate_limits").fetchall()
 assert rows and all(len(row["key_hash"])==64 for row in rows)


def test_code_workflow_is_plan_only_branch_safe_and_provenance_aware():
 from jarvis.tools.code_workflow import CodeWorkflowPlanner
 plan=CodeWorkflowPlanner.build({"task":"Fix a login bug","repo":"owner/repo","branch":"feature/auth","sources":[{"title":"API docs","url":"https://docs.example.test/auth","license":"MIT"}]})
 assert plan["status"]=="plan_only" and plan["execution_performed"] is False
 assert plan["sources"][0]["reuse_allowed"] is True
 gpl=CodeWorkflowPlanner.build({"task":"Review a library","sources":[{"url":"https://source.example.test","license":"GPL-3.0"}]})
 assert gpl["sources"][0]["reuse_allowed"] is False and gpl["sources"][0]["license_review_required"] is True
 assert plan["steps"][-1]["id"]=="release"
 with pytest.raises(ValueError):CodeWorkflowPlanner.build({"task":"bad","branch":"main"})
 with pytest.raises(ValueError):CodeWorkflowPlanner.build({"task":"bad","sources":[{"url":"http://example.test","license":"MIT"}]})
 with pytest.raises(ValueError):CodeWorkflowPlanner.build({"task":"bad","sources":[{"url":"https://example.test","license":"Unknown"}]})


def test_logout_revokes_only_the_presented_session_token(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 d.create_invite("user@example.test")
 d.register("user@example.test","User","LongPass!123","user@example.test")
 session=d.login("user@example.test","LongPass!123")
 token=session["token"]
 assert session["expires_in"]==2592000 and d.user_for_token(token)==1
 assert d.revoke_token(token) is True
 assert d.user_for_token(token) is None
 assert d.revoke_token(token) is False


def test_planner_bounds_goal_length_and_step_count():
 from jarvis.core import plan
 assert len(plan(";".join([f"step {i}" for i in range(80)]))["steps"])==24
 assert plan(";".join([f"step {i}" for i in range(80)]))["steps"][-1]["description"]=="Verify result"
 with pytest.raises(ValueError):plan("x"*8001)
 with pytest.raises(ValueError):plan(" ; , ")


def test_memory_consent_defaults_off_and_is_user_scoped(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 for email in ("a@x.test","b@x.test"):
  d.create_invite(email);d.register(email,email,"LongPass!123",email)
 assert d.memory_consent_enabled(1) is False
 assert d.memory_consent_enabled(2) is False
 d.set_memory_consent(1,True)
 assert d.memory_consent_enabled(1) is True
 assert d.memory_consent_enabled(2) is False
 d.set_memory_consent(1,False)
 assert d.memory_consent_enabled(1) is False


def test_memory_restore_requires_consent_is_scoped_bounded_and_idempotent(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 for email in ("a@x.test","b@x.test"):
  d.create_invite(email);d.register(email,email,"LongPass!123",email)
 bundle=[{"kind":"preference","content":"Use concise Tanglish"},{"kind":"note","content":"Keep edits non-destructive"}]
 with pytest.raises(PermissionError,match="consent"):
  d.restore_memories(1,bundle)
 d.set_memory_consent(1,True)
 restored=d.restore_memories(1,bundle)
 assert restored=={"restored":True,"duplicate":False,"imported":2}
 assert d.restore_memories(1,bundle)=={"restored":False,"duplicate":True,"imported":0}
 assert len(d.recall(1))==2 and d.recall(2)==[]
 with pytest.raises(ValueError):d.restore_memories(1,[{"kind":"note","content":"x"*4001}])
 with pytest.raises(ValueError):d.restore_memories(1,[{"kind":"note","content":"ok"}]*201)


def test_delete_all_memories_only_deletes_authenticated_users_rows(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"))
 for email in ("a@x.test","b@x.test"):
  d.create_invite(email);d.register(email,email,"LongPass!123",email)
 d.set_memory_consent(1,True);d.set_memory_consent(2,True)
 d.remember(1,"note","A1");d.remember(1,"note","A2");d.remember(2,"note","B1")
 assert d.delete_all_memories(1)==2
 assert d.recall(1)==[]
 assert [item["content"] for item in d.recall(2)]==["B1"]


def test_memory_write_is_rejected_without_explicit_consent(tmp_path):
 d=BrainDB(str(tmp_path/"db.sqlite"));d.create_invite("a");d.register("a@x.test","A","LongPass!123","a")
 with pytest.raises(PermissionError,match="consent"):
  d.remember(1,"note","must not be saved")
