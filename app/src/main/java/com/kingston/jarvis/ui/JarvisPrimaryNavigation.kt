package com.kingston.jarvis.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Compact, accessible primary navigation for the four core JARVIS workspaces. */
@Composable
internal fun JarvisPrimaryNavigation(
    selectedTab: String,
    onTabSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cyan = Color(0xFF00D9FF)
    val muted = Color(0xFF8AA8BE)
    val destinations = listOf(
        Triple("LIVE", "⌂", "Home"),
        Triple("CHAT", "▤", "Chat"),
        Triple("WORKSPACE", "▦", "Workspace"),
        Triple("SET", "⚙", "Settings"),
    )

    NavigationBar(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "JARVIS primary navigation" },
        containerColor = Color(0xE6091929),
        contentColor = Color.White,
        tonalElevation = 0.dp,
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
    ) {
        destinations.forEach { (route, symbol, description) ->
            val isSelected = selectedTab == route
            NavigationBarItem(
                selected = isSelected,
                onClick = { if (!isSelected) onTabSelected(route) },
                icon = {
                    Text(
                        text = symbol,
                        color = if (isSelected) cyan else muted,
                    )
                },
                label = { Text(description, maxLines = 1) },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = cyan,
                    selectedTextColor = Color.White,
                    indicatorColor = Color(0xFF123B50),
                    unselectedIconColor = muted,
                    unselectedTextColor = muted,
                ),
                modifier = Modifier.semantics {
                    contentDescription = "$description tab"
                    selected = isSelected
                },
            )
        }
    }
}
