package com.kingston.jarvis.agent

/** APK-local allowlist of device tools. A descriptor is metadata, never an authority grant. */
data class AgentToolDescriptor(
    val name: String,
    val capability: String,
    val requiresFreshScreenSnapshot: Boolean = false
)

object AgentToolRegistry {
    private val builtIns = listOf(
        AgentToolDescriptor("device.back", "navigation", true),
        AgentToolDescriptor("device.home", "navigation", true),
        AgentToolDescriptor("device.recents", "navigation", true),
        AgentToolDescriptor("device.scroll_up", "navigation", true),
        AgentToolDescriptor("device.scroll_down", "navigation", true),
        AgentToolDescriptor("device.move_left", "navigation", true),
        AgentToolDescriptor("device.move_right", "navigation", true),
        AgentToolDescriptor("device.move_up", "navigation", true),
        AgentToolDescriptor("device.move_down", "navigation", true),
        AgentToolDescriptor("device.tap", "screen_interaction", true),
        AgentToolDescriptor("device.type_text", "screen_interaction", true),
        AgentToolDescriptor("device.read_screen", "screen_read", true),
        AgentToolDescriptor("device.read_dashboard", "screen_read", true),
        AgentToolDescriptor("device.show_app_dashboard", "screen_read", true),
        AgentToolDescriptor("device.volume_up", "media_control"),
        AgentToolDescriptor("device.volume_down", "media_control"),
        AgentToolDescriptor("device.mute", "media_control"),
        AgentToolDescriptor("device.brightness", "device_setting"),
        AgentToolDescriptor("device.open_app", "app_launch"),
        AgentToolDescriptor("device.open_and_play", "media_control"),
        AgentToolDescriptor("device.play_last", "media_control"),
        AgentToolDescriptor("device.pause_media", "media_control"),
        AgentToolDescriptor("device.search_web", "external_navigation"),
        AgentToolDescriptor("device.search_music", "external_navigation"),
        AgentToolDescriptor("device.search_video", "external_navigation"),
        AgentToolDescriptor("device.stop_scroll", "navigation", true),
        AgentToolDescriptor("device.undo", "local_undo"),
        AgentToolDescriptor("device.clarify", "clarification")
    ).associateBy { it.name }

    fun resolve(name: String): AgentToolDescriptor? = builtIns[name]
    fun all(): List<AgentToolDescriptor> = builtIns.values.sortedBy { it.name }
}
