import json
from pathlib import Path
from edit_plan_validator import validate
ROOT=Path(__file__).resolve().parents[1]
def test_valid_example_passes():
    plan=json.loads((ROOT/"editing_style_library/example.valid.json").read_text())
    assert validate(plan)==[]
def test_invalid_timeline_fails():
    plan=json.loads((ROOT/"editing_style_library/example.valid.json").read_text())
    plan["clips"][0]["end_ms"]=plan["duration_ms"]+1
    assert any("invalid timeline" in e for e in validate(plan))
def test_unknown_effect_style_fails():
    plan=json.loads((ROOT/"editing_style_library/example.valid.json").read_text())
    plan["effects"][0]["style_id"]="not_a_real_style"
    assert any("unknown style" in e for e in validate(plan))
