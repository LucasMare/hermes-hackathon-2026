package com.cliperoo.app.wellbeing

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Optional periodic background refresh using Android's built-in [JobScheduler] (zero extra
 * Gradle dependencies). Recalculates local usage history and emits rate-limited contextual
 * Clipper notifications only when Cliperoo is in the background.
 *
 * Note: Android batches periodic jobs (minimum 15 minutes, subject to Doze / App Standby), so this
 * never claims real-time or instantaneous background detection.
 */
class WellbeingRefreshJobService : JobService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    @Volatile
    private var jobStopped = false

    override fun onStartJob(params: JobParameters?): Boolean {
        val jobParams = params ?: return false
        jobStopped = false
        activeJob = serviceScope.launch {
            try {
                AndroidWellbeingGateway(applicationContext).evaluateFromBackground()
            } catch (_: Exception) {
                // Background evaluation must never crash the host process.
            } finally {
                if (!jobStopped) {
                    jobFinished(jobParams, false)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        jobStopped = true
        activeJob?.cancel()
        return true
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}

/**
 * Safely schedules or cancels [WellbeingRefreshJobService].
 */
object WellbeingPeriodicScheduler {

    private const val JOB_ID = 3010
    private const val MIN_PERIODIC_INTERVAL_MS = 15 * 60_000L

    /**
     * Schedules periodic background checks if [WellbeingRefreshJobService] is registered in
     * `AndroidManifest.xml`. Returns `false` cleanly if the manifest entry has not been wired yet.
     */
    fun scheduleIfDeclared(context: Context, intervalMinutes: Long = 30L): Boolean {
        val appContext = context.applicationContext
        val component = ComponentName(appContext, WellbeingRefreshJobService::class.java)
        if (!isServiceRegistered(appContext, component)) return false

        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
            ?: return false

        val intervalMs = (intervalMinutes * 60_000L).coerceAtLeast(MIN_PERIODIC_INTERVAL_MS)
        val jobInfo = JobInfo.Builder(JOB_ID, component)
            .setPeriodic(intervalMs)
            .setPersisted(false)
            .build()

        return scheduler.schedule(jobInfo) == JobScheduler.RESULT_SUCCESS
    }

    fun cancel(context: Context) {
        val scheduler = context.applicationContext
            .getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        scheduler.cancel(JOB_ID)
    }

    private fun isServiceRegistered(context: Context, component: ComponentName): Boolean = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getServiceInfo(component, PackageManager.ComponentInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getServiceInfo(component, 0)
        }
        true
    } catch (_: Exception) {
        false
    }
}
