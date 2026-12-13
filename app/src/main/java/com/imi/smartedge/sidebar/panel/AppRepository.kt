package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/**
 * Loads metadata for all user-installed, launchable apps from the PackageManager.
 * Icons are handled separately by Glide using the package name.
 */
class AppRepository(context: Context) {

    private val appContext = context.applicationContext
    private val packageManager: PackageManager = appContext.packageManager
    private val panelPrefs = PanelPreferences(appContext)
    private val iconPackManager = IconPackManager(appContext)

    companion object {
        // Aggressive memory cache for fully processed static bitmap icons to ensure buttery smooth scrolling
        val iconCache = android.util.LruCache<String, android.graphics.drawable.Drawable>(300)

        fun clearSystemIconCache(packageName: String? = null) {
            iconCache.evictAll()
        }
    }

    /**
     * Loads, processes, and caches the icon for a single app.
     * Uses the "Nuclear Option" to convert Adaptive Icons to static BitmapDrawables.
     */
    fun getProcessedIcon(packageName: String, appearanceKey: String): android.graphics.drawable.Drawable? {
        val cacheKey = "pkg:$packageName|state:$appearanceKey"
        iconCache.get(cacheKey)?.let { return it }

        val (rawIcon, isCustomIconPack) = loadRawAndThemedIcon(packageName) ?: return null
        val shape = appearanceKey.substringAfter("shape:", "").substringBefore("|")
            .ifBlank { panelPrefs.iconShape }
        val shadowEnabled = if (appearanceKey.contains("shadow:")) {
            appearanceKey.substringAfter("shadow:").substringBefore("|").toBooleanStrictOrNull()
                ?: panelPrefs.iconShadowEnabled
        } else {
            panelPrefs.iconShadowEnabled
        }
        val monochromeEnabled = if (appearanceKey.contains("mono:")) {
            appearanceKey.substringAfter("mono:").substringBefore("|").toBooleanStrictOrNull()
                ?: panelPrefs.monochromeIconsEnabled
        } else {
            panelPrefs.monochromeIconsEnabled
        }
        val accentColor: Int? = if (appearanceKey.contains("accent:")) {
            parseAccentColor(appearanceKey.substringAfter("accent:").substringBefore("|"))
        } else if (panelPrefs.useCustomAccent) {
            parseAccentColor(panelPrefs.accentColor)
        } else {
            null
        }

        val density = appContext.resources.displayMetrics.density
        val size = (96 * density).toInt().coerceIn(192, 320)

        val processedIcon = IconShapeHelper.createMaskedIcon(
            context = appContext,
            rawIcon = rawIcon,
            shape = shape,
            targetSizePx = size,
            isCustomIconPack = isCustomIconPack,
            shadowEnabled = shadowEnabled,
            monochromeEnabled = monochromeEnabled,
            accentColor = accentColor
        )

        iconCache.put(cacheKey, processedIcon)
        return processedIcon
    }

