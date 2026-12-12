package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.BillingCycle
import com.example.data.model.SubscriptionTier
import com.example.data.model.UsageQuotaSnapshot
import com.example.data.model.resolveEffectiveTier
import com.example.data.model.safeEnumValueOf
import com.example.data.remote.SupabaseUserSession
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.dataStore by preferencesDataStore(name = "pocketceo_prefs")

data class ExtendedAccountProfile(
    val ownerName: String = "",
    val businessName: String = "My Business",
    val industry: String = "Retail & Commerce",
    val customCategories: List<String> = emptyList(),
    val currencySymbol: String = "$",
    val taxRatePercent: Double = 15.0,
    val monthlyGoal: Double = 10_000.0,
    val subscriptionTier: SubscriptionTier = SubscriptionTier.FREE,
    val billingCycle: BillingCycle = BillingCycle.MONTHLY,
    val subscriptionExpiresAtMillis: Long = 0L,
    val grantedByAdminEmail: String = "",
    val email: String = "",
    val photoUrl: String = ""
) {
    fun effectiveTier(nowMillis: Long = System.currentTimeMillis()): SubscriptionTier =
        resolveEffectiveTier(subscriptionTier, subscriptionExpiresAtMillis, nowMillis)

    fun isSubscriptionExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        subscriptionTier != SubscriptionTier.FREE &&
            subscriptionExpiresAtMillis > 0L && nowMillis > subscriptionExpiresAtMillis
}

