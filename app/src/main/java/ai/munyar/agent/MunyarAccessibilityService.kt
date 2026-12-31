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
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator
import android.view.View
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicReference

/** Explicitly opt-in UI bridge. Screen content is read on demand and never persisted or logged. */
class MunyarAccessibilityService : AccessibilityService() {
    private var indicator: PointerView? = null
    private var indicatorParams: WindowManager.LayoutParams? = null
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
    private val mapRefresh = Runnable { captureScreenMap() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                indicatorHandler.removeCallbacks(mapRefresh)
                indicatorHandler.postDelayed(mapRefresh, 220)
            }
        }
    }
    override fun onInterrupt() = Unit
    override fun onDestroy() { hideTaskIndicatorOnMain(); serviceRef.compareAndSet(this, null); super.onDestroy() }

    private enum class PointerPhase { MOVE, TAP, HOLD }

    private class PointerView(context: android.content.Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 210, 190); style = Paint.Style.FILL }
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2.5f }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 210, 190); style = Paint.Style.STROKE; strokeWidth = 3.5f }
        var phase = PointerPhase.MOVE
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val pointer = Path().apply { moveTo(5f, 4f); lineTo(5f, 39f); lineTo(14f, 30f); lineTo(21f, 43f); lineTo(27f, 40f); lineTo(20f, 27f); lineTo(33f, 26f); close() }
            canvas.drawPath(pointer, fill); canvas.drawPath(pointer, edge)
            if (phase != PointerPhase.MOVE) canvas.drawCircle(20f, 20f, if (phase == PointerPhase.TAP) 16f else 19f, ring)
        }
    }

    private fun renderTaskIndicator(message: String) {
        val metrics = resources.displayMetrics
        showPointerOnMain(metrics.widthPixels / 2, metrics.heightPixels / 2, PointerPhase.MOVE)
    }

    /** Must be called on the main thread. The overlay is a real, non-touchable pointer. */
    private fun movePointerNow(x: Int, y: Int, phase: PointerPhase) {
        val size = (48f * resources.displayMetrics.density).toInt()
        val view = indicator ?: PointerView(this).also { v ->
            val params = WindowManager.LayoutParams(
                size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START; this.x = 0; this.y = 0 }
            try { (getSystemService(WINDOW_SERVICE) as WindowManager).addView(v, params) }
            catch (_: Exception) { return }
            indicatorParams = params
            indicator = v
            v
        }
        view.phase = phase
        indicatorParams?.let { params ->
            params.x = (x - size / 3).coerceIn(0, (resources.displayMetrics.widthPixels - size).coerceAtLeast(0))
            params.y = (y - size / 3).coerceIn(0, (resources.displayMetrics.heightPixels - size).coerceAtLeast(0))
            runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).updateViewLayout(view, params) }
        }
        view.invalidate()
    }

    private fun showPointerOnMain(x: Int, y: Int, phase: PointerPhase) {
        indicatorHandler.post {
            movePointerNow(x, y, phase)
            indicatorHide?.let(indicatorHandler::removeCallbacks)
            val hide = Runnable { hideTaskIndicatorOnMain() }
            indicatorHide = hide
            indicatorHandler.postDelayed(hide, 900)
        }
    }

    /** Smoothly moves the on-screen cursor; no labels, status text, or touch interception. */
    private fun animatePointerOnMain(sx: Float, sy: Float, ex: Float, ey: Float, durationMs: Long, phase: PointerPhase, onEnd: () -> Unit = {}) {
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs.coerceIn(80, 700)
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                val t = animation.animatedValue as Float
                movePointerNow((sx + (ex - sx) * t).toInt(), (sy + (ey - sy) * t).toInt(), phase)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    movePointerNow(ex.toInt(), ey.toInt(), phase)
                    onEnd()
                }
            })
        }
        animator.start()
    }

    fun movePointer(x: Float, y: Float, phase: String = "move") {
        val w = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
        val h = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
        val state = when (phase) { "tap" -> PointerPhase.TAP; "hold" -> PointerPhase.HOLD; else -> PointerPhase.MOVE }
        showPointerOnMain((x.coerceIn(0f, 1f) * w).toInt(), (y.coerceIn(0f, 1f) * h).toInt(), state)
    }

    /** Called from the task worker so the pointer reaches the target before semantic click. */
    private fun animatePointerToBlocking(x: Int, y: Int) {
        val latch = java.util.concurrent.CountDownLatch(1)
        indicatorHandler.post {
            val size = (48f * resources.displayMetrics.density).toInt()
            val sx = indicatorParams?.let { it.x + size / 3 }?.toFloat()
                ?: (resources.displayMetrics.widthPixels / 2f)
            val sy = indicatorParams?.let { it.y + size / 3 }?.toFloat()
                ?: (resources.displayMetrics.heightPixels / 2f)
            animatePointerOnMain(sx, sy, x.toFloat(), y.toFloat(), 150, PointerPhase.MOVE) {
                movePointerNow(x, y, PointerPhase.TAP)
                latch.countDown()
            }
        }
        try { latch.await(700, java.util.concurrent.TimeUnit.MILLISECONDS) }
        catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }

    private fun dispatchTouch(x: Float, y: Float, durationMs: Long): Boolean {
        if (!isCurrentScreenSafe() || x !in 0f..1f || y !in 0f..1f) return false
        val w = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
        val h = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
        val px = x * w
        val py = y * h
        if (isSensitiveTargetAt(px.toInt(), py.toInt())) return false
        val latch = java.util.concurrent.CountDownLatch(1)
        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
        indicatorHandler.post {
            val startX = indicatorParams?.let { it.x + (48f * resources.displayMetrics.density / 3f).toInt() }?.toFloat() ?: (w / 2f)
            val startY = indicatorParams?.let { it.y + (48f * resources.displayMetrics.density / 3f).toInt() }?.toFloat() ?: (h / 2f)
            animatePointerOnMain(startX, startY, px, py, 150, if (durationMs > 200) PointerPhase.HOLD else PointerPhase.MOVE) {
                movePointerNow(px.toInt(), py.toInt(), if (durationMs > 200) PointerPhase.HOLD else PointerPhase.TAP)
                val path = Path().apply { moveTo(px, py); lineTo(px + 0.5f, py + 0.5f) }
                val gesture = android.accessibilityservice.GestureDescription.Builder()
                    .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(80, 2500)))
                    .build()
                val accepted = dispatchGesture(gesture, object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                        completed.set(true)
                        showPointerOnMain(px.toInt(), py.toInt(), PointerPhase.TAP)
                        latch.countDown()
                    }
                    override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) { latch.countDown() }
                }, null)
                if (!accepted) latch.countDown()
            }
        }
        return try { latch.await(4000, java.util.concurrent.TimeUnit.MILLISECONDS) && completed.get() }
        catch (_: InterruptedException) { Thread.currentThread().interrupt(); false }
    }

    fun tapAt(x: Float, y: Float): Boolean = dispatchTouch(x, y, 90)
    fun longPressAt(x: Float, y: Float, durationMs: Long): Boolean = dispatchTouch(x, y, durationMs.coerceIn(500, 2500))

    fun swipeAt(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long): Boolean {
        if (!isCurrentScreenSafe() || startX !in 0f..1f || startY !in 0f..1f ||
            endX !in 0f..1f || endY !in 0f..1f) return false
        val w = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
        val h = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
        val sx = startX.coerceIn(0f, 1f) * w; val sy = startY.coerceIn(0f, 1f) * h
        val ex = endX.coerceIn(0f, 1f) * w; val ey = endY.coerceIn(0f, 1f) * h
        if (isSensitiveTargetAt(sx.toInt(), sy.toInt()) || isSensitiveTargetAt(ex.toInt(), ey.toInt())) return false
        val path = Path().apply { moveTo(sx, sy); lineTo(ex, ey) }
        val latch = java.util.concurrent.CountDownLatch(1)
        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
        indicatorHandler.post {
            movePointerNow(sx.toInt(), sy.toInt(), PointerPhase.MOVE)
            val duration = durationMs.coerceIn(150, 1800)
            val gesture = android.accessibilityservice.GestureDescription.Builder()
                .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, duration))
                .build()
            val accepted = dispatchGesture(gesture, object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: android.accessibilityservice.GestureDescription?) {
                    completed.set(true)
                    movePointerNow(ex.toInt(), ey.toInt(), PointerPhase.TAP)
                    indicatorHide?.let(indicatorHandler::removeCallbacks)
                    val hide = Runnable { hideTaskIndicatorOnMain() }
                    indicatorHide = hide
                    indicatorHandler.postDelayed(hide, 900)
                    latch.countDown()
                }
                override fun onCancelled(gestureDescription: android.accessibilityservice.GestureDescription?) { latch.countDown() }
            }, null)
            if (!accepted) latch.countDown()
            else animatePointerOnMain(sx, sy, ex, ey, duration, PointerPhase.MOVE)
        }
        return try { latch.await(4500, java.util.concurrent.TimeUnit.MILLISECONDS) && completed.get() }
        catch (_: InterruptedException) { Thread.currentThread().interrupt(); false }
    }

    private fun hideTaskIndicator() { indicatorHandler.post { hideTaskIndicatorOnMain() } }

    private fun hideTaskIndicatorOnMain() {
        indicatorHide?.let(indicatorHandler::removeCallbacks)
        indicatorHide = null
        indicator?.let { view -> runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(view) } }
        indicator = null
        indicatorParams = null
    }

    fun isCurrentScreenSafe(): Boolean {
        val root = rootInActiveWindow ?: return false
        return try { isAllowedRoot(root) } finally { root.recycle() }
    }

    /** Blocks model-bound screen frames when the visible UI exposes payment or secret fields. */
    fun isSafeForVisualStreaming(): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            isAllowedRoot(root) && !containsSensitiveVisualContent(root, 0)
        } finally { root.recycle() }
    }

    /** Accessibility inspection can redact password nodes while still exposing safe UI controls. */
    fun isSafeForAccessibilityInspection(): Boolean {
        val root = rootInActiveWindow ?: return false
        return try { isAllowedRoot(root) && !containsFinalTransactionContent(root, 0) }
        finally { root.recycle() }
    }

    private fun containsFinalTransactionContent(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 18 || !node.isVisibleToUser) return false
        val metadata = listOfNotNull(node.text?.toString(), node.contentDescription?.toString(),
            node.hintText?.toString(), node.viewIdResourceName).joinToString(" ")
        if (isPurchasePaymentMarker(metadata)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = try { containsFinalTransactionContent(child, depth + 1) }
                finally { child.recycle() }
            if (found) return true
        }
        return false
    }

    private fun containsSensitiveVisualContent(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 18 || !node.isVisibleToUser) return false
        if (node.isPassword) return true
        val metadata = listOfNotNull(node.text?.toString(), node.contentDescription?.toString(),
            node.hintText?.toString(), node.viewIdResourceName).joinToString(" ")
        val secretMarkers = listOf("password", "passcode", "one-time", "verification code",
            "security code", "otp", "cvv", "cvc", "كلمة المرور", "الرقم السري",
            "رمز التحقق", "رمز التأكيد", "رمز لمرة واحدة", "رمز otp")
        if (isPurchasePaymentMarker(metadata) || secretMarkers.any(metadata.lowercase()::contains)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = try { containsSensitiveVisualContent(child, depth + 1) }
                finally { child.recycle() }
            if (found) return true
        }
        return false
    }

    fun visibleSummary(): String {
        val root = rootInActiveWindow ?: return "لا توجد شاشة تطبيق قابلة للفحص حالياً."
        return try {
            val pkg = root.packageName?.toString().orEmpty()
            if (!isAllowedRoot(root)) return "هذه الشاشة محمية؛ تم حظر فحصها."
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
            if (!isAllowedRoot(root)) return false
            val matches = root.findAccessibilityNodeInfosByText(target).orEmpty()
            try {
                val candidates = matches.filter { candidate ->
                    val candidateLabel = listOfNotNull(candidate.text?.toString(), candidate.contentDescription?.toString()).joinToString(" ")
                    if (!candidate.isVisibleToUser || !candidate.isEnabled || candidate.isPassword ||
                        isRiskyActionLabel(candidateLabel) || hasRiskyClickableAncestor(candidate)) false
                    else if (candidate.isClickable) true
                    else {
                        val parent = candidate.parent ?: return@filter false
                        try { parent.isVisibleToUser && parent.isEnabled && parent.isClickable }
                        finally { parent.recycle() }
                    }
                }
                val node = ScreenTargetResolver.uniqueMatch(candidates, target) { candidate ->
                    listOfNotNull(candidate.text?.toString(), candidate.contentDescription?.toString()).joinToString(" ")
                } ?: return false
                val bounds = android.graphics.Rect(); node.getBoundsInScreen(bounds)
                if (bounds.isEmpty || bounds.width() <= 0 || bounds.height() <= 0) return false
                // Prefer semantic Android click actions. If a custom icon exposes no working
                // click action, fall back to a real coordinate gesture at its visible bounds.
                // Move the visible pointer to the resolved target before dispatching the click.
                animatePointerToBlocking(bounds.centerX(), bounds.centerY())
                val clicked = if (node.isClickable) {
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } else {
                    var ancestor = node.parent
                    var handled = false
                    var depth = 0
                    while (ancestor != null && depth++ < 6 && !handled) {
                        handled = ancestor.isVisibleToUser && ancestor.isEnabled && ancestor.isClickable &&
                            ancestor.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        val parent = ancestor.parent
                        ancestor.recycle()
                        ancestor = parent
                    }
                    ancestor?.recycle()
                    handled
                }
                if (clicked) {
                    true
                } else {
                    val width = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
                    val height = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
                    tapAt(bounds.centerX() / width, bounds.centerY() / height)
                }
            } finally { matches.forEach { it.recycle() } }
        } finally { root.recycle() }
    }

    /** Resolves a fresh numbered screen marker to a semantic click or guarded coordinate fallback. */
    fun clickMarker(markerId: Int, expectedRevision: Long): Boolean {
        if (markerId !in 1..260 || expectedRevision <= 0L || !isSafeForAccessibilityInspection()) return false
        val fresh = captureScreenMap()
        val map = runCatching { org.json.JSONObject(fresh) }.getOrNull() ?: return false
        if (map.optLong("revision", -1L) != expectedRevision) return false
        val elements = map.optJSONArray("accessibility") ?: return false
        val target = (0 until elements.length()).asSequence()
            .mapNotNull(elements::optJSONObject)
            .firstOrNull { it.optInt("som_id", -1) == markerId } ?: return false
        val label = target.optString("label").trim()
        val viewId = target.optString("view_id").trim()
        if (label.isNotBlank() && !label.startsWith("[حقل") && clickVisibleText(label)) return true
        if (viewId.isNotBlank() && clickViewId(viewId)) return true
        val x = target.optDouble("x", -1.0) + target.optDouble("width", 0.0) / 2.0
        val y = target.optDouble("y", -1.0) + target.optDouble("height", 0.0) / 2.0
        return tapAt(x.toFloat(), y.toFloat())
    }

    fun clickViewId(raw: String): Boolean {
        val target = raw.trim().take(180)
        if (target.length < 3 || isRiskyActionLabel(target)) return false
        val root = rootInActiveWindow ?: return false
        return try {
            val packageName = root.packageName?.toString().orEmpty()
            if (!isAllowedRoot(root)) return false
            val matches = runCatching { root.findAccessibilityNodeInfosByViewId(target) }.getOrNull().orEmpty()
            try {
                val candidates = matches.filter { node ->
                    val label = listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).joinToString(" ")
                    node.isVisibleToUser && node.isEnabled && !node.isPassword &&
                        !isRiskyActionLabel(label) && !isRiskyActionLabel(node.viewIdResourceName.orEmpty()) &&
                        !hasRiskyClickableAncestor(node)
                }
                if (candidates.size != 1) return false
                val node = candidates.single()
                val bounds = android.graphics.Rect()
                node.getBoundsInScreen(bounds)
                if (bounds.isEmpty || bounds.width() <= 0 || bounds.height() <= 0) return false
                // Move the visible pointer to the resolved target before dispatching the click.
                animatePointerToBlocking(bounds.centerX(), bounds.centerY())
                var clickable: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(node)
                var handled = false
                var depth = 0
                while (clickable != null && depth++ < 6 && !handled) {
                    val current = clickable
                    if (current.isVisibleToUser && current.isEnabled && current.isClickable) {
                        handled = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                    clickable = if (handled) null else current.parent
                    current.recycle()
                }
                if (handled) {
                    true
                } else {
                    val width = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
                    val height = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
                    tapAt(bounds.centerX() / width, bounds.centerY() / height)
                }
            } finally { matches.forEach { it.recycle() } }
        } finally { root.recycle() }
    }

    fun setFocusedText(raw: String): Boolean {
        val value = raw.take(500)
        if (value.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root)) return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (!focused.isVisibleToUser || !focused.isEditable || focused.isPassword || !hasSafeFieldMetadata(focused)) return false
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                }
                focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally { focused.recycle() }
        } finally { root.recycle() }
    }

    /** Clears only a currently focused, non-sensitive editable field. */
    fun clearFocusedText(): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root)) return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (!focused.isVisibleToUser || !focused.isEditable || focused.isPassword || !hasSafeFieldMetadata(focused)) return false
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "") }
                focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally { focused.recycle() }
        } finally { root.recycle() }
    }

    /** Selects all text in a safe focused field without returning its value. */
    fun selectAllFocusedText(): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root)) return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (!focused.isVisibleToUser || !focused.isEditable || focused.isPassword || !hasSafeFieldMetadata(focused)) return false
                val length = focused.text?.length ?: return false
                if (length <= 0) return false
                val args = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, length)
                }
                focused.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
            } finally { focused.recycle() }
        } finally { root.recycle() }
    }

    /** Requests the editor's Search/Done/Next/Go/Send action where Android supports it. */
    fun performImeAction(action: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 30 || action.lowercase() !in setOf("enter", "search", "done", "next", "go", "send")) return false
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root)) return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (!focused.isVisibleToUser || !focused.isEditable || focused.isPassword || !hasSafeFieldMetadata(focused)) return false
                focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            } finally { focused.recycle() }
        } finally { root.recycle() }
    }

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun scroll(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            if (!isAllowedRoot(root)) return false
            val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            scrollFirstAvailable(root, action, 0)
        } finally { root.recycle() }
    }

    /**
     * Bounded in-app text search: inspect the current accessibility tree, scroll one
     * visible container at a time, and re-check after each layout update. It never taps.
     * Ambiguous matches are rejected so the planner can inspect and disambiguate.
     */
    fun scrollUntilText(raw: String, maxScrolls: Int = 6): Boolean {
        val target = raw.trim().take(100)
        val wanted = ScreenTargetResolver.normalize(target)
        if (wanted.length < 2 || isRiskyActionLabel(target)) return false
        val limit = maxScrolls.coerceIn(0, 8)

        for (pass in 0..limit) {
            val root = rootInActiveWindow ?: return false
            val matchState = try {
                if (!isAllowedRoot(root)) return false
                val matches = runCatching { root.findAccessibilityNodeInfosByText(target).orEmpty() }
                    .getOrDefault(emptyList())
                try {
                    val usable = matches.filter { node ->
                        if (!node.isVisibleToUser || node.isPassword) return@filter false
                        val label = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                            .joinToString(" ").trim()
                        label.isNotBlank() && !isRiskyActionLabel(label)
                    }
                    val exact = usable.filter { node ->
                        ScreenTargetResolver.normalize(
                            listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).joinToString(" ")
                        ) == wanted
                    }
                    when {
                        exact.size == 1 -> 1
                        exact.size > 1 -> -1
                        else -> {
                            val partial = usable.filter { node ->
                                val label = ScreenTargetResolver.normalize(
                                    listOfNotNull(node.text?.toString(), node.contentDescription?.toString()).joinToString(" ")
                                )
                                label.contains(wanted) || wanted.contains(label)
                            }
                            when (partial.size) { 1 -> 1; 0 -> 0; else -> -1 }
                        }
                    }
                } finally {
                    matches.forEach { runCatching { it.recycle() } }
                }
            } finally { root.recycle() }

            if (matchState == 1) return true
            if (matchState == -1 || pass == limit) return false

            val scrollRoot = rootInActiveWindow ?: return false
            val moved = try {
                if (!isAllowedRoot(scrollRoot)) return false
                scrollFirstAvailable(scrollRoot, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, 0)
            } finally { scrollRoot.recycle() }
            if (!moved) return false
            android.os.SystemClock.sleep(240L)
        }
        return false
    }

    /** Final transaction/commit controls only; ordinary banking navigation remains available. */
    private fun isPurchasePaymentMarker(value: String): Boolean {
        val text = value.lowercase()
        val markers = listOf(
            "buy now", "place order", "complete order", "confirm payment", "make payment",
            "pay now", "submit transfer", "confirm transfer", "send money now",
            "authorize payment", "confirm withdrawal", "confirm top up",
            "إتمام الشراء", "اتمام الشراء", "تأكيد الدفع", "تاكيد الدفع",
            "إتمام الطلب", "اتمام الطلب", "تأكيد التحويل", "تاكيد التحويل",
            "تنفيذ التحويل", "تأكيد السحب", "تاكيد السحب", "تأكيد الشحن",
            "تاكيد الشحن", "اعتماد العملية", "تأكيد العملية", "تاكيد العملية",
            "دفع الآن", "ادفع الآن", "تأكيد العملية المالية"
        )
        return markers.any(text::contains)
    }

    private fun containsPurchaseOrPaymentAction(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 14 || !node.isVisibleToUser) return false
        val text = listOfNotNull(node.viewIdResourceName, node.hintText?.toString(),
            node.contentDescription?.toString(), node.text?.toString()).joinToString(" ")
        if (isPurchasePaymentMarker(text)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = try { containsPurchaseOrPaymentAction(child, depth + 1) } finally { child.recycle() }
            if (found) return true
        }
        return false
    }

    /** Secret input values are never read or saved; typing into a requested field remains available. */
    private fun hasSafeFieldMetadata(node: AccessibilityNodeInfo): Boolean =
        !isPurchasePaymentMarker(listOfNotNull(node.viewIdResourceName, node.hintText?.toString(),
            node.contentDescription?.toString()).joinToString(" "))

    private fun isRiskyActionLabel(label: String): Boolean = isPurchasePaymentMarker(label)

    /** Protect only the actual coordinate target, not every control on a screen containing payment text. */
    private fun isSensitiveTargetAt(x: Int, y: Int): Boolean {
        val root = rootInActiveWindow ?: return true
        return try {
            if (!isAllowedRoot(root)) return true
            fun visit(node: AccessibilityNodeInfo, depth: Int): Boolean {
                if (depth > 18 || !node.isVisibleToUser) return false
                val bounds = android.graphics.Rect()
                node.getBoundsInScreen(bounds)
                if (bounds.contains(x, y)) {
                    val label = listOfNotNull(node.text?.toString(), node.contentDescription?.toString(),
                        node.hintText?.toString(), node.viewIdResourceName).joinToString(" ")
                    if (node.isPassword || isRiskyActionLabel(label)) return true
                }
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    val found = try { visit(child, depth + 1) } finally { child.recycle() }
                    if (found) return true
                }
                return false
            }
            visit(root, 0)
        } finally { root.recycle() }
    }

    /** Prevent clicking a harmless-looking child inside a payment/transfer button. */
    private fun hasRiskyClickableAncestor(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(node)
        var depth = 0
        try {
            while (current != null && depth++ < 7) {
                val item = current
                val label = listOfNotNull(item.text?.toString(), item.contentDescription?.toString(),
                    item.hintText?.toString(), item.viewIdResourceName).joinToString(" ")
                val risky = item.isClickable && isRiskyActionLabel(label)
                val parent = item.parent
                item.recycle()
                if (risky) {
                    parent?.recycle()
                    return true
                }
                current = parent
            }
            return false
        } finally { current?.recycle() }
    }

    /** Builds and persists the current screen's element map, with normalized geometry. */
    fun captureScreenMap(): String {
        val root = rootInActiveWindow ?: return ScreenMapStore.read(this)
        return try {
            if (!isAllowedRoot(root)) {
                ScreenMapStore.clear(this)
                return ""
            }
            val metrics = resources.displayMetrics
            val elements = org.json.JSONArray()
            collectMap(root, elements, 0, metrics.widthPixels, metrics.heightPixels)
            ScreenMapStore.save(this, root.packageName?.toString().orEmpty(),
                metrics.widthPixels, metrics.heightPixels, elements, screenClass = root.className?.toString().orEmpty())
            ScreenMapStore.read(this)
        } finally { root.recycle() }
    }

    private fun collectMap(node: AccessibilityNodeInfo, out: org.json.JSONArray, depth: Int,
                           screenWidth: Int, screenHeight: Int) {
        if (depth > 18 || out.length() >= 260 || !node.isVisibleToUser) return
        if (isRiskyActionLabel(listOfNotNull(node.text?.toString(), node.contentDescription?.toString(),
                node.hintText?.toString(), node.viewIdResourceName).joinToString(" "))) return
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        if (!bounds.isEmpty && bounds.width() > 0 && bounds.height() > 0) {
            val label = when {
                node.isPassword -> "[حقل كلمة مرور]"
                else -> listOfNotNull(node.text?.toString(), node.contentDescription?.toString(),
                    node.hintText?.toString()).joinToString(" ").trim().take(180)
            }
            val resourceId = node.viewIdResourceName.orEmpty()
            if (label.isNotBlank() || node.isClickable || node.isEditable || resourceId.isNotBlank()) {
                val role = when {
                    node.isPassword -> "password_field"
                    node.isEditable -> "text_field"
                    node.isClickable -> "button_or_icon"
                    node.isScrollable -> "scroll_container"
                    else -> "element"
                }
                out.put(ScreenMapStore.element(label, role, resourceId, bounds,
                    screenWidth, screenHeight, node.isClickable, node.isEditable,
                    enabled = node.isEnabled, focused = node.isFocused,
                    selected = node.isSelected, scrollable = node.isScrollable,
                    className = node.className?.toString().orEmpty())
                    .put("som_id", out.length() + 1))
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try { collectMap(child, out, depth + 1, screenWidth, screenHeight) }
            finally { child.recycle() }
            if (out.length() >= 260) break
        }
    }

    private fun isAllowedRoot(root: AccessibilityNodeInfo): Boolean {
        val pkg = root.packageName?.toString().orEmpty()
        return pkg.isNotBlank() && pkg !in BLOCKED_PACKAGES && !root.isPassword
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 14 || out.size >= 60 || !node.isVisibleToUser) return
        if (isRiskyActionLabel(listOfNotNull(node.text?.toString(), node.contentDescription?.toString(),
                node.hintText?.toString(), node.viewIdResourceName).joinToString(" "))) return
        if (!node.isPassword) {
            val label = (node.text?.toString() ?: node.contentDescription?.toString()).orEmpty().trim()
            val resourceId = node.viewIdResourceName?.takeLast(120).orEmpty()
            // Include unlabeled but actionable icon views when Android exposes a resource ID.
            if ((label.isNotBlank() && label.length <= 220) || (node.isClickable && resourceId.isNotBlank())) {
                val role = when {
                    node.isEditable -> "حقل"
                    node.isClickable -> "زر/أيقونة قابلة للنقر"
                    node.isScrollable -> "قائمة قابلة للتمرير"
                    else -> "عنصر"
                }
                val displayLabel = if (label.isBlank()) "عنصر تفاعلي بلا تسمية" else label
                val id = if (resourceId.isNotBlank()) " [id:$resourceId]" else ""
                val bounds = android.graphics.Rect()
                node.getBoundsInScreen(bounds)
                val screenWidth = resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
                val screenHeight = resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
                val position = if (!bounds.isEmpty) " [النسبة:${bounds.centerX() / screenWidth},${bounds.centerY() / screenHeight}]" else ""
                out += "$role: $displayLabel$id$position"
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
        private val BLOCKED_PACKAGES = setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.android.packageinstaller", "com.google.android.packageinstaller")
        fun showTaskIndicator(message: String) { serviceRef.get()?.renderTaskIndicator(message) }
        fun hideTaskIndicator() { serviceRef.get()?.hideTaskIndicator() }
        fun isEnabled(): Boolean = serviceRef.get() != null
        fun isCurrentScreenSafe(): Boolean = serviceRef.get()?.isCurrentScreenSafe() == true
        fun isSafeForVisualStreaming(): Boolean = serviceRef.get()?.isSafeForVisualStreaming() == true
        fun isSafeForAccessibilityInspection(): Boolean = serviceRef.get()?.isSafeForAccessibilityInspection() == true
        fun inspect(): String? = serviceRef.get()?.let { it.captureScreenMap().ifBlank { it.visibleSummary() } }
        fun click(text: String): Boolean = serviceRef.get()?.clickVisibleText(text) == true
        fun clickViewId(id: String): Boolean = serviceRef.get()?.clickViewId(id) == true
        fun clickMarker(markerId: Int, expectedRevision: Long): Boolean = serviceRef.get()?.clickMarker(markerId, expectedRevision) == true
        fun type(text: String): Boolean = serviceRef.get()?.setFocusedText(text) == true
        fun clearFocusedText(): Boolean = serviceRef.get()?.clearFocusedText() == true
        fun selectAllFocusedText(): Boolean = serviceRef.get()?.selectAllFocusedText() == true
        fun performImeAction(action: String): Boolean = serviceRef.get()?.performImeAction(action) == true
        fun scroll(forward: Boolean): Boolean = serviceRef.get()?.scroll(forward) == true
        fun scrollUntilText(raw: String, maxScrolls: Int = 6): Boolean = serviceRef.get()?.scrollUntilText(raw, maxScrolls) == true
        fun goHome(): Boolean = serviceRef.get()?.goHome() == true
        fun pressBack(): Boolean = serviceRef.get()?.pressBack() == true
        fun tapAt(x: Float, y: Float): Boolean = serviceRef.get()?.tapAt(x, y) == true
        fun longPressAt(x: Float, y: Float, durationMs: Long): Boolean = serviceRef.get()?.longPressAt(x, y, durationMs) == true
        fun swipeAt(sx: Float, sy: Float, ex: Float, ey: Float, durationMs: Long): Boolean = serviceRef.get()?.swipeAt(sx, sy, ex, ey, durationMs) == true
    }
}
