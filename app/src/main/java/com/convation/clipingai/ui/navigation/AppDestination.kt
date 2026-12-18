package com.convation.clipingai.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.vector.ImageVector

enum class AppDestination(
    val route: String,
    val label: String,
    val shortLabel: String,
    val icon: ImageVector,
    val showInBottomBar: Boolean
) {
    HOME(
        route = "home",
        label = "Home",
        shortLabel = "Home",
        icon = Icons.Outlined.Home,
        showInBottomBar = true
    ),
    CLIPPER(
        route = "clipper",
        label = "AI Clipper",
        shortLabel = "Clipper",
        icon = Icons.Outlined.AutoAwesome,
        showInBottomBar = true
    ),
    YOUTUBE_CLIPPER(
        route = "youtube_clipper",
        label = "YouTube Clipper",
        shortLabel = "YouTube",
        icon = Icons.Outlined.SmartDisplay,
        showInBottomBar = false
    ),
    YOUTUBE_LIVE(
        route = "youtube_live",
        label = "YouTube Live Clipper",
        shortLabel = "YT Live",
        icon = Icons.Outlined.Sensors,
        showInBottomBar = false
    ),
    MOMENT_FINDER(
        route = "moment_finder",
        label = "Moment Finder",
        shortLabel = "Finder",
        icon = Icons.Outlined.Tune,
        showInBottomBar = true
    ),
    EDITOR(
        route = "editor",
        label = "Editor",
        shortLabel = "Editor",
        icon = Icons.Outlined.ContentCut,
        showInBottomBar = true
    ),
    PROJECTS(
        route = "projects",
        label = "My Projects",
        shortLabel = "Projects",
        icon = Icons.Outlined.Folder,
        showInBottomBar = true
    ),
    MODELS(
        route = "models",
        label = "AI Models",
        shortLabel = "Models",
        icon = Icons.Outlined.Memory,
        showInBottomBar = false
    ),
    SETTINGS(
        route = "settings",
        label = "Settings",
        shortLabel = "Settings",
        icon = Icons.Outlined.Settings,
        showInBottomBar = false
    );

    companion object {
        val bottomBarItems: List<AppDestination> = entries.filter { it.showInBottomBar }
    }
}
