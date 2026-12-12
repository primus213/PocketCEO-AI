package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.local.CachedAlertEntity
import com.example.data.local.CachedChatMessageEntity
import com.example.data.local.CachedCustomerEntity
import com.example.data.local.CachedEmployeeEntity
import com.example.data.local.CachedProductEntity
import com.example.data.local.CachedTransactionEntity
import com.example.data.local.CachedWalletEntity
import com.example.data.local.CachedWalletTodoEntity
import com.example.data.local.CachedWorkspaceEntity
import com.example.data.local.PocketDao
import com.example.data.model.AttendanceStatus
import com.example.data.model.BillingCycle
import com.example.data.model.BusinessAlert
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessTransaction
import com.example.data.model.ChatMessageRecord
import com.example.data.model.CustomerRecord
import com.example.data.model.EmployeeRecord
import com.example.data.model.InventoryProduct
import com.example.data.model.SUPER_ADMIN_EMAIL
import com.example.data.model.SubscriptionGrant
import com.example.data.model.SubscriptionTier
import com.example.data.model.TodoStatus
import com.example.data.model.TxStatus
import com.example.data.model.TxType
import com.example.data.model.WalletAccount
import com.example.data.model.WalletTodoItem
import com.example.data.model.WorkspaceRecord
import com.example.data.model.resolveEffectiveTier
import com.example.data.model.safeEnumValueOf
import com.example.data.remote.OperationType
import com.example.data.remote.SupabaseMirrorClient
import com.example.data.remote.handleFirestoreError
import com.example.security.safeFirebaseAuth
import com.example.security.safeFirebaseFirestore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class RestoreHistorySummary(
    val workspaces: Int = 0,
    val wallets: Int = 0,
    val todos: Int = 0,
    val transactions: Int = 0,
    val products: Int = 0,
    val customers: Int = 0,
    val employees: Int = 0,
    val chatMessages: Int = 0,
    val restoredProfile: BusinessProfile? = null
) {
    fun totalRecordsRestored(): Int =
        workspaces + wallets + todos + transactions + products + customers + employees + chatMessages
}

