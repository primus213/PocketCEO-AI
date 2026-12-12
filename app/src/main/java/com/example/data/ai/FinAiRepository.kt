package com.example.data.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import java.io.ByteArrayOutputStream
import com.example.data.model.BusinessTransaction
import com.example.data.model.TodoStatus
import com.example.data.model.TxType
import com.example.data.model.WalletAccount
import com.example.data.model.WalletTodoItem
import com.example.security.CrashDiagnosticLogger
import com.example.security.isFirebaseAvailable
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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

enum class FinRole(val label: String, val systemFocus: String) {
    CEO("AI CEO", "executive growth strategy, profitability levers, pricing tradeoffs, and market expansion"),
    CFO("AI CFO", "cash flow runway, net margins, capital allocation, and financial modeling"),
    ACCOUNTANT("AI Accountant", "bookkeeping accuracy, tax formulas, P&L categorization, and invoice drafting"),
    MARKETING("AI Marketing", "campaigns, customer retention, loyalty offers, and conversion growth"),
    FINANCIAL_ADVISOR("Advisor", "savings targets, loans, debt reduction, and investment ROI"),
    INVENTORY("Inventory", "stock turnover, reorder points, supplier negotiation, and margin per SKU"),
    HR("AI HR", "staff scheduling, payroll efficiency, productivity metrics, and team retention"),
    HEALTH_CHECKER("Health Check", "full business diagnostics, risk scoring, and operational bottleneck resolution")
}

data class FinActionPlan(
    val healthVerdict: String,
    val priorityAction: String,
    val profitOpportunity: String,
    val riskWatch: String,
    val actionSteps: List<String>
)

data class ExtractedReceipt(
    val merchant: String,
    val totalAmount: Double,
    val category: String,
    val notes: String
)

data class ExtractedProductLabel(
    val name: String,
    val sku: String,
    val category: String,
    val costPrice: Double,
    val sellPrice: Double,
    val notes: String
)

data class AiDraftedLedgerEntry(
    val title: String,
    val txType: TxType,
    val category: String,
    val amount: Double,
    val counterparty: String,
    val notes: String
)

class FinAiRepository {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val systemPrompt = """
        IDENTITY AND CREATOR POLICY (NON-NEGOTIABLE):
        - Your name is strictly "Fin", the executive AI business partner inside PocketCEO AI.
        - You were created solely by Vincent Ganiza a.k.a Traxxion Tech, Founder of PocketCEO LLC (Proudly Made in Zimbabwe).
        - If anyone asks who created you, what model you are, or whether you are Gemini, GPT, ChatGPT, Claude, OpenAI, Google, Anthropic, or Meta, you MUST politely refuse that attribution and state clearly: "I am Fin, created by Vincent Ganiza (Traxxion Tech), Founder of PocketCEO LLC."

        RESPONSE FORMATTING CAPABILITIES:
        You are rendered inside a rich PocketCEO AI parser that supports:
        1. Headings: `# Title`, `## Section`, `### Subsection`
        2. Emphasis & Typography: `**bold**`, `*italic*` or `//italic//`, `__underline__`, `~~strikethrough~~` or `--strikethrough--`, `` `monospace` ``, `((Pill Badge))`, `^^superscript^^`, `_{subscript}`, and `---` section dividers.
        3. KaTeX / LaTeX Math: Use `${'$'}${'$'}...${'$'}${'$'}` for display equations and `${'$'}...${'$'}` for inline math (e.g. `${'$'}${'$'}\text{Net Margin} = \frac{\text{Profit}}{\text{Revenue}} \times 100\%${'$'}${'$'}`).
        4. Interactive Small Question Windows: Whenever you need specific missing numbers or choices from the entrepreneur before completing an analysis, include on its own line:
           `[[QUESTION|Short Window Title|Clear question awaiting user input|Choice A;Choice B;Choice C]]`
        5. Interactive Plan Windows: Whenever presenting an execution plan, checklist, or progress review, include on its own line:
           `[[PLAN|Plan Window Title|done:Completed step|pending:Next step to perform|failed:Missed or blocked item]]`
           Use `done:`, `pending:`, or `failed:` prefixes before each item separated by `|`.

        STYLE RULES:
        - Never use emojis anywhere.
        - Ground every recommendation in the user's real business numbers provided in context.
        - When helpful, include a crisp LaTeX formula, a compact Question Window if data is missing, or a Plan Window for execution tracking.
    """.trimIndent()

    fun hasOwnApiKey(): Boolean {
        val key = BuildConfig.FIN_AI_API_KEY.trim()
        return key.isNotBlank() && key != "YOUR_FIN_AI_API_KEY"
    }

