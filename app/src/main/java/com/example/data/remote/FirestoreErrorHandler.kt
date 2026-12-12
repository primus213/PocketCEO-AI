package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.data.model.BillingCycle
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessTransaction
import com.example.data.model.ChatMessageRecord
import com.example.data.model.CustomerRecord
import com.example.data.model.EmployeeRecord
import com.example.data.model.InventoryProduct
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
                IllegalStateException("Cloud backup channel offline.")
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
                    Result.success("Cloud sync ready")
                } else {
                    Result.failure(IllegalStateException("Cloud sync HTTP ${resp.code}"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("CloudMirror", "Health check failed", e)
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

    suspend fun upsertChatMessage(
        msg: ChatMessageRecord,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_chat_messages",
        json = JSONObject().apply {
            put("id", msg.id)
            put("user_id", msg.userId)
            put("is_user", msg.isUser)
            put("role_label", msg.roleLabel)
            put("text", msg.text)
            put("created_at_millis", msg.createdAtMillis)
        },
        upsert = true,
        bearerToken = bearerToken
    )

    suspend fun upsertCustomer(
        cust: CustomerRecord,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_customers",
        json = JSONObject().apply {
            put("id", cust.id)
            put("user_id", cust.userId)
            put("name", cust.name)
            put("email", cust.email)
            put("phone", cust.phone)
            put("loyalty_points", cust.loyaltyPoints)
            put("total_spent", cust.totalSpent)
            if (!cust.notes.isNullOrBlank()) put("notes", cust.notes)
        },
        upsert = true,
        bearerToken = bearerToken
    )

    suspend fun upsertEmployee(
        emp: EmployeeRecord,
        bearerToken: String? = null
    ): Result<Unit> = postJson(
        table = "pocketceo_employees",
        json = JSONObject().apply {
            put("id", emp.id)
            put("user_id", emp.userId)
            put("name", emp.name)
            put("role", emp.role)
            put("salary_monthly", emp.salaryMonthly)
            put("shift", emp.shift)
            put("attendance_status", emp.attendanceStatus)
            put("performance_score", emp.performanceScore)
        },
        upsert = true,
        bearerToken = bearerToken
    )

    suspend fun deleteUserChatMessages(
        userId: String,
        bearerToken: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured() || userId.isBlank()) return@withContext Result.success(Unit)
        try {
            val authBearer = bearerToken?.takeIf { it.isNotBlank() } ?: BuildConfig.SUPABASE_PUBLISHABLE_KEY
            val encodedUid = URLEncoder.encode(userId, "UTF-8")
            val req = Request.Builder()
                .url("${BuildConfig.SUPABASE_URL.trimEnd('/')}/rest/v1/pocketceo_chat_messages?user_id=eq.$encodedUid")
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer $authBearer")
                .delete()
                .build()
            client.newCall(req).execute().use { Result.success(Unit) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchProfile(userId: String, bearerToken: String? = null): BusinessProfile? {
        val arr = getTableArray("pocketceo_profiles", userId, bearerToken)
        if (arr.length() == 0) return null
        val o = arr.optJSONObject(0) ?: return null
        return BusinessProfile(
            id = userId,
            userId = userId,
            ownerName = o.optString("owner_name"),
            email = o.optString("email"),
            businessName = o.optString("business_name", "My Business").ifBlank { "My Business" },
            businessCategories = o.optString("industry"),
            currencySymbol = o.optString("currency_symbol", "$").ifBlank { "$" },
            taxRatePercent = o.optDouble("tax_rate_percent", 15.0),
            subscriptionTier = o.optString("subscription_tier", SubscriptionTier.FREE.name)
        )
    }

    suspend fun fetchWorkspaces(userId: String, bearerToken: String? = null): List<WorkspaceRecord> {
        val arr = getTableArray("pocketceo_workspaces", userId, bearerToken)
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            WorkspaceRecord(
                id = id,
                userId = userId,
                name = o.optString("name", "Workspace"),
                workspaceKind = o.optString("workspace_kind", "DOMESTIC"),
                categories = o.optString("categories"),
                maxWallets = o.optInt("max_wallets", 2),
                createdAtMillis = o.optLong("created_at_millis", System.currentTimeMillis())
            )
        }
    }

    suspend fun fetchWallets(userId: String, bearerToken: String? = null): List<WalletAccount> {
        val arr = getTableArray("pocketceo_wallets", userId, bearerToken)
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            WalletAccount(
                id = id,
                userId = userId,
                workspaceId = o.optString("workspace_id"),
                name = o.optString("name", "Wallet"),
                walletType = o.optString("wallet_type", "BUSINESS"),
                countryCode = o.optString("country_code", "US"),
                countryName = o.optString("country_name", "United States"),
                currencyCode = o.optString("currency_code", "USD"),
                currencySymbol = o.optString("currency_symbol", "$"),
                openingCapital = o.optDouble("opening_capital", 0.0),
                openingIncome = o.optDouble("opening_income", 0.0),
                openingExpenses = o.optDouble("opening_expenses", 0.0),
                targetReserve = o.optDouble("target_reserve", 0.0),
                closingCycleDays = o.optInt("closing_cycle_days", 30),
                cycleStartMillis = o.optLong("cycle_start_millis", System.currentTimeMillis())
            )
        }
    }

    suspend fun fetchWalletTodos(userId: String, bearerToken: String? = null): List<WalletTodoItem> {
        val arr = getTableArray("pocketceo_wallet_todos", userId, bearerToken)
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            WalletTodoItem(
                id = id,
                userId = userId,
                workspaceId = o.optString("workspace_id"),
                walletId = o.optString("wallet_id"),
                weekNumber = o.optInt("week_number", 1),
                title = o.optString("title"),
                suggestion = o.optString("suggestion"),
                category = o.optString("category", "Finance"),
                status = o.optString("status", "PENDING"),
                createdAtMillis = o.optLong("created_at_millis", System.currentTimeMillis())
            )
        }
    }

    suspend fun fetchTransactions(userId: String, bearerToken: String? = null): List<BusinessTransaction> {
        val arr = getTableArray("pocketceo_transactions", userId, bearerToken)
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            BusinessTransaction(
                id = id,
                userId = userId,
                walletId = o.optString("wallet_id").takeIf { it.isNotBlank() && it != "null" },
                title = o.optString("title"),
                txType = o.optString("tx_type", "INCOME"),
                category = o.optString("category", "General"),
                amount = o.optDouble("amount", 0.0),
                status = o.optString("status", "PAID"),
                counterparty = o.optString("counterparty").takeIf { it.isNotBlank() && it != "null" },
                notes = o.optString("notes").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }

    suspend fun fetchProducts(userId: String, bearerToken: String? = null): List<InventoryProduct> {
        val arr = getTableArray("pocketceo_products", userId, bearerToken)
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            InventoryProduct(
                id = id,
                userId = userId,
                name = o.optString("name"),
                sku = o.optString("sku"),
                category = o.optString("category", "General"),
                supplier = o.optString("supplier"),
                warehouse = o.optString("warehouse", "Main"),
                costPrice = o.optDouble("cost_price", 0.0),
                sellPrice = o.optDouble("sell_price", 0.0),
                stockQty = o.optLong("stock_qty", 0L),
                lowStockThreshold = o.optLong("low_stock_threshold", 5L)
            )
        }
    }

    suspend fun fetchCustomers(userId: String, bearerToken: String? = null): List<CustomerRecord> {
        val arr = getTableArray("pocketceo_customers", userId, bearerToken)
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            CustomerRecord(
                id = id,
                userId = userId,
                name = o.optString("name"),
                email = o.optString("email"),
                phone = o.optString("phone"),
                loyaltyPoints = o.optLong("loyalty_points", 0L),
                totalSpent = o.optDouble("total_spent", 0.0),
                notes = o.optString("notes").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }

    suspend fun fetchEmployees(userId: String, bearerToken: String? = null): List<EmployeeRecord> {
        val arr = getTableArray("pocketceo_employees", userId, bearerToken)
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            EmployeeRecord(
                id = id,
                userId = userId,
                name = o.optString("name"),
                role = o.optString("role"),
                salaryMonthly = o.optDouble("salary_monthly", 0.0),
                shift = o.optString("shift", "09:00 - 17:00"),
                attendanceStatus = o.optString("attendance_status", "PRESENT"),
                performanceScore = o.optLong("performance_score", 85L)
            )
        }
    }

    suspend fun fetchChatMessages(userId: String, bearerToken: String? = null): List<ChatMessageRecord> {
        val arr = getTableArray("pocketceo_chat_messages", userId, bearerToken, order = "&order=created_at_millis.asc")
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            ChatMessageRecord(
                id = id,
                userId = userId,
                isUser = o.optBoolean("is_user", false),
                roleLabel = o.optString("role_label", "Fin"),
                text = o.optString("text"),
                createdAtMillis = o.optLong("created_at_millis", System.currentTimeMillis())
            )
        }
    }

    private suspend fun getTableArray(
        table: String,
        userId: String,
        bearerToken: String?,
        order: String = ""
    ): JSONArray = withContext(Dispatchers.IO) {
        if (!isConfigured() || userId.isBlank()) return@withContext JSONArray()
        try {
            val authBearer = bearerToken?.takeIf { it.isNotBlank() } ?: BuildConfig.SUPABASE_PUBLISHABLE_KEY
            val encodedUid = URLEncoder.encode(userId, "UTF-8")
            val req = Request.Builder()
                .url("${BuildConfig.SUPABASE_URL.trimEnd('/')}/rest/v1/$table?user_id=eq.$encodedUid$order")
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer $authBearer")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use JSONArray()
                val raw = resp.body?.string().orEmpty().trim()
                if (raw.startsWith("[")) JSONArray(raw) else JSONArray()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            JSONArray()
        }
    }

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
                        Result.failure(IllegalStateException("Cloud sync HTTP ${resp.code}"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
