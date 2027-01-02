package ai.munyar.agent

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Service
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/**
 * User-started circular MUNYAR launcher.
 * Press feedback is a short scale/ripple animation; it never captures audio or screen.
 * Long-press hides the floating launcher.
 */
class FloatingAssistantService : Service() {
    private var windowManager: WindowManager? = null
    private var bubble: View? = null
    private var launching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val orange = Color.rgb(255, 129, 38)
        val dark = Color.rgb(12, 10, 8)
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            colors = intArrayOf(Color.rgb(255, 160, 76), orange, Color.rgb(155, 65, 15))
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = 92f
            setStroke(2, Color.rgb(255, 190, 126))
        }
        val ripple = RippleDrawable(
            ColorStateList.valueOf(Color.argb(95, 255, 220, 185)),
            shape,
            GradientDrawable().apply {
                this.shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
        )
        val open = TextView(this).apply {
            text = "M"
            contentDescription = "فتح مساعد MUNYAR"
            gravity = Gravity.CENTER
            setTextColor(dark)
            textSize = 23f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            background = ripple
            elevation = 12f
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (launching) return@setOnClickListener
                launching = true
                animate().cancel()
                animate().scaleX(0.82f).scaleY(0.82f).setDuration(85).withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(145)
                        .setListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                launching = false
                                val launch = Intent(this@FloatingAssistantService, MainActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    .putExtra(MainActivity.EXTRA_START_VOICE, true)
                                startActivity(launch)
                                animate().setListener(null)
                            }
                        }).start()
                }.start()
            }
            setOnLongClickListener {
                stopSelf()
                true
            }
        }
        val size = (58 * resources.displayMetrics.density).toInt()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = (14 * resources.displayMetrics.density).toInt()
        }
        bubble = open
        runCatching { windowManager?.addView(open, params) }.onFailure { stopSelf() }
    }

    override fun onDestroy() {
        bubble?.let { view -> runCatching { windowManager?.removeView(view) } }
        bubble = null
        super.onDestroy()
    }
}
