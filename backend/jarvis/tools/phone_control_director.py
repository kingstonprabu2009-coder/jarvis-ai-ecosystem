"""Phone Control Brain: bounded, policy-aware action plans for the Android executor.

This module only describes permitted intent. Android Accessibility remains the
execution boundary and must verify the live window before every action.
"""
from __future__ import annotations

import re

BLOCKED_TERMS = (
    "bank", "banking", "upi", "payment", "transfer money", "withdraw",
    "password", "passcode", "otp", "credential",
)
ACTION_PATTERNS = (
    ("stop", r"\b(stop|cancel|niruthu|niruththu)\b", "stop_current_task", "low", False),
    ("open_app", r"\b(open|launch|open app)\b", "open_named_app", "low", False),
    ("read_screen", r"\b(read screen|what is on screen|screen read)\b", "read_visible_screen", "low", False),
    ("tap", r"\b(tap|click|press)\b", "tap_unique_visible_label", "medium", False),
    ("scroll", r"\b(scroll|swipe)\b", "scroll_visible_content", "low", False),
    ("type", r"\b(type|enter text|write text)\b", "type_into_focused_non_password_field", "medium", False),
    ("back", r"\b(back|go back)\b", "navigate_back", "low", False),
    ("home", r"\b(home|go home)\b", "navigate_home", "low", False),
    ("send", r"\b(send|publish|post|comment)\b", "request_explicit_confirmation", "high", True),
    ("purchase", r"\b(buy|purchase|order|subscribe)\b", "request_explicit_confirmation", "high", True),
    ("delete", r"\b(delete|remove|erase)\b", "request_explicit_confirmation", "high", True),
)

def is_phone_control_request(prompt: str) -> bool:
    value = (prompt or "").lower()
    return any(re.search(pattern, value) for _, pattern, _, _, _ in ACTION_PATTERNS)

def build_phone_control_plan(prompt: str) -> dict:
    value = " ".join((prompt or "").split())
    if not value:
        raise ValueError("prompt must not be empty")
    lowered = value.lower()
    if any(term in lowered for term in BLOCKED_TERMS):
        return {
            "status": "blocked",
            "reason": "Banking, payment, credential and protected-screen automation is disabled.",
            "steps": [],
            "execution_started": False,
        }
    selected = [
        (name, action, risk, confirmation)
        for name, pattern, action, risk, confirmation in ACTION_PATTERNS
        if re.search(pattern, lowered)
    ]
    if not selected:
        return {
            "status": "needs_clarification",
            "reason": "Specify a supported Android action and its visible target.",
            "steps": [],
            "execution_started": False,
        }
    steps = []
    for index, (name, action, risk, confirmation) in enumerate(selected, start=1):
        steps.append({
            "id": index,
            "intent": name,
            "action": action,
            "risk": risk,
            "requires_confirmation": confirmation,
            "status": "awaiting_confirmation" if confirmation else "ready_for_device_executor",
        })
    return {
        "status": "planned",
        "steps": steps,
        "execution_started": False,
        "execution_boundary": "Android Accessibility executor with fresh screen snapshot and postcondition verification",
        "safety": {
            "visible_actions_only": True,
            "fresh_screen_snapshot_required_for_taps": True,
            "stop_cancellable": True,
            "banking_and_credentials_blocked": True,
            "external_or_destructive_actions_require_confirmation": True,
        },
    }
