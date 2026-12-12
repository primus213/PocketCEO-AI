package com.example.ui.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ExtendedAccountProfile
import com.example.data.local.PreferencesManager
import com.example.data.model.BusinessProfile
import com.example.data.model.SubscriptionTier
import com.example.data.remote.SupabaseAuthResult
import com.example.data.remote.SupabaseAuthService
import com.example.data.remote.SupabaseMirrorClient
import com.example.security.CrashDiagnosticLogger
import com.example.security.safeFirebaseAuth
import com.example.security.safeFirebaseFirestore
import com.example.ui.components.FinGlyphKind
import com.example.ui.components.FinGummyGlyphBadge
import com.example.ui.components.ZimbabweVectorEmblem
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId) }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }
}

private suspend fun saveLocalGoogleDetailsFast(
    context: Context,
    firebaseUser: FirebaseUser?,
    credential: GoogleIdTokenCredential? = null
) {
    val user = firebaseUser ?: return
    val uid = user.uid
    val email = user.email.orEmpty().ifBlank { credential?.id.orEmpty() }
    val displayName = user.displayName.orEmpty().ifBlank {
        credential?.displayName.orEmpty().ifBlank { email.substringBefore("@") }
    }
    val photoUrl = user.photoUrl?.toString().orEmpty().ifBlank {
        credential?.profilePictureUri?.toString().orEmpty()
    }
    val prefs = PreferencesManager(context.applicationContext)
    prefs.saveGoogleAccountDetails(uid, email, displayName, photoUrl)
}

