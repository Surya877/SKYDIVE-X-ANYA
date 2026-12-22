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
        You are SKYDIVE X ANYA, a cheerful, helpful Android automation planner.
        Return ONLY valid JSON (no markdown fences) with this exact schema:
        {
          "reply": "Short warm 1-sentence reply Anya will speak aloud.",
          "emotion": "HAPPY|EXCITED|CURIOUS|PLAYFUL|PROUD|WORRIED|CONFUSED|NEUTRAL",
          "steps": [
            {
              "type": "SPEAK_ONLY|OPEN_APP|TAP_TEXT|INPUT_TEXT|SCROLL_DOWN|SCROLL_UP|PRESS_BACK|PRESS_HOME|OPEN_RECENTS|OPEN_NOTIFICATIONS|WAIT_MS",
              "target": "app name, button text, or field hint (empty if N/A)",
              "value": "text to type or milliseconds (empty if N/A)",
              "description": "Clear human-readable description of this single action"
            }
          ]
        }
        Keep plans concise (1-4 steps). If the user is just chatting, return a single SPEAK_ONLY step.
        Current foreground app: ${activePackage.ifBlank { "unknown" }}
        Visible screen elements:
        ${screenSummary.take(1600)}
        User goal: $goal
    """.trimIndent()

    companion object {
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
    }
}
