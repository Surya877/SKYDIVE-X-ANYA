package com.example.accessibility_engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.abs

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

    fun findTargetBoundsByText(targetText: String): Rect? {
        if (emergencyStopRequested) return null
        val root = rootInActiveWindow ?: return null
        val needle = targetText.trim().lowercase(Locale.US)
        if (needle.isEmpty()) return null
        val matched = findNodeByText(root, needle) ?: return null
        val bounds = Rect()
        matched.getBoundsInScreen(bounds)
        return if (bounds.width() > 0 && bounds.height() > 0) bounds else null
    }

    fun dispatchTapAt(x: Float, y: Float): Boolean = dispatchTap(x, y)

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
        return findNodeByTextInternal(node, needle, allowEditable = false)
            ?: findNodeByTextInternal(node, needle, allowEditable = true)
    }

    private fun findNodeByTextInternal(
        node: AccessibilityNodeInfo?,
        needle: String,
        allowEditable: Boolean,
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        val t = node.text?.toString()?.lowercase(Locale.US).orEmpty()
        val d = node.contentDescription?.toString()?.lowercase(Locale.US).orEmpty()
        if ((allowEditable || !node.isEditable) && (t.contains(needle) || d.contains(needle))) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findNodeByTextInternal(node.getChild(i), needle, allowEditable)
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
        val ok = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        val lowerHint = fieldHint.lowercase(Locale.US)
        if (ok && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            (lowerHint.contains("search") || lowerHint.contains("url") || lowerHint.contains("address"))
        ) {
            field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return ok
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

    data class CapturedVideoContext(
        val title: String,
        val snippet: String = "",
    )

    /**
     * Finds and taps the Nth visible video result card (1-based) on YouTube app or mobile web YouTube,
     * skipping search/filter headers, bottom nav, ads, channel avatars, and menu buttons.
     */
    fun tapNthVideoResult(index1Based: Int): CapturedVideoContext? {
        if (emergencyStopRequested) return null
        val targetIdx = (index1Based - 1).coerceAtLeast(0)
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(720)
        val screenH = dm.heightPixels.coerceAtLeast(1280)

        val candidates = collectVideoCardCandidates(screenW, screenH)
        if (targetIdx >= candidates.size) return null
        val picked = candidates[targetIdx]

        val clicked = runCatching {
            picked.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }.getOrDefault(false)
        if (!clicked) {
            dispatchTap(picked.bounds.centerX().toFloat(), picked.bounds.centerY().toFloat())
        }
        return CapturedVideoContext(
            title = cleanVideoTitle(picked.rawLabel),
            snippet = picked.rawLabel.take(260),
        )
    }

    /**
     * Reads the currently playing YouTube video title and visible description snippet from screen.
     */
    fun readCurrentVideoContext(): CapturedVideoContext? {
        if (emergencyStopRequested) return null
        val root = rootInActiveWindow ?: return null
        val dm = resources.displayMetrics
        val screenH = dm.heightPixels.coerceAtLeast(1280)

        val textItems = mutableListOf<Pair<Rect, String>>()
        collectVisibleTexts(root, textItems, maxItems = 48)

        val ignorePrefixes = listOf(
            "home", "shorts", "subscriptions", "library", "you",
            "subscribe", "subscribed", "share", "remix", "download", "clip",
            "save", "report", "like this video", "dislike this video",
            "navigate up", "more options", "cast", "search", "autoplay",
            "play", "pause", "mute", "unmute", "enter fullscreen", "captions",
            "video player", "ad ", "sponsored", "comments",
        )

        val titleCandidates = textItems
            .filter { (rect, label) ->
                val lower = label.lowercase(Locale.US)
                // Watch-page titles live below the video player (~18%..72% height) and are descriptive strings
                rect.top >= (screenH * 0.16f).toInt() &&
                    rect.top <= (screenH * 0.72f).toInt() &&
                    label.length in 10..180 &&
                    ignorePrefixes.none { lower == it || lower.startsWith("$it ") } &&
                    !lower.contains("views") &&
                    !Regex("^\\d+:\\d+").matches(lower)
            }
            .sortedBy { it.first.top }

        val bestTitle = titleCandidates.firstOrNull()?.second?.let(::cleanVideoTitle)
            ?: titleCandidates.firstOrNull()?.second
            ?: return null

        val snippet = textItems
            .filter { (rect, label) ->
                rect.top >= (screenH * 0.22f).toInt() &&
                    rect.top <= (screenH * 0.85f).toInt() &&
                    label.length >= 12 &&
                    !label.equals(bestTitle, ignoreCase = true)
            }
            .take(5)
            .joinToString(" · ") { it.second.take(80) }

        return CapturedVideoContext(title = bestTitle, snippet = snippet.take(300))
    }

    private data class VideoCardCandidate(
        val node: AccessibilityNodeInfo,
        val bounds: Rect,
        val rawLabel: String,
    )

    private fun collectVideoCardCandidates(screenW: Int, screenH: Int): List<VideoCardCandidate> {
        val root = rootInActiveWindow ?: return emptyList()
        val rawList = mutableListOf<VideoCardCandidate>()
        walkForVideoCards(root, screenW, screenH, rawList)

        // Sort top-to-bottom and deduplicate overlapping cards (e.g. thumbnail vs parent row)
        val sorted = rawList.sortedWith(compareBy({ it.bounds.top }, { -it.bounds.width() }))
        val deduped = mutableListOf<VideoCardCandidate>()
        for (item in sorted) {
            val overlapsExisting = deduped.any { existing ->
                abs(existing.bounds.centerY() - item.bounds.centerY()) < (screenH * 0.08f).toInt()
            }
            if (!overlapsExisting) deduped.add(item)
        }
        return deduped
    }

    private fun walkForVideoCards(
        node: AccessibilityNodeInfo?,
        screenW: Int,
        screenH: Int,
        out: MutableList<VideoCardCandidate>,
    ) {
        if (node == null || out.size >= 24) return
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val minW = (screenW * 0.55f).toInt()
        val minH = (screenH * 0.07f).toInt()
        val maxH = (screenH * 0.48f).toInt()
        val inContentBand = bounds.top >= (screenH * 0.13f).toInt() &&
            bounds.bottom <= (screenH * 0.92f).toInt()

        val label = sequenceOf(node.contentDescription?.toString(), node.text?.toString())
            .mapNotNull { it?.trim() }
            .firstOrNull { it.length >= 12 }
            .orEmpty()

        if (node.isClickable && inContentBand && bounds.width() >= minW && bounds.height() in minH..maxH) {
            val lower = label.lowercase(Locale.US)
            val isNoise = lower.startsWith("go to channel") ||
                lower.startsWith("more options") ||
                lower.startsWith("action menu") ||
                lower.startsWith("subscribe") ||
                lower.startsWith("sponsored") ||
                lower.startsWith("ad ") ||
                lower == "filter" ||
                lower.contains("people also watched")
            val descendantLabel = if (label.isEmpty()) extractBestDescendantText(node) else label
            val looksLikeVideo = descendantLabel.length >= 12 &&
                !isNoise &&
                (
                    lower.contains("views") ||
                        lower.contains("ago") ||
                        lower.contains("minute") ||
                        lower.contains("second") ||
                        lower.contains("hour") ||
                        lower.contains("play video") ||
                        descendantLabel.length >= 18
                    )
            if (looksLikeVideo) {
                out.add(VideoCardCandidate(node, Rect(bounds), descendantLabel))
                return // Don't recurse inside a matched video card
            }
        }

        for (i in 0 until node.childCount) {
            if (out.size >= 24) break
            walkForVideoCards(node.getChild(i), screenW, screenH, out)
        }
    }

    private fun extractBestDescendantText(node: AccessibilityNodeInfo?, depth: Int = 0): String {
        if (node == null || depth > 5) return ""
        val own = sequenceOf(node.contentDescription?.toString(), node.text?.toString())
            .mapNotNull { it?.trim() }
            .firstOrNull { it.length >= 12 }
        if (!own.isNullOrBlank()) return own
        var best = ""
        for (i in 0 until node.childCount) {
            val cand = extractBestDescendantText(node.getChild(i), depth + 1)
            if (cand.length > best.length) best = cand
        }
        return best
    }

    private fun collectVisibleTexts(
        node: AccessibilityNodeInfo?,
        out: MutableList<Pair<Rect, String>>,
        maxItems: Int,
    ) {
        if (node == null || out.size >= maxItems) return
        val label = sequenceOf(node.text?.toString(), node.contentDescription?.toString())
            .mapNotNull { it?.trim() }
            .firstOrNull { it.isNotEmpty() }
        if (!label.isNullOrBlank()) {
            val r = Rect()
            node.getBoundsInScreen(r)
            if (r.width() > 0 && r.height() > 0) {
                out.add(r to label)
            }
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxItems) break
            collectVisibleTexts(node.getChild(i), out, maxItems)
        }
    }

    fun launchAppByLabelOrPackage(target: String): Boolean {
        if (emergencyStopRequested) return false
        return launchAppWithContext(this, target)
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

        private val appPackageAliases = mapOf(
            "chrome" to "com.android.chrome",
            "google chrome" to "com.android.chrome",
            "youtube" to "com.google.android.youtube",
            "yt" to "com.google.android.youtube",
            "gmail" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "play store" to "com.android.vending",
            "whatsapp" to "com.whatsapp",
            "instagram" to "com.instagram.android",
            "spotify" to "com.spotify.music",
            "telegram" to "org.telegram.messenger",
            "twitter" to "com.twitter.android",
            "x" to "com.twitter.android",
            "photos" to "com.google.android.apps.photos",
            "google" to "com.google.android.googlequicksearchbox",
        )

        fun launchAppWithContext(context: Context, rawTarget: String): Boolean {
            if (emergencyStopRequested) return false
            val target = rawTarget.trim()
            if (target.isEmpty()) return false
            val needle = target.lowercase(Locale.US)

            if (needle == "settings" || needle == "android settings") {
                return runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    true
                }.getOrDefault(false)
            }

            val pm = context.packageManager
            val aliasPackage = appPackageAliases[needle]
            val candidatePackages = listOfNotNull(aliasPackage, target).distinct()
            for (pkg in candidatePackages) {
                val direct = pm.getLaunchIntentForPackage(pkg)
                if (direct != null) {
                    return runCatching {
                        direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(direct)
                        true
                    }.getOrDefault(false)
                }
            }

            // Query all launcher activities visible via Android 11+ <queries>
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(launcherIntent, 0)
            val match = resolved.firstOrNull { info ->
                val label = info.loadLabel(pm).toString().lowercase(Locale.US)
                val pkg = info.activityInfo.packageName.lowercase(Locale.US)
                label == needle || label.contains(needle) || pkg.contains(needle)
            }
            if (match != null) {
                val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
                if (launch != null) {
                    return runCatching {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launch)
                        true
                    }.getOrDefault(false)
                }
            }

            // Helpful fallback if the user asked for Chrome / browser and it isn't exposed under its label
            if (needle.contains("chrome") || needle.contains("browser")) {
                return openUrlWithContext(context, "https://www.google.com", preferredPackage = "com.android.chrome")
            }
            return false
        }

        fun openUrlWithContext(context: Context, rawUrl: String, preferredPackage: String = ""): Boolean {
            if (emergencyStopRequested) return false
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return false
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
            // Strict allowlist: only open safe http/https URLs
            if (scheme != "https" && scheme != "http") return false

            val preferredPkg = preferredPackage.trim().let { raw ->
                appPackageAliases[raw.lowercase(Locale.US)] ?: raw
            }

            if (preferredPkg.isNotEmpty()) {
                val targeted = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    setPackage(preferredPkg)
                }
                if (runCatching { context.startActivity(targeted); true }.getOrDefault(false)) {
                    return true
                }
            }

            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching { context.startActivity(fallback); true }.getOrDefault(false)
        }

        fun cleanVideoTitle(raw: String): String {
            return raw
                .replace(Regex("(?i)\\bplay video\\b"), "")
                .replace(Regex("(?i)\\s*-\\s*\\d+\\s*(hours?|minutes?|seconds?|views?).*$"), "")
                .replace(Regex("(?i)\\s*\\d+[.,]?\\d*[KMB]?\\s+views.*$"), "")
                .replace(Regex("(?i)\\s*\\d+\\s+(seconds?|minutes?|hours?|days?|weeks?|months?|years?)\\s+ago.*$"), "")
                .replace(Regex("(?i)\\s*\\d+:\\d+(?::\\d+)?\\s*$"), "")
                .replace(Regex("\\s{2,}"), " ")
                .trim(' ', '-', '·', '|', ',')
                .take(120)
        }

        fun triggerEmergencyStop() {
            emergencyStopRequested = true
        }

        fun clearEmergencyStop() {
            emergencyStopRequested = false
        }
    }
}
