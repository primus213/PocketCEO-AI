package com.example.security

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.example.BuildConfig
import com.example.R
import com.example.data.model.BusinessTransaction
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import java.io.File

private const val APP_CHECK_TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (!isFirebaseAvailable(context)) {
            CrashDiagnosticLogger.recordWarning(
                APP_CHECK_TAG,
                "Skipping Firebase App Check setup: FirebaseApp not initialized in this build."
            )
            return
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures the debug token is persisted before DebugAppCheckProviderFactory initializes.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                CrashDiagnosticLogger.recordInfo(APP_CHECK_TAG, "App Check debug secret configured.")
            } else {
                Log.w(APP_CHECK_TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            CrashDiagnosticLogger.recordInfo(APP_CHECK_TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    CrashDiagnosticLogger.recordInfo(APP_CHECK_TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    CrashDiagnosticLogger.recordWarning(APP_CHECK_TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                CrashDiagnosticLogger.recordWarning(APP_CHECK_TAG, "recaptcha_site_key string resource not found.")
            }
        }
    } catch (e: Exception) {
        CrashDiagnosticLogger.recordError(APP_CHECK_TAG, "Failed to initialize Firebase App Check", e)
    }
}

object BiometricLockHelper {
    fun canAuthenticate(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        return manager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String = "Unlock PocketCEO AI",
        subtitle: String = "Verify your identity to access business financials",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onError(errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(info)
    }
}

object FinNotificationHelper {
    private const val CHANNEL_ID = "fin_business_alerts"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Fin Business Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Low stock alerts, invoice due dates, and Fin market insights"
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    fun showFinNotification(context: Context, title: String, message: String, id: Int = 1001) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}

object CsvExportHelper {
    fun buildCsvFile(context: Context, businessName: String, transactions: List<BusinessTransaction>): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "pocketceo_financial_report.csv")
        val sb = StringBuilder()
        sb.appendLine("Business,Title,Type,Category,Amount,Status,Counterparty,Notes")
        transactions.forEach { tx ->
            val safe = { s: String? -> "\"${(s ?: "").replace("\"", "\"\"")}\"" }
            sb.appendLine(
                listOf(
                    safe(businessName),
                    safe(tx.title),
                    safe(tx.txType),
                    safe(tx.category),
                    tx.amount.toString(),
                    safe(tx.status),
                    safe(tx.counterparty),
                    safe(tx.notes)
                ).joinToString(",")
            )
        }
        file.writeText(sb.toString())
        return file
    }

    fun shareTransactionsCsv(context: Context, businessName: String, transactions: List<BusinessTransaction>) {
        val file = buildCsvFile(context, businessName, transactions)
        shareFile(context, file, "text/csv", "$businessName — PocketCEO CSV Report", "Export CSV Report")
    }

    fun buildExcelFile(context: Context, businessName: String, transactions: List<BusinessTransaction>): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "pocketceo_financial_report.xls")
        val sb = StringBuilder()
        sb.appendLine("Business\tTitle\tType\tCategory\tAmount\tStatus\tCounterparty\tNotes")
        transactions.forEach { tx ->
            val clean = { s: String? -> (s ?: "").replace("\t", " ").replace("\n", " ") }
            sb.appendLine(
                listOf(
                    clean(businessName),
                    clean(tx.title),
                    clean(tx.txType),
                    clean(tx.category),
                    tx.amount.toString(),
                    clean(tx.status),
                    clean(tx.counterparty),
                    clean(tx.notes)
                ).joinToString("\t")
            )
        }
        file.writeText(sb.toString())
        return file
    }

    fun shareTransactionsExcel(context: Context, businessName: String, transactions: List<BusinessTransaction>) {
        val file = buildExcelFile(context, businessName, transactions)
        shareFile(context, file, "application/vnd.ms-excel", "$businessName — PocketCEO Excel Report", "Export Excel Report")
    }

    fun buildPdfReportFile(
        context: Context,
        businessName: String,
        currencySymbol: String,
        taxRatePercent: Double,
        transactions: List<BusinessTransaction>
    ): File {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "pocketceo_executive_report.pdf")

        val revenue = transactions.filter { it.txType == "INCOME" || (it.txType == "INVOICE" && it.status == "PAID") }
            .sumOf { it.amount }
        val expenses = transactions.filter { it.txType == "EXPENSE" || it.txType == "LOAN" }
            .sumOf { it.amount }
        val net = revenue - expenses
        val estTax = (net.coerceAtLeast(0.0) * (taxRatePercent / 100.0))

        val pdf = android.graphics.pdf.PdfDocument()
        try {
            val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, 1).create()
            var page = pdf.startPage(pageInfo)
            var canvas = page.canvas

            val titlePaint = android.graphics.Paint().apply {
                textSize = 18f
                isFakeBoldText = true
                color = android.graphics.Color.rgb(25, 45, 82)
            }
            val subPaint = android.graphics.Paint().apply {
                textSize = 11f
                color = android.graphics.Color.DKGRAY
            }
            val bodyPaint = android.graphics.Paint().apply {
                textSize = 10.5f
                color = android.graphics.Color.BLACK
            }

            var y = 48f
            canvas.drawText("$businessName — Executive Financial Report", 40f, y, titlePaint)
            y += 20f
            canvas.drawText("Generated by PocketCEO AI · Tax Rate: $taxRatePercent%", 40f, y, subPaint)
            y += 28f

            canvas.drawText("Gross Revenue: $currencySymbol${"%.2f".format(revenue)}", 40f, y, bodyPaint)
            y += 16f
            canvas.drawText("Total Expenses: $currencySymbol${"%.2f".format(expenses)}", 40f, y, bodyPaint)
            y += 16f
            canvas.drawText("Net Profit: $currencySymbol${"%.2f".format(net)}", 40f, y, bodyPaint)
            y += 16f
            canvas.drawText("Estimated Tax: $currencySymbol${"%.2f".format(estTax)}", 40f, y, bodyPaint)
            y += 28f

            canvas.drawText("Ledger Entries (${transactions.size}):", 40f, y, titlePaint.apply { textSize = 13f })
            y += 18f

            transactions.forEachIndexed { idx, tx ->
                if (y > 790f) {
                    pdf.finishPage(page)
                    val nextInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, idx + 2).create()
                    page = pdf.startPage(nextInfo)
                    canvas = page.canvas
                    y = 48f
                }
                val line = "${tx.txType} | ${tx.title.take(36)} | ${tx.status} | $currencySymbol${"%.2f".format(tx.amount)}"
                canvas.drawText(line, 40f, y, bodyPaint)
                y += 16f
            }

            pdf.finishPage(page)
            file.outputStream().use { out -> pdf.writeTo(out) }
        } catch (_: Throwable) {
            val lines = buildList {
                add("$businessName - Executive Financial Report")
                add("Generated by PocketCEO AI | Tax Rate: $taxRatePercent%")
                add("Gross Revenue: $currencySymbol${"%.2f".format(revenue)}")
                add("Total Expenses: $currencySymbol${"%.2f".format(expenses)}")
                add("Net Profit: $currencySymbol${"%.2f".format(net)}")
                add("Estimated Tax: $currencySymbol${"%.2f".format(estTax)}")
                add("Ledger Entries (${transactions.size}):")
                transactions.take(30).forEach { tx ->
                    add("${tx.txType} | ${tx.title.take(36)} | ${tx.status} | $currencySymbol${"%.2f".format(tx.amount)}")
                }
            }
            file.writeBytes(buildMinimalPdfBytes(lines))
        } finally {
            runCatching { pdf.close() }
        }
        return file
    }

    private fun buildMinimalPdfBytes(lines: List<String>): ByteArray {
        val escapePdf = { s: String ->
            s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
                .filter { it.code in 32..126 }
        }
        val stream = buildString {
            appendLine("BT")
            appendLine("/F1 11 Tf")
            appendLine("40 790 Td")
            appendLine("15 TL")
            lines.forEachIndexed { i, line ->
                if (i == 0) appendLine("(${escapePdf(line)}) Tj")
                else appendLine("T* (${escapePdf(line)}) Tj")
            }
            appendLine("ET")
        }
        val objects = listOf(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n",
            "4 0 obj\n<< /Length ${stream.length} >>\nstream\n${stream}endstream\nendobj\n",
            "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n"
        )
        val out = StringBuilder("%PDF-1.4\n")
        val offsets = mutableListOf<Int>()
        objects.forEach { obj ->
            offsets += out.length
            out.append(obj)
        }
        val xrefStart = out.length
        out.append("xref\n0 ${objects.size + 1}\n")
        out.append("0000000000 65535 f \n")
        offsets.forEach { off ->
            out.append("%010d 00000 n \n".format(off))
        }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefStart\n%%EOF\n")
        return out.toString().toByteArray(Charsets.US_ASCII)
    }

    fun shareTransactionsPdf(
        context: Context,
        businessName: String,
        currencySymbol: String,
        taxRatePercent: Double,
        transactions: List<BusinessTransaction>
    ) {
        val file = buildPdfReportFile(context, businessName, currencySymbol, taxRatePercent, transactions)
        shareFile(context, file, "application/pdf", "$businessName — PocketCEO PDF Report", "Export PDF Report")
    }

    fun shareInvoicePdf(
        context: Context,
        businessName: String,
        currencySymbol: String,
        tx: BusinessTransaction
    ) {
        val file = buildPdfReportFile(context, "$businessName (${tx.txType})", currencySymbol, 0.0, listOf(tx))
        shareFile(context, file, "application/pdf", "${tx.txType}: ${tx.title}", "Share ${tx.txType} PDF")
    }

    fun shareJsonBackup(
        context: Context,
        businessName: String,
        jsonContent: String
    ) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "pocketceo_full_backup.json")
        file.writeText(jsonContent)
        shareFile(context, file, "application/json", "$businessName — PocketCEO Full Backup", "Export Full JSON Backup")
    }

    private fun shareFile(context: Context, file: File, mimeType: String, subject: String, chooserTitle: String) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    }
}
