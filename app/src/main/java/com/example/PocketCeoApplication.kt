package com.example

import android.app.Application
import com.example.security.CrashDiagnosticLogger
import com.example.security.isFirebaseAvailable

class PocketCeoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashDiagnosticLogger.install(this)
        val fbReady = isFirebaseAvailable(this)
        CrashDiagnosticLogger.recordInfo(
            tag = "Startup",
            message = "PocketCEO AI initialized (build=${BuildConfig.BUILD_TYPE}, firebaseReady=$fbReady)"
        )
        if (!fbReady) {
            CrashDiagnosticLogger.recordWarning(
                tag = "StartupInit",
                message = "Cloud sync configuration offline in this build. Running with Email Auth & encrypted local offline cache."
            )
        }
    }
}
