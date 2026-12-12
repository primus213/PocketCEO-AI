package com.example.security

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogSeverity {
    CRASH, ERROR, WARN, INFO
}

data class DiagnosticLogEntry(
    val id: Long,
    val timestamp: String,
    val severity: LogSeverity,
    val tag: String,
    val message: String,
    val stackTrace: String = ""
)

data class RuntimeEnvironmentStatus(
    val versionName: String,
    val versionCode: Int,
    val buildType: String,
    val applicationId: String,
    val firebaseInitialized: Boolean,
    val hasGoogleClientId: Boolean,
    val supabaseConfigured: Boolean,
    val androidVersion: String,
    val deviceModel: String,
    val abis: String
)

/**
 * Persists uncaught crash stacktraces (with file/line debug symbols) and caught runtime errors
 * so users and developers can inspect failures directly inside the app even on CI builds.
 */
object CrashDiagnosticLogger {
    private const val LOG_TAG = "PocketCEODiag"
    private const val CRASH_FILE_NAME = "last_crash.txt"
    private const val HISTORY_FILE_NAME = "diagnostic_logs.txt"
    private const val MAX_MEMORY_ENTRIES = 120
    private const val MAX_HISTORY_BYTES = 140_000L

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var defaultHandlerInstalled = false

    private val _logs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val logs: StateFlow<List<DiagnosticLogEntry>> = _logs.asStateFlow()

    private val _pendingPreviousCrash = MutableStateFlow<String?>(null)
    val pendingPreviousCrash: StateFlow<String?> = _pendingPreviousCrash.asStateFlow()

    private var seqCounter = 0L

