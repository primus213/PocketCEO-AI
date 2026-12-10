package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ai.FinAiRepository
import com.example.data.local.AppDatabase
import com.example.data.local.ExtendedAccountProfile
import com.example.data.local.PreferencesManager
import com.example.data.remote.SupabaseMirrorClient
import com.example.data.remote.SupabaseUserSession
import com.example.data.repository.BusinessRepository
import com.example.security.BiometricLockHelper
import com.example.security.CrashDiagnosticLogger
import com.example.security.FinNotificationHelper
import com.example.security.configureAppCheck
import com.example.security.safeFirebaseAuth
import com.example.security.safeFirebaseFirestore
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.ProfileSetupScreen
import com.example.ui.auth.signOut
import com.example.ui.components.CrashRecoveryScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FinAiScreen
import com.example.ui.screens.OperationsScreen
import com.example.ui.screens.PeopleScreen
import com.example.ui.screens.ReportsAndSettingsScreen
import com.example.ui.theme.PocketCeoTheme
import com.example.ui.viewmodel.PocketCeoViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_FIN_AI = "fin_ai"
const val ROUTE_OPERATIONS = "operations"
const val ROUTE_PEOPLE = "people"
const val ROUTE_REPORTS_SETTINGS = "reports_settings"

private data class NavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val NAV_ITEMS = listOf(
    NavItem(ROUTE_DASHBOARD, "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    NavItem(ROUTE_FIN_AI, "Fin AI", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    NavItem(ROUTE_OPERATIONS, "Operate", Icons.Filled.Storefront, Icons.Outlined.Storefront),
    NavItem(ROUTE_PEOPLE, "People", Icons.Filled.Groups, Icons.Outlined.Groups),
    NavItem(ROUTE_REPORTS_SETTINGS, "Hub", Icons.Filled.Analytics, Icons.Outlined.Analytics)
)

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        CrashDiagnosticLogger.install(applicationContext)
        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { FinNotificationHelper.ensureChannel(applicationContext) }
                .onFailure { CrashDiagnosticLogger.recordWarning("Notification", "Channel init failed", it) }
        }

        setContent {
            val prefs = remember { PreferencesManager(applicationContext) }
            val themePref by prefs.themePreference.collectAsStateWithLifecycle(
                initialValue = com.example.ui.theme.ThemePreference.SYSTEM
            )
            val pendingCrash by CrashDiagnosticLogger.pendingPreviousCrash.collectAsStateWithLifecycle()

            PocketCeoTheme(themePreference = themePref) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val crashText = pendingCrash
                    if (!crashText.isNullOrBlank()) {
                        CrashRecoveryScreen(
                            crashReport = crashText,
                            onContinueToApp = { CrashDiagnosticLogger.dismissPendingCrashBanner() }
                        )
                    } else {
                        AppNavigation(activity = this@MainActivity, preferences = prefs)
                    }
                }
            }
        }
    }
}

@Composable
fun AppNavigation(
    activity: FragmentActivity,
    preferences: PreferencesManager,
    auth: FirebaseAuth? = remember(activity) { safeFirebaseAuth(activity) }
) {
    val authFlow = remember(auth) { auth?.authStateFlow() ?: flowOf(null) }
    val firebaseUser by authFlow.collectAsStateWithLifecycle(initialValue = auth?.currentUser)
    val supabaseSession by preferences.supabaseSession.collectAsStateWithLifecycle(initialValue = null)

    val activeUserId = firebaseUser?.uid ?: supabaseSession?.userId
    val activeEmail = firebaseUser?.email ?: supabaseSession?.email.orEmpty()
    val activeDisplayName = firebaseUser?.displayName ?: supabaseSession?.fullName.orEmpty()

    if (activeUserId == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(activeUserId) {
            PocketCeoApp(
                currentUserId = activeUserId,
                currentUserEmail = activeEmail,
                currentUserDisplayName = activeDisplayName,
                supabaseSession = supabaseSession,
                preferences = preferences,
                activity = activity
            )
        }
    }
}

