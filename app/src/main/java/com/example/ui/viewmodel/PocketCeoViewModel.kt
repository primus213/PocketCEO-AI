package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiDraftedLedgerEntry
import com.example.data.ai.ExtractedProductLabel
import com.example.data.ai.ExtractedReceipt
import com.example.data.ai.FinActionPlan
import com.example.data.ai.FinAiRepository
import com.example.data.ai.FinRole
import com.example.data.local.ExtendedAccountProfile
import com.example.data.local.PreferencesManager
import com.example.data.model.AlertType
import com.example.data.model.AttendanceStatus
import com.example.data.model.BillingCycle
import com.example.data.model.BusinessAlert
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessTransaction
import com.example.data.model.ChatMessageRecord
import com.example.data.model.CustomerRecord
import com.example.data.model.EmployeeRecord
import com.example.data.model.InventoryProduct
import com.example.data.model.SubscriptionTier
import com.example.data.model.TodoStatus
import com.example.data.model.TxStatus
import com.example.data.model.TxType
import com.example.data.model.UsageQuotaSnapshot
import com.example.data.model.WalletAccount
import com.example.data.model.WalletTodoItem
import com.example.data.model.WorkspaceKind
import com.example.data.model.WorkspaceRecord
import com.example.data.model.resolveEffectiveTier
import com.example.data.model.safeEnumValueOf
import com.example.data.remote.SupabaseMirrorClient
import com.example.data.repository.BusinessRepository
import com.example.data.repository.RestoreHistorySummary
import com.example.security.FinNotificationHelper
import com.example.ui.components.FinFontStyle
import com.example.ui.components.FinRichParser
import com.example.ui.theme.ThemePreference
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class DashboardKpis(
    val revenueToday: Double = 0.0,
    val weeklyRevenue: Double = 0.0,
    val monthlyRevenue: Double = 0.0,
    val annualRevenue: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val netProfit: Double = 0.0,
    val cashFlow: Double = 0.0,
    val inventoryValue: Double = 0.0,
    val outstandingInvoices: Double = 0.0,
    val healthScore: Int = 78,
    val lowStockCount: Int = 0,
    val customerCount: Int = 0,
    val avgEmployeePerformance: Int = 0,
    val grossMarginPercent: Double = 0.0,
    val dailyBurnRate: Double = 0.0,
    val cashRunwayDays: Int = 0
)

data class FinChatMessage(
    val id: String,
    val isUser: Boolean,
    val roleLabel: String,
    val text: String
)

sealed interface AiPlanUiState {
    data object Idle : AiPlanUiState
    data object Loading : AiPlanUiState
    data class Success(val plan: FinActionPlan) : AiPlanUiState
    data class Error(val message: String) : AiPlanUiState
}

sealed interface ReceiptScanUiState {
    data object Idle : ReceiptScanUiState
    data object Scanning : ReceiptScanUiState
    data class Extracted(val receipt: ExtractedReceipt) : ReceiptScanUiState
    data class Error(val message: String) : ReceiptScanUiState
}

sealed interface ProductScanUiState {
    data object Idle : ProductScanUiState
    data object Scanning : ProductScanUiState
    data class Extracted(val label: ExtractedProductLabel) : ProductScanUiState
    data class Error(val message: String) : ProductScanUiState
}

data class WorkspaceUiState(
    val profile: BusinessProfile = BusinessProfile(),
    val extendedProfile: ExtendedAccountProfile = ExtendedAccountProfile(),
    val workspaces: List<WorkspaceRecord> = emptyList(),
    val wallets: List<WalletAccount> = emptyList(),
    val walletTodos: List<WalletTodoItem> = emptyList(),
    val activeWorkspaceId: String = "",
    val activeWalletId: String = "",
    val usageQuota: UsageQuotaSnapshot = UsageQuotaSnapshot(),
    val transactions: List<BusinessTransaction> = emptyList(),
    val products: List<InventoryProduct> = emptyList(),
    val customers: List<CustomerRecord> = emptyList(),
    val employees: List<EmployeeRecord> = emptyList(),
    val alerts: List<BusinessAlert> = emptyList(),
    val kpis: DashboardKpis = DashboardKpis(),
    val syncError: String? = null,
    val statusBanner: String? = null
) {
    fun activeWorkspace(): WorkspaceRecord? =
        workspaces.firstOrNull { it.id == activeWorkspaceId } ?: workspaces.firstOrNull()

    fun activeWallet(): WalletAccount? {
        val ws = activeWorkspace()
        return wallets.firstOrNull { it.id == activeWalletId }
            ?: wallets.firstOrNull { ws == null || it.workspaceId == ws.id }
            ?: wallets.firstOrNull()
    }

    fun effectiveTier(): SubscriptionTier = extendedProfile.effectiveTier()
}