class PreferencesManager(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val LANGUAGE_CODE = stringPreferencesKey("app_language_code")
        val COUNTRY_CODE = stringPreferencesKey("app_country_code")
        val FIRST_LAUNCH_LANGUAGE_DONE = booleanPreferencesKey("first_launch_language_done")
        val STRICT_TERMS_ACCEPTED = booleanPreferencesKey("strict_terms_accepted_v1")
        val TUTORIAL_SEEN = booleanPreferencesKey("windowed_tutorial_seen_v1")
        val FIN_FONT_STYLE = stringPreferencesKey("fin_font_style")
        val SUPA_UID = stringPreferencesKey("supa_uid")
        val SUPA_EMAIL = stringPreferencesKey("supa_email")
        val SUPA_TOKEN = stringPreferencesKey("supa_token")
        val SUPA_NAME = stringPreferencesKey("supa_name")
        val GOOGLE_SYNCED_UID = stringPreferencesKey("google_synced_uid")
        val GOOGLE_SYNCED_EMAIL = stringPreferencesKey("google_synced_email")
        val GOOGLE_SYNCED_NAME = stringPreferencesKey("google_synced_name")
        val GOOGLE_SYNCED_PHOTO = stringPreferencesKey("google_synced_photo")
    }

    private fun setupDoneKey(uid: String) = booleanPreferencesKey("profile_setup_done_$uid")
    private fun ownerNameKey(uid: String) = stringPreferencesKey("owner_name_$uid")
    private fun bizNameKey(uid: String) = stringPreferencesKey("biz_name_$uid")
    private fun industryKey(uid: String) = stringPreferencesKey("industry_$uid")
    private fun customCatsKey(uid: String) = stringPreferencesKey("custom_cats_$uid")
    private fun currencyKey(uid: String) = stringPreferencesKey("currency_$uid")
    private fun taxRateKey(uid: String) = doublePreferencesKey("tax_rate_$uid")
    private fun goalKey(uid: String) = doublePreferencesKey("monthly_goal_$uid")
    private fun tierKey(uid: String) = stringPreferencesKey("sub_tier_$uid")
    private fun billingCycleKey(uid: String) = stringPreferencesKey("sub_cycle_$uid")
    private fun subExpiresKey(uid: String) = longPreferencesKey("sub_expires_$uid")
    private fun grantedByKey(uid: String) = stringPreferencesKey("sub_granted_by_$uid")
    private fun emailKey(uid: String) = stringPreferencesKey("acc_email_$uid")
    private fun photoKey(uid: String) = stringPreferencesKey("acc_photo_$uid")
    private fun activeWorkspaceKey(uid: String) = stringPreferencesKey("active_ws_$uid")
    private fun activeWalletKey(uid: String) = stringPreferencesKey("active_wallet_$uid")

    private fun aiTodayCountKey(uid: String) = intPreferencesKey("ai_today_count_$uid")
    private fun aiTodayDateKey(uid: String) = stringPreferencesKey("ai_today_date_$uid")
    private fun aiMonthCountKey(uid: String) = intPreferencesKey("ai_month_count_$uid")
    private fun aiMonthStrKey(uid: String) = stringPreferencesKey("ai_month_str_$uid")
    private fun docExportsCountKey(uid: String) = intPreferencesKey("doc_exports_count_$uid")
    private fun docExportsMonthKey(uid: String) = stringPreferencesKey("doc_exports_month_$uid")

    val themePreference: Flow<ThemePreference> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.THEME]) {
            ThemePreference.LIGHT.name -> ThemePreference.LIGHT
            ThemePreference.DARK.name -> ThemePreference.DARK
            else -> ThemePreference.SYSTEM
        }
    }

    val biometricLockEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.BIOMETRIC_LOCK] ?: false
    }

    val notificationsEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.NOTIFICATIONS_ENABLED] ?: true
    }

    val selectedLanguageCode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.LANGUAGE_CODE] ?: "en"
    }

    val selectedCountryCode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.COUNTRY_CODE] ?: "ZW"
    }

    val firstLaunchLanguageDone: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.FIRST_LAUNCH_LANGUAGE_DONE] ?: false
    }

    val strictTermsAccepted: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.STRICT_TERMS_ACCEPTED] ?: false
    }

    val tutorialSeen: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.TUTORIAL_SEEN] ?: false
    }

    val finFontStyle: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.FIN_FONT_STYLE] ?: "SANS"
    }

    val supabaseSession: Flow<SupabaseUserSession?> = context.dataStore.data.map { prefs ->
        val uid = prefs[Keys.SUPA_UID].orEmpty()
        val email = prefs[Keys.SUPA_EMAIL].orEmpty()
        val token = prefs[Keys.SUPA_TOKEN].orEmpty()
        if (uid.isNotBlank() && token.isNotBlank()) {
            SupabaseUserSession(
                userId = uid,
                email = email,
                accessToken = token,
                fullName = prefs[Keys.SUPA_NAME].orEmpty()
            )
        } else null
    }

    fun isProfileSetupDone(uid: String): Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[setupDoneKey(uid)] ?: false
    }

    fun observeActiveWorkspaceId(uid: String): Flow<String> = context.dataStore.data.map { prefs ->
        prefs[activeWorkspaceKey(uid)].orEmpty()
    }

    fun observeActiveWalletId(uid: String): Flow<String> = context.dataStore.data.map { prefs ->
        prefs[activeWalletKey(uid)].orEmpty()
    }

    fun observeUsageQuota(uid: String): Flow<UsageQuotaSnapshot> = context.dataStore.data.map { prefs ->
        val today = todayDateStr()
        val month = currentMonthStr()
        val savedDay = prefs[aiTodayDateKey(uid)].orEmpty()
        val savedMonth = prefs[aiMonthStrKey(uid)].orEmpty()
        val savedExpMonth = prefs[docExportsMonthKey(uid)].orEmpty()
        UsageQuotaSnapshot(
            aiChatsToday = if (savedDay == today) (prefs[aiTodayCountKey(uid)] ?: 0) else 0,
            aiTodayKey = today,
            aiChatsMonth = if (savedMonth == month) (prefs[aiMonthCountKey(uid)] ?: 0) else 0,
            aiMonthKey = month,
            docExportsMonth = if (savedExpMonth == month) (prefs[docExportsCountKey(uid)] ?: 0) else 0,
            exportsMonthKey = month
        )
    }

    fun observeExtendedProfile(uid: String): Flow<ExtendedAccountProfile> = context.dataStore.data.map { prefs ->
        val tierRaw = prefs[tierKey(uid)]
        val rawTier = safeEnumValueOf(tierRaw, SubscriptionTier.FREE)
        val expiresAt = prefs[subExpiresKey(uid)] ?: 0L
        val effective = resolveEffectiveTier(rawTier, expiresAt)
        val catsRaw = prefs[customCatsKey(uid)].orEmpty()
        val cats = catsRaw.split("|").map { it.trim() }.filter { it.isNotEmpty() }

        val syncedGoogleName = if (prefs[Keys.GOOGLE_SYNCED_UID] == uid) prefs[Keys.GOOGLE_SYNCED_NAME].orEmpty() else ""
        val syncedGoogleEmail = if (prefs[Keys.GOOGLE_SYNCED_UID] == uid) prefs[Keys.GOOGLE_SYNCED_EMAIL].orEmpty() else ""
        val syncedGooglePhoto = if (prefs[Keys.GOOGLE_SYNCED_UID] == uid) prefs[Keys.GOOGLE_SYNCED_PHOTO].orEmpty() else ""

        ExtendedAccountProfile(
            ownerName = prefs[ownerNameKey(uid)].orEmpty().ifBlank { syncedGoogleName },
            businessName = prefs[bizNameKey(uid)] ?: "My Business",
            industry = prefs[industryKey(uid)] ?: "Retail & Commerce",
            customCategories = cats,
            currencySymbol = prefs[currencyKey(uid)] ?: "$",
            taxRatePercent = prefs[taxRateKey(uid)] ?: 15.0,
            monthlyGoal = prefs[goalKey(uid)] ?: 10_000.0,
            subscriptionTier = effective,
            billingCycle = safeEnumValueOf(prefs[billingCycleKey(uid)], BillingCycle.MONTHLY),
            subscriptionExpiresAtMillis = if (effective == SubscriptionTier.FREE) 0L else expiresAt,
            grantedByAdminEmail = if (effective == SubscriptionTier.FREE) "" else prefs[grantedByKey(uid)].orEmpty(),
            email = prefs[emailKey(uid)].orEmpty().ifBlank { syncedGoogleEmail },
            photoUrl = prefs[photoKey(uid)].orEmpty().ifBlank { syncedGooglePhoto }
        )
    }

    suspend fun saveGoogleAccountDetails(uid: String, email: String, displayName: String, photoUrl: String) {
        context.dataStore.edit {
            it[Keys.GOOGLE_SYNCED_UID] = uid
            it[Keys.GOOGLE_SYNCED_EMAIL] = email
            it[Keys.GOOGLE_SYNCED_NAME] = displayName
            it[Keys.GOOGLE_SYNCED_PHOTO] = photoUrl
            if (it[emailKey(uid)].isNullOrBlank() && email.isNotBlank()) it[emailKey(uid)] = email
            if (it[ownerNameKey(uid)].isNullOrBlank() && displayName.isNotBlank()) it[ownerNameKey(uid)] = displayName
            if (it[photoKey(uid)].isNullOrBlank() && photoUrl.isNotBlank()) it[photoKey(uid)] = photoUrl
        }
    }

    suspend fun saveSupabaseSession(session: SupabaseUserSession) {
        context.dataStore.edit {
            it[Keys.SUPA_UID] = session.userId
            it[Keys.SUPA_EMAIL] = session.email
            it[Keys.SUPA_TOKEN] = session.accessToken
            it[Keys.SUPA_NAME] = session.fullName
        }
    }

    suspend fun clearSupabaseSession() {
        context.dataStore.edit {
            it.remove(Keys.SUPA_UID)
            it.remove(Keys.SUPA_EMAIL)
            it.remove(Keys.SUPA_TOKEN)
            it.remove(Keys.SUPA_NAME)
        }
    }

    suspend fun saveExtendedProfile(uid: String, profile: ExtendedAccountProfile, markSetupDone: Boolean = true) {
        val effectiveTier = profile.effectiveTier()
        context.dataStore.edit {
            it[ownerNameKey(uid)] = profile.ownerName
            it[bizNameKey(uid)] = profile.businessName
            it[industryKey(uid)] = profile.industry
            it[customCatsKey(uid)] = profile.customCategories.joinToString("|")
            it[currencyKey(uid)] = profile.currencySymbol
            it[taxRateKey(uid)] = profile.taxRatePercent
            it[goalKey(uid)] = profile.monthlyGoal
            it[tierKey(uid)] = effectiveTier.name
            it[billingCycleKey(uid)] = profile.billingCycle.name
            it[subExpiresKey(uid)] = if (effectiveTier == SubscriptionTier.FREE) 0L else profile.subscriptionExpiresAtMillis
            it[grantedByKey(uid)] = if (effectiveTier == SubscriptionTier.FREE) "" else profile.grantedByAdminEmail
            it[emailKey(uid)] = profile.email
            it[photoKey(uid)] = profile.photoUrl
            if (markSetupDone) {
                it[setupDoneKey(uid)] = true
            }
        }
    }

    suspend fun applySubscriptionEntitlement(
        uid: String,
        tier: SubscriptionTier,
        billingCycle: BillingCycle,
        expiresAtMillis: Long,
        grantedBy: String
    ) {
        val effective = resolveEffectiveTier(tier, expiresAtMillis)
        context.dataStore.edit {
            it[tierKey(uid)] = effective.name
            it[billingCycleKey(uid)] = billingCycle.name
            it[subExpiresKey(uid)] = if (effective == SubscriptionTier.FREE) 0L else expiresAtMillis
            it[grantedByKey(uid)] = if (effective == SubscriptionTier.FREE) "" else grantedBy
        }
    }

    suspend fun recordAiChatUsage(uid: String) {
        val today = todayDateStr()
        val month = currentMonthStr()
        context.dataStore.edit {
            val prevDay = it[aiTodayDateKey(uid)].orEmpty()
            val prevDayCount = if (prevDay == today) (it[aiTodayCountKey(uid)] ?: 0) else 0
            it[aiTodayDateKey(uid)] = today
            it[aiTodayCountKey(uid)] = prevDayCount + 1

            val prevMonth = it[aiMonthStrKey(uid)].orEmpty()
            val prevMonthCount = if (prevMonth == month) (it[aiMonthCountKey(uid)] ?: 0) else 0
            it[aiMonthStrKey(uid)] = month
            it[aiMonthCountKey(uid)] = prevMonthCount + 1
        }
    }

    suspend fun recordDocExportUsage(uid: String) {
        val month = currentMonthStr()
        context.dataStore.edit {
            val prevMonth = it[docExportsMonthKey(uid)].orEmpty()
            val prevCount = if (prevMonth == month) (it[docExportsCountKey(uid)] ?: 0) else 0
            it[docExportsMonthKey(uid)] = month
            it[docExportsCountKey(uid)] = prevCount + 1
        }
    }

    suspend fun setActiveWorkspaceId(uid: String, workspaceId: String) {
        context.dataStore.edit { it[activeWorkspaceKey(uid)] = workspaceId }
    }

    suspend fun setActiveWalletId(uid: String, walletId: String) {
        context.dataStore.edit { it[activeWalletKey(uid)] = walletId }
    }

    suspend fun setThemePreference(pref: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME] = pref.name }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setLanguageAndCountry(languageCode: String, countryCode: String, markFirstLaunchDone: Boolean = true) {
        context.dataStore.edit {
            it[Keys.LANGUAGE_CODE] = languageCode
            it[Keys.COUNTRY_CODE] = countryCode
            if (markFirstLaunchDone) it[Keys.FIRST_LAUNCH_LANGUAGE_DONE] = true
        }
    }

    suspend fun setStrictTermsAccepted(accepted: Boolean) {
        context.dataStore.edit { it[Keys.STRICT_TERMS_ACCEPTED] = accepted }
    }

    suspend fun setTutorialSeen(seen: Boolean) {
        context.dataStore.edit { it[Keys.TUTORIAL_SEEN] = seen }
    }

    suspend fun setFinFontStyle(style: String) {
        context.dataStore.edit { it[Keys.FIN_FONT_STYLE] = style }
    }

    private fun todayDateStr(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun currentMonthStr(): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
}

