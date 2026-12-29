package com.skydive.agent.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.skydive.agent.agent.NodeBounds
import com.skydive.agent.agent.ScreenNode
import com.skydive.agent.agent.ScreenSnapshot
import com.skydive.agent.agent.ScrollDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/**
 * Publishes live lifecycle state for [SkydiveAccessibilityService] without leaking contexts.
 */
object ServiceRegistry {
    private val _isAccessibilityConnected = MutableStateFlow(false)
    val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

    @Volatile
    private var serviceRef: WeakReference<SkydiveAccessibilityService>? = null

    fun attach(service: SkydiveAccessibilityService) {
        serviceRef = WeakReference(service)
        _isAccessibilityConnected.value = true
    }

    fun detach(service: SkydiveAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
            _isAccessibilityConnected.value = false
        }
    }

    fun current(): SkydiveAccessibilityService? = serviceRef?.get()
}

/**
 * Reads the foreground Accessibility tree (redacting password nodes) and performs
 * user-requested gestures/actions. Skydive never clicks password entries or blocks
 * the user's own touch input.
 */
class SkydiveAccessibilityService : AccessibilityService() {

    private var lastSnapshotNodes: MutableMap<Int, AccessibilityNodeInfo> = mutableMapOf()

    override fun onServiceConnected() {
        super.onServiceConnected()
        ServiceRegistry.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Perception is pulled on demand so idle CPU/battery usage stays near zero.
    }

    override fun onInterrupt() {
        clearCachedNodes()
    }

    override fun onDestroy() {
        clearCachedNodes()
        ServiceRegistry.detach(this)
        super.onDestroy()
    }

    fun captureSnapshot(): ScreenSnapshot? {
        clearCachedNodes()
        val dm = resources.displayMetrics
        val width = dm.widthPixels
        val height = dm.heightPixels

        val root = findTargetRootNode() ?: return null
        val pkg = root.packageName?.toString().orEmpty()
        val collected = mutableListOf<ScreenNode>()
        var nextId = 1

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28 || collected.size >= 160) return
            if (!node.isVisibleToUser) return

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val bounds = NodeBounds(rect.left, rect.top, rect.right, rect.bottom)

            val isPassword = node.isPassword
            val text = ScreenSnapshot.redactText(node.text, isPassword)
            val desc = ScreenSnapshot.redactText(node.contentDescription, isPassword)
            val viewId = node.viewIdResourceName.orEmpty()
            val className = node.className?.toString().orEmpty()

            val meaningful = !bounds.isEmpty && (
                text.isNotBlank() ||
                    desc.isNotBlank() ||
                    node.isClickable ||
                    node.isEditable ||
                    node.isScrollable ||
                    isPassword
                )

            if (meaningful) {
                val id = nextId++
                collected.add(
                    ScreenNode(
                        id = id,
                        text = text,
                        contentDescription = desc,
                        viewId = viewId,
                        className = className,
                        bounds = bounds,
                        isClickable = node.isClickable,
                        isLongClickable = node.isLongClickable,
                        isEditable = node.isEditable,
                        isScrollable = node.isScrollable,
                        isChecked = if (node.isCheckable) node.isChecked else null,
                        isPassword = isPassword,
                    )
                )
                lastSnapshotNodes[id] = AccessibilityNodeInfo.obtain(node)
            }

            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                traverse(child, depth + 1)
                @Suppress("DEPRECATION")
                child?.recycle()
            }
        }

        traverse(root, 0)
        return ScreenSnapshot(
            packageName = pkg,
            screenWidth = width,
            screenHeight = height,
            nodes = collected,
        )
    }

    suspend fun clickTarget(node: ScreenNode?, x: Int?, y: Int?): Boolean {
        if (node != null) {
            val raw = lastSnapshotNodes[node.id]
            if (raw != null && raw.refresh()) {
                var candidate: AccessibilityNodeInfo? = raw
                var hops = 0
                while (candidate != null && hops < 4) {
                    if (candidate.isClickable && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        return true
                    }
                    candidate = candidate.parent
                    hops++
                }
            }
            if (!node.bounds.isEmpty) {
                return dispatchTapGesture(node.bounds.centerX.toFloat(), node.bounds.centerY.toFloat(), 75L)
            }
        }
        if (x != null && y != null) {
            return dispatchTapGesture(x.toFloat(), y.toFloat(), 75L)
        }
        return false
    }

    suspend fun longPressTarget(node: ScreenNode?, x: Int?, y: Int?): Boolean {
        if (node != null) {
            val raw = lastSnapshotNodes[node.id]
            if (raw != null && raw.refresh() && raw.isLongClickable) {
                if (raw.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
            }
            if (!node.bounds.isEmpty) {
                return dispatchTapGesture(node.bounds.centerX.toFloat(), node.bounds.centerY.toFloat(), 650L)
            }
        }
        if (x != null && y != null) {
            return dispatchTapGesture(x.toFloat(), y.toFloat(), 650L)
        }
        return false
    }

    fun typeText(node: ScreenNode?, text: String, clearFirst: Boolean): Boolean {
        val target = when {
            node != null -> lastSnapshotNodes[node.id]?.takeIf { it.refresh() && !it.isPassword }
            else -> findFocusedEditableNode()
        } ?: return false

        if (target.isPassword) return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (clearFirst) {
            val emptyArgs = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            }
            target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, emptyArgs)
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    suspend fun scroll(direction: ScrollDirection): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val cy = dm.heightPixels / 2f
        val (sx, sy, ex, ey) = when (direction) {
            ScrollDirection.DOWN -> listOf(cx, dm.heightPixels * 0.72f, cx, dm.heightPixels * 0.28f)
            ScrollDirection.UP -> listOf(cx, dm.heightPixels * 0.28f, cx, dm.heightPixels * 0.72f)
            ScrollDirection.LEFT -> listOf(dm.widthPixels * 0.22f, cy, dm.widthPixels * 0.80f, cy)
            ScrollDirection.RIGHT -> listOf(dm.widthPixels * 0.80f, cy, dm.widthPixels * 0.22f, cy)
        }
        return dispatchSwipeGesture(sx, sy, ex, ey, 280L)
    }

    fun performBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun performHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun performRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun performNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    private fun findTargetRootNode(): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() != packageName) {
            return active
        }
        // When Skydive's overlay bubble is shown, inspect the topmost non-Skydive app window.
        val winList = windows ?: return active
        val otherApp = winList
            .filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }
            .firstOrNull { it.packageName?.toString() != packageName }
        return otherApp ?: active
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val root = findTargetRootNode() ?: return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && !focused.isPassword) return focused
        return lastSnapshotNodes.values.firstOrNull { it.refresh() && it.isEditable && !it.isPassword }
    }

    private suspend fun dispatchTapGesture(x: Float, y: Float, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureAsync(gesture)
    }

    private suspend fun dispatchSwipeGesture(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long,
    ): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureAsync(gesture)
    }

    private suspend fun dispatchGestureAsync(gesture: GestureDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            val dispatched = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null,
            )
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }

    private fun clearCachedNodes() {
        for (node in lastSnapshotNodes.values) {
            runCatching {
                @Suppress("DEPRECATION")
                node.recycle()
            }
        }
        lastSnapshotNodes.clear()
    }
}