class BusinessRepository(
    private val db: FirebaseFirestore?,
    private val dao: PocketDao,
    private val supabaseMirror: SupabaseMirrorClient = SupabaseMirrorClient(),
    private val auth: FirebaseAuth? = safeFirebaseAuth(),
    private val supabaseTokenProvider: () -> String? = { null }
) {
    constructor(context: Context, dao: PocketDao) : this(
        db = safeFirebaseFirestore(
            context.applicationContext,
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        dao = dao,
        auth = safeFirebaseAuth(context.applicationContext)
    )

    private fun isFirebaseUserActive(expectedUserId: String): Boolean {
        if (db == null || auth == null) return false
        val uid = auth.currentUser?.uid
        return uid != null && uid == expectedUserId
    }

    private fun requireActiveSession(expectedUserId: String) {
        val fbUid = auth?.currentUser?.uid
        if (fbUid != null) {
            check(fbUid == expectedUserId) { "Signed-in user changed; refusing cross-user access." }
            return
        }
        val supaToken = supabaseTokenProvider()
        if (supaToken.isNullOrBlank()) {
            throw IllegalStateException("Please sign in with Google or Email before accessing records.")
        }
    }

    private fun userDoc(uid: String) =
        checkNotNull(db) { "Cloud storage unavailable" }.collection("users").document(uid)

    fun observeProfile(userId: String): Flow<BusinessProfile?> =
        if (!isFirebaseUserActive(userId)) {
            flowOf(null)
        } else {
            userDoc(userId).snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(BusinessProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
        }

    // --- Workspaces ---
    fun observeWorkspaces(userId: String): Flow<List<WorkspaceRecord>> =
        if (!isFirebaseUserActive(userId)) {
            observeOfflineWorkspaces(userId)
        } else {
            userDoc(userId).collection("workspaces")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WorkspaceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: it.createdAtMillis }
                }
                .onEach { remote ->
                    dao.clearSyncedWorkspaces(userId)
                    dao.upsertWorkspaces(
                        remote.map { ws ->
                            CachedWorkspaceEntity(
                                id = ws.id,
                                userId = userId,
                                name = ws.name,
                                workspaceKind = ws.workspaceKind,
                                categories = ws.categories,
                                maxWallets = ws.maxWallets,
                                createdAtMillis = ws.createdAt?.toDate()?.time ?: ws.createdAtMillis,
                                syncPending = false
                            )
                        }
                    )
                }
        }

    fun observeOfflineWorkspaces(userId: String): Flow<List<WorkspaceRecord>> =
        dao.observeWorkspaces(userId).map { list ->
            list.map {
                WorkspaceRecord(
                    id = it.id,
                    userId = it.userId,
                    name = it.name,
                    workspaceKind = it.workspaceKind,
                    categories = it.categories,
                    maxWallets = it.maxWallets,
                    createdAtMillis = it.createdAtMillis
                )
            }
        }

    suspend fun createWorkspace(userId: String, workspace: WorkspaceRecord): Result<WorkspaceRecord> {
        val docId = workspace.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
        val clean = workspace.copy(
            id = docId,
            userId = userId,
            name = workspace.name.trim().take(80).ifBlank { "Workspace" },
            maxWallets = workspace.maxWallets.coerceIn(1, 2)
        )
        dao.upsertWorkspace(
            CachedWorkspaceEntity(
                id = docId,
                userId = userId,
                name = clean.name,
                workspaceKind = clean.workspaceKind,
                categories = clean.categories,
                maxWallets = clean.maxWallets,
                createdAtMillis = clean.createdAtMillis,
                syncPending = true
            )
        )
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("workspaces").document(docId).set(clean.toCreateMap()).await()
            }
            supabaseMirror.upsertWorkspace(clean, supabaseTokenProvider())
            dao.upsertWorkspace(
                CachedWorkspaceEntity(
                    id = docId,
                    userId = userId,
                    name = clean.name,
                    workspaceKind = clean.workspaceKind,
                    categories = clean.categories,
                    maxWallets = clean.maxWallets,
                    createdAtMillis = clean.createdAtMillis,
                    syncPending = false
                )
            )
            Result.success(clean)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$userId/workspaces/$docId")
            Result.success(clean)
        }
    }

    // --- Wallets ---
    fun observeWallets(userId: String): Flow<List<WalletAccount>> =
        if (!isFirebaseUserActive(userId)) {
            observeOfflineWallets(userId)
        } else {
            userDoc(userId).collection("wallets")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WalletAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.cycleStartMillis }
                }
                .onEach { remote ->
                    dao.clearSyncedWallets(userId)
                    dao.upsertWallets(
                        remote.map { w ->
                            CachedWalletEntity(
                                id = w.id,
                                userId = userId,
                                workspaceId = w.workspaceId,
                                name = w.name,
                                walletType = w.walletType,
                                countryCode = w.countryCode,
                                countryName = w.countryName,
                                currencyCode = w.currencyCode,
                                currencySymbol = w.currencySymbol,
                                openingCapital = w.openingCapital,
                                openingIncome = w.openingIncome,
                                openingExpenses = w.openingExpenses,
                                targetReserve = w.targetReserve,
                                closingCycleDays = w.closingCycleDays,
                                cycleStartMillis = w.cycleStartMillis,
                                syncPending = false
                            )
                        }
                    )
                }
        }

    fun observeOfflineWallets(userId: String): Flow<List<WalletAccount>> =
        dao.observeWallets(userId).map { list ->
            list.map {
                WalletAccount(
                    id = it.id,
                    userId = it.userId,
                    workspaceId = it.workspaceId,
                    name = it.name,
                    walletType = it.walletType,
                    countryCode = it.countryCode,
                    countryName = it.countryName,
                    currencyCode = it.currencyCode,
                    currencySymbol = it.currencySymbol,
                    openingCapital = it.openingCapital,
                    openingIncome = it.openingIncome,
                    openingExpenses = it.openingExpenses,
                    targetReserve = it.targetReserve,
                    closingCycleDays = it.closingCycleDays,
                    cycleStartMillis = it.cycleStartMillis
                )
            }
        }

    suspend fun createWallet(userId: String, wallet: WalletAccount): Result<WalletAccount> {
        val docId = wallet.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
        val clean = wallet.copy(
            id = docId,
            userId = userId,
            name = wallet.name.trim().take(80).ifBlank { "Main Wallet" },
            closingCycleDays = wallet.closingCycleDays.coerceIn(1, 90)
        )
        dao.upsertWallet(
            CachedWalletEntity(
                id = docId,
                userId = userId,
                workspaceId = clean.workspaceId,
                name = clean.name,
                walletType = clean.walletType,
                countryCode = clean.countryCode,
                countryName = clean.countryName,
                currencyCode = clean.currencyCode,
                currencySymbol = clean.currencySymbol,
                openingCapital = clean.openingCapital,
                openingIncome = clean.openingIncome,
                openingExpenses = clean.openingExpenses,
                targetReserve = clean.targetReserve,
                closingCycleDays = clean.closingCycleDays,
                cycleStartMillis = clean.cycleStartMillis,
                syncPending = true
            )
        )
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("wallets").document(docId).set(clean.toCreateMap()).await()
            }
            supabaseMirror.upsertWallet(clean, supabaseTokenProvider())
            dao.upsertWallet(
                CachedWalletEntity(
                    id = docId,
                    userId = userId,
                    workspaceId = clean.workspaceId,
                    name = clean.name,
                    walletType = clean.walletType,
                    countryCode = clean.countryCode,
                    countryName = clean.countryName,
                    currencyCode = clean.currencyCode,
                    currencySymbol = clean.currencySymbol,
                    openingCapital = clean.openingCapital,
                    openingIncome = clean.openingIncome,
                    openingExpenses = clean.openingExpenses,
                    targetReserve = clean.targetReserve,
                    closingCycleDays = clean.closingCycleDays,
                    cycleStartMillis = clean.cycleStartMillis,
                    syncPending = false
                )
            )
            // Seed opening income & expenses into real user ledger if entered > 0 during wallet generation
            if (clean.openingIncome > 0.0) {
                addTransaction(
                    userId,
                    BusinessTransaction(
                        walletId = docId,
                        title = "${clean.name} Opening Revenue",
                        txType = TxType.INCOME.name,
                        category = clean.typeEnum().label,
                        amount = clean.openingIncome,
                        status = TxStatus.PAID.name,
                        notes = "Entered at wallet generation (${clean.currencyCode})"
                    )
                )
            }
            if (clean.openingExpenses > 0.0) {
                addTransaction(
                    userId,
                    BusinessTransaction(
                        walletId = docId,
                        title = "${clean.name} Opening Expenses",
                        txType = TxType.EXPENSE.name,
                        category = clean.typeEnum().label,
                        amount = clean.openingExpenses,
                        status = TxStatus.PAID.name,
                        notes = "Entered at wallet generation (${clean.currencyCode})"
                    )
                )
            }
            Result.success(clean)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$userId/wallets/$docId")
            Result.success(clean)
        }
    }

    // --- Weekly AI Wallet Todos ---
    fun observeWalletTodos(userId: String): Flow<List<WalletTodoItem>> =
        if (!isFirebaseUserActive(userId)) {
            observeOfflineWalletTodos(userId)
        } else {
            userDoc(userId).collection("wallet_todos")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WalletTodoItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<WalletTodoItem> { it.weekNumber }.thenByDescending { it.createdAt?.toDate()?.time ?: it.createdAtMillis })
                }
                .onEach { remote ->
                    dao.clearSyncedWalletTodos(userId)
                    dao.upsertWalletTodos(
                        remote.map { t ->
                            CachedWalletTodoEntity(
                                id = t.id,
                                userId = userId,
                                workspaceId = t.workspaceId,
                                walletId = t.walletId,
                                weekNumber = t.weekNumber,
                                title = t.title,
                                suggestion = t.suggestion,
                                category = t.category,
                                status = t.status,
                                createdAtMillis = t.createdAt?.toDate()?.time ?: t.createdAtMillis,
                                syncPending = false
                            )
                        }
                    )
                }
        }

    fun observeOfflineWalletTodos(userId: String): Flow<List<WalletTodoItem>> =
        dao.observeWalletTodos(userId).map { list ->
            list.map {
                WalletTodoItem(
                    id = it.id,
                    userId = it.userId,
                    workspaceId = it.workspaceId,
                    walletId = it.walletId,
                    weekNumber = it.weekNumber,
                    title = it.title,
                    suggestion = it.suggestion,
                    category = it.category,
                    status = it.status,
                    createdAtMillis = it.createdAtMillis
                )
            }
        }

    suspend fun addWalletTodos(userId: String, items: List<WalletTodoItem>): Result<Unit> {
        return try {
            requireActiveSession(userId)
            val fbActive = isFirebaseUserActive(userId)
            val token = supabaseTokenProvider()
            items.forEach { raw ->
                val docId = raw.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
                val clean = raw.copy(id = docId, userId = userId)
                dao.upsertWalletTodo(
                    CachedWalletTodoEntity(
                        id = docId,
                        userId = userId,
                        workspaceId = clean.workspaceId,
                        walletId = clean.walletId,
                        weekNumber = clean.weekNumber,
                        title = clean.title,
                        suggestion = clean.suggestion,
                        category = clean.category,
                        status = clean.status,
                        createdAtMillis = clean.createdAtMillis,
                        syncPending = !fbActive
                    )
                )
                if (fbActive) {
                    userDoc(userId).collection("wallet_todos").document(docId).set(clean.toCreateMap()).await()
                }
                supabaseMirror.upsertWalletTodo(clean, token)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$userId/wallet_todos")
            Result.failure(e)
        }
    }

    suspend fun updateWalletTodoStatus(userId: String, todoId: String, status: TodoStatus): Result<Unit> {
        val path = "users/$userId/wallet_todos/$todoId"
        return try {
            requireActiveSession(userId)
            dao.updateWalletTodoStatus(userId, todoId, status.name, syncPending = !isFirebaseUserActive(userId))
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("wallet_todos").document(todoId)
                    .update(mapOf("status" to status.name, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Fetches remote subscription grant issued by admin traxxiontech@gmail.com
     * from Firestore (/subscription_grants + /users/{uid}) or Supabase (pocketceo_subscriptions),
     * automatically depreciating expired entitlements back to FREE.
     */
    suspend fun fetchRemoteSubscriptionGrant(userId: String, email: String): SubscriptionGrant? {
        val normalizedEmail = email.trim().lowercase()
        val now = System.currentTimeMillis()
        try {
            if (isFirebaseUserActive(userId) && db != null) {
                // Check /subscription_grants matching userId or email
                val byUidSnap = db.collection("subscription_grants")
                    .whereEqualTo("userId", userId)
                    .limit(1)
                    .get()
                    .await()
                val grantDoc = byUidSnap.documents.firstOrNull()
                    ?: if (normalizedEmail.isNotBlank()) {
                        db.collection("subscription_grants")
                            .whereEqualTo("email", normalizedEmail)
                            .limit(1)
                            .get()
                            .await()
                            .documents
                            .firstOrNull()
                    } else null

                if (grantDoc != null && grantDoc.exists()) {
                    val grant = grantDoc.toObject(SubscriptionGrant::class.java)
                    if (grant != null) {
                        val effective = grant.effectiveTier(now)
                        return grant.copy(
                            tier = effective.name,
                            expiresAtMillis = if (effective == SubscriptionTier.FREE) 0L else grant.expiresAtMillis
                        )
                    }
                }

                // Fallback to /users/{uid} fields if admin updated user profile directly
                val userSnap = userDoc(userId).get().await()
                if (userSnap.exists()) {
                    val prof = userSnap.toObject(BusinessProfile::class.java)
                    if (prof != null) {
                        val rawTier = safeEnumValueOf(prof.subscriptionTier, SubscriptionTier.FREE)
                        val effective = resolveEffectiveTier(rawTier, prof.subscriptionExpiresAtMillis, now)
                        if (rawTier != SubscriptionTier.FREE || prof.subscriptionExpiresAtMillis > 0L) {
                            return SubscriptionGrant(
                                id = userId,
                                email = prof.email.ifBlank { normalizedEmail },
                                userId = userId,
                                tier = effective.name,
                                billingCycle = safeEnumValueOf(prof.subscriptionBillingCycle, BillingCycle.MONTHLY).name,
                                expiresAtMillis = if (effective == SubscriptionTier.FREE) 0L else prof.subscriptionExpiresAtMillis,
                                grantedBy = prof.grantedByAdminEmail.ifBlank { SUPER_ADMIN_EMAIL }
                            )
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("BusinessRepo", "Firestore subscription grant check skipped: ${e.message}")
        }

        // Check Supabase pocketceo_subscriptions table
        return supabaseMirror.fetchSubscriptionGrant(
            email = normalizedEmail,
            userId = userId,
            bearerToken = supabaseTokenProvider()
        )
    }

    // --- Transactions ---
    fun observeTransactions(userId: String): Flow<List<BusinessTransaction>> =
        if (!isFirebaseUserActive(userId)) {
            observeOfflineTransactions(userId)
        } else {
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
                                walletId = tx.walletId,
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
        }

    fun observeOfflineTransactions(userId: String): Flow<List<BusinessTransaction>> =
        dao.observeTransactions(userId).map { list ->
            list.map {
                BusinessTransaction(
                    id = it.id,
                    userId = it.userId,
                    walletId = it.walletId,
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
        if (!isFirebaseUserActive(userId)) {
            observeOfflineProducts(userId)
        } else {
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
        if (!isFirebaseUserActive(userId)) {
            observeOfflineCustomers(userId)
        } else {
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
        if (!isFirebaseUserActive(userId)) {
            observeOfflineEmployees(userId)
        } else {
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
        if (!isFirebaseUserActive(userId)) {
            observeOfflineAlerts(userId)
        } else {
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

    // --- Chat Messages History ---
    fun observeChatMessages(userId: String): Flow<List<ChatMessageRecord>> =
        if (!isFirebaseUserActive(userId)) {
            observeOfflineChatMessages(userId)
        } else {
            userDoc(userId).collection("chat_messages")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessageRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAtMillis }
                }
                .onEach { remoteList ->
                    dao.clearSyncedChatMessages(userId)
                    dao.upsertChatMessages(
                        remoteList.map { m ->
                            CachedChatMessageEntity(
                                id = m.id,
                                userId = userId,
                                isUser = m.isUser,
                                roleLabel = m.roleLabel,
                                text = m.text,
                                createdAtMillis = m.createdAtMillis,
                                syncPending = false
                            )
                        }
                    )
                }
        }

    fun observeOfflineChatMessages(userId: String): Flow<List<ChatMessageRecord>> =
        dao.observeChatMessages(userId).map { list ->
            list.map {
                ChatMessageRecord(
                    id = it.id,
                    userId = it.userId,
                    isUser = it.isUser,
                    roleLabel = it.roleLabel,
                    text = it.text,
                    createdAtMillis = it.createdAtMillis
                )
            }
        }

    suspend fun saveChatMessage(userId: String, msg: ChatMessageRecord): Result<ChatMessageRecord> {
        val docId = msg.id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(24) }
        val clean = msg.copy(id = docId, userId = userId)
        dao.upsertChatMessage(
            CachedChatMessageEntity(
                id = docId,
                userId = userId,
                isUser = clean.isUser,
                roleLabel = clean.roleLabel,
                text = clean.text,
                createdAtMillis = clean.createdAtMillis,
                syncPending = true
            )
        )
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("chat_messages").document(docId).set(clean.toCreateMap()).await()
            }
            supabaseMirror.upsertChatMessage(clean, supabaseTokenProvider())
            dao.upsertChatMessage(
                CachedChatMessageEntity(
                    id = docId,
                    userId = userId,
                    isUser = clean.isUser,
                    roleLabel = clean.roleLabel,
                    text = clean.text,
                    createdAtMillis = clean.createdAtMillis,
                    syncPending = false
                )
            )
            Result.success(clean)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$userId/chat_messages/$docId")
            Result.success(clean)
        }
    }

    suspend fun updateChatMessageText(userId: String, messageId: String, newText: String): Result<Unit> {
        val cleanText = newText.trim().take(15_000)
        return try {
            requireActiveSession(userId)
            dao.updateChatMessageText(userId, messageId, cleanText, syncPending = !isFirebaseUserActive(userId))
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("chat_messages").document(messageId)
                    .update(mapOf("text" to cleanText, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
            val token = supabaseTokenProvider()
            supabaseMirror.upsertChatMessage(
                ChatMessageRecord(id = messageId, userId = userId, isUser = false, roleLabel = "Fin", text = cleanText),
                token
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId/chat_messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun clearChatMessages(userId: String): Result<Unit> {
        return try {
            dao.deleteAllChatMessagesForUser(userId)
            if (isFirebaseUserActive(userId)) {
                val snap = userDoc(userId).collection("chat_messages").get().await()
                snap.documents.forEach { it.reference.delete().await() }
            }
            supabaseMirror.deleteUserChatMessages(userId, supabaseTokenProvider())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun ensureProfile(
        userId: String,
        businessName: String,
        currencySymbol: String,
        taxRatePercent: Double,
        ownerName: String = "",
        email: String = "",
        photoUrl: String = "",
        businessCategories: String = ""
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                val snap = userDoc(userId).get().await()
                if (!snap.exists()) {
                    val profile = BusinessProfile(
                        userId = userId,
                        ownerName = ownerName,
                        email = email,
                        photoUrl = photoUrl,
                        businessName = businessName,
                        businessCategories = businessCategories,
                        currencySymbol = currencySymbol,
                        taxRatePercent = taxRatePercent,
                        subscriptionTier = SubscriptionTier.FREE.name
                    )
                    userDoc(userId).set(profile.toCreateMap(allowTier = SubscriptionTier.FREE)).await()
                } else {
                    val updates = mutableMapOf<String, Any>(
                        "businessName" to businessName.trim().take(80).ifBlank { "My Business" },
                        "currencySymbol" to currencySymbol.trim().take(6).ifBlank { "$" },
                        "taxRatePercent" to taxRatePercent.coerceIn(0.0, 100.0),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (ownerName.isNotBlank()) updates["ownerName"] = ownerName.trim().take(100)
                    if (email.isNotBlank()) updates["email"] = email.trim().take(140)
                    if (photoUrl.isNotBlank()) updates["photoUrl"] = photoUrl.trim().take(500)
                    if (businessCategories.isNotBlank()) updates["businessCategories"] = businessCategories.trim().take(400)
                    userDoc(userId).update(updates).await()
                }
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
        val clean = tx.copy(
            id = docId,
            userId = userId,
            title = tx.title.trim().take(120).ifBlank { "Entry" },
            txType = tx.typeEnum().name,
            category = tx.category.trim().take(60).ifBlank { "General" },
            amount = tx.amount.coerceIn(0.0, 1_000_000_000.0),
            status = tx.statusEnum().name
        )
        dao.upsertTransaction(
            CachedTransactionEntity(
                id = docId,
                userId = userId,
                walletId = clean.walletId,
                title = clean.title,
                txType = clean.txType,
                category = clean.category,
                amount = clean.amount,
                status = clean.status,
                counterparty = clean.counterparty,
                notes = clean.notes,
                dueDateMillis = clean.dueDateMillis,
                createdAtMillis = System.currentTimeMillis(),
                syncPending = true
            )
        )
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("transactions").document(docId).set(clean.toCreateMap()).await()
            }
            val token = supabaseTokenProvider()
            supabaseMirror.pushAuditEvent(userId, "TX_${clean.txType}", "${clean.title}: ${clean.amount}", token)
            supabaseMirror.upsertTransaction(
                id = docId,
                userId = userId,
                walletId = clean.walletId,
                title = clean.title,
                txType = clean.txType,
                category = clean.category,
                amount = clean.amount,
                status = clean.status,
                counterparty = clean.counterparty,
                bearerToken = token
            )
            dao.upsertTransaction(
                CachedTransactionEntity(
                    id = docId,
                    userId = userId,
                    walletId = clean.walletId,
                    title = clean.title,
                    txType = clean.txType,
                    category = clean.category,
                    amount = clean.amount,
                    status = clean.status,
                    counterparty = clean.counterparty,
                    notes = clean.notes,
                    dueDateMillis = clean.dueDateMillis,
                    createdAtMillis = System.currentTimeMillis(),
                    syncPending = false
                )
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
            requireActiveSession(userId)
            require(txId.isNotBlank()) { "Transaction ID required" }
            dao.updateTransactionStatus(userId, txId, status.name, syncPending = !isFirebaseUserActive(userId))
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("transactions").document(txId)
                    .update(mapOf("status" to status.name, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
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
        val clean = product.copy(userId = userId)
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
                syncPending = true
            )
        )
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("products").document(docId).set(clean.toCreateMap()).await()
            }
            val token = supabaseTokenProvider()
            supabaseMirror.upsertProduct(
                id = docId,
                userId = userId,
                name = clean.name,
                sku = clean.sku,
                category = clean.category,
                costPrice = clean.costPrice,
                sellPrice = clean.sellPrice,
                stockQty = clean.stockQty,
                bearerToken = token
            )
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
            requireActiveSession(userId)
            val safeQty = newQty.coerceIn(0L, 10_000_000L)
            dao.updateProductStock(userId, productId, safeQty, syncPending = !isFirebaseUserActive(userId))
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("products").document(productId)
                    .update(mapOf("stockQty" to safeQty, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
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
        val clean = customer.copy(userId = userId)
        dao.upsertCustomer(
            CachedCustomerEntity(
                id = docId,
                userId = userId,
                name = clean.name,
                email = clean.email,
                phone = clean.phone,
                loyaltyPoints = clean.loyaltyPoints,
                totalSpent = clean.totalSpent,
                notes = clean.notes,
                createdAtMillis = System.currentTimeMillis(),
                syncPending = !isFirebaseUserActive(userId)
            )
        )
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("customers").document(docId).set(clean.toCreateMap()).await()
            }
            supabaseMirror.upsertCustomer(clean.copy(id = docId), supabaseTokenProvider())
            dao.upsertCustomer(
                CachedCustomerEntity(
                    id = docId,
                    userId = userId,
                    name = clean.name,
                    email = clean.email,
                    phone = clean.phone,
                    loyaltyPoints = clean.loyaltyPoints,
                    totalSpent = clean.totalSpent,
                    notes = clean.notes,
                    createdAtMillis = System.currentTimeMillis(),
                    syncPending = false
                )
            )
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
        val clean = employee.copy(userId = userId)
        dao.upsertEmployee(
            CachedEmployeeEntity(
                id = docId,
                userId = userId,
                name = clean.name,
                role = clean.role,
                salaryMonthly = clean.salaryMonthly,
                shift = clean.shift,
                attendanceStatus = clean.attendanceStatus,
                performanceScore = clean.performanceScore,
                createdAtMillis = System.currentTimeMillis(),
                syncPending = !isFirebaseUserActive(userId)
            )
        )
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("employees").document(docId).set(clean.toCreateMap()).await()
            }
            supabaseMirror.upsertEmployee(clean.copy(id = docId), supabaseTokenProvider())
            dao.upsertEmployee(
                CachedEmployeeEntity(
                    id = docId,
                    userId = userId,
                    name = clean.name,
                    role = clean.role,
                    salaryMonthly = clean.salaryMonthly,
                    shift = clean.shift,
                    attendanceStatus = clean.attendanceStatus,
                    performanceScore = clean.performanceScore,
                    createdAtMillis = System.currentTimeMillis(),
                    syncPending = false
                )
            )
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
            requireActiveSession(userId)
            dao.updateEmployeeAttendance(userId, employeeId, status.name, syncPending = !isFirebaseUserActive(userId))
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("employees").document(employeeId)
                    .update(mapOf("attendanceStatus" to status.name, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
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
        val clean = alert.copy(userId = userId)
        dao.upsertAlert(
            CachedAlertEntity(
                id = docId,
                userId = userId,
                title = clean.title,
                message = clean.message,
                alertType = clean.alertType,
                readFlag = clean.readFlag,
                createdAtMillis = System.currentTimeMillis(),
                syncPending = !isFirebaseUserActive(userId)
            )
        )
        return try {
            requireActiveSession(userId)
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("alerts").document(docId).set(clean.toCreateMap()).await()
            }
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
            requireActiveSession(userId)
            dao.markAlertRead(userId, alertId, syncPending = !isFirebaseUserActive(userId))
            if (isFirebaseUserActive(userId)) {
                userDoc(userId).collection("alerts").document(alertId)
                    .update(mapOf("readFlag" to true, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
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
            requireActiveSession(userId)
            val fbActive = isFirebaseUserActive(userId)
            val token = supabaseTokenProvider()
            var syncedCount = 0

            dao.getPendingWorkspaces(userId).forEach { entity ->
                val ws = WorkspaceRecord(
                    id = entity.id,
                    userId = userId,
                    name = entity.name,
                    workspaceKind = entity.workspaceKind,
                    categories = entity.categories,
                    maxWallets = entity.maxWallets,
                    createdAtMillis = entity.createdAtMillis
                )
                if (fbActive) {
                    userDoc(userId).collection("workspaces").document(entity.id).set(ws.toCreateMap()).await()
                }
                supabaseMirror.upsertWorkspace(ws, token)
                dao.upsertWorkspace(entity.copy(syncPending = false))
                syncedCount++
            }

            dao.getPendingWallets(userId).forEach { entity ->
                val wallet = WalletAccount(
                    id = entity.id,
                    userId = userId,
                    workspaceId = entity.workspaceId,
                    name = entity.name,
                    walletType = entity.walletType,
                    countryCode = entity.countryCode,
                    countryName = entity.countryName,
                    currencyCode = entity.currencyCode,
                    currencySymbol = entity.currencySymbol,
                    openingCapital = entity.openingCapital,
                    openingIncome = entity.openingIncome,
                    openingExpenses = entity.openingExpenses,
                    targetReserve = entity.targetReserve,
                    closingCycleDays = entity.closingCycleDays,
                    cycleStartMillis = entity.cycleStartMillis
                )
                if (fbActive) {
                    userDoc(userId).collection("wallets").document(entity.id).set(wallet.toCreateMap()).await()
                }
                supabaseMirror.upsertWallet(wallet, token)
                dao.upsertWallet(entity.copy(syncPending = false))
                syncedCount++
            }

            dao.getPendingWalletTodos(userId).forEach { entity ->
                val todo = WalletTodoItem(
                    id = entity.id,
                    userId = userId,
                    workspaceId = entity.workspaceId,
                    walletId = entity.walletId,
                    weekNumber = entity.weekNumber,
                    title = entity.title,
                    suggestion = entity.suggestion,
                    category = entity.category,
                    status = entity.status,
                    createdAtMillis = entity.createdAtMillis
                )
                if (fbActive) {
                    userDoc(userId).collection("wallet_todos").document(entity.id).set(todo.toCreateMap()).await()
                }
                supabaseMirror.upsertWalletTodo(todo, token)
                dao.upsertWalletTodo(entity.copy(syncPending = false))
                syncedCount++
            }

            dao.getPendingTransactions(userId).forEach { entity ->
                if (fbActive) {
                    val tx = BusinessTransaction(
                        id = entity.id,
                        userId = userId,
                        walletId = entity.walletId,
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
                }
                supabaseMirror.upsertTransaction(
                    id = entity.id,
                    userId = userId,
                    walletId = entity.walletId,
                    title = entity.title,
                    txType = entity.txType,
                    category = entity.category,
                    amount = entity.amount,
                    status = entity.status,
                    counterparty = entity.counterparty,
                    bearerToken = token
                )
                dao.upsertTransaction(entity.copy(syncPending = false))
                syncedCount++
            }

            dao.getPendingProducts(userId).forEach { entity ->
                if (fbActive) {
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
                }
                supabaseMirror.upsertProduct(
                    id = entity.id,
                    userId = userId,
                    name = entity.name,
                    sku = entity.sku,
                    category = entity.category,
                    costPrice = entity.costPrice,
                    sellPrice = entity.sellPrice,
                    stockQty = entity.stockQty,
                    bearerToken = token
                )
                dao.upsertProduct(entity.copy(syncPending = false))
                syncedCount++
            }
            if (fbActive) {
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
            }
            dao.getPendingChatMessages(userId).forEach { entity ->
                val chatMsg = ChatMessageRecord(
                    id = entity.id,
                    userId = userId,
                    isUser = entity.isUser,
                    roleLabel = entity.roleLabel,
                    text = entity.text,
                    createdAtMillis = entity.createdAtMillis
                )
                if (fbActive) {
                    userDoc(userId).collection("chat_messages").document(entity.id).set(chatMsg.toCreateMap()).await()
                }
                supabaseMirror.upsertChatMessage(chatMsg, token)
                dao.upsertChatMessage(entity.copy(syncPending = false))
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
     * Pulls all remote records (profile, workspaces, wallets, todos, ledger entries, inventory,
     * CRM, staff, and AI chat history) across available cloud channels into local persistence.
     */
    suspend fun restoreAllUserHistoryFromCloud(userId: String): Result<RestoreHistorySummary> {
        return try {
            val token = supabaseTokenProvider()
            val fbActive = isFirebaseUserActive(userId)

            var restoredProfile: BusinessProfile? = null
            val wsMap = linkedMapOf<String, WorkspaceRecord>()
            val walMap = linkedMapOf<String, WalletAccount>()
            val todoMap = linkedMapOf<String, WalletTodoItem>()
            val txMap = linkedMapOf<String, BusinessTransaction>()
            val prodMap = linkedMapOf<String, InventoryProduct>()
            val custMap = linkedMapOf<String, CustomerRecord>()
            val empMap = linkedMapOf<String, EmployeeRecord>()
            val chatMap = linkedMapOf<String, ChatMessageRecord>()

            if (fbActive) {
                restoredProfile = userDoc(userId).get().await()
                    .takeIf { it.exists() }
                    ?.toObject(BusinessProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

                userDoc(userId).collection("workspaces").get().await()
                    .toObjects(WorkspaceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { wsMap[it.id] = it }

                userDoc(userId).collection("wallets").get().await()
                    .toObjects(WalletAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { walMap[it.id] = it }

                userDoc(userId).collection("wallet_todos").get().await()
                    .toObjects(WalletTodoItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { todoMap[it.id] = it }

                userDoc(userId).collection("transactions").get().await()
                    .toObjects(BusinessTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { txMap[it.id] = it }

                userDoc(userId).collection("products").get().await()
                    .toObjects(InventoryProduct::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { prodMap[it.id] = it }

                userDoc(userId).collection("customers").get().await()
                    .toObjects(CustomerRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { custMap[it.id] = it }

                userDoc(userId).collection("employees").get().await()
                    .toObjects(EmployeeRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { empMap[it.id] = it }

                userDoc(userId).collection("chat_messages").get().await()
                    .toObjects(ChatMessageRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { chatMap[it.id] = it }
            }

            if (supabaseMirror.isConfigured()) {
                if (restoredProfile == null) {
                    restoredProfile = supabaseMirror.fetchProfile(userId, token)
                }
                supabaseMirror.fetchWorkspaces(userId, token).forEach { wsMap.putIfAbsent(it.id, it) }
                supabaseMirror.fetchWallets(userId, token).forEach { walMap.putIfAbsent(it.id, it) }
                supabaseMirror.fetchWalletTodos(userId, token).forEach { todoMap.putIfAbsent(it.id, it) }
                supabaseMirror.fetchTransactions(userId, token).forEach { txMap.putIfAbsent(it.id, it) }
                supabaseMirror.fetchProducts(userId, token).forEach { prodMap.putIfAbsent(it.id, it) }
                supabaseMirror.fetchCustomers(userId, token).forEach { custMap.putIfAbsent(it.id, it) }
                supabaseMirror.fetchEmployees(userId, token).forEach { empMap.putIfAbsent(it.id, it) }
                supabaseMirror.fetchChatMessages(userId, token).forEach { chatMap.putIfAbsent(it.id, it) }
            }

            if (wsMap.isNotEmpty()) {
                dao.upsertWorkspaces(
                    wsMap.values.map { ws ->
                        CachedWorkspaceEntity(
                            id = ws.id,
                            userId = userId,
                            name = ws.name,
                            workspaceKind = ws.workspaceKind,
                            categories = ws.categories,
                            maxWallets = ws.maxWallets,
                            createdAtMillis = ws.createdAt?.toDate()?.time ?: ws.createdAtMillis,
                            syncPending = false
                        )
                    }
                )
            }
            if (walMap.isNotEmpty()) {
                dao.upsertWallets(
                    walMap.values.map { w ->
                        CachedWalletEntity(
                            id = w.id,
                            userId = userId,
                            workspaceId = w.workspaceId,
                            name = w.name,
                            walletType = w.walletType,
                            countryCode = w.countryCode,
                            countryName = w.countryName,
                            currencyCode = w.currencyCode,
                            currencySymbol = w.currencySymbol,
                            openingCapital = w.openingCapital,
                            openingIncome = w.openingIncome,
                            openingExpenses = w.openingExpenses,
                            targetReserve = w.targetReserve,
                            closingCycleDays = w.closingCycleDays,
                            cycleStartMillis = w.cycleStartMillis,
                            syncPending = false
                        )
                    }
                )
            }
            if (todoMap.isNotEmpty()) {
                dao.upsertWalletTodos(
                    todoMap.values.map { t ->
                        CachedWalletTodoEntity(
                            id = t.id,
                            userId = userId,
                            workspaceId = t.workspaceId,
                            walletId = t.walletId,
                            weekNumber = t.weekNumber,
                            title = t.title,
                            suggestion = t.suggestion,
                            category = t.category,
                            status = t.status,
                            createdAtMillis = t.createdAt?.toDate()?.time ?: t.createdAtMillis,
                            syncPending = false
                        )
                    }
                )
            }
            if (txMap.isNotEmpty()) {
                dao.upsertTransactions(
                    txMap.values.map { tx ->
                        CachedTransactionEntity(
                            id = tx.id,
                            userId = userId,
                            walletId = tx.walletId,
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
            if (prodMap.isNotEmpty()) {
                dao.upsertProducts(
                    prodMap.values.map { p ->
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
            if (custMap.isNotEmpty()) {
                dao.upsertCustomers(
                    custMap.values.map { c ->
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
            if (empMap.isNotEmpty()) {
                dao.upsertEmployees(
                    empMap.values.map { e ->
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
            if (chatMap.isNotEmpty()) {
                dao.upsertChatMessages(
                    chatMap.values.map { m ->
                        CachedChatMessageEntity(
                            id = m.id,
                            userId = userId,
                            isUser = m.isUser,
                            roleLabel = m.roleLabel,
                            text = m.text,
                            createdAtMillis = m.createdAtMillis,
                            syncPending = false
                        )
                    }
                )
            }

            Result.success(
                RestoreHistorySummary(
                    workspaces = wsMap.size,
                    wallets = walMap.size,
                    todos = todoMap.size,
                    transactions = txMap.size,
                    products = prodMap.size,
                    customers = custMap.size,
                    employees = empMap.size,
                    chatMessages = chatMap.size,
                    restoredProfile = restoredProfile
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("BusinessRepo", "History restore paused", e)
            Result.failure(e)
        }
    }
}