@Composable
fun PocketCeoApp(
    currentUserId: String,
    currentUserEmail: String,
    currentUserDisplayName: String,
    supabaseSession: SupabaseUserSession?,
    preferences: PreferencesManager,
    activity: FragmentActivity
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: PocketCeoViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = safeFirebaseFirestore(app, databaseId)
                val dao = AppDatabase.getInstance(app).pocketDao()
                val tokenProvider: () -> String? = { supabaseSession?.accessToken }
                val repo = BusinessRepository(
                    db = db,
                    dao = dao,
                    auth = safeFirebaseAuth(app),
                    supabaseTokenProvider = tokenProvider
                )
                PocketCeoViewModel(
                    repository = repo,
                    aiRepository = FinAiRepository(),
                    preferences = PreferencesManager(app),
                    supabaseMirror = SupabaseMirrorClient(),
                    currentUserId = currentUserId,
                    supabaseBearerTokenProvider = tokenProvider
                )
            }
        }
    )

    val isProfileSetupDone by viewModel.isProfileSetupDone.collectAsStateWithLifecycle()
    val extendedProfile by viewModel.extendedProfileFlow.collectAsStateWithLifecycle()
    val isSavingProfile by viewModel.isSavingProfile.collectAsStateWithLifecycle()
    val workspaceState by viewModel.workspaceState.collectAsStateWithLifecycle()
    val themePreference by viewModel.themePreference.collectAsStateWithLifecycle()
    val biometricEnabled by viewModel.biometricLockEnabled.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val onboardingSeen by viewModel.onboardingSeen.collectAsStateWithLifecycle()
    val finFontStyle by viewModel.finFontStyle.collectAsStateWithLifecycle()
    val selectedFinRole by viewModel.selectedFinRole.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isAiStreaming by viewModel.isAiStreaming.collectAsStateWithLifecycle()
    val aiChatError by viewModel.aiChatError.collectAsStateWithLifecycle()
    val aiPlanState by viewModel.aiPlanState.collectAsStateWithLifecycle()
    val receiptScanState by viewModel.receiptScanState.collectAsStateWithLifecycle()

    var biometricUnlocked by remember(currentUserId) { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(biometricEnabled) {
        if (biometricEnabled && !biometricUnlocked && BiometricLockHelper.canAuthenticate(context)) {
            withFrameNanos { }
            delay(300)
            BiometricLockHelper.authenticate(
                activity = activity,
                onSuccess = {
                    biometricUnlocked = true
                    biometricError = null
                },
                onError = { err -> biometricError = err }
            )
        }
    }

    if (biometricEnabled && !biometricUnlocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = "Biometric Lock",
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("PocketCEO AI Locked", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = biometricError ?: "Verify your identity to access your business financials.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        BiometricLockHelper.authenticate(
                            activity = activity,
                            onSuccess = {
                                biometricUnlocked = true
                                biometricError = null
                            },
                            onError = { err -> biometricError = err }
                        )
                    },
                    modifier = Modifier.testTag("unlock_biometric_button")
                ) {
                    Text("Unlock")
                }
            }
        }
        return
    }

    // Gate new accounts behind Profile Setup Screen until completed
    when (isProfileSetupDone) {
        null -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }
        false -> {
            val prefilledProfile = remember(extendedProfile, currentUserDisplayName, currentUserEmail) {
                ExtendedAccountProfile(
                    ownerName = extendedProfile.ownerName.ifBlank { currentUserDisplayName },
                    businessName = extendedProfile.businessName,
                    industry = extendedProfile.industry,
                    currencySymbol = extendedProfile.currencySymbol,
                    taxRatePercent = extendedProfile.taxRatePercent,
                    monthlyGoal = extendedProfile.monthlyGoal,
                    subscriptionTier = extendedProfile.subscriptionTier,
                    email = extendedProfile.email.ifBlank { currentUserEmail }
                )
            }
            ProfileSetupScreen(
                initialEmail = currentUserEmail,
                initialProfile = prefilledProfile,
                isSaving = isSavingProfile,
                onCompleteSetup = viewModel::completeProfileSetup,
                onSignOut = {
                    signOut(credentialManager, preferences, scope)
                }
            )
            return
        }
        true -> Unit
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_DASHBOARD
    var opsInitialTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(workspaceState.statusBanner) {
        val msg = workspaceState.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    fun navigateTop(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar {
                        NAV_ITEMS.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTop(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag("nav_${item.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail {
                        Spacer(Modifier.height(12.dp))
                        NAV_ITEMS.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTop(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag("rail_${item.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD,
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    ) {
                        composable(ROUTE_DASHBOARD) {
                            DashboardScreen(
                                state = workspaceState,
                                onboardingSeen = onboardingSeen,
                                onLoadStarterWorkspace = viewModel::loadStarterWorkspace,
                                onDismissOnboarding = viewModel::dismissOnboarding,
                                onOpenFinAi = { navigateTop(ROUTE_FIN_AI) },
                                onOpenFinance = {
                                    opsInitialTab = 0
                                    navigateTop(ROUTE_OPERATIONS)
                                },
                                onOpenPos = {
                                    opsInitialTab = 1
                                    navigateTop(ROUTE_OPERATIONS)
                                },
                                onOpenInventory = {
                                    opsInitialTab = 2
                                    navigateTop(ROUTE_OPERATIONS)
                                },
                                onTriggerFinNotification = {
                                    viewModel.triggerFinBriefingNotification(context)
                                },
                                onMarkAlertRead = viewModel::markAlertRead
                            )
                        }

                        composable(ROUTE_FIN_AI) {
                            FinAiScreen(
                                selectedRole = selectedFinRole,
                                fontStyle = finFontStyle,
                                messages = chatMessages,
                                streamingReply = streamingReply,
                                isStreaming = isAiStreaming,
                                errorMessage = aiChatError,
                                planState = aiPlanState,
                                onSelectRole = viewModel::selectFinRole,
                                onSelectFontStyle = viewModel::setFinFontStyle,
                                onAskFin = viewModel::askFin,
                                onTogglePlanStep = viewModel::togglePlanStep,
                                onClearChat = viewModel::clearChat,
                                onGeneratePlan = viewModel::generateExecutiveActionPlan
                            )
                        }

                        composable(ROUTE_OPERATIONS) {
                            OperationsScreen(
                                state = workspaceState,
                                initialTab = opsInitialTab,
                                receiptScanState = receiptScanState,
                                onScanReceipt = viewModel::scanReceiptImage,
                                onResetReceiptScan = viewModel::resetReceiptScan,
                                onRecordTransaction = { title, type, cat, amt, status, party, notes ->
                                    viewModel.recordTransaction(title, type, cat, amt, status, party, notes, context)
                                },
                                onMarkTxPaid = viewModel::markTransactionPaid,
                                onAddProduct = viewModel::addProduct,
                                onAdjustStock = viewModel::adjustProductStock,
                                onPosCheckout = { prod, qty, cust ->
                                    viewModel.processPosCheckout(prod, qty, cust, context)
                                }
                            )
                        }

                        composable(ROUTE_PEOPLE) {
                            PeopleScreen(
                                state = workspaceState,
                                onAddCustomer = viewModel::addCustomer,
                                onAddEmployee = viewModel::addEmployee,
                                onUpdateAttendance = viewModel::updateAttendance,
                                onAskFinCrm = {
                                    viewModel.selectFinRole(com.example.data.ai.FinRole.MARKETING)
                                    viewModel.askFin("Analyze my top customers and suggest a loyalty campaign.")
                                    navigateTop(ROUTE_FIN_AI)
                                }
                            )
                        }

                        composable(ROUTE_REPORTS_SETTINGS) {
                            ReportsAndSettingsScreen(
                                state = workspaceState,
                                themePreference = themePreference,
                                biometricEnabled = biometricEnabled,
                                notificationsEnabled = notificationsEnabled,
                                onSelectTheme = viewModel::setThemePreference,
                                onToggleBiometric = { enable ->
                                    if (enable) biometricUnlocked = true
                                    viewModel.setBiometricLock(enable)
                                },
                                onToggleNotifications = viewModel::setNotificationsEnabled,
                                onUpdateProfile = viewModel::updateProfile,
                                onSyncNow = viewModel::syncNow,
                                onSignOut = {
                                    signOut(credentialManager, preferences, scope)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
