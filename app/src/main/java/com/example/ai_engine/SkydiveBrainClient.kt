package com.example.ai_engine

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.agent_orchestrator.SkydiveActionStep
import com.example.agent_orchestrator.SkydiveActionType
import com.example.agent_orchestrator.SkydivePlan
import com.example.agent_orchestrator.SkydiveSafetyGate
import com.example.voice_engine.AnyaEmotion
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class AiBackendMode(val label: String, val badge: String) {
    FIREBASE_GEMINI("Gemini Cloud", "CLOUD"),
    OLLAMA_LAN("Ollama LAN", "LOCAL LAN"),
}

data class AiProviderSettings(
    val backend: AiBackendMode = AiBackendMode.FIREBASE_GEMINI,
    val ollamaBaseUrl: String = "http://192.168.1.100:11434",
    val ollamaModelName: String = "qwen3:8b",
)

private val Context.skydiveAiPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "skydive_ai_provider_prefs"
)

class AiProviderSettingsStore(private val context: Context) {
    private object Keys {
        val BACKEND = stringPreferencesKey("ai_backend_mode")
        val OLLAMA_URL = stringPreferencesKey("ollama_base_url")
        val OLLAMA_MODEL = stringPreferencesKey("ollama_model_name")
    }

    val settingsFlow: Flow<AiProviderSettings> = context.skydiveAiPrefs.data.map { prefs ->
        val backend = AiBackendMode.entries.firstOrNull { it.name == prefs[Keys.BACKEND] }
            ?: AiBackendMode.FIREBASE_GEMINI
        AiProviderSettings(
            backend = backend,
            ollamaBaseUrl = prefs[Keys.OLLAMA_URL] ?: "http://192.168.1.100:11434",
            ollamaModelName = prefs[Keys.OLLAMA_MODEL] ?: "qwen3:8b",
        )
    }

    suspend fun save(settings: AiProviderSettings) {
        context.skydiveAiPrefs.edit { prefs ->
            prefs[Keys.BACKEND] = settings.backend.name
            prefs[Keys.OLLAMA_URL] = settings.ollamaBaseUrl.trim()
            prefs[Keys.OLLAMA_MODEL] = settings.ollamaModelName.trim()
        }
    }
}

data class OllamaProbeResult(
    val models: List<String>,
    val latencyMs: Long,
)

/**
 * Dual-backend brain powering SKYDIVE:
 * - Default: Firebase AI Logic (`gemini-2.5-flash`, zero hardcoded API keys)
 * - Independent LAN option: Laptop Ollama (`GET /api/tags`, `POST /api/chat`)
 */
class SkydiveBrainClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun probeOllama(rawBaseUrl: String): Result<OllamaProbeResult> = withContext(Dispatchers.IO) {
        val validUrl = SkydiveSafetyGate.validateEndpointUrl(rawBaseUrl)
            .getOrElse { return@withContext Result.failure(it) }
        val start = SystemClock.elapsedRealtime()
        try {
            val req = Request.Builder().url("$validUrl/api/tags").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Ollama responded with HTTP ${resp.code}.")
                    )
                }
                val body = resp.body?.string().orEmpty()
                val arr = JSONObject(body).optJSONArray("models") ?: JSONArray()
                val names = (0 until arr.length()).mapNotNull { idx ->
                    arr.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
                }
                val latency = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                Result.success(OllamaProbeResult(models = names, latencyMs = latency))
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Could not reach Ollama at $validUrl: ${e.localizedMessage ?: "Check LAN Wi-Fi"}")
            )
        }
    }

    suspend fun planCommand(
        goal: String,
        settings: AiProviderSettings,
        activePackage: String,
        screenSummary: String,
    ): Result<SkydivePlan> = withContext(Dispatchers.IO) {
        val start = SystemClock.elapsedRealtime()
        // Fast deterministic path for direct app launches, Chrome/YouTube searches & simple navigation
        buildLocalFastPlan(goal)?.let { fast ->
            return@withContext Result.success(
                SkydiveSafetyGate.classifyPlan(
                    fast.copy(latencyMs = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L))
                )
            )
        }
        val prompt = buildPlannerPrompt(goal, activePackage, screenSummary)
        try {
            val rawOutput = when (settings.backend) {
                AiBackendMode.FIREBASE_GEMINI -> {
                    val model = Firebase.ai.generativeModel(modelName = "gemini-2.5-flash")
                    model.generateContent(prompt).text.orEmpty()
                }
                AiBackendMode.OLLAMA_LAN -> {
                    val validUrl = SkydiveSafetyGate.validateEndpointUrl(settings.ollamaBaseUrl)
                        .getOrElse { return@withContext Result.failure(it) }
                    callOllamaChat(validUrl, settings.ollamaModelName, prompt)
                }
            }
            val latency = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
            val parsed = parsePlanFromModelOutput(
                goal = goal,
                providerLabel = if (settings.backend == AiBackendMode.FIREBASE_GEMINI) {
                    "Gemini 2.5 Flash"
                } else {
                    "Ollama (${settings.ollamaModelName})"
                },
                rawText = rawOutput,
                latencyMs = latency,
            )
            Result.success(SkydiveSafetyGate.classifyPlan(parsed))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Generates a brief, honest verification note about a captured YouTube video title/snippet
     * to speak aloud while opening Chrome fact-check results. Never claims certainty without sources.
     */
    suspend fun analyzeVideoCredibility(
        videoTitle: String,
        videoSnippet: String,
        settings: AiProviderSettings,
    ): String = withContext(Dispatchers.IO) {
        val fallback = "I opened Chrome to fact-check \"$videoTitle\" so you can verify trusted sources directly."
        val prompt = """
            You are Anya helping verify whether a YouTube video claim looks credible or needs checking.
            Video title: "$videoTitle"
            Visible snippet: "${videoSnippet.take(280)}"
            Reply in 1 short honest sentence (max 28 words). Note clearly that you don't have live web access and point the user to the Chrome search results we just opened to verify if it's real or clickbait.
            Do NOT claim certainty about recent events or fake news.
        """.trimIndent()
        return@withContext runCatching {
            when (settings.backend) {
                AiBackendMode.FIREBASE_GEMINI -> {
                    val model = Firebase.ai.generativeModel(modelName = "gemini-2.5-flash")
                    model.generateContent(prompt).text?.trim()?.takeIf { it.isNotBlank() } ?: fallback
                }
                AiBackendMode.OLLAMA_LAN -> {
                    val validUrl = SkydiveSafetyGate.validateEndpointUrl(settings.ollamaBaseUrl).getOrThrow()
                    callOllamaChat(validUrl, settings.ollamaModelName, prompt)
                        .trim()
                        .takeIf { it.isNotBlank() }
                        ?: fallback
                }
            }
        }.getOrDefault(fallback)
    }

    private fun callOllamaChat(baseUrl: String, model: String, prompt: String): String {
        val payload = JSONObject().apply {
            put("model", model.ifBlank { "qwen3:8b" })
            put("stream", false)
            put("format", "json")
            put("messages", JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                }
            ))
        }.toString()

        val req = Request.Builder()
            .url("$baseUrl/api/chat")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Ollama /api/chat failed (HTTP ${resp.code}). Verify model name \"$model\".")
            }
            val body = resp.body?.string().orEmpty()
            return JSONObject(body).optJSONObject("message")?.optString("content").orEmpty()
        }
    }

    private fun buildPlannerPrompt(goal: String, activePackage: String, screenSummary: String): String = """
        You are ANYADIVE, a cheerful, helpful Android automation planner.
        Return ONLY valid JSON (no markdown fences) with this exact schema:
        {
          "reply": "Short warm 1-sentence reply Anya will speak aloud.",
          "emotion": "HAPPY|EXCITED|CURIOUS|PLAYFUL|PROUD|WORRIED|CONFUSED|NEUTRAL",
          "steps": [
            {
              "type": "SPEAK_ONLY|OPEN_APP|OPEN_URL|TAP_TEXT|INPUT_TEXT|CLICK_VIDEO_INDEX|READ_VIDEO_CONTENT|FACT_CHECK_IN_CHROME|SCROLL_DOWN|SCROLL_UP|PRESS_BACK|PRESS_HOME|OPEN_RECENTS|OPEN_NOTIFICATIONS|WAIT_MS",
              "target": "app name/package (e.g. com.android.chrome or com.google.android.youtube), button text, or field hint (empty if N/A)",
              "value": "https:// URL (for OPEN_URL), 1-based video index (for CLICK_VIDEO_INDEX), text to type, or milliseconds (empty if N/A)",
              "description": "Clear human-readable description of this single action"
            }
          ]
        }
        Prefer OPEN_URL with target="com.google.android.youtube" for YouTube searches (only use "com.android.chrome" for YouTube if the user explicitly says "in chrome" or "in browser").
        Use OPEN_URL with target="com.android.chrome" for web/Google/browser searches.
        For "open YouTube, search X, click Nth video, check in Chrome if real", emit: OPEN_URL(YouTube search) -> WAIT_MS(2600) -> CLICK_VIDEO_INDEX(N) -> WAIT_MS(2400) -> READ_VIDEO_CONTENT -> FACT_CHECK_IN_CHROME.
        Keep plans concise (1-6 steps). If the user is just chatting, return a single SPEAK_ONLY step.
        Current foreground app: ${activePackage.ifBlank { "unknown" }}
        Visible screen elements:
        ${screenSummary.take(1600)}
        User goal: $goal
    """.trimIndent()

    companion object {
        private const val CHROME_PKG = "com.android.chrome"
        private const val YOUTUBE_PKG = "com.google.android.youtube"

        fun parseOrdinalIndex(rawText: String): Int? {
            val q = rawText.lowercase(Locale.US)
            val map = listOf(
                Regex("\\b(?:1st|first)\\s+video\\b") to 1,
                Regex("\\b(?:2nd|second)\\s+video\\b") to 2,
                Regex("\\b(?:3rd|third)\\s+video\\b") to 3,
                Regex("\\b(?:4th|fourth)\\s+video\\b") to 4,
                Regex("\\b(?:5th|fifth)\\s+video\\b") to 5,
                Regex("\\b(?:6th|sixth)\\s+video\\b") to 6,
                Regex("\\bvideo\\s*(?:#|number\\s*)?(\\d{1,2})\\b") to -1,
            )
            for ((regex, idx) in map) {
                val match = regex.find(q) ?: continue
                return if (idx > 0) idx else match.groupValues.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 10)
            }
            return null
        }

        fun buildFactCheckUrl(videoTitle: String): String {
            val cleaned = videoTitle.trim().take(120).ifBlank { "youtube video fact check" }
            val encoded = URLEncoder.encode("$cleaned fact check real or fake", "UTF-8")
            return "https://www.google.com/search?q=$encoded"
        }

        fun stripWakeWordPrefix(raw: String): String {
            var cleaned = com.example.voice_engine.AnyaWakeWordMatcher.stripLeadingWakeWord(raw)
            cleaned = cleaned.replace(Regex("^(?:please|can\\s+you|could\\s+you|would\\s+you)\\s+", RegexOption.IGNORE_CASE), "")
            return cleaned.trim(' ', ',', '.', '!', '?')
        }

        /**
         * Pure-Kotlin instant planner for reliable direct app launches, YouTube app searches,
         * Chrome web searches, multi-step YouTube -> click Nth video -> fact-check in Chrome workflows,
         * and basic navigation.
         */
        fun buildLocalFastPlan(rawGoal: String): SkydivePlan? {
            val goal = stripWakeWordPrefix(rawGoal).ifBlank { rawGoal.trim() }
            if (goal.isEmpty()) return null
            val q = goal.lowercase(Locale.US).replace(Regex("\\s+"), " ")
            // Never intercept destructive / risky keywords — except WhatsApp drafts, which ALWAYS pause for voice approval on Send!
            val waDraft = parseWhatsAppDraftRequest(goal)
            if (waDraft != null) {
                val safeContact = waDraft.contactName
                val safeMsg = waDraft.messageBody
                return SkydivePlan(
                    goal = goal,
                    providerLabel = "ANYADIVE WhatsApp",
                    spokenReply = "Opening WhatsApp to type \"$safeMsg\" for $safeContact. I'll ask you before sending!",
                    emotion = AnyaEmotion.HAPPY,
                    steps = listOf(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.OPEN_APP,
                            target = "com.whatsapp",
                            description = "Open WhatsApp",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.WAIT_MS,
                            value = "1200",
                            description = "Wait for WhatsApp to open",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.TAP_TEXT,
                            target = "Search",
                            description = "Tap WhatsApp search bar",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.WAIT_MS,
                            value = "450",
                            description = "Wait for search box",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.INPUT_TEXT,
                            target = "Search",
                            value = safeContact,
                            description = "Search contact \"$safeContact\"",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.WAIT_MS,
                            value = "900",
                            description = "Wait for contact results",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.TAP_TEXT,
                            target = safeContact,
                            description = "Open chat with $safeContact",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.WAIT_MS,
                            value = "700",
                            description = "Wait for chat screen",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.INPUT_TEXT,
                            target = "Message",
                            value = safeMsg,
                            description = "Draft message to $safeContact",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.TAP_TEXT,
                            target = "Send",
                            value = safeMsg,
                            description = "Send message \"$safeMsg\" to $safeContact",
                        ),
                    ),
                )
            }

            val riskyTerms = listOf("factory reset", "wipe", "uninstall", "delete", "pay ", "payment", "upi", "transfer", "send message")
            if (riskyTerms.any { it in q }) return null

            val wantsChrome = q.contains("chrome") || q.contains("browser")
            val wantsFactCheck = listOf(
                "real or not", "real or fake", "fake or real", "true or false",
                "fact check", "fact-check", "verify", "check about", "check if", "is it real",
            ).any { it in q }
            val videoIdx = parseOrdinalIndex(q)
            val preferredBrowser = if (wantsChrome) CHROME_PKG else YOUTUBE_PKG

            // 0A) Fact-check the currently open video directly ("check this video in chrome if real or not")
            if (wantsFactCheck && videoIdx == null && !q.contains("search")) {
                return SkydivePlan(
                    goal = goal,
                    providerLabel = "ANYADIVE Fact-Check",
                    spokenReply = "Reading the video title and checking it in Chrome for you!",
                    emotion = AnyaEmotion.CURIOUS,
                    steps = listOf(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.READ_VIDEO_CONTENT,
                            target = YOUTUBE_PKG,
                            description = "Read current video title and details from screen",
                        ),
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.FACT_CHECK_IN_CHROME,
                            target = CHROME_PKG,
                            description = "Fact-check video content in Chrome",
                        ),
                    ),
                )
            }

            // 0B) Multi-step: "open youtube and search (for) <query> and click the <2nd/3rd> video (and check ... in chrome if real or not)"
            if (q.contains("youtube") && videoIdx != null) {
                val ytSearchTermRegex = Regex(
                    "(?:search(?:\\s+for)?|find|look\\s+up)\\s+(.+?)(?:\\s+(?:and|then|on\\s+youtube)\\s+(?:click|open|tap|play|select|watch|pick)|\\s+(?:click|open|tap|play|select|watch|pick)\\s+(?:the\\s+)?(?:1st|first|2nd|second|3rd|third|4th|fourth|5th|fifth|6th|sixth|video)|$)"
                )
                val extractedQuery = ytSearchTermRegex.find(q)
                    ?.groupValues?.getOrNull(1)
                    ?.replace(Regex("\\s+(?:on|in)\\s+youtube$"), "")
                    ?.replace(Regex("\\s+and$"), "")
                    ?.trim()
                    .orEmpty()
                    .takeIf { it.isNotBlank() && it != "youtube" }

                val steps = mutableListOf<SkydiveActionStep>()
                if (extractedQuery != null) {
                    val encoded = URLEncoder.encode(extractedQuery, "UTF-8")
                    steps.add(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.OPEN_URL,
                            target = YOUTUBE_PKG,
                            value = "https://www.youtube.com/results?search_query=$encoded",
                            description = "Search YouTube for \"$extractedQuery\"",
                        )
                    )
                    steps.add(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.WAIT_MS,
                            value = "2800",
                            description = "Wait for YouTube search results to load",
                        )
                    )
                }
                val ordinalLabel = when (videoIdx) {
                    1 -> "1st"
                    2 -> "2nd"
                    3 -> "3rd"
                    else -> "${videoIdx}th"
                }
                steps.add(
                    SkydiveActionStep(
                        id = UUID.randomUUID().toString().take(8),
                        type = SkydiveActionType.CLICK_VIDEO_INDEX,
                        target = YOUTUBE_PKG,
                        value = videoIdx.toString(),
                        description = "Click the $ordinalLabel YouTube video result",
                    )
                )
                if (wantsFactCheck) {
                    steps.add(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.WAIT_MS,
                            value = "2400",
                            description = "Wait for video details to load",
                        )
                    )
                    steps.add(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.READ_VIDEO_CONTENT,
                            target = YOUTUBE_PKG,
                            description = "Read video title and description",
                        )
                    )
                    steps.add(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.FACT_CHECK_IN_CHROME,
                            target = CHROME_PKG,
                            description = "Fact-check video content in Chrome",
                        )
                    )
                }
                val reply = when {
                    extractedQuery != null && wantsFactCheck ->
                        "Searching YouTube for $extractedQuery, opening the $ordinalLabel video, and checking it in Chrome!"
                    extractedQuery != null ->
                        "Searching YouTube for $extractedQuery and opening the $ordinalLabel video!"
                    wantsFactCheck ->
                        "Opening the $ordinalLabel video and checking it in Chrome!"
                    else ->
                        "Opening the $ordinalLabel video on YouTube!"
                }
                return SkydivePlan(
                    goal = goal,
                    providerLabel = "ANYADIVE Multi-Step",
                    spokenReply = reply,
                    emotion = if (wantsFactCheck) AnyaEmotion.CURIOUS else AnyaEmotion.EXCITED,
                    steps = steps,
                )
            }

            // 1) "open chrome and search <something> on youtube" or "search <something> on youtube"
            val ytQueryRegex = Regex("(?:search(?: for)?|find|look up|play)\\s+(.+?)\\s+(?:on|in)\\s+youtube\\b")
            ytQueryRegex.find(q)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { term ->
                val encoded = URLEncoder.encode(term, "UTF-8")
                return SkydivePlan(
                    goal = goal,
                    providerLabel = "ANYADIVE Fast Intent",
                    spokenReply = "Searching YouTube for $term!",
                    emotion = AnyaEmotion.EXCITED,
                    steps = listOf(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.OPEN_URL,
                            target = preferredBrowser,
                            value = "https://www.youtube.com/results?search_query=$encoded",
                            description = "Search \"$term\" on YouTube${if (wantsChrome) " in Chrome" else " app"}",
                        )
                    ),
                )
            }

            // 1B) "open youtube and search (for) <query>" / "open youtube search <query>" / "youtube search <query>"
            val openYtAndSearchRegex = Regex(
                "(?:(?:open|launch|go\\s+to)\\s+youtube\\s+(?:and\\s+|then\\s+|to\\s+)?(?:search(?:\\s+for)?|find|look\\s+up|play)\\s+|youtube\\s+(?:and\\s+)?(?:search(?:\\s+for)?|for)\\s+)(.+)"
            )
            openYtAndSearchRegex.find(q)?.groupValues?.getOrNull(1)?.trim()?.let { rawTerm ->
                val cleanedTerm = rawTerm
                    .replace(Regex("\\s+(?:on|in)\\s+youtube$"), "")
                    .replace(Regex("\\s+(?:in|on|using)\\s+(?:chrome|browser)$"), "")
                    .trim()
                if (cleanedTerm.isNotEmpty() && cleanedTerm != "for") {
                    val encoded = URLEncoder.encode(cleanedTerm, "UTF-8")
                    return SkydivePlan(
                        goal = goal,
                        providerLabel = "ANYADIVE Fast Intent",
                        spokenReply = "Opening YouTube and searching for $cleanedTerm!",
                        emotion = AnyaEmotion.EXCITED,
                        steps = listOf(
                            SkydiveActionStep(
                                id = UUID.randomUUID().toString().take(8),
                                type = SkydiveActionType.OPEN_URL,
                                target = if (wantsChrome) CHROME_PKG else YOUTUBE_PKG,
                                value = "https://www.youtube.com/results?search_query=$encoded",
                                description = "Open ${if (wantsChrome) "Chrome" else "YouTube"} and search \"$cleanedTerm\"",
                            )
                        ),
                    )
                }
            }

            // 2) "open chrome and search youtube" / "open chrome and go to youtube" / "open youtube in chrome"
            if (q.contains("youtube") && (wantsChrome || q.contains("search youtube") || q.contains("open youtube in") || q.contains("go to youtube"))) {
                val afterYoutube = Regex("(?:youtube\\s+(?:for|and search|search)\\s+)(.+)").find(q)?.groupValues?.getOrNull(1)?.trim()
                val url = if (!afterYoutube.isNullOrBlank()) {
                    "https://www.youtube.com/results?search_query=${URLEncoder.encode(afterYoutube, "UTF-8")}"
                } else {
                    "https://www.youtube.com"
                }
                return SkydivePlan(
                    goal = goal,
                    providerLabel = "ANYADIVE Fast Intent",
                    spokenReply = if (!afterYoutube.isNullOrBlank()) "Opening YouTube and searching for $afterYoutube!" else "Opening YouTube in Chrome for you!",
                    emotion = AnyaEmotion.EXCITED,
                    steps = listOf(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.OPEN_URL,
                            target = if (wantsChrome || afterYoutube.isNullOrBlank()) CHROME_PKG else YOUTUBE_PKG,
                            value = url,
                            description = if (!afterYoutube.isNullOrBlank()) "Open Chrome and search YouTube for \"$afterYoutube\"" else "Open YouTube in Chrome",
                        )
                    ),
                )
            }

            // 3) "open chrome and search <query>" / "search <query> on chrome" / "google <query>"
            val webSearchRegex = Regex("(?:open\\s+(?:chrome|browser)\\s+(?:and|then|to)\\s+(?:search(?: for)?|google|look up|find)\\s+|search(?: for)?\\s+|google\\s+)(.+)")
            webSearchRegex.find(q)?.groupValues?.getOrNull(1)?.trim()?.let { rawTerm ->
                val cleanedTerm = rawTerm
                    .replace(Regex("\\s+(?:in|on|using)\\s+(?:chrome|google|browser)$"), "")
                    .trim()
                if (cleanedTerm.isNotEmpty() && cleanedTerm != "for" && !cleanedTerm.startsWith("in ")) {
                    val url = when {
                        cleanedTerm == "youtube" -> "https://www.youtube.com"
                        cleanedTerm.startsWith("http://") || cleanedTerm.startsWith("https://") -> cleanedTerm
                        Regex("^[a-z0-9-]+\\.(com|org|net|in|io|dev|co)$").matches(cleanedTerm) -> "https://$cleanedTerm"
                        else -> "https://www.google.com/search?q=${URLEncoder.encode(cleanedTerm, "UTF-8")}"
                    }
                    return SkydivePlan(
                        goal = goal,
                        providerLabel = "ANYADIVE Fast Intent",
                        spokenReply = if (url == "https://www.youtube.com") "Opening YouTube in Chrome!" else "Searching for $cleanedTerm in Chrome!",
                        emotion = AnyaEmotion.EXCITED,
                        steps = listOf(
                            SkydiveActionStep(
                                id = UUID.randomUUID().toString().take(8),
                                type = SkydiveActionType.OPEN_URL,
                                target = CHROME_PKG,
                                value = url,
                                description = if (url == "https://www.youtube.com") "Open YouTube in Chrome" else "Search \"$cleanedTerm\" in Chrome",
                            )
                        ),
                    )
                }
            }

            // 4) Direct "open <app>" (single command without complex follow-up)
            val openAppMatch = Regex("^(?:please\\s+)?(?:open|launch|start)\\s+([a-z0-9 ._-]{2,28})$").find(q)
            if (openAppMatch != null) {
                val appName = openAppMatch.groupValues[1].trim()
                if (!appName.contains(" and ") && !appName.contains("notification")) {
                    return SkydivePlan(
                        goal = goal,
                        providerLabel = "ANYADIVE Fast Intent",
                        spokenReply = "Opening ${appName.replaceFirstChar { it.uppercaseChar() }}!",
                        emotion = AnyaEmotion.HAPPY,
                        steps = listOf(
                            SkydiveActionStep(
                                id = UUID.randomUUID().toString().take(8),
                                type = SkydiveActionType.OPEN_APP,
                                target = appName,
                                description = "Open $appName",
                            )
                        ),
                    )
                }
            }

            // 4B) Direct "tap <target>" / "walk to <target> and tap" / "click <target>"
            com.example.anya_companion.AnyaTravelPlanner.parseTapCommand(goal)?.let { targetLabel ->
                return SkydivePlan(
                    goal = goal,
                    providerLabel = "ANYADIVE Walk & Tap",
                    spokenReply = "On my way to tap $targetLabel!",
                    emotion = AnyaEmotion.HAPPY,
                    steps = listOf(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.TAP_TEXT,
                            target = targetLabel,
                            description = "Walk/travel to \"$targetLabel\" and tap it",
                        )
                    ),
                )
            }

            // 5) Simple system navigation
            return when {
                q == "go back" || q == "press back" || q == "back" -> SkydivePlan(
                    goal, "ANYADIVE Fast Intent", "Going back!", AnyaEmotion.NEUTRAL,
                    listOf(SkydiveActionStep(UUID.randomUUID().toString().take(8), SkydiveActionType.PRESS_BACK, description = "Press Back")),
                )
                q == "go home" || q == "home screen" -> SkydivePlan(
                    goal, "ANYADIVE Fast Intent", "Going home!", AnyaEmotion.HAPPY,
                    listOf(SkydiveActionStep(UUID.randomUUID().toString().take(8), SkydiveActionType.PRESS_HOME, description = "Go to Home screen")),
                )
                q == "scroll down" -> SkydivePlan(
                    goal, "ANYADIVE Fast Intent", "Scrolling down!", AnyaEmotion.NEUTRAL,
                    listOf(SkydiveActionStep(UUID.randomUUID().toString().take(8), SkydiveActionType.SCROLL_DOWN, description = "Scroll down")),
                )
                q == "scroll up" -> SkydivePlan(
                    goal, "ANYADIVE Fast Intent", "Scrolling up!", AnyaEmotion.NEUTRAL,
                    listOf(SkydiveActionStep(UUID.randomUUID().toString().take(8), SkydiveActionType.SCROLL_UP, description = "Scroll up")),
                )
                q == "open notifications" || q == "show notifications" -> SkydivePlan(
                    goal, "ANYADIVE Fast Intent", "Opening notifications!", AnyaEmotion.NEUTRAL,
                    listOf(SkydiveActionStep(UUID.randomUUID().toString().take(8), SkydiveActionType.OPEN_NOTIFICATIONS, description = "Open notification shade")),
                )
                else -> null
            }
        }

        /**
         * Pure-Kotlin forgiving JSON extractor so both JVM unit tests and smaller local Ollama models
         * parse cleanly even if the model wraps JSON in markdown code fences.
         */
        fun parsePlanFromModelOutput(
            goal: String,
            providerLabel: String,
            rawText: String,
            latencyMs: Long = 0L,
        ): SkydivePlan {
            val cleaned = rawText
                .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
                .replace("```", "")
                .trim()
            val startIdx = cleaned.indexOf('{')
            val endIdx = cleaned.lastIndexOf('}')
            val jsonSlice = if (startIdx >= 0 && endIdx > startIdx) {
                cleaned.substring(startIdx, endIdx + 1)
            } else {
                ""
            }

            val replyMatch = Regex("\"reply\"\\s*:\\s*\"([^\"]*)\"").find(jsonSlice)?.groupValues?.getOrNull(1)
            val emotionRaw = Regex("\"emotion\"\\s*:\\s*\"([a-zA-Z_]+)\"").find(jsonSlice)
                ?.groupValues?.getOrNull(1)?.uppercase(Locale.US)
            val emotion = AnyaEmotion.entries.firstOrNull { it.name == emotionRaw } ?: AnyaEmotion.HAPPY

            val stepRegex = Regex("\\{[^{}]*\"type\"\\s*:\\s*\"([A-Z_]+)\"[^{}]*\\}")
            val steps = stepRegex.findAll(jsonSlice).map { match ->
                val block = match.value
                val typeRaw = match.groupValues[1]
                val actionType = SkydiveActionType.entries.firstOrNull { it.name == typeRaw }
                    ?: SkydiveActionType.SPEAK_ONLY
                val target = Regex("\"target\"\\s*:\\s*\"([^\"]*)\"").find(block)?.groupValues?.getOrNull(1).orEmpty()
                val value = Regex("\"value\"\\s*:\\s*\"([^\"]*)\"").find(block)?.groupValues?.getOrNull(1).orEmpty()
                val desc = Regex("\"description\"\\s*:\\s*\"([^\"]*)\"").find(block)?.groupValues?.getOrNull(1)
                    .orEmpty()
                    .ifBlank { actionType.name.replace('_', ' ').lowercase(Locale.US) }
                SkydiveActionStep(
                    id = UUID.randomUUID().toString().take(8),
                    type = actionType,
                    target = target,
                    value = value,
                    description = desc,
                )
            }.toList()

            val fallbackReply = replyMatch?.takeIf { it.isNotBlank() }
                ?: cleaned.lineSequence().firstOrNull { it.isNotBlank() }?.take(140)
                ?: "Got it! Let me take a look."

            return SkydivePlan(
                goal = goal,
                providerLabel = providerLabel,
                spokenReply = fallbackReply,
                emotion = emotion,
                steps = steps.ifEmpty {
                    listOf(
                        SkydiveActionStep(
                            id = UUID.randomUUID().toString().take(8),
                            type = SkydiveActionType.SPEAK_ONLY,
                            description = "Reply directly without screen interaction",
                        )
                    )
                },
                latencyMs = latencyMs,
            )
        }

        data class WhatsAppDraftRequest(
            val contactName: String,
            val messageBody: String,
        )

        /**
         * Extracts contact name and message text from natural WhatsApp voice commands:
         * - "open whatsapp and send hi bro to rahul"
         * - "open whatsapp and send a message to rahul saying hi bro"
         * - "send message to rahul on whatsapp saying hi bro"
         * - "whatsapp rahul saying good morning"
         * - "message rahul hello on whatsapp"
         */
        fun parseWhatsAppDraftRequest(rawGoal: String): WhatsAppDraftRequest? {
            val cleaned = stripWakeWordPrefix(rawGoal).ifBlank { rawGoal.trim() }
                .replace(Regex("\\s+"), " ")
                .trim()
            if (!cleaned.contains("whatsapp", ignoreCase = true)) return null

            val patterns = listOf(
                // "send (a) message to <contact> (on whatsapp) saying/that/message <body>"
                Regex("(?i)send\\s+(?:a\\s+)?message\\s+to\\s+(.+?)\\s+(?:on|in|via)\\s+whatsapp\\s+(?:saying|that|:|message)?\\s*(.+)"),
                // "(open whatsapp and) send (a) message to <contact> saying/that <body>"
                Regex("(?i)(?:open\\s+whatsapp\\s+(?:and|then)\\s+)?send\\s+(?:a\\s+)?(?:text|message)\\s+to\\s+(.+?)\\s+(?:saying|that|:)\\s*(.+)"),
                // "(open whatsapp and) send <body> to <contact> (on whatsapp)"
                Regex("(?i)(?:open\\s+whatsapp\\s+(?:and|then)\\s+)?send\\s+(.+?)\\s+to\\s+(.+?)(?:\\s+(?:on|in|via)\\s+whatsapp)?$"),
                // "message <contact> (on whatsapp) saying <body>"
                Regex("(?i)(?:message|text|msg)\\s+(.+?)(?:\\s+(?:on|in|via)\\s+whatsapp)?\\s+(?:saying|that|:)\\s*(.+)"),
                // "whatsapp <contact> saying <body>"
                Regex("(?i)whatsapp\\s+(.+?)\\s+(?:saying|that|:)\\s*(.+)"),
            )

            for ((idx, regex) in patterns.withIndex()) {
                val m = regex.find(cleaned) ?: continue
                val (rawContact, rawMsg) = if (idx == 2) {
                    m.groupValues[2] to m.groupValues[1]
                } else {
                    m.groupValues[1] to m.groupValues[2]
                }
                val contact = rawContact
                    .replace(Regex("(?i)\\b(?:on|in|via)\\s+whatsapp\\b"), "")
                    .trim(' ', ',', '.', ':', ';', '"', '\'')
                val msg = rawMsg
                    .replace(Regex("(?i)\\b(?:on|in|via)\\s+whatsapp$"), "")
                    .trim(' ', ',', '.', ':', ';', '"', '\'')
                if (contact.isNotBlank() && msg.isNotBlank() &&
                    !msg.equals("a message", ignoreCase = true) &&
                    !msg.equals("message", ignoreCase = true)
                ) {
                    return WhatsAppDraftRequest(contactName = contact, messageBody = msg)
                }
            }
            return null
        }
    }
}