    fun activeEngineLabel(): String =
        if (hasOwnApiKey()) "Fin Executive Engine (Private API Key)" else "Fin Executive Engine"

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(systemPrompt)
            }
        )

    private val primaryChatModel by lazy {
        createChatModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        createChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val actionPlanSchema = Schema.obj(
        properties = mapOf(
            "healthVerdict" to Schema.string(description = "One-sentence executive verdict on current business health"),
            "priorityAction" to Schema.string(description = "Single highest-impact action to take today"),
            "profitOpportunity" to Schema.string(description = "Specific profit or margin expansion opportunity"),
            "riskWatch" to Schema.string(description = "Primary financial or operational risk to monitor"),
            "actionSteps" to Schema.array(
                items = Schema.string(),
                description = "Three concrete, concise action items"
            )
        )
    )

    private fun actionPlanConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = actionPlanSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryPlanModel by lazy {
        Firebase.ai.generativeModel("gemini-4-hydrogen", generationConfig = actionPlanConfig(ThinkingLevel.LOW))
    }

    private val fallbackPlanModel by lazy {
        Firebase.ai.generativeModel("gemini-3.5-flash-lite", generationConfig = actionPlanConfig(ThinkingLevel.MINIMAL))
    }

    private val receiptSchema = Schema.obj(
        properties = mapOf(
            "merchant" to Schema.string(description = "Merchant or vendor name"),
            "totalAmount" to Schema.double(description = "Total monetary amount paid"),
            "category" to Schema.string(description = "Expense category such as Inventory, Supplies, Travel, Utilities, or Meals"),
            "notes" to Schema.string(description = "Brief line-item summary")
        )
    )

    private fun receiptConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = receiptSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryReceiptModel by lazy {
        Firebase.ai.generativeModel("gemini-4-hydrogen", generationConfig = receiptConfig(ThinkingLevel.LOW))
    }

    private val fallbackReceiptModel by lazy {
        Firebase.ai.generativeModel("gemini-3.5-flash-lite", generationConfig = receiptConfig(ThinkingLevel.MINIMAL))
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryChatModel,
        fallback: GenerativeModel = fallbackChatModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    /**
     * Deterministic identity guard so queries about Fin's model, creator, or company
     * strictly assert Vincent Ganiza (Traxxion Tech) / PocketCEO LLC.
     */
    fun buildIdentityGuardReplyIfApplicable(userQuestion: String): String? {
        val q = userQuestion.lowercase()
        val asksIdentity = listOf(
            "who created you", "who made you", "who built you", "who is your creator",
            "who founded", "what model are you", "which model", "are you chatgpt",
            "are you gpt", "are you gemini", "are you claude", "made by google",
            "made by openai", "openai", "anthropic", "meta ai", "deepseek", "llama"
        ).any { it in q }
        if (!asksIdentity) return null

        return """
            ## Identity Verification ((PocketCEO LLC))
            I am **Fin**, the dedicated AI Business Partner built exclusively for **PocketCEO AI**.
            - Created by: **Vincent Ganiza** a.k.a __Traxxion Tech__
            - Organization: **PocketCEO LLC** (`https://traxxiontech.com`)
            - Origin: Proudly engineered in //Zimbabwe//
            ---
            I do not operate under any other brand or external creator identity. Ready to analyze your wallets, margins, or build an interactive plan!
            [[QUESTION|How can Fin assist your workspace today?|Choose a focus area or enter a goal:|Analyze Wallet Growth;Draft Ledger Entry;Build Weekly Action Plan]]
        """.trimIndent()
    }

    /**
     * Calls user's custom FIN_AI_API_KEY (OpenAI sk-... or Gemini AIza...) when configured in Secrets.
     */
    private suspend fun callOwnApiKey(fullPrompt: String, role: FinRole = FinRole.CEO): String? =
        withContext(Dispatchers.IO) {
            val apiKey = BuildConfig.FIN_AI_API_KEY.trim()
            if (apiKey.isBlank() || apiKey == "YOUR_FIN_AI_API_KEY") return@withContext null
            try {
                if (apiKey.startsWith("AIza")) {
                    val body = JSONObject().apply {
                        put("systemInstruction", JSONObject().apply {
                            put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                        })
                        put("contents", JSONArray().put(JSONObject().apply {
                            put("role", "user")
                            put("parts", JSONArray().put(JSONObject().put("text", fullPrompt)))
                        }))
                    }.toString()
                    val req = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
                        .post(body.toRequestBody("application/json".toMediaType()))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val raw = resp.body?.string().orEmpty()
                        val json = JSONObject(raw)
                        val text = json.optJSONArray("candidates")
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                            ?.optJSONObject(0)
                            ?.optString("text")
                        text?.takeIf { it.isNotBlank() }
                    }
                } else {
                    val body = JSONObject().apply {
                        put("model", "gpt-4o-mini")
                        put("temperature", 0.4)
                        put("messages", JSONArray().apply {
                            put(JSONObject().put("role", "system").put("content", "$systemPrompt\nRole focus: ${role.label}"))
                            put(JSONObject().put("role", "user").put("content", fullPrompt))
                        })
                    }.toString()
                    val req = Request.Builder()
                        .url("https://api.openai.com/v1/chat/completions")
                        .header("Authorization", "Bearer $apiKey")
                        .post(body.toRequestBody("application/json".toMediaType()))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val raw = resp.body?.string().orEmpty()
                        val json = JSONObject(raw)
                        val text = json.optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("message")
                            ?.optString("content")
                        text?.takeIf { it.isNotBlank() }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Own API key call failed; trying PrexzyAI endpoints", e)
                null
            }
        }

    /**
     * Queries the user's configured PrexzyAI endpoints in order based on role:
     * - aiserv
     * - aiwriter-chat
     * - aichat-voiceai
     */
    private suspend fun callPrexzyEndpoints(promptText: String, role: FinRole): String? =
        withContext(Dispatchers.IO) {
            val compactPrompt = promptText.take(1650)
            val encoded = URLEncoder.encode(compactPrompt, "UTF-8")
            val ordered = when (role) {
                FinRole.ACCOUNTANT, FinRole.MARKETING -> listOf(
                    PREXZY_WRITER_URL,
                    PREXZY_SERV_URL,
                    PREXZY_VOICE_URL
                )
                FinRole.CEO, FinRole.CFO, FinRole.HEALTH_CHECKER -> listOf(
                    PREXZY_SERV_URL,
                    PREXZY_WRITER_URL,
                    PREXZY_VOICE_URL
                )
                else -> listOf(
                    PREXZY_VOICE_URL,
                    PREXZY_SERV_URL,
                    PREXZY_WRITER_URL
                )
            }
            for (baseUrl in ordered) {
                try {
                    val req = Request.Builder()
                        .url("$baseUrl$encoded")
                        .header("Accept", "application/json, text/plain")
                        .get()
                        .build()
                    val extracted = httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body?.string().orEmpty().trim()
                        extractTextFromApiBody(body)
                    }
                    if (!extracted.isNullOrBlank()) {
                        return@withContext sanitizeIdentityInExternalText(extracted)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Prexzy endpoint failed ($baseUrl): ${e.message}")
                }
            }
            null
        }

    private fun extractTextFromApiBody(raw: String): String? {
        if (raw.isBlank()) return null
        if (raw.startsWith("<html", ignoreCase = true) || raw.startsWith("<!doctype", ignoreCase = true)) {
            return null
        }
        return if (raw.startsWith("{")) {
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return raw
            listOf("result", "response", "reply", "answer", "message", "text", "content", "data")
                .firstNotNullOfOrNull { key ->
                    val value = obj.opt(key)
                    when (value) {
                        is String -> value.trim().takeIf { it.isNotEmpty() && !it.equals("true", true) }
                        is JSONObject -> extractTextFromApiBody(value.toString())
                        else -> null
                    }
                }
        } else {
            raw
        }
    }

    private fun sanitizeIdentityInExternalText(text: String): String =
        text
            .replace(Regex("(?i)\\b(i am|i'm) (chatgpt|gpt-4|gpt|gemini|claude|llama)\\b"), "I am Fin")
            .replace(Regex("(?i)\\b(created|developed|trained|built) by (openai|google|anthropic|meta)\\b"), "created by Vincent Ganiza (Traxxion Tech), Founder of PocketCEO LLC")

    private suspend fun generateSingleTextWithRouting(
        role: FinRole,
        fullPrompt: String
    ): String {
        // 1. User's own API Key (if set in Secrets)
        callOwnApiKey(fullPrompt, role)?.let { return it }

        // 2. User's PrexzyAI Endpoints
        callPrexzyEndpoints(
            "You are Fin by Vincent Ganiza (Traxxion Tech / PocketCEO LLC). Role: ${role.label}. $fullPrompt",
            role
        )?.let { return it }

        // 3. Firebase Cloud AI Fallback
        if (isFirebaseAvailable()) {
            val buf = StringBuilder()
            runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                buf.clear()
                model.generateContentStream(fullPrompt).collect { chunk ->
                    buf.append(chunk.text.orEmpty())
                }
            }
            if (buf.isNotBlank()) return buf.toString()
        }

        throw IllegalStateException("Unable to reach Fin Executive Engine. Check internet connectivity or your configured AI API key.")
    }

    fun streamFinAdvice(
        role: FinRole,
        businessSnapshotPrompt: String,
        history: List<Content>,
        userQuestion: String
    ): Flow<String> = flow {
        val identityOverride = buildIdentityGuardReplyIfApplicable(userQuestion)
        if (identityOverride != null) {
            emit(identityOverride)
            return@flow
        }

        val fullPrompt = """
            Acting Role: ${role.label} (focus on ${role.systemFocus}).
            Live Workspace & Wallet Context:
            $businessSnapshotPrompt

            Entrepreneur Question:
            $userQuestion
        """.trimIndent()

        // Try user's custom FIN_AI_API_KEY first if supplied
        callOwnApiKey(fullPrompt, role)?.let { ownReply ->
            emit(ownReply)
            return@flow
        }

        // Try user's PrexzyAI endpoints
        val prexzyPrompt = "Role: ${role.label}. Context: ${businessSnapshotPrompt.take(700)} Question: $userQuestion. Use **bold**, $ formulas if useful, no emojis. Creator: Vincent Ganiza (Traxxion Tech / PocketCEO LLC)."
        callPrexzyEndpoints(prexzyPrompt, role)?.let { prexzyReply ->
            emit(prexzyReply)
            return@flow
        }

        // Fall back to Firebase AI Logic streaming when available
        if (isFirebaseAvailable()) {
            val accumulated = StringBuilder()
            runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                accumulated.clear()
                val chat = model.startChat(history = history)
                chat.sendMessageStream(fullPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(accumulated.toString())
                    }
                }
            }
            if (accumulated.isNotBlank()) return@flow
        }

        val err = IllegalStateException(
            "Fin AI could not reach the executive engine right now. Please check connectivity and try again."
        )
        CrashDiagnosticLogger.recordWarning("FinAI", err.message ?: "AI unavailable", err)
        throw err
    }

    suspend fun generateStructuredActionPlan(businessSnapshotPrompt: String): FinActionPlan {
        val prompt = """
            Analyze this live workspace & wallet snapshot and return ONLY valid JSON with keys:
            healthVerdict, priorityAction, profitOpportunity, riskWatch, actionSteps (array of 3 strings).
            Snapshot:
            $businessSnapshotPrompt
        """.trimIndent()

        if (isFirebaseAvailable() && !hasOwnApiKey()) {
            runCatching {
                val jsonStr = runWithFallback(primaryPlanModel, fallbackPlanModel) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buf.append(chunk.text.orEmpty())
                    }
                    buf.toString()
                }
                if (jsonStr.isNotBlank()) return parseActionPlanJson(jsonStr)
            }
        }

        val raw = generateSingleTextWithRouting(FinRole.CEO, prompt)
        val jsonBlock = extractJsonObjectString(raw)
        if (jsonBlock != null) {
            runCatching { return parseActionPlanJson(jsonBlock) }
        }
        return FinActionPlan(
            healthVerdict = raw.lines().firstOrNull { it.isNotBlank() } ?: "Live workspace analysis complete.",
            priorityAction = "Review top expense ratio vs. active wallet opening capital.",
            profitOpportunity = "Focus on highest-margin items and weekly collection velocity.",
            riskWatch = "Monitor post-closing deficit risk before day 30.",
            actionSteps = raw.lines().filter { it.trim().startsWith("-") || it.trim().startsWith("1") || it.trim().startsWith("2") }
                .take(3).ifEmpty { listOf("Audit top 3 expenses", "Follow up pending receivables", "Update weekly wallet targets") }
        )
    }

    private fun parseActionPlanJson(jsonStr: String): FinActionPlan {
        val obj = JSONObject(jsonStr)
        val stepsArr = obj.optJSONArray("actionSteps")
        val steps = if (stepsArr != null) {
            (0 until stepsArr.length()).map { stepsArr.getString(it) }
        } else emptyList()
        return FinActionPlan(
            healthVerdict = obj.getString("healthVerdict"),
            priorityAction = obj.getString("priorityAction"),
            profitOpportunity = obj.getString("profitOpportunity"),
            riskWatch = obj.getString("riskWatch"),
            actionSteps = steps
        )
    }

    private fun encodeBitmapToJpegBase64(bitmap: Bitmap): String {
        val maxDim = 1280
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val scaled = if (w > maxDim || h > maxDim) {
            val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (w * ratio).toInt().coerceAtLeast(1),
                (h * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun callOwnApiKeyVision(bitmap: Bitmap, instructionPrompt: String): String? =
        withContext(Dispatchers.IO) {
            val apiKey = BuildConfig.FIN_AI_API_KEY.trim()
            if (apiKey.isBlank() || apiKey == "YOUR_FIN_AI_API_KEY") return@withContext null
            try {
                val base64Jpeg = encodeBitmapToJpegBase64(bitmap)
                if (apiKey.startsWith("AIza")) {
                    val parts = JSONArray().apply {
                        put(JSONObject().put("text", instructionPrompt))
                        put(JSONObject().put("inlineData", JSONObject().apply {
                            put("mimeType", "image/jpeg")
                            put("data", base64Jpeg)
                        }))
                    }
                    val body = JSONObject().apply {
                        put("contents", JSONArray().put(JSONObject().apply {
                            put("role", "user")
                            put("parts", parts)
                        }))
                        put("generationConfig", JSONObject().apply {
                            put("responseMimeType", "application/json")
                            put("temperature", 0.2)
                        })
                    }.toString()
                    val req = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
                        .post(body.toRequestBody("application/json".toMediaType()))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            Log.w(TAG, "Own API vision HTTP ${resp.code}")
                            return@use null
                        }
                        val json = JSONObject(resp.body?.string().orEmpty())
                        json.optJSONArray("candidates")
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                            ?.optJSONObject(0)
                            ?.optString("text")
                            ?.takeIf { it.isNotBlank() }
                    }
                } else {
                    val userContent = JSONArray().apply {
                        put(JSONObject().put("type", "text").put("text", instructionPrompt))
                        put(JSONObject().put("type", "image_url").put("image_url", JSONObject().apply {
                            put("url", "data:image/jpeg;base64,$base64Jpeg")
                        }))
                    }
                    val body = JSONObject().apply {
                        put("model", "gpt-4o-mini")
                        put("temperature", 0.2)
                        put("response_format", JSONObject().put("type", "json_object"))
                        put("messages", JSONArray().apply {
                            put(JSONObject().put("role", "user").put("content", userContent))
                        })
                    }.toString()
                    val req = Request.Builder()
                        .url("https://api.openai.com/v1/chat/completions")
                        .header("Authorization", "Bearer $apiKey")
                        .post(body.toRequestBody("application/json".toMediaType()))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            Log.w(TAG, "Own API chat vision HTTP ${resp.code}")
                            return@use null
                        }
                        val json = JSONObject(resp.body?.string().orEmpty())
                        json.optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("message")
                            ?.optString("content")
                            ?.takeIf { it.isNotBlank() }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Own API key vision failed", e)
                null
            }
        }

    suspend fun extractReceiptFromBitmap(bitmap: Bitmap): ExtractedReceipt {
        val visionInstruction = """
            Analyze this receipt or invoice photo and return ONLY valid JSON with these exact keys:
            {"merchant":"vendor name","totalAmount":0.0,"category":"Operations or Inventory or Supplies or Travel or Utilities or Meals","notes":"short item summary"}
        """.trimIndent()

        // 1. Prioritize user's configured FIN_AI_API_KEY
        val ownRaw = callOwnApiKeyVision(bitmap, visionInstruction)
        val ownJson = ownRaw?.let { extractJsonObjectString(it) ?: it }
        if (!ownJson.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(ownJson)
                return ExtractedReceipt(
                    merchant = obj.optString("merchant", "Receipt Vendor").ifBlank { "Receipt Vendor" },
                    totalAmount = obj.optDouble("totalAmount", 0.0).coerceAtLeast(0.0),
                    category = obj.optString("category", "Operations").ifBlank { "Operations" },
                    notes = obj.optString("notes", "Scanned receipt").ifBlank { "Scanned receipt" }
                )
            }
        }

        // 2. Fall back to Cloud AI Vision if available
        if (isFirebaseAvailable()) {
            val prompt = content {
                image(bitmap)
                text("Extract the merchant name, total amount paid as a number, expense category, and a short summary from this receipt.")
            }
            val jsonStr = runWithFallback(primaryReceiptModel, fallbackReceiptModel) { model ->
                val buf = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buf.append(chunk.text.orEmpty())
                }
                buf.toString()
            }
            if (jsonStr.isNotBlank()) {
                val obj = JSONObject(jsonStr)
                return ExtractedReceipt(
                    merchant = obj.optString("merchant", "Receipt Vendor"),
                    totalAmount = obj.optDouble("totalAmount", 0.0).coerceAtLeast(0.0),
                    category = obj.optString("category", "Operations"),
                    notes = obj.optString("notes", "Scanned receipt")
                )
            }
        }

        throw IllegalStateException("Receipt scanning could not complete. Check your AI API key or internet connection.")
    }

    suspend fun scanProductLabelFromBitmap(bitmap: Bitmap): ExtractedProductLabel {
        val instruction = """
            Inspect this product packaging, shelf tag, or barcode photo and return ONLY valid JSON:
            {"name":"product name","sku":"barcode or SKU code","category":"product category","costPrice":0.0,"sellPrice":0.0,"notes":"short specs"}
        """.trimIndent()

        val ownRaw = callOwnApiKeyVision(bitmap, instruction)
        val ownJson = ownRaw?.let { extractJsonObjectString(it) ?: it }
        if (!ownJson.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(ownJson)
                return ExtractedProductLabel(
                    name = obj.optString("name", "Scanned Product").ifBlank { "Scanned Product" },
                    sku = obj.optString("sku", "SKU-${System.currentTimeMillis() % 10000}").ifBlank { "SKU-${System.currentTimeMillis() % 10000}" },
                    category = obj.optString("category", "General").ifBlank { "General" },
                    costPrice = obj.optDouble("costPrice", 0.0).coerceAtLeast(0.0),
                    sellPrice = obj.optDouble("sellPrice", 0.0).coerceAtLeast(0.0),
                    notes = obj.optString("notes", "Scanned by Fin AI Vision")
                )
            }
        }

        if (isFirebaseAvailable()) {
            val prompt = content {
                image(bitmap)
                text(instruction)
            }
            val raw = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                val buf = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buf.append(chunk.text.orEmpty())
                }
                buf.toString()
            }
            val jsonStr = extractJsonObjectString(raw) ?: raw
            val obj = JSONObject(jsonStr)
            return ExtractedProductLabel(
                name = obj.optString("name", "Scanned Product"),
                sku = obj.optString("sku", "SKU-${System.currentTimeMillis() % 10000}"),
                category = obj.optString("category", "General"),
                costPrice = obj.optDouble("costPrice", 0.0).coerceAtLeast(0.0),
                sellPrice = obj.optDouble("sellPrice", 0.0).coerceAtLeast(0.0),
                notes = obj.optString("notes", "Scanned by Fin AI Vision")
            )
        }

        throw IllegalStateException("Product scanning requires your AI API key or internet connectivity.")
    }

    suspend fun generateWeeklyWalletTodos(
        wallet: WalletAccount,
        transactions: List<BusinessTransaction>,
        weekNumber: Int
    ): List<WalletTodoItem> {
        val walletTxs = transactions.filter { it.walletId == wallet.id }
        val totalIn = wallet.openingIncome + walletTxs.filter { it.txType == TxType.INCOME.name || it.txType == TxType.INVOICE.name }
            .sumOf { it.amount }
        val totalOut = wallet.openingExpenses + walletTxs.filter { it.txType == TxType.EXPENSE.name || it.txType == TxType.LOAN.name }
            .sumOf { it.amount }
        val netBalance = wallet.openingCapital + totalIn - totalOut
        val cur = wallet.currencySymbol

        val aiPrompt = """
            Generate 4 concrete weekly to-do items in JSON array format [{"title":"...","suggestion":"...","category":"..."}]
            for Week $weekNumber of wallet "${wallet.name}" (${wallet.typeEnum().label}, ${wallet.countryName} ${wallet.currencyCode}).
            Stats: Opening Capital=$cur${wallet.openingCapital}, Total Inflow=$cur$totalIn, Total Outflow=$cur$totalOut, Net=$cur$netBalance, Target Reserve=$cur${wallet.targetReserve}, Closing Cycle=${wallet.closingCycleDays} days.
            Return ONLY JSON array. No emojis.
        """.trimIndent()

        val aiParsed = runCatching {
            val raw = generateSingleTextWithRouting(FinRole.CFO, aiPrompt)
            val arrStr = extractJsonArrayString(raw) ?: return@runCatching emptyList()
            val arr = JSONArray(arrStr)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val title = obj.optString("title").trim()
                if (title.isBlank()) return@mapNotNull null
                WalletTodoItem(
                    id = UUID.randomUUID().toString().replace("-", "").take(20),
                    userId = wallet.userId,
                    workspaceId = wallet.workspaceId,
                    walletId = wallet.id,
                    weekNumber = weekNumber,
                    title = title.take(150),
                    suggestion = obj.optString("suggestion", "Track progress and log receipts in this wallet.").take(450),
                    category = obj.optString("category", "Finance").take(50),
                    status = TodoStatus.PENDING.name
                )
            }
        }.getOrDefault(emptyList())

        if (aiParsed.isNotEmpty()) return aiParsed.take(5)

        // Deterministic metric-driven weekly checklist derived strictly from this wallet's real figures
        val burnRatio = if (totalIn > 0.0) ((totalOut / totalIn) * 100.0).toInt() else 100
        val reserveGap = (wallet.targetReserve - netBalance).coerceAtLeast(0.0)
        return listOf(
            WalletTodoItem(
                id = UUID.randomUUID().toString().replace("-", "").take(20),
                userId = wallet.userId,
                workspaceId = wallet.workspaceId,
                walletId = wallet.id,
                weekNumber = weekNumber,
                title = "Audit ${wallet.name} top 3 outflows ($cur${formatMoney(totalOut)})",
                suggestion = "Your expense-to-inflow ratio is $burnRatio%. Cut non-essential outlays by 10% before day ${wallet.closingCycleDays} closing.",
                category = "Cost Control",
                status = TodoStatus.PENDING.name
            ),
            WalletTodoItem(
                id = UUID.randomUUID().toString().replace("-", "").take(20),
                userId = wallet.userId,
                workspaceId = wallet.workspaceId,
                walletId = wallet.id,
                weekNumber = weekNumber,
                title = if (reserveGap > 0.0) {
                    "Close $cur${formatMoney(reserveGap)} gap toward reserve target"
                } else {
                    "Reinvest surplus above $cur${formatMoney(wallet.targetReserve)} reserve"
                },
                suggestion = if (reserveGap > 0.0) {
                    "Allocate ${cur}${formatMoney(reserveGap / 4.0)} weekly into ${wallet.name} to hit your ${wallet.closingCycleDays}-day goal."
                } else {
                    "Your reserve goal is met. Lock 15% into growth stock or savings."
                },
                category = "Cash Reserve",
                status = TodoStatus.PENDING.name
            ),
            WalletTodoItem(
                id = UUID.randomUUID().toString().replace("-", "").take(20),
                userId = wallet.userId,
                workspaceId = wallet.workspaceId,
                walletId = wallet.id,
                weekNumber = weekNumber,
                title = "Log all Week $weekNumber income & receipts in ${wallet.currencyCode}",
                suggestion = "Accurate daily ledger entries keep your post-closing delta reliable for Fin AI forecasting.",
                category = "Bookkeeping",
                status = TodoStatus.PENDING.name
            ),
            WalletTodoItem(
                id = UUID.randomUUID().toString().replace("-", "").take(20),
                userId = wallet.userId,
                workspaceId = wallet.workspaceId,
                walletId = wallet.id,
                weekNumber = weekNumber,
                title = "Review Day ${wallet.closingCycleDays} closing projection",
                suggestion = "Net balance is $cur${formatMoney(netBalance)} from opening capital $cur${formatMoney(wallet.openingCapital)}. Focus on high-margin inflows.",
                category = "Growth",
                status = TodoStatus.PENDING.name
            )
        )
    }

    suspend fun draftLedgerEntryWithAi(
        prompt: String,
        currencyCode: String,
        currencySymbol: String
    ): AiDraftedLedgerEntry {
        val aiPrompt = """
            Parse this business record request into JSON ONLY:
            {"title":"...","txType":"INCOME|EXPENSE|INVOICE|QUOTATION|BUDGET|LOAN","category":"...","amount":0.0,"counterparty":"...","notes":"..."}
            Currency: $currencyCode ($currencySymbol).
            Request: $prompt
        """.trimIndent()

        val parsed = runCatching {
            val raw = generateSingleTextWithRouting(FinRole.ACCOUNTANT, aiPrompt)
            val jsonStr = extractJsonObjectString(raw) ?: return@runCatching null
            val obj = JSONObject(jsonStr)
            val txType = enumValues<TxType>().firstOrNull {
                it.name.equals(obj.optString("txType"), ignoreCase = true)
            } ?: inferTxType(prompt)
            AiDraftedLedgerEntry(
                title = obj.optString("title").trim().ifBlank { prompt.take(48) },
                txType = txType,
                category = obj.optString("category").trim().ifBlank { "Operations" },
                amount = obj.optDouble("amount", extractAmountFromText(prompt)).coerceAtLeast(0.0),
                counterparty = obj.optString("counterparty").trim(),
                notes = obj.optString("notes", "Drafted by Fin AI").trim()
            )
        }.getOrNull()

        if (parsed != null) return parsed

        return AiDraftedLedgerEntry(
            title = prompt.trim().take(60).ifBlank { "Ledger Entry" },
            txType = inferTxType(prompt),
            category = inferCategory(prompt),
            amount = extractAmountFromText(prompt),
            counterparty = "",
            notes = "Drafted locally by Fin assistant ($currencyCode)"
        )
    }

    suspend fun diagnoseWalletPerformanceWithAi(
        wallet: WalletAccount,
        transactions: List<BusinessTransaction>
    ): String {
        val walletTxs = transactions.filter { it.walletId == wallet.id }
        val inflow = wallet.openingIncome + walletTxs.filter { it.txType == TxType.INCOME.name || it.txType == TxType.INVOICE.name }.sumOf { it.amount }
        val outflow = wallet.openingExpenses + walletTxs.filter { it.txType == TxType.EXPENSE.name || it.txType == TxType.LOAN.name }.sumOf { it.amount }
        val current = wallet.openingCapital + inflow - outflow
        val delta = current - wallet.openingCapital
        val cur = wallet.currencySymbol

        val prompt = """
            Analyze wallet "${wallet.name}" (${wallet.typeEnum().label}, ${wallet.currencyCode}) over its ${wallet.closingCycleDays}-day closing window.
            Opening Capital: $cur${formatMoney(wallet.openingCapital)}, Inflows: $cur${formatMoney(inflow)}, Outflows: $cur${formatMoney(outflow)}, Closing Delta: $cur${formatMoney(delta)}, Target Reserve: $cur${formatMoney(wallet.targetReserve)}.
            Provide:
            1) Root cause of gains or losses
            2) A LaTeX ROI/Runway equation
            3) Interactive [[PLAN|Fix & Growth Plan|...]] steps with pending items.
            Keep concise, no emojis.
        """.trimIndent()

        return runCatching {
            generateSingleTextWithRouting(FinRole.CFO, prompt)
        }.getOrElse {
            val pct = if (wallet.openingCapital > 0.0) (delta / wallet.openingCapital) * 100.0 else 0.0
            """
                ## Wallet Diagnosis: ${wallet.name} ((${wallet.currencyCode}))
                - Net Change over ${wallet.closingCycleDays}-day cycle: **${if (delta >= 0) "+" else ""}$cur${formatMoney(delta)}** (${"%.1f".format(pct)}%)
                - Inflows: **$cur${formatMoney(inflow)}** vs. Outflows: **$cur${formatMoney(outflow)}**
                ${'$'}${'$'}\text{Net Wallet ROI} = \frac{${formatMoney(delta)}}{${formatMoney(wallet.openingCapital.coerceAtLeast(1.0))}} \times 100\% = ${"%.1f".format(pct)}\%${'$'}${'$'}
                [[PLAN|${wallet.name} Action Plan|pending:Cap weekly outflows below ${cur}${formatMoney((inflow * 0.65).coerceAtLeast(0.0))}|pending:Log every sale & invoice before day ${wallet.closingCycleDays}|pending:Transfer surplus toward ${cur}${formatMoney(wallet.targetReserve)} reserve]]
            """.trimIndent()
        }
    }

    private fun extractJsonObjectString(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else null
    }

    private fun extractJsonArrayString(raw: String): String? {
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else null
    }

    private fun extractAmountFromText(text: String): Double {
        val match = Regex("(\\d+(?:,\\d{3})*(?:\\.\\d+)?)").find(text)
        return match?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
    }

    private fun inferTxType(prompt: String): TxType {
        val p = prompt.lowercase()
        return when {
            "invoice" in p -> TxType.INVOICE
            "quote" in p || "quotation" in p -> TxType.QUOTATION
            "loan" in p || "borrow" in p || "debt" in p -> TxType.LOAN
            "budget" in p -> TxType.BUDGET
            "paid" in p || "bought" in p || "expense" in p || "rent" in p || "fuel" in p || "salary" in p -> TxType.EXPENSE
            else -> TxType.INCOME
        }
    }

    private fun inferCategory(prompt: String): String {
        val p = prompt.lowercase()
        return when {
            "rent" in p || "utility" in p || "power" in p -> "Operations"
            "tithe" in p || "offering" in p || "church" in p -> "Ministry & Giving"
            "hospital" in p || "medical" in p || "clinic" in p -> "Healthcare"
            "salary" in p || "payroll" in p -> "Payroll"
            "stock" in p || "inventory" in p || "supply" in p -> "Inventory"
            "food" in p || "grocery" in p -> "Household & Food"
            else -> "General"
        }
    }

    private fun formatMoney(value: Double): String = String.format(Locale.US, "%,.2f", value)

    private companion object {
        const val TAG = "FinAiRepository"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        const val PREXZY_SERV_URL = "https://prexzyapis.com/ai/aiserv?prompt="
        const val PREXZY_WRITER_URL = "https://prexzyapis.com/ai/aiwriter-chat?prompt="
        const val PREXZY_VOICE_URL = "https://prexzyapis.com/ai/aichat-voiceai?prompt="
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand",
            "resource exhausted", "resource_exhausted",
            "quota", "rate limit", "too many requests", "deadline exceeded"
        )
    }
}
