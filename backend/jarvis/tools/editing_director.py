"""Deterministic senior-editor decision support for JARVIS.
Creates an editable decision plan; it does not claim to render media.
All timing is expressed in frames after the source profile is inspected.
"""
from __future__ import annotations
import re
from jarvis.tools.professional_skill_catalog import get_professional_skill_catalog

SKILL_DOMAINS = {
    "editorial": ["story structure", "hook design", "shot selection", "continuity", "pacing", "J-cuts", "L-cuts", "match cuts", "action cuts", "montage rhythm"],
    "motion_graphics": ["kinetic typography", "title hierarchy", "safe-area layout", "2D animation", "parallax", "HUD design", "particle accents", "shape systems", "logo animation", "easing and anticipation"],
    "vfx": ["roto and mattes", "planar tracking", "camera tracking", "keying", "clean plates", "compositing", "occlusion", "light wrap", "match grain", "depth layers", "screen replacement", "temporal stability"],
    "color": ["exposure balance", "white balance", "contrast", "shot matching", "skin-tone protection", "selective HSL", "curves", "look development"],
    "sound": ["dialogue clarity", "J/L audio edits", "music ducking", "SFX placement", "transient accents", "crossfades", "loudness and true-peak checks", "phase and sync checks"],
    "delivery": ["aspect-ratio adaptation", "caption safe zones", "codec selection", "frame-rate conformance", "bitrate planning", "decode validation", "contact-sheet review", "archive and project handoff"],
}
STYLE_PRESETS = {
    "cinematic": {"pace": "measured with motivated acceleration", "transition": "motivated cuts and restrained dissolves", "graphics": "minimal, hierarchy-led", "sound": "dialogue-forward with controlled score"},
    "high_energy": {"pace": "tight hook, varied shot lengths, beat-aware accents", "transition": "mostly hard cuts; selective whip or match moves", "graphics": "bold kinetic type with brief holds", "sound": "transient accents and music ducking"},
    "documentary": {"pace": "clarity-led, preserve meaningful pauses", "transition": "clean cuts and J/L cuts", "graphics": "quiet lower-thirds and maps", "sound": "natural dialogue and restrained ambience"},
    "product_ad": {"pace": "benefit-first, deliberate product reveals", "transition": "clean match moves and controlled wipes", "graphics": "feature callouts and readable typography", "sound": "precise impacts, clean voiceover and brand sonic cues"},
    "vfx_showcase": {"pace": "establish, reveal, detail, payoff", "transition": "continuity-preserving transitions", "graphics": "integrated overlays, not decorative clutter", "sound": "layered design synchronized to visible events"},
}

def _style_for(brief: str) -> str:
    text = brief.lower()
    if any(x in text for x in ("vfx", "hologram", "cgi", "composit", "tracking", "3d")): return "vfx_showcase"
    if any(x in text for x in ("ad", "product", "brand", "commercial")): return "product_ad"
    if any(x in text for x in ("reel", "short", "fast", "energetic", "beat")): return "high_energy"
    if any(x in text for x in ("documentary", "interview", "podcast", "tutorial")): return "documentary"
    return "cinematic"

def _target_for(brief: str) -> tuple[str, str]:
    text = brief.lower()
    if any(x in text for x in ("reel", "shorts", "tiktok", "vertical")): return "short_form", "9:16"
    if any(x in text for x in ("square", "1:1", "instagram post")): return "square_social", "1:1"
    if any(x in text for x in ("youtube", "landscape", "16:9", "film")): return "landscape", "16:9"
    return "unspecified", "preserve_source_until_confirmed"

def build_editing_plan(brief: str) -> dict:
    """Return a structured, non-destructive plan with craft tracks and preconditions."""
    value = " ".join((brief or "").split())
    if not value: raise ValueError("brief must not be empty")
    style = _style_for(value); target, aspect = _target_for(value); preset = STYLE_PRESETS[style]
    steps = [
        {"id": 1, "stage": "ingest", "action": "probe_sources", "detail": "Read duration, frame rate, dimensions, rotation, variable-frame-rate status, audio streams and color metadata.", "gate": "Do not assume properties from filenames."},
        {"id": 2, "stage": "editorial", "action": "analyze_story_and_select_shots", "detail": "Find the hook, story beats, strongest takes, visual variety, continuity risks and useful cutaways.", "gate": "Every non-obvious cut should have an editorial reason."},
        {"id": 3, "stage": "assembly", "action": "build_frame_based_edit_decision_list", "detail": "Create stable clip IDs, source in/out frames, timeline positions, track roles and versioned non-destructive edits.", "gate": "Preserve original source media and keep undo/redo history."},
        {"id": 4, "stage": "picture_edit", "action": "refine_pacing_and_transitions", "detail": f"Pacing: {preset['pace']}. Transitions: {preset['transition']}.", "gate": "Prefer a motivated cut over an unnecessary effect."},
        {"id": 5, "stage": "motion_design", "action": "design_titles_and_graphics", "detail": f"Graphics: {preset['graphics']}. Apply hierarchy, easing, readable holds and platform safe areas.", "gate": "Keep text editable and verify readability at phone size."},
        {"id": 6, "stage": "vfx", "action": "composite_only_required_effects", "detail": "For VFX requests, separate matte/roto, tracking, clean plate, CG or graphic element, occlusion, light integration and final composite.", "gate": "Check tracking drift, edge chatter, temporal popping and foreground occlusion."},
        {"id": 7, "stage": "color", "action": "balance_and_match_shots", "detail": "Normalize exposure and white balance, match adjacent shots, then apply the selected creative look.", "gate": "Protect highlight detail and natural skin tones; avoid one-look-fits-all grading."},
        {"id": 8, "stage": "sound", "action": "mix_dialogue_music_and_effects", "detail": f"Sound: {preset['sound']}. Check fades, ducking, phase, clipping and A/V sync.", "gate": "Do not invent dialogue or add unlicensed audio assets."},
        {"id": 9, "stage": "delivery", "action": "render_platform_master", "detail": f"Target: {target}; aspect: {aspect}. Select codec and frame rate from measured source and destination requirements.", "gate": "Use a draft render before a costly final render."},
        {"id": 10, "stage": "quality", "action": "inspect_and_correct", "detail": "Probe output, inspect contact sheets across the whole timeline and transition boundaries, then review full playback.", "gate": "Only report complete after decode, duration, frame rate, audio, sync and visual checks pass."},
    ]
    return {
        "status": "planned", "brief": value, "editorial_style": style,
        "style_direction": preset, "delivery_target": target, "aspect_ratio": aspect,
        "skill_domains": {k: list(v) for k, v in SKILL_DOMAINS.items()},
        "professional_skill_tracks": get_professional_skill_catalog(),
        "steps": steps, "source_profile_required": True, "rendered": False,
        "completion_policy": "A plan is not a render. Completion requires output and QA evidence.",
        "asset_rights_policy": "Use user-provided or properly licensed footage, music, fonts, templates and model weights.",
    }

def is_editing_request(prompt: str) -> bool:
    return bool(re.search(r"\b(video|edit|editing|editor|vfx|motion graphics|reel|shorts|caption|transition|timeline|color grade|composit|hologram|ffmpeg|render)\b", (prompt or "").lower()))
