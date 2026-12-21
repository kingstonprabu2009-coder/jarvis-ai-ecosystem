from jarvis.tools.editing_director import build_editing_plan, is_editing_request


def test_vfx_brief_gets_professional_vfx_plan():
    plan = build_editing_plan("Create a cinematic hologram VFX reel with tracking and 3D")
    assert plan["editorial_style"] == "vfx_showcase"
    assert plan["aspect_ratio"] == "9:16"
    assert [step["stage"] for step in plan["steps"]][0] == "ingest"
    assert any(step["stage"] == "vfx" for step in plan["steps"])
    assert plan["rendered"] is False


def test_product_ad_and_documentary_styles_are_distinct():
    ad = build_editing_plan("Make a product advertisement")
    doc = build_editing_plan("Edit a documentary interview")
    assert ad["editorial_style"] == "product_ad"
    assert doc["editorial_style"] == "documentary"


def test_skill_domains_cover_editorial_vfx_motion_color_sound_and_delivery():
    plan = build_editing_plan("Edit my video")
    assert {"editorial", "motion_graphics", "vfx", "color", "sound", "delivery"} <= set(plan["skill_domains"])
    assert len(plan["steps"]) == 10


def test_empty_brief_is_rejected_and_editing_intent_is_detected():
    try:
        build_editing_plan(" ")
    except ValueError:
        pass
    else:
        raise AssertionError("empty brief should fail")
    assert is_editing_request("Add captions and motion graphics to this reel")
    assert not is_editing_request("What is the weather?")


def test_brain_orchestrator_exposes_editing_plan_and_tool(tmp_path):
    from jarvis.core import BrainDB
    from jarvis.orchestrator import BrainOrchestrator

    db = BrainDB(str(tmp_path / "brain.sqlite"))
    db.create_invite("owner")
    db.register("editor@example.test", "Editor", "LongPass!123", "owner")
    brain = BrainOrchestrator(db)
    result = brain.ask(1, "Make a cinematic VFX reel with a tracked hologram")
    assert result["editing_plan"]["editorial_style"] == "vfx_showcase"
    assert "editing_director" in brain.tools.names()
    tool_result = brain.tools.execute("editing_director", "1", {"brief": "Make a product ad"})
    assert tool_result["ok"] is True
    assert tool_result["result"]["editorial_style"] == "product_ad"


def test_brain_editing_plan_exposes_all_three_senior_skill_tracks():
    plan = build_editing_plan("Create a cinematic VFX reel")
    tracks = plan["professional_skill_tracks"]
    assert {"senior_video_editor", "senior_vfx_artist", "senior_ai_developer"} <= set(tracks)
    assert len(tracks["senior_video_editor"]["skills"]) >= 15
    assert len(tracks["senior_vfx_artist"]["skills"]) >= 15
    assert len(tracks["senior_ai_developer"]["skills"]) >= 15
    assert all(tracks[key]["quality_gates"] for key in tracks)


def test_skill_catalog_returns_defensive_copies():
    from jarvis.tools.professional_skill_catalog import get_professional_skill_catalog
    first = get_professional_skill_catalog()
    first["senior_ai_developer"]["skills"].append("corrupted")
    second = get_professional_skill_catalog()
    assert "corrupted" not in second["senior_ai_developer"]["skills"]


def test_orchestrator_connects_editing_plan_to_media_capability_routing(tmp_path, monkeypatch):
    from jarvis.core import BrainDB
    from jarvis.orchestrator import BrainOrchestrator
    monkeypatch.delenv("JARVIS_COMFYUI_URL", raising=False)
    db = BrainDB(str(tmp_path / "brain.sqlite"))
    db.create_invite("owner")
    db.register("owner@example.test", "Owner", "StrongPass!123", "owner")
    brain = BrainOrchestrator(db)
    result = brain.ask(1, "Create animated title motion graphics for my video")
    assert result["editing_plan"]["professional_skill_tracks"]
    assert result["media_capabilities"]["status"] == "ok"
    assert result["media_route"]["engine"] in {"hyperframes", "android_media3"}
    assert result["media_route"]["status"] in {"ready_to_configure", "fallback"}
    assert {"editing_director", "media_capabilities", "media_route"} <= set(brain.tools.names())
