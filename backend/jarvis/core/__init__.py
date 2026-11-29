from __future__ import annotations
import hashlib,hmac,re,secrets,sqlite3,time
from pathlib import Path
from dataclasses import dataclass
BLOCKED_PREFIXES=("com.google.android.apps.wallet","com.google.android.apps.walletnfcrel","com.phonepe","com.google.android.apps.nbu.paisa.user","com.paytm","net.one97.paytm","com.paypal.android.p2pmobile","com.sbi","com.icicibank","com.hdfcbank","com.axis.mobile","com.kotak.bank","com.kotak.mobilebanking","com.federalbank.mobile.android","com.canarabank.mobility","com.bankofbaroda.mconnect","com.idbibank")
FINANCIAL=re.compile(r"\b(payment|upi|banking|transfer money|send money|withdraw|deposit money|trade stocks|buy stocks|sell stocks|wire transfer)\b",re.I)
def blocked_package(name:str|None)->bool:
 p=(name or "").strip().lower();return any(p==x or p.startswith(x+".") for x in BLOCKED_PREFIXES)
def authorize(action:str,package_name:str|None=None):
 if blocked_package(package_name):return False,"Banking/payment app control is blocked."
 if FINANCIAL.search(action):return False,"Financial transactions are blocked."
 return True,"Allowed."
@dataclass
class Step:
 id:int;action:str;description:str;status:str="pending"
def plan(goal:str):
 goal=goal.strip()
 if not goal:raise ValueError("goal is required")
 parts=[p.strip(" .") for p in re.split(r"\b(?:then|after that|next)\b|[,;]",goal,flags=re.I) if p.strip(" .,;")]
 if len(parts)==1:parts=[f"Understand: {goal}","Prepare safe execution plan","Verify result"]
 return {"goal":goal,"steps":[Step(i+1,"analyze" if i==0 else "verify" if i==len(parts)-1 else "execute",p).__dict__ for i,p in enumerate(parts)],"requires_model":False}
class BrainDB:
 def __init__(self,path):
  self.path=path;Path(path).parent.mkdir(parents=True,exist_ok=True)
  with self.db() as c:c.executescript("""
  CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY,email TEXT UNIQUE NOT NULL,name TEXT NOT NULL,salt TEXT NOT NULL,password_hash TEXT NOT NULL,created INTEGER NOT NULL,role TEXT NOT NULL DEFAULT 'user');
  CREATE TABLE IF NOT EXISTS invites(code_hash TEXT PRIMARY KEY,role TEXT NOT NULL,uses_left INTEGER NOT NULL,expires INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS sessions(token_hash TEXT PRIMARY KEY,user_id INTEGER NOT NULL,expires INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS memories(id INTEGER PRIMARY KEY,user_id INTEGER NOT NULL,kind TEXT NOT NULL,content TEXT NOT NULL,created INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS knowledge(id INTEGER PRIMARY KEY,source TEXT NOT NULL,title TEXT NOT NULL,body TEXT NOT NULL);
  CREATE TABLE IF NOT EXISTS actions(id INTEGER PRIMARY KEY,user_id INTEGER,action TEXT NOT NULL,outcome TEXT NOT NULL,created INTEGER NOT NULL);""")
  try: c.execute("ALTER TABLE users ADD COLUMN role TEXT NOT NULL DEFAULT 'user'")
  except sqlite3.OperationalError: pass
 def db(self):
  c=sqlite3.connect(self.path);c.row_factory=sqlite3.Row;return c
 @staticmethod
 def digest(password,salt):return hashlib.pbkdf2_hmac("sha256",password.encode(),bytes.fromhex(salt),310000).hex()
 @staticmethod
 def token_hash(token):return hashlib.sha256(token.encode()).hexdigest()
 def create_invite(self,code,role="user",uses=1,ttl=604800):
  with self.db() as c:c.execute("INSERT OR REPLACE INTO invites VALUES(?,?,?,?)",(self.token_hash(code),role,uses,int(time.time())+ttl))
 def register(self,email,name,password,invite):
  if len(password)<10:raise ValueError("Password must be at least 10 characters.")
  salt=secrets.token_hex(16);ph=self.digest(password,salt)
  with self.db() as c:
   inv=c.execute("SELECT * FROM invites WHERE code_hash=?",(self.token_hash(invite),)).fetchone()
   if not inv or inv["uses_left"]<1 or inv["expires"]<time.time():raise ValueError("Invalid or expired invite.")
   count=c.execute("SELECT COUNT(*) FROM users").fetchone()[0]
   if count>=11:raise ValueError("JARVIS is limited to one owner and ten invited users.")
   role=inv["role"] if inv["role"] in ("owner","admin","user") else "user"
   if role=="owner" and count>0:raise ValueError("Owner account already exists.")
   cur=c.execute("INSERT INTO users(email,name,salt,password_hash,created,role) VALUES(?,?,?,?,?,?)",(email.lower(),name,salt,ph,int(time.time()),role))
   c.execute("UPDATE invites SET uses_left=uses_left-1 WHERE code_hash=?",(self.token_hash(invite),));return cur.lastrowid
 def login(self,email,password):
  with self.db() as c:
   u=c.execute("SELECT * FROM users WHERE email=?",(email.lower(),)).fetchone()
   if not u or not hmac.compare_digest(u["password_hash"],self.digest(password,u["salt"])):return None
   token=secrets.token_urlsafe(36);c.execute("INSERT INTO sessions VALUES(?,?,?)",(self.token_hash(token),u["id"],int(time.time())+2592000));return {"token":token,"user_id":u["id"],"name":u["name"],"role":u["role"]}
 def user_for_token(self,token):
  with self.db() as c:
   r=c.execute("SELECT user_id FROM sessions WHERE token_hash=? AND expires>?",(self.token_hash(token),int(time.time()))).fetchone();return int(r["user_id"]) if r else None
 def remember(self,user,kind,content):
  with self.db() as c:c.execute("INSERT INTO memories(user_id,kind,content,created) VALUES(?,?,?,?)",(user,kind,content,int(time.time())))
 def recall(self,user):
  with self.db() as c:return [dict(x) for x in c.execute("SELECT id,kind,content,created FROM memories WHERE user_id=? ORDER BY id DESC LIMIT 100",(user,))]
 def search_knowledge(self,q):
  terms=[x for x in re.findall(r"[\w]+",q.lower()) if len(x)>1][:8]
  if not terms:return []
  where=" OR ".join(["lower(title || ' ' || body) LIKE ?" for _ in terms])
  with self.db() as c:return [dict(x) for x in c.execute(f"SELECT source,title,body FROM knowledge WHERE {where} LIMIT 5",[f"%{x}%" for x in terms])]
 def log_action(self,user,action,outcome):
  with self.db() as c:c.execute("INSERT INTO actions(user_id,action,outcome,created) VALUES(?,?,?,?)",(user,action,outcome,int(time.time())))
 def delete_memory(self,user,memory_id):
  with self.db() as c:return c.execute("DELETE FROM memories WHERE user_id=? AND id=?",(user,memory_id)).rowcount
 def list_users(self):
  with self.db() as c:return [dict(x) for x in c.execute("SELECT id,email,name,role,created FROM users ORDER BY id")]
 def revoke_invite(self,code):
  with self.db() as c:return c.execute("DELETE FROM invites WHERE code_hash=?",(self.token_hash(code),)).rowcount
