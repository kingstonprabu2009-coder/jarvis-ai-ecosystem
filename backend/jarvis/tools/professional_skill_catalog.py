"""Provenance-aware senior craft skill catalogue exposed to JARVIS planning."""
from __future__ import annotations

SKILL_TRACKS = {
    "senior_creator_director": {
        "level_target": "senior creative-production benchmark; not a claim of human experience",
        "skills": [
            "creative_brief_and_audience_strategy", "concept_development_and_visual_research",
            "scriptwriting_and_story_beats", "storyboard_and_shot_list_design",
            "character_bible_and_visual_consistency", "image_prompt_and_reference_direction",
            "image_generation_workflow_design", "video_generation_and_shot_continuity",
            "camera_motion_and_lens_language", "voiceover_and_dialogue_direction",
            "soundscape_and_music_rights_review", "brand_identity_and_art_direction",
            "social_first_formats_and_platform_adaptation", "thumbnail_and_key_art_direction",
            "asset_provenance_and_licensing", "creative_review_and_version_control",
        ],
        "quality_gates": [
            "Every deliverable traces back to an approved creative brief.",
            "Character, wardrobe, environment and visual continuity are tracked across shots.",
            "Generated assets are labeled as generated and retain source/provenance metadata.",
            "No image, video, voice or GPU job starts without an explicit user request.",
            "Final delivery is not marked complete until the output file is verified.",
        ],
    },
    "senior_video_editor": {
        "level_target": "senior craft benchmark; not a claim of human experience",
        "skills": [
            "brief_and_audience_analysis", "story_arc_and_emotional_pacing",
            "hook_context_progression_payoff", "selects_and_performance_review",
            "continuity_screen_direction_eyelines", "match_action_reaction_cuts",
            "jump_cuts_montage_j_cuts_l_cuts", "multicam_sync_and_angle_selection",
            "frame_accurate_trim_split_ripple_roll_slip", "multitrack_timeline_and_track_roles",
            "proxy_and_offline_online_workflows", "speed_ramps_and_retiming",
            "captions_subtitles_and_accessibility", "social_platform_reframing",
            "client_notes_versioning_and_revisions", "project_archive_and_handoff",
            "edit_decision_list_and_change_rationale",
        ],
        "quality_gates": [
            "Every cut has a story, continuity, rhythm or information reason.",
            "Dialogue meaning and factual context are preserved.",
            "Timeline is frame-based, reversible and versioned.",
            "Captions are accurate, readable and inside safe areas.",
        ],
    },
    "senior_vfx_artist": {
        "level_target": "senior craft benchmark; not a claim of human experience",
        "skills": [
            "plate_assessment_and_breakdown", "roto_splines_and_mattes",
            "edge_refinement_and_spill_suppression", "planar_tracking_and_camera_matchmove",
            "stabilization_and_reprojection", "clean_plate_and_paint_fix",
            "chroma_key_and_luma_key", "screen_replacement_and_corner_pin",
            "2d_3d_element_integration", "depth_order_and_foreground_occlusion",
            "contact_shadows_reflections_and_light_wrap", "motion_blur_and_depth_of_field_match",
            "grain_lens_distortion_and_color_match", "particles_and_atmospherics",
            "procedural_animation_and_expressions", "temporal_flicker_and_track_drift_qa",
            "render_passes_and_compositing_graphs",
        ],
        "quality_gates": [
            "Track, matte and composite remain stable through the entire shot.",
            "Perspective, scale, lighting, blur, grain and color match the plate.",
            "Foreground occlusion and contact cues are physically plausible.",
            "Fallback to a simpler effect when source evidence is insufficient.",
        ],
    },
    "senior_ai_developer": {
        "level_target": "senior engineering benchmark; not a claim of human experience",
        "skills": [
            "problem_decomposition_and_acceptance_criteria", "agent_state_machines",
            "planner_executor_verifier_separation", "typed_tool_contracts_and_schema_validation",
            "model_routing_and_inference_adapters", "retrieval_augmented_generation",
            "memory_isolation_consent_retention_and_deletion", "multimodal_audio_video_vision",
            "prompt_injection_and_untrusted_input_defense", "policy_gateway_and_least_privilege",
            "cancellation_timeouts_retries_and_idempotency", "checkpointing_and_crash_recovery",
            "observability_tracing_and_redacted_logging", "latency_memory_battery_and_cost_budgets",
            "evaluation_datasets_and_regression_benchmarks", "offline_degraded_modes_and_fallbacks",
            "privacy_security_and_threat_modeling", "accessibility_and_human_confirmation",
            "CI_quality_gates_and_release_provenance", "incident_analysis_and_root_cause",
        ],
        "quality_gates": [
            "No model output is treated as trusted executable code or shell input.",
            "Actions require policy checks, bounded scope and postcondition verification.",
            "Retries are bounded and safe against duplicate side effects.",
            "Memory is user-isolated, consent-aware and controllable.",
            "Every capability has tests, telemetry and an explicit failure state.",
        ],
    },
}


def get_professional_skill_catalog() -> dict:
    """Return a defensive copy suitable for planner/tool output."""
    return {
        role: {
            "level_target": data["level_target"],
            "skills": list(data["skills"]),
            "quality_gates": list(data["quality_gates"]),
        }
        for role, data in SKILL_TRACKS.items()
    }
