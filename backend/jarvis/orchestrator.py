from __future__ import annotations

from dataclasses import asdict
import os

from jarvis.core import BrainDB, plan, authorize
from jarvis.core.router import ModelRouter
from jarvis.core.cloudflare_inference import CloudflareWorkersAI, CloudflareInferenceError, DEFAULT_MODEL
from jarvis.core.selfcheck import run_with_self_check
from jarvis.core.context import build_context_prompt
from jarvis.tools.registry import ToolRegistry
from jarvis.tools.code_workflow import CodeWorkflowPlanner
from jarvis.tools.editing_director import build_editing_plan, is_editing_request
from jarvis.tools.media_toolchain import inspect_media_toolchain, route_media_task
from jarvis.tools.creator_director import build_creator_plan, is_creator_request
from jarvis.tools.phone_control_director import build_phone_control_plan, is_phone_control_request
from jarvis.tools.comfyui_adapter import ComfyUIAdapter
from jarvis.tools.media_workflows import build_audio_mix_plan, build_vfx_graph, validate_render_request


class BrainOrchestrator:
    """Single entry point for the assistant's specialist brains.

    Specialist planners return typed plans only. Model inference, Android actions,
    media rendering and GPU generation are executed by their dedicated adapters;
    a plan is never reported as a completed external action.
    """

    def __init__(self, db: BrainDB):
        self.db = db
        self.router = ModelRouter(
            cloudflare_model=DEFAULT_MODEL if (os.getenv("CLOUDFLARE_ACCOUNT_ID") and os.getenv("CLOUDFLARE_API_TOKEN")) else None,
        )
        self.tools = ToolRegistry(consent_checker=self.db.authorize_plugin)
        self.inference = CloudflareWorkersAI()
        self.comfyui = ComfyUIAdapter()
        self.tools.register("plan", lambda uid, payload: plan(str(payload["goal"])), "Create a safe task plan")
        self.tools.register(
            "creator_director",
            lambda uid, payload: build_creator_plan(str(payload.get("brief") or payload.get("goal") or "")),
            "Create a professional creator production plan",
        )
        self.tools.register(
            "editing_director",
            lambda uid, payload: build_editing_plan(str(payload.get("brief") or payload.get("goal") or "")),
            "Create a professional non-destructive editing and VFX plan",
        )
        self.tools.register(
            "phone_control_director",
            lambda uid, payload: build_phone_control_plan(str(payload.get("prompt") or payload.get("goal") or "")),
            "Create a bounded Android action plan for the verified Accessibility executor",
        )
        self.tools.register(
            "media_capabilities",
            lambda uid, payload: inspect_media_toolchain(),
            "Inspect installed media engines without starting rendering",
        )
        self.tools.register(
            "audio_mix_planner",
            lambda uid, payload: build_audio_mix_plan(payload.get("tracks", []), target_lufs=payload.get("target_lufs", -14.0), true_peak_db=payload.get("true_peak_db", -1.0)),
            "Validate a bounded multitrack audio mix manifest; does not render audio",
        )
        self.tools.register(
            "vfx_graph_builder",
            lambda uid, payload: build_vfx_graph(payload.get("nodes", []), source_duration_ms=payload.get("source_duration_ms", 0)),
            "Validate a non-destructive VFX node graph; does not launch rendering",
        )
        self.tools.register(
            "render_request_validator",
            lambda uid, payload: validate_render_request(str(payload.get("profile", "")), width=payload.get("width", 0), height=payload.get("height", 0), fps=payload.get("fps", 0), bitrate_mbps=payload.get("bitrate_mbps", 0), duration_ms=payload.get("duration_ms", 0), source_count=payload.get("source_count", 1)),
            "Validate bounded render resource limits without submitting a render job",
        )
        self.tools.register(
            "media_route",
            lambda uid, payload: route_media_task(str(payload.get("task") or ""), inspect_media_toolchain()),
            "Select an available media engine without launching a job",
        )

    def capabilities(self) -> dict:
        media = inspect_media_toolchain()
        return {
            "status": "ok",
            "orchestrator": "unified_specialist_router",
            "brains": {
                "general": {"planner": "available", "model_inference": "ready" if self.inference.configured else "credentials_required", "provider": "cloudflare_workers_ai", "model": self.inference.model},
                "memory": {
                    "storage": "sqlite_user_scoped",
                    "consent": "explicit_opt_in_default_off",
                    "export_restore": "versioned_json_user_scoped_idempotent_restore",
                    "retrieval": "available",
                    "model_context": "bounded_and_untrusted",
                    "deletion": "user_scoped",
                    "export": "available",
                    "retention_policy": "latest_200_per_user",
                },
                "knowledge": {
                    "retrieval": "keyword_search_available",
                    "model_context": "bounded_and_untrusted",
                    "provenance_fields": ["source", "title", "license", "content_sha256", "approved_at"],
                    "staging_and_user_approval": "available_user_scoped_pending_approval",
                },
                "creator": {"planner": "available", "generation": "ready_for_explicit_workflow" if self.comfyui.configured else "gpu_endpoint_required"},
                "editing": {
                    "planner": "available",
                    "rendering": "android_media3_in_app",
                    "export_confirmation": "required",
                    "server_render_worker": "not_configured; Android Media3 render runs in a dedicated :render process with WorkManager recovery",
                    "audio_mix_manifest": "available_validation_only",
                    "vfx_graph_manifest": "android_executable_color_transform_nodes; server manifest validation only",
                    "render_job_validation": "available_no_worker_submission",
                },
                "coding": {
                    "workflow_planner": "branch_safe_provenance_aware_plan_only",
                    "repository_execution": "not_connected_in_this_build",
                },
                "plugins": {
                    "user_scoped_consent": "available_explicit_scope_and_expiry",
                    "audit": "available_allow_and_deny_events_per_user",
                    "tool_gate": "fail_closed_when_required_scope_is_missing",
                    "external_adapters": "not_registered_in_this_build",
                },
                "phone_control": {
                    "planner": "available",
                    "execution": "client_side_android_accessibility_executor",
                    "requires_accessibility_service": True,
                    "real_device_verification": "pending",
                },
                "recovery": {"self_check": "available", "device_recovery": "device_verification_required"},
            },
            "model_route": asdict(self.router.choose("interactive assistant request")),
            "media_toolchain": media,
            "creator_execution": {"engine": "comfyui", "configured": self.comfyui.configured, "starts_jobs_only_on_explicit_submit": True},
            "execution_policy": "Plans are not completed actions; each executor must verify its own postconditions.",
        }

    def ask(self, user_id: int, prompt: str):
        if not isinstance(user_id, int) or user_id < 1:
            raise ValueError("authenticated user id is required")
        if not isinstance(prompt, str) or not prompt.strip() or len(prompt) > 8000:
            raise ValueError("prompt must be non-empty text up to 8000 characters")

        # The pipeline is deliberately ordered: classify intent, prepare a pure plan,
        # apply policy, retrieve consented context, choose the pinned model route,
        # then construct specialist tool plans. No planner performs external actions.
        intent = {
            "creator": is_creator_request(prompt),
            "editing": is_editing_request(prompt),
            "phone_control": is_phone_control_request(prompt),
        }
        task_plan = plan(prompt)
        allowed, reason = authorize(prompt)
        if not allowed:
            self.db.log_action(user_id, prompt, "blocked: " + reason)
            return {
                "status": "blocked", "answer": reason, "plan": None,
                "editing_plan": None, "creator_plan": None, "phone_control_plan": None,
                "media_capabilities": None, "media_route": None, "sources": [],
                "route": {"provider": "none", "model": "none"},
                "intent": intent, "pipeline": ["intent", "plan", "policy_blocked"],
                "specialist_dispatch": {"creator": False, "editing": False, "phone_control": False},
            }

        memories = self.db.recall(user_id) if self.db.memory_consent_enabled(user_id) else []
        sources = self.db.search_knowledge(prompt, user_id)
        route = self.router.choose("general assistant request")

        editing_plan = build_editing_plan(prompt) if intent["editing"] else None
        creator_plan = build_creator_plan(prompt) if intent["creator"] else None
        phone_control_plan = build_phone_control_plan(prompt) if intent["phone_control"] else None
        media_capabilities = inspect_media_toolchain() if intent["editing"] or intent["creator"] else None
        media_route = route_media_task(prompt, media_capabilities) if media_capabilities and intent["editing"] else None

        if route.provider == "none":
            answer = (
                "JARVIS planners are available, but no language model is configured. "
                "The request was organized into safe specialist plans; no model-generated answer was produced."
            )
            status = "model_unavailable"
        elif route.provider == "cloudflare_workers_ai" and self.inference.configured:
            try:
                contextual_prompt = build_context_prompt(prompt, memories, sources)
                answer = self.inference.ask(contextual_prompt)
                status = "ok"
            except CloudflareInferenceError as error:
                answer = str(error)
                status = "model_inference_failed"
        else:
            answer = f"Model route {route.provider}/{route.model} is configured, but its inference credentials or adapter are unavailable."
            status = "model_adapter_unavailable"

        check = run_with_self_check(
            lambda: answer,
            lambda value: isinstance(value, str) and bool(value.strip()),
            retries=1,
        )
        self.db.log_action(user_id, prompt, status)
        return {
            "status": status if check.success else "self_check_failed",
            "answer": check.value if check.success else "The response did not pass verification.",
            "plan": task_plan,
            "editing_plan": editing_plan,
            "creator_plan": creator_plan,
            "phone_control_plan": phone_control_plan,
            "media_capabilities": media_capabilities,
            "media_route": media_route,
            "sources": sources,
            "memory_context": [{"kind": m["kind"], "content": m["content"]} for m in memories[:10]],
            "route": asdict(route),
            "self_check": {"success": check.success, "attempts": check.attempts, "errors": check.errors},
            "intent": intent,
            "pipeline": ["intent", "plan", "policy", "memory", "model_routing", "tools"],
            "specialist_dispatch": intent,
        }
