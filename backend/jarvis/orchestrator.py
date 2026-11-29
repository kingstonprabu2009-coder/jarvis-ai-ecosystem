from __future__ import annotations
from dataclasses import asdict
from jarvis.core import BrainDB, plan, authorize
from jarvis.core.router import ModelRouter
from jarvis.core.selfcheck import run_with_self_check
from jarvis.tools.registry import ToolRegistry

class BrainOrchestrator:
    """Explicit planner/router/RAG/memory/self-check orchestration.
    It refuses to pretend that a model is available when no inference adapter exists.
    """
    def __init__(self, db: BrainDB):
        self.db=db
        self.router=ModelRouter(
            local_model=__import__("os").getenv("JARVIS_LOCAL_MODEL"),
            cloudflare_model=__import__("os").getenv("JARVIS_CLOUDFLARE_MODEL"),
        )
        self.tools=ToolRegistry()
        self.tools.register("plan",lambda uid,payload:plan(str(payload["goal"])),"Create a safe task plan")

    def ask(self,user_id:int,prompt:str):
        allowed,reason=authorize(prompt)
        if not allowed:
            self.db.log_action(user_id,prompt,"blocked: "+reason)
            return {"status":"blocked","answer":reason,"plan":None,"sources":[],"route":{"provider":"none","model":"none"}}
        route=self.router.choose("general assistant request")
        task_plan=plan(prompt)
        memories=self.db.recall(user_id)
        sources=self.db.search_knowledge(prompt)
        if route.provider=="none":
            answer="JARVIS planner is online, but no language model is configured. The request was organized into a safe plan; no AI-generated answer was produced."
            status="model_unavailable"
        else:
            # A configured model is not treated as usable until an inference adapter is implemented.
            answer=f"Model route {route.provider}/{route.model} is configured, but its inference adapter is not connected."
            status="model_adapter_unavailable"
        check=run_with_self_check(lambda:answer,lambda value:isinstance(value,str) and bool(value.strip()),retries=1)
        self.db.log_action(user_id,prompt,status)
        return {
            "status":status if check.success else "self_check_failed",
            "answer":check.value if check.success else "The response did not pass verification.",
            "plan":task_plan,
            "sources":sources,
            "memory_context":[{"kind":m["kind"],"content":m["content"]} for m in memories[:10]],
            "route":asdict(route),
            "self_check":{"success":check.success,"attempts":check.attempts,"errors":check.errors},
        }
