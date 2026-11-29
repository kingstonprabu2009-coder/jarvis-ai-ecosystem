#!/usr/bin/env python3
"""Strict structural and timeline validator for JARVIS Edit Plan v1."""
import json
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
SCHEMA=json.loads((ROOT/"editing_style_library/edit-plan.schema.json").read_text())
STYLE_IDS={x["id"] for x in json.loads((ROOT/"editing_style_library/styles.json").read_text())["styles"]}
def validate(plan):
    errors=[]
    def check(ok,msg):
        if not ok: errors.append(msg)
    check(isinstance(plan,dict),"plan must be an object")
    if not isinstance(plan,dict): return errors
    required=set(SCHEMA["required"]); check(required.issubset(plan),"missing keys: "+", ".join(sorted(required-set(plan))))
    check(set(plan).issubset(set(SCHEMA["properties"])),"unknown top-level keys")
    if plan.get("version")!=1: errors.append("version must equal 1")
    canvas=plan.get("canvas",{}); duration=plan.get("duration_ms",0)
    if not isinstance(canvas,dict): canvas={}; errors.append("canvas must be an object")
    if canvas.get("aspect_ratio") not in {"9:16","16:9","1:1","4:5"}: errors.append("unsupported aspect_ratio")
    clips=plan.get("clips",[]); check(isinstance(clips,list) and bool(clips),"clips must be a non-empty array")
    for i,c in enumerate(clips if isinstance(clips,list) else []):
        if not isinstance(c,dict): errors.append(f"clips[{i}] must be an object"); continue
        a,b=c.get("start_ms"),c.get("end_ms")
        if not isinstance(a,int) or not isinstance(b,int) or a<0 or b<=a or b>duration: errors.append(f"clips[{i}] has invalid timeline")
    for group in ("captions","audio","effects"):
        items=plan.get(group,[])
        if not isinstance(items,list): errors.append(f"{group} must be an array"); continue
        for i,item in enumerate(items):
            if not isinstance(item,dict): errors.append(f"{group}[{i}] must be an object"); continue
            a,b=item.get("start_ms"),item.get("end_ms")
            if not isinstance(a,int) or not isinstance(b,int) or a<0 or b<=a or b>duration: errors.append(f"{group}[{i}] has invalid timeline")
            if group=="effects" and item.get("style_id") not in STYLE_IDS: errors.append(f"effects[{i}] references unknown style")
    return errors
def main():
    import sys
    plan=json.load(open(sys.argv[1],encoding="utf-8")); errors=validate(plan)
    if errors: print("INVALID",json.dumps(errors)); raise SystemExit(1)
    print("VALID JARVIS Edit Plan v1")
if __name__=="__main__": main()
