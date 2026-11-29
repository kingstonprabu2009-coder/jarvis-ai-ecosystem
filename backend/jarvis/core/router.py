from dataclasses import dataclass
@dataclass(frozen=True)
class Route:
    provider:str
    model:str
    reason:str
    requires_user_config:bool=False
class ModelRouter:
    def __init__(self,local_model=None,cloudflare_model=None):
        self.local_model=local_model; self.cloudflare_model=cloudflare_model
    def choose(self,task):
        if self.local_model: return Route("local",self.local_model,f"Configured local model selected for {task}.")
        if self.cloudflare_model: return Route("cloudflare_workers_ai",self.cloudflare_model,"Explicitly configured hosted model.",True)
        return Route("none","none","No model configured; no silent model substitution.")
