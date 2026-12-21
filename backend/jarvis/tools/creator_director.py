"""Creator Brain: structured creative planning, not a fake generation backend."""
from __future__ import annotations
import re
from jarvis.tools.professional_skill_catalog import get_professional_skill_catalog

CREATOR_DOMAINS = {
    "strategy": ["brief", "audience", "platform", "objective", "creative concept"],
    "writing": ["logline", "script", "dialogue", "voiceover", "story beats"],
    "preproduction": ["storyboard", "shot list", "character bible", "locations", "props"],
    "visual_development": ["art direction", "camera language", "lighting", "color palette", "composition"],
    "generation": ["image generation", "video generation", "reference consistency", "asset provenance"],
    "finishing": ["sound design", "captions", "thumbnail", "platform exports", "quality review"],
}

def is_creator_request(prompt: str) -> bool:
    value = (prompt or "").lower()
    return bool(re.search(
        r"\b(create|creator|image|picture|illustration|generate|storyboard|script|"
        r"character|voiceover|ai film|ai video|text.to.image|image.to.video|ad concept)\b",
        value,
    ))

def build_creator_plan(brief: str) -> dict:
    """Build an actionable creative pipeline; never claims media was generated."""
    value = " ".join((brief or "").split())
    if not value:
        raise ValueError("brief must not be empty")
    video = bool(re.search(r"\b(video|film|reel|short|storyboard|image.to.video)\b", value, re.I))
    deliverable = "video_project" if video else "visual_asset"
    steps = [
        {"id": 1, "stage": "brief", "action": "resolve_goal_audience_and_platform", "status": "planned"},
        {"id": 2, "stage": "concept", "action": "develop_concept_and_visual_direction", "status": "planned"},
        {"id": 3, "stage": "preproduction", "action": "prepare_script_storyboard_and_shot_list" if video else "prepare_visual_spec_and_composition", "status": "planned"},
        {"id": 4, "stage": "consistency", "action": "define_character_style_and_reference_constraints", "status": "planned"},
        {"id": 5, "stage": "generation", "action": "await_explicit_generation_request_and_available_engine", "status": "blocked_until_requested"},
        {"id": 6, "stage": "review", "action": "inspect_outputs_and_record_revisions", "status": "planned"},
        {"id": 7, "stage": "delivery", "action": "verify_export_and_prepare_platform_variants", "status": "planned"},
    ]
    return {
        "status": "planned",
        "brief": value,
        "deliverable": deliverable,
        "creator_domains": {k: list(v) for k, v in CREATOR_DOMAINS.items()},
        "professional_skill_tracks": get_professional_skill_catalog(),
        "steps": steps,
        "generation_started": False,
        "generation_engine": "not_connected_or_not_requested",
        "gpu_policy": "No GPU or external generation job starts during planning.",
        "completion_policy": "A plan is not a generated asset; completion requires a verified output artifact.",
        "rights_policy": "Use user-provided or properly licensed references, fonts, music, voices and model weights.",
    }
