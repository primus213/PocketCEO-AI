package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.ExtractedReceipt
import com.example.data.ai.FinActionPlan
import com.example.data.ai.FinAiRepository
import com.example.data.ai.FinRole
import com.example.data.local.PreferencesManager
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
import com.example.data.remote.SupabaseMirrorClient
import com.example.data.repository.BusinessRepository
import com.example.security.FinNotificationHelper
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    val avgEmployeePerformance: Int = 0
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

data class WorkspaceUiState(
    val profile: BusinessProfile = BusinessProfile(),
    val transactions: List<BusinessTransaction> = emptyList(),
    val products: List<InventoryProduct> = emptyList(),
    val customers: List<CustomerRecord> = emptyList(),
    val employees: List<EmployeeRecord> = emptyList(),
    val alerts: List<BusinessAlert> = emptyList(),
    val kpis: DashboardKpis = DashboardKpis(),
    val syncError: String? = null,
    val statusBanner: String? = null
)

class PocketCeoViewModel(
    private val repository: BusinessRepository,
    private val aiRepository: FinAiRepository,
    private val preferences: PreferencesManager,
    private val supabaseMirror: SupabaseMirrorClient,
    private val currentUserId: String
) : ViewModel() {

    private val _statusBanner = MutableStateFlow<String?>(null)
    private val _syncError = MutableStateFlow<String?>(null)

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
            emit(BusinessProfile(userId = currentUserId))
        }

    val workspaceState: StateFlow<WorkspaceUiState> = combine(
        combine(profileFlow, transactionsFlow, productsFlow) { p, t, pr -> Triple(p, t, pr) },
        combine(customersFlow, employeesFlow, alertsFlow) { c, e, a -> Triple(c, e, a) },
        _syncError,
        _statusBanner
    ) { left, right, err, banner ->
        val profile = left.first ?: BusinessProfile(userId = currentUserId)
        val txs = left.second
        val products = left.third
        val customers = right.first
        val employees = right.second
        val alerts = right.third
        WorkspaceUiState(
            profile = profile,
            transactions = txs,
            products = products,
            customers = customers,
            employees = employees,
            alerts = alerts,
            kpis = computeKpis(txs, products, customers, employees),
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

    val onboardingSeen: StateFlow<Boolean> = preferences.onboardingSeen
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    // Fin AI States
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

    private val chatHistory = mutableListOf<Content>()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repository.syncPendingOfflineRecords(currentUserId)
        }
    }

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
        employees: List<EmployeeRecord>
    ): DashboardKpis {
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

        txs.forEach { tx ->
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

        val netProfit = paidIncome - expenses
        val cashFlow = netProfit - (outstanding * 0.15)
        val inventoryValue = products.sumOf { it.costPrice * it.stockQty }
        val lowStockCount = products.count { it.isLowStock() }
        val avgPerf = if (employees.isNotEmpty()) {
            employees.map { it.performanceScore.toInt() }.average().toInt()
        } else 0

        val marginBonus = if (paidIncome > 0.0) ((netProfit / paidIncome) * 40.0).toInt().coerceIn(-20, 30) else 0
        val stockPenalty = (lowStockCount * 4).coerceAtMost(20)
        val overduePenalty = if (outstanding > paidIncome && paidIncome > 0) 10 else 0
        val score = (65 + marginBonus - stockPenalty - overduePenalty).coerceIn(18, 99)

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
            avgEmployeePerformance = avgPerf
        )
    }

    private fun buildLiveContextPrompt(): String {
        val s = workspaceState.value
        val cur = s.profile.currencySymbol
        val k = s.kpis
        val topProducts = s.products.sortedByDescending { it.sellPrice - it.costPrice }.take(4)
            .joinToString("; ") { "${it.name} (qty ${it.stockQty}, cost $cur${it.costPrice}, sell $cur${it.sellPrice})" }
        val lowStock = s.products.filter { it.isLowStock() }
            .joinToString(", ") { "${it.name} (${it.stockQty} left)" }
        return """
            Business: ${s.profile.businessName} | Currency: $cur | Tax Rate: ${s.profile.taxRatePercent}%
            Revenue Today: $cur${formatNum(k.revenueToday)} | Weekly: $cur${formatNum(k.weeklyRevenue)} | Total Revenue: $cur${formatNum(k.annualRevenue)}
            Expenses: $cur${formatNum(k.totalExpenses)} | Net Profit: $cur${formatNum(k.netProfit)} | Cash Flow: $cur${formatNum(k.cashFlow)}
            Outstanding Invoices: $cur${formatNum(k.outstandingInvoices)} | Inventory Value: $cur${formatNum(k.inventoryValue)}
            Health Score: ${k.healthScore}/100 | Customers: ${k.customerCount} | Staff: ${s.employees.size} (Avg Perf ${k.avgEmployeePerformance}%)
            Top Products: ${topProducts.ifBlank { "None recorded yet" }}
            Low Stock Items: ${lowStock.ifBlank { "None" }}
        """.trimIndent()
    }

    fun selectFinRole(role: FinRole) {
        _selectedFinRole.value = role
    }

    fun askFin(question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank() || _isAiStreaming.value) return
        _aiChatError.value = null
        _isAiStreaming.value = true
        _streamingReply.value = ""

        val role = _selectedFinRole.value
        val userMsg = FinChatMessage(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            roleLabel = "You",
            text = trimmed
        )
        _chatMessages.update { it + userMsg }

        viewModelScope.launch {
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
                    chatHistory.add(content("user") { text(trimmed) })
                    chatHistory.add(content("model") { text(finalReply) })
                    _chatMessages.update {
                        it + FinChatMessage(
                            id = "f_${System.currentTimeMillis()}",
                            isUser = false,
                            roleLabel = "Fin (${role.label})",
                            text = finalReply
                        )
                    }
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
        viewModelScope.launch {
            val res = repository.addTransaction(
                currentUserId,
                BusinessTransaction(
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
                _statusBanner.value = "Saved ${type.name.lowercase()} ($title)"
                if (status == TxStatus.OVERDUE && context != null && notificationsEnabled.value) {
                    FinNotificationHelper.showFinNotification(
                        context,
                        "Overdue Invoice Alert",
                        "$title for $amount needs follow-up."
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
        viewModelScope.launch {
            val newQty = product.stockQty - qty
            val total = product.sellPrice * qty
            repository.adjustProductStock(currentUserId, product.id, newQty)
            repository.addTransaction(
                currentUserId,
                BusinessTransaction(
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
            _statusBanner.value = "POS sale recorded (${workspaceState.value.profile.currencySymbol}${formatNum(total)})"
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

    fun triggerFinBriefingNotification(context: Context) {
        val k = workspaceState.value.kpis
        val cur = workspaceState.value.profile.currencySymbol
        val msg = "Health ${k.healthScore}/100 | Profit $cur${formatNum(k.netProfit)} | Low stock: ${k.lowStockCount} items."
        FinNotificationHelper.showFinNotification(context, "Fin Daily Business Pulse", msg, id = 2002)
        viewModelScope.launch {
            repository.addAlert(
                currentUserId,
                BusinessAlert(
                    title = "Fin Market & Pulse Update",
                    message = msg,
                    alertType = AlertType.FIN_INSIGHT.name,
                    readFlag = false
                )
            )
            _statusBanner.value = "Fin sent a local business notification"
        }
    }

    fun updateProfile(businessName: String, currency: String, taxRate: Double, tier: SubscriptionTier) {
        viewModelScope.launch {
            repository.ensureProfile(currentUserId, businessName, currency, taxRate, tier)
                .onSuccess { _statusBanner.value = "Workspace profile saved" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save profile" }
        }
    }

    fun loadStarterWorkspace() {
        viewModelScope.launch {
            repository.seedStarterWorkspace(currentUserId)
                .onSuccess {
                    preferences.setOnboardingSeen(true)
                    _statusBanner.value = "Starter business workspace loaded"
                }
                .onFailure {
                    _statusBanner.value = it.localizedMessage ?: "Failed to load starter workspace"
                }
        }
    }

    fun dismissOnboarding() {
        viewModelScope.launch { preferences.setOnboardingSeen(true) }
    }

    fun syncNow() {
        viewModelScope.launch {
            val res = repository.syncPendingOfflineRecords(currentUserId)
            val supa = supabaseMirror.checkHealth()
            res.onSuccess { count ->
                val supaNote = supa.getOrNull()?.let { " | $it" } ?: ""
                _statusBanner.value = "Synced $count pending local items$supaNote"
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

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    companion object {
        private const val TAG = "PocketCeoVM"

        fun formatNum(value: Double): String =
            String.format(Locale.US, "%,.2f", value)
    }
}
