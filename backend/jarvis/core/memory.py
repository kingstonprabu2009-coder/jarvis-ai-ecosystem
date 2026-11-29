import sqlite3
from pathlib import Path
class MemoryStore:
    def __init__(self,db_path):
        self.db_path=str(db_path); Path(self.db_path).parent.mkdir(parents=True,exist_ok=True)
        with self.db() as c:
            c.execute("CREATE TABLE IF NOT EXISTS memories(id INTEGER PRIMARY KEY,user_id TEXT NOT NULL,kind TEXT NOT NULL,content TEXT NOT NULL,created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)")
            c.execute("CREATE INDEX IF NOT EXISTS idx_mem_user ON memories(user_id,id)")
            c.execute("CREATE TABLE IF NOT EXISTS action_log(id INTEGER PRIMARY KEY,user_id TEXT NOT NULL,action TEXT NOT NULL,outcome TEXT NOT NULL,created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)")
            c.execute("CREATE TABLE IF NOT EXISTS knowledge(id INTEGER PRIMARY KEY,source TEXT NOT NULL,title TEXT NOT NULL,body TEXT NOT NULL)")
    def db(self):
        c=sqlite3.connect(self.db_path); c.row_factory=sqlite3.Row; return c
    def remember(self,user_id,content,kind="preference"):
        if not user_id.strip() or not content.strip(): raise ValueError("user_id and content required")
        with self.db() as c:
            cur=c.execute("INSERT INTO memories(user_id,kind,content) VALUES(?,?,?)",(user_id,kind,content)); return cur.lastrowid
    def recall(self,user_id,limit=50):
        with self.db() as c: return [dict(r) for r in c.execute("SELECT id,kind,content,created_at FROM memories WHERE user_id=? ORDER BY id DESC LIMIT ?",(user_id,max(1,min(limit,200))))]
    def log(self,user_id,action,outcome):
        with self.db() as c: c.execute("INSERT INTO action_log(user_id,action,outcome) VALUES(?,?,?)",(user_id,action,outcome))
    def add_knowledge(self,source,title,body):
        with self.db() as c: c.execute("INSERT INTO knowledge(source,title,body) VALUES(?,?,?)",(source,title,body))
    def search_knowledge(self,query,limit=5):
        terms=[x for x in query.lower().split() if len(x)>1][:8]
        if not terms:return []
        where=" OR ".join(["lower(title || ' ' || body) LIKE ?" for _ in terms])
        with self.db() as c:return [dict(r) for r in c.execute(f"SELECT id,source,title,body FROM knowledge WHERE {where} LIMIT ?",[f"%{x}%" for x in terms]+[limit])]
