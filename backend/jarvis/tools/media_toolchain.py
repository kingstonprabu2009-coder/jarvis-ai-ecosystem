"""Capability discovery and safe routing for JARVIS creative media engines.

Heavy renderers are separate services/processes; they are never bundled into the Android APK.
This module only discovers configured tools and returns a route. It does not launch GPU work.
"""
from __future__ import annotations

import os
import shutil
import urllib.error
import urllib.request
from dataclasses import asdict, dataclass
from typing import Callable
from urllib.parse import urlparse


@dataclass(frozen=True)
class MediaTool:
    name: str
    available: bool
    mode: str
    license: str
    purpose: str
    detail: str


def _http_ready(base_url: str, opener: Callable = urllib.request.urlopen) -> tuple[bool, str]:
    value = base_url.strip().rstrip("/")
    parsed = urlparse(value)
    if parsed.scheme not in {"http", "https"} or not parsed.netloc or parsed.username or parsed.password:
        return False, "Set a valid server-side JARVIS_COMFYUI_URL."
    request = urllib.request.Request(value + "/system_stats", headers={"Accept": "application/json"})
    try:
        with opener(request, timeout=1.5) as response:
            if response.status != 200:
                return False, f"ComfyUI health endpoint returned HTTP {response.status}."
            return True, "ComfyUI system_stats endpoint responded."
    except (OSError, TimeoutError, urllib.error.URLError) as error:
        return False, f"ComfyUI is not reachable: {type(error).__name__}."


def inspect_media_toolchain(
    environ: dict[str, str] | None = None,
    which: Callable[[str], str | None] = shutil.which,
    opener: Callable = urllib.request.urlopen,
) -> dict:
    """Return a truthful capability report; unavailable tools are never implied to be installed."""
    env = os.environ if environ is None else environ
    ffmpeg = which(env.get("JARVIS_FFMPEG_BIN", "ffmpeg"))
    ffprobe = which(env.get("JARVIS_FFPROBE_BIN", "ffprobe"))
    node = which(env.get("JARVIS_NODE_BIN", "node"))
    hyperframes_cli = which(env.get("JARVIS_HYPERFRAMES_BIN", "hyperframes"))
    blender = which(env.get("JARVIS_BLENDER_BIN", "blender"))
    comfy_url = env.get("JARVIS_COMFYUI_URL", "").strip()

    comfy_ready, comfy_detail = _http_ready(comfy_url, opener) if comfy_url else (
        False, "JARVIS_COMFYUI_URL is not configured."
    )
    hyperframes_ready = bool(node and hyperframes_cli and ffmpeg)
    tools = [
        MediaTool("android_media3", True, "in_app", "AndroidX Media3; review dependency notices",
                  "Native Android trim, composition, preview and export",
                  "Existing app integration; capability depends on device codecs."),
        MediaTool("ffmpeg", bool(ffmpeg and ffprobe), "server_or_local_binary", "LGPL 2.1+ by default; optional GPL components",
                  "Deterministic transcode, filters, audio, mux and validation",
                  "ffmpeg and ffprobe " + ("detected." if ffmpeg and ffprobe else "not both detected.")),
        MediaTool("hyperframes", hyperframes_ready, "separate_node_renderer", "Apache-2.0",
                  "HTML/CSS/JS agent-authored motion graphics and deterministic MP4 rendering",
                  "Requires Node.js, HyperFrames CLI and FFmpeg."),
        MediaTool("comfyui", comfy_ready, "separate_gpu_service", "GPL-3.0",
                  "Optional AI image/video generation and complex visual workflows",
                  comfy_detail + " GPU jobs remain off until explicitly requested."),
        MediaTool("blender", bool(blender), "separate_3d_renderer", "GPL-2.0-or-later",
                  "3D scenes, animation, camera, lighting and render passes",
                  "Blender " + ("binary detected." if blender else "binary not detected.")),
        MediaTool("remotion", False, "not_selected", "Proprietary Remotion License",
                  "Alternative React-based video renderer",
                  "Not enabled: overlaps HyperFrames; licensing and deployment need a separate decision."),
        MediaTool("ltx", False, "excluded", "Not applicable",
                  "Excluded by user request",
                  "LTX is intentionally disabled and must not be installed or routed."),
    ]
    return {
        "status": "ok",
        "execution_policy": "No renderer is launched by capability discovery.",
        "gpu_policy": "GPU generation starts only after an explicit user generation request.",
        "native_execution": {
            "engine": "android_media3",
            "available_in_android_app": True,
            "operations": ["timeline_composition", "preview", "video_export", "output_verification"],
            "execution_boundary": "on_device_media3_transformer",
            "device_validation": "required_before_claiming_real_device_pass",
        },
        "tools": [asdict(tool) for tool in tools],
    }


def route_media_task(task: str, capabilities: dict) -> dict:
    """Select only a known engine; never execute a command or start a generation job."""
    key = " ".join(task.lower().replace("_", " ").split())
    rows = {item["name"]: item for item in capabilities.get("tools", [])}

    def available(name: str) -> bool:
        return bool(rows.get(name, {}).get("available"))

    if any(word in key for word in ("image to video", "ai video", "ai vfx", "generate video", "video generation")):
        if available("comfyui"):
            return {"status": "ready_to_configure", "engine": "comfyui", "requires_explicit_generation": True}
        return {"status": "unavailable", "engine": None, "reason": "ComfyUI GPU service is not configured or reachable."}
    if any(word in key for word in ("3d", "blender", "camera animation", "3d hologram")):
        if available("blender"):
            return {"status": "ready_to_configure", "engine": "blender", "requires_explicit_generation": False}
        return {"status": "unavailable", "engine": None, "reason": "Blender is not installed on the render worker."}
    if any(word in key for word in ("motion graphic", "animated title", "html video", "kinetic typography")):
        if available("hyperframes"):
            return {"status": "ready_to_configure", "engine": "hyperframes", "requires_explicit_generation": False}
        return {"status": "fallback", "engine": "android_media3", "reason": "HyperFrames is unavailable; use existing native motion graphics."}
    if any(word in key for word in ("server ffmpeg", "ffmpeg render", "server transcode", "remote transcode")):
        if available("ffmpeg"):
            return {"status": "ready_to_configure", "engine": "ffmpeg", "execution_scope": "server", "requires_explicit_export_confirmation": True}
        return {"status": "unavailable", "engine": None, "reason": "The requested server-side FFmpeg worker is unavailable; the request was not silently moved to the phone."}
    if any(word in key for word in ("trim", "cut", "split", "merge", "subtitle", "caption", "audio", "export", "speed", "transition", "color grade", "reorder")):
        if available("android_media3"):
            return {
                "status": "native_ready",
                "engine": "android_media3",
                "execution_scope": "on_device",
                "requires_explicit_export_confirmation": True,
                "reason": "Run the edit in the Android timeline; server FFmpeg is not selected for ordinary phone editing.",
            }
        if available("ffmpeg"):
            return {"status": "ready_to_configure", "engine": "ffmpeg", "execution_scope": "server", "requires_explicit_export_confirmation": True}
        return {"status": "unavailable", "engine": None, "reason": "Neither the Android Media3 editor nor a configured FFmpeg worker is available."}
    if available("android_media3"):
        return {
            "status": "native_ready",
            "engine": "android_media3",
            "requires_explicit_export_confirmation": True,
            "reason": "Use the integrated Android timeline and Media3 Transformer; export remains user-confirmed.",
        }
    return {"status": "needs_task_type", "engine": None, "reason": "Choose a supported media task category."}
