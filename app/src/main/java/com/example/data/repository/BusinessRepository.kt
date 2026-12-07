package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.local.CachedAlertEntity
import com.example.data.local.CachedCustomerEntity
import com.example.data.local.CachedEmployeeEntity
import com.example.data.local.CachedProductEntity
import com.example.data.local.CachedTransactionEntity
import com.example.data.local.PocketDao
import com.example.data.model.AlertType
import com.example.data.model.AttendanceStatus
import com.example.data.model.BusinessAlert
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessTransaction
import com.example.data.model.CustomerRecord
import com.example.data.model.EmployeeRecord
import com.example.data.model.InventoryProduct
import com.example.data.model.SubscriptionTier
import com.example.data.model.TxStatus
import com.example.data.model.TxType
import com.example.data.remote.OperationType
import com.example.data.remote.SupabaseMirrorClient
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await
import java.util.UUID

class BusinessRepository(
    private val db: FirebaseFirestore,
    private val dao: PocketDao,
    private val supabaseMirror: SupabaseMirrorClient = SupabaseMirrorClient(),
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context, dao: PocketDao) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        dao = dao
    )

    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud records.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user access." }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeProfile(userId: String): Flow<BusinessProfile?> =
        userDoc(userId).snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(BusinessProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }

    fun observeTransactions(userId: String): Flow<List<BusinessTransaction>> =
        userDoc(userId).collection("transactions")
            .snapshots()
            .map { snap ->
                snap.toObjects(BusinessTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .onEach { remoteList ->
                dao.clearSyncedTransactions(userId)
                dao.upsertTransactions(
                    remoteList.map { tx ->
                        CachedTransactionEntity(
                            id = tx.id,
                            userId = userId,
                            title = tx.title,
                            txType = tx.txType,
                            category = tx.category,
                            amount = tx.amount,
                            status = tx.status,
                            counterparty = tx.counterparty,
                            notes = tx.notes,
                            dueDateMillis = tx.dueDateMillis,
                            createdAtMillis = tx.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            syncPending = false
                        )
                    }
                )
            }

    fun observeOfflineTransactions(userId: String): Flow<List<BusinessTransaction>> =
        dao.observeTransactions(userId).map { list ->
            list.map {
                BusinessTransaction(
                    id = it.id,
                    userId = it.userId,
                    title = it.title,
                    txType = it.txType,
                    category = it.category,
                    amount = it.amount,
                    status = it.status,
                    counterparty = it.counterparty,
                    notes = it.notes,
                    dueDateMillis = it.dueDateMillis
                )
            }
        }

    fun observeProducts(userId: String): Flow<List<InventoryProduct>> =
        userDoc(userId).collection("products")
            .snapshots()
            .map { snap ->
                snap.toObjects(InventoryProduct::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.name.lowercase() }
            }
            .onEach { remoteList ->
                dao.clearSyncedProducts(userId)
                dao.upsertProducts(
                    remoteList.map { p ->
                        CachedProductEntity(
                            id = p.id,
                            userId = userId,
                            name = p.name,
                            sku = p.sku,
                            category = p.category,
                            supplier = p.supplier,
                            warehouse = p.warehouse,
                            costPrice = p.costPrice,
                            sellPrice = p.sellPrice,
                            stockQty = p.stockQty,
                            lowStockThreshold = p.lowStockThreshold,
                            createdAtMillis = p.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            syncPending = false
                        )
                    }
                )
            }

    fun observeOfflineProducts(userId: String): Flow<List<InventoryProduct>> =
        dao.observeProducts(userId).map { list ->
            list.map {
                InventoryProduct(
                    id = it.id,
                    userId = it.userId,
                    name = it.name,
                    sku = it.sku,
                    category = it.category,
                    supplier = it.supplier,
                    warehouse = it.warehouse,
                    costPrice = it.costPrice,
                    sellPrice = it.sellPrice,
                    stockQty = it.stockQty,
                    lowStockThreshold = it.lowStockThreshold
                )
            }
        }

    fun observeCustomers(userId: String): Flow<List<CustomerRecord>> =
        userDoc(userId).collection("customers")
            .snapshots()
            .map { snap ->
                snap.toObjects(CustomerRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.totalSpent }
            }
            .onEach { remoteList ->
                dao.clearSyncedCustomers(userId)
                dao.upsertCustomers(
                    remoteList.map { c ->
                        CachedCustomerEntity(
                            id = c.id,
                            userId = userId,
                            name = c.name,
                            email = c.email,
                            phone = c.phone,
                            loyaltyPoints = c.loyaltyPoints,
                            totalSpent = c.totalSpent,
                            notes = c.notes,
                            createdAtMillis = c.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            syncPending = false
                        )
                    }
                )
            }

    fun observeOfflineCustomers(userId: String): Flow<List<CustomerRecord>> =
        dao.observeCustomers(userId).map { list ->
            list.map {
                CustomerRecord(
                    id = it.id,
                    userId = it.userId,
                    name = it.name,
                    email = it.email,
                    phone = it.phone,
                    loyaltyPoints = it.loyaltyPoints,
                    totalSpent = it.totalSpent,
                    notes = it.notes
                )
            }
        }

    fun observeEmployees(userId: String): Flow<List<EmployeeRecord>> =
        userDoc(userId).collection("employees")
            .snapshots()
            .map { snap ->
                snap.toObjects(EmployeeRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.name.lowercase() }
            }
            .onEach { remoteList ->
                dao.clearSyncedEmployees(userId)
                dao.upsertEmployees(
                    remoteList.map { e ->
                        CachedEmployeeEntity(
                            id = e.id,
                            userId = userId,
                            name = e.name,
                            role = e.role,
                            salaryMonthly = e.salaryMonthly,
                            shift = e.shift,
                            attendanceStatus = e.attendanceStatus,
                            performanceScore = e.performanceScore,
                            createdAtMillis = e.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            syncPending = false
                        )
                    }
                )
            }

    fun observeOfflineEmployees(userId: String): Flow<List<EmployeeRecord>> =
        dao.observeEmployees(userId).map { list ->
            list.map {
                EmployeeRecord(
                    id = it.id,
                    userId = it.userId,
                    name = it.name,
                    role = it.role,
                    salaryMonthly = it.salaryMonthly,
                    shift = it.shift,
                    attendanceStatus = it.attendanceStatus,
                    performanceScore = it.performanceScore
                )
            }
        }

    fun observeAlerts(userId: String): Flow<List<BusinessAlert>> =
        userDoc(userId).collection("alerts")
            .snapshots()
            .map { snap ->
                snap.toObjects(BusinessAlert::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .onEach { remoteList ->
                dao.clearSyncedAlerts(userId)
                dao.upsertAlerts(
                    remoteList.map { a ->
                        CachedAlertEntity(
                            id = a.id,
                            userId = userId,
                            title = a.title,
                            message = a.message,
                            alertType = a.alertType,
                            readFlag = a.readFlag,
                            createdAtMillis = a.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            syncPending = false
                        )
                    }
                )
            }

    fun observeOfflineAlerts(userId: String): Flow<List<BusinessAlert>> =
        dao.observeAlerts(userId).map { list ->
            list.map {
                BusinessAlert(
                    id = it.id,
                    userId = it.userId,
                    title = it.title,
                    message = it.message,
                    alertType = it.alertType,
                    readFlag = it.readFlag
                )
            }
        }

    suspend fun ensureProfile(
        userId: String,
        businessName: String,
        currencySymbol: String,
        taxRatePercent: Double,
        tier: SubscriptionTier = SubscriptionTier.FREE
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            requireUserId(userId)
            val snap = userDoc(userId).get().await()
            if (!snap.exists()) {
                val profile = BusinessProfile(
                    userId = userId,
                    businessName = businessName,
                    currencySymbol = currencySymbol,
                    taxRatePercent = taxRatePercent,
                    subscriptionTier = tier.name
                )
                userDoc(userId).set(profile.toCreateMap()).await()
            } else {
                userDoc(userId).update(
                    mapOf(
                        "businessName" to businessName.trim().take(80).ifBlank { "My Business" },
                        "currencySymbol" to currencySymbol.trim().take(6).ifBlank { "$" },
                        "taxRatePercent" to taxRatePercent.coerceIn(0.0, 100.0),
                        "subscriptionTier" to tier.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun addTransaction(userId: String, tx: BusinessTransaction): Result<Unit> {
        val docId = tx.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
        val path = "users/$userId/transactions/$docId"
        // Save locally to Room immediately for seamless offline-first UX
        dao.upsertTransaction(
            CachedTransactionEntity(
                id = docId,
                userId = userId,
                title = tx.title.trim().take(120).ifBlank { "Entry" },
                txType = tx.typeEnum().name,
                category = tx.category.trim().take(60).ifBlank { "General" },
                amount = tx.amount.coerceIn(0.0, 1_000_000_000.0),
                status = tx.statusEnum().name,
                counterparty = tx.counterparty,
                notes = tx.notes,
                dueDateMillis = tx.dueDateMillis,
                createdAtMillis = System.currentTimeMillis(),
                syncPending = true
            )
        )
        return try {
            requireUserId(userId)
            val clean = tx.copy(userId = userId)
            userDoc(userId).collection("transactions").document(docId).set(clean.toCreateMap()).await()
            dao.upsertTransaction(
                CachedTransactionEntity(
                    id = docId,
                    userId = userId,
                    title = clean.title,
                    txType = clean.typeEnum().name,
                    category = clean.category,
                    amount = clean.amount,
                    status = clean.statusEnum().name,
                    counterparty = clean.counterparty,
                    notes = clean.notes,
                    dueDateMillis = clean.dueDateMillis,
                    createdAtMillis = System.currentTimeMillis(),
                    syncPending = false
                )
            )
            supabaseMirror.pushAuditEvent(userId, "TX_${clean.typeEnum().name}", "${clean.title}: ${clean.amount}")
            supabaseMirror.upsertTransaction(
                id = docId,
                userId = userId,
                title = clean.title,
                txType = clean.typeEnum().name,
                category = clean.category,
                amount = clean.amount,
                status = clean.statusEnum().name,
                counterparty = clean.counterparty
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTransactionStatus(userId: String, txId: String, status: TxStatus): Result<Unit> {
        val path = "users/$userId/transactions/$txId"
        return try {
            requireUserId(userId)
            require(txId.isNotBlank()) { "Transaction ID required" }
            userDoc(userId).collection("transactions").document(txId)
                .update(mapOf("status" to status.name, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addProduct(userId: String, product: InventoryProduct): Result<Unit> {
        val docId = product.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
        val path = "users/$userId/products/$docId"
        dao.upsertProduct(
            CachedProductEntity(
                id = docId,
                userId = userId,
                name = product.name,
                sku = product.sku,
                category = product.category,
                supplier = product.supplier,
                warehouse = product.warehouse,
                costPrice = product.costPrice,
                sellPrice = product.sellPrice,
                stockQty = product.stockQty,
                lowStockThreshold = product.lowStockThreshold,
                createdAtMillis = System.currentTimeMillis(),
                syncPending = true
            )
        )
        return try {
            requireUserId(userId)
            val clean = product.copy(userId = userId)
            userDoc(userId).collection("products").document(docId).set(clean.toCreateMap()).await()
            dao.upsertProduct(
                CachedProductEntity(
                    id = docId,
                    userId = userId,
                    name = clean.name,
                    sku = clean.sku,
                    category = clean.category,
                    supplier = clean.supplier,
                    warehouse = clean.warehouse,
                    costPrice = clean.costPrice,
                    sellPrice = clean.sellPrice,
                    stockQty = clean.stockQty,
                    lowStockThreshold = clean.lowStockThreshold,
                    createdAtMillis = System.currentTimeMillis(),
                    syncPending = false
                )
            )
            supabaseMirror.upsertProduct(
                id = docId,
                userId = userId,
                name = clean.name,
                sku = clean.sku,
                category = clean.category,
                costPrice = clean.costPrice,
                sellPrice = clean.sellPrice,
                stockQty = clean.stockQty
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun adjustProductStock(userId: String, productId: String, newQty: Long): Result<Unit> {
        val path = "users/$userId/products/$productId"
        return try {
            requireUserId(userId)
            val safeQty = newQty.coerceIn(0L, 10_000_000L)
            userDoc(userId).collection("products").document(productId)
                .update(mapOf("stockQty" to safeQty, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addCustomer(userId: String, customer: CustomerRecord): Result<Unit> {
        val docId = customer.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
        val path = "users/$userId/customers/$docId"
        dao.upsertCustomer(
            CachedCustomerEntity(
                id = docId,
                userId = userId,
                name = customer.name,
                email = customer.email,
                phone = customer.phone,
                loyaltyPoints = customer.loyaltyPoints,
                totalSpent = customer.totalSpent,
                notes = customer.notes,
                createdAtMillis = System.currentTimeMillis(),
                syncPending = true
            )
        )
        return try {
            requireUserId(userId)
            val clean = customer.copy(userId = userId)
            userDoc(userId).collection("customers").document(docId).set(clean.toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addEmployee(userId: String, employee: EmployeeRecord): Result<Unit> {
        val docId = employee.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
        val path = "users/$userId/employees/$docId"
        dao.upsertEmployee(
            CachedEmployeeEntity(
                id = docId,
                userId = userId,
                name = employee.name,
                role = employee.role,
                salaryMonthly = employee.salaryMonthly,
                shift = employee.shift,
                attendanceStatus = employee.attendanceStatus,
                performanceScore = employee.performanceScore,
                createdAtMillis = System.currentTimeMillis(),
                syncPending = true
            )
        )
        return try {
            requireUserId(userId)
            val clean = employee.copy(userId = userId)
            userDoc(userId).collection("employees").document(docId).set(clean.toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateEmployeeAttendance(
        userId: String,
        employeeId: String,
        status: AttendanceStatus
    ): Result<Unit> {
        val path = "users/$userId/employees/$employeeId"
        return try {
            requireUserId(userId)
            userDoc(userId).collection("employees").document(employeeId)
                .update(mapOf("attendanceStatus" to status.name, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addAlert(userId: String, alert: BusinessAlert): Result<Unit> {
        val docId = alert.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
        val path = "users/$userId/alerts/$docId"
        return try {
            requireUserId(userId)
            val clean = alert.copy(userId = userId)
            userDoc(userId).collection("alerts").document(docId).set(clean.toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markAlertRead(userId: String, alertId: String): Result<Unit> {
        val path = "users/$userId/alerts/$alertId"
        return try {
            requireUserId(userId)
            userDoc(userId).collection("alerts").document(alertId)
                .update(mapOf("readFlag" to true, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncPendingOfflineRecords(userId: String): Result<Int> {
        return try {
            requireUserId(userId)
            var syncedCount = 0
            dao.getPendingTransactions(userId).forEach { entity ->
                val tx = BusinessTransaction(
                    id = entity.id,
                    userId = userId,
                    title = entity.title,
                    txType = entity.txType,
                    category = entity.category,
                    amount = entity.amount,
                    status = entity.status,
                    counterparty = entity.counterparty,
                    notes = entity.notes,
                    dueDateMillis = entity.dueDateMillis
                )
                userDoc(userId).collection("transactions").document(entity.id).set(tx.toCreateMap()).await()
                dao.upsertTransaction(entity.copy(syncPending = false))
                syncedCount++
            }
            dao.getPendingProducts(userId).forEach { entity ->
                val prod = InventoryProduct(
                    id = entity.id,
                    userId = userId,
                    name = entity.name,
                    sku = entity.sku,
                    category = entity.category,
                    supplier = entity.supplier,
                    warehouse = entity.warehouse,
                    costPrice = entity.costPrice,
                    sellPrice = entity.sellPrice,
                    stockQty = entity.stockQty,
                    lowStockThreshold = entity.lowStockThreshold
                )
                userDoc(userId).collection("products").document(entity.id).set(prod.toCreateMap()).await()
                dao.upsertProduct(entity.copy(syncPending = false))
                syncedCount++
            }
            dao.getPendingCustomers(userId).forEach { entity ->
                val cust = CustomerRecord(
                    id = entity.id,
                    userId = userId,
                    name = entity.name,
                    email = entity.email,
                    phone = entity.phone,
                    loyaltyPoints = entity.loyaltyPoints,
                    totalSpent = entity.totalSpent,
                    notes = entity.notes
                )
                userDoc(userId).collection("customers").document(entity.id).set(cust.toCreateMap()).await()
                dao.upsertCustomer(entity.copy(syncPending = false))
                syncedCount++
            }
            dao.getPendingEmployees(userId).forEach { entity ->
                val emp = EmployeeRecord(
                    id = entity.id,
                    userId = userId,
                    name = entity.name,
                    role = entity.role,
                    salaryMonthly = entity.salaryMonthly,
                    shift = entity.shift,
                    attendanceStatus = entity.attendanceStatus,
                    performanceScore = entity.performanceScore
                )
                userDoc(userId).collection("employees").document(entity.id).set(emp.toCreateMap()).await()
                dao.upsertEmployee(entity.copy(syncPending = false))
                syncedCount++
            }
            Result.success(syncedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("BusinessRepo", "Pending offline sync paused", e)
            Result.failure(e)
        }
    }

    /**
     * Only called when user explicitly chooses "Load Starter Template" during onboarding.
     */
    suspend fun seedStarterWorkspace(userId: String): Result<Unit> {
        return try {
            requireUserId(userId)
            ensureProfile(userId, "Traxxion Roastery & Hub", "$", 15.0, SubscriptionTier.PRO)
            val starterTxs = listOf(
                BusinessTransaction(title = "POS Morning Coffee Batch", txType = TxType.INCOME.name, category = "Retail Sales", amount = 840.0, status = TxStatus.PAID.name, counterparty = "Walk-in Customers"),
                BusinessTransaction(title = "B2B Cafe Supply Invoice #402", txType = TxType.INVOICE.name, category = "Wholesale", amount = 2450.0, status = TxStatus.PENDING.name, counterparty = "Savanna Bistro"),
                BusinessTransaction(title = "Green Bean Restock", txType = TxType.EXPENSE.name, category = "Inventory", amount = 620.0, status = TxStatus.PAID.name, counterparty = "Eastern Highlands Co."),
                BusinessTransaction(title = "Equipment Lease & Utilities", txType = TxType.EXPENSE.name, category = "Operations", amount = 390.0, status = TxStatus.PAID.name, counterparty = "City Power"),
                BusinessTransaction(title = "Corporate Catering Quote #88", txType = TxType.QUOTATION.name, category = "Events", amount = 1600.0, status = TxStatus.DRAFT.name, counterparty = "Harare Tech Summit")
            )
            starterTxs.forEach { addTransaction(userId, it) }

            val starterProducts = listOf(
                InventoryProduct(name = "Arabica Roast 1kg", sku = "ARB-1000", category = "Coffee", supplier = "Highland Farms", warehouse = "Main Hub", costPrice = 11.0, sellPrice = 24.0, stockQty = 42, lowStockThreshold = 10),
                InventoryProduct(name = "Cold Brew Concentrate", sku = "CLD-500", category = "Beverages", supplier = "In-House", warehouse = "Cold Store", costPrice = 4.5, sellPrice = 12.0, stockQty = 6, lowStockThreshold = 8),
                InventoryProduct(name = "Ceramic Pour-Over Kit", sku = "EQP-204", category = "Hardware", supplier = "Craft Goods", warehouse = "Main Hub", costPrice = 18.0, sellPrice = 42.0, stockQty = 14, lowStockThreshold = 5)
            )
            starterProducts.forEach { addProduct(userId, it) }

            val starterCustomers = listOf(
                CustomerRecord(name = "Savanna Bistro", email = "orders@savannabistro.co.zw", phone = "+263 77 410 2200", loyaltyPoints = 480, totalSpent = 4820.0, notes = "Net-14 wholesale buyer"),
                CustomerRecord(name = "Rudo Nyamande", email = "rudo.n@example.com", phone = "+263 71 220 9981", loyaltyPoints = 190, totalSpent = 940.0, notes = "Prefers single-origin medium roast")
            )
            starterCustomers.forEach { addCustomer(userId, it) }

            val starterEmployees = listOf(
                EmployeeRecord(name = "Tariro Moyo", role = "Store Manager", salaryMonthly = 1450.0, shift = "07:30 - 16:30", attendanceStatus = AttendanceStatus.PRESENT.name, performanceScore = 95),
                EmployeeRecord(name = "Kudzai Chikomo", role = "Lead Barista & POS", salaryMonthly = 850.0, shift = "08:00 - 17:00", attendanceStatus = AttendanceStatus.PRESENT.name, performanceScore = 91)
            )
            starterEmployees.forEach { addEmployee(userId, it) }

            addAlert(
                userId,
                BusinessAlert(
                    title = "Fin Inventory Alert",
                    message = "Cold Brew Concentrate is at 6 units (threshold 8). Consider reordering before weekend demand.",
                    alertType = AlertType.LOW_STOCK.name,
                    readFlag = false
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