@Entity(tableName = "cached_workspaces")
data class CachedWorkspaceEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val workspaceKind: String,
    val categories: String,
    val maxWallets: Int,
    val createdAtMillis: Long,
    val syncPending: Boolean = false
)

@Entity(tableName = "cached_wallets")
data class CachedWalletEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val workspaceId: String,
    val name: String,
    val walletType: String,
    val countryCode: String,
    val countryName: String,
    val currencyCode: String,
    val currencySymbol: String,
    val openingCapital: Double,
    val openingIncome: Double,
    val openingExpenses: Double,
    val targetReserve: Double,
    val closingCycleDays: Int,
    val cycleStartMillis: Long,
    val syncPending: Boolean = false
)

@Entity(tableName = "cached_wallet_todos")
data class CachedWalletTodoEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val workspaceId: String,
    val walletId: String,
    val weekNumber: Int,
    val title: String,
    val suggestion: String,
    val category: String,
    val status: String,
    val createdAtMillis: Long,
    val syncPending: Boolean = false
)

@Entity(tableName = "cached_transactions")
data class CachedTransactionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val walletId: String? = null,
    val title: String,
    val txType: String,
    val category: String,
    val amount: Double,
    val status: String,
    val counterparty: String?,
    val notes: String?,
    val dueDateMillis: Long?,
    val createdAtMillis: Long,
    val syncPending: Boolean = false
)

