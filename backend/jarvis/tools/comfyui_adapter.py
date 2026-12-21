"""Explicit-request ComfyUI job adapter; discovery never submits GPU work."""
from __future__ import annotations
import json, os, urllib.error, urllib.request
from urllib.parse import urlparse

class ComfyUIError(RuntimeError): pass

class ComfyUIAdapter:
    def __init__(self, environ=None, opener=urllib.request.urlopen):
        env = os.environ if environ is None else environ
        self.base_url = env.get("JARVIS_COMFYUI_URL", "").strip().rstrip("/")
        self.opener = opener
        parsed = urlparse(self.base_url)
        self.valid_url = parsed.scheme in {"http", "https"} and bool(parsed.netloc) and not parsed.username and not parsed.password

    @property
    def configured(self): return bool(self.valid_url)

    def submit(self, workflow: dict, client_id: str | None = None) -> dict:
        if not self.configured: raise ComfyUIError("JARVIS_COMFYUI_URL is not configured.")
        if not isinstance(workflow, dict) or not workflow: raise ValueError("A non-empty ComfyUI workflow is required.")
        body = {"prompt": workflow}
        if client_id: body["client_id"] = str(client_id)[:128]
        request = urllib.request.Request(self.base_url + "/prompt", data=json.dumps(body).encode(), method="POST", headers={"Content-Type":"application/json", "Accept":"application/json"})
        try:
            with self.opener(request, timeout=10) as response: data=json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as error: raise ComfyUIError(f"ComfyUI rejected the workflow (HTTP {error.code}).") from None
        except (OSError, TimeoutError, urllib.error.URLError, ValueError) as error: raise ComfyUIError(f"ComfyUI submission failed: {type(error).__name__}.") from None
        prompt_id=data.get("prompt_id")
        if not isinstance(prompt_id,str) or not prompt_id: raise ComfyUIError("ComfyUI did not return a prompt_id.")
        return {"status":"queued","engine":"comfyui","prompt_id":prompt_id,"queue_number":data.get("number"),"generation_started":True}

    def history(self, prompt_id: str) -> dict:
        if not self.configured: raise ComfyUIError("JARVIS_COMFYUI_URL is not configured.")
        if not prompt_id or len(prompt_id)>128 or any(c not in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_" for c in prompt_id): raise ValueError("Invalid ComfyUI prompt_id.")
        request=urllib.request.Request(self.base_url+"/history/"+prompt_id,headers={"Accept":"application/json"})
        try:
            with self.opener(request,timeout=10) as response: data=json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as error: raise ComfyUIError(f"ComfyUI history returned HTTP {error.code}.") from None
        except (OSError,TimeoutError,urllib.error.URLError,ValueError) as error: raise ComfyUIError(f"ComfyUI history failed: {type(error).__name__}.") from None
        return data
