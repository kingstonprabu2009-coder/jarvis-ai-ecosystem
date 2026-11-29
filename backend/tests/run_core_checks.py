import tempfile, os
from jarvis.core.memory import MemoryStore
from jarvis.core.safety import authorize_action,is_blocked_package
from jarvis.core.planner import make_plan
from jarvis.core.router import ModelRouter
from jarvis.core.selfcheck import run_with_self_check

def check(name, fn):
    fn()
    print("PASS:", name)

def memory_isolation():
    with tempfile.TemporaryDirectory() as d:
        m=MemoryStore(os.path.join(d,"db.sqlite"))
        m.remember("alice","blue captions"); m.remember("bob","warm grade")
        assert [x["content"] for x in m.recall("alice")]==["blue captions"]
        assert [x["content"] for x in m.recall("bob")]==["warm grade"]
        assert m.recall("mallory")==[]

def bank_block():
    for p in ("com.phonepe","com.google.android.apps.walletnfcrel","com.sbi.SBIFreedom"):
        assert is_blocked_package(p) and not authorize_action("open app",p)[0]

def finance_block():
    for a in ("make a UPI payment","transfer money to friend","withdraw cash"):
        assert not authorize_action(a)[0]

def planner():
    assert len(make_plan("cut intro, add captions, then export")["steps"])==3

def router():
    assert ModelRouter().choose("Tamil answer").provider=="none"

def selfcheck():
    n={"v":0}
    def op(): n["v"]+=1; return n["v"]
    r=run_with_self_check(op,lambda x:x>=2,retries=2)
    assert r.success and r.attempts==2

for name,fn in [
    ("SQLite user isolation",memory_isolation),
    ("Banking/payment app block",bank_block),
    ("Financial transaction block",finance_block),
    ("Planner decomposition",planner),
    ("No silent model substitution",router),
    ("Self-check retry",selfcheck),
]: check(name,fn)
print("ALL CORE CHECKS PASSED")