@Entity(tableName = "cached_products")
data class CachedProductEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val sku: String,
    val category: String,
    val supplier: String,
    val warehouse: String,
    val costPrice: Double,
    val sellPrice: Double,
    val stockQty: Long,
    val lowStockThreshold: Long,
    val createdAtMillis: Long,
    val syncPending: Boolean = false
)

@Entity(tableName = "cached_customers")
data class CachedCustomerEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val email: String,
    val phone: String,
    val loyaltyPoints: Long,
    val totalSpent: Double,
    val notes: String?,
    val createdAtMillis: Long,
    val syncPending: Boolean = false
)

@Entity(tableName = "cached_employees")
data class CachedEmployeeEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val role: String,
    val salaryMonthly: Double,
    val shift: String,
    val attendanceStatus: String,
    val performanceScore: Long,
    val createdAtMillis: Long,
    val syncPending: Boolean = false
)

@Entity(tableName = "cached_alerts")
data class CachedAlertEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val message: String,
    val alertType: String,
    val readFlag: Boolean,
    val createdAtMillis: Long,
    val syncPending: Boolean = false
)

@Entity(tableName = "cached_chat_messages")
data class CachedChatMessageEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val isUser: Boolean,
    val roleLabel: String,
    val text: String,
    val createdAtMillis: Long,
    val syncPending: Boolean = false
)

