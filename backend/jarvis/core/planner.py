from dataclasses import dataclass, asdict
import re
@dataclass
class Step:
    id: int
    action: str
    description: str
    status: str = "pending"
def make_plan(goal: str):
    goal=goal.strip()
    if not goal: raise ValueError("goal must not be empty")
    parts=[x.strip(" .") for x in re.split(r"\b(?:then|after that|next)\b|[,;]",goal,flags=re.I) if x.strip(" .,;")]
    if len(parts)==1: parts=[f"Understand request: {goal}","Prepare safe execution plan","Verify result"]
    steps=[Step(i+1,"analyze" if i==0 else "execute" if i<len(parts)-1 else "verify",p) for i,p in enumerate(parts)]
    return {"goal":goal,"steps":[asdict(s) for s in steps],"requires_model":False}
