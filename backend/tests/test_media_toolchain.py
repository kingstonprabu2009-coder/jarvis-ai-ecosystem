from jarvis.tools.media_toolchain import inspect_media_toolchain, route_media_task


def fake_which(name):
    available = {
        "ffmpeg": "/usr/bin/ffmpeg",
        "ffprobe": "/usr/bin/ffprobe",
        "node": "/usr/bin/node",
        "hyperframes": "/usr/bin/hyperframes",
        "blender": "/usr/bin/blender",
    }
    return available.get(name)


def test_reports_available_tools_without_claiming_gpu_generation():
    report = inspect_media_toolchain(environ={"JARVIS_COMFYUI_URL": ""}, which=fake_which)
    by_name = {tool["name"]: tool for tool in report["tools"]}
    assert by_name["ffmpeg"]["available"]
    assert by_name["hyperframes"]["available"]
    assert by_name["blender"]["available"]
    assert not by_name["comfyui"]["available"]
    assert "only after" in report["gpu_policy"]


def test_ltx_is_always_excluded():
    report = inspect_media_toolchain(environ={}, which=fake_which)
    ltx = next(tool for tool in report["tools"] if tool["name"] == "ltx")
    assert ltx["mode"] == "excluded"
    assert not ltx["available"]


def test_motion_graphics_prefers_hyperframes_then_native_fallback():
    ready = inspect_media_toolchain(environ={}, which=fake_which)
    assert route_media_task("animated title", ready)["engine"] == "hyperframes"
    no_hyperframes = inspect_media_toolchain(
        environ={},
        which=lambda name: {"ffmpeg": "/usr/bin/ffmpeg", "ffprobe": "/usr/bin/ffprobe"}.get(name),
    )
    route = route_media_task("motion graphics", no_hyperframes)
    assert route["engine"] == "android_media3"
    assert route["status"] == "fallback"


def test_ai_video_never_falls_back_to_unrelated_renderer():
    report = inspect_media_toolchain(environ={}, which=fake_which)
    route = route_media_task("generate video", report)
    assert route["status"] == "unavailable"
    assert route["engine"] is None


def test_standard_edits_prefer_the_android_native_timeline_even_when_server_ffmpeg_exists():
    report = inspect_media_toolchain(environ={}, which=fake_which)
    route = route_media_task("trim and merge", report)
    assert route["engine"] == "android_media3"
    assert route["execution_scope"] == "on_device"
    assert route["requires_explicit_export_confirmation"] is True
    server_route = route_media_task("server ffmpeg render", report)
    assert server_route["engine"] == "ffmpeg"
    assert server_route["execution_scope"] == "server"
    no_ffmpeg = inspect_media_toolchain(environ={}, which=lambda _: None)
    assert route_media_task("trim video", no_ffmpeg)["engine"] == "android_media3"


def test_generic_editing_routes_to_integrated_android_media3_pipeline():
    report = inspect_media_toolchain(environ={}, which=lambda _: None)
    route = route_media_task("Help me edit this video", report)
    assert route["status"] == "native_ready"
    assert route["engine"] == "android_media3"
    assert route["requires_explicit_export_confirmation"] is True
    native = report["native_execution"]
    assert native["available_in_android_app"] is True
    assert native["execution_boundary"] == "on_device_media3_transformer"


def test_audio_mix_manifest_validates_tracks_and_adds_dialogue_ducking():
    from jarvis.tools.media_workflows import build_audio_mix_plan
    plan = build_audio_mix_plan([
        {"id": "dialogue", "role": "dialogue", "gain_db": 1.5, "fade_in_ms": 100},
        {"id": "music", "role": "music", "gain_db": -6, "fade_out_ms": 800},
        {"id": "impact", "role": "sfx", "gain_db": -2},
    ])
    assert plan["ducking"]["enabled"] is True
    assert plan["ducking"]["target_tracks"] == ["music"]
    assert plan["execution"].endswith("no_audio_render_started")


def test_audio_mix_rejects_duplicate_ids_and_unsafe_gain():
    import pytest
    from jarvis.tools.media_workflows import build_audio_mix_plan
    with pytest.raises(ValueError):
        build_audio_mix_plan([{"id": "x", "role": "music"}, {"id": "x", "role": "sfx"}])
    with pytest.raises(ValueError):
        build_audio_mix_plan([{"id": "x", "role": "music", "gain_db": 99}])


def test_vfx_graph_validates_dependencies_and_rejects_cycles():
    import pytest
    from jarvis.tools.media_workflows import build_vfx_graph
    graph = build_vfx_graph([
        {"id": "src", "type": "source"}, {"id": "matte", "type": "mask", "inputs": ["src"]},
        {"id": "comp", "type": "composite", "inputs": ["src", "matte"]},
        {"id": "out", "type": "output", "inputs": ["comp"]},
    ], source_duration_ms=12000)
    assert graph["execution_order"][0] == "src"
    assert graph["execution"].endswith("no_render_started")
    with pytest.raises(ValueError):
        build_vfx_graph([
            {"id": "src", "type": "source", "inputs": ["out"]},
            {"id": "out", "type": "output", "inputs": ["src"]},
        ], source_duration_ms=1000)


def test_render_request_enforces_profile_limits_and_does_not_submit():
    import pytest
    from jarvis.tools.media_workflows import validate_render_request
    result = validate_render_request("social_1080p", width=1080, height=1920, fps=30,
                                    bitrate_mbps=12, duration_ms=45000, source_count=5)
    assert result["confirmation_required"] is True
    assert "no_render_job_submitted" in result["execution"]
    with pytest.raises(ValueError):
        validate_render_request("draft_720p", width=3840, height=2160, fps=60,
                                bitrate_mbps=40, duration_ms=45000)
