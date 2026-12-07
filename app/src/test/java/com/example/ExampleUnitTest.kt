package com.example

import com.example.data.ai.FinRole
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessTransaction
import com.example.data.model.InventoryProduct
import com.example.data.model.SubscriptionTier
import com.example.data.model.TxStatus
import com.example.data.model.TxType
import com.example.data.model.safeEnumValueOf
import com.example.data.remote.SupabaseMirrorClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun transaction_toCreateMap_excludesIdAndNulls() {
        val tx = BusinessTransaction(
            id = "doc_123",
            userId = "user_abc",
            title = "Coffee Order",
            txType = TxType.INVOICE.name,
            category = "Wholesale",
            amount = 450.0,
            status = TxStatus.PENDING.name,
            counterparty = null,
            notes = "  "
        )
        val map = tx.toCreateMap()
        assertFalse("Map must not include @DocumentId key 'id'", map.containsKey("id"))
        assertFalse("Map must omit null optional fields", map.containsKey("counterparty"))
        assertFalse("Map must omit blank notes", map.containsKey("notes"))
        assertEquals("user_abc", map["userId"])
        assertEquals(450.0, map["amount"])
    }

    @Test
    fun inventoryProduct_marginAndLowStock_calculations() {
        val product = InventoryProduct(
            name = "Arabica 1kg",
            costPrice = 10.0,
            sellPrice = 25.0,
            stockQty = 4L,
            lowStockThreshold = 5L
        )
        assertTrue(product.isLowStock())
        assertEquals(60.0, product.marginPercent(), 0.01)
    }

    @Test
    fun safeEnumValueOf_fallsBackGracefullyOnUnknownValue() {
        assertEquals(TxType.INCOME, safeEnumValueOf("UNKNOWN_TYPE", TxType.INCOME))
        assertEquals(TxType.EXPENSE, safeEnumValueOf("EXPENSE", TxType.INCOME))
    }

    @Test
    fun businessProfile_toCreateMap_clampsTaxRateAndDefaults() {
        val profile = BusinessProfile(
            userId = "u1",
            businessName = "   ",
            currencySymbol = "",
            taxRatePercent = 140.0,
            subscriptionTier = SubscriptionTier.PRO.name
        )
        val map = profile.toCreateMap()
        assertEquals("My Business", map["businessName"])
        assertEquals("$", map["currencySymbol"])
        assertEquals(100.0, map["taxRatePercent"])
        assertEquals("PRO", map["subscriptionTier"])
    }

    @Test
    fun finRole_allSixAdvisorsConfiguredWithNonBlankFocus() {
        assertEquals(6, FinRole.entries.size)
        assertTrue(FinRole.entries.all { it.label.isNotBlank() && it.systemFocus.isNotBlank() })
    }

    @Test
    fun supabaseMirrorClient_isConfiguredReflectsBuildConfigPlaceholder() {
        val client = SupabaseMirrorClient()
        // Without a real key in .env, placeholder key must evaluate as unconfigured
        if (BuildConfig.SUPABASE_PUBLISHABLE_KEY == "YOUR_SUPABASE_PUBLISHABLE_KEY") {
            assertFalse(client.isConfigured())
        }
    }
}
