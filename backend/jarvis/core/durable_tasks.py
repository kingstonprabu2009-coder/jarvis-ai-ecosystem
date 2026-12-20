"""Restartable SQLite task queue. Handlers do the actual work; this module owns durability."""
import json
import sqlite3
import time
import uuid
from pathlib import Path


class TaskStore:
    def __init__(self, path):
        self.path = str(path)
        Path(self.path).parent.mkdir(parents=True, exist_ok=True)
        with self.db() as c:
            c.execute("""CREATE TABLE IF NOT EXISTS tasks(
                id TEXT PRIMARY KEY, kind TEXT NOT NULL, payload TEXT NOT NULL,
                checkpoint TEXT, state TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
                max_attempts INTEGER NOT NULL, available REAL NOT NULL,
                lease_until REAL, result TEXT, error TEXT)""")
            c.execute("CREATE INDEX IF NOT EXISTS tasks_ready ON tasks(state,available,lease_until)")

    def db(self):
        c = sqlite3.connect(self.path, timeout=30)
        c.row_factory = sqlite3.Row
        return c

    def enqueue(self, kind, payload, max_attempts=5):
        if not kind or max_attempts < 1:
            raise ValueError("kind and positive max_attempts required")
        task_id, now = str(uuid.uuid4()), time.time()
        with self.db() as c:
            c.execute("INSERT INTO tasks(id,kind,payload,state,max_attempts,available) VALUES(?,?,?,'queued',?,?)",
                      (task_id, kind, json.dumps(payload), max_attempts, now))
        return task_id

    def claim(self, lease_seconds=120):
        now = time.time()
        with self.db() as c:
            c.execute("BEGIN IMMEDIATE")
            row = c.execute("""SELECT * FROM tasks WHERE attempts < max_attempts AND
                ((state IN ('queued','retry') AND available<=?) OR
                 (state='running' AND lease_until<?)) ORDER BY rowid LIMIT 1""",
                (now, now)).fetchone()
            if row is None:
                c.commit()
                return None
            attempts = row["attempts"] + 1
            c.execute("UPDATE tasks SET state='running',attempts=?,lease_until=? WHERE id=?",
                      (attempts, now + lease_seconds, row["id"]))
            c.commit()
        return {"id": row["id"], "kind": row["kind"], "payload": json.loads(row["payload"]),
                "checkpoint": json.loads(row["checkpoint"]) if row["checkpoint"] else None,
                "attempts": attempts, "max_attempts": row["max_attempts"]}

    def checkpoint(self, task_id, value):
        with self.db() as c:
            n = c.execute("UPDATE tasks SET checkpoint=? WHERE id=? AND state='running'",
                          (json.dumps(value), task_id)).rowcount
        if n != 1:
            raise RuntimeError("task is not running")

    def finish(self, task_id, result):
        with self.db() as c:
            n = c.execute("UPDATE tasks SET state='completed',result=?,lease_until=NULL WHERE id=? AND state='running'",
                          (json.dumps(result or {}), task_id)).rowcount
        if n != 1:
            raise RuntimeError("task is not running")

    def fail(self, task, error, delay=5, terminal=False):
        state = "failed" if terminal or task["attempts"] >= task["max_attempts"] else "retry"
        with self.db() as c:
            c.execute("UPDATE tasks SET state=?,error=?,available=?,lease_until=NULL WHERE id=? AND state='running'",
                      (state, str(error)[:2000], time.time() + max(0, delay), task["id"]))

    def get(self, task_id):
        with self.db() as c:
            row = c.execute("SELECT * FROM tasks WHERE id=?", (task_id,)).fetchone()
        if row is None:
            return None
        item = dict(row)
        for key in ("payload", "checkpoint", "result"):
            item[key] = json.loads(item[key]) if item[key] else None
        return item


class TaskWorker:
    def __init__(self, store, handlers):
        self.store, self.handlers = store, handlers

    def run_once(self):
        task = self.store.claim()
        if task is None:
            return False
        handler = self.handlers.get(task["kind"])
        if handler is None:
            self.store.fail(task, "No handler registered for " + task["kind"], 0, terminal=True)
            return True
        try:
            result = handler(task["payload"], task["checkpoint"],
                             lambda value: self.store.checkpoint(task["id"], value))
            self.store.finish(task["id"], result)
        except Exception as exc:
            self.store.fail(task, type(exc).__name__ + ": " + str(exc))
        return True
