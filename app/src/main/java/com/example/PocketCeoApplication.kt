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
                tag = "FirebaseInit",
                message = "FirebaseApp not initialized (google-services.json not bundled in this APK). Running with Supabase Email Auth & offline Room persistence."
            )
        }
    }
}
