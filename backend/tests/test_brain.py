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
