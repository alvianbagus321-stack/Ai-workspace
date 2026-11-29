package com.example.device

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.core.model.AccessibleNodeSnapshot
import com.example.core.security.SensitiveContentDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

data class AccessibilityRuntimeState(
    val serviceConnected: Boolean = false,
    val paused: Boolean = true,
    val activePackageName: String? = null,
    val lastSnapshotTime: Long? = null,
    val lastSnapshotNodes: List<AccessibleNodeSnapshot> = emptyList()
)

/**
 * Optional, explicitly user-enabled, task-scoped Android AccessibilityService.
 * Security & Privacy guarantees:
 * - Disabled by default; requires explicit enablement in Android Accessibility Settings.
 * - Starts PAUSED; does not continuously record screen content in the background.
 * - Masks password and OTP/credential fields via SensitiveContentDetector.
 * - Prefers semantic node actions (ACTION_CLICK, ACTION_SCROLL_FORWARD, GLOBAL_ACTION_BACK).
 */
class NexaAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var activeInstance: WeakReference<NexaAccessibilityService>? = null

        private val _state = MutableStateFlow(AccessibilityRuntimeState())
        val state: StateFlow<AccessibilityRuntimeState> = _state.asStateFlow()

        fun setPaused(paused: Boolean) {
            _state.value = _state.value.copy(paused = paused)
        }

        fun getActiveService(): NexaAccessibilityService? = activeInstance?.get()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = WeakReference(this)
        _state.value = _state.value.copy(serviceConnected = true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Strictly task-scoped: do not scrape or store events continuously while paused
        if (_state.value.paused || event == null) return
        val pkg = event.packageName?.toString()
        if (!pkg.isNullOrBlank() && pkg != _state.value.activePackageName) {
            _state.value = _state.value.copy(activePackageName = pkg)
        }
    }

    override fun onInterrupt() {
        _state.value = _state.value.copy(paused = true)
    }

    override fun onDestroy() {
        super.onDestroy()
        activeInstance = null
        _state.value = AccessibilityRuntimeState(serviceConnected = false, paused = true)
    }

    fun captureAccessibleTree(maxNodes: Int = 60): Result<List<AccessibleNodeSnapshot>> {
        if (_state.value.paused) {
            return Result.failure(IllegalStateException("Accessibility automation is paused by the user."))
        }
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No accessible window hierarchy available (window may be protected or empty)."))

        val nodes = mutableListOf<AccessibleNodeSnapshot>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var index = 0

        while (queue.isNotEmpty() && nodes.size < maxNodes) {
            val current = queue.removeFirst()
            val text = current.text?.toString()
            val desc = current.contentDescription?.toString()
            val viewId = current.viewIdResourceName
            val isSensitive = SensitiveContentDetector.isSensitiveUiField(
                isPasswordNode = current.isPassword,
                labelOrHint = text ?: desc,
                resourceId = viewId
            )

            val bounds = Rect()
            current.getBoundsInScreen(bounds)

            if (!text.isNullOrBlank() || !desc.isNullOrBlank() || current.isClickable || current.isEditable) {
                nodes.add(
                    AccessibleNodeSnapshot(
                        nodeId = "node_${index++}",
                        className = current.className?.toString()?.substringAfterLast('.') ?: "View",
                        text = if (isSensitive) "[MASKED_SENSITIVE_FIELD]" else text,
                        contentDescription = if (isSensitive) "[MASKED]" else desc,
                        viewIdResourceName = viewId?.substringAfterLast('/'),
                        clickable = current.isClickable,
                        scrollable = current.isScrollable,
                        editable = current.isEditable,
                        isPasswordMasked = isSensitive,
                        boundsDescription = "[${bounds.left},${bounds.top}..${bounds.right},${bounds.bottom}]"
                    )
                )
            }

            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }

        _state.value = _state.value.copy(
            activePackageName = root.packageName?.toString(),
            lastSnapshotTime = System.currentTimeMillis(),
            lastSnapshotNodes = nodes
        )
        return Result.success(nodes)
    }

    fun tapNodeByLabel(targetLabel: String): Result<String> {
        if (_state.value.paused) {
            return Result.failure(IllegalStateException("Accessibility automation is paused."))
        }
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("Active window hierarchy unavailable."))

        val matches = root.findAccessibilityNodeInfosByText(targetLabel)
        val clickableTarget = matches.firstOrNull { it.isClickable } ?: matches.firstOrNull()?.parent?.takeIf { it.isClickable }
            ?: return Result.failure(IllegalStateException("No clickable accessible node found matching '$targetLabel'."))

        val performed = clickableTarget.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        return if (performed) {
            Result.success("Performed semantic ACTION_CLICK on '$targetLabel'.")
        } else {
            Result.failure(IllegalStateException("Android declined ACTION_CLICK on '$targetLabel'."))
        }
    }

    fun scrollActiveContainer(forward: Boolean = true): Result<String> {
        if (_state.value.paused) {
            return Result.failure(IllegalStateException("Accessibility automation is paused."))
        }
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("Active window hierarchy unavailable."))

        val scrollable = findFirstScrollable(root)
            ?: return Result.failure(IllegalStateException("No scrollable accessible container found."))
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val performed = scrollable.performAction(action)
        return if (performed) {
            Result.success("Scrolled active container ${if (forward) "forward" else "backward"}.")
        } else {
            Result.failure(IllegalStateException("Scroll action was not accepted by the target view."))
        }
    }

    fun navigateBack(): Result<String> {
        if (_state.value.paused) {
            return Result.failure(IllegalStateException("Accessibility automation is paused."))
        }
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        return if (ok) Result.success("Performed GLOBAL_ACTION_BACK.") else Result.failure(IllegalStateException("GLOBAL_ACTION_BACK failed."))
    }

    fun inputNonSensitiveText(targetLabel: String, text: String): Result<String> {
        if (_state.value.paused) {
            return Result.failure(IllegalStateException("Accessibility automation is paused."))
        }
        if (SensitiveContentDetector.isSensitiveUiField(false, targetLabel, null) ||
            SensitiveContentDetector.containsPotentialSecret(text)
        ) {
            return Result.failure(SecurityException("Blocked: automated input into password/OTP/secret fields is prohibited."))
        }
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("Active window hierarchy unavailable."))

        val node = root.findAccessibilityNodeInfosByText(targetLabel).firstOrNull { it.isEditable }
            ?: return Result.failure(IllegalStateException("No editable non-sensitive field matching '$targetLabel' found."))
        if (node.isPassword) {
            return Result.failure(SecurityException("Blocked: target node is a password field."))
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) {
            Result.success("Entered non-sensitive text into '$targetLabel'.")
        } else {
            Result.failure(IllegalStateException("Target field declined ACTION_SET_TEXT."))
        }
    }

    private fun findFirstScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var inspected = 0
        while (queue.isNotEmpty() && inspected < 100) {
            inspected++
            val node = queue.removeFirst()
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }
}
