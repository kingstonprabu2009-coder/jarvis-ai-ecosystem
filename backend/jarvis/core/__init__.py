from __future__ import annotations
import hashlib,hmac,json,re,secrets,sqlite3,time
from pathlib import Path
from dataclasses import dataclass
SAFE_KNOWLEDGE_LICENSES={"CC-BY-4.0","CC-BY-SA-4.0","MIT","Apache-2.0","BSD-3-Clause","GPL-3.0","LGPL-3.0","reference-only"}
BLOCKED_PREFIXES=("com.google.android.apps.wallet","com.google.android.apps.walletnfcrel","com.phonepe","com.google.android.apps.nbu.paisa.user","com.paytm","net.one97.paytm","com.paypal.android.p2pmobile","com.sbi","com.icicibank","com.hdfcbank","com.axis.mobile","com.kotak.bank","com.kotak.mobilebanking","com.federalbank.mobile.android","com.canarabank.mobility","com.bankofbaroda.mconnect","com.idbibank")
FINANCIAL=re.compile(r"(?:\b(payment|transfer money|banking|upi|send money|withdraw|deposit money|trade stocks|buy stocks|sell stocks|wire transfer|money transfer|cash transfer)\b|\b(kaasu|kasu|panam)\s+(anuppu|anupu|transfer|send)\b|\b(anuppu|anupu)\s+(kaasu|kasu|panam)\b|\b(send|transfer)\s+(kaasu|kasu|panam)\b|பணம்\s*(அனுப்பு|மாற்று|செலுத்து)|காசு\s*(அனுப்பு|மாற்று|செலுத்து))",re.I)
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
 if not isinstance(goal,str):raise ValueError("goal must be text")
 goal=goal.strip()
 if not goal:raise ValueError("goal is required")
 if len(goal)>8000:raise ValueError("goal exceeds the 8000 character planning limit")
 parts=[p.strip(" .") for p in re.split(r"\b(?:then|after that|next)\b|[,;]",goal,flags=re.I) if p.strip(" .,;")]
 if not parts:raise ValueError("goal does not contain a usable planning step")
 if len(parts)==1:parts=[f"Understand: {goal}","Prepare safe execution plan","Verify result"]
 elif len(parts)>24:parts=parts[:23]+["Verify result"]
 return {"goal":goal,"steps":[Step(i+1,"analyze" if i==0 else "verify" if i==len(parts)-1 else "execute",p).__dict__ for i,p in enumerate(parts)],"requires_model":False}
