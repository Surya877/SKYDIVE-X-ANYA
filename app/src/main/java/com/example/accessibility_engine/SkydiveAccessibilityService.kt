package com.example.accessibility_engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Real Android AccessibilityService powering SKYDIVE's screen observation and user-approved actions.
 * Strictly controlled by SkydiveSafetyGate and an instant emergency-stop kill switch.
 */
class SkydiveAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank() && pkg != packageName) {
            _activePackage.value = pkg
        }
    }

    override fun onInterrupt() {
        emergencyStopRequested = true
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    fun dumpCompactScreenSummary(maxNodes: Int = 36): String {
        val root = rootInActiveWindow ?: return "No active window readable."
        val lines = mutableListOf<String>()
        collectNodes(root, lines, maxNodes)
        return if (lines.isEmpty()) "Screen has no labeled interactive elements." else lines.joinToString("\n")
    }

    private fun collectNodes(node: AccessibilityNodeInfo?, out: MutableList<String>, limit: Int) {
        if (node == null || out.size >= limit) return
        val label = sequenceOf(node.text?.toString(), node.contentDescription?.toString())
            .mapNotNull { it?.trim() }
            .firstOrNull { it.isNotEmpty() }
        if (label != null && (node.isClickable || node.isEditable || label.length in 2..42)) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val role = when {
                node.isEditable -> "INPUT"
                node.isClickable -> "BTN"
                else -> "TXT"
            }
            out.add("[$role] \"${label.take(40)}\" @(${bounds.centerX()},${bounds.centerY()})")
        }
        for (i in 0 until node.childCount) {
            if (out.size >= limit) break
            collectNodes(node.getChild(i), out, limit)
        }
    }

    fun tapNodeByText(targetText: String): Boolean {
        if (emergencyStopRequested) return false
        val root = rootInActiveWindow ?: return false
        val needle = targetText.trim().lowercase(Locale.US)
        if (needle.isEmpty()) return false
        val matched = findNodeByText(root, needle) ?: return false
        var current: AccessibilityNodeInfo? = matched
        while (current != null) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            current = current.parent
        }
        val bounds = Rect()
        matched.getBoundsInScreen(bounds)
        return dispatchTap(bounds.centerX().toFloat(), bounds.centerY().toFloat())
    }

    private fun findNodeByText(node: AccessibilityNodeInfo?, needle: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val t = node.text?.toString()?.lowercase(Locale.US).orEmpty()
        val d = node.contentDescription?.toString()?.lowercase(Locale.US).orEmpty()
        if (t.contains(needle) || d.contains(needle)) return node
        for (i in 0 until node.childCount) {
            val found = findNodeByText(node.getChild(i), needle)
            if (found != null) return found
        }
        return null
    }

    fun inputTextIntoFocusedOrFirstField(text: String, fieldHint: String): Boolean {
        if (emergencyStopRequested) return false
        val root = rootInActiveWindow ?: return false
        val field = if (fieldHint.isNotBlank()) {
            findEditableByHint(root, fieldHint.lowercase(Locale.US)) ?: findFirstEditable(root)
        } else {
            findFirstEditable(root)
        } ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findEditableByHint(node: AccessibilityNodeInfo?, hint: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) {
            val text = "${node.text?.toString().orEmpty()} ${node.contentDescription?.toString().orEmpty()} ${node.hintText?.toString().orEmpty()}".lowercase(Locale.US)
            if (text.contains(hint)) return node
        }
        for (i in 0 until node.childCount) {
            val f = findEditableByHint(node.getChild(i), hint)
            if (f != null) return f
        }
        return null
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val f = findFirstEditable(node.getChild(i))
            if (f != null) return f
        }
        return null
    }

    fun scroll(forward: Boolean): Boolean {
        if (emergencyStopRequested) return false
        val root = rootInActiveWindow ?: return false
        val scrollable = findFirstScrollable(root)
        if (scrollable != null) {
            val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (scrollable.performAction(action)) return true
        }
        val path = Path().apply {
            if (forward) {
                moveTo(540f, 1450f)
                lineTo(540f, 650f)
            } else {
                moveTo(540f, 650f)
                lineTo(540f, 1450f)
            }
        }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
                .build(),
            null,
            null,
        )
    }

    private fun findFirstScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val f = findFirstScrollable(node.getChild(i))
            if (f != null) return f
        }
        return null
    }

    fun launchAppByLabelOrPackage(target: String): Boolean {
        if (emergencyStopRequested) return false
        val pm = packageManager
        val direct = pm.getLaunchIntentForPackage(target.trim())
        if (direct != null) {
            direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(direct)
            return true
        }
        val needle = target.trim().lowercase(Locale.US)
        val apps = pm.getInstalledApplications(0)
        val match = apps.firstOrNull { app ->
            pm.getApplicationLabel(app).toString().lowercase(Locale.US).contains(needle)
        } ?: return false
        val intent = pm.getLaunchIntentForPackage(match.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }

    private fun dispatchTap(x: Float, y: Float): Boolean {
        if (emergencyStopRequested || x <= 0f || y <= 0f) return false
        val path = Path().apply { moveTo(x, y) }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
                .build(),
            null,
            null,
        )
    }

    fun performBack(): Boolean = !emergencyStopRequested && performGlobalAction(GLOBAL_ACTION_BACK)
    fun performHome(): Boolean = !emergencyStopRequested && performGlobalAction(GLOBAL_ACTION_HOME)
    fun performRecents(): Boolean = !emergencyStopRequested && performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun performNotifications(): Boolean = !emergencyStopRequested && performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    companion object {
        @Volatile var instance: SkydiveAccessibilityService? = null
            private set

        @Volatile var emergencyStopRequested: Boolean = false

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackage = MutableStateFlow("")
        val activePackage: StateFlow<String> = _activePackage.asStateFlow()

        fun triggerEmergencyStop() {
            emergencyStopRequested = true
        }

        fun clearEmergencyStop() {
            emergencyStopRequested = false
        }
    }
}
