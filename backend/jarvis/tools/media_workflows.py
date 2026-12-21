"""Validated, non-destructive media workflow manifests for audio, VFX and rendering.

These builders never execute FFmpeg, launch GPU work, upload media, or publish outputs.
They create bounded manifests for an explicitly configured executor to consume.
"""
from __future__ import annotations

from collections import defaultdict, deque
import re

AUDIO_ROLES = {"dialogue", "music", "sfx", "ambience", "voiceover"}
VFX_NODE_TYPES = {
    "source", "mask", "feather", "track_2d", "planar_track", "chroma_key",
    "background_remove", "clean_plate", "transform", "color_correct",
    "light_wrap", "grain_match", "composite", "output",
}
EXPORT_PROFILES = {
    "draft_720p": {"max_width": 1280, "max_height": 720, "max_fps": 30, "max_bitrate_mbps": 8},
    "social_1080p": {"max_width": 1920, "max_height": 1080, "max_fps": 60, "max_bitrate_mbps": 24},
    "master_4k": {"max_width": 3840, "max_height": 2160, "max_fps": 60, "max_bitrate_mbps": 80},
}


def build_audio_mix_plan(tracks: list[dict], *, target_lufs: float = -14.0, true_peak_db: float = -1.0) -> dict:
    if not isinstance(tracks, list) or not tracks or len(tracks) > 32:
        raise ValueError("Provide 1–32 audio tracks.")
    if not -24.0 <= float(target_lufs) <= -9.0:
        raise ValueError("target_lufs must be between -24 and -9 LUFS.")
    if not -3.0 <= float(true_peak_db) <= 0.0:
        raise ValueError("true_peak_db must be between -3 and 0 dBTP.")
    seen: set[str] = set()
    normalized = []
    for raw in tracks:
        if not isinstance(raw, dict):
            raise ValueError("Each audio track must be an object.")
        track_id = str(raw.get("id", ""))
        role = str(raw.get("role", ""))
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,64}", track_id) or track_id in seen:
            raise ValueError("Audio track IDs must be unique and use letters, digits, _ or -.")
        if role not in AUDIO_ROLES:
            raise ValueError(f"Unsupported audio role for track {track_id}.")
        gain = float(raw.get("gain_db", 0.0))
        fade_in = float(raw.get("fade_in_ms", 0.0))
        fade_out = float(raw.get("fade_out_ms", 0.0))
        if not -60.0 <= gain <= 12.0 or not 0 <= fade_in <= 30000 or not 0 <= fade_out <= 30000:
            raise ValueError(f"Track {track_id} has gain or fade values outside safe bounds.")
        normalized.append({"id": track_id, "role": role, "gain_db": gain,
                           "fade_in_ms": fade_in, "fade_out_ms": fade_out,
                           "mute": bool(raw.get("mute", False)), "solo": bool(raw.get("solo", False))})
        seen.add(track_id)
    dialogue_ids = [t["id"] for t in normalized if t["role"] in {"dialogue", "voiceover"}]
    music_ids = [t["id"] for t in normalized if t["role"] == "music"]
    return {
        "status": "validated_plan", "version": 1, "tracks": normalized,
        "ducking": {"enabled": bool(dialogue_ids and music_ids), "key_tracks": dialogue_ids,
                    "target_tracks": music_ids, "attenuation_db": 8.0,
                    "attack_ms": 120, "release_ms": 650},
        "loudness": {"integrated_target_lufs": float(target_lufs),
                     "true_peak_ceiling_dbtp": float(true_peak_db),
                     "measurement_required": True, "limiting": "ceiling_only_no_auto_normalize_without_review"},
        "quality_gates": ["no_clipping", "true_peak_within_ceiling", "dialogue_intelligibility",
                          "phase_compatibility", "audio_video_sync", "fade_boundary_review"],
        "execution": "manifest_only_no_audio_render_started",
    }