class BrainDB:
 def __init__(self,path):
  self.path=path;Path(path).parent.mkdir(parents=True,exist_ok=True)
  with self.db() as c:c.executescript("""
  CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY,email TEXT UNIQUE NOT NULL,name TEXT NOT NULL,salt TEXT NOT NULL,password_hash TEXT NOT NULL,created INTEGER NOT NULL,role TEXT NOT NULL DEFAULT 'user');
  CREATE TABLE IF NOT EXISTS invites(code_hash TEXT PRIMARY KEY,role TEXT NOT NULL,uses_left INTEGER NOT NULL,expires INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS sessions(token_hash TEXT PRIMARY KEY,user_id INTEGER NOT NULL,expires INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS auth_rate_limits(key_hash TEXT NOT NULL,action TEXT NOT NULL,window_started INTEGER NOT NULL,attempts INTEGER NOT NULL,PRIMARY KEY(key_hash,action));
  CREATE TABLE IF NOT EXISTS memories(id INTEGER PRIMARY KEY,user_id INTEGER NOT NULL,kind TEXT NOT NULL,content TEXT NOT NULL,created INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS memory_consents(user_id INTEGER PRIMARY KEY,enabled INTEGER NOT NULL CHECK(enabled IN (0,1)),updated INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS memory_restore_receipts(user_id INTEGER NOT NULL,bundle_sha256 TEXT NOT NULL,imported INTEGER NOT NULL,created INTEGER NOT NULL,PRIMARY KEY(user_id,bundle_sha256));
  CREATE TABLE IF NOT EXISTS knowledge(id INTEGER PRIMARY KEY,source TEXT NOT NULL,title TEXT NOT NULL,body TEXT NOT NULL,owner_user_id INTEGER,license TEXT NOT NULL DEFAULT '',content_sha256 TEXT NOT NULL DEFAULT '',approved_at INTEGER);
  CREATE TABLE IF NOT EXISTS staged_knowledge(id INTEGER PRIMARY KEY,user_id INTEGER NOT NULL,source TEXT NOT NULL,title TEXT NOT NULL,body TEXT NOT NULL,license TEXT NOT NULL DEFAULT '',content_sha256 TEXT NOT NULL DEFAULT '',status TEXT NOT NULL DEFAULT 'pending',created INTEGER NOT NULL,reviewed INTEGER);
  CREATE INDEX IF NOT EXISTS idx_staged_knowledge_user_status ON staged_knowledge(user_id,status,id);
  CREATE TABLE IF NOT EXISTS actions(id INTEGER PRIMARY KEY,user_id INTEGER,action TEXT NOT NULL,outcome TEXT NOT NULL,created INTEGER NOT NULL);
  CREATE TABLE IF NOT EXISTS plugin_consents(user_id INTEGER NOT NULL,plugin_id TEXT NOT NULL,scope TEXT NOT NULL,granted_at INTEGER NOT NULL,expires_at INTEGER NOT NULL,revoked_at INTEGER,PRIMARY KEY(user_id,plugin_id,scope));
  CREATE TABLE IF NOT EXISTS plugin_audit(id INTEGER PRIMARY KEY,user_id INTEGER NOT NULL,plugin_id TEXT NOT NULL,action TEXT NOT NULL,scope TEXT NOT NULL,allowed INTEGER NOT NULL,created INTEGER NOT NULL);
  CREATE INDEX IF NOT EXISTS idx_plugin_audit_user_created ON plugin_audit(user_id,created);
  """)
  try: c.execute("ALTER TABLE users ADD COLUMN role TEXT NOT NULL DEFAULT 'user'")
  except sqlite3.OperationalError: pass
  try: c.execute("ALTER TABLE knowledge ADD COLUMN owner_user_id INTEGER")
  except sqlite3.OperationalError: pass
  for table,column,definition in (
   ("knowledge","license","TEXT NOT NULL DEFAULT ''"),
   ("knowledge","content_sha256","TEXT NOT NULL DEFAULT ''"),
   ("knowledge","approved_at","INTEGER"),
   ("staged_knowledge","license","TEXT NOT NULL DEFAULT ''"),
   ("staged_knowledge","content_sha256","TEXT NOT NULL DEFAULT ''"),
  ):
   try:c.execute(f"ALTER TABLE {table} ADD COLUMN {column} {definition}")
   except sqlite3.OperationalError:pass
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
   token=secrets.token_urlsafe(36);expires=int(time.time())+2592000;c.execute("DELETE FROM sessions WHERE expires<=?",(int(time.time()),));c.execute("INSERT INTO sessions VALUES(?,?,?)",(self.token_hash(token),u["id"],expires));return {"token":token,"user_id":u["id"],"name":u["name"],"role":u["role"],"expires_in":2592000}
 def allow_auth_attempt(self,key,action,limit=5,window_seconds=900):
  key=str(key).strip().lower();action=str(action).strip().lower()
  if not key or not action or not isinstance(limit,int) or limit<1 or not isinstance(window_seconds,int) or window_seconds<1:return False
  key_hash=hashlib.sha256((action+":"+key).encode("utf-8")).hexdigest();now=int(time.time())
  with self.db() as c:
   row=c.execute("SELECT window_started,attempts FROM auth_rate_limits WHERE key_hash=? AND action=?",(key_hash,action)).fetchone()
   if row and now-row["window_started"]<window_seconds:
    if row["attempts"]>=limit:return False
    c.execute("UPDATE auth_rate_limits SET attempts=attempts+1 WHERE key_hash=? AND action=?",(key_hash,action))
   else:c.execute("INSERT INTO auth_rate_limits(key_hash,action,window_started,attempts) VALUES(?,?,?,1) ON CONFLICT(key_hash,action) DO UPDATE SET window_started=excluded.window_started,attempts=1",(key_hash,action,now))
   c.execute("DELETE FROM auth_rate_limits WHERE window_started<?",(now-86400,))
   return True
 def user_for_token(self,token):
  with self.db() as c:
   r=c.execute("SELECT user_id FROM sessions WHERE token_hash=? AND expires>?",(self.token_hash(token),int(time.time()))).fetchone();return int(r["user_id"]) if r else None
 def revoke_token(self,token):
  if not isinstance(token,str) or not token.strip():return False
  with self.db() as c:return c.execute("DELETE FROM sessions WHERE token_hash=?",(self.token_hash(token),)).rowcount==1
 def set_memory_consent(self,user,enabled):
  if not isinstance(user,int) or user<1 or type(enabled) is not bool:raise ValueError("memory consent request is invalid")
  now=int(time.time())
  with self.db() as c:
   if not c.execute("SELECT 1 FROM users WHERE id=?",(user,)).fetchone():raise ValueError("account not found")
   c.execute("INSERT INTO memory_consents(user_id,enabled,updated) VALUES(?,?,?) ON CONFLICT(user_id) DO UPDATE SET enabled=excluded.enabled,updated=excluded.updated",(user,1 if enabled else 0,now))
  return {"enabled":enabled,"updated":now}
 def memory_consent_enabled(self,user):
  if not isinstance(user,int) or user<1:return False
  with self.db() as c:
   row=c.execute("SELECT enabled FROM memory_consents WHERE user_id=?",(user,)).fetchone()
   return bool(row and row["enabled"]==1)
 def restore_memories(self,user,entries):
  if not isinstance(user,int) or user<1 or not isinstance(entries,list) or len(entries)>200:raise ValueError("memory restore payload is invalid")
  normalized=[]
  for entry in entries:
   if not isinstance(entry,dict):raise ValueError("memory restore entry must be an object")
   kind=str(entry.get("kind", "")).strip()[:40]
   content=str(entry.get("content", "")).strip()
   if not kind or not content or len(content)>4000:raise ValueError("memory restore entry is invalid or too long")
   normalized.append({"kind":kind,"content":content})
  canonical=json.dumps(normalized,ensure_ascii=False,sort_keys=True,separators=(",",":"))
  digest=hashlib.sha256(canonical.encode("utf-8")).hexdigest()
  now=int(time.time())
  with self.db() as c:
   if not c.execute("SELECT 1 FROM users WHERE id=?",(user,)).fetchone():raise ValueError("account not found")
   consent=c.execute("SELECT enabled FROM memory_consents WHERE user_id=?",(user,)).fetchone()
   if not consent or consent["enabled"]!=1:raise PermissionError("explicit memory consent is required before restore")
   if c.execute("SELECT 1 FROM memory_restore_receipts WHERE user_id=? AND bundle_sha256=?",(user,digest)).fetchone():
    return {"restored":False,"duplicate":True,"imported":0}
   for entry in normalized:
    c.execute("INSERT INTO memories(user_id,kind,content,created) VALUES(?,?,?,?)",(user,entry["kind"],entry["content"],now))
   c.execute("DELETE FROM memories WHERE user_id=? AND id NOT IN (SELECT id FROM memories WHERE user_id=? ORDER BY id DESC LIMIT 200)",(user,user))
   c.execute("INSERT INTO memory_restore_receipts(user_id,bundle_sha256,imported,created) VALUES(?,?,?,?)",(user,digest,len(normalized),now))
  return {"restored":True,"duplicate":False,"imported":len(normalized)}
 def remember(self,user,kind,content):
  kind=str(kind).strip()[:40];content=str(content).strip()
  if not isinstance(user,int) or user<1 or not kind or not content or len(content)>4000:raise ValueError("memory entry is invalid or too long")
  with self.db() as c:
   consent=c.execute("SELECT enabled FROM memory_consents WHERE user_id=?",(user,)).fetchone()
   if not consent or consent["enabled"]!=1:raise PermissionError("explicit memory consent is required")
   c.execute("INSERT INTO memories(user_id,kind,content,created) VALUES(?,?,?,?)",(user,kind,content,int(time.time())))
   c.execute("DELETE FROM memories WHERE user_id=? AND id NOT IN (SELECT id FROM memories WHERE user_id=? ORDER BY id DESC LIMIT 200)",(user,user))
 def recall(self,user):
  with self.db() as c:return [dict(x) for x in c.execute("SELECT id,kind,content,created FROM memories WHERE user_id=? ORDER BY id DESC LIMIT 200",(user,))]
 def update_memory(self,user,memory_id,kind,content):
  kind=str(kind).strip()[:40];content=str(content).strip()
  if not isinstance(user,int) or user<1 or not isinstance(memory_id,int) or memory_id<1 or not kind or not content or len(content)>4000:raise ValueError("memory entry is invalid or too long")
  with self.db() as c:return c.execute("UPDATE memories SET kind=?,content=?,created=? WHERE user_id=? AND id=?",(kind,content,int(time.time()),user,memory_id)).rowcount
 def search_knowledge(self,q,user=None):
  terms=[x for x in re.findall(r"[\w]+",q.lower()) if len(x)>1][:8]
  if not terms:return []
  where=" OR ".join(["lower(title || ' ' || body) LIKE ?" for _ in terms])
  if user is None:
   sql=f"SELECT source,title,body,license,content_sha256,approved_at FROM knowledge WHERE approved_at IS NOT NULL AND owner_user_id IS NULL AND ({where}) LIMIT 5";args=[f"%{x}%" for x in terms]
  else:
   sql=f"SELECT source,title,body,license,content_sha256,approved_at FROM knowledge WHERE approved_at IS NOT NULL AND (owner_user_id IS NULL OR owner_user_id=?) AND ({where}) LIMIT 5";args=[user,*[f"%{x}%" for x in terms]]
  with self.db() as c:return [dict(x) for x in c.execute(sql,args)]
 def log_action(self,user,action,outcome):
  with self.db() as c:c.execute("INSERT INTO actions(user_id,action,outcome,created) VALUES(?,?,?,?)",(user,action,outcome,int(time.time())))
 def delete_memory(self,user,memory_id):
  with self.db() as c:return c.execute("DELETE FROM memories WHERE user_id=? AND id=?",(user,memory_id)).rowcount
 def delete_all_memories(self,user):
  if not isinstance(user,int) or user<1:raise ValueError("user id is invalid")
  with self.db() as c:return c.execute("DELETE FROM memories WHERE user_id=?",(user,)).rowcount
 def list_users(self):
  with self.db() as c:return [dict(x) for x in c.execute("SELECT id,email,name,role,created FROM users ORDER BY id")]
 def revoke_invite(self,code):
  with self.db() as c:return c.execute("DELETE FROM invites WHERE code_hash=?",(self.token_hash(code),)).rowcount
 def grant_plugin_consent(self,user,plugin_id,scopes,ttl_seconds=2592000):
  plugin_id=str(plugin_id).strip();scopes=sorted({str(scope).strip() for scope in scopes if str(scope).strip()})
  if not isinstance(user,int) or user<1 or not re.fullmatch(r"[A-Za-z0-9._-]{1,80}",plugin_id):raise ValueError("plugin identity is invalid")
  if not scopes or len(scopes)>32 or any(not re.fullmatch(r"[A-Za-z0-9._:-]{1,80}",scope) for scope in scopes):raise ValueError("plugin scopes are invalid")
  if not isinstance(ttl_seconds,int) or not 60<=ttl_seconds<=90*24*60*60:raise ValueError("plugin consent lifetime must be 60 seconds to 90 days")
  now=int(time.time());expires=now+ttl_seconds
  with self.db() as c:
   if not c.execute("SELECT 1 FROM users WHERE id=?",(user,)).fetchone():raise ValueError("account not found")
   for scope in scopes:
    c.execute("INSERT INTO plugin_consents(user_id,plugin_id,scope,granted_at,expires_at,revoked_at) VALUES(?,?,?,?,?,NULL) ON CONFLICT(user_id,plugin_id,scope) DO UPDATE SET granted_at=excluded.granted_at,expires_at=excluded.expires_at,revoked_at=NULL",(user,plugin_id,scope,now,expires))
    c.execute("INSERT INTO plugin_audit(user_id,plugin_id,action,scope,allowed,created) VALUES(?,?,?,?,1,?)",(user,plugin_id,"GRANT",scope,now))
   c.execute("DELETE FROM plugin_audit WHERE user_id=? AND id NOT IN (SELECT id FROM plugin_audit WHERE user_id=? ORDER BY id DESC LIMIT 500)",(user,user))
  return {"plugin_id":plugin_id,"scopes":scopes,"expires_at":expires}
 def revoke_plugin_consent(self,user,plugin_id):
  plugin_id=str(plugin_id).strip();now=int(time.time())
  if not isinstance(user,int) or user<1 or not re.fullmatch(r"[A-Za-z0-9._-]{1,80}",plugin_id):raise ValueError("plugin identity is invalid")
  with self.db() as c:
   rows=c.execute("SELECT scope FROM plugin_consents WHERE user_id=? AND plugin_id=? AND revoked_at IS NULL",(user,plugin_id)).fetchall()
   c.execute("UPDATE plugin_consents SET revoked_at=? WHERE user_id=? AND plugin_id=? AND revoked_at IS NULL",(now,user,plugin_id))
   for row in rows:c.execute("INSERT INTO plugin_audit(user_id,plugin_id,action,scope,allowed,created) VALUES(?,?,?,?,0,?)",(user,plugin_id,"REVOKE",row["scope"],now))
   c.execute("DELETE FROM plugin_audit WHERE user_id=? AND id NOT IN (SELECT id FROM plugin_audit WHERE user_id=? ORDER BY id DESC LIMIT 500)",(user,user))
   return len(rows)
 def authorize_plugin(self,user,plugin_id,scope):
  now=int(time.time());allowed=False
  if isinstance(user,int) and user>0 and re.fullmatch(r"[A-Za-z0-9._-]{1,80}",str(plugin_id)) and re.fullmatch(r"[A-Za-z0-9._:-]{1,80}",str(scope)):
   with self.db() as c:
    row=c.execute("SELECT 1 FROM plugin_consents WHERE user_id=? AND plugin_id=? AND scope=? AND revoked_at IS NULL AND expires_at>?",(user,plugin_id,scope,now)).fetchone()
    allowed=row is not None
    c.execute("INSERT INTO plugin_audit(user_id,plugin_id,action,scope,allowed,created) VALUES(?,?,?,?,?,?)",(user,plugin_id,"CALL",scope,1 if allowed else 0,now))
    c.execute("DELETE FROM plugin_audit WHERE user_id=? AND id NOT IN (SELECT id FROM plugin_audit WHERE user_id=? ORDER BY id DESC LIMIT 500)",(user,user))
  return allowed
 def list_plugin_consents(self,user):
  with self.db() as c:return [dict(row) for row in c.execute("SELECT plugin_id,scope,granted_at,expires_at,revoked_at FROM plugin_consents WHERE user_id=? ORDER BY plugin_id,scope",(user,))]
 def plugin_audit(self,user):
  with self.db() as c:return [dict(row) for row in c.execute("SELECT plugin_id,action,scope,allowed,created FROM plugin_audit WHERE user_id=? ORDER BY id DESC LIMIT 100",(user,))]
 def stage_knowledge(self,user,source,title,body,license):
  source=str(source).strip();title=str(title).strip();body=str(body).strip();license=str(license).strip()
  from urllib.parse import urlparse
  parsed=urlparse(source)
  if not isinstance(user,int) or user<1 or parsed.scheme!="https" or not parsed.hostname or parsed.username or parsed.password or parsed.port not in (None,443):raise ValueError("knowledge source must be a public HTTPS URL")
  if not title or not body or license not in SAFE_KNOWLEDGE_LICENSES:raise ValueError("title, content and an approved licence are required")
  if len(source)>500 or len(title)>300 or len(body)>12000:raise ValueError("knowledge item exceeds its size limit")
  digest=hashlib.sha256(body.encode("utf-8")).hexdigest()
  with self.db() as c:
   cur=c.execute("INSERT INTO staged_knowledge(user_id,source,title,body,license,content_sha256,status,created) VALUES(?,?,?,?,?,?,'pending',?)",(user,source,title,body,license,digest,int(time.time())))
   return int(cur.lastrowid)
 def list_staged_knowledge(self,user,include_reviewed=False):
  query="SELECT id,source,title,body,license,content_sha256,status,created,reviewed FROM staged_knowledge WHERE user_id=?"
  args=[user]
  if not include_reviewed:query+=" AND status='pending'"
  query+=" ORDER BY id DESC LIMIT 100"
  with self.db() as c:return [dict(x) for x in c.execute(query,args)]
 def approve_staged_knowledge(self,user,item_id):
  with self.db() as c:
   row=c.execute("SELECT id,source,title,body,license,content_sha256 FROM staged_knowledge WHERE id=? AND user_id=? AND status='pending'",(item_id,user)).fetchone()
   if not row:return False
   from urllib.parse import urlparse
   parsed=urlparse(row["source"])
   digest=hashlib.sha256(row["body"].encode("utf-8")).hexdigest()
   if parsed.scheme!="https" or not parsed.hostname or row["license"] not in SAFE_KNOWLEDGE_LICENSES or not hmac.compare_digest(digest,row["content_sha256"]):return False
   reviewed=int(time.time())
   c.execute("INSERT INTO knowledge(source,title,body,owner_user_id,license,content_sha256,approved_at) VALUES(?,?,?,?,?,?,?)",(row["source"],row["title"],row["body"],user,row["license"],digest,reviewed))
   c.execute("UPDATE staged_knowledge SET status='approved',reviewed=? WHERE id=? AND user_id=?",(reviewed,item_id,user))
   return True
 def reject_staged_knowledge(self,user,item_id):
  with self.db() as c:return c.execute("UPDATE staged_knowledge SET status='rejected',reviewed=? WHERE id=? AND user_id=? AND status='pending'",(int(time.time()),item_id,user)).rowcount==1