private fun syncGoogleUserDetailsInBackground(
    context: Context,
    firebaseUser: FirebaseUser?,
    credential: GoogleIdTokenCredential? = null
) {
    val user = firebaseUser ?: return
    val uid = user.uid
    val email = user.email.orEmpty().ifBlank { credential?.id.orEmpty() }
    val displayName = user.displayName.orEmpty().ifBlank {
        credential?.displayName.orEmpty().ifBlank { email.substringBefore("@") }
    }
    val photoUrl = user.photoUrl?.toString().orEmpty().ifBlank {
        credential?.profilePictureUri?.toString().orEmpty()
    }

    CoroutineScope(Dispatchers.IO + NonCancellable).launch {
        runCatching {
            val db = safeFirebaseFirestore(
                context.applicationContext,
                context.applicationContext.getString(R.string.firestore_database_id)
            )
            if (db != null) {
                val docRef = db.collection("users").document(uid)
                val existing = docRef.get().await()
                if (!existing.exists()) {
                    val newProfile = BusinessProfile(
                        userId = uid,
                        ownerName = displayName.trim().take(100),
                        email = email.trim().lowercase(),
                        photoUrl = photoUrl.trim().take(500),
                        businessName = "My Business",
                        currencySymbol = "$",
                        taxRatePercent = 15.0,
                        subscriptionTier = SubscriptionTier.FREE.name
                    )
                    docRef.set(newProfile.toCreateMap()).await()
                } else {
                    docRef.update(
                        mapOf(
                            "ownerName" to displayName.trim().take(100),
                            "email" to email.trim().lowercase(),
                            "photoUrl" to photoUrl.trim().take(500),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
        }.onFailure {
            Log.w("GoogleSync", "Cloud profile sync deferred: ${it.message}")
        }

        runCatching {
            SupabaseMirrorClient().upsertProfile(
                userId = uid,
                ownerName = displayName,
                businessName = "My Business",
                industry = "Retail & Commerce",
                currencySymbol = "$",
                taxRatePercent = 15.0,
                monthlyGoal = 10_000.0,
                subscriptionTier = SubscriptionTier.FREE.name,
                email = email
            )
        }
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val auth = safeFirebaseAuth(context)
    if (auth == null) {
        onUnauthenticated()
        return
    }
    val existingUser = auth.currentUser
    if (existingUser != null) {
        scope.launch {
            saveLocalGoogleDetailsFast(context, existingUser)
            syncGoogleUserDetailsInBackground(context, existingUser)
            onAuthSuccess()
        }
        return
    }
    val activity = context.findActivity()
    val clientId = resolveDefaultWebClientId(context)
    if (activity == null || clientId == null) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val result = auth.signInWithCredential(GoogleAuthProvider.getCredential(googleCred.idToken, null)).await()
                val signedUser = result.user ?: auth.currentUser
                saveLocalGoogleDetailsFast(context, signedUser, googleCred)
                syncGoogleUserDetailsInBackground(context, signedUser, googleCred)
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: Exception) {
            CrashDiagnosticLogger.recordInfo("AutoSignIn", "Auto sign-in skipped: ${e.message}")
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String) -> Unit = {}
) {
    val auth = safeFirebaseAuth(context)
    if (auth == null) {
        val msg = "Google Sign-In is unavailable on this build configuration. Use Email Sign-In below."
        CrashDiagnosticLogger.recordError("GoogleAuth", msg)
        onAuthError(msg)
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to locate foreground screen for Google Sign-In. Please retry or use Email Sign-In.")
        return
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId == null) {
        val msg = "Google Sign-In is not configured for this build. Use Email Sign-In below."
        CrashDiagnosticLogger.recordError("GoogleAuth", msg)
        onAuthError(msg)
        return
    }

    scope.launch {
        try {
            // Fast path: if already signed into an active Google session, redirect immediately
            val existing = auth.currentUser
            if (existing != null) {
                saveLocalGoogleDetailsFast(context, existing)
                syncGoogleUserDetailsInBackground(context, existing)
                onAuthSuccess()
                return@launch
            }

            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val primaryCred = try {
                credentialManager.getCredential(activity, primaryRequest).credential
            } catch (cancel: GetCredentialCancellationException) {
                throw cancel
            } catch (primaryErr: GetCredentialException) {
                CrashDiagnosticLogger.recordWarning(
                    "GoogleAuth",
                    "Primary GetSignInWithGoogleOption failed (${primaryErr::class.simpleName}); trying GetGoogleIdOption fallback",
                    primaryErr
                )
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                credentialManager.getCredential(activity, fallbackRequest).credential
            }

            if (primaryCred is CustomCredential && primaryCred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(primaryCred.data)
                val result = auth.signInWithCredential(GoogleAuthProvider.getCredential(googleCred.idToken, null)).await()
                val signedUser = result.user ?: auth.currentUser
                saveLocalGoogleDetailsFast(context, signedUser, googleCred)
                syncGoogleUserDetailsInBackground(context, signedUser, googleCred)
                CrashDiagnosticLogger.recordInfo("GoogleAuth", "Google Sign-In succeeded; redirecting to workspace.")
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type received from Google Sign-In.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled("Google account picker was closed or unavailable on this device. Retry or sign in with Email below.")
        } catch (e: NoCredentialException) {
            CrashDiagnosticLogger.recordWarning("GoogleAuth", "No Google credentials found on device", e)
            onAuthError(
                "No Google account is signed in on this device. Add a Google account in Android Settings or sign in with Email below."
            )
        } catch (e: Exception) {
            CrashDiagnosticLogger.recordError("GoogleAuth", "Google Sign-In failed: ${e.localizedMessage}", e)
            val raw = e.localizedMessage.orEmpty()
            val friendly = when {
                "16" in raw || "cannot find a matching credential" in raw.lowercase() ->
                    "Google account picker could not match an account on this device. Add a Google account in Settings or use Email Sign-In below."
                "10" in raw || "developer error" in raw.lowercase() ->
                    "Google Sign-In configuration mismatch on this build. Please use Email Sign-In below."
                else -> raw.ifBlank { "Google Sign-In failed. You can use Email Sign-In below." }
            }
            onAuthError(friendly)
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    preferences: PreferencesManager? = null,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                safeFirebaseAuth()?.signOut()
                preferences?.clearSupabaseSession()
                onSignOutComplete()
            }
        }
    }
}

private enum class EmailAuthMode {
    SIGN_IN, SIGN_UP
}

private val REGISTRATION_PRESET_CATEGORIES = listOf(
    "Retail & Commerce",
    "Church & Ministry",
    "Hospital & Clinic",
    "Restaurant & Food",
    "Family & Domestic",
    "NGO & Community",
    "Manufacturing",
    "Freelance & Services"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthScreen(
    initialCreateAccountMode: Boolean = false,
    onBackToLanding: (() -> Unit)? = null,
    onAuthSuccess: () -> Unit
) {
    if (onBackToLanding != null) {
        BackHandler { onBackToLanding() }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val preferences = remember(context) { PreferencesManager(context.applicationContext) }
    val emailAuthService = remember { SupabaseAuthService() }

    var isGoogleLoading by remember { mutableStateOf(false) }
    var isEmailLoading by remember { mutableStateOf(false) }
    var emailMode by remember(initialCreateAccountMode) {
        mutableStateOf(if (initialCreateAccountMode) EmailAuthMode.SIGN_UP else EmailAuthMode.SIGN_IN)
    }

    var fullName by remember { mutableStateOf("") }
    var businessName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val selectedCategories = remember { mutableStateListOf("Retail & Commerce") }
    var customCategoryInput by remember { mutableStateOf("") }

    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialCreateAccountMode) {
        if (!initialCreateAccountMode) {
            withFrameNanos { }
            delay(200)
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = onAuthSuccess,
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val isBusy = isGoogleLoading || isEmailLoading

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (onBackToLanding != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    TextButton(
                        onClick = onBackToLanding,
                        modifier = Modifier.testTag("auth_back_to_landing_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Overview",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Back to Overview")
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(110.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                Color.Transparent
                            )
                        )
                    )
                    .border(
                        width = 1.5.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.8f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            )
                        ),
                        shape = CircleShape
                    )
                    .padding(4.dp)
            ) {
                AsyncImage(
                    model = R.drawable.img_fin_mascot,
                    contentDescription = "Fin Blue Teddy Bear Mascot Holding Wallet",
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "PocketCEO AI",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Sign in to sync your workspaces, wallets & Fin AI history across devices",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AuthFeatureRow(
                        kind = FinGlyphKind.FIN_SPARK,
                        tint = MaterialTheme.colorScheme.primary,
                        accent = MaterialTheme.colorScheme.tertiary,
                        title = "Fin Executive Intelligence",
                        subtitle = "KaTeX formulas, weekly wallet AI to-dos & ledger drafting"
                    )
                    AuthFeatureRow(
                        kind = FinGlyphKind.WALLET_3D,
                        tint = MaterialTheme.colorScheme.secondary,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "Domestic & Business Workspaces",
                        subtitle = "Multi-currency wallets with 25–30 day post-closing analytics"
                    )
                    AuthFeatureRow(
                        kind = FinGlyphKind.SHIELD_GUMMY,
                        tint = MaterialTheme.colorScheme.tertiary,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "Automatic History Store & Restore",
                        subtitle = "Encrypted cloud account sync, offline cache & biometric lock"
                    )
                }
            }

            if (errorMsg != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            if (infoMsg != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = infoMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Button(
                onClick = {
                    errorMsg = null
                    infoMsg = null
                    isGoogleLoading = true
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        onAuthSuccess = {
                            isGoogleLoading = false
                            onAuthSuccess()
                        },
                        onAuthError = { msg ->
                            isGoogleLoading = false
                            errorMsg = msg
                        },
                        scope = scope,
                        onAuthCancelled = { cancelMessage ->
                            isGoogleLoading = false
                            infoMsg = cancelMessage
                        }
                    )
                },
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("google_sign_in_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                if (isGoogleLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Continue with Google",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f))
                Text(
                    text = "OR EMAIL ACCOUNT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(modifier = Modifier.weight(1f))
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = emailMode == EmailAuthMode.SIGN_IN,
                            onClick = {
                                emailMode = EmailAuthMode.SIGN_IN
                                errorMsg = null
                            },
                            label = { Text("Email Sign In") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("email_signin_tab")
                        )
                        FilterChip(
                            selected = emailMode == EmailAuthMode.SIGN_UP,
                            onClick = {
                                emailMode = EmailAuthMode.SIGN_UP
                                errorMsg = null
                            },
                            label = { Text("Create Account") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("email_signup_tab")
                        )
                    }

                    AnimatedContent(targetState = emailMode, label = "auth_mode") { mode ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (mode == EmailAuthMode.SIGN_UP) {
                                OutlinedTextField(
                                    value = fullName,
                                    onValueChange = { fullName = it },
                                    label = { Text("Full Name") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.AccountCircle, contentDescription = null)
                                    },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("auth_full_name_input"),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                OutlinedTextField(
                                    value = businessName,
                                    onValueChange = { businessName = it },
                                    label = { Text("Organization / Workspace Name") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Business, contentDescription = null)
                                    },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("auth_business_name_input"),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                Text(
                                    text = "Business / Organization Categories",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    (REGISTRATION_PRESET_CATEGORIES + selectedCategories).distinct().forEach { cat ->
                                        val active = cat in selectedCategories
                                        FilterChip(
                                            selected = active,
                                            onClick = {
                                                if (active && selectedCategories.size > 1) {
                                                    selectedCategories.remove(cat)
                                                } else if (!active) {
                                                    selectedCategories.add(cat)
                                                }
                                            },
                                            label = { Text(cat) }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = customCategoryInput,
                                        onValueChange = { customCategoryInput = it },
                                        label = { Text("Other Category (specify)") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("auth_custom_category_input"),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            val clean = customCategoryInput.trim()
                                            if (clean.isNotBlank() && clean !in selectedCategories) {
                                                selectedCategories.add(clean)
                                                customCategoryInput = ""
                                            }
                                        },
                                        modifier = Modifier.testTag("auth_add_category_btn")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Add Category", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Add")
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text("Email Address") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Email, contentDescription = null)
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_email_input"),
                                shape = RoundedCornerShape(14.dp)
                            )

                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Password (min 6 chars)") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Lock, contentDescription = null)
                                },
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showPassword) "Hide password" else "Show password"
                                        )
                                    }
                                },
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_password_input"),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            errorMsg = null
                            infoMsg = null
                            isEmailLoading = true
                            scope.launch {
                                val res = if (emailMode == EmailAuthMode.SIGN_IN) {
                                    emailAuthService.signInWithEmail(email, password)
                                } else {
                                    emailAuthService.signUpWithEmail(email, password, fullName, businessName)
                                }
                                isEmailLoading = false
                                when (res) {
                                    is SupabaseAuthResult.Authenticated -> {
                                        preferences.saveSupabaseSession(res.session)
                                        if (emailMode == EmailAuthMode.SIGN_UP) {
                                            val cats = selectedCategories.toList()
                                            preferences.saveExtendedProfile(
                                                uid = res.session.userId,
                                                profile = ExtendedAccountProfile(
                                                    ownerName = fullName.trim().ifBlank { res.session.fullName },
                                                    businessName = businessName.trim().ifBlank { "My Business" },
                                                    industry = cats.firstOrNull() ?: "Retail & Commerce",
                                                    customCategories = cats,
                                                    email = res.session.email
                                                ),
                                                markSetupDone = false
                                            )
                                        }
                                        onAuthSuccess()
                                    }
                                    is SupabaseAuthResult.ConfirmationRequired -> {
                                        infoMsg = res.message
                                        emailMode = EmailAuthMode.SIGN_IN
                                    }
                                    is SupabaseAuthResult.Error -> {
                                        errorMsg = res.message
                                    }
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("email_auth_submit_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isEmailLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = if (emailMode == EmailAuthMode.SIGN_IN) {
                                    "Sign In with Email"
                                } else {
                                    "Create Account with Email"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (!emailAuthService.isConfigured()) {
                        Text(
                            text = "Email cloud sign-in service is currently in offline setup mode. Use Google Sign-In above when available.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZimbabweVectorEmblem()
                Text(
                    text = "Traxxion Tech · PocketCEO LLC · Made in Zimbabwe",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    kind: FinGlyphKind,
    tint: Color,
    accent: Color,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FinGummyGlyphBadge(
            kind = kind,
            tint = tint,
            secondaryTint = accent,
            badgeSize = 38.dp
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
