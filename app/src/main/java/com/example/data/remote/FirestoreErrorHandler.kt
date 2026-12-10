package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.data.model.BillingCycle
import com.example.data.model.SUPER_ADMIN_EMAIL
import com.example.data.model.SubscriptionGrant
import com.example.data.model.SubscriptionTier
import com.example.data.model.WalletAccount
import com.example.data.model.WalletTodoItem
import com.example.data.model.WorkspaceRecord
import com.example.data.model.resolveEffectiveTier
import com.example.data.model.safeEnumValueOf
import com.example.security.CrashDiagnosticLogger
import com.example.security.safeFirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = safeFirebaseAuth()?.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    CrashDiagnosticLogger.recordError("FirestoreError", "Operation ${operationType.value} on $path failed: ${rootError.message}", rootError)
    return jsonString
}

/**
 * Supabase REST mirror client using public project URL and Secrets-injected publishable key.
 */
class SupabaseMirrorClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean {
        val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY
        return BuildConfig.SUPABASE_URL.isNotBlank() &&
            key.isNotBlank() &&
            key != "YOUR_SUPABASE_PUBLISHABLE_KEY"
    }

    suspend fun checkHealth(): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext Result.failure(
                IllegalStateException("Supabase publishable key not configured in Secrets panel.")
            )
        }
        try {
            val req = Request.Builder()
                .url("${BuildConfig.SUPABASE_URL.trimEnd('/')}/rest/v1/")
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer ${BuildConfig.SUPABASE_PUBLISHABLE_KEY}")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success("Supabase endpoint reachable (HTTP ${resp.code})")
                } else {
                    Result.failure(IllegalStateException("Supabase responded HTTP ${resp.code}"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("SupabaseMirror", "Supabase check failed", e)
            Result.failure(e)
        }
    }

    suspend fun fetchSubscriptionGrant(
        email: String,
        userId: String,
        bearerToken: String? = null
    ): SubscriptionGrant? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        val authBearer = bearerToken?.takeIf { it.isNotBlank() } ?: BuildConfig.SUPABASE_PUBLISHABLE_KEY
        val normalizedEmail = email.trim().lowercase()
        val filter = buildList {
            if (userId.isNotBlank()) add("user_id.eq.${URLEncoder.encode(userId, "UTF-8")}")
            if (normalizedEmail.isNotBlank()) add("email.eq.${URLEncoder.encode(normalizedEmail, "UTF-8")}")
        }.joinToString(",")
        if (filter.isBlank()) return@withContext null

        try {
            val req = Request.Builder()
                .url("${BuildConfig.SUPABASE_URL.trimEnd('/')}/rest/v1/pocketceo_subscriptions?or=($filter)&order=updated_at.desc&limit=1")
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer $authBearer")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty().trim()
                if (!body.startsWith("[")) return@use null
                val arr = JSONArray(body)
                if (arr.length() == 0) return@use null
                val obj = arr.getJSONObject(0)
                val rawTier = safeEnumValueOf(obj.optString("tier"), SubscriptionTier.FREE)
                val expires = obj.optLong("expires_at_millis", 0L)
                val effective = resolveEffectiveTier(rawTier, expires)
                SubscriptionGrant(
                    id = obj.optString("id"),
                    email = obj.optString("email", normalizedEmail),
                    userId = obj.optString("user_id", userId),
                    tier = effective.name,
                    billingCycle = safeEnumValueOf(obj.optString("billing_cycle"), BillingCycle.MONTHLY).name,
                    startsAtMillis = obj.optLong("starts_at_millis", 0L),
                    expiresAtMillis = if (effective == SubscriptionTier.FREE) 0L else expires,
                    grantedBy = obj.optString("granted_by", SUPER_ADMIN_EMAIL)
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("SupabaseMirror", "fetchSubscriptionGrant failed: ${e.message}")
            null
        }
    }

    suspend fun upsertProfile(
        userId: String,
        ownerName: String,
        businessName: String,
        industry: String,
        currencySymbol: String,
        taxRatePercent: Double,
        monthlyGoal: Double,
        subscriptionTier: String,
        email: String?,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_profiles",
        json = JSONObject().apply {
            put("user_id", userId)
            put("owner_name", ownerName)
            put("business_name", businessName)
            put("industry", industry)
            put("currency_symbol", currencySymbol)
            put("tax_rate_percent", taxRatePercent)
            put("monthly_goal", monthlyGoal)
            put("subscription_tier", subscriptionTier)
            if (!email.isNullOrBlank()) put("email", email.trim().lowercase())
        },
        upsert = true,
        bearerToken = bearerToken
    )

    suspend fun upsertWorkspace(
        ws: WorkspaceRecord,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_workspaces",
        json = JSONObject().apply {
            put("id", ws.id)
            put("user_id", ws.userId)
            put("name", ws.name)
            put("workspace_kind", ws.workspaceKind)
            put("categories", ws.categories)
            put("max_wallets", ws.maxWallets)
        },
        upsert = true,
        bearerToken = bearerToken
    )

    suspend fun upsertWallet(
        wallet: WalletAccount,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_wallets",
        json = JSONObject().apply {
            put("id", wallet.id)
            put("user_id", wallet.userId)
            put("workspace_id", wallet.workspaceId)
            put("name", wallet.name)
            put("wallet_type", wallet.walletType)
            put("country_code", wallet.countryCode)
            put("country_name", wallet.countryName)
            put("currency_code", wallet.currencyCode)
            put("currency_symbol", wallet.currencySymbol)
            put("opening_capital", wallet.openingCapital)
            put("opening_income", wallet.openingIncome)
            put("opening_expenses", wallet.openingExpenses)
            put("target_reserve", wallet.targetReserve)
            put("closing_cycle_days", wallet.closingCycleDays)
            put("cycle_start_millis", wallet.cycleStartMillis)
        },
        upsert = true,
        bearerToken = bearerToken
    )

    suspend fun upsertWalletTodo(
        todo: WalletTodoItem,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_wallet_todos",
        json = JSONObject().apply {
            put("id", todo.id)
            put("user_id", todo.userId)
            put("workspace_id", todo.workspaceId)
            put("wallet_id", todo.walletId)
            put("week_number", todo.weekNumber)
            put("title", todo.title)
            put("suggestion", todo.suggestion)
            put("category", todo.category)
            put("status", todo.status)
        },
        upsert = true,
        bearerToken = bearerToken
    )

    suspend fun pushAuditEvent(
        userId: String,
        eventType: String,
        summary: String,
        bearerToken: String? = null
    ): Result<Unit> =
        postJson(
            table = "pocketceo_events",
            json = JSONObject().apply {
                put("user_id", userId)
                put("event_type", eventType)
                put("summary", summary)
            },
            upsert = false,
            bearerToken = bearerToken
        )

    suspend fun upsertTransaction(
        id: String,
        userId: String,
        walletId: String? = null,
        title: String,
        txType: String,
        category: String,
        amount: Double,
        status: String,
        counterparty: String?,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_transactions",
        json = JSONObject().apply {
            put("id", id)
            put("user_id", userId)
            if (!walletId.isNullOrBlank()) put("wallet_id", walletId)
            put("title", title)
            put("tx_type", txType)
            put("category", category)
            put("amount", amount)
            put("status", status)
            if (!counterparty.isNullOrBlank()) put("counterparty", counterparty)
        },
        upsert = true,
        bearerToken = bearerToken
    )

    suspend fun upsertProduct(
        id: String,
        userId: String,
        name: String,
        sku: String,
        category: String,
        costPrice: Double,
        sellPrice: Double,
        stockQty: Long,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_products",
        json = JSONObject().apply {
            put("id", id)
            put("user_id", userId)
            put("name", name)
            put("sku", sku)
            put("category", category)
            put("cost_price", costPrice)
            put("sell_price", sellPrice)
            put("stock_qty", stockQty)
        },
        upsert = true,
        bearerToken = bearerToken
    )

    private suspend fun postJson(
        table: String,
        json: JSONObject,
        upsert: Boolean,
        bearerToken: String? = null
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext Result.success(Unit)
            try {
                val authBearer = bearerToken?.takeIf { it.isNotBlank() } ?: BuildConfig.SUPABASE_PUBLISHABLE_KEY
                val prefer = if (upsert) "resolution=merge-duplicates,return=minimal" else "return=minimal"
                val req = Request.Builder()
                    .url("${BuildConfig.SUPABASE_URL.trimEnd('/')}/rest/v1/$table")
                    .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer $authBearer")
                    .header("Prefer", prefer)
                    .post(json.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful || resp.code == 404 || resp.code == 401 || resp.code == 403) {
                        Result.success(Unit)
                    } else {
                        Result.failure(IllegalStateException("Supabase sync HTTP ${resp.code}"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
