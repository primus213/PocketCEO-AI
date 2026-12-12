package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val SUPER_ADMIN_EMAIL = "traxxiontech@gmail.com"
const val MONTHLY_MILLIS = 30L * 24L * 60L * 60L * 1000L
const val YEARLY_MILLIS = 365L * 24L * 60L * 60L * 1000L

enum class BillingCycle(val label: String, val durationMillis: Long) {
    MONTHLY("Monthly (30 days)", MONTHLY_MILLIS),
    YEARLY("Yearly (365 days)", YEARLY_MILLIS)
}

enum class SubscriptionTier(
    val displayName: String,
    val monthlyPriceUsd: Double?,
    val yearlyPriceUsd: Double?,
    val maxWorkspaces: Int,
    val maxAiDailyChats: Int,
    val maxAiMonthlyChats: Int,
    val maxMonthlyDocExports: Int,
    val summaryText: String
) {
    FREE(
        displayName = "Free",
        monthlyPriceUsd = 0.0,
        yearlyPriceUsd = 0.0,
        maxWorkspaces = 1,
        maxAiDailyChats = 3,
        maxAiMonthlyChats = 18,
        maxMonthlyDocExports = 3,
        summaryText = "1 workspace · 3 AI chats/day · 18/mo · 3 doc exports/mo"
    ),
    STANDARD(
        displayName = "Standard",
        monthlyPriceUsd = 5.0,
        yearlyPriceUsd = 58.0, // Save 2%
        maxWorkspaces = 2,
        maxAiDailyChats = 5,
        maxAiMonthlyChats = 35,
        maxMonthlyDocExports = 9,
        summaryText = "$5/mo or $58/yr (Save 2%) · 2 workspaces · 5 AI/day · 35/mo · 9 exports/mo"
    ),
    PRO(
        displayName = "Pro",
        monthlyPriceUsd = 15.0,
        yearlyPriceUsd = 180.0, // 15 * 12
        maxWorkspaces = 5,
        maxAiDailyChats = 10,
        maxAiMonthlyChats = 65,
        maxMonthlyDocExports = 18,
        summaryText = "$15/mo or $180/yr · 5 workspaces · 10 AI/day · 65/mo · 18 exports/mo"
    ),
    PREMIUM(
        displayName = "Premium",
        monthlyPriceUsd = 25.0,
        yearlyPriceUsd = 300.0, // 25 * 12
        maxWorkspaces = 10,
        maxAiDailyChats = 20,
        maxAiMonthlyChats = 150,
        maxMonthlyDocExports = 28,
        summaryText = "$25/mo or $300/yr · 10 workspaces · 20 AI/day · 150/mo · 28 exports/mo"
    ),
    ENTERPRISE(
        displayName = "Enterprise",
        monthlyPriceUsd = null,
        yearlyPriceUsd = null,
        maxWorkspaces = Int.MAX_VALUE,
        maxAiDailyChats = Int.MAX_VALUE,
        maxAiMonthlyChats = Int.MAX_VALUE,
        maxMonthlyDocExports = Int.MAX_VALUE,
        summaryText = "Custom pricing · Unlimited AI chats · Unlimited workspaces · 50+ doc exports"
    );

    fun isUnlimitedAi(): Boolean = maxAiDailyChats == Int.MAX_VALUE
}

enum class WorkspaceKind(val label: String) {
    DOMESTIC("Domestic"),
    BUSINESS("Business"),
    CUSTOM("Custom")
}

enum class WalletType(val label: String) {
    BUSINESS("Business Wallet"),
    CHURCH("Church"),
    HOSPITAL("Hospital"),
    PERSONAL("Personal"),
    HEALTH("Health"),
    FAMILY("Family"),
    SAVINGS("Savings"),
    COMMUNITY("Community"),
    COMPANY("Company")
}

enum class TodoStatus { PENDING, SUCCESS, FAILED }

enum class TxType { INCOME, EXPENSE, INVOICE, QUOTATION, BUDGET, LOAN }
enum class TxStatus { PAID, PENDING, OVERDUE, DRAFT }
enum class AttendanceStatus { PRESENT, REMOTE, LEAVE, ABSENT }
enum class AlertType { LOW_STOCK, INVOICE_DUE, TAX_DEADLINE, FIN_INSIGHT, ACTIVITY_LOG }

inline fun <reified T : Enum<T>> safeEnumValueOf(raw: String?, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == raw } ?: fallback

fun resolveEffectiveTier(
    storedTier: SubscriptionTier,
    expiresAtMillis: Long,
    nowMillis: Long = System.currentTimeMillis()
): SubscriptionTier {
    if (storedTier == SubscriptionTier.FREE) return SubscriptionTier.FREE
    if (expiresAtMillis > 0L && nowMillis > expiresAtMillis) {
        return SubscriptionTier.FREE // Total depreciation once monthly/yearly term expires
    }
    return storedTier
}

data class UsageQuotaSnapshot(
    val aiChatsToday: Int = 0,
    val aiTodayKey: String = "",
    val aiChatsMonth: Int = 0,
    val aiMonthKey: String = "",
    val docExportsMonth: Int = 0,
    val exportsMonthKey: String = ""
)

