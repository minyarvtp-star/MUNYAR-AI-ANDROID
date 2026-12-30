package ai.munyar.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.atomic.AtomicReference

/**
 * Opt-in UI bridge. Data is read only on explicit request and remains in memory.
 * It never records, uploads, or logs screen text.
 */
class MunyarAccessibilityService : AccessibilityService() {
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

    override fun onDestroy() {
        serviceRef.compareAndSet(this, null)
        super.onDestroy()
    }

    fun visibleSummary(): String {
        val root = rootInActiveWindow ?: return "لا توجد شاشة تطبيق قابلة للفحص حالياً."
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg in BLOCKED_PACKAGES || root.isPassword) return "هذه شاشة حساسة؛ تم حظر فحصها."
        if (pkg !in ALLOWED_PACKAGES) return "هذا التطبيق غير مضاف إلى قائمة التطبيقات المسموح بفحصها."
        val out = ArrayList<String>(40)
        collect(root, out, 0)
        return buildString {
            append("التطبيق: ").append(pkg).append('\n')
            out.take(40).forEach { append("- ").append(it).append('\n') }
        }.take(5000)
    }

    fun clickVisibleText(raw: String): Boolean {
        val target = raw.trim().take(100)
        if (target.length < 2) return false
        val blockedLabels = listOf(
            "send", "submit", "post", "publish", "share", "buy", "purchase", "pay",
            "transfer", "delete", "confirm", "call", "إرسال", "ارسال", "نشر",
            "مشاركة", "شراء", "دفع", "تحويل", "حذف", "تأكيد", "اتصال"
        )
        if (blockedLabels.any { target.equals(it, ignoreCase = true) }) return false
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root)) return false
            val matches = root.findAccessibilityNodeInfosByText(target).orEmpty()
            try {
                val candidates = matches.filter { candidate ->
                    candidate.isVisibleToUser && candidate.isEnabled && !candidate.isPassword &&
                        (candidate.isClickable || candidate.parent?.isClickable == true)
                }
                // Refuse ambiguous labels rather than guessing which control the user meant.
                if (candidates.size != 1) return false
                val node = candidates.single()
                if (node.isClickable) node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                else {
                    val parent = node.parent ?: return false
                    try { parent.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                    finally { parent.recycle() }
                }
            } finally {
                matches.forEach { it.recycle() }
            }
        } finally {
            root.recycle()
        }
    }

    fun setFocusedText(raw: String): Boolean {
        val value = raw.take(500)
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root)) return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (!focused.isVisibleToUser || !focused.isEditable || focused.isPassword || isSensitiveField(focused)) return false
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                }
                focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally {
                focused.recycle()
            }
        } finally {
            root.recycle()
        }
    }

    fun scroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root)) return false
            val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            scrollFirstAvailable(root, action, 0)
        } finally {
            root.recycle()
        }
    }

    private fun isSensitiveField(node: AccessibilityNodeInfo): Boolean {
        val markers = listOf("password", "passwd", "passcode", "otp", "one-time", "verification",
            "security code", "pin", "رمز", "كلمة المرور", "كلمه المرور", "تحقق", "مصادقة",
            "رمز التحقق", "رمز التأكيد", "الرقم السري")
        val metadata = listOfNotNull(
            node.viewIdResourceName,
            node.hintText?.toString(),
            node.contentDescription?.toString(),
            node.text?.toString()
        ).joinToString(" ").lowercase()
        return markers.any { metadata.contains(it) }
    }

    private fun isAllowedRoot(root: AccessibilityNodeInfo): Boolean {
        val pkg = root.packageName?.toString().orEmpty()
        return pkg in ALLOWED_PACKAGES && pkg !in BLOCKED_PACKAGES && !root.isPassword
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 12 || out.size >= 40 || !node.isVisibleToUser) return
        if (!node.isPassword) {
            val label = (node.text?.toString() ?: node.contentDescription?.toString()).orEmpty().trim()
            if (label.isNotBlank() && label.length <= 180) {
                val role = when {
                    node.isEditable -> "حقل"
                    node.isClickable -> "زر"
                    else -> "عنصر"
                }
                out += "$role: $label"
            }
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { child ->
            collect(child, out, depth + 1)
            child.recycle()
        }
    }

    private fun scrollFirstAvailable(node: AccessibilityNodeInfo, action: Int, depth: Int): Boolean {
        if (depth > 10 || !node.isVisibleToUser) return false
        if (node.isScrollable && node.performAction(action)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val handled = try { scrollFirstAvailable(child, action, depth + 1) } finally { child.recycle() }
            if (handled) return true
        }
        return false
    }

    companion object {
        private val serviceRef = AtomicReference<MunyarAccessibilityService?>(null)
        private val ALLOWED_PACKAGES = setOf(
            "com.facebook.katana", "com.facebook.lite", "com.instagram.android",
            "com.whatsapp", "com.google.android.youtube", "com.android.chrome",
            "org.telegram.messenger", "com.google.android.apps.maps"
        )
        private val BLOCKED_PACKAGES = setOf(
            "com.android.settings", "com.android.vending", "com.google.android.gms"
        )
        fun isEnabled(): Boolean = serviceRef.get() != null
        fun inspect(): String? = serviceRef.get()?.visibleSummary()
        fun click(text: String): Boolean = serviceRef.get()?.clickVisibleText(text) == true
        fun type(text: String): Boolean = serviceRef.get()?.setFocusedText(text) == true
        fun scroll(forward: Boolean): Boolean = serviceRef.get()?.scroll(forward) == true
    }
}