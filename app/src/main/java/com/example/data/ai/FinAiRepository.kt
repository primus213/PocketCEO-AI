package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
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
    CEO("AI CEO", "strategic growth, profitability levers, executive tradeoffs, and expansion"),
    CFO("AI CFO", "cash flow runway, net margins, tax planning, and debt/working capital control"),
    ACCOUNTANT("Accountant", "bookkeeping accuracy, tax deductions, P&L categorization, and invoices"),
    MARKETING("Marketing", "campaigns, customer retention, pricing offers, and loyalty conversion"),
    INVENTORY("Inventory", "stock turnover, reorder points, supplier negotiation, and margin per SKU"),
    HR("HR Coach", "staff scheduling, payroll efficiency, productivity, and team retention")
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
    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are Fin, the intelligent, concise, practical AI business partner inside PocketCEO AI. " +
                        "Always give grounded, numeric, actionable advice using the business context provided. " +
                        "Never use emojis. Use clean structured headings and bullet points."
                )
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

    fun streamFinAdvice(
        role: FinRole,
        businessSnapshotPrompt: String,
        history: List<Content>,
        userQuestion: String
    ): Flow<String> = flow {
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
