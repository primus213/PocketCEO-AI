package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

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

class FinAiRepository {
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
            I do not operate under any other brand or external creator identity. Ready to analyze your revenue, margins, or build an interactive plan!
            [[QUESTION|How can Fin assist your business today?|Choose a focus area or type your target metric:|Analyze Profit Margins;Forecast Next Month;Build 30-Day Action Plan]]
        """.trimIndent()
    }

    private fun ensureFirebaseForAi() {
        if (!isFirebaseAvailable()) {
            val err = IllegalStateException(
                "Fin Cloud AI is unavailable because google-services.json was not bundled in this APK."
            )
            CrashDiagnosticLogger.recordError("FinAI", err.message ?: "Firebase AI unavailable", err)
            throw err
        }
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
        ensureFirebaseForAi()

        val fullPrompt = """
            Acting Role: ${role.label} (focus on ${role.systemFocus}).
            Live Business Context:
            $businessSnapshotPrompt

            Entrepreneur Question:
            $userQuestion
        """.trimIndent()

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
        if (accumulated.isBlank()) {
            throw IllegalStateException("Fin returned an empty response.")
        }
    }

    suspend fun generateStructuredActionPlan(businessSnapshotPrompt: String): FinActionPlan {
        ensureFirebaseForAi()
        val prompt = """
            Analyze this live business snapshot and produce a concise executive action plan:
            $businessSnapshotPrompt
        """.trimIndent()

        val jsonStr = runWithFallback(primaryPlanModel, fallbackPlanModel) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }
        if (jsonStr.isBlank()) throw IllegalStateException("Empty action plan JSON from model.")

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

    suspend fun extractReceiptFromBitmap(bitmap: Bitmap): ExtractedReceipt {
        ensureFirebaseForAi()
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
        if (jsonStr.isBlank()) throw IllegalStateException("Could not extract receipt details.")

        val obj = JSONObject(jsonStr)
        return ExtractedReceipt(
            merchant = obj.optString("merchant", "Receipt Vendor"),
            totalAmount = obj.optDouble("totalAmount", 0.0).coerceAtLeast(0.0),
            category = obj.optString("category", "Operations"),
            notes = obj.optString("notes", "Scanned receipt")
        )
    }

    private companion object {
        const val TAG = "FinAiRepository"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand",
            "resource exhausted", "resource_exhausted",
            "quota", "rate limit", "too many requests", "deadline exceeded"
        )
    }
}
