"""Server-side Cloudflare Workers AI adapter. Credentials are read only from env."""
from __future__ import annotations
import json, os, urllib.error, urllib.request

DEFAULT_MODEL = "@cf/zai-org/glm-4.7-flash"

class CloudflareInferenceError(RuntimeError):
    pass

class CloudflareWorkersAI:
    def __init__(self, environ=None, opener=urllib.request.urlopen):
        env = os.environ if environ is None else environ
        self.account_id = env.get("CLOUDFLARE_ACCOUNT_ID", "").strip()
        self.api_token = env.get("CLOUDFLARE_API_TOKEN", "").strip()
        # Primary model is a product invariant, not a runtime env override.
        self.model = DEFAULT_MODEL
        self.opener = opener

    @property
    def configured(self):
        return bool(self.account_id and self.api_token and self.model)

    def ask(self, prompt: str, system: str = "You are JARVIS. Be accurate, concise, and never claim an external action was completed unless verified.") -> str:
        if not self.configured:
            raise CloudflareInferenceError("Cloudflare Workers AI credentials are not configured server-side.")
        if not prompt or not prompt.strip():
            raise ValueError("prompt must not be empty")
        url = f"https://api.cloudflare.com/client/v4/accounts/{self.account_id}/ai/run/{self.model}"
        payload = json.dumps({"messages": [{"role": "system", "content": system}, {"role": "user", "content": prompt}], "max_tokens": 1024, "temperature": 0.2}).encode()
        request = urllib.request.Request(url, data=payload, method="POST", headers={"Authorization": f"Bearer {self.api_token}", "Content-Type": "application/json", "Accept": "application/json"})
        try:
            with self.opener(request, timeout=45) as response:
                data = json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as error:
            raise CloudflareInferenceError(f"Cloudflare Workers AI returned HTTP {error.code}.") from None
        except (OSError, TimeoutError, urllib.error.URLError, ValueError) as error:
            raise CloudflareInferenceError(f"Cloudflare Workers AI request failed: {type(error).__name__}.") from None
        if data.get("success") is not True:
            raise CloudflareInferenceError("Cloudflare Workers AI did not return success.")
        result = data.get("result") or {}
        text = result.get("response") or result.get("text")
        if not isinstance(text, str) or not text.strip():
            raise CloudflareInferenceError("Cloudflare Workers AI returned an empty response.")
        return text.strip()