class PocketCeoViewModel(
    private val repository: BusinessRepository,
    private val aiRepository: FinAiRepository,
    private val preferences: PreferencesManager,
    private val supabaseMirror: SupabaseMirrorClient,
    private val currentUserId: String,
    private val currentUserEmail: String = "",
    private val supabaseBearerTokenProvider: () -> String? = { null }
) : ViewModel() {

    private val _statusBanner = MutableStateFlow<String?>(null)
    private val _syncError = MutableStateFlow<String?>(null)
    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile.asStateFlow()

    private val _isGeneratingTodos = MutableStateFlow(false)
    val isGeneratingTodos: StateFlow<Boolean> = _isGeneratingTodos.asStateFlow()

    private val _isDiagnosingWallet = MutableStateFlow(false)
    val isDiagnosingWallet: StateFlow<Boolean> = _isDiagnosingWallet.asStateFlow()

    private val _walletDiagnosisPreview = MutableStateFlow<String?>(null)
    val walletDiagnosisPreview: StateFlow<String?> = _walletDiagnosisPreview.asStateFlow()

    private val _isDraftingLedger = MutableStateFlow(false)
    val isDraftingLedger: StateFlow<Boolean> = _isDraftingLedger.asStateFlow()

    private val workspacesFlow = repository.observeWorkspaces(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "workspaces")
            repository.observeOfflineWorkspaces(currentUserId).collect { emit(it) }
        }

    private val walletsFlow = repository.observeWallets(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "wallets")
            repository.observeOfflineWallets(currentUserId).collect { emit(it) }
        }

    private val walletTodosFlow = repository.observeWalletTodos(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "wallet_todos")
            repository.observeOfflineWalletTodos(currentUserId).collect { emit(it) }
        }

    private val transactionsFlow = repository.observeTransactions(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "transactions")
            repository.observeOfflineTransactions(currentUserId).collect { emit(it) }
        }

    private val productsFlow = repository.observeProducts(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "products")
            repository.observeOfflineProducts(currentUserId).collect { emit(it) }
        }

    private val customersFlow = repository.observeCustomers(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "customers")
            repository.observeOfflineCustomers(currentUserId).collect { emit(it) }
        }

    private val employeesFlow = repository.observeEmployees(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "employees")
            repository.observeOfflineEmployees(currentUserId).collect { emit(it) }
        }

    private val alertsFlow = repository.observeAlerts(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "alerts")
            repository.observeOfflineAlerts(currentUserId).collect { emit(it) }
        }

    private val profileFlow = repository.observeProfile(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error, "profile")
            emit(null)
        }

    val extendedProfileFlow: StateFlow<ExtendedAccountProfile> = preferences.observeExtendedProfile(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), ExtendedAccountProfile())

    val isProfileSetupDone: StateFlow<Boolean?> = preferences.isProfileSetupDone(currentUserId)
        .map<Boolean, Boolean?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    private val activeWorkspaceIdFlow = preferences.observeActiveWorkspaceId(currentUserId)
    private val activeWalletIdFlow = preferences.observeActiveWalletId(currentUserId)
    private val usageQuotaFlow = preferences.observeUsageQuota(currentUserId)

    private val coreStreamsFlow = combine(
        combine(profileFlow, extendedProfileFlow, workspacesFlow, walletsFlow) { p, ext, ws, w ->
            listOf<Any?>(p, ext, ws, w)
        },
        combine(walletTodosFlow, activeWorkspaceIdFlow, activeWalletIdFlow, usageQuotaFlow) { todos, aws, awl, quota ->
            listOf<Any?>(todos, aws, awl, quota)
        }
    ) { a, b -> a + b }

    private val businessDataFlow = combine(
        combine(transactionsFlow, productsFlow, customersFlow) { t, pr, c -> Triple(t, pr, c) },
        combine(employeesFlow, alertsFlow) { e, al -> e to al }
    ) { left, right ->
        listOf<Any?>(left.first, left.second, left.third, right.first, right.second)
    }

    val workspaceState: StateFlow<WorkspaceUiState> = combine(
        coreStreamsFlow,
        businessDataFlow,
        _syncError,
        _statusBanner
    ) { core, biz, err, banner ->
        @Suppress("UNCHECKED_CAST")
        val remoteProfile = core[0] as BusinessProfile?
        val extProfile = core[1] as ExtendedAccountProfile
        @Suppress("UNCHECKED_CAST")
        val workspaces = core[2] as List<WorkspaceRecord>
        @Suppress("UNCHECKED_CAST")
        val wallets = core[3] as List<WalletAccount>
        @Suppress("UNCHECKED_CAST")
        val todos = core[4] as List<WalletTodoItem>
        val activeWsId = (core[5] as String).ifBlank { workspaces.firstOrNull()?.id.orEmpty() }
        val activeWlId = (core[6] as String).ifBlank {
            wallets.firstOrNull { it.workspaceId == activeWsId }?.id ?: wallets.firstOrNull()?.id.orEmpty()
        }
        val quota = core[7] as UsageQuotaSnapshot

        @Suppress("UNCHECKED_CAST")
        val txs = biz[0] as List<BusinessTransaction>
        @Suppress("UNCHECKED_CAST")
        val products = biz[1] as List<InventoryProduct>
        @Suppress("UNCHECKED_CAST")
        val customers = biz[2] as List<CustomerRecord>
        @Suppress("UNCHECKED_CAST")
        val employees = biz[3] as List<EmployeeRecord>
        @Suppress("UNCHECKED_CAST")
        val alerts = biz[4] as List<BusinessAlert>

        val effectiveTier = extProfile.effectiveTier()
        val activeWallet = wallets.firstOrNull { it.id == activeWlId }
            ?: wallets.firstOrNull { it.workspaceId == activeWsId }
            ?: wallets.firstOrNull()

        val profile = (remoteProfile ?: BusinessProfile(
            userId = currentUserId,
            ownerName = extProfile.ownerName,
            email = extProfile.email.ifBlank { currentUserEmail },
            photoUrl = extProfile.photoUrl,
            businessName = extProfile.businessName,
            businessCategories = extProfile.customCategories.joinToString(", "),
            currencySymbol = activeWallet?.currencySymbol ?: extProfile.currencySymbol,
            taxRatePercent = extProfile.taxRatePercent,
            subscriptionTier = effectiveTier.name,
            subscriptionBillingCycle = extProfile.billingCycle.name,
            subscriptionExpiresAtMillis = extProfile.subscriptionExpiresAtMillis,
            grantedByAdminEmail = extProfile.grantedByAdminEmail
        )).let { base ->
            base.copy(
                currencySymbol = activeWallet?.currencySymbol ?: base.currencySymbol.ifBlank { extProfile.currencySymbol },
                subscriptionTier = effectiveTier.name
            )
        }

        WorkspaceUiState(
            profile = profile,
            extendedProfile = extProfile,
            workspaces = workspaces,
            wallets = wallets,
            walletTodos = todos,
            activeWorkspaceId = activeWsId,
            activeWalletId = activeWlId,
            usageQuota = quota,
            transactions = txs,
            products = products,
            customers = customers,
            employees = employees,
            alerts = alerts,
            kpis = computeKpis(txs, products, customers, employees, activeWallet),
            syncError = err,
            statusBanner = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = WorkspaceUiState()
    )

    val themePreference: StateFlow<ThemePreference> = preferences.themePreference
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), ThemePreference.SYSTEM)

    val biometricLockEnabled: StateFlow<Boolean> = preferences.biometricLockEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    val notificationsEnabled: StateFlow<Boolean> = preferences.notificationsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), true)

    val selectedLanguageCode: StateFlow<String> = preferences.selectedLanguageCode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), "en")

    val selectedCountryCode: StateFlow<String> = preferences.selectedCountryCode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), "ZW")

    val tutorialSeen: StateFlow<Boolean> = preferences.tutorialSeen
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), true)

    val finFontStyle: StateFlow<FinFontStyle> = preferences.finFontStyle
        .map { FinFontStyle.fromKey(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), FinFontStyle.SANS)

    private val _selectedFinRole = MutableStateFlow(FinRole.CEO)
    val selectedFinRole: StateFlow<FinRole> = _selectedFinRole.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<FinChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<FinChatMessage>> = _chatMessages.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _isAiStreaming = MutableStateFlow(false)
    val isAiStreaming: StateFlow<Boolean> = _isAiStreaming.asStateFlow()

    private val _aiChatError = MutableStateFlow<String?>(null)
    val aiChatError: StateFlow<String?> = _aiChatError.asStateFlow()

    private val _aiPlanState = MutableStateFlow<AiPlanUiState>(AiPlanUiState.Idle)
    val aiPlanState: StateFlow<AiPlanUiState> = _aiPlanState.asStateFlow()

    private val _receiptScanState = MutableStateFlow<ReceiptScanUiState>(ReceiptScanUiState.Idle)
    val receiptScanState: StateFlow<ReceiptScanUiState> = _receiptScanState.asStateFlow()

    private val _productScanState = MutableStateFlow<ProductScanUiState>(ProductScanUiState.Idle)
    val productScanState: StateFlow<ProductScanUiState> = _productScanState.asStateFlow()

    private val _isRestoringHistory = MutableStateFlow(false)
    val isRestoringHistory: StateFlow<Boolean> = _isRestoringHistory.asStateFlow()

    private val _lastRestoreSummary = MutableStateFlow<RestoreHistorySummary?>(null)
    val lastRestoreSummary: StateFlow<RestoreHistorySummary?> = _lastRestoreSummary.asStateFlow()

    private val chatHistory = mutableListOf<Content>()

    init {
        viewModelScope.launch {
            repository.observeChatMessages(currentUserId)
                .catch {
                    repository.observeOfflineChatMessages(currentUserId).collect { emit(it) }
                }
                .collect { persisted ->
                    val mapped = persisted.map {
                        FinChatMessage(
                            id = it.id,
                            isUser = it.isUser,
                            roleLabel = it.roleLabel,
                            text = it.text
                        )
                    }
                    _chatMessages.value = mapped
                    chatHistory.clear()
                    persisted.takeLast(24).forEach { msg ->
                        chatHistory.add(
                            content(if (msg.isUser) "user" else "model") { text(msg.text) }
                        )
                    }
                }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.syncPendingOfflineRecords(currentUserId)
            restoreUserDataAndHistory(silent = true)
            refreshSubscriptionGrantInternal()
        }
    }

    private suspend fun refreshSubscriptionGrantInternal() {
        val email = extendedProfileFlow.value.email.ifBlank { currentUserEmail }
        val grant = repository.fetchRemoteSubscriptionGrant(currentUserId, email) ?: return
        val effective = grant.effectiveTier()
        val cycle = safeEnumValueOf(grant.billingCycle, BillingCycle.MONTHLY)
        preferences.applySubscriptionEntitlement(
            uid = currentUserId,
            tier = effective,
            billingCycle = cycle,
            expiresAtMillis = grant.expiresAtMillis,
            grantedBy = grant.grantedBy
        )
    }

    fun activeAiEngineLabel(): String = aiRepository.activeEngineLabel()

    private fun unwrapFirestoreError(error: Throwable, section: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Cloud stream paused for $section; using offline cache", rootError)
        _syncError.value = rootError.localizedMessage ?: "Offline mode active ($section)"
    }

    private fun computeKpis(
        txs: List<BusinessTransaction>,
        products: List<InventoryProduct>,
        customers: List<CustomerRecord>,
        employees: List<EmployeeRecord>,
        activeWallet: WalletAccount?
    ): DashboardKpis {
        val scopedTxs = if (activeWallet != null) {
            txs.filter { it.walletId == null || it.walletId == activeWallet.id }
        } else txs

        val now = System.currentTimeMillis()
        val oneDayMs = 86_400_000L
        val weekMs = 7 * oneDayMs
        val monthMs = 30 * oneDayMs

        var paidIncome = 0.0
        var todayRev = 0.0
        var weekRev = 0.0
        var monthRev = 0.0
        var expenses = 0.0
        var outstanding = 0.0

        scopedTxs.forEach { tx ->
            val createdMs = tx.createdAt?.toDate()?.time ?: now
            val age = (now - createdMs).coerceAtLeast(0L)
            when (tx.typeEnum()) {
                TxType.INCOME -> {
                    paidIncome += tx.amount
                    if (age <= oneDayMs) todayRev += tx.amount
                    if (age <= weekMs) weekRev += tx.amount
                    if (age <= monthMs) monthRev += tx.amount
                }
                TxType.INVOICE -> {
                    if (tx.statusEnum() == TxStatus.PAID) {
                        paidIncome += tx.amount
                        if (age <= oneDayMs) todayRev += tx.amount
                        if (age <= weekMs) weekRev += tx.amount
                        if (age <= monthMs) monthRev += tx.amount
                    } else if (tx.statusEnum() == TxStatus.PENDING || tx.statusEnum() == TxStatus.OVERDUE) {
                        outstanding += tx.amount
                    }
                }
                TxType.EXPENSE, TxType.LOAN -> {
                    expenses += tx.amount
                }
                else -> Unit
            }
        }

        val openingCap = activeWallet?.openingCapital ?: 0.0
        val netProfit = paidIncome - expenses
        val cashFlow = openingCap + netProfit - (outstanding * 0.15)
        val inventoryValue = products.sumOf { it.costPrice * it.stockQty }
        val lowStockCount = products.count { it.isLowStock() }
        val avgPerf = if (employees.isNotEmpty()) {
            employees.map { it.performanceScore.toInt() }.average().toInt()
        } else 0

        val marginBonus = if (paidIncome > 0.0) ((netProfit / paidIncome) * 40.0).toInt().coerceIn(-20, 30) else 0
        val stockPenalty = (lowStockCount * 4).coerceAtMost(20)
        val overduePenalty = if (outstanding > paidIncome && paidIncome > 0) 10 else 0
        val score = if (scopedTxs.isEmpty() && activeWallet == null) 70 else (65 + marginBonus - stockPenalty - overduePenalty).coerceIn(18, 99)

        val grossMarginPct = if (paidIncome > 0.0) ((netProfit / paidIncome) * 100.0).coerceIn(-999.0, 100.0) else 0.0
        val cycleDays = (activeWallet?.closingCycleDays ?: 30).coerceAtLeast(1)
        val dailyBurn = if (expenses > 0.0) expenses / cycleDays.toDouble() else 0.0
        val runwayDays = if (dailyBurn > 0.0) (cashFlow.coerceAtLeast(0.0) / dailyBurn).toInt().coerceIn(0, 3650) else 0

        return DashboardKpis(
            revenueToday = todayRev,
            weeklyRevenue = weekRev,
            monthlyRevenue = monthRev,
            annualRevenue = paidIncome,
            totalExpenses = expenses,
            netProfit = netProfit,
            cashFlow = cashFlow,
            inventoryValue = inventoryValue,
            outstandingInvoices = outstanding,
            healthScore = score,
            lowStockCount = lowStockCount,
            customerCount = customers.size,
            avgEmployeePerformance = avgPerf,
            grossMarginPercent = grossMarginPct,
            dailyBurnRate = dailyBurn,
            cashRunwayDays = runwayDays
        )
    }

    private fun buildLiveContextPrompt(): String {
        val s = workspaceState.value
        val cur = s.profile.currencySymbol
        val k = s.kpis
        val ws = s.activeWorkspace()
        val w = s.activeWallet()
        val topProducts = s.products.sortedByDescending { it.sellPrice - it.costPrice }.take(4)
            .joinToString("; ") { "${it.name} (qty ${it.stockQty}, cost $cur${it.costPrice}, sell $cur${it.sellPrice})" }
        val lowStock = s.products.filter { it.isLowStock() }
            .joinToString(", ") { "${it.name} (${it.stockQty} left)" }
        val walletDesc = if (w != null) {
            "Active Wallet: ${w.name} (${w.typeEnum().label}, ${w.countryName} ${w.currencyCode}, Opening Cap=$cur${formatNum(w.openingCapital)}, Closing=${w.closingCycleDays}d, Target=$cur${formatNum(w.targetReserve)})"
        } else "Active Wallet: None created yet"

        return """
            Owner: ${s.extendedProfile.ownerName.ifBlank { "Entrepreneur" }} | Org: ${s.profile.businessName} | Categories: ${s.extendedProfile.industry}
            Workspace: ${ws?.name ?: "None"} (${ws?.workspaceKind ?: "N/A"}) | $walletDesc
            Currency: $cur | Tax Rate: ${s.profile.taxRatePercent}% | Monthly Target: $cur${formatNum(s.extendedProfile.monthlyGoal)}
            Revenue Today: $cur${formatNum(k.revenueToday)} | Weekly: $cur${formatNum(k.weeklyRevenue)} | Total Revenue: $cur${formatNum(k.annualRevenue)}
            Expenses: $cur${formatNum(k.totalExpenses)} | Net Profit: $cur${formatNum(k.netProfit)} | Cash Flow: $cur${formatNum(k.cashFlow)}
            Outstanding Invoices: $cur${formatNum(k.outstandingInvoices)} | Inventory Value: $cur${formatNum(k.inventoryValue)}
            Health Score: ${k.healthScore}/100 | Customers: ${k.customerCount} | Staff: ${s.employees.size} (Avg Perf ${k.avgEmployeePerformance}%)
            Top Products: ${topProducts.ifBlank { "None recorded yet" }}
            Low Stock Items: ${lowStock.ifBlank { "None" }}
        """.trimIndent()
    }

    fun selectWorkspace(workspaceId: String) {
        viewModelScope.launch {
            preferences.setActiveWorkspaceId(currentUserId, workspaceId)
            val firstWallet = workspaceState.value.wallets.firstOrNull { it.workspaceId == workspaceId }
            if (firstWallet != null) {
                preferences.setActiveWalletId(currentUserId, firstWallet.id)
            }
            _walletDiagnosisPreview.value = null
        }
    }

    fun selectWallet(walletId: String) {
        viewModelScope.launch {
            preferences.setActiveWalletId(currentUserId, walletId)
            _walletDiagnosisPreview.value = null
        }
    }

    fun createWorkspace(
        name: String,
        kind: WorkspaceKind,
        categories: String,
        context: Context? = null
    ) {
        val current = workspaceState.value
        val tier = current.effectiveTier()
        if (current.workspaces.size >= tier.maxWorkspaces) {
            _statusBanner.value = "${tier.displayName} plan allows max ${tier.maxWorkspaces} workspace(s). Request upgrade from traxxiontech@gmail.com."
            return
        }
        viewModelScope.launch {
            repository.createWorkspace(
                currentUserId,
                WorkspaceRecord(
                    name = name,
                    workspaceKind = kind.name,
                    categories = categories,
                    maxWallets = 2
                )
            ).onSuccess { created ->
                preferences.setActiveWorkspaceId(currentUserId, created.id)
                _statusBanner.value = "Workspace '${created.name}' created (supports 2 wallets)."
                if (context != null && notificationsEnabled.value) {
                    FinNotificationHelper.showFinNotification(
                        context,
                        "Workspace Ready: ${created.name}",
                        "Add up to 2 real wallets inside ${created.name} with custom currency & 25-30 day closing tracking."
                    )
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to create workspace"
            }
        }
    }

    fun createWallet(wallet: WalletAccount, context: Context? = null) {
        val current = workspaceState.value
        val targetWs = current.workspaces.firstOrNull { it.id == wallet.workspaceId }
        val countInWs = current.wallets.count { it.workspaceId == wallet.workspaceId }
        if (targetWs != null && countInWs >= targetWs.maxWallets) {
            _statusBanner.value = "Workspace '${targetWs.name}' already holds ${targetWs.maxWallets} wallets."
            return
        }
        viewModelScope.launch {
            repository.createWallet(currentUserId, wallet)
                .onSuccess { created ->
                    preferences.setActiveWalletId(currentUserId, created.id)
                    _statusBanner.value = "Wallet '${created.name}' (${created.currencyCode}) generated!"

                    // Generate initial Week 1 AI To-Do List from wallet stats
                    _isGeneratingTodos.value = true
                    val todos = aiRepository.generateWeeklyWalletTodos(
                        wallet = created,
                        transactions = workspaceState.value.transactions,
                        weekNumber = 1
                    )
                    repository.addWalletTodos(currentUserId, todos)
                    _isGeneratingTodos.value = false

                    repository.addAlert(
                        currentUserId,
                        BusinessAlert(
                            title = "Wallet Created: ${created.name}",
                            message = "Opened with ${created.currencySymbol}${formatNum(created.openingCapital)} capital · ${created.closingCycleDays}-day closing tracker & ${todos.size} Week-1 Fin AI tasks.",
                            alertType = AlertType.FIN_INSIGHT.name,
                            readFlag = false
                        )
                    )
                    if (context != null && notificationsEnabled.value) {
                        FinNotificationHelper.showFinNotification(
                            context,
                            "Wallet Generated: ${created.name}",
                            "Tracking ${created.closingCycleDays}-day results in ${created.currencyCode} + ${todos.size} weekly AI tasks.",
                            id = created.id.hashCode()
                        )
                    }
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not create wallet"
                }
        }
    }

    fun generateWeeklyTodosForActiveWallet(context: Context? = null) {
        val wallet = workspaceState.value.activeWallet() ?: return
        val existingMaxWeek = workspaceState.value.walletTodos
            .filter { it.walletId == wallet.id }
            .maxOfOrNull { it.weekNumber } ?: 0
        val nextWeek = existingMaxWeek + 1

        _isGeneratingTodos.value = true
        viewModelScope.launch {
            try {
                val items = aiRepository.generateWeeklyWalletTodos(
                    wallet = wallet,
                    transactions = workspaceState.value.transactions,
                    weekNumber = nextWeek
                )
                repository.addWalletTodos(currentUserId, items)
                _statusBanner.value = "Fin created ${items.size} tasks for Week $nextWeek (${wallet.name})."
                if (context != null && notificationsEnabled.value) {
                    FinNotificationHelper.showFinNotification(
                        context,
                        "Fin Week $nextWeek Action List",
                        "${items.size} new financial actions ready for ${wallet.name}.",
                        id = 3100 + nextWeek
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Failed to generate weekly checklist"
            } finally {
                _isGeneratingTodos.value = false
            }
        }
    }

    fun updateTodoStatus(todoId: String, status: TodoStatus, context: Context? = null) {
        viewModelScope.launch {
            repository.updateWalletTodoStatus(currentUserId, todoId, status)
                .onSuccess {
                    _statusBanner.value = "Task marked ${status.name}"
                    if (context != null && notificationsEnabled.value && status != TodoStatus.PENDING) {
                        val title = if (status == TodoStatus.SUCCESS) "Goal Completed" else "Task Needs Attention"
                        FinNotificationHelper.showFinNotification(
                            context,
                            title,
                            "Weekly checklist item updated to ${status.name}.",
                            id = todoId.hashCode()
                        )
                    }
                }
        }
    }

    fun diagnoseActiveWalletWithAi(context: Context? = null) {
        val wallet = workspaceState.value.activeWallet() ?: return
        _isDiagnosingWallet.value = true
        viewModelScope.launch {
            try {
                val report = aiRepository.diagnoseWalletPerformanceWithAi(
                    wallet = wallet,
                    transactions = workspaceState.value.transactions
                )
                _walletDiagnosisPreview.value = report
                if (context != null && notificationsEnabled.value) {
                    FinNotificationHelper.showFinNotification(
                        context,
                        "Fin Diagnosis Ready: ${wallet.name}",
                        "Tap Home to review closing-cycle growth vs. cost fixes."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Diagnosis failed"
            } finally {
                _isDiagnosingWallet.value = false
            }
        }
    }

    fun draftLedgerEntryWithAi(
        prompt: String,
        onResult: (AiDraftedLedgerEntry) -> Unit
    ) {
        val wallet = workspaceState.value.activeWallet()
        val curCode = wallet?.currencyCode ?: "USD"
        val curSym = wallet?.currencySymbol ?: workspaceState.value.profile.currencySymbol
        _isDraftingLedger.value = true
        viewModelScope.launch {
            try {
                val drafted = aiRepository.draftLedgerEntryWithAi(prompt, curCode, curSym)
                onResult(drafted)
            } finally {
                _isDraftingLedger.value = false
            }
        }
    }

    fun selectFinRole(role: FinRole) {
        _selectedFinRole.value = role
    }

    fun setFinFontStyle(style: FinFontStyle) {
        viewModelScope.launch {
            preferences.setFinFontStyle(style.name)
        }
    }

    fun clearChat() {
        chatHistory.clear()
        _chatMessages.value = emptyList()
        _aiChatError.value = null
        viewModelScope.launch {
            repository.clearChatMessages(currentUserId)
        }
    }

    fun togglePlanStep(messageId: String, planBlockIndex: Int, itemIndex: Int) {
        var updatedText: String? = null
        _chatMessages.update { list ->
            list.map { msg ->
                if (msg.id == messageId) {
                    val next = FinRichParser.togglePlanItemInRawText(
                        rawText = msg.text,
                        targetPlanIndex = planBlockIndex,
                        targetItemIndex = itemIndex
                    )
                    updatedText = next
                    msg.copy(text = next)
                } else msg
            }
        }
        updatedText?.let { text ->
            viewModelScope.launch {
                repository.updateChatMessageText(currentUserId, messageId, text)
            }
        }
    }

    fun askFin(question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank() || _isAiStreaming.value) return

        val state = workspaceState.value
        val tier = state.effectiveTier()
        val quota = state.usageQuota
        if (!tier.isUnlimitedAi()) {
            if (quota.aiChatsToday >= tier.maxAiDailyChats) {
                _aiChatError.value = "Daily Fin AI limit reached (${quota.aiChatsToday}/${tier.maxAiDailyChats} on ${tier.displayName} plan). Contact traxxiontech@gmail.com to upgrade."
                return
            }
            if (quota.aiChatsMonth >= tier.maxAiMonthlyChats) {
                _aiChatError.value = "Monthly Fin AI limit reached (${quota.aiChatsMonth}/${tier.maxAiMonthlyChats} on ${tier.displayName} plan). Contact traxxiontech@gmail.com to upgrade."
                return
            }
        }

        _aiChatError.value = null
        _isAiStreaming.value = true
        _streamingReply.value = ""

        val role = _selectedFinRole.value
        val nowMs = System.currentTimeMillis()
        val userMsg = FinChatMessage(
            id = "u_$nowMs",
            isUser = true,
            roleLabel = "You",
            text = trimmed
        )
        _chatMessages.update { it + userMsg }

        viewModelScope.launch {
            repository.saveChatMessage(
                currentUserId,
                ChatMessageRecord(
                    id = userMsg.id,
                    userId = currentUserId,
                    isUser = true,
                    roleLabel = userMsg.roleLabel,
                    text = userMsg.text,
                    createdAtMillis = nowMs
                )
            )
            try {
                var finalReply = ""
                aiRepository.streamFinAdvice(
                    role = role,
                    businessSnapshotPrompt = buildLiveContextPrompt(),
                    history = chatHistory.toList(),
                    userQuestion = trimmed
                ).collect { partial ->
                    finalReply = partial
                    _streamingReply.value = partial
                }
                if (finalReply.isNotBlank()) {
                    preferences.recordAiChatUsage(currentUserId)
                    chatHistory.add(content("user") { text(trimmed) })
                    chatHistory.add(content("model") { text(finalReply) })
                    val replyNow = System.currentTimeMillis()
                    val replyMsg = FinChatMessage(
                        id = "f_$replyNow",
                        isUser = false,
                        roleLabel = "Fin · ${role.label}",
                        text = finalReply
                    )
                    _chatMessages.update { list ->
                        if (list.any { it.id == replyMsg.id }) list else list + replyMsg
                    }
                    repository.saveChatMessage(
                        currentUserId,
                        ChatMessageRecord(
                            id = replyMsg.id,
                            userId = currentUserId,
                            isUser = false,
                            roleLabel = replyMsg.roleLabel,
                            text = replyMsg.text,
                            createdAtMillis = replyNow
                        )
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Fin AI timed out", e)
                _aiChatError.value = "Fin timed out while analyzing your numbers. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Fin AI failed", e)
                _aiChatError.value = e.localizedMessage ?: "Unable to reach Fin AI."
            } finally {
                _streamingReply.value = null
                _isAiStreaming.value = false
            }
        }
    }

    fun generateExecutiveActionPlan() {
        _aiPlanState.value = AiPlanUiState.Loading
        viewModelScope.launch {
            try {
                val plan = aiRepository.generateStructuredActionPlan(buildLiveContextPrompt())
                _aiPlanState.value = AiPlanUiState.Success(plan)
            } catch (e: TimeoutCancellationException) {
                _aiPlanState.value = AiPlanUiState.Error("Action plan timed out. Tap to retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Structured plan generation failed", e)
                _aiPlanState.value = AiPlanUiState.Error(e.localizedMessage ?: "Failed to generate action plan.")
            }
        }
    }

    fun scanReceiptImage(bitmap: Bitmap) {
        _receiptScanState.value = ReceiptScanUiState.Scanning
        viewModelScope.launch {
            try {
                val receipt = aiRepository.extractReceiptFromBitmap(bitmap)
                _receiptScanState.value = ReceiptScanUiState.Extracted(receipt)
            } catch (e: TimeoutCancellationException) {
                _receiptScanState.value = ReceiptScanUiState.Error("Receipt scan timed out. Try a clearer photo.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Receipt scan failed", e)
                _receiptScanState.value = ReceiptScanUiState.Error(e.localizedMessage ?: "Failed to scan receipt.")
            }
        }
    }

    fun resetReceiptScan() {
        _receiptScanState.value = ReceiptScanUiState.Idle
    }

    fun scanProductLabelImage(bitmap: Bitmap) {
        _productScanState.value = ProductScanUiState.Scanning
        viewModelScope.launch {
            try {
                val label = aiRepository.scanProductLabelFromBitmap(bitmap)
                _productScanState.value = ProductScanUiState.Extracted(label)
            } catch (e: TimeoutCancellationException) {
                _productScanState.value = ProductScanUiState.Error("Product scan timed out. Try a clearer photo.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Product label scan failed", e)
                _productScanState.value = ProductScanUiState.Error(e.localizedMessage ?: "Failed to scan product label.")
            }
        }
    }

    fun resetProductScan() {
        _productScanState.value = ProductScanUiState.Idle
    }

    fun completeProfileSetup(profile: ExtendedAccountProfile) {
        if (_isSavingProfile.value) return
        _isSavingProfile.value = true
        viewModelScope.launch {
            try {
                preferences.saveExtendedProfile(currentUserId, profile, markSetupDone = true)
                repository.ensureProfile(
                    userId = currentUserId,
                    businessName = profile.businessName,
                    currencySymbol = profile.currencySymbol,
                    taxRatePercent = profile.taxRatePercent,
                    ownerName = profile.ownerName,
                    email = profile.email,
                    photoUrl = profile.photoUrl,
                    businessCategories = profile.industry
                )
                supabaseMirror.upsertProfile(
                    userId = currentUserId,
                    ownerName = profile.ownerName,
                    businessName = profile.businessName,
                    industry = profile.industry,
                    currencySymbol = profile.currencySymbol,
                    taxRatePercent = profile.taxRatePercent,
                    monthlyGoal = profile.monthlyGoal,
                    subscriptionTier = profile.effectiveTier().name,
                    email = profile.email,
                    bearerToken = supabaseBearerTokenProvider()
                )
                refreshSubscriptionGrantInternal()
                _statusBanner.value = "Welcome ${profile.ownerName}! Create your Workspace and Wallet to begin."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = "Profile saved locally (${e.localizedMessage ?: "offline"})"
            } finally {
                _isSavingProfile.value = false
            }
        }
    }

    fun recordTransaction(
        title: String,
        type: TxType,
        category: String,
        amount: Double,
        status: TxStatus,
        counterparty: String? = null,
        notes: String? = null,
        context: Context? = null
    ) {
        val activeWallet = workspaceState.value.activeWallet()
        viewModelScope.launch {
            val res = repository.addTransaction(
                currentUserId,
                BusinessTransaction(
                    walletId = activeWallet?.id,
                    title = title,
                    txType = type.name,
                    category = category,
                    amount = amount,
                    status = status.name,
                    counterparty = counterparty,
                    notes = notes
                )
            )
            res.onSuccess {
                val cur = activeWallet?.currencySymbol ?: workspaceState.value.profile.currencySymbol
                _statusBanner.value = "Saved ${type.name.lowercase()} ($title · $cur${formatNum(amount)})"
                if (context != null && notificationsEnabled.value) {
                    val notifTitle = if (status == TxStatus.OVERDUE) "Overdue Invoice Alert" else "Ledger Entry Recorded"
                    FinNotificationHelper.showFinNotification(
                        context,
                        notifTitle,
                        "$title (${type.name}) · $cur${formatNum(amount)}${activeWallet?.let { " in ${it.name}" }.orEmpty()}",
                        id = (System.currentTimeMillis() % 100_000).toInt()
                    )
                }
            }.onFailure { err ->
                _statusBanner.value = "Saved offline; cloud sync pending (${err.localizedMessage ?: "offline"})"
            }
        }
    }

    fun markTransactionPaid(txId: String) {
        viewModelScope.launch {
            repository.updateTransactionStatus(currentUserId, txId, TxStatus.PAID)
                .onSuccess { _statusBanner.value = "Marked as paid" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Update failed" }
        }
    }

    fun addProduct(
        name: String,
        sku: String,
        category: String,
        supplier: String,
        warehouse: String,
        costPrice: Double,
        sellPrice: Double,
        stockQty: Long,
        lowStockThreshold: Long
    ) {
        viewModelScope.launch {
            repository.addProduct(
                currentUserId,
                InventoryProduct(
                    name = name,
                    sku = sku,
                    category = category,
                    supplier = supplier,
                    warehouse = warehouse,
                    costPrice = costPrice,
                    sellPrice = sellPrice,
                    stockQty = stockQty,
                    lowStockThreshold = lowStockThreshold
                )
            ).onSuccess {
                _statusBanner.value = "Product $name saved"
            }.onFailure {
                _statusBanner.value = "Saved offline; will sync when online"
            }
        }
    }

    fun adjustProductStock(productId: String, newQty: Long) {
        viewModelScope.launch {
            repository.adjustProductStock(currentUserId, productId, newQty)
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to adjust stock" }
        }
    }

    fun processPosCheckout(product: InventoryProduct, qty: Long, customerName: String?, context: Context) {
        if (qty <= 0 || qty > product.stockQty) {
            _statusBanner.value = "Insufficient stock for ${product.name}"
            return
        }
        val activeWallet = workspaceState.value.activeWallet()
        viewModelScope.launch {
            val newQty = product.stockQty - qty
            val total = product.sellPrice * qty
            repository.adjustProductStock(currentUserId, product.id, newQty)
            repository.addTransaction(
                currentUserId,
                BusinessTransaction(
                    walletId = activeWallet?.id,
                    title = "POS Sale: ${product.name} x$qty",
                    txType = TxType.INCOME.name,
                    category = "Point of Sale",
                    amount = total,
                    status = TxStatus.PAID.name,
                    counterparty = customerName?.takeIf { it.isNotBlank() } ?: "Walk-in"
                )
            )
            if (newQty <= product.lowStockThreshold) {
                val msg = "${product.name} dropped to $newQty units (threshold ${product.lowStockThreshold})."
                repository.addAlert(
                    currentUserId,
                    BusinessAlert(
                        title = "Low Stock Warning",
                        message = msg,
                        alertType = AlertType.LOW_STOCK.name,
                        readFlag = false
                    )
                )
                if (notificationsEnabled.value) {
                    FinNotificationHelper.showFinNotification(context, "Fin Low Stock Alert", msg)
                }
            }
            val cur = activeWallet?.currencySymbol ?: workspaceState.value.profile.currencySymbol
            _statusBanner.value = "POS sale recorded ($cur${formatNum(total)})"
        }
    }

    fun addCustomer(name: String, email: String, phone: String, notes: String?) {
        viewModelScope.launch {
            repository.addCustomer(
                currentUserId,
                CustomerRecord(
                    name = name,
                    email = email,
                    phone = phone,
                    loyaltyPoints = 25,
                    totalSpent = 0.0,
                    notes = notes
                )
            ).onSuccess { _statusBanner.value = "Customer $name added" }
        }
    }

    fun addEmployee(name: String, role: String, salary: Double, shift: String) {
        viewModelScope.launch {
            repository.addEmployee(
                currentUserId,
                EmployeeRecord(
                    name = name,
                    role = role,
                    salaryMonthly = salary,
                    shift = shift,
                    attendanceStatus = AttendanceStatus.PRESENT.name,
                    performanceScore = 90
                )
            ).onSuccess { _statusBanner.value = "Team member $name added" }
        }
    }

    fun updateAttendance(employeeId: String, status: AttendanceStatus) {
        viewModelScope.launch {
            repository.updateEmployeeAttendance(currentUserId, employeeId, status)
                .onSuccess { _statusBanner.value = "Attendance updated to ${status.name}" }
        }
    }

    fun markAlertRead(alertId: String) {
        viewModelScope.launch {
            repository.markAlertRead(currentUserId, alertId)
        }
    }

    fun canExportAndConsume(formatName: String, context: Context): Boolean {
        val state = workspaceState.value
        val tier = state.effectiveTier()
        val used = state.usageQuota.docExportsMonth
        if (tier.maxMonthlyDocExports != Int.MAX_VALUE && used >= tier.maxMonthlyDocExports) {
            _statusBanner.value = "Monthly document export limit reached ($used/${tier.maxMonthlyDocExports} on ${tier.displayName}). Upgrade via traxxiontech@gmail.com."
            return false
        }
        viewModelScope.launch {
            preferences.recordDocExportUsage(currentUserId)
            if (notificationsEnabled.value) {
                FinNotificationHelper.showFinNotification(
                    context,
                    "Document Exported ($formatName)",
                    "Export #${used + 1} this month for ${state.profile.businessName}."
                )
            }
        }
        return true
    }

    fun triggerFinBriefingNotification(context: Context) {
        val k = workspaceState.value.kpis
        val wallet = workspaceState.value.activeWallet()
        val cur = wallet?.currencySymbol ?: workspaceState.value.profile.currencySymbol
        val walletLabel = wallet?.let { "${it.name} (${it.closingCycleDays}d)" } ?: "Workspace"
        val msg = "$walletLabel · Health ${k.healthScore}/100 | Profit $cur${formatNum(k.netProfit)} | Low stock: ${k.lowStockCount}"
        FinNotificationHelper.showFinNotification(context, "Fin Real-Time Wallet Pulse", msg, id = 2002)
        viewModelScope.launch {
            repository.addAlert(
                currentUserId,
                BusinessAlert(
                    title = "Fin Market & Wallet Pulse",
                    message = msg,
                    alertType = AlertType.FIN_INSIGHT.name,
                    readFlag = false
                )
            )
            _statusBanner.value = "Real-time wallet notification sent"
        }
    }

    fun updateProfile(
        ownerName: String,
        businessName: String,
        industry: String,
        currency: String,
        taxRate: Double,
        monthlyGoal: Double
    ) {
        viewModelScope.launch {
            val currentExt = workspaceState.value.extendedProfile
            val updatedExt = currentExt.copy(
                ownerName = ownerName.trim(),
                businessName = businessName.trim().ifBlank { "My Business" },
                industry = industry.trim().ifBlank { currentExt.industry },
                currencySymbol = currency.trim().ifBlank { "$" },
                taxRatePercent = taxRate.coerceIn(0.0, 100.0),
                monthlyGoal = monthlyGoal.coerceAtLeast(100.0)
            )
            preferences.saveExtendedProfile(currentUserId, updatedExt, markSetupDone = true)
            repository.ensureProfile(
                userId = currentUserId,
                businessName = updatedExt.businessName,
                currencySymbol = updatedExt.currencySymbol,
                taxRatePercent = updatedExt.taxRatePercent,
                ownerName = updatedExt.ownerName,
                email = updatedExt.email,
                photoUrl = updatedExt.photoUrl,
                businessCategories = updatedExt.industry
            )
                .onSuccess { _statusBanner.value = "Workspace profile saved" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Saved locally" }
            supabaseMirror.upsertProfile(
                userId = currentUserId,
                ownerName = updatedExt.ownerName,
                businessName = updatedExt.businessName,
                industry = updatedExt.industry,
                currencySymbol = updatedExt.currencySymbol,
                taxRatePercent = updatedExt.taxRatePercent,
                monthlyGoal = updatedExt.monthlyGoal,
                subscriptionTier = updatedExt.effectiveTier().name,
                email = updatedExt.email,
                bearerToken = supabaseBearerTokenProvider()
            )
        }
    }

    fun restoreHistoryNow() {
        viewModelScope.launch(Dispatchers.IO) {
            restoreUserDataAndHistory(silent = false)
        }
    }

    private suspend fun restoreUserDataAndHistory(silent: Boolean) {
        if (_isRestoringHistory.value) return
        _isRestoringHistory.value = true
        try {
            val res = repository.restoreAllUserHistoryFromCloud(currentUserId)
            res.onSuccess { summary ->
                _lastRestoreSummary.value = summary
                val restoredProf = summary.restoredProfile
                if (restoredProf != null) {
                    val localExt = extendedProfileFlow.value
                    val localSetupDone = preferences.isProfileSetupDone(currentUserId).first()
                    val resolvedTier = resolveEffectiveTier(
                        safeEnumValueOf(restoredProf.subscriptionTier, localExt.effectiveTier()),
                        restoredProf.subscriptionExpiresAtMillis.takeIf { it > 0L } ?: localExt.subscriptionExpiresAtMillis
                    )
                    val merged = localExt.copy(
                        ownerName = restoredProf.ownerName.ifBlank { localExt.ownerName },
                        businessName = restoredProf.businessName.ifBlank { localExt.businessName },
                        industry = restoredProf.businessCategories.ifBlank { localExt.industry },
                        currencySymbol = restoredProf.currencySymbol.ifBlank { localExt.currencySymbol },
                        taxRatePercent = if (restoredProf.taxRatePercent > 0.0) restoredProf.taxRatePercent else localExt.taxRatePercent,
                        subscriptionTier = resolvedTier,
                        subscriptionExpiresAtMillis = restoredProf.subscriptionExpiresAtMillis.takeIf { it > 0L } ?: localExt.subscriptionExpiresAtMillis,
                        grantedByAdminEmail = restoredProf.grantedByAdminEmail.ifBlank { localExt.grantedByAdminEmail },
                        email = restoredProf.email.ifBlank { localExt.email },
                        photoUrl = restoredProf.photoUrl.ifBlank { localExt.photoUrl }
                    )
                    val shouldMarkDone = localSetupDone ||
                        summary.workspaces > 0 ||
                        summary.transactions > 0 ||
                        (restoredProf.businessName.isNotBlank() && restoredProf.businessName != "My Business")
                    preferences.saveExtendedProfile(currentUserId, merged, markSetupDone = shouldMarkDone)
                }
                if (!silent) {
                    _statusBanner.value = "Restored ${summary.workspaces} workspaces, ${summary.wallets} wallets, ${summary.transactions} ledger entries & ${summary.chatMessages} Fin AI messages."
                }
            }.onFailure {
                if (!silent) {
                    _statusBanner.value = "Cloud history unavailable right now; local offline data remains active."
                }
            }
        } finally {
            _isRestoringHistory.value = false
        }
    }

    fun buildFullHistoryJsonBackup(): String {
        val state = workspaceState.value
        val root = JSONObject()
        root.put("exportedAtMillis", System.currentTimeMillis())
        root.put("ownerName", state.extendedProfile.ownerName)
        root.put("businessName", state.profile.businessName)
        root.put("currencySymbol", state.profile.currencySymbol)
        root.put("subscriptionTier", state.effectiveTier().name)

        root.put("workspaces", JSONArray().apply {
            state.workspaces.forEach { ws ->
                put(JSONObject().apply {
                    put("id", ws.id)
                    put("name", ws.name)
                    put("kind", ws.workspaceKind)
                    put("categories", ws.categories)
                })
            }
        })
        root.put("wallets", JSONArray().apply {
            state.wallets.forEach { w ->
                put(JSONObject().apply {
                    put("id", w.id)
                    put("workspaceId", w.workspaceId)
                    put("name", w.name)
                    put("type", w.walletType)
                    put("countryCode", w.countryCode)
                    put("currencyCode", w.currencyCode)
                    put("openingCapital", w.openingCapital)
                    put("closingCycleDays", w.closingCycleDays)
                })
            }
        })
        root.put("transactions", JSONArray().apply {
            state.transactions.forEach { tx ->
                put(JSONObject().apply {
                    put("id", tx.id)
                    put("walletId", tx.walletId)
                    put("title", tx.title)
                    put("type", tx.txType)
                    put("category", tx.category)
                    put("amount", tx.amount)
                    put("status", tx.status)
                    put("counterparty", tx.counterparty)
                    put("notes", tx.notes)
                })
            }
        })
        root.put("products", JSONArray().apply {
            state.products.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("sku", p.sku)
                    put("category", p.category)
                    put("costPrice", p.costPrice)
                    put("sellPrice", p.sellPrice)
                    put("stockQty", p.stockQty)
                })
            }
        })
        root.put("customers", JSONArray().apply {
            state.customers.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("email", c.email)
                    put("phone", c.phone)
                    put("loyaltyPoints", c.loyaltyPoints)
                })
            }
        })
        root.put("chatMessages", JSONArray().apply {
            _chatMessages.value.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("isUser", m.isUser)
                    put("roleLabel", m.roleLabel)
                    put("text", m.text)
                })
            }
        })
        return root.toString(2)
    }

    fun syncNow() {
        viewModelScope.launch {
            val res = repository.syncPendingOfflineRecords(currentUserId)
            restoreUserDataAndHistory(silent = true)
            refreshSubscriptionGrantInternal()
            val health = supabaseMirror.checkHealth()
            res.onSuccess { count ->
                val note = health.getOrNull()?.let { " | $it" } ?: ""
                _statusBanner.value = "Synced $count items, restored history & checked subscription$note"
            }.onFailure {
                _statusBanner.value = "Offline mode: changes safely cached locally"
            }
        }
    }

    fun setThemePreference(pref: ThemePreference) {
        viewModelScope.launch { preferences.setThemePreference(pref) }
    }

    fun setBiometricLock(enabled: Boolean) {
        viewModelScope.launch { preferences.setBiometricLockEnabled(enabled) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setNotificationsEnabled(enabled) }
    }

    fun setLanguageAndCountry(languageCode: String, countryCode: String) {
        viewModelScope.launch {
            preferences.setLanguageAndCountry(languageCode, countryCode, markFirstLaunchDone = true)
        }
    }

    fun markTutorialSeen(seen: Boolean) {
        viewModelScope.launch { preferences.setTutorialSeen(seen) }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    companion object {
        private const val TAG = "PocketCeoVM"

        fun formatNum(value: Double): String =
            String.format(Locale.US, "%,.2f", value)
    }
}
