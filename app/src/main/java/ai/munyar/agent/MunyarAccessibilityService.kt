package ai.munyar.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.WindowManager
import android.view.Gravity
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicReference

/** Explicitly opt-in UI bridge. Screen content is read on demand and never persisted or logged. */
class MunyarAccessibilityService : AccessibilityService() {
    private var indicator: TextView? = null
    private val indicatorHandler = Handler(Looper.getMainLooper())
    private var indicatorHide: Runnable? = null
    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceRef.set(this)
        serviceInfo = serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() { hideTaskIndicatorOnMain(); serviceRef.compareAndSet(this, null); super.onDestroy() }

    private fun renderTaskIndicator(message: String) {
        val safe = message.trim().take(90)
        indicatorHandler.post { renderTaskIndicatorOnMain(safe) }
    }

    private fun renderTaskIndicatorOnMain(safe: String) {
        if (safe.isBlank()) { hideTaskIndicator(); return }
        val label = indicator ?: TextView(this).also { view ->
            view.setTextColor(Color.WHITE)
            view.textSize = 12f
            view.typeface = Typeface.DEFAULT_BOLD
            view.setPadding(18, 13, 18, 13)
            view.background = GradientDrawable().apply {
                setColor(Color.rgb(14, 34, 57))
                cornerRadius = 34f
                setStroke(2, Color.rgb(93, 228, 208))
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START; x = 16; y = 150 }
            runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).addView(view, params) }
                .onFailure { return }
            indicator = view
            view
        }
        label.text = "➤  MUNYAR يعمل الآن\n$safe"
        indicatorHide?.let(indicatorHandler::removeCallbacks)
        val hide = Runnable { hideTaskIndicatorOnMain() }
        indicatorHide = hide
        indicatorHandler.postDelayed(hide, 2600)
    }

    private fun hideTaskIndicator() {
        indicatorHandler.post { hideTaskIndicatorOnMain() }
    }

    private fun hideTaskIndicatorOnMain() {
        indicatorHide?.let(indicatorHandler::removeCallbacks)
        indicatorHide = null
        indicator?.let { view -> runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(view) } }
        indicator = null
    }

    fun isCurrentScreenSafe(): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            val packageName = root.packageName?.toString().orEmpty().lowercase()
            val highRiskApp = listOf("bank", "wallet", "payment", "finance", "crypto", "paypal",
                "venmo", "revolut", "wise", "zelle", "paytm", "mada", "cash").any(packageName::contains)
            isAllowedRoot(root) && !highRiskApp && !containsSensitiveContent(root, 0)
        } finally { root.recycle() }
    }

    fun visibleSummary(): String {
        val root = rootInActiveWindow ?: return "لا توجد شاشة تطبيق قابلة للفحص حالياً."
        return try {
            val pkg = root.packageName?.toString().orEmpty()
            if (!isAllowedRoot(root) || containsSensitiveContent(root, 0)) return "هذه الشاشة تحتوي على بيانات حساسة أو تابعة للنظام؛ تم حظر فحصها."
            val out = ArrayList<String>(60)
            collect(root, out, 0)
            buildString {
                append("التطبيق: ").append(pkg).append('\n')
                out.take(60).forEach { append("- ").append(it).append('\n') }
            }.take(6000)
        } finally { root.recycle() }
    }

    fun clickVisibleText(raw: String): Boolean {
        val target = raw.trim().take(100)
        if (target.length < 2 || isRiskyActionLabel(target)) return false
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root) || containsSensitiveContent(root, 0)) return false
            val matches = root.findAccessibilityNodeInfosByText(target).orEmpty()
            try {
                val candidates = matches.filter { candidate ->
                    if (!candidate.isVisibleToUser || !candidate.isEnabled || candidate.isPassword) false
                    else if (candidate.isClickable) true
                    else {
                        val parent = candidate.parent ?: return@filter false
                        try { parent.isVisibleToUser && parent.isEnabled && parent.isClickable }
                        finally { parent.recycle() }
                    }
                }
                if (candidates.size != 1) return false
                val node = candidates.single()
                if (node.isClickable) node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                else {
                    val parent = node.parent ?: return false
                    try { parent.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                    finally { parent.recycle() }
                }
            } finally { matches.forEach { it.recycle() } }
        } finally { root.recycle() }
    }

    fun setFocusedText(raw: String): Boolean {
        val value = raw.take(500)
        if (value.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root) || containsSensitiveContent(root, 0)) return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (!focused.isVisibleToUser || !focused.isEditable || focused.isPassword ||
                    !hasSafeFieldMetadata(focused)) return false
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                }
                focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally { focused.recycle() }
        } finally { root.recycle() }
    }

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun scroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root) || containsSensitiveContent(root, 0)) return false
            val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            scrollFirstAvailable(root, action, 0)
        } finally { root.recycle() }
    }

    private fun containsSensitiveContent(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 14 || !node.isVisibleToUser) return false
        if (node.isPassword || (node.isEditable && !hasSafeFieldMetadata(node))) return true
        val text = listOfNotNull(node.viewIdResourceName, node.hintText?.toString(),
            node.contentDescription?.toString(), node.text?.toString()).joinToString(" ").lowercase()
        val sensitive = listOf("password", "passwd", "passcode", "otp", "one-time", "verification",
            "security code", "pin", "رمز التحقق", "رمز التأكيد", "كلمة المرور", "كلمه المرور",
            "الرقم السري", "cvv", "cvc", "iban", "card number", "رقم البطاقة", "الرقم الوطني")
        if (sensitive.any { text.contains(it) }) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = try { containsSensitiveContent(child, depth + 1) } finally { child.recycle() }
            if (found) return true
        }
        return false
    }

    private fun hasSafeFieldMetadata(node: AccessibilityNodeInfo): Boolean {
        val metadata = listOfNotNull(node.viewIdResourceName, node.hintText?.toString(),
            node.contentDescription?.toString(), node.text?.toString()).joinToString(" ").lowercase()
        if (metadata.isBlank()) return false
        val markers = listOf("password", "passwd", "passcode", "otp", "one-time", "verification",
            "security code", "pin", "رمز", "كلمة المرور", "كلمه المرور", "تحقق", "مصادقة",
            "رمز التحقق", "رمز التأكيد", "الرقم السري", "بطاقة", "card number", "cvv", "cvc", "iban")
        return markers.none { metadata.contains(it) }
    }

    private fun isRiskyActionLabel(label: String): Boolean {
        val normalized = label.trim().lowercase()
        val markers = listOf("send", "submit", "post", "publish", "share", "buy", "purchase", "pay",
            "transfer", "delete", "confirm", "call", "ارسال", "إرسال", "نشر", "مشاركة", "شراء",
            "دفع", "تحويل", "حذف", "تأكيد", "اتصال", "إتمام", "تأكيد الطلب")
        return markers.any { normalized == it || normalized.contains(it) }
    }

    private fun isAllowedRoot(root: AccessibilityNodeInfo): Boolean {
        val pkg = root.packageName?.toString().orEmpty()
        return pkg.isNotBlank() && pkg !in BLOCKED_PACKAGES && !root.isPassword
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 14 || out.size >= 60 || !node.isVisibleToUser) return
        if (!node.isPassword) {
            val label = (node.text?.toString() ?: node.contentDescription?.toString()).orEmpty().trim()
            if (label.isNotBlank() && label.length <= 220) {
                val role = when {
                    node.isEditable -> "حقل"
                    node.isClickable -> "زر"
                    node.isScrollable -> "قائمة قابلة للتمرير"
                    else -> "عنصر"
                }
                val id = node.viewIdResourceName?.takeLast(90)?.let { " [id:$it]" }.orEmpty()
                out += "$role: $label$id"
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try { collect(child, out, depth + 1) } finally { child.recycle() }
            if (out.size >= 60) break
        }
    }

    private fun scrollFirstAvailable(node: AccessibilityNodeInfo, action: Int, depth: Int): Boolean {
        if (depth > 12 || !node.isVisibleToUser) return false
        if (node.isScrollable && node.performAction(action)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val handled = try { scrollFirstAvailable(child, action, depth + 1) }
                finally { child.recycle() }
            if (handled) return true
        }
        return false
    }

    companion object {
        private val serviceRef = AtomicReference<MunyarAccessibilityService?>(null)
        private val BLOCKED_PACKAGES = setOf("com.android.systemui", "com.android.settings",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.packageinstaller", "com.google.android.packageinstaller", "com.google.android.gms")
        fun showTaskIndicator(message: String) { serviceRef.get()?.renderTaskIndicator(message) }
        fun hideTaskIndicator() { serviceRef.get()?.hideTaskIndicator() }
        fun isEnabled(): Boolean = serviceRef.get() != null
        fun isCurrentScreenSafe(): Boolean = serviceRef.get()?.isCurrentScreenSafe() == true
        fun inspect(): String? = serviceRef.get()?.visibleSummary()
        fun click(text: String): Boolean = serviceRef.get()?.clickVisibleText(text) == true
        fun type(text: String): Boolean = serviceRef.get()?.setFocusedText(text) == true
        fun scroll(forward: Boolean): Boolean = serviceRef.get()?.scroll(forward) == true
        fun goHome(): Boolean = serviceRef.get()?.goHome() == true
        fun pressBack(): Boolean = serviceRef.get()?.pressBack() == true
    }
}
