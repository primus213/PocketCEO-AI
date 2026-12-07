package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.BusinessTransaction
import com.example.data.model.TxStatus
import com.example.data.model.TxType
import com.example.security.CsvExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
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
}