    fun install(context: Context) {
        val app = context.applicationContext ?: context
        appContext = app
        loadPersistedCrashAndLogs(app)

        if (!defaultHandlerInstalled) {
            defaultHandlerInstalled = true
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    recordUncaughtCrash(app, thread, throwable)
                }
                if (previousHandler != null) {
                    previousHandler.uncaughtException(thread, throwable)
                } else {
                    android.os.Process.killProcess(android.os.Process.myPid())
                    kotlin.system.exitProcess(10)
                }
            }
        }
    }

    private fun loadPersistedCrashAndLogs(context: Context) {
        runCatching {
            val crashFile = File(context.filesDir, CRASH_FILE_NAME)
            if (crashFile.exists()) {
                val content = crashFile.readText().trim()
                if (content.isNotEmpty()) {
                    _pendingPreviousCrash.value = content
                }
            }
            val histFile = File(context.filesDir, HISTORY_FILE_NAME)
            if (histFile.exists() && _logs.value.isEmpty()) {
                val raw = histFile.readText().trim()
                if (raw.isNotEmpty()) {
                    val blocks = raw.split("\n---ENTRY---\n")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .takeLast(40)
                    val parsed = blocks.mapIndexed { idx, block ->
                        val lines = block.lines()
                        val header = lines.firstOrNull().orEmpty()
                        val sev = LogSeverity.entries.firstOrNull { header.startsWith("[${it.name}]") }
                            ?: LogSeverity.INFO
                        val tag = header.substringAfter("] ", "App").substringBefore(" |").trim()
                        val time = header.substringAfter("| ", "").trim()
                        val msg = lines.getOrNull(1).orEmpty()
                        val trace = lines.drop(2).joinToString("\n")
                        DiagnosticLogEntry(
                            id = -(idx + 1).toLong(),
                            timestamp = time,
                            severity = sev,
                            tag = tag,
                            message = msg,
                            stackTrace = trace
                        )
                    }.reversed()
                    _logs.value = parsed
                }
            }
        }
    }

    fun dismissPendingCrashBanner(clearCrashFile: Boolean = true) {
        _pendingPreviousCrash.value = null
        if (clearCrashFile) {
            appContext?.let { ctx ->
                runCatching { File(ctx.filesDir, CRASH_FILE_NAME).delete() }
            }
        }
    }

    fun recordInfo(tag: String, message: String) {
        Log.i(tag, message)
        appendEntry(LogSeverity.INFO, tag, message, "")
    }

    fun recordWarning(tag: String, message: String, throwable: Throwable? = null) {
        Log.w(tag, message, throwable)
        appendEntry(LogSeverity.WARN, tag, message, formatThrowable(throwable))
    }

    fun recordError(tag: String, message: String, throwable: Throwable? = null) {
        Log.e(tag, message, throwable)
        appendEntry(LogSeverity.ERROR, tag, message, formatThrowable(throwable))
    }

    fun recordUncaughtCrash(context: Context, thread: Thread, throwable: Throwable) {
        val trace = formatThrowable(throwable)
        val ts = nowTimestamp()
        val fullReport = buildString {
            appendLine("=== PocketCEO AI Uncaught Crash ===")
            appendLine("Time: $ts")
            appendLine("Thread: ${thread.name}")
            appendLine("App: ${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) [${BuildConfig.BUILD_TYPE}]")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Exception: ${throwable::class.java.name}: ${throwable.message}")
            appendLine()
            append(trace)
        }
        Log.e(LOG_TAG, fullReport)
        runCatching {
            File(context.filesDir, CRASH_FILE_NAME).writeText(fullReport)
        }
        appendEntry(
            severity = LogSeverity.CRASH,
            tag = "Uncaught[${thread.name}]",
            message = "${throwable::class.java.simpleName}: ${throwable.message ?: "Fatal crash"}",
            stackTrace = fullReport
        )
    }

    @Synchronized
    private fun appendEntry(
        severity: LogSeverity,
        tag: String,
        message: String,
        stackTrace: String
    ) {
        seqCounter += 1L
        val ts = nowTimestamp()
        val entry = DiagnosticLogEntry(
            id = seqCounter,
            timestamp = ts,
            severity = severity,
            tag = tag,
            message = message,
            stackTrace = stackTrace
        )
        _logs.value = (listOf(entry) + _logs.value).take(MAX_MEMORY_ENTRIES)

        appContext?.let { ctx ->
            runCatching {
                val histFile = File(ctx.filesDir, HISTORY_FILE_NAME)
                if (histFile.exists() && histFile.length() > MAX_HISTORY_BYTES) {
                    val kept = histFile.readText().takeLast((MAX_HISTORY_BYTES / 2).toInt())
                    histFile.writeText(kept)
                }
                val block = buildString {
                    appendLine("[${severity.name}] $tag | $ts")
                    appendLine(message)
                    if (stackTrace.isNotBlank()) appendLine(stackTrace)
                    appendLine("---ENTRY---")
                }
                histFile.appendText(block)
            }
        }
    }

    fun clearAllLogs() {
        _logs.value = emptyList()
        _pendingPreviousCrash.value = null
        appContext?.let { ctx ->
            runCatching { File(ctx.filesDir, CRASH_FILE_NAME).delete() }
            runCatching { File(ctx.filesDir, HISTORY_FILE_NAME).delete() }
        }
    }

    fun buildDiagnosticText(context: Context): String {
        val status = inspectEnvironment(context)
        return buildString {
            appendLine("PocketCEO AI Diagnostic & Debug Symbol Report")
            appendLine("App: ${status.applicationId} v${status.versionName} (${status.versionCode}) [${status.buildType}]")
            appendLine("Device: ${status.deviceModel} | Android ${status.androidVersion} | ABIs: ${status.abis}")
            appendLine("Cloud Sync Ready: ${status.firebaseInitialized} | Google Auth Ready: ${status.hasGoogleClientId} | Email Auth Ready: ${status.supabaseConfigured}")
            appendLine("==================================================")
            _logs.value.forEach { entry ->
                appendLine("[${entry.timestamp}] [${entry.severity.name}] ${entry.tag}: ${entry.message}")
                if (entry.stackTrace.isNotBlank()) {
                    appendLine(entry.stackTrace)
                }
                appendLine("--------------------------------------------------")
            }
        }
    }

    fun copyLogsToClipboard(context: Context): Boolean {
        return runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(
                ClipData.newPlainText("PocketCEO Debug Logs", buildDiagnosticText(context))
            )
            true
        }.getOrDefault(false)
    }

    fun shareDiagnosticLogs(context: Context) {
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "pocketceo_debug_logs.txt")
            file.writeText(buildDiagnosticText(context))
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "PocketCEO AI Diagnostic Logs")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Diagnostic Logs"))
        }.onFailure {
            recordError("LogShare", "Failed to share debug log file", it)
        }
    }

    fun inspectEnvironment(context: Context): RuntimeEnvironmentStatus {
        val hasClientId = runCatching {
            val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
            id != 0 && context.getString(id).isNotBlank()
        }.getOrDefault(false)
        val supaKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
        val supaOk = BuildConfig.SUPABASE_URL.isNotBlank() &&
            supaKey.isNotBlank() &&
            supaKey != "YOUR_SUPABASE_PUBLISHABLE_KEY"

        return RuntimeEnvironmentStatus(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            buildType = BuildConfig.BUILD_TYPE,
            applicationId = BuildConfig.APPLICATION_ID,
            firebaseInitialized = isFirebaseAvailable(context),
            hasGoogleClientId = hasClientId,
            supabaseConfigured = supaOk,
            androidVersion = "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            abis = Build.SUPPORTED_ABIS?.joinToString(", ").orEmpty()
        )
    }

    private fun formatThrowable(t: Throwable?): String {
        if (t == null) return ""
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        return sw.toString().trim()
    }

    private fun nowTimestamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
}

/**
 * Safely checks/initializes Firebase without throwing IllegalStateException when google-services.json
 * is absent in unsigned or CI builds.
 */
fun isFirebaseAvailable(context: Context? = null): Boolean {
    return runCatching {
        if (context != null && FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        FirebaseApp.getApps(context ?: return FirebaseApp.getInstance() != null).isNotEmpty()
    }.getOrElse { false }
}

fun safeFirebaseAuth(context: Context? = null): FirebaseAuth? {
    return runCatching {
        if (context != null && !isFirebaseAvailable(context)) return null
        if (FirebaseApp.getApps(context ?: return runCatching { Firebase.auth }.getOrNull()).isEmpty()) {
            return null
        }
        Firebase.auth
    }.getOrElse { err ->
        CrashDiagnosticLogger.recordWarning("FirebaseAuth", "FirebaseAuth unavailable in this build: ${err.message}", err)
        null
    }
}

fun safeFirebaseFirestore(context: Context, databaseId: String): FirebaseFirestore? {
    return runCatching {
        if (!isFirebaseAvailable(context)) return null
        FirebaseFirestore.getInstance(databaseId)
    }.getOrElse { err ->
        CrashDiagnosticLogger.recordWarning("Firestore", "Firestore unavailable in this build: ${err.message}", err)
        null
    }
}
