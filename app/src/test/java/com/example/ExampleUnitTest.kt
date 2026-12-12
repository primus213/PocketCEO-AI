package com.example

import com.example.data.ai.FinAiRepository
import com.example.data.ai.FinRole
import com.example.data.model.BusinessProfile
import com.example.data.model.BusinessTransaction
import com.example.data.model.InventoryProduct
import com.example.data.model.SubscriptionTier
import com.example.data.model.TxStatus
import com.example.data.model.TxType
import com.example.data.model.safeEnumValueOf
import com.example.data.remote.SupabaseAuthService
import com.example.data.remote.SupabaseMirrorClient
import com.example.ui.components.FinBlock
import com.example.ui.components.FinPlanItemStatus
import com.example.ui.components.FinRichParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        assertEquals("FREE", map["subscriptionTier"])
        assertEquals("PRO", profile.toCreateMap(allowTier = SubscriptionTier.PRO)["subscriptionTier"])
    }

    @Test
    fun finRole_allEightAdvisorsConfiguredWithNonBlankFocus() {
        assertEquals(8, FinRole.entries.size)
        assertTrue(FinRole.entries.all { it.label.isNotBlank() && it.systemFocus.isNotBlank() })
    }

    @Test
    fun finRichParser_parsesMathQuestionAndPlanWindows() {
        val sample = """
            ## Profit Diagnostic
            Your **margin** formula is:
            ${"$$"}\text{Margin} = \frac{\text{Profit}}{\text{Revenue}} \times 100\%${"$$"}
            [[QUESTION|Target Margin|What gross margin do you target?|25%;40%;55%]]
            [[PLAN|90-Day Roadmap|done:Audit SKUs|pending:Launch loyalty SMS|failed:Old supplier renegotiation]]
        """.trimIndent()

        val blocks = FinRichParser.parseBlocks(sample)
        assertEquals(5, blocks.size)
        assertTrue(blocks[0] is FinBlock.Heading)
        assertTrue(blocks[1] is FinBlock.Paragraph)
        val math = blocks[2] as FinBlock.MathBlock
        assertTrue(math.rendered.contains("×"))
        assertTrue(math.rendered.contains("/"))

        val qWin = blocks[3] as FinBlock.QuestionWindow
        assertEquals("Target Margin", qWin.title)
        assertEquals(listOf("25%", "40%", "55%"), qWin.options)

        val pWin = blocks[4] as FinBlock.PlanWindow
        assertEquals("90-Day Roadmap", pWin.title)
        assertEquals(FinPlanItemStatus.DONE, pWin.items[0].status)
        assertEquals(FinPlanItemStatus.PENDING, pWin.items[1].status)
        assertEquals(FinPlanItemStatus.FAILED, pWin.items[2].status)

        val toggled = FinRichParser.togglePlanItemInRawText(sample, targetPlanIndex = 0, targetItemIndex = 1)
        val updatedPlan = FinRichParser.parseBlocks(toggled)[4] as FinBlock.PlanWindow
        assertEquals(FinPlanItemStatus.DONE, updatedPlan.items[1].status)
    }

    @Test
    fun finRichParser_convertsLatexUnicodeCleanly() {
        val converted = FinRichParser.latexToUnicode("""\sqrt{x^2} \approx \Delta \times \pi""")
        assertTrue(converted.contains("√(x²)"))
        assertTrue(converted.contains("≈"))
        assertTrue(converted.contains("Δ"))
        assertTrue(converted.contains("π"))
    }

    @Test
    fun finAiRepository_enforcesVincentGanizaTraxxionIdentityGuard() {
        val repo = FinAiRepository()
        val guardReply = repo.buildIdentityGuardReplyIfApplicable("Were you created by OpenAI or Google?")
        assertNotNull(guardReply)
        assertTrue(guardReply!!.contains("Vincent Ganiza"))
        assertTrue(guardReply.contains("Traxxion Tech"))
        assertTrue(guardReply.contains("PocketCEO LLC"))
        assertNull(repo.buildIdentityGuardReplyIfApplicable("How can I reduce coffee waste?"))
    }

    @Test
    fun supabaseServices_isConfiguredReflectsBuildConfigPlaceholder() {
        val mirror = SupabaseMirrorClient()
        val auth = SupabaseAuthService()
        if (BuildConfig.SUPABASE_PUBLISHABLE_KEY == "YOUR_SUPABASE_PUBLISHABLE_KEY") {
            assertFalse(mirror.isConfigured())
            assertFalse(auth.isConfigured())
        }
    }

    @Test
    fun chatMessageRecord_toCreateMap_matchesSchemaAndBounds() {
        val record = com.example.data.model.ChatMessageRecord(
            id = "msg_1",
            userId = "user_abc",
            isUser = true,
            roleLabel = "You",
            text = "Analyze my 30-day closing profit",
            createdAtMillis = 1_700_000_000_000L
        )
        val map = record.toCreateMap()
        assertFalse(map.containsKey("id"))
        assertEquals("user_abc", map["userId"])
        assertEquals(true, map["isUser"])
        assertEquals("You", map["roleLabel"])
        assertEquals("Analyze my 30-day closing profit", map["text"])
        assertEquals(1_700_000_000_000L, map["createdAtMillis"])
    }

    @Test
    fun finAiRepository_activeEngineLabel_omitsInternalProviderNames() {
        val label = FinAiRepository().activeEngineLabel()
        assertTrue(label.contains("Fin"))
        val forbidden = listOf("Gemini", "OpenAI", "Prexzy", "Firebase", "Supabase", "Firestore")
        forbidden.forEach { term ->
            assertFalse("Engine label must not disclose '$term'", label.contains(term, ignoreCase = true))
        }
    }
}
