package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Manages the persistent list of apps pinned to the side panel,
 * and other panel settings, using SharedPreferences.
 */
class PanelPreferences(context: Context) {

    private val appContext = context.applicationContext

    internal val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "side_panel_prefs"
        private const val KEY_PANEL_APPS = "panel_apps"
        private const val KEY_PANEL_SIDE = "panel_side"
        private const val KEY_AUTO_START = "auto_start"
        private const val KEY_SHOW_PILL = "show_pill"
        private const val KEY_HAPTIC_ENABLED = "haptic_enabled"
        private const val KEY_HAPTIC_INTENSITY = "haptic_intensity"
        private const val KEY_HANDLE_AUTO_FADE = "handle_auto_fade"
        private const val KEY_PANEL_OPACITY = "panel_opacity"
        private const val KEY_HANDLE_HEIGHT = "handle_height"
        private const val KEY_HANDLE_WIDTH = "handle_width"
        private const val KEY_HANDLE_OFFSET = "handle_offset"
        private const val KEY_HANDLE_Y_FRACTION = "handle_y_fraction"
        private const val KEY_HANDLE_Y_FRACTION_LANDSCAPE = "handle_y_fraction_landscape"
        private const val KEY_ACCENT_COLOR = "accent_color"
        private const val KEY_USE_CUSTOM_ACCENT = "use_custom_accent"
        internal const val KEY_PANEL_COLUMNS = "panel_columns"
        private const val KEY_UI_THEME = "ui_theme"

        private const val KEY_PANEL_RADIUS = "panel_radius"
        private const val KEY_PANEL_BG_COLOR = "panel_bg_color"
        private const val KEY_USE_CUSTOM_PANEL_BG = "use_custom_panel_bg"
        private const val KEY_HIDE_BG = "hide_bg"
        private const val KEY_SHOW_TOOLS = "show_tools"
        private const val KEY_ICON_SHAPE = "icon_shape"
        private const val KEY_GESTURES_ENABLED = "gestures_enabled"
        private const val KEY_SHOW_IN_LANDSCAPE = "show_in_landscape"
        private const val KEY_THEME_MODE = "theme_mode"

        private const val KEY_PILL_WIDTH = "pill_width"
        private const val KEY_PILL_COLOR = "pill_color"
        private const val KEY_PILL_GRADIENT_ENABLED = "pill_gradient_enabled"
        private const val KEY_PILL_GRADIENT_COLORS = "pill_gradient_colors"
        private const val KEY_PILL_STYLE = "pill_style"
        private const val KEY_TAP_TO_OPEN = "tap_to_open"
        private const val KEY_DOUBLE_TAP_TO_OPEN = "double_tap_to_open"
        private const val KEY_TRIPLE_TAP_TO_OPEN = "triple_tap_to_open"
        private const val KEY_ICON_PACK = "selected_icon_pack"
        private const val KEY_ICON_PACK_LABEL = "selected_icon_pack_label"
        private const val KEY_BLUR_ENABLED = "blur_enabled"
        private const val KEY_BLUR_AMOUNT = "blur_amount"
        private const val KEY_SHOW_LOGS = "show_logs"
        private const val KEY_ANIM_SPEED = "animation_speed"
        private const val KEY_PICKER_ANIM_TYPE = "picker_anim_type"
        private const val KEY_PICKER_GAP = "picker_gap"
        private const val KEY_PICKER_COLUMNS = "picker_columns"
        private const val KEY_SHOW_RECOMMENDED_APPS = "show_recommended_apps"
        private const val KEY_APP_LAUNCH_COUNTS = "app_launch_counts"
        private const val KEY_SHOW_SYS_INFO = "show_sys_info"
        private const val KEY_SHOW_SCREENSHOT_TOOL = "show_screenshot_tool"
        private const val KEY_SHOW_TOOLS_PANEL_BUTTON = "show_tools_panel_button"
        private const val KEY_SHOW_POWER_MENU = "show_power_menu"
        private const val KEY_SHOW_VOLUME_KEYS = "show_volume_keys"
        private const val KEY_SHOW_BRIGHTNESS_KEYS = "show_brightness_keys"
        private const val KEY_SHOW_BOTTOM_ARROW = "show_bottom_arrow"
        private const val KEY_SHOW_APP_NAMES_MASTER = "show_app_names_master"
        private const val KEY_SHOW_APP_NAMES = "show_app_names"
        private const val KEY_SHOW_APP_NAMES_DRAWER = "show_app_names_drawer"
        private const val KEY_AUTO_CLOSE_TIMEOUT = "auto_close_timeout"
        private const val KEY_HOME_BUTTON_STYLE = "home_button_style"
        private const val KEY_FREEFORM_ENABLED = "freeform_enabled"
        private const val KEY_FREEFORM_WINDOW_MODE = "freeform_window_mode"
        private const val KEY_FREEFORM_WINDOWING_MODE_INT = "freeform_windowing_mode_int"
        private const val KEY_USE_SHELL_FOR_FREEFORM = "use_shell_for_freeform"
        private const val KEY_FREEFORM_CUSTOM_W = "freeform_custom_width"
        private const val KEY_FREEFORM_CUSTOM_H = "freeform_custom_height"
        private const val KEY_SCALE_FACTOR = "scale_factor"
        private const val KEY_PANEL_MAX_HEIGHT = "panel_max_height"
        private const val KEY_PICKER_MAX_HEIGHT = "picker_max_height"
        private const val KEY_SHOW_NOTIFICATION_APPS = "show_notification_apps"
        private const val KEY_DRAG_TO_SPLIT = "drag_to_split"
        private const val KEY_REMEMBER_SCROLL = "remember_scroll"
        private const val KEY_AUTO_SHOW_KEYBOARD = "auto_show_keyboard"
        private const val KEY_SIDEBAR_SCROLL = "last_sidebar_scroll"
        private const val KEY_PICKER_SCROLL = "last_picker_scroll"
        private const val KEY_GAME_APPS = "game_apps"
        private const val KEY_AUTO_HIDE_FULLSCREEN = "auto_hide_fullscreen"
        private const val KEY_FULLSCREEN_WHITELIST = "fullscreen_whitelist"
        private const val KEY_DELIBERATE_GESTURE_GAMES = "deliberate_gesture_games"
        private const val KEY_TOOLS_FOLDER_MIGRATED = "tools_folder_migrated"
        private const val KEY_SLIDE_BRIGHTNESS_ENABLED = "slide_brightness_enabled"
        private const val KEY_SLIDE_VOLUME_ENABLED = "slide_volume_enabled"
        private const val KEY_SLIDE_SENSITIVITY = "slide_sensitivity"
        private const val KEY_SWIPE_SENSITIVITY = "swipe_sensitivity"
        private const val KEY_USE_AUTOMATION_FOR_GESTURES = "use_automation_for_gestures"
        private const val KEY_ONLY_ON_HOME = "only_on_home"
        private const val KEY_FAVORITE_APP = "favorite_app_package"
        private const val KEY_NOTCH_GESTURES_ENABLED = "notch_gestures_enabled"
        private const val KEY_NOTCH_TAP_ACTION = "notch_tap_action"
        private const val KEY_NOTCH_DOUBLE_TAP_ACTION = "notch_double_tap_action"
        private const val KEY_NOTCH_TRIPLE_TAP_ACTION = "notch_triple_tap_action"
        private const val KEY_NOTCH_LONG_PRESS_ACTION = "notch_long_press_action"
        private const val KEY_ICON_SHADOW_ENABLED = "icon_shadow_enabled"
        private const val KEY_MONOCHROME_ICONS = "monochrome_icons_enabled"
        private const val KEY_SHOW_ICON_BADGES = "show_icon_badges"
        private const val KEY_WALLPAPER_TINT_GLASS = "wallpaper_tint_glass"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color_enabled"
        private const val KEY_APP_ACCENT_PRESET = "app_accent_preset"
        private const val KEY_APP_ACCENT_CUSTOM = "app_accent_custom_hex"

        private const val KEY_TAP_ACTION = "tap_action"
        private const val KEY_DOUBLE_TAP_ACTION = "double_tap_action"
        private const val KEY_TRIPLE_TAP_ACTION = "triple_tap_action"
        private const val KEY_LONG_PRESS_ACTION = "long_press_action"
        
