from dataclasses import dataclass

PRIMARY_MODEL = "@cf/zai-org/glm-4.7-flash"

@dataclass(frozen=True)
class Route:
    provider: str
    model: str
    reason: str
    requires_user_config: bool = False

class ModelRouter:
    """Pins the primary route to GLM 4.7 Flash; no env-selected silent model swap."""
    def __init__(self, local_model=None, cloudflare_model=None):
        self.local_model = local_model  # retained for constructor compatibility; never overrides primary
        self.cloudflare_model = cloudflare_model

    def choose(self, task):
        if self.cloudflare_model:
            return Route("cloudflare_workers_ai", PRIMARY_MODEL, f"Pinned primary model for {task}.", True)
        return Route("none", "none", "GLM 4.7 Flash is primary; server-side Cloudflare credentials are not configured.")