    private fun parseAccentColor(raw: String): Int? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "0" || trimmed.equals("null", ignoreCase = true)) {
            return null
        }
        return try {
            Color.parseColor(trimmed)
        } catch (_: Exception) {
            trimmed.toIntOrNull()
        }
    }

    /**
     * Loads and returns the icon for a single app.
     * Synchronous version for background threads.
     */
    fun loadIconForAppSync(packageName: String): android.graphics.drawable.Drawable? {
        return loadRawAndThemedIcon(packageName)?.first
    }

    private fun loadRawAndThemedIcon(packageName: String): Pair<android.graphics.drawable.Drawable, Boolean>? {
        val selectedPack = panelPrefs.selectedIconPack
        val systemIcon = loadRawSystemIcon(packageName) ?: return null

        val themedIcon = iconPackManager.getThemedIcon(packageName, systemIcon, selectedPack)
        val isCustomPack = selectedPack != "none" && themedIcon !== systemIcon
        return themedIcon to isCustomPack
    }

    /**
     * Loads unmasked APK resource icons directly first (bypassing OEM pre-masking on OriginOS/HyperOS/OneUI),
     * then falls back to LauncherApps.getIcon(0) and PackageManager.
     */
    private fun loadRawSystemIcon(packageName: String): android.graphics.drawable.Drawable? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
                val activityList = launcherApps?.getActivityList(packageName, android.os.Process.myUserHandle())
                if (!activityList.isNullOrEmpty()) {
                    val info = activityList[0]
                    val iconRes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        info.activityInfo.iconResource.takeIf { it != 0 } ?: info.applicationInfo.icon
                    } else {
                        info.applicationInfo.icon
                    }
                    val directResDrawable = if (iconRes != 0) {
                        try {
                            val appRes = packageManager.getResourcesForApplication(info.applicationInfo)
                            appRes.getDrawableForDensity(iconRes, android.util.DisplayMetrics.DENSITY_XXXHIGH, null)
                        } catch (_: Exception) {
                            null
                        }
                    } else null
                    directResDrawable ?: info.getIcon(0)
                } else {
                    packageManager.getApplicationInfo(packageName, 0).loadIcon(packageManager)
                }
            } else {
                packageManager.getApplicationInfo(packageName, 0).loadIcon(packageManager)
            }
        } catch (_: Exception) {
            try {
                packageManager.getApplicationIcon(packageName)
            } catch (_: Exception) {
                null
            }
        }
    }

    /**
     * Returns all launchable apps with metadata only.
     */
    suspend fun getAllApps(): List<AppInfo> = withContext(Dispatchers.IO) {
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
            addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        }

        val panelIdentifiers = panelPrefs.getPanelApps().toSet()
        val seenPackages = HashSet<String>()
        val seenComponents = HashSet<String>()

        val list = packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { resolveInfo ->
                val actInfo = resolveInfo.activityInfo ?: return@mapNotNull null
                val pkg = actInfo.packageName ?: return@mapNotNull null
                val pkgKey = pkg.lowercase()
                if (!seenPackages.add(pkgKey)) return@mapNotNull null

                val label = resolveInfo.loadLabel(packageManager).toString().trim()
                    .ifBlank { pkg }
                val sourceKey = (actInfo.applicationInfo?.sourceDir ?: pkg).lowercase()
                val targetName = (actInfo.targetActivity ?: actInfo.name ?: "").lowercase()
                val componentKey = "$sourceKey|$targetName|${label.lowercase()}"
                if (!seenComponents.add(componentKey)) return@mapNotNull null

                AppInfo(
                    packageName = pkg,
                    appName = label,
                    isInPanel = panelIdentifiers.contains(pkg),
                    type = AppInfo.Type.APP,
                    appearanceKey = panelPrefs.appearanceKey,
                    category = resolveAppCategory(actInfo.applicationInfo)
                )
            }
            .toMutableList()

        // Add Pseudo Shortcuts
        val oneHandPkg = "smartedge.shortcut.one_hand"
        list.add(
            AppInfo(
                packageName = oneHandPkg,
                appName = "One-Handed Mode",
                isInPanel = panelIdentifiers.contains(oneHandPkg),
                type = AppInfo.Type.SHORTCUT,
                category = AppInfo.AppCategory.TOOLS
            )
        )
        
        val sortedList = list.sortedBy { it.appName.lowercase() }

        // Aggressively pre-load icons into the memory cache in the background
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            sortedList.take(50).forEach { appInfo ->
                getProcessedIcon(appInfo.packageName, appInfo.appearanceKey ?: "")
            }
        }

        sortedList
    }

    /**
     * Returns ALL exported activities for each installed app.
     */
    suspend fun getAllActivities(): List<AppInfo> = withContext(Dispatchers.IO) {
        val panelIdentifiers = panelPrefs.getPanelApps().toSet()
        val allActivities = mutableListOf<AppInfo>()

        try {
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong()))
            } else {
                packageManager.getInstalledPackages(PackageManager.GET_ACTIVITIES)
            }

            for (pkg in packages) {
                val activities = pkg.activities ?: continue
                for (act in activities) {
                    try {
                        if (!act.exported) continue
                        
                        // Construct a URI for this specific activity
                        val intent = android.content.Intent().apply {
                            setClassName(pkg.packageName, act.name)
                        }
                        val uri = intent.toUri(android.content.Intent.URI_INTENT_SCHEME)
                        
                        allActivities.add(AppInfo(
                            packageName = pkg.packageName,
                            appName = act.loadLabel(packageManager).toString().takeIf { it.isNotBlank() } ?: act.name.substringAfterLast("."),
                            isInPanel = panelIdentifiers.contains(uri),
                            type = AppInfo.Type.ACTIVITY,
                            intentUri = uri,
                            activityName = act.name,
                            appearanceKey = panelPrefs.appearanceKey
                        ))
                    } catch (e: Exception) {
                        continue
                    }
                }
            }
        } catch (e: Exception) {
            // Ignore
        }

        val sortedList = allActivities.sortedBy { it.appName.lowercase() }
        
        // Aggressively pre-load icons into the memory cache in the background
        kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
            sortedList.take(50).forEach { appInfo ->
                getProcessedIcon(appInfo.packageName, appInfo.appearanceKey ?: "")
            }
        }

        return@withContext sortedList
    }

    /**
     * Resolves a list of identifiers into AppInfo objects.
     */
    suspend fun getAppsForIdentifiers(identifiers: List<String>): List<AppInfo> = withContext(Dispatchers.IO) {
        if (identifiers.isEmpty()) return@withContext emptyList()

        identifiers.mapNotNull { id ->
            when {
                id == "smartedge.shortcut.one_hand" -> {
                    AppInfo(id, "One-Handed Mode", true, AppInfo.Type.SHORTCUT, appearanceKey = panelPrefs.appearanceKey)
                }
                id == "smartedge.shortcut.reboot" -> {
                    AppInfo(id, "Power Menu", true, AppInfo.Type.SHORTCUT, appearanceKey = panelPrefs.appearanceKey)
                }
                id.startsWith("smartedge.folder.") -> {
                    val name = id.substringAfterLast(".").replaceFirstChar { it.uppercase() }
                    AppInfo(id, name, true, AppInfo.Type.FOLDER, appearanceKey = panelPrefs.appearanceKey)
                }
                id.startsWith("smartedge.tool.") -> {
                    val name = id.substringAfterLast(".").replaceFirstChar { it.uppercase() }
                    AppInfo(id, name, true, AppInfo.Type.TOOL, appearanceKey = panelPrefs.appearanceKey)
                }
                id.startsWith("intent:") -> {
                    try {
                        val intent = android.content.Intent.parseUri(id, android.content.Intent.URI_INTENT_SCHEME)
                        val pkg = intent.getPackage() ?: intent.component?.packageName ?: ""
                        
                        val resolveInfo = packageManager.resolveActivity(intent, 0)
                        val name = resolveInfo?.loadLabel(packageManager)?.toString() 
                                   ?: intent.component?.shortClassName?.substringAfterLast(".")
                                   ?: "Unknown Activity"

                        AppInfo(
                            packageName = pkg,
                            appName = name,
                            isInPanel = true,
                            type = AppInfo.Type.ACTIVITY,
                            intentUri = id,
                            activityName = intent.component?.className,
                            appearanceKey = panelPrefs.appearanceKey
                        )
                    } catch (e: Exception) {
                        null
                    }
                }
                else -> {
                    try {
                        val appInfo = packageManager.getApplicationInfo(id, 0)
                        AppInfo(
                            packageName = id,
                            appName = packageManager.getApplicationLabel(appInfo).toString(),
                            isInPanel = true,
                            type = AppInfo.Type.APP,
                            appearanceKey = panelPrefs.appearanceKey,
                            category = resolveAppCategory(appInfo)
                        )
                    } catch (e: Exception) {
                        null
                    }
                }
            }
        }
    }

    /**
     * Returns only the items currently pinned to the panel.
     */
    suspend fun getPanelApps(): List<AppInfo> = withContext(Dispatchers.IO) {
        val pinnedIdentifiers = panelPrefs.getPanelApps()
        val allIdentifiers = pinnedIdentifiers.toMutableList()

        if (panelPrefs.showNotificationApps) {
            val notifyApps = NotificationTrackingService.getActiveNotificationPackages()
            for (pkg in notifyApps.reversed()) {
                if (!allIdentifiers.contains(pkg)) {
                    allIdentifiers.add(0, pkg)
                }
            }
        }
        
        getAppsForIdentifiers(allIdentifiers)
    }

    suspend fun getTop5Apps(): List<String> = withContext(Dispatchers.IO) {
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
            addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        }
        packageManager.queryIntentActivities(intent, 0)
            .distinctBy { it.activityInfo.packageName }
            .take(5)
            .map { it.activityInfo.packageName }
    }

    suspend fun getRecommendedApps(limit: Int = 6): List<AppInfo> = withContext(Dispatchers.IO) {
        val recommendedPackages = mutableListOf<String>()
        val selfPkg = appContext.packageName

        // 1. Internally tracked launches / recents first (tracks every open from drawer, sidebar, and accessibility)
        val tracked = panelPrefs.getTopLaunchedPackages(limit)
        for (pkg in tracked) {
            if (!recommendedPackages.contains(pkg) && pkg != selfPkg) {
                recommendedPackages.add(pkg)
            }
        }

        // 2. Supplement with system UsageStatsManager if fewer than limit and permission is granted
        if (recommendedPackages.size < limit) {
            try {
                val usageStatsManager = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? android.app.usage.UsageStatsManager
                if (usageStatsManager != null) {
                    val endTime = System.currentTimeMillis()
                    val startTime = endTime - (1000L * 60 * 60 * 24 * 7) // Last 7 days
                    val stats = usageStatsManager.queryUsageStats(
                        android.app.usage.UsageStatsManager.INTERVAL_WEEKLY,
                        startTime,
                        endTime
                    )
                    if (!stats.isNullOrEmpty()) {
                        val sortedStats = stats
                            .filter { it.totalTimeInForeground > 0 && it.packageName != selfPkg }
                            .sortedByDescending { it.lastTimeUsed }
                            .map { it.packageName }
                        for (pkg in sortedStats) {
                            if (!recommendedPackages.contains(pkg)) {
                                recommendedPackages.add(pkg)
                            }
                            if (recommendedPackages.size >= limit) break
                        }
                    }
                }
            } catch (e: Exception) {}
        }

        // 3. Fallback to top launcher activities to guarantee we always fill up to 6 apps
        if (recommendedPackages.size < limit) {
            val launcherIntent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
                addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            }
            val resolved = packageManager.queryIntentActivities(launcherIntent, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != selfPkg }
            for (pkg in resolved) {
                if (!recommendedPackages.contains(pkg)) {
                    recommendedPackages.add(pkg)
                }
                if (recommendedPackages.size >= limit) break
            }
        }

        val allApps = getAllApps()
        val appMap = allApps.associateBy { it.packageName }

        recommendedPackages
            .mapNotNull { appMap[it] }
            .distinctBy { it.packageName }
            .take(limit)
    }

    private fun resolveAppCategory(applicationInfo: ApplicationInfo?): AppInfo.AppCategory {
        if (applicationInfo == null) return AppInfo.AppCategory.OTHER

        @Suppress("DEPRECATION")
        if ((applicationInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0) {
            return AppInfo.AppCategory.GAMES
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            when (applicationInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return AppInfo.AppCategory.GAMES
                ApplicationInfo.CATEGORY_AUDIO,
                ApplicationInfo.CATEGORY_VIDEO,
                ApplicationInfo.CATEGORY_IMAGE -> return AppInfo.AppCategory.MEDIA
                ApplicationInfo.CATEGORY_SOCIAL,
                ApplicationInfo.CATEGORY_NEWS -> return AppInfo.AppCategory.COMMUNICATION
                ApplicationInfo.CATEGORY_PRODUCTIVITY,
                ApplicationInfo.CATEGORY_MAPS -> return AppInfo.AppCategory.TOOLS
                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        applicationInfo.category == ApplicationInfo.CATEGORY_ACCESSIBILITY
                    ) {
                        return AppInfo.AppCategory.TOOLS
                    }
                }
            }
        }

        val pkg = applicationInfo.packageName?.lowercase() ?: return AppInfo.AppCategory.OTHER
        return when {
            COMMUNICATION_KEYWORDS.any { pkg.contains(it) } -> AppInfo.AppCategory.COMMUNICATION
            MEDIA_KEYWORDS.any { pkg.contains(it) } -> AppInfo.AppCategory.MEDIA
            GAME_KEYWORDS.any { pkg.contains(it) } -> AppInfo.AppCategory.GAMES
            TOOL_KEYWORDS.any { pkg.contains(it) } -> AppInfo.AppCategory.TOOLS
            else -> AppInfo.AppCategory.OTHER
        }
    }
}

