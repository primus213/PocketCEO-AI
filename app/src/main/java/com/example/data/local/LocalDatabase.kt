package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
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
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "pocketceo_prefs")

class PreferencesManager(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
    }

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
