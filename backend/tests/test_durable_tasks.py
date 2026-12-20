import tempfile
import unittest
from pathlib import Path
from jarvis.core.durable_tasks import TaskStore, TaskWorker


class DurableTaskTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.store = TaskStore(Path(self.tmp.name) / "tasks.sqlite")

    def tearDown(self):
        self.tmp.cleanup()

    def test_worker_completes_registered_handler(self):
        task_id = self.store.enqueue("sum", {"a": 2, "b": 3})
        worker = TaskWorker(self.store, {"sum": lambda p, cp, save: {"value": p["a"] + p["b"]}})
        self.assertTrue(worker.run_once())
        self.assertEqual(self.store.get(task_id)["state"], "completed")
        self.assertEqual(self.store.get(task_id)["result"], {"value": 5})

    def test_checkpoint_survives_reopen_and_expired_lease(self):
        task_id = self.store.enqueue("step", {"target": 4})
        task = self.store.claim(lease_seconds=0)
        self.store.checkpoint(task_id, {"step": 2})
        reopened = TaskStore(self.store.path)
        recovered = reopened.claim()
        self.assertEqual(recovered["id"], task_id)
        self.assertEqual(recovered["checkpoint"], {"step": 2})

    def test_retry_is_bounded(self):
        task_id = self.store.enqueue("bad", {}, max_attempts=1)
        worker = TaskWorker(self.store, {"bad": lambda *_: (_ for _ in ()).throw(ValueError("expected"))})
        worker.run_once()
        self.assertEqual(self.store.get(task_id)["state"], "failed")
        self.assertEqual(self.store.get(task_id)["attempts"], 1)

    def test_unknown_handler_fails_closed(self):
        task_id = self.store.enqueue("unknown", {})
        TaskWorker(self.store, {}).run_once()
        self.assertEqual(self.store.get(task_id)["state"], "failed")


if __name__ == "__main__":
    unittest.main()