@Keep
@IgnoreExtraProperties
data class SubscriptionGrant(
    @DocumentId val id: String = "",
    val email: String = "",
    val userId: String = "",
    val tier: String = SubscriptionTier.FREE.name,
    val billingCycle: String = BillingCycle.MONTHLY.name,
    val startsAtMillis: Long = 0L,
    val expiresAtMillis: Long = 0L,
    val grantedBy: String = SUPER_ADMIN_EMAIL
) {
    fun effectiveTier(nowMillis: Long = System.currentTimeMillis()): SubscriptionTier =
        resolveEffectiveTier(safeEnumValueOf(tier, SubscriptionTier.FREE), expiresAtMillis, nowMillis)

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        safeEnumValueOf(tier, SubscriptionTier.FREE) != SubscriptionTier.FREE &&
            expiresAtMillis > 0L && nowMillis > expiresAtMillis
}

@Keep
@IgnoreExtraProperties
data class WorkspaceRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "Domestic",
    val workspaceKind: String = WorkspaceKind.DOMESTIC.name,
    val categories: String = "",
    val maxWallets: Int = 2,
    val createdAtMillis: Long = System.currentTimeMillis(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun kindEnum(): WorkspaceKind = safeEnumValueOf(workspaceKind, WorkspaceKind.DOMESTIC)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "name" to name.trim().take(80).ifBlank { "Workspace" },
        "workspaceKind" to kindEnum().name,
        "categories" to categories.trim().take(300),
        "maxWallets" to maxWallets.coerceIn(1, 20),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class WalletAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workspaceId: String = "",
    val name: String = "",
    val walletType: String = WalletType.BUSINESS.name,
    val countryCode: String = "US",
    val countryName: String = "United States",
    val currencyCode: String = "USD",
    val currencySymbol: String = "$",
    val openingCapital: Double = 0.0,
    val openingIncome: Double = 0.0,
    val openingExpenses: Double = 0.0,
    val targetReserve: Double = 0.0,
    val closingCycleDays: Int = 30,
    val cycleStartMillis: Long = System.currentTimeMillis(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun typeEnum(): WalletType = safeEnumValueOf(walletType, WalletType.BUSINESS)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "workspaceId" to workspaceId,
        "name" to name.trim().take(80).ifBlank { "Wallet" },
        "walletType" to typeEnum().name,
        "countryCode" to countryCode.trim().take(8).ifBlank { "US" },
        "countryName" to countryName.trim().take(100).ifBlank { "United States" },
        "currencyCode" to currencyCode.trim().take(8).ifBlank { "USD" },
        "currencySymbol" to currencySymbol.trim().take(10).ifBlank { "$" },
        "openingCapital" to openingCapital.coerceIn(0.0, 1_000_000_000.0),
        "openingIncome" to openingIncome.coerceIn(0.0, 1_000_000_000.0),
        "openingExpenses" to openingExpenses.coerceIn(0.0, 1_000_000_000.0),
        "targetReserve" to targetReserve.coerceIn(0.0, 1_000_000_000.0),
        "closingCycleDays" to closingCycleDays.coerceIn(1, 90),
        "cycleStartMillis" to cycleStartMillis.coerceAtLeast(0L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class WalletTodoItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workspaceId: String = "",
    val walletId: String = "",
    val weekNumber: Int = 1,
    val title: String = "",
    val suggestion: String = "",
    val category: String = "Finance",
    val status: String = TodoStatus.PENDING.name,
    val createdAtMillis: Long = System.currentTimeMillis(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): TodoStatus = safeEnumValueOf(status, TodoStatus.PENDING)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "workspaceId" to workspaceId,
        "walletId" to walletId,
        "weekNumber" to weekNumber.coerceIn(1, 520),
        "title" to title.trim().take(160).ifBlank { "Weekly Action" },
        "suggestion" to suggestion.trim().take(500),
        "category" to category.trim().take(60).ifBlank { "Finance" },
        "status" to statusEnum().name,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class BusinessProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ownerName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val businessName: String = "My Business",
    val businessCategories: String = "",
    val currencySymbol: String = "$",
    val taxRatePercent: Double = 15.0,
    val subscriptionTier: String = SubscriptionTier.FREE.name,
    val subscriptionBillingCycle: String = BillingCycle.MONTHLY.name,
    val subscriptionExpiresAtMillis: Long = 0L,
    val grantedByAdminEmail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun tierEnum(): SubscriptionTier = resolveEffectiveTier(
        safeEnumValueOf(subscriptionTier, SubscriptionTier.FREE),
        subscriptionExpiresAtMillis
    )

    fun toCreateMap(allowTier: SubscriptionTier = SubscriptionTier.FREE): Map<String, Any> = mapOf(
        "userId" to userId,
        "ownerName" to ownerName.trim().take(100),
        "email" to email.trim().take(140),
        "photoUrl" to photoUrl.trim().take(500),
        "businessName" to businessName.trim().take(80).ifBlank { "My Business" },
        "businessCategories" to businessCategories.trim().take(400),
        "currencySymbol" to currencySymbol.trim().take(8).ifBlank { "$" },
        "taxRatePercent" to taxRatePercent.coerceIn(0.0, 100.0),
        "subscriptionTier" to allowTier.name,
        "subscriptionBillingCycle" to safeEnumValueOf(subscriptionBillingCycle, BillingCycle.MONTHLY).name,
        "subscriptionExpiresAtMillis" to subscriptionExpiresAtMillis.coerceAtLeast(0L),
        "grantedByAdminEmail" to grantedByAdminEmail.trim().take(140),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class BusinessTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val walletId: String? = null,
    val title: String = "",
    val txType: String = TxType.INCOME.name,
    val category: String = "General",
    val amount: Double = 0.0,
    val status: String = TxStatus.PAID.name,
    val counterparty: String? = null,
    val notes: String? = null,
    val dueDateMillis: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun typeEnum(): TxType = safeEnumValueOf(txType, TxType.INCOME)
    fun statusEnum(): TxStatus = safeEnumValueOf(status, TxStatus.PAID)

    fun toCreateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to userId,
            "walletId" to walletId?.trim()?.take(128)?.takeIf { it.isNotEmpty() },
            "title" to title.trim().take(120).ifBlank { "Untitled Entry" },
            "txType" to typeEnum().name,
            "category" to category.trim().take(60).ifBlank { "General" },
            "amount" to amount.coerceIn(0.0, 1_000_000_000.0),
            "status" to statusEnum().name,
            "counterparty" to counterparty?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
            "notes" to notes?.trim()?.take(400)?.takeIf { it.isNotEmpty() },
            "dueDateMillis" to dueDateMillis?.takeIf { it >= 0L },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class InventoryProduct(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val sku: String = "",
    val category: String = "General",
    val supplier: String = "",
    val warehouse: String = "Main",
    val costPrice: Double = 0.0,
    val sellPrice: Double = 0.0,
    val stockQty: Long = 0L,
    val lowStockThreshold: Long = 5L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isLowStock(): Boolean = stockQty <= lowStockThreshold
    fun marginPercent(): Double =
        if (sellPrice > 0.0) ((sellPrice - costPrice) / sellPrice) * 100.0 else 0.0

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "name" to name.trim().take(100).ifBlank { "Unnamed Product" },
        "sku" to sku.trim().take(50).ifBlank { "SKU-001" },
        "category" to category.trim().take(60).ifBlank { "General" },
        "supplier" to supplier.trim().take(100),
        "warehouse" to warehouse.trim().take(80).ifBlank { "Main" },
        "costPrice" to costPrice.coerceIn(0.0, 1_000_000_000.0),
        "sellPrice" to sellPrice.coerceIn(0.0, 1_000_000_000.0),
        "stockQty" to stockQty.coerceIn(0L, 10_000_000L),
        "lowStockThreshold" to lowStockThreshold.coerceIn(0L, 1_000_000L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class CustomerRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val loyaltyPoints: Long = 0L,
    val totalSpent: Double = 0.0,
    val notes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to userId,
            "name" to name.trim().take(100).ifBlank { "Customer" },
            "email" to email.trim().take(120),
            "phone" to phone.trim().take(40),
            "loyaltyPoints" to loyaltyPoints.coerceIn(0L, 10_000_000L),
            "totalSpent" to totalSpent.coerceIn(0.0, 1_000_000_000.0),
            "notes" to notes?.trim()?.take(400)?.takeIf { it.isNotEmpty() },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class EmployeeRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val role: String = "",
    val salaryMonthly: Double = 0.0,
    val shift: String = "09:00 - 17:00",
    val attendanceStatus: String = AttendanceStatus.PRESENT.name,
    val performanceScore: Long = 85L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun attendanceEnum(): AttendanceStatus =
        safeEnumValueOf(attendanceStatus, AttendanceStatus.PRESENT)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "name" to name.trim().take(100).ifBlank { "Team Member" },
        "role" to role.trim().take(80).ifBlank { "Associate" },
        "salaryMonthly" to salaryMonthly.coerceIn(0.0, 100_000_000.0),
        "shift" to shift.trim().take(60).ifBlank { "09:00 - 17:00" },
        "attendanceStatus" to attendanceEnum().name,
        "performanceScore" to performanceScore.coerceIn(0L, 100L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class BusinessAlert(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val alertType: String = AlertType.FIN_INSIGHT.name,
    val readFlag: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun alertTypeEnum(): AlertType = safeEnumValueOf(alertType, AlertType.FIN_INSIGHT)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "title" to title.trim().take(120).ifBlank { "Alert" },
        "message" to message.trim().take(500).ifBlank { "Update available" },
        "alertType" to alertTypeEnum().name,
        "readFlag" to readFlag,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class ChatMessageRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val isUser: Boolean = false,
    val roleLabel: String = "Fin",
    val text: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "isUser" to isUser,
        "roleLabel" to roleLabel.trim().take(80).ifBlank { if (isUser) "You" else "Fin" },
        "text" to text.trim().take(15_000).ifBlank { "..." },
        "createdAtMillis" to createdAtMillis.coerceAtLeast(0L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
