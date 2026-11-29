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
