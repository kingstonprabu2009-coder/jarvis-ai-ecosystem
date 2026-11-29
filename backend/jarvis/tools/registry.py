from dataclasses import dataclass
from jarvis.core.safety import authorize_action
@dataclass
class Tool:
    name:str
    handler:object
    description:str
class ToolRegistry:
    def __init__(self):self._tools={}
    def register(self,name,handler,description):
        if not name or name in self._tools:raise ValueError("tool name missing or already registered")
        self._tools[name]=Tool(name,handler,description)
    def names(self):return sorted(self._tools)
    def execute(self,name,user_id,payload):
        if name not in self._tools:raise KeyError(f"Unknown tool: {name}")
        ok,reason=authorize_action(str(payload.get("action",name)),payload.get("package_name"))
        if not ok:return {"ok":False,"blocked":True,"reason":reason}
        return {"ok":True,"result":self._tools[name].handler(user_id,payload)}