        private const val DELIMITER = ","

        const val ACTION_NONE = 0
        const val ACTION_OPEN_LAUNCHER = 1
        const val ACTION_SCREENSHOT = 2
        const val ACTION_PREVIOUS_APP = 3
        const val ACTION_BACK = 4
        const val ACTION_HOME = 5
        const val ACTION_RECENTS = 6
        const val ACTION_NOTIFICATIONS = 7
        const val ACTION_QUICK_SETTINGS = 8
        const val ACTION_LOCK_SCREEN = 9
        const val ACTION_POWER_MENU = 10
        const val ACTION_FLASHLIGHT = 11
        const val ACTION_CAMERA = 12
        const val ACTION_AUTO_ROTATION = 13
        const val ACTION_OPEN_FAVORITE_APP = 14
        const val ACTION_MOVE_HANDLE = 15
        const val ACTION_MEDIA_PLAY_PAUSE = 16
        const val ACTION_MEDIA_NEXT = 17
        const val ACTION_MEDIA_PREV = 18
        const val ACTION_DND_TOGGLE = 19

        const val ANIM_TYPE_SLIDE = "slide"
        const val ANIM_TYPE_POPUP = "popup"

        const val SIDE_RIGHT = "right"
        const val SIDE_LEFT = "left"
        const val SIDE_BOTH = "both"

        const val THEME_ORIGIN = "origin"
        const val THEME_HYPEROS = "hyperos"
        const val THEME_REALME = "realme"
        const val THEME_RICH = "rich"

        const val SHAPE_SYSTEM = "system"
        const val SHAPE_CIRCLE = "circle"
        const val SHAPE_SQUIRCLE = "squircle"
        const val SHAPE_SQUARE = "square"
        const val SHAPE_ROUNDED = "rounded"

        const val STYLE_POWER = "power"
        const val STYLE_CLASSIC = "classic"

        // Pill visual styles
        const val PILL_STYLE_ROUNDED = "rounded"
        const val PILL_STYLE_ARC = "arc"

        // Haptic intensity levels (borrowed from QuickBall)
        const val HAPTIC_LIGHT = 0
        const val HAPTIC_MEDIUM = 1
        const val HAPTIC_STRONG = 2

        // Theme modes
        const val MODE_SYSTEM = 0
        const val MODE_LIGHT = 1
        const val MODE_DARK = 2

        // Freeform window size modes
        const val FREEFORM_MODE_STANDARD  = "standard"  // 80% screen, centered
        const val FREEFORM_MODE_PORTRAIT  = "portrait"  // Narrow tall window
        const val FREEFORM_MODE_MAXIMIZED = "maximized" // Full screen freeform
        const val FREEFORM_MODE_CUSTOM    = "custom"    // User-defined width & height %

