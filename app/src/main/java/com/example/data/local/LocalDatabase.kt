package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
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
import com.example.data.model.SubscriptionTier
import com.example.data.remote.SupabaseUserSession
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "pocketceo_prefs")

data class ExtendedAccountProfile(
    val ownerName: String = "",
    val businessName: String = "My Business",
    val industry: String = "Retail & Commerce",
    val currencySymbol: String = "$",
    val taxRatePercent: Double = 15.0,
    val monthlyGoal: Double = 10_000.0,
    val subscriptionTier: SubscriptionTier = SubscriptionTier.FREE,
    val email: String = ""
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
        val FIN_FONT_STYLE = stringPreferencesKey("fin_font_style")
        val SUPA_UID = stringPreferencesKey("supa_uid")
        val SUPA_EMAIL = stringPreferencesKey("supa_email")
        val SUPA_TOKEN = stringPreferencesKey("supa_token")
        val SUPA_NAME = stringPreferencesKey("supa_name")
    }

    private fun setupDoneKey(uid: String) = booleanPreferencesKey("profile_setup_done_$uid")
    private fun ownerNameKey(uid: String) = stringPreferencesKey("owner_name_$uid")
    private fun bizNameKey(uid: String) = stringPreferencesKey("biz_name_$uid")
    private fun industryKey(uid: String) = stringPreferencesKey("industry_$uid")
    private fun currencyKey(uid: String) = stringPreferencesKey("currency_$uid")
    private fun taxRateKey(uid: String) = doublePreferencesKey("tax_rate_$uid")
    private fun goalKey(uid: String) = doublePreferencesKey("monthly_goal_$uid")
    private fun tierKey(uid: String) = stringPreferencesKey("sub_tier_$uid")
    private fun emailKey(uid: String) = stringPreferencesKey("acc_email_$uid")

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

    val onboardingSeen: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.ONBOARDING_SEEN] ?: false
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

    fun observeExtendedProfile(uid: String): Flow<ExtendedAccountProfile> = context.dataStore.data.map { prefs ->
        val tierRaw = prefs[tierKey(uid)]
        val tier = SubscriptionTier.entries.firstOrNull { it.name == tierRaw } ?: SubscriptionTier.FREE
        ExtendedAccountProfile(
            ownerName = prefs[ownerNameKey(uid)].orEmpty(),
            businessName = prefs[bizNameKey(uid)] ?: "My Business",
            industry = prefs[industryKey(uid)] ?: "Retail & Commerce",
            currencySymbol = prefs[currencyKey(uid)] ?: "$",
            taxRatePercent = prefs[taxRateKey(uid)] ?: 15.0,
            monthlyGoal = prefs[goalKey(uid)] ?: 10_000.0,
            subscriptionTier = tier,
            email = prefs[emailKey(uid)].orEmpty()
        )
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
        context.dataStore.edit {
            it[ownerNameKey(uid)] = profile.ownerName
            it[bizNameKey(uid)] = profile.businessName
            it[industryKey(uid)] = profile.industry
            it[currencyKey(uid)] = profile.currencySymbol
            it[taxRateKey(uid)] = profile.taxRatePercent
            it[goalKey(uid)] = profile.monthlyGoal
            it[tierKey(uid)] = profile.subscriptionTier.name
            it[emailKey(uid)] = profile.email
            if (markSetupDone) {
                it[setupDoneKey(uid)] = true
            }
        }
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

    suspend fun setOnboardingSeen(seen: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_SEEN] = seen }
    }

    suspend fun setFinFontStyle(style: String) {
        context.dataStore.edit { it[Keys.FIN_FONT_STYLE] = style }
    }
}

@Entity(tableName = "cached_transactions")
data class CachedTransactionEntity(
    @PrimaryKey val id: String,
    val userId: String,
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

@Dao
interface PocketDao {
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
}

@Database(
    entities = [
        CachedTransactionEntity::class,
        CachedProductEntity::class,
        CachedCustomerEntity::class,
        CachedEmployeeEntity::class,
        CachedAlertEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pocketDao(): PocketDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "pocketceo_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
