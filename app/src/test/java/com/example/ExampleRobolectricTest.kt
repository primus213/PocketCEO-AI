package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.BusinessTransaction
import com.example.data.model.TxStatus
import com.example.data.model.TxType
import com.example.security.CrashDiagnosticLogger
import com.example.security.CsvExportHelper
import com.example.security.LogSeverity
import com.example.security.isFirebaseAvailable
import com.example.security.safeFirebaseAuth
import com.example.security.safeFirebaseFirestore
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  private fun sampleTransactions() = listOf(
    BusinessTransaction(
      id = "tx1",
      userId = "u1",
      title = "Espresso Bar Sales",
      txType = TxType.INCOME.name,
      category = "Retail",
      amount = 420.50,
      status = TxStatus.PAID.name,
      counterparty = "Walk-in"
    ),
    BusinessTransaction(
      id = "tx2",
      userId = "u1",
      title = "Wholesale Roast Invoice #10",
      txType = TxType.INVOICE.name,
      category = "Wholesale",
      amount = 1250.00,
      status = TxStatus.PENDING.name,
      counterparty = "Savanna Bistro"
    )
  )

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("PocketCEO AI", appName)
  }

  @Test
  fun `csv and excel export files include header and transactions`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val txs = sampleTransactions()

    val csvFile = CsvExportHelper.buildCsvFile(context, "Traxxion Hub", txs)
    assertTrue(csvFile.exists())
    val csvText = csvFile.readText()
    assertTrue(csvText.contains("Business,Title,Type,Category,Amount,Status,Counterparty,Notes"))
    assertTrue(csvText.contains("Espresso Bar Sales"))

    val excelFile = CsvExportHelper.buildExcelFile(context, "Traxxion Hub", txs)
    assertTrue(excelFile.exists())
    val excelText = excelFile.readText()
    assertTrue(excelText.contains("Wholesale Roast Invoice #10"))
  }

  @Test
  fun `pdf report export builds valid non-empty pdf file`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pdfFile = CsvExportHelper.buildPdfReportFile(
      context = context,
      businessName = "Traxxion Hub",
      currencySymbol = "$",
      taxRatePercent = 15.0,
      transactions = sampleTransactions()
    )
    assertTrue(pdfFile.exists())
    val bytes = pdfFile.readBytes()
    assertTrue("PDF should be non-empty", bytes.size > 100)
    val header = String(bytes.copyOfRange(0, 5), Charsets.US_ASCII)
    assertEquals("%PDF-", header)
  }

  @Test
  fun `crash logger persists symbolized stacktrace and reloads on next launch`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    CrashDiagnosticLogger.clearAllLogs()
    CrashDiagnosticLogger.install(context)

    val simulatedException = IllegalStateException("Simulated CI startup check")
    CrashDiagnosticLogger.recordUncaughtCrash(context, Thread.currentThread(), simulatedException)
    CrashDiagnosticLogger.recordError("StartupCheck", "Recorded non-fatal warning", simulatedException)

    val report = CrashDiagnosticLogger.buildDiagnosticText(context)
    assertTrue(report.contains("Simulated CI startup check"))
    assertTrue(report.contains("ExampleRobolectricTest"))
    assertTrue(CrashDiagnosticLogger.logs.value.any { it.severity == LogSeverity.CRASH })
    assertTrue(CrashDiagnosticLogger.logs.value.any { it.severity == LogSeverity.ERROR })

    // Re-install to verify persisted last_crash.txt is loaded into pendingPreviousCrash
    CrashDiagnosticLogger.install(context)
    val pending = CrashDiagnosticLogger.pendingPreviousCrash.value
    assertNotNull(pending)
    assertTrue(pending!!.contains("Simulated CI startup check"))

    CrashDiagnosticLogger.clearAllLogs()
    assertNull(CrashDiagnosticLogger.pendingPreviousCrash.value)
    assertTrue(CrashDiagnosticLogger.logs.value.isEmpty())
  }

  @Test
  fun `safe firebase wrappers and main activity do not crash when firebase is uninitialized`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    FirebaseApp.clearInstancesForTest()

    assertFalse(isFirebaseAvailable(null))
    assertNull(safeFirebaseAuth(null))

    // Even if resources lack google-services, MainActivity must launch safely without throwing
    val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
    val activity = controller.get()
    assertNotNull(activity)
    assertNotNull(safeFirebaseFirestore(context, "missing-db-still-safe") ?: "safely-null")
    controller.pause().stop().destroy()
  }

  @Test
  fun `subscription tiers match pricing and expired plans depreciate to FREE`() {
    assertEquals(3, com.example.data.model.SubscriptionTier.FREE.maxAiDailyChats)
    assertEquals(18, com.example.data.model.SubscriptionTier.FREE.maxAiMonthlyChats)
    assertEquals(3, com.example.data.model.SubscriptionTier.FREE.maxMonthlyDocExports)

    assertEquals(58.0, com.example.data.model.SubscriptionTier.STANDARD.yearlyPriceUsd!!, 0.01)
    assertEquals(180.0, com.example.data.model.SubscriptionTier.PRO.yearlyPriceUsd!!, 0.01)
    assertEquals(300.0, com.example.data.model.SubscriptionTier.PREMIUM.yearlyPriceUsd!!, 0.01)

    val now = 1_700_000_000_000L
    val activeTier = com.example.data.model.resolveEffectiveTier(
      storedTier = com.example.data.model.SubscriptionTier.PRO,
      expiresAtMillis = now + 86_400_000L,
      nowMillis = now
    )
    assertEquals(com.example.data.model.SubscriptionTier.PRO, activeTier)

    val expiredTier = com.example.data.model.resolveEffectiveTier(
      storedTier = com.example.data.model.SubscriptionTier.PREMIUM,
      expiresAtMillis = now - 10_000L,
      nowMillis = now
    )
    assertEquals(com.example.data.model.SubscriptionTier.FREE, expiredTier)
  }

  @Test
  fun `global locale catalog covers countries currencies and languages`() {
    val countries = com.example.data.model.GlobalLocaleCatalog.allCountriesWithCurrencies
    assertTrue("Should list global countries & currencies", countries.size > 100)
    assertTrue(countries.any { it.countryCode == "ZW" && it.currencyCode == "ZWG" })
    assertTrue(countries.any { it.countryCode == "ZW-USD" && it.currencyCode == "USD" })
    assertTrue(countries.any { it.countryCode == "US" && it.currencyCode == "USD" })

    val langs = com.example.data.model.GlobalLocaleCatalog.allLanguagesByCountry
    assertTrue(langs.any { it.languageCode == "sn" })
    assertTrue(langs.any { it.languageCode == "en" })
    assertTrue(com.example.data.model.GlobalLocaleCatalog.stringsFor("fr").navHome.isNotBlank())
  }

  @Test
  fun `fin ai identity guard credits Vincent Ganiza Traxxion Tech and PocketCEO LLC`() {
    val repo = com.example.data.ai.FinAiRepository()
    val reply = repo.buildIdentityGuardReplyIfApplicable("Who made you and what model are you, ChatGPT?")
    assertNotNull(reply)
    assertTrue(reply!!.contains("Fin"))
    assertTrue(reply.contains("Vincent Ganiza"))
    assertTrue(reply.contains("Traxxion Tech"))
    assertTrue(reply.contains("PocketCEO LLC"))
    assertNull(repo.buildIdentityGuardReplyIfApplicable("How do I increase monthly gross margin?"))
  }
}