        // Defaults
        val DEFAULT_SIDE = SIDE_RIGHT
        const val DEFAULT_AUTO_START = true
        const val DEFAULT_SHOW_PILL = true
        const val DEFAULT_HAPTIC = true
        const val DEFAULT_OPACITY = 100
        const val DEFAULT_HANDLE_HEIGHT = 80
        const val DEFAULT_HANDLE_WIDTH = 32
        const val DEFAULT_HANDLE_OFFSET = 0
        const val DEFAULT_ACCENT_COLOR = "#4A9EFF"
        const val DEFAULT_USE_CUSTOM_ACCENT = false
        const val DEFAULT_PANEL_COLS = 1
        const val DEFAULT_THEME = THEME_ORIGIN
        const val DEFAULT_PANEL_RADIUS = 20
        const val DEFAULT_PANEL_BG = "#E61A1C1E"
        const val DEFAULT_USE_CUSTOM_PANEL_BG = false
        const val DEFAULT_PILL_COLOR = "#FFFFFF"
        const val DEFAULT_PILL_GRADIENT_ENABLED = false
        const val DEFAULT_PILL_GRADIENT_COLORS = "#FFFF6D00,#FF1E3A8A"
        const val DEFAULT_HIDE_BG = false
        val DEFAULT_ICON_SHAPE = SHAPE_SQUIRCLE
        const val DEFAULT_GESTURES = true
        const val DEFAULT_SHOW_LANDSCAPE = true
        const val DEFAULT_PILL_WIDTH = 5
        const val DEFAULT_TAP_TO_OPEN = true
        const val DEFAULT_DOUBLE_TAP_TO_OPEN = false
        const val DEFAULT_TRIPLE_TAP_TO_OPEN = false
        const val DEFAULT_ICON_PACK = "none"
        const val DEFAULT_SHOW_LOGS = false
        const val DEFAULT_BLUR_AMOUNT = 15
        const val DEFAULT_ANIM_SPEED = 400
        const val DEFAULT_PICKER_ANIM = ANIM_TYPE_POPUP
        const val DEFAULT_PICKER_GAP = 12
        const val DEFAULT_PICKER_COLUMNS = 3
        const val DEFAULT_SHOW_RECOMMENDED = true
        const val DEFAULT_HOME_BUTTON_STYLE = STYLE_POWER
        const val DEFAULT_THEME_MODE = MODE_SYSTEM
        const val DEFAULT_DYNAMIC_COLOR = false
        const val ACCENT_VIOLET = "violet"
        const val ACCENT_OCEAN = "ocean"
        const val ACCENT_COBALT = "cobalt"
        const val ACCENT_TEAL = "teal"
        const val ACCENT_EMERALD = "emerald"
        const val ACCENT_ORCHID = "orchid"
        const val ACCENT_ROSE = "rose"
        const val ACCENT_AMBER = "amber"
        const val ACCENT_CUSTOM = "custom"
        const val DEFAULT_APP_ACCENT_PRESET = ACCENT_VIOLET
        const val DEFAULT_APP_ACCENT_CUSTOM = "#FF6366F1"
        const val DEFAULT_SHOW_TOOLS = true
        const val DEFAULT_SHOW_TOOLS_PANEL = false
        const val DEFAULT_SLIDE_BRIGHTNESS = true
        const val DEFAULT_SLIDE_VOLUME = true
        const val DEFAULT_SLIDE_SENSITIVITY = 100
        const val DEFAULT_SWIPE_SENSITIVITY = 100
    }

    fun resetUIColors() {
        prefs.edit {
            putString(KEY_ACCENT_COLOR, DEFAULT_ACCENT_COLOR)
            putString(KEY_PANEL_BG_COLOR, DEFAULT_PANEL_BG)
            putBoolean(KEY_USE_CUSTOM_ACCENT, DEFAULT_USE_CUSTOM_ACCENT)
            putBoolean(KEY_USE_CUSTOM_PANEL_BG, DEFAULT_USE_CUSTOM_PANEL_BG)
        }
    }

    /** Exports all settings (except runtime/session keys) to a JSON string. */
    fun exportToJson(): String {
        val obj = org.json.JSONObject()
        obj.put("_version", 1)
        obj.put("_app", "SmartEdge")
        obj.put(GRID_ITEMS, prefs.getString(GRID_ITEMS, "[]"))

        // Strings
        val strings = mapOf(
            KEY_PANEL_APPS to getPanelApps().joinToString(DELIMITER),
            KEY_GAME_APPS to getGameApps().joinToString(DELIMITER),
            KEY_PANEL_SIDE to panelSide,
            KEY_ACCENT_COLOR to accentColor,
            KEY_PANEL_BG_COLOR to panelBackgroundColor,
            KEY_UI_THEME to uiTheme,
            KEY_ICON_SHAPE to iconShape,
            KEY_PILL_COLOR to pillColor,
            KEY_PILL_GRADIENT_COLORS to pillGradientColors,
            KEY_ICON_PACK to selectedIconPack,
            KEY_ICON_PACK_LABEL to iconPackLabel,
            KEY_HOME_BUTTON_STYLE to homeButtonStyle,
            KEY_FREEFORM_WINDOW_MODE to freeformWindowMode,
            KEY_APP_ACCENT_PRESET to appAccentPreset,
            KEY_APP_ACCENT_CUSTOM to appAccentCustomHex
        )
        strings.forEach { (k, v) -> obj.put(k, v) }

        // Ints
        val ints = mapOf(
            KEY_PANEL_OPACITY to panelOpacity,
            KEY_HANDLE_HEIGHT to handleHeight,
            KEY_HANDLE_WIDTH to handleWidth,
            KEY_HANDLE_OFFSET to handleVerticalOffset,
            KEY_PANEL_COLUMNS to panelColumns,
            KEY_PANEL_RADIUS to panelCornerRadius,
            KEY_PILL_WIDTH to pillWidth,
            KEY_BLUR_AMOUNT to blurAmount,
            KEY_ANIM_SPEED to animSpeed,
            KEY_PICKER_GAP to pickerGap,
            KEY_PANEL_MAX_HEIGHT to panelMaxHeight,
            KEY_PICKER_MAX_HEIGHT to pickerMaxHeight,
            KEY_SLIDE_SENSITIVITY to slideSensitivity,
            KEY_SWIPE_SENSITIVITY to swipeSensitivity,
            KEY_AUTO_CLOSE_TIMEOUT to autoCloseTimeout,
            KEY_FREEFORM_WINDOWING_MODE_INT to freeformWindowingModeInt,
            KEY_USE_SHELL_FOR_FREEFORM to if (useShellForFreeform) 1 else 0,
            KEY_FREEFORM_CUSTOM_W to freeformCustomWidth,
            KEY_FREEFORM_CUSTOM_H to freeformCustomHeight,
            KEY_THEME_MODE to themeMode
        )
        ints.forEach { (k, v) -> obj.put(k, v) }
        
        obj.put(KEY_PICKER_ANIM_TYPE, pickerAnimType)

        // Floats
        obj.put(KEY_SCALE_FACTOR, scaleFactor.toDouble())

        // Booleans
        val bools = mapOf(
            KEY_AUTO_START to autoStart,
            KEY_DYNAMIC_COLOR to dynamicColorEnabled,
            KEY_SHOW_PILL to showPill,
            KEY_HAPTIC_ENABLED to hapticEnabled,
            KEY_USE_CUSTOM_ACCENT to useCustomAccent,
            KEY_USE_CUSTOM_PANEL_BG to useCustomPanelBg,
            KEY_HIDE_BG to hideBackground,
            KEY_SHOW_TOOLS to showTools,
            KEY_GESTURES_ENABLED to gesturesEnabled,
            KEY_SHOW_IN_LANDSCAPE to showInLandscape,
            KEY_TAP_TO_OPEN to tapToOpen,
            KEY_DOUBLE_TAP_TO_OPEN to doubleTapToOpen,
            KEY_TRIPLE_TAP_TO_OPEN to tripleTapToOpen,
            KEY_BLUR_ENABLED to blurEnabled,
            KEY_SHOW_LOGS to showLogs,
            KEY_SHOW_SYS_INFO to showSysInfo,
            KEY_SHOW_POWER_MENU to showPowerMenu,
            KEY_SHOW_VOLUME_KEYS to showVolumeKeys,
            KEY_SHOW_BRIGHTNESS_KEYS to showBrightnessKeys,
            KEY_SHOW_SCREENSHOT_TOOL to showScreenshotTool,
            KEY_SHOW_TOOLS_PANEL_BUTTON to showToolsPanelButton,
            KEY_SLIDE_BRIGHTNESS_ENABLED to slideBrightnessEnabled,
            KEY_SLIDE_VOLUME_ENABLED to slideVolumeEnabled,
            KEY_FREEFORM_ENABLED to freeformEnabled,
            KEY_SHOW_NOTIFICATION_APPS to showNotificationApps,
            KEY_SHOW_BOTTOM_ARROW to showBottomArrow,
            KEY_SHOW_APP_NAMES_MASTER to showAppNamesMaster,
            KEY_SHOW_APP_NAMES to showAppNamesSidebar,
            KEY_SHOW_APP_NAMES_DRAWER to showAppNamesDrawerRaw,
            KEY_DRAG_TO_SPLIT to dragToSplit,
            KEY_REMEMBER_SCROLL to rememberScroll,
            KEY_AUTO_SHOW_KEYBOARD to autoShowKeyboard,
            KEY_PILL_GRADIENT_ENABLED to pillGradientEnabled
        )
        bools.forEach { (k, v) -> obj.put(k, v) }

        return obj.toString(2)
    }

    /**
     * Imports settings from a JSON string. Returns true on success, false on parse error.
     * Unknown keys are silently ignored for forward-compatibility.
     */
    fun importFromJson(json: String): Boolean {
        return try {
            val obj = org.json.JSONObject(json)
            prefs.edit {
                if (obj.has(GRID_ITEMS)) putString(GRID_ITEMS, obj.getString(GRID_ITEMS))
                // Strings
                if (obj.has(KEY_PANEL_APPS)) putString(KEY_PANEL_APPS, obj.getString(KEY_PANEL_APPS))
                if (obj.has(KEY_GAME_APPS)) putString(KEY_GAME_APPS, obj.getString(KEY_GAME_APPS))
                if (obj.has(KEY_PANEL_SIDE)) putString(KEY_PANEL_SIDE, obj.getString(KEY_PANEL_SIDE))
                if (obj.has(KEY_ACCENT_COLOR)) putString(KEY_ACCENT_COLOR, obj.getString(KEY_ACCENT_COLOR))
                if (obj.has(KEY_PANEL_BG_COLOR)) putString(KEY_PANEL_BG_COLOR, obj.getString(KEY_PANEL_BG_COLOR))
                if (obj.has(KEY_UI_THEME)) putString(KEY_UI_THEME, obj.getString(KEY_UI_THEME))
                if (obj.has(KEY_ICON_SHAPE)) putString(KEY_ICON_SHAPE, obj.getString(KEY_ICON_SHAPE))
                if (obj.has(KEY_PILL_COLOR)) putString(KEY_PILL_COLOR, obj.getString(KEY_PILL_COLOR))
                if (obj.has(KEY_PILL_GRADIENT_COLORS)) putString(KEY_PILL_GRADIENT_COLORS, obj.getString(KEY_PILL_GRADIENT_COLORS))
                if (obj.has(KEY_ICON_PACK)) putString(KEY_ICON_PACK, obj.getString(KEY_ICON_PACK))
                if (obj.has(KEY_ICON_PACK_LABEL)) putString(KEY_ICON_PACK_LABEL, obj.getString(KEY_ICON_PACK_LABEL))
                if (obj.has(KEY_HOME_BUTTON_STYLE)) putString(KEY_HOME_BUTTON_STYLE, obj.getString(KEY_HOME_BUTTON_STYLE))
                if (obj.has(KEY_FREEFORM_WINDOW_MODE)) putString(KEY_FREEFORM_WINDOW_MODE, obj.getString(KEY_FREEFORM_WINDOW_MODE))
                if (obj.has(KEY_APP_ACCENT_PRESET)) putString(KEY_APP_ACCENT_PRESET, obj.getString(KEY_APP_ACCENT_PRESET))
                if (obj.has(KEY_APP_ACCENT_CUSTOM)) putString(KEY_APP_ACCENT_CUSTOM, obj.getString(KEY_APP_ACCENT_CUSTOM))

                // Ints
                if (obj.has(KEY_PANEL_OPACITY)) putInt(KEY_PANEL_OPACITY, obj.getInt(KEY_PANEL_OPACITY))
                if (obj.has(KEY_HANDLE_HEIGHT)) putInt(KEY_HANDLE_HEIGHT, obj.getInt(KEY_HANDLE_HEIGHT))
                if (obj.has(KEY_HANDLE_WIDTH)) putInt(KEY_HANDLE_WIDTH, obj.getInt(KEY_HANDLE_WIDTH))
                if (obj.has(KEY_HANDLE_OFFSET)) putInt(KEY_HANDLE_OFFSET, obj.getInt(KEY_HANDLE_OFFSET))
                if (obj.has(KEY_PANEL_COLUMNS)) putInt(KEY_PANEL_COLUMNS, obj.getInt(KEY_PANEL_COLUMNS))
                if (obj.has(KEY_PANEL_RADIUS)) putInt(KEY_PANEL_RADIUS, obj.getInt(KEY_PANEL_RADIUS))
                if (obj.has(KEY_PILL_WIDTH)) putInt(KEY_PILL_WIDTH, obj.getInt(KEY_PILL_WIDTH))
                if (obj.has(KEY_BLUR_AMOUNT)) putInt(KEY_BLUR_AMOUNT, obj.getInt(KEY_BLUR_AMOUNT))
                if (obj.has(KEY_ANIM_SPEED)) putInt(KEY_ANIM_SPEED, obj.getInt(KEY_ANIM_SPEED))
                if (obj.has(KEY_PICKER_ANIM_TYPE)) putString(KEY_PICKER_ANIM_TYPE, obj.getString(KEY_PICKER_ANIM_TYPE))
                if (obj.has(KEY_PICKER_GAP)) putInt(KEY_PICKER_GAP, obj.getInt(KEY_PICKER_GAP))
                if (obj.has(KEY_PANEL_MAX_HEIGHT)) putInt(KEY_PANEL_MAX_HEIGHT, obj.getInt(KEY_PANEL_MAX_HEIGHT))
                if (obj.has(KEY_PICKER_MAX_HEIGHT)) putInt(KEY_PICKER_MAX_HEIGHT, obj.getInt(KEY_PICKER_MAX_HEIGHT))
                if (obj.has(KEY_SLIDE_SENSITIVITY)) putInt(KEY_SLIDE_SENSITIVITY, obj.getInt(KEY_SLIDE_SENSITIVITY))
                if (obj.has(KEY_SWIPE_SENSITIVITY)) putInt(KEY_SWIPE_SENSITIVITY, obj.getInt(KEY_SWIPE_SENSITIVITY))
                if (obj.has(KEY_AUTO_CLOSE_TIMEOUT)) putInt(KEY_AUTO_CLOSE_TIMEOUT, obj.getInt(KEY_AUTO_CLOSE_TIMEOUT))
                if (obj.has(KEY_FREEFORM_WINDOWING_MODE_INT)) putInt(KEY_FREEFORM_WINDOWING_MODE_INT, obj.getInt(KEY_FREEFORM_WINDOWING_MODE_INT))
                if (obj.has(KEY_USE_SHELL_FOR_FREEFORM)) putInt(KEY_USE_SHELL_FOR_FREEFORM, obj.getInt(KEY_USE_SHELL_FOR_FREEFORM))
                if (obj.has(KEY_FREEFORM_CUSTOM_W)) putInt(KEY_FREEFORM_CUSTOM_W, obj.getInt(KEY_FREEFORM_CUSTOM_W))
                if (obj.has(KEY_FREEFORM_CUSTOM_H)) putInt(KEY_FREEFORM_CUSTOM_H, obj.getInt(KEY_FREEFORM_CUSTOM_H))
                if (obj.has(KEY_THEME_MODE)) putInt(KEY_THEME_MODE, obj.getInt(KEY_THEME_MODE))

                // Float
                if (obj.has(KEY_SCALE_FACTOR)) putFloat(KEY_SCALE_FACTOR, obj.getDouble(KEY_SCALE_FACTOR).toFloat())

                // Booleans
                if (obj.has(KEY_AUTO_START)) putBoolean(KEY_AUTO_START, obj.getBoolean(KEY_AUTO_START))
                if (obj.has(KEY_SHOW_PILL)) putBoolean(KEY_SHOW_PILL, obj.getBoolean(KEY_SHOW_PILL))
                if (obj.has(KEY_HAPTIC_ENABLED)) putBoolean(KEY_HAPTIC_ENABLED, obj.getBoolean(KEY_HAPTIC_ENABLED))
                if (obj.has(KEY_USE_CUSTOM_ACCENT)) putBoolean(KEY_USE_CUSTOM_ACCENT, obj.getBoolean(KEY_USE_CUSTOM_ACCENT))
                if (obj.has(KEY_USE_CUSTOM_PANEL_BG)) putBoolean(KEY_USE_CUSTOM_PANEL_BG, obj.getBoolean(KEY_USE_CUSTOM_PANEL_BG))
                if (obj.has(KEY_HIDE_BG)) putBoolean(KEY_HIDE_BG, obj.getBoolean(KEY_HIDE_BG))
                if (obj.has(KEY_SHOW_TOOLS)) putBoolean(KEY_SHOW_TOOLS, obj.getBoolean(KEY_SHOW_TOOLS))
                if (obj.has(KEY_GESTURES_ENABLED)) putBoolean(KEY_GESTURES_ENABLED, obj.getBoolean(KEY_GESTURES_ENABLED))
                if (obj.has(KEY_SHOW_IN_LANDSCAPE)) putBoolean(KEY_SHOW_IN_LANDSCAPE, obj.getBoolean(KEY_SHOW_IN_LANDSCAPE))
                if (obj.has(KEY_TAP_TO_OPEN)) putBoolean(KEY_TAP_TO_OPEN, obj.getBoolean(KEY_TAP_TO_OPEN))
                if (obj.has(KEY_DOUBLE_TAP_TO_OPEN)) putBoolean(KEY_DOUBLE_TAP_TO_OPEN, obj.getBoolean(KEY_DOUBLE_TAP_TO_OPEN))
                if (obj.has(KEY_TRIPLE_TAP_TO_OPEN)) putBoolean(KEY_TRIPLE_TAP_TO_OPEN, obj.getBoolean(KEY_TRIPLE_TAP_TO_OPEN))
                if (obj.has(KEY_BLUR_ENABLED)) putBoolean(KEY_BLUR_ENABLED, obj.getBoolean(KEY_BLUR_ENABLED))
                if (obj.has(KEY_SHOW_LOGS)) putBoolean(KEY_SHOW_LOGS, obj.getBoolean(KEY_SHOW_LOGS))
                if (obj.has(KEY_SHOW_SYS_INFO)) putBoolean(KEY_SHOW_SYS_INFO, obj.getBoolean(KEY_SHOW_SYS_INFO))
                if (obj.has(KEY_SHOW_POWER_MENU)) putBoolean(KEY_SHOW_POWER_MENU, obj.getBoolean(KEY_SHOW_POWER_MENU))
                if (obj.has(KEY_SHOW_VOLUME_KEYS)) putBoolean(KEY_SHOW_VOLUME_KEYS, obj.getBoolean(KEY_SHOW_VOLUME_KEYS))
                if (obj.has(KEY_SHOW_BRIGHTNESS_KEYS)) putBoolean(KEY_SHOW_BRIGHTNESS_KEYS, obj.getBoolean(KEY_SHOW_BRIGHTNESS_KEYS))
                if (obj.has(KEY_SHOW_SCREENSHOT_TOOL)) putBoolean(KEY_SHOW_SCREENSHOT_TOOL, obj.getBoolean(KEY_SHOW_SCREENSHOT_TOOL))
                if (obj.has(KEY_SHOW_TOOLS_PANEL_BUTTON)) putBoolean(KEY_SHOW_TOOLS_PANEL_BUTTON, obj.getBoolean(KEY_SHOW_TOOLS_PANEL_BUTTON))
                if (obj.has(KEY_SLIDE_BRIGHTNESS_ENABLED)) putBoolean(KEY_SLIDE_BRIGHTNESS_ENABLED, obj.getBoolean(KEY_SLIDE_BRIGHTNESS_ENABLED))
                if (obj.has(KEY_SLIDE_VOLUME_ENABLED)) putBoolean(KEY_SLIDE_VOLUME_ENABLED, obj.getBoolean(KEY_SLIDE_VOLUME_ENABLED))
                if (obj.has(KEY_FREEFORM_ENABLED)) putBoolean(KEY_FREEFORM_ENABLED, obj.getBoolean(KEY_FREEFORM_ENABLED))
                if (obj.has(KEY_SHOW_NOTIFICATION_APPS)) putBoolean(KEY_SHOW_NOTIFICATION_APPS, obj.getBoolean(KEY_SHOW_NOTIFICATION_APPS))
                if (obj.has(KEY_SHOW_BOTTOM_ARROW)) putBoolean(KEY_SHOW_BOTTOM_ARROW, obj.getBoolean(KEY_SHOW_BOTTOM_ARROW))
                if (obj.has(KEY_SHOW_APP_NAMES_MASTER)) putBoolean(KEY_SHOW_APP_NAMES_MASTER, obj.getBoolean(KEY_SHOW_APP_NAMES_MASTER))
                if (obj.has(KEY_SHOW_APP_NAMES)) putBoolean(KEY_SHOW_APP_NAMES, obj.getBoolean(KEY_SHOW_APP_NAMES))
                if (obj.has(KEY_SHOW_APP_NAMES_DRAWER)) putBoolean(KEY_SHOW_APP_NAMES_DRAWER, obj.getBoolean(KEY_SHOW_APP_NAMES_DRAWER))
                if (obj.has(KEY_DRAG_TO_SPLIT)) putBoolean(KEY_DRAG_TO_SPLIT, obj.getBoolean(KEY_DRAG_TO_SPLIT))
                if (obj.has(KEY_DYNAMIC_COLOR)) putBoolean(KEY_DYNAMIC_COLOR, obj.getBoolean(KEY_DYNAMIC_COLOR))
                if (obj.has(KEY_REMEMBER_SCROLL)) putBoolean(KEY_REMEMBER_SCROLL, obj.getBoolean(KEY_REMEMBER_SCROLL))
                if (obj.has(KEY_AUTO_SHOW_KEYBOARD)) putBoolean(KEY_AUTO_SHOW_KEYBOARD, obj.getBoolean(KEY_AUTO_SHOW_KEYBOARD))
                if (obj.has(KEY_PILL_GRADIENT_ENABLED)) putBoolean(KEY_PILL_GRADIENT_ENABLED, obj.getBoolean(KEY_PILL_GRADIENT_ENABLED))
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    fun resetToDefaults() {
        android.appwidget.AppWidgetHost(appContext, PANEL_HOST_ID).deleteHost()
        val keepSetup = setupCompleted
        val keepService = serviceEnabled
        val keepMigrated = toolsFolderMigrated
        prefs.edit(commit = true) {
            clear()
            putBoolean("setup_completed_v2", keepSetup)
            putBoolean("service_enabled", keepService)
            putBoolean(KEY_TOOLS_FOLDER_MIGRATED, keepMigrated)
        }
    }

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME_MODE, DEFAULT_THEME_MODE)
        set(value) = prefs.edit { putInt(KEY_THEME_MODE, value) }

    var dynamicColorEnabled: Boolean
        get() = prefs.getBoolean(KEY_DYNAMIC_COLOR, DEFAULT_DYNAMIC_COLOR)
        set(value) = prefs.edit { putBoolean(KEY_DYNAMIC_COLOR, value) }

    var appAccentPreset: String
        get() = prefs.getString(KEY_APP_ACCENT_PRESET, DEFAULT_APP_ACCENT_PRESET) ?: DEFAULT_APP_ACCENT_PRESET
        set(value) = prefs.edit { putString(KEY_APP_ACCENT_PRESET, value) }

    var appAccentCustomHex: String
        get() = prefs.getString(KEY_APP_ACCENT_CUSTOM, DEFAULT_APP_ACCENT_CUSTOM) ?: DEFAULT_APP_ACCENT_CUSTOM
        set(value) = prefs.edit { putString(KEY_APP_ACCENT_CUSTOM, value) }

    val appAccentSignature: String
        get() = "$dynamicColorEnabled|$appAccentPreset|$appAccentCustomHex"

    var autoShowKeyboard: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SHOW_KEYBOARD, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_SHOW_KEYBOARD, value) }

    var rememberScroll: Boolean
        get() = prefs.getBoolean(KEY_REMEMBER_SCROLL, false)
        set(value) = prefs.edit { putBoolean(KEY_REMEMBER_SCROLL, value) }

    var lastSidebarScroll: Int
        get() = prefs.getInt(KEY_SIDEBAR_SCROLL, 0)
        set(value) = prefs.edit { putInt(KEY_SIDEBAR_SCROLL, value) }

    var lastPickerScroll: Int
        get() = prefs.getInt(KEY_PICKER_SCROLL, 0)
        set(value) = prefs.edit { putInt(KEY_PICKER_SCROLL, value) }

    var dragToSplit: Boolean
        get() = prefs.getBoolean(KEY_DRAG_TO_SPLIT, true)
        set(value) = prefs.edit { putBoolean(KEY_DRAG_TO_SPLIT, value) }

    var showNotificationApps: Boolean
        get() = prefs.getBoolean(KEY_SHOW_NOTIFICATION_APPS, false)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_NOTIFICATION_APPS, value) }

    var panelMaxHeight: Int
        get() = prefs.getInt(KEY_PANEL_MAX_HEIGHT, 350)
        set(value) = prefs.edit { putInt(KEY_PANEL_MAX_HEIGHT, value) }

    var pickerMaxHeight: Int
        get() = prefs.getInt(KEY_PICKER_MAX_HEIGHT, 450)
        set(value) = prefs.edit { putInt(KEY_PICKER_MAX_HEIGHT, value) }

    var pillColor: String
        get() = prefs.getString(KEY_PILL_COLOR, DEFAULT_PILL_COLOR) ?: DEFAULT_PILL_COLOR
        set(value) = prefs.edit { putString(KEY_PILL_COLOR, value) }

    var pillGradientEnabled: Boolean
        get() = prefs.getBoolean(KEY_PILL_GRADIENT_ENABLED, DEFAULT_PILL_GRADIENT_ENABLED)
        set(value) = prefs.edit { putBoolean(KEY_PILL_GRADIENT_ENABLED, value) }

    var pillGradientColors: String
        get() = prefs.getString(KEY_PILL_GRADIENT_COLORS, DEFAULT_PILL_GRADIENT_COLORS) ?: DEFAULT_PILL_GRADIENT_COLORS
        set(value) = prefs.edit { putString(KEY_PILL_GRADIENT_COLORS, value) }

    /**
     * Parses saved pill gradient stops (`#AARRGGBB,#AARRGGBB,...`), always returning at least 2 valid color ints.
     */
    fun getPillGradientColorInts(): IntArray {
        val parsed = pillGradientColors.split(',')
            .mapNotNull { token ->
                val trimmed = token.trim()
                if (trimmed.isEmpty()) null else runCatching { android.graphics.Color.parseColor(trimmed) }.getOrNull()
            }
        return if (parsed.size >= 2) {
            parsed.toIntArray()
        } else {
            intArrayOf(android.graphics.Color.parseColor("#FFFF6D00"), android.graphics.Color.parseColor("#FF1E3A8A"))
        }
    }

    fun setPillGradientColorInts(colors: List<Int>) {
        val sanitized = if (colors.size >= 2) colors else listOf(
            android.graphics.Color.parseColor("#FFFF6D00"),
            android.graphics.Color.parseColor("#FF1E3A8A")
        )
        pillGradientColors = sanitized.joinToString(",") { String.format("#%08X", it) }
    }

    var pillStyle: String
        get() = prefs.getString(KEY_PILL_STYLE, PILL_STYLE_ROUNDED) ?: PILL_STYLE_ROUNDED
        set(value) = prefs.edit { putString(KEY_PILL_STYLE, value) }

    var freeformEnabled: Boolean
        get() = prefs.getBoolean(KEY_FREEFORM_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_FREEFORM_ENABLED, value) }

    var freeformWindowMode: String
        get() = prefs.getString(KEY_FREEFORM_WINDOW_MODE, FREEFORM_MODE_STANDARD) ?: FREEFORM_MODE_STANDARD
        set(value) = prefs.edit { putString(KEY_FREEFORM_WINDOW_MODE, value) }

    var freeformWindowingModeInt: Int
        get() = prefs.getInt(KEY_FREEFORM_WINDOWING_MODE_INT, if (VivoUtils.isVivo()) 106 else 5)
        set(value) = prefs.edit { putInt(KEY_FREEFORM_WINDOWING_MODE_INT, value) }

    var useShellForFreeform: Boolean
        get() = prefs.getBoolean(KEY_USE_SHELL_FOR_FREEFORM, VivoUtils.isVivo())
        set(value) = prefs.edit { putBoolean(KEY_USE_SHELL_FOR_FREEFORM, value) }

    var freeformCustomWidth: Int
        get() = prefs.getInt(KEY_FREEFORM_CUSTOM_W, 80)
        set(value) = prefs.edit { putInt(KEY_FREEFORM_CUSTOM_W, value) }

    var freeformCustomHeight: Int
        get() = prefs.getInt(KEY_FREEFORM_CUSTOM_H, 80)
        set(value) = prefs.edit { putInt(KEY_FREEFORM_CUSTOM_H, value) }

    var scaleFactor: Float
        get() = prefs.getFloat(KEY_SCALE_FACTOR, 1.0f)
        set(value) = prefs.edit { putFloat(KEY_SCALE_FACTOR, value) }

    var showSysInfo: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SYS_INFO, false)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_SYS_INFO, value) }

    var showScreenshotTool: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SCREENSHOT_TOOL, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_SCREENSHOT_TOOL, value) }

    var showToolsPanelButton: Boolean
        get() = prefs.getBoolean(KEY_SHOW_TOOLS_PANEL_BUTTON, DEFAULT_SHOW_TOOLS_PANEL)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_TOOLS_PANEL_BUTTON, value) }

    var showPowerMenu: Boolean
        get() = prefs.getBoolean(KEY_SHOW_POWER_MENU, false)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_POWER_MENU, value) }

    var showVolumeKeys: Boolean
        get() = prefs.getBoolean(KEY_SHOW_VOLUME_KEYS, false)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_VOLUME_KEYS, value) }

    var showBrightnessKeys: Boolean
        get() = prefs.getBoolean(KEY_SHOW_BRIGHTNESS_KEYS, false)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_BRIGHTNESS_KEYS, value) }

    var homeButtonStyle: String
        get() = prefs.getString(KEY_HOME_BUTTON_STYLE, DEFAULT_HOME_BUTTON_STYLE) ?: DEFAULT_HOME_BUTTON_STYLE
        set(value) = prefs.edit { putString(KEY_HOME_BUTTON_STYLE, value) }

    var pickerGap: Int
        get() = prefs.getInt(KEY_PICKER_GAP, DEFAULT_PICKER_GAP).coerceIn(0, 36)
        set(value) = prefs.edit { putInt(KEY_PICKER_GAP, value.coerceIn(0, 36)) }

    var useCustomAccent: Boolean
        get() = prefs.getBoolean(KEY_USE_CUSTOM_ACCENT, DEFAULT_USE_CUSTOM_ACCENT)
        set(value) = prefs.edit { putBoolean(KEY_USE_CUSTOM_ACCENT, value) }

    var useCustomPanelBg: Boolean
        get() = if (prefs.contains(KEY_USE_CUSTOM_PANEL_BG)) {
            prefs.getBoolean(KEY_USE_CUSTOM_PANEL_BG, DEFAULT_USE_CUSTOM_PANEL_BG)
        } else {
            panelBackgroundColor != DEFAULT_PANEL_BG
        }
        set(value) = prefs.edit { putBoolean(KEY_USE_CUSTOM_PANEL_BG, value) }

    var selectedIconPack: String
        get() = prefs.getString(KEY_ICON_PACK, DEFAULT_ICON_PACK) ?: DEFAULT_ICON_PACK
        set(value) = prefs.edit { putString(KEY_ICON_PACK, value) }

    var iconPackLabel: String
        // The default pack is shown in the app's language rather than as a saved English label.
        get() = if (selectedIconPack == DEFAULT_ICON_PACK) appContext.getString(R.string.icon_pack_default)
        else prefs.getString(KEY_ICON_PACK_LABEL, null) ?: appContext.getString(R.string.icon_pack_default)
        set(value) = prefs.edit { putString(KEY_ICON_PACK_LABEL, value) }

    var tapToOpen: Boolean
        get() = prefs.getBoolean(KEY_TAP_TO_OPEN, DEFAULT_TAP_TO_OPEN)
        set(value) = prefs.edit { putBoolean(KEY_TAP_TO_OPEN, value) }

    var doubleTapToOpen: Boolean
        get() = prefs.getBoolean(KEY_DOUBLE_TAP_TO_OPEN, DEFAULT_DOUBLE_TAP_TO_OPEN)
        set(value) = prefs.edit { putBoolean(KEY_DOUBLE_TAP_TO_OPEN, value) }

    var tripleTapToOpen: Boolean
        get() = prefs.getBoolean(KEY_TRIPLE_TAP_TO_OPEN, DEFAULT_TRIPLE_TAP_TO_OPEN)
        set(value) = prefs.edit { putBoolean(KEY_TRIPLE_TAP_TO_OPEN, value) }

    var tapAction: Int
        get() = prefs.getInt(KEY_TAP_ACTION, ACTION_NONE)
        set(value) = prefs.edit { putInt(KEY_TAP_ACTION, value) }

    var doubleTapAction: Int
        get() = prefs.getInt(KEY_DOUBLE_TAP_ACTION, ACTION_NONE)
        set(value) = prefs.edit { putInt(KEY_DOUBLE_TAP_ACTION, value) }

    var tripleTapAction: Int
        get() = prefs.getInt(KEY_TRIPLE_TAP_ACTION, ACTION_NONE)
        set(value) = prefs.edit { putInt(KEY_TRIPLE_TAP_ACTION, value) }

    var longPressAction: Int
        get() = prefs.getInt(KEY_LONG_PRESS_ACTION, ACTION_MOVE_HANDLE)
        set(value) = prefs.edit { putInt(KEY_LONG_PRESS_ACTION, value) }

    var gesturesEnabled: Boolean
        get() = prefs.getBoolean(KEY_GESTURES_ENABLED, DEFAULT_GESTURES)
        set(value) = prefs.edit { putBoolean(KEY_GESTURES_ENABLED, value) }

    var showInLandscape: Boolean
        get() = prefs.getBoolean(KEY_SHOW_IN_LANDSCAPE, DEFAULT_SHOW_LANDSCAPE)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_IN_LANDSCAPE, value) }

    var iconShape: String
        get() = prefs.getString(KEY_ICON_SHAPE, DEFAULT_ICON_SHAPE) ?: DEFAULT_ICON_SHAPE
        set(value) = prefs.edit { putString(KEY_ICON_SHAPE, value) }

    var showPill: Boolean
        get() = prefs.getBoolean(KEY_SHOW_PILL, DEFAULT_SHOW_PILL)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_PILL, value) }

    var hapticEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_ENABLED, DEFAULT_HAPTIC)
        set(value) = prefs.edit { putBoolean(KEY_HAPTIC_ENABLED, value) }

    var hapticIntensity: Int
        get() = prefs.getInt(KEY_HAPTIC_INTENSITY, HAPTIC_MEDIUM)
        set(value) = prefs.edit { putInt(KEY_HAPTIC_INTENSITY, value) }

    var handleAutoFade: Boolean
        get() = prefs.getBoolean(KEY_HANDLE_AUTO_FADE, false)
        set(value) = prefs.edit { putBoolean(KEY_HANDLE_AUTO_FADE, value) }

    var blurEnabled: Boolean
        get() = prefs.getBoolean(KEY_BLUR_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_BLUR_ENABLED, value) }

    var blurAmount: Int
        get() = prefs.getInt(KEY_BLUR_AMOUNT, DEFAULT_BLUR_AMOUNT)
        set(value) = prefs.edit { putInt(KEY_BLUR_AMOUNT, value) }

    var panelOpacity: Int
        get() = prefs.getInt(KEY_PANEL_OPACITY, DEFAULT_OPACITY)
        set(value) = prefs.edit { putInt(KEY_PANEL_OPACITY, value) }

    var handleHeight: Int
        get() = prefs.getInt(KEY_HANDLE_HEIGHT, DEFAULT_HANDLE_HEIGHT)
        set(value) = prefs.edit { putInt(KEY_HANDLE_HEIGHT, value) }

    var handleWidth: Int
        get() = prefs.getInt(KEY_HANDLE_WIDTH, DEFAULT_HANDLE_WIDTH)
        set(value) = prefs.edit { putInt(KEY_HANDLE_WIDTH, value) }

    var handleVerticalOffset: Int
        get() = prefs.getInt(KEY_HANDLE_OFFSET, DEFAULT_HANDLE_OFFSET)
        set(value) = prefs.edit { putInt(KEY_HANDLE_OFFSET, value) }

    var handleYFraction: Float
        get() = prefs.getFloat(KEY_HANDLE_Y_FRACTION, 0.5f)
        set(value) = prefs.edit { putFloat(KEY_HANDLE_Y_FRACTION, value) }

    var handleYFractionLandscape: Float
        get() = prefs.getFloat(KEY_HANDLE_Y_FRACTION_LANDSCAPE, 0.5f)
        set(value) = prefs.edit { putFloat(KEY_HANDLE_Y_FRACTION_LANDSCAPE, value) }

    var accentColor: String
        get() = prefs.getString(KEY_ACCENT_COLOR, DEFAULT_ACCENT_COLOR) ?: DEFAULT_ACCENT_COLOR
        set(value) = prefs.edit { putString(KEY_ACCENT_COLOR, value) }

    var panelColumns: Int
        get() = (prefs.getInt(KEY_PANEL_COLUMNS, DEFAULT_PANEL_COLS)).coerceIn(1, GRID_MAX_COLUMNS)
        set(value) = prefs.edit { putInt(KEY_PANEL_COLUMNS, value.coerceIn(1, GRID_MAX_COLUMNS)) }

    var pickerColumns: Int
        get() = (prefs.getInt(KEY_PICKER_COLUMNS, DEFAULT_PICKER_COLUMNS)).coerceIn(2, 3)
        set(value) = prefs.edit { putInt(KEY_PICKER_COLUMNS, value.coerceIn(2, 3)) }

    var showRecommendedApps: Boolean
        get() = prefs.getBoolean(KEY_SHOW_RECOMMENDED_APPS, DEFAULT_SHOW_RECOMMENDED)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_RECOMMENDED_APPS, value) }

    fun recordAppLaunch(packageName: String) {
        if (packageName.isBlank() || packageName.startsWith("smartedge.tool.")) return
        try {
            val raw = prefs.getString(KEY_APP_LAUNCH_COUNTS, "") ?: ""
            val counts = mutableMapOf<String, Pair<Int, Long>>()
            if (raw.isNotEmpty()) {
                raw.split(";").forEach { entry ->
                    val parts = entry.split("=")
                    if (parts.size == 2) {
                        val subParts = parts[1].split(":")
                        val count = subParts[0].toIntOrNull() ?: 0
                        val time = if (subParts.size > 1) subParts[1].toLongOrNull() ?: 0L else 0L
                        counts[parts[0]] = count to time
                    }
                }
            }
            val currentCount = counts[packageName]?.first ?: 0
            counts[packageName] = (currentCount + 1) to System.currentTimeMillis()
            val sorted = counts.entries.sortedWith(
                compareByDescending<Map.Entry<String, Pair<Int, Long>>> { it.value.second }
                    .thenByDescending { it.value.first }
            ).take(50)
            val serialized = sorted.joinToString(";") { "${it.key}=${it.value.first}:${it.value.second}" }
            prefs.edit { putString(KEY_APP_LAUNCH_COUNTS, serialized) }
        } catch (e: Exception) {}
    }

    fun getTopLaunchedPackages(limit: Int = 6): List<String> {
        return try {
            val raw = prefs.getString(KEY_APP_LAUNCH_COUNTS, "") ?: ""
            if (raw.isEmpty()) return emptyList()
            raw.split(";")
                .mapNotNull { entry ->
                    val parts = entry.split("=")
                    if (parts.size == 2) {
                        val subParts = parts[1].split(":")
                        val count = subParts[0].toIntOrNull() ?: 0
                        val time = if (subParts.size > 1) subParts[1].toLongOrNull() ?: 0L else 0L
                        Triple(parts[0], count, time)
                    } else null
                }
                .sortedWith(compareByDescending<Triple<String, Int, Long>> { it.third }.thenByDescending { it.second })
                .take(limit)
                .map { it.first }
        } catch (e: Exception) {
            emptyList()
        }
    }

    var uiTheme: String
        get() = prefs.getString(KEY_UI_THEME, DEFAULT_THEME) ?: DEFAULT_THEME
        set(value) = prefs.edit { putString(KEY_UI_THEME, value) }

    var panelCornerRadius: Int
        get() = prefs.getInt(KEY_PANEL_RADIUS, DEFAULT_PANEL_RADIUS)
        set(value) = prefs.edit { putInt(KEY_PANEL_RADIUS, value) }

    var panelBackgroundColor: String
        get() = prefs.getString(KEY_PANEL_BG_COLOR, DEFAULT_PANEL_BG) ?: DEFAULT_PANEL_BG
        set(value) = prefs.edit { putString(KEY_PANEL_BG_COLOR, value) }

    var hideBackground: Boolean
        get() = prefs.getBoolean(KEY_HIDE_BG, DEFAULT_HIDE_BG)
        set(value) = prefs.edit { putBoolean(KEY_HIDE_BG, value) }

    var pillWidth: Int
        get() = prefs.getInt(KEY_PILL_WIDTH, DEFAULT_PILL_WIDTH)
        set(value) = prefs.edit { putInt(KEY_PILL_WIDTH, value) }

    var showTools: Boolean
        get() = prefs.getBoolean(KEY_SHOW_TOOLS, DEFAULT_SHOW_TOOLS)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_TOOLS, value) }

    var showLogs: Boolean
        get() = prefs.getBoolean(KEY_SHOW_LOGS, DEFAULT_SHOW_LOGS)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_LOGS, value) }

    var animSpeed: Int
        get() = prefs.getInt(KEY_ANIM_SPEED, DEFAULT_ANIM_SPEED)
        set(value) = prefs.edit { putInt(KEY_ANIM_SPEED, value) }

    var pickerAnimType: String
        get() = prefs.getString(KEY_PICKER_ANIM_TYPE, DEFAULT_PICKER_ANIM) ?: DEFAULT_PICKER_ANIM
        set(value) = prefs.edit { putString(KEY_PICKER_ANIM_TYPE, value) }

    var setupCompleted: Boolean
        get() = prefs.getBoolean("setup_completed_v2", false)
        set(value) = prefs.edit { putBoolean("setup_completed_v2", value) }

    var toolsFolderMigrated: Boolean
        get() = prefs.getBoolean(KEY_TOOLS_FOLDER_MIGRATED, false)
        set(value) = prefs.edit { putBoolean(KEY_TOOLS_FOLDER_MIGRATED, value) }

    var slideBrightnessEnabled: Boolean
        get() = prefs.getBoolean(KEY_SLIDE_BRIGHTNESS_ENABLED, DEFAULT_SLIDE_BRIGHTNESS)
        set(value) = prefs.edit { putBoolean(KEY_SLIDE_BRIGHTNESS_ENABLED, value) }

    var slideVolumeEnabled: Boolean
        get() = prefs.getBoolean(KEY_SLIDE_VOLUME_ENABLED, DEFAULT_SLIDE_VOLUME)
        set(value) = prefs.edit { putBoolean(KEY_SLIDE_VOLUME_ENABLED, value) }

    var slideSensitivity: Int
        get() = prefs.getInt(KEY_SLIDE_SENSITIVITY, DEFAULT_SLIDE_SENSITIVITY)
        set(value) = prefs.edit { putInt(KEY_SLIDE_SENSITIVITY, value) }

    var swipeSensitivity: Int
        get() = prefs.getInt(KEY_SWIPE_SENSITIVITY, DEFAULT_SWIPE_SENSITIVITY)
        set(value) = prefs.edit { putInt(KEY_SWIPE_SENSITIVITY, value) }

    var useAutomationForGestures: Boolean
        get() = prefs.getBoolean(KEY_USE_AUTOMATION_FOR_GESTURES, false)
        set(value) = prefs.edit { putBoolean(KEY_USE_AUTOMATION_FOR_GESTURES, value) }

    var showBottomArrow: Boolean
        get() = prefs.getBoolean(KEY_SHOW_BOTTOM_ARROW, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_BOTTOM_ARROW, value) }

    var showAppNamesMaster: Boolean
        get() = prefs.getBoolean(KEY_SHOW_APP_NAMES_MASTER, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_APP_NAMES_MASTER, value) }

    var showAppNamesSidebar: Boolean
        get() = prefs.getBoolean(KEY_SHOW_APP_NAMES, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_APP_NAMES, value) }

    var showAppNamesDrawerRaw: Boolean
        get() = prefs.getBoolean(KEY_SHOW_APP_NAMES_DRAWER, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_APP_NAMES_DRAWER, value) }

    var showAppNames: Boolean
        get() = showAppNamesMaster && showAppNamesSidebar
        set(value) { showAppNamesSidebar = value }

    var showAppNamesDrawer: Boolean
        get() = showAppNamesMaster && showAppNamesDrawerRaw
        set(value) { showAppNamesDrawerRaw = value }

    var autoCloseTimeout: Int
        get() = prefs.getInt(KEY_AUTO_CLOSE_TIMEOUT, 0)
        set(value) = prefs.edit { putInt(KEY_AUTO_CLOSE_TIMEOUT, value) }

    var onlyOnHome: Boolean
        get() = prefs.getBoolean(KEY_ONLY_ON_HOME, false)
        set(value) = prefs.edit { putBoolean(KEY_ONLY_ON_HOME, value) }

    var favoriteAppPackage: String
        get() = prefs.getString(KEY_FAVORITE_APP, "") ?: ""
        set(value) = prefs.edit { putString(KEY_FAVORITE_APP, value) }

    var appLanguage: String
        get() = prefs.getString("app_language", null)
            ?: prefs.getString("Locale.Helper.Selected.Language", null)
            ?: "en"
        set(value) = prefs.edit { 
            putString("app_language", value)
            putString("Locale.Helper.Selected.Language", value)
        }

    var notchGesturesEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTCH_GESTURES_ENABLED, false)
        set(value) = prefs.edit { putBoolean(KEY_NOTCH_GESTURES_ENABLED, value) }

    var notchTapAction: Int
        get() = prefs.getInt(KEY_NOTCH_TAP_ACTION, ACTION_NONE)
        set(value) = prefs.edit { putInt(KEY_NOTCH_TAP_ACTION, value) }

    var notchDoubleTapAction: Int
        get() = prefs.getInt(KEY_NOTCH_DOUBLE_TAP_ACTION, ACTION_NONE)
        set(value) = prefs.edit { putInt(KEY_NOTCH_DOUBLE_TAP_ACTION, value) }

    var notchTripleTapAction: Int
        get() = prefs.getInt(KEY_NOTCH_TRIPLE_TAP_ACTION, ACTION_NONE)
        set(value) = prefs.edit { putInt(KEY_NOTCH_TRIPLE_TAP_ACTION, value) }

    var notchLongPressAction: Int
        get() = prefs.getInt(KEY_NOTCH_LONG_PRESS_ACTION, ACTION_NONE)
        set(value) = prefs.edit { putInt(KEY_NOTCH_LONG_PRESS_ACTION, value) }

    var serviceEnabled: Boolean
        get() = prefs.getBoolean("service_enabled", false)
        set(value) = setServiceEnabled(value, false)

    fun setServiceEnabled(enabled: Boolean, commit: Boolean = false) {
        prefs.edit(commit = commit) {
            putBoolean("service_enabled", enabled)
        }
    }

    /**
     * Shared logic for starting/stopping the sidebar service.
     * Ensures UI consistency across App and Quick Tile by delegating the state
     * change to the main process service.
     */
    fun toggleService(context: Context, forcedState: Boolean? = null) {
        val intent = Intent(context, FloatingPanelService::class.java).apply {
            action = FloatingPanelService.Companion.ACTION_TOGGLE
            if (forcedState != null) {
                putExtra("target_state", forcedState)
            }
        }
        
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Generates a unique key representing the current visual state of icons.
     * Including this in Glide requests ensures everything refreshes automatically
     * when ANY appearance setting is changed.
     */
    var iconShadowEnabled: Boolean
        get() = prefs.getBoolean(KEY_ICON_SHADOW_ENABLED, true)
        set(value) = prefs.edit { putBoolean(KEY_ICON_SHADOW_ENABLED, value) }

    var monochromeIconsEnabled: Boolean
        get() = prefs.getBoolean(KEY_MONOCHROME_ICONS, false)
        set(value) = prefs.edit { putBoolean(KEY_MONOCHROME_ICONS, value) }

    var showIconBadges: Boolean
        get() = prefs.getBoolean(KEY_SHOW_ICON_BADGES, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_ICON_BADGES, value) }

    var wallpaperTintGlass: Boolean
        get() = prefs.getBoolean(KEY_WALLPAPER_TINT_GLASS, true)
        set(value) = prefs.edit { putBoolean(KEY_WALLPAPER_TINT_GLASS, value) }

    val appearanceKey: String
        get() = "shape:$iconShape|pack:$selectedIconPack|theme:$uiTheme|shadow:$iconShadowEnabled|mono:$monochromeIconsEnabled|accent:${if (useCustomAccent) accentColor else 0}"

    fun getPanelApps(): List<String> {
        val raw = prefs.getString(KEY_PANEL_APPS, "") ?: ""
        return if (raw.isBlank()) emptyList()
        else raw.split(DELIMITER)
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun setPanelApps(identifiers: List<String>) {
        val unique = identifiers.filter { it.isNotBlank() }.distinct()
        prefs.edit { putString(KEY_PANEL_APPS, unique.joinToString(DELIMITER)) }
    }

    fun addApp(identifier: String) {
        val current = getPanelApps().toMutableList()
        if (!current.contains(identifier)) {
            current.add(identifier)
            setPanelApps(current)
        }
    }

    fun removeApp(identifier: String) {
        val current = getPanelApps().toMutableList()
        current.remove(identifier)
        setPanelApps(current)
    }

    fun isInPanel(identifier: String): Boolean = getPanelApps().contains(identifier)

    var panelSide: String
        get() = prefs.getString(KEY_PANEL_SIDE, DEFAULT_SIDE) ?: DEFAULT_SIDE
        set(value) = prefs.edit { putString(KEY_PANEL_SIDE, value) }

    var autoStart: Boolean
        get() = prefs.getBoolean(KEY_AUTO_START, DEFAULT_AUTO_START)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_START, value) }

    var currentForegroundPackage: String
        get() = prefs.getString("current_foreground", "") ?: ""
        set(value) = prefs.edit { putString("current_foreground", value) }

    fun getGameApps(): List<String> {
        val raw = prefs.getString(KEY_GAME_APPS, "") ?: ""
        return if (raw.isBlank()) emptyList()
        else raw.split(DELIMITER)
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun setGameApps(packages: List<String>) {
        val uniquePackages = packages.filter { it.isNotBlank() }.distinct()
        prefs.edit { putString(KEY_GAME_APPS, uniquePackages.joinToString(DELIMITER)) }
    }

    var autoHideInFullscreen: Boolean
        get() = prefs.getBoolean(KEY_AUTO_HIDE_FULLSCREEN, false)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_HIDE_FULLSCREEN, value) }

    var deliberateGestureInGames: Boolean
        get() = prefs.getBoolean(KEY_DELIBERATE_GESTURE_GAMES, true)
        set(value) = prefs.edit { putBoolean(KEY_DELIBERATE_GESTURE_GAMES, value) }

    fun getFullscreenWhitelist(): List<String> {
        val raw = prefs.getString(KEY_FULLSCREEN_WHITELIST, "") ?: ""
        return if (raw.isBlank()) emptyList()
        else raw.split(DELIMITER).filter { it.isNotBlank() }.distinct()
    }

    fun setFullscreenWhitelist(packages: List<String>) {
        val unique = packages.filter { it.isNotBlank() }.distinct()
        prefs.edit { putString(KEY_FULLSCREEN_WHITELIST, unique.joinToString(DELIMITER)) }
    }

    fun isWhitelistedFromAutoHide(packageName: String): Boolean {
        return getFullscreenWhitelist().contains(packageName)
    }
}
