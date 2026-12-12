package com.cliperoo.app.wellbeing

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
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
import android.widget.LinearLayout
import android.widget.TextView
import com.cliperoo.app.ui.components.ClipperAppearance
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

internal fun overlayWindowAlpha(maximum: Float) = (maximum - .01f).coerceIn(0f, .99f)

internal fun overlayWindowFlags(touchable: Boolean): Int =
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

/** The character and speech stay passive. Only a separate, adjacent control strip accepts input. */
internal class LivingClipperWindow(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var controls: LinearLayout? = null
    private var expire: Runnable? = null
    @Volatile var showingAbove: String? = null
        private set
    @Volatile var windowState = "Hidden"
        private set
    @Volatile var lastError: String? = null
        private set

    private val paper = Color.rgb(255, 253, 245)
    private val ink = Color.rgb(21, 28, 23)
    private val outline = Color.rgb(81, 92, 75)

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    fun canShow(): Boolean = Settings.canDrawOverlays(context) &&
        context.getSystemService(PowerManager::class.java)?.isInteractive == true &&
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false &&
        !ClipperWorker.visible

    @android.annotation.SuppressLint("RtlHardcoded")
    private fun layout(manager: WindowManager, alpha: Float, touchable: Boolean, topOffset: Int = 0) =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            overlayWindowFlags(touchable),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.RIGHT
            this.alpha = alpha
            x = dp(8)
            y = dp(2) + topOffset
            if (Build.VERSION.SDK_INT >= 30) {
                flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                setFitInsetsTypes(0)
                val insets = manager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
                )
                x += insets.right
                y += insets.top
            }
            title = if (touchable) "Living Clipper choices" else "Living Clipper"
        }

    private fun card(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), outline)
    }

    // Living Clipper attaches to the physical right edge in every locale.
    @android.annotation.SuppressLint("RtlHardcoded")
    fun show(message: ClipperNotificationMessage, packageName: String, test: Boolean = false): Boolean {
        if (root != null) return false
        if (!canShow()) {
            lastError = "Permission, screen or foreground unavailable"
            return false
        }
        try {
            val maxOpacity = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
            } else 1f
            val passiveAlpha = overlayWindowAlpha(maxOpacity)
            if (passiveAlpha <= 0f) {
                lastError = "Android does not allow touch-through opacity"
                return false
            }
            val manager = checkNotNull(windows)
            val question = message.category == AlertCategory.INTENTION
            val width = minOf(dp(218), context.resources.displayMetrics.widthPixels / 2 + dp(28))
            val view = FrameLayout(context)
            val bubble = TextView(context).apply {
                text = message.body
                setTextColor(ink)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                textSize = 15f
                maxWidth = width
                setPadding(dp(13), dp(9), dp(13), dp(9))
                background = card(paper, 12)
            }
            view.addView(bubble, FrameLayout.LayoutParams(
                if (question) width else FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.RIGHT
            ).apply { topMargin = dp(48) })
            val pointer = View(context).apply { setBackgroundColor(paper); rotation = 45f }
            view.addView(pointer, FrameLayout.LayoutParams(dp(11), dp(11), Gravity.TOP or Gravity.RIGHT).apply {
                topMargin = dp(43); rightMargin = dp(32)
            })
            val material = ClipperAppearance.read(context)
            val clipper = ImageView(context).apply {
                setImageResource(clipperDrawableFor(message.mood, material))
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = material.title
            }
            view.addView(clipper, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.TOP or Gravity.RIGHT))
            val animate = ValueAnimator.areAnimatorsEnabled()
            if (animate) {
                clipper.translationY = -dp(28).toFloat()
                bubble.alpha = 0f
                pointer.alpha = 0f
            }
            manager.addView(view, layout(manager, passiveAlpha, touchable = false))
            root = view
            showingAbove = packageName
            if (question) {
                view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                val strip = questionControls(width) { choice ->
                    if (root !== view || controls == null) return@questionControls
                    if (!canShow() || choice == null) {
                        finish(view, animate)
                        return@questionControls
                    }
                    // Release the choices before recording a response so repeat taps cannot act.
                    removeControls()
                    val reply = NotificationResponses.answerOverlay(context, packageName, choice, live = !test)
                    if (reply == null) finish(view, animate)
                    else {
                        bubble.text = reply
                        windowState = "Showing reply"
                        schedule(view, animate, InterventionTiming.REPLY_VISIBLE)
                    }
                }
                // Outside these three rows touches reach the foreground app, including the speech panel.
                manager.addView(strip, layout(manager, 1f, touchable = true, topOffset = view.measuredHeight))
                controls = strip
            }
            windowState = if (question) "Showing question" else "Showing passive message"
            lastError = null
            if (animate) {
                clipper.animate().translationY(0f).setDuration(250).start()
                bubble.animate().alpha(1f).setStartDelay(160).setDuration(220).start()
                pointer.animate().alpha(1f).setStartDelay(160).setDuration(220).start()
            }
            schedule(view, animate, if (question) InterventionTiming.QUESTION_VISIBLE else InterventionTiming.PASSIVE_VISIBLE,
                question)
            return true
        } catch (error: RuntimeException) {
            lastError = "Overlay window unavailable · ${error.javaClass.simpleName}"
            remove()
            return false
        }
    }

    private fun questionControls(width: Int, answer: (ClipperChoice?) -> Unit) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = width
            fun button(label: String, onClick: () -> Unit) = TextView(context).apply {
                text = label
                textSize = 14f
                setTextColor(ink)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                background = card(Color.rgb(226, 238, 219), 5)
                filterTouchesWhenObscured = true
                isFocusable = true
                setOnClickListener { onClick() }
                setAccessibilityDelegate(object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.className = android.widget.Button::class.java.name
                    }
                })
            }
            listOf(ClipperChoice.SPECIFIC, ClipperChoice.BREAK).forEach { choice ->
                addView(button(choice.label) { answer(choice) }, LinearLayout.LayoutParams(width, dp(48)))
            }
            val dismissWidth = dp(78)
            val bottom = LinearLayout(context)
            bottom.addView(button(ClipperChoice.UNSURE.label) { answer(ClipperChoice.UNSURE) },
                LinearLayout.LayoutParams(width - dismissWidth, dp(48)))
            bottom.addView(button("Dismiss") { answer(null) }, LinearLayout.LayoutParams(dismissWidth, dp(48)))
            addView(bottom)
        }

    private fun schedule(view: FrameLayout, animate: Boolean, duration: Int, question: Boolean = false) {
        expire?.let(handler::removeCallbacks)
        val timeout = if (Build.VERSION.SDK_INT >= 29) {
            val flags = AccessibilityManager.FLAG_CONTENT_TEXT or
                if (question) AccessibilityManager.FLAG_CONTENT_CONTROLS else 0
            context.getSystemService(AccessibilityManager::class.java)?.getRecommendedTimeoutMillis(duration, flags)
                ?: duration
        } else duration
        expire = Runnable { finish(view, animate) }.also { handler.postDelayed(it, timeout.toLong()) }
    }

    private fun finish(view: FrameLayout, animate: Boolean) {
        if (root !== view) return
        expire?.let(handler::removeCallbacks)
        expire = null
        removeControls()
        windowState = "Closing"
        if (animate) view.animate().alpha(0f).translationY(-dp(18).toFloat()).setDuration(250)
            .withEndAction { if (root === view) remove() }.start()
        else remove()
    }

    private fun removeControls() {
        val strip = controls ?: return
        controls = null
        detach(strip)
    }

    private fun detach(view: View) {
        runCatching { windows?.removeViewImmediate(view) }.onFailure {
            lastError = "Overlay removal · ${it.javaClass.simpleName}"
        }
    }

    fun remove() {
        expire?.let(handler::removeCallbacks)
        expire = null
        removeControls()
        val view = root ?: return
        root = null
        showingAbove = null
        windowState = "Hidden"
        view.animate().cancel()
        for (i in 0 until view.childCount) view.getChildAt(i).animate().cancel()
        detach(view)
    }
}
