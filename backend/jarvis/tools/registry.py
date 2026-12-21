from dataclasses import dataclass
import json
import re
from jarvis.core.safety import authorize_action

@dataclass
class Tool:
    name: str
    handler: object
    description: str
    required_scope: str | None = None
    plugin_id: str | None = None

class ToolRegistry:
    def __init__(self, consent_checker=None):
        self._tools = {}
        self._consent_checker = consent_checker

    def register(self, name, handler, description, required_scope=None, plugin_id=None):
        if not isinstance(name, str) or not re.fullmatch(r"[a-z][a-z0-9_]{0,63}", name) or name in self._tools:
            raise ValueError("tool name missing, invalid or already registered")
        if not callable(handler) or not isinstance(description, str) or not description.strip() or len(description)>240:
            raise ValueError("tool handler and bounded description are required")
        if required_scope is not None and (not isinstance(required_scope,str) or not re.fullmatch(r"[A-Za-z0-9._:-]{1,80}",required_scope)):
            raise ValueError("tool consent scope is invalid")
        if plugin_id is not None and (not isinstance(plugin_id,str) or not re.fullmatch(r"[A-Za-z0-9._-]{1,80}",plugin_id)):
            raise ValueError("tool plugin identity is invalid")
        if plugin_id is not None and required_scope is None:
            raise ValueError("plugin identity requires an explicit consent scope")
        self._tools[name] = Tool(name, handler, description.strip(), required_scope, plugin_id or (name if required_scope else None))

    def names(self):
        return sorted(self._tools)

    def describe(self):
        return [
            {"name": tool.name, "description": tool.description, "execution": "bounded_planner_or_read_only_adapter", "consent_required": tool.required_scope is not None, "plugin_id": tool.plugin_id, "required_scope": tool.required_scope}
            for tool in sorted(self._tools.values(), key=lambda item: item.name)
        ]

    def execute(self, name, user_id, payload):
        if name not in self._tools:
            raise KeyError(f"Unknown tool: {name}")
        if isinstance(user_id,str) and user_id.isdecimal():
            user_id=int(user_id)
        if not isinstance(user_id,int) or user_id<1 or not isinstance(payload,dict):
            raise ValueError("authenticated user and object payload are required")
        if len(json.dumps(payload,ensure_ascii=False,default=str).encode("utf-8"))>16384:
            raise ValueError("tool payload exceeds 16 KiB")
        tool=self._tools[name]
        action=payload.get("action",name)
        package_name=payload.get("package_name")
        if not isinstance(action,str) or not action.strip() or len(action)>4000 or (package_name is not None and (not isinstance(package_name,str) or len(package_name)>255)):
            raise ValueError("tool action or package name is invalid")
        ok,reason=authorize_action(action,package_name)
        if not ok:
            return {"ok":False,"blocked":True,"reason":reason}
        if tool.required_scope is not None:
            if self._consent_checker is None or not self._consent_checker(user_id,tool.plugin_id or tool.name,tool.required_scope):
                return {"ok":False,"blocked":True,"reason":"Explicit, unexpired user consent is required for this plugin scope."}
        return {"ok":True,"result":tool.handler(user_id,payload)}