def build_vfx_graph(nodes: list[dict], *, source_duration_ms: int) -> dict:
    if not isinstance(nodes, list) or not 2 <= len(nodes) <= 64:
        raise ValueError("A VFX graph requires 2–64 nodes.")
    if not 1 <= int(source_duration_ms) <= 3_600_000:
        raise ValueError("source_duration_ms must be between 1 ms and 1 hour.")
    by_id: dict[str, dict] = {}
    indegree: dict[str, int] = {}
    children: dict[str, list[str]] = defaultdict(list)
    normalized = []
    for raw in nodes:
        if not isinstance(raw, dict):
            raise ValueError("Each VFX node must be an object.")
        node_id, kind = str(raw.get("id", "")), str(raw.get("type", ""))
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,64}", node_id) or node_id in by_id:
            raise ValueError("VFX node IDs must be unique and use letters, digits, _ or -.")
        if kind not in VFX_NODE_TYPES:
            raise ValueError(f"Unsupported VFX node type: {kind}.")
        inputs = raw.get("inputs", [])
        if not isinstance(inputs, list) or len(inputs) > 8 or any(not isinstance(x, str) for x in inputs):
            raise ValueError(f"Invalid inputs for VFX node {node_id}.")
        node = {"id": node_id, "type": kind, "inputs": list(inputs),
                "parameters": raw.get("parameters", {}) if isinstance(raw.get("parameters", {}), dict) else {}}
        by_id[node_id] = node
        indegree[node_id] = len(inputs)
        normalized.append(node)
    for node in normalized:
        for parent in node["inputs"]:
            if parent not in by_id:
                raise ValueError(f"VFX node {node['id']} references missing input {parent}.")
            children[parent].append(node["id"])
    queue = deque(node_id for node_id, degree in indegree.items() if degree == 0)
    ordered = []
    while queue:
        current = queue.popleft()
        ordered.append(current)
        for child in children[current]:
            indegree[child] -= 1
            if indegree[child] == 0:
                queue.append(child)
    if len(ordered) != len(normalized):
        raise ValueError("VFX graph contains a cycle.")
    if not any(n["type"] == "source" for n in normalized) or not any(n["type"] == "output" for n in normalized):
        raise ValueError("VFX graph must contain source and output nodes.")
    return {"status": "validated_graph", "version": 1, "nodes": normalized,
            "execution_order": ordered, "source_duration_ms": int(source_duration_ms),
            "review_gates": ["mask_edges_and_feather", "tracking_drift_and_occlusion",
                             "key_spill_and_hair_edges", "clean_plate_artifacts", "light_wrap_and_grain",
                             "temporal_flicker", "full_sequence_playback"],
            "execution": "graph_manifest_only_no_render_started"}


def validate_render_request(profile: str, *, width: int, height: int, fps: float,
                            bitrate_mbps: float, duration_ms: int, source_count: int = 1) -> dict:
    limits = EXPORT_PROFILES.get(profile)
    if limits is None:
        raise ValueError("Unknown export profile.")
    values = (int(width), int(height), float(fps), float(bitrate_mbps), int(duration_ms), int(source_count))
    w, h, frame_rate, bitrate, duration, count = values
    # Profiles describe the long and short edges, so portrait and landscape
    # exports share the same resolution tier (e.g. 1080x1920 and 1920x1080).
    long_edge, short_edge = max(w, h), min(w, h)
    if w < 1 or h < 1 or long_edge > limits["max_width"] or short_edge > limits["max_height"]:
        raise ValueError("Output dimensions exceed the selected profile.")
    if frame_rate <= 0 or frame_rate > limits["max_fps"] or bitrate <= 0 or bitrate > limits["max_bitrate_mbps"]:
        raise ValueError("Frame rate or bitrate exceeds the selected profile.")
    if not 1 <= duration <= 3_600_000 or not 1 <= count <= 128:
        raise ValueError("Duration or source count exceeds render-worker limits.")
    return {"status": "validated_request", "profile": profile,
            "output": {"width": w, "height": h, "fps": frame_rate, "bitrate_mbps": bitrate},
            "limits": limits, "duration_ms": duration, "source_count": count,
            "resource_policy": {"max_duration_ms": 3_600_000, "max_sources": 128,
                                "requires_worker_isolation": True, "requires_disk_quota": True,
                                "requires_job_timeout": True},
            "execution": "validation_only_no_render_job_submitted",
            "confirmation_required": True}
