package com.cliperoo.app.wellbeing

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * Verifies Usage Access (`PACKAGE_USAGE_STATS`) via [AppOpsManager] and builds safe Settings
 * intents without assuming OEM-specific URI handling.
 */
interface UsageAccessChecker {
    fun checkUsageAccess(): UsageAccessStatus
    fun createUsageAccessSettingsIntent(): Intent
    fun isNotificationPermissionGranted(): Boolean
    fun createNotificationSettingsIntent(): Intent
}

class AndroidUsageAccessChecker(
    context: Context,
) : UsageAccessChecker {

    private val appContext = context.applicationContext

    override fun checkUsageAccess(): UsageAccessStatus {
        val usageStats = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return UsageAccessStatus.SERVICE_UNAVAILABLE
        // Keep a cheap reference check; some restricted profiles return null above.
        usageStats.hashCode()

        val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return UsageAccessStatus.SERVICE_UNAVAILABLE

        val mode = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    appContext.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    appContext.packageName,
                )
            }
        } catch (_: SecurityException) {
            return UsageAccessStatus.DENIED
        } catch (_: Exception) {
            return UsageAccessStatus.SERVICE_UNAVAILABLE
        }

        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> UsageAccessStatus.GRANTED
            AppOpsManager.MODE_DEFAULT -> {
                val manifestGranted = appContext.checkCallingOrSelfPermission(
                    Manifest.permission.PACKAGE_USAGE_STATS,
                ) == PackageManager.PERMISSION_GRANTED
                if (manifestGranted) UsageAccessStatus.GRANTED else UsageAccessStatus.DENIED
            }
            else -> UsageAccessStatus.DENIED
        }
    }

    override fun createUsageAccessSettingsIntent(): Intent {
        val packageSpecific = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.fromParts("package", appContext.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pm = appContext.packageManager
        val canResolveSpecific = resolveActivitySafely(pm, packageSpecific)
        if (canResolveSpecific) return packageSpecific

        return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun isNotificationPermissionGranted(): Boolean {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        if (!manager.areNotificationsEnabled()) return false

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    override fun createNotificationSettingsIntent(): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun resolveActivitySafely(pm: PackageManager, intent: Intent): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0L)) != null
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, 0) != null
        }
    } catch (_: Exception) {
        false
    }
}
