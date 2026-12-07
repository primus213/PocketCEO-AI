package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SubscriptionTier { FREE, PRO, BUSINESS, ENTERPRISE }
enum class TxType { INCOME, EXPENSE, INVOICE, QUOTATION, BUDGET, LOAN }
enum class TxStatus { PAID, PENDING, OVERDUE, DRAFT }
enum class AttendanceStatus { PRESENT, REMOTE, LEAVE, ABSENT }
enum class AlertType { LOW_STOCK, INVOICE_DUE, TAX_DEADLINE, FIN_INSIGHT, ACTIVITY_LOG }

inline fun <reified T : Enum<T>> safeEnumValueOf(raw: String?, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == raw } ?: fallback

@Keep
@IgnoreExtraProperties
data class BusinessProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val businessName: String = "My Business",
    val currencySymbol: String = "$",
    val taxRatePercent: Double = 15.0,
    val subscriptionTier: String = SubscriptionTier.FREE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun tierEnum(): SubscriptionTier = safeEnumValueOf(subscriptionTier, SubscriptionTier.FREE)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "businessName" to businessName.take(80).ifBlank { "My Business" },
        "currencySymbol" to currencySymbol.take(6).ifBlank { "$" },
        "taxRatePercent" to taxRatePercent.coerceIn(0.0, 100.0),
        "subscriptionTier" to tierEnum().name,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class BusinessTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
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
