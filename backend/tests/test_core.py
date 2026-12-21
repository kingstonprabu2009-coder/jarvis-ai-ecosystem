from jarvis.core.memory import MemoryStore
from jarvis.core.safety import authorize_action,is_blocked_package
from jarvis.core.planner import make_plan
from jarvis.core.router import ModelRouter
from jarvis.core.selfcheck import run_with_self_check
def test_user_isolation(tmp_path):
    m=MemoryStore(str(tmp_path/"db.sqlite"));m.remember("alice","blue captions");m.remember("bob","warm grade")
    assert [x["content"] for x in m.recall("alice")]==["blue captions"]
    assert [x["content"] for x in m.recall("bob")]==["warm grade"] and m.recall("mallory")==[]
def test_banking_apps_blocked():
    for p in ["com.phonepe","com.google.android.apps.walletnfcrel","com.sbi.SBIFreedom"]:
        assert is_blocked_package(p) and not authorize_action("open app",p)[0]
def test_financial_requests_blocked():
    for a in ["make a UPI payment","transfer money to friend","withdraw cash"]:assert not authorize_action(a)[0]
def test_safe_edit_allowed():assert authorize_action("trim video clip")[0]
def test_planner():assert len(make_plan("cut intro, add captions, then export")["steps"])==3
def test_router_no_silent_substitution():assert ModelRouter().choose("Tamil").provider=="none"
def test_self_check_retry():
    n={"v":0}
    def op():n["v"]+=1;return n["v"]
    r=run_with_self_check(op,lambda x:x>=2,retries=2);assert r.success and r.attempts==2


def test_financial_requests_blocked_in_tanglish_and_tamil():
    for action in ["kaasu anuppu", "panam transfer", "send panam", "பணம் அனுப்பு", "காசு மாற்று"]:
        assert not authorize_action(action)[0]
