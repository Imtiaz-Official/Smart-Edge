package com.imi.smartedge.sidebar.panel

/**
 * Represents an item that can be placed in the side panel or app drawer.
 * Can be a standard App, a specific Activity, a Shortcut, a Folder, or a Tool.
 */
data class AppInfo(
    val packageName: String,
    val appName: String,
    var isInPanel: Boolean = false,
    val type: Type = Type.APP,
    val intentUri: String? = null,
    val activityName: String? = null,
    val subItems: List<String>? = null, // identifiers for items inside a folder
    val appearanceKey: String? = null, // Forces redraw when shape/theme changes
    val category: AppCategory = AppCategory.OTHER
) {
    enum class Type {
        APP, ACTIVITY, SHORTCUT, FOLDER, TOOL
    }

    enum class AppCategory {
        ALL, COMMUNICATION, MEDIA, GAMES, TOOLS, OTHER
    }

    /**
     * Unique identifier for this item in preferences.
     * For apps, it's the package name.
     * For activities/shortcuts, it's the intent URI.
     */
    val identifier: String
        get() = intentUri ?: packageName
}