private val COMMUNICATION_KEYWORDS = listOf(
    "whatsapp", "telegram", "messenger", "orca", "discord", "signal", "viber",
    "skype", "slack", "teams", "zoom", "dialer", "contacts", "messaging",
    "mms", "sms", "gmail", "outlook", "mail", "imo", "wechat", "line",
    "snapchat", "instagram", "facebook", "twitter", "reddit", "threads", "linkedin"
)

private val MEDIA_KEYWORDS = listOf(
    "youtube", "spotify", "netflix", "music", "audio", "video", "player",
    "vlc", "mxtech", "gallery", "photos", "camera", "twitch", "tiktok",
    "musically", "soundcloud", "podcast", "plex", "kodi", "primevideo",
    "disney", "hotstar"
)

private val GAME_KEYWORDS = listOf(
    "game", "pubg", "freefire", "minecraft", "roblox", "supercell", "clash",
    "genshin", "mobilelegends", "codm", "gameloft", "epicgames", "steam"
)

private val TOOL_KEYWORDS = listOf(
    "calculator", "calendar", "clock", "alarm", "notes", "keep", "files",
    "filemanager", "browser", "chrome", "firefox", "brave", "opera",
    "settings", "compass", "weather", "translate", "maps", "recorder",
    "scanner", "authenticator", "bitwarden", "1password", "termux",
    "drive", "docs", "sheets", "office", "pdf", "flashlight", "shizuku"
)
