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
}
