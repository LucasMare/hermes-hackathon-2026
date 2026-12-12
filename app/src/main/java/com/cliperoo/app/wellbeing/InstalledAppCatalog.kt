package com.cliperoo.app.wellbeing

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.cliperoo.app.core.AppOption
import com.cliperoo.app.core.appOptions

/**
 * Discovers user-selectable launchable apps on the device while respecting Android 11+ (API 30+)
 * package visibility (`<queries>`). Never uses `QUERY_ALL_PACKAGES`.
 */
interface AppCatalogProvider {
    fun loadCatalog(currentlySelected: Set<String> = emptySet()): AppCatalogResult
    fun loadSelectableAppOptions(currentlySelected: Set<String> = emptySet()): List<AppOption>
}

class AndroidInstalledAppCatalog(
    context: Context,
) : AppCatalogProvider {

    private val appContext = context.applicationContext

    override fun loadCatalog(currentlySelected: Set<String>): AppCatalogResult {
        val pm = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val discovered = linkedMapOf<String, InstalledAppInfo>()
        for (info in resolved) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg == appContext.packageName) continue
            if (pkg in discovered) continue

            val label = try {
                info.loadLabel(pm).toString().trim()
            } catch (_: Exception) {
                ""
            }.ifBlank { pkg }

            discovered[pkg] = InstalledAppInfo(
                packageName = pkg,
                displayName = label,
                isInstalled = true,
                isLaunchable = true,
                isSuggestedDistractor = pkg in COMMON_DISTRACTING_PACKAGES,
            )
        }

        val visibleInstalledCount = discovered.size
        // If only 0-1 launcher apps are visible on API 30+, <queries> is likely missing from AndroidManifest.
        val visibilityPossiblyRestricted =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && visibleInstalledCount <= 1

        // Merge curated fallback suggestions and already-selected IDs so previously chosen apps
        // remain manageable even if uninstalled or temporarily hidden by manifest visibility.
        for (option in appOptions) {
            if (option.id !in discovered) {
                val installed = isPackageQueryVisible(pm, option.id)
                if (installed || visibilityPossiblyRestricted || option.id in currentlySelected) {
                    discovered[option.id] = InstalledAppInfo(
                        packageName = option.id,
                        displayName = resolveLabelOrFallback(pm, option.id, option.name),
                        isInstalled = installed,
                        isSuggestedDistractor = true,
                    )
                }
            }
        }

        for (selectedPkg in currentlySelected) {
            if (selectedPkg == appContext.packageName || selectedPkg in discovered) continue
            val installed = isPackageQueryVisible(pm, selectedPkg)
            discovered[selectedPkg] = InstalledAppInfo(
                packageName = selectedPkg,
                displayName = resolveLabelOrFallback(pm, selectedPkg, selectedPkg),
                isInstalled = installed,
                isSuggestedDistractor = selectedPkg in COMMON_DISTRACTING_PACKAGES,
            )
        }

        val sorted = discovered.values.sortedWith(
            compareByDescending<InstalledAppInfo> { it.packageName in currentlySelected }
                .thenByDescending { it.isSuggestedDistractor }
                .thenByDescending { it.isInstalled }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayName },
        )

        return AppCatalogResult(
            apps = sorted,
            visibleInstalledCount = visibleInstalledCount,
            visibilityPossiblyRestricted = visibilityPossiblyRestricted,
        )
    }

    override fun loadSelectableAppOptions(currentlySelected: Set<String>): List<AppOption> =
        loadCatalog(currentlySelected).apps.map { AppOption(id = it.packageName, name = it.displayName) }

    private fun isPackageQueryVisible(pm: PackageManager, packageName: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, 0)
        }
        true
    } catch (_: Exception) {
        false
    }

    private fun resolveLabelOrFallback(pm: PackageManager, packageName: String, fallback: String): String = try {
        val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, 0)
        }
        pm.getApplicationLabel(appInfo).toString().trim().ifBlank { fallback }
    } catch (_: Exception) {
        fallback
    }

    companion object {
        val COMMON_DISTRACTING_PACKAGES: Set<String> = setOf(
            "com.instagram.android",
            "com.instagram.barcelona",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.facebook.katana",
            "com.google.android.youtube",
            "com.reddit.frontpage",
            "com.twitter.android",
            "com.snapchat.android",
            "com.pinterest",
            "com.discord",
            "tv.twitch.android.app",
        )
    }
}
