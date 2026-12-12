package com.cliperoo.app.wellbeing

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.cliperoo.app.ui.components.clipperDrawableFor
import kotlin.math.roundToInt

internal object LivingClipperPreference {
    fun enabled(context: Context) = context.getSharedPreferences("living_clipper", Context.MODE_PRIVATE)
        .getBoolean("enabled", false)

    fun set(context: Context, enabled: Boolean) {
        context.getSharedPreferences("living_clipper", Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled).apply()
    }
}

/** Fold foreground transitions in timestamp order. An unknown foreground never qualifies. */
internal fun overlayForeground(events: List<UsageEventRecord>, starting: String? = null): String? {
    var active = starting
    events.sortedBy { it.timestampMs }.forEach { event ->
        when (event.type) {
            UsageTransitionType.FOREGROUND_RESUMED -> active = event.packageName
            UsageTransitionType.FOREGROUND_PAUSED, UsageTransitionType.ACTIVITY_STOPPED ->
                if (active == event.packageName) active = null
            UsageTransitionType.SCREEN_NON_INTERACTIVE, UsageTransitionType.KEYGUARD_SHOWN,
            UsageTransitionType.DEVICE_SHUTDOWN, UsageTransitionType.DEVICE_STARTUP -> active = null
            UsageTransitionType.SCREEN_INTERACTIVE -> Unit
        }
    }
    return active
}

private val sensitivePackage = Regex(
    "bank|wallet|payment|paypal|venmo|cashapp|revolut|wise|finance|credit|broker|crypto|" +
        "hsbc|barclays|natwest|wellsfargo|jpmc|chase|citibank|americanexpress|banca|raiffeisen|btpay|" +
        "credential|auth|password|passkey|keepass|bitwarden|lastpass|dashlane|1password|keychain|" +
        "duosecurity|microsoft[.]aad|permission|systemui|settings|packageinstaller|[.]pay([.]|$)|[.]gms([.]|$)"
)

internal fun overlayPackageAllowed(active: String?, selected: Set<String>, ownPackage: String): Boolean {
    if (active == null || active == ownPackage || active !in selected) return false
    val name = active.lowercase()
    return !name.startsWith("com.android.") && !name.startsWith("android.") &&
        name != "android" && !sensitivePackage.containsMatchIn(name)
}

internal fun overlayWindowAlpha(maximum: Float) = minOf(.92f, maximum - .06f).coerceIn(0f, .92f)

/** Service-owned window. Every window and animation operation runs on the main thread. */
internal class LivingClipperWindow(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var expire: Runnable? = null
    @Volatile var showingAbove: String? = null
        private set
    @Volatile var lastError: String? = null
        private set

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun canShow(): Boolean = Settings.canDrawOverlays(context) &&
        context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false &&
        !ClipperWorker.visible

    // The requested position is the physical right edge in every locale.
    @android.annotation.SuppressLint("RtlHardcoded")
    fun show(message: ClipperNotificationMessage, packageName: String): Boolean {
        if (root != null) return false
        if (!canShow()) {
            lastError = "Permission, screen or foreground unavailable"
            return false
        }
        try {
            val maxOpacity = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
            } else 1f
            val windowAlpha = overlayWindowAlpha(maxOpacity)
            if (windowAlpha <= 0f) {
                lastError = "Android does not allow touch-through opacity"
                return false
            }
            val manager = checkNotNull(windows)
            val layout = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.RIGHT
                alpha = windowAlpha
                x = dp(8)
                y = dp(2)
                if (Build.VERSION.SDK_INT >= 30) {
                    flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    setFitInsetsTypes(0)
                    val insets = manager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                        WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
                    )
                    x += insets.right
                    y += insets.top
                }
                title = "Living Clipper"
            }
            val view = FrameLayout(context)
            val bubble = TextView(context).apply {
                text = message.body
                setTextColor(Color.rgb(38, 41, 37))
                textSize = 14f
                maxWidth = dp(206)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.rgb(255, 253, 247))
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.rgb(195, 190, 173))
                }
            }
            view.addView(bubble, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.RIGHT
            ).apply { topMargin = dp(42); rightMargin = dp(16) })
            val pointer = View(context).apply { setBackgroundColor(Color.rgb(255, 253, 247)); rotation = 45f }
            view.addView(pointer, FrameLayout.LayoutParams(dp(9), dp(9), Gravity.TOP or Gravity.RIGHT).apply {
                topMargin = dp(38); rightMargin = dp(32)
            })
            val clipper = ImageView(context).apply {
                setImageResource(clipperDrawableFor(message.mood))
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Clipper"
            }
            view.addView(clipper, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP or Gravity.RIGHT))
            val animate = ValueAnimator.areAnimatorsEnabled()
            if (animate) {
                clipper.translationY = -dp(28).toFloat()
                bubble.alpha = 0f
                pointer.alpha = 0f
            }
            manager.addView(view, layout)
            root = view
            showingAbove = packageName
            lastError = null
            if (animate) {
                clipper.animate().translationY(0f).setDuration(250).start()
                bubble.animate().alpha(1f).setStartDelay(160).setDuration(220).start()
                pointer.animate().alpha(1f).setStartDelay(160).setDuration(220).start()
            }
            val accessibility = context.getSystemService(AccessibilityManager::class.java)
            val readingTime = if (Build.VERSION.SDK_INT >= 29) {
                accessibility?.getRecommendedTimeoutMillis(5_000, AccessibilityManager.FLAG_CONTENT_TEXT) ?: 5_000
            } else 5_000
            expire = Runnable {
                if (root === view) {
                    if (animate) view.animate().alpha(0f).translationY(-dp(18).toFloat()).setDuration(250)
                        .withEndAction { if (root === view) remove() }.start()
                    else remove()
                }
            }.also { handler.postDelayed(it, readingTime.toLong()) }
            return true
        } catch (error: RuntimeException) {
            lastError = "Overlay window unavailable · ${error.javaClass.simpleName}"
            remove()
            return false
        }
    }

    fun remove() {
        expire?.let(handler::removeCallbacks)
        expire = null
        val view = root ?: return
        root = null
        showingAbove = null
        view.animate().cancel()
        for (i in 0 until view.childCount) view.getChildAt(i).animate().cancel()
        runCatching { windows?.removeViewImmediate(view) }.onFailure {
            lastError = "Overlay removal · ${it.javaClass.simpleName}"
        }
    }
}
