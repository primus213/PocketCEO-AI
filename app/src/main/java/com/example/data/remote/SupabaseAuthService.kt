package com.example.data.remote

import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SupabaseUserSession(
    val userId: String,
    val email: String,
    val accessToken: String,
    val fullName: String = ""
)

sealed interface SupabaseAuthResult {
    data class Authenticated(val session: SupabaseUserSession) : SupabaseAuthResult
    data class ConfirmationRequired(val email: String, val message: String) : SupabaseAuthResult
    data class Error(val message: String) : SupabaseAuthResult
}

/**
 * Supabase GoTrue email & password authentication client backed by Secrets-injected keys.
 */
class SupabaseAuthService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean {
        val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY
        return BuildConfig.SUPABASE_URL.isNotBlank() &&
            key.isNotBlank() &&
            key != "YOUR_SUPABASE_PUBLISHABLE_KEY"
    }

    suspend fun signInWithEmail(email: String, password: String): SupabaseAuthResult =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) {
                return@withContext SupabaseAuthResult.Error(
                    "Email sign-in service is temporarily unavailable on this build. Please use Google Sign-In or contact support."
                )
            }
            val trimmedEmail = email.trim()
            if (trimmedEmail.isBlank() || !trimmedEmail.contains("@")) {
                return@withContext SupabaseAuthResult.Error("Enter a valid email address.")
            }
            if (password.length < 6) {
                return@withContext SupabaseAuthResult.Error("Password must be at least 6 characters.")
            }
            try {
                val payload = JSONObject().apply {
                    put("email", trimmedEmail)
                    put("password", password)
                }
                val req = Request.Builder()
                    .url("${BuildConfig.SUPABASE_URL.trimEnd('/')}/auth/v1/token?grant_type=password")
                    .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                    if (!resp.isSuccessful || json == null) {
                        val err = json?.optString("error_description")
                            ?.takeIf { it.isNotBlank() }
                            ?: json?.optString("msg")?.takeIf { it.isNotBlank() }
                            ?: "Email sign-in failed (HTTP ${resp.code})."
                        return@withContext SupabaseAuthResult.Error(err)
                    }
                    val token = json.optString("access_token")
                    val user = json.optJSONObject("user")
                    val uid = user?.optString("id").orEmpty()
                    val userEmail = user?.optString("email").orEmpty().ifBlank { trimmedEmail }
                    val metaName = user?.optJSONObject("user_metadata")?.optString("full_name").orEmpty()
                    if (token.isBlank() || uid.isBlank()) {
                        return@withContext SupabaseAuthResult.Error("Incomplete session returned by Email Sign-In.")
                    }
                    SupabaseAuthResult.Authenticated(
                        SupabaseUserSession(
                            userId = uid,
                            email = userEmail,
                            accessToken = token,
                            fullName = metaName
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SupabaseAuthResult.Error(e.localizedMessage ?: "Network error contacting Email Sign-In service.")
            }
        }

    suspend fun signUpWithEmail(
        email: String,
        password: String,
        fullName: String,
        businessName: String
    ): SupabaseAuthResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext SupabaseAuthResult.Error(
                "Email registration is temporarily unavailable on this build. Please use Google Sign-In."
            )
        }
        val trimmedEmail = email.trim()
        if (trimmedEmail.isBlank() || !trimmedEmail.contains("@")) {
            return@withContext SupabaseAuthResult.Error("Enter a valid email address.")
        }
        if (password.length < 6) {
            return@withContext SupabaseAuthResult.Error("Choose a password with at least 6 characters.")
        }
        try {
            val meta = JSONObject().apply {
                put("full_name", fullName.trim().ifBlank { trimmedEmail.substringBefore("@") })
                put("business_name", businessName.trim().ifBlank { "My Business" })
            }
            val payload = JSONObject().apply {
                put("email", trimmedEmail)
                put("password", password)
                put("data", meta)
            }
            val req = Request.Builder()
                .url("${BuildConfig.SUPABASE_URL.trimEnd('/')}/auth/v1/signup")
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(bodyStr) }.getOrNull()
                if (!resp.isSuccessful || json == null) {
                    val err = json?.optString("msg")?.takeIf { it.isNotBlank() }
                        ?: json?.optString("error_description")?.takeIf { it.isNotBlank() }
                        ?: "Account creation failed (HTTP ${resp.code})."
                    return@withContext SupabaseAuthResult.Error(err)
                }
                val token = json.optString("access_token")
                val userObj = json.optJSONObject("user") ?: json
                val uid = userObj.optString("id")
                val userEmail = userObj.optString("email").ifBlank { trimmedEmail }
                if (token.isNotBlank() && uid.isNotBlank()) {
                    SupabaseAuthResult.Authenticated(
                        SupabaseUserSession(
                            userId = uid,
                            email = userEmail,
                            accessToken = token,
                            fullName = fullName.trim()
                        )
                    )
                } else {
                    SupabaseAuthResult.ConfirmationRequired(
                        email = userEmail,
                        message = "Verification link sent to $userEmail. Confirm your email, then sign in."
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SupabaseAuthResult.Error(e.localizedMessage ?: "Network error contacting Account Service.")
        }
    }
}