@Dao
interface PocketDao {
    // Workspaces
    @Query("SELECT * FROM cached_workspaces WHERE userId = :userId ORDER BY createdAtMillis ASC")
    fun observeWorkspaces(userId: String): Flow<List<CachedWorkspaceEntity>>

    @Query("SELECT * FROM cached_workspaces WHERE userId = :userId AND syncPending = 1")
    suspend fun getPendingWorkspaces(userId: String): List<CachedWorkspaceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkspaces(items: List<CachedWorkspaceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkspace(item: CachedWorkspaceEntity)

    @Query("DELETE FROM cached_workspaces WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedWorkspaces(userId: String)

    // Wallets
    @Query("SELECT * FROM cached_wallets WHERE userId = :userId ORDER BY cycleStartMillis ASC")
    fun observeWallets(userId: String): Flow<List<CachedWalletEntity>>

    @Query("SELECT * FROM cached_wallets WHERE userId = :userId AND syncPending = 1")
    suspend fun getPendingWallets(userId: String): List<CachedWalletEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWallets(items: List<CachedWalletEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWallet(item: CachedWalletEntity)

    @Query("DELETE FROM cached_wallets WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedWallets(userId: String)

    // Wallet Weekly AI Todos
    @Query("SELECT * FROM cached_wallet_todos WHERE userId = :userId ORDER BY weekNumber DESC, createdAtMillis DESC")
    fun observeWalletTodos(userId: String): Flow<List<CachedWalletTodoEntity>>

    @Query("SELECT * FROM cached_wallet_todos WHERE userId = :userId AND syncPending = 1")
    suspend fun getPendingWalletTodos(userId: String): List<CachedWalletTodoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWalletTodos(items: List<CachedWalletTodoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWalletTodo(item: CachedWalletTodoEntity)

    @Query("UPDATE cached_wallet_todos SET status = :status, syncPending = :syncPending WHERE id = :id AND userId = :userId")
    suspend fun updateWalletTodoStatus(userId: String, id: String, status: String, syncPending: Boolean)

    @Query("DELETE FROM cached_wallet_todos WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedWalletTodos(userId: String)

    // Transactions
    @Query("SELECT * FROM cached_transactions WHERE userId = :userId ORDER BY createdAtMillis DESC")
    fun observeTransactions(userId: String): Flow<List<CachedTransactionEntity>>

    @Query("SELECT * FROM cached_transactions WHERE userId = :userId AND syncPending = 1")
    suspend fun getPendingTransactions(userId: String): List<CachedTransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransactions(items: List<CachedTransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransaction(item: CachedTransactionEntity)

    @Query("DELETE FROM cached_transactions WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedTransactions(userId: String)

    @Query("SELECT * FROM cached_products WHERE userId = :userId ORDER BY name ASC")
    fun observeProducts(userId: String): Flow<List<CachedProductEntity>>

    @Query("SELECT * FROM cached_products WHERE userId = :userId AND syncPending = 1")
    suspend fun getPendingProducts(userId: String): List<CachedProductEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(items: List<CachedProductEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(item: CachedProductEntity)

    @Query("DELETE FROM cached_products WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedProducts(userId: String)

    @Query("SELECT * FROM cached_customers WHERE userId = :userId ORDER BY totalSpent DESC")
    fun observeCustomers(userId: String): Flow<List<CachedCustomerEntity>>

    @Query("SELECT * FROM cached_customers WHERE userId = :userId AND syncPending = 1")
    suspend fun getPendingCustomers(userId: String): List<CachedCustomerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomers(items: List<CachedCustomerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(item: CachedCustomerEntity)

    @Query("DELETE FROM cached_customers WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedCustomers(userId: String)

    @Query("SELECT * FROM cached_employees WHERE userId = :userId ORDER BY name ASC")
    fun observeEmployees(userId: String): Flow<List<CachedEmployeeEntity>>

    @Query("SELECT * FROM cached_employees WHERE userId = :userId AND syncPending = 1")
    suspend fun getPendingEmployees(userId: String): List<CachedEmployeeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmployees(items: List<CachedEmployeeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmployee(item: CachedEmployeeEntity)

    @Query("DELETE FROM cached_employees WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedEmployees(userId: String)

    @Query("SELECT * FROM cached_alerts WHERE userId = :userId ORDER BY createdAtMillis DESC")
    fun observeAlerts(userId: String): Flow<List<CachedAlertEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlerts(items: List<CachedAlertEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlert(item: CachedAlertEntity)

    @Query("DELETE FROM cached_alerts WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedAlerts(userId: String)

    @Query("UPDATE cached_transactions SET status = :status, syncPending = :syncPending WHERE id = :id AND userId = :userId")
    suspend fun updateTransactionStatus(userId: String, id: String, status: String, syncPending: Boolean)

    @Query("UPDATE cached_products SET stockQty = :stockQty, syncPending = :syncPending WHERE id = :id AND userId = :userId")
    suspend fun updateProductStock(userId: String, id: String, stockQty: Long, syncPending: Boolean)

    @Query("UPDATE cached_employees SET attendanceStatus = :status, syncPending = :syncPending WHERE id = :id AND userId = :userId")
    suspend fun updateEmployeeAttendance(userId: String, id: String, status: String, syncPending: Boolean)

    @Query("UPDATE cached_alerts SET readFlag = 1, syncPending = :syncPending WHERE id = :id AND userId = :userId")
    suspend fun markAlertRead(userId: String, id: String, syncPending: Boolean)

    // Chat Messages History
    @Query("SELECT * FROM cached_chat_messages WHERE userId = :userId ORDER BY createdAtMillis ASC")
    fun observeChatMessages(userId: String): Flow<List<CachedChatMessageEntity>>

    @Query("SELECT * FROM cached_chat_messages WHERE userId = :userId AND syncPending = 1")
    suspend fun getPendingChatMessages(userId: String): List<CachedChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatMessages(items: List<CachedChatMessageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChatMessage(item: CachedChatMessageEntity)

    @Query("UPDATE cached_chat_messages SET text = :text, syncPending = :syncPending WHERE id = :id AND userId = :userId")
    suspend fun updateChatMessageText(userId: String, id: String, text: String, syncPending: Boolean)

    @Query("DELETE FROM cached_chat_messages WHERE userId = :userId AND syncPending = 0")
    suspend fun clearSyncedChatMessages(userId: String)

    @Query("DELETE FROM cached_chat_messages WHERE userId = :userId")
    suspend fun deleteAllChatMessagesForUser(userId: String)
}

@Database(
    entities = [
        CachedWorkspaceEntity::class,
        CachedWalletEntity::class,
        CachedWalletTodoEntity::class,
        CachedTransactionEntity::class,
        CachedProductEntity::class,
        CachedCustomerEntity::class,
        CachedEmployeeEntity::class,
        CachedAlertEntity::class,
        CachedChatMessageEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pocketDao(): PocketDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_transactions ADD COLUMN walletId TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cached_workspaces (
                        id TEXT NOT NULL PRIMARY KEY,
                        userId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        workspaceKind TEXT NOT NULL,
                        categories TEXT NOT NULL,
                        maxWallets INTEGER NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        syncPending INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cached_wallets (
                        id TEXT NOT NULL PRIMARY KEY,
                        userId TEXT NOT NULL,
                        workspaceId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        walletType TEXT NOT NULL,
                        countryCode TEXT NOT NULL,
                        countryName TEXT NOT NULL,
                        currencyCode TEXT NOT NULL,
                        currencySymbol TEXT NOT NULL,
                        openingCapital REAL NOT NULL,
                        openingIncome REAL NOT NULL,
                        openingExpenses REAL NOT NULL,
                        targetReserve REAL NOT NULL,
                        closingCycleDays INTEGER NOT NULL,
                        cycleStartMillis INTEGER NOT NULL,
                        syncPending INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cached_wallet_todos (
                        id TEXT NOT NULL PRIMARY KEY,
                        userId TEXT NOT NULL,
                        workspaceId TEXT NOT NULL,
                        walletId TEXT NOT NULL,
                        weekNumber INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        suggestion TEXT NOT NULL,
                        category TEXT NOT NULL,
                        status TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        syncPending INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cached_chat_messages (
                        id TEXT NOT NULL PRIMARY KEY,
                        userId TEXT NOT NULL,
                        isUser INTEGER NOT NULL,
                        roleLabel TEXT NOT NULL,
                        text TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        syncPending INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "pocketceo_offline.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
