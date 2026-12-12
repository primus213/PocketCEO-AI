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
import com.example.data.model.GlobalLocaleCatalog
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
import com.example.ui.components.AppTutorialDialog
import com.example.ui.components.CrashRecoveryScreen
import com.example.ui.components.CreateWalletDialog
import com.example.ui.components.CreateWorkspaceDialog
import com.example.ui.components.FirstLaunchLanguageScreen
import com.example.ui.components.LanguageCountryPickerDialog
import com.example.ui.components.PocketCeoLandingScreen
import com.example.ui.components.StrictTermsGateScreen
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
import kotlinx.coroutines.flow.map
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

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    trySend(currentUser)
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
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { FinNotificationHelper.ensureChannel(applicationContext) }
                .onFailure { CrashDiagnosticLogger.recordWarning("Notification", "Channel init failed", it) }
        }

        setContent {
            val prefs = remember { PreferencesManager(applicationContext) }
            val scope = rememberCoroutineScope()
            val themePref by prefs.themePreference.collectAsStateWithLifecycle(
                initialValue = com.example.ui.theme.ThemePreference.SYSTEM
            )
            val pendingCrash by CrashDiagnosticLogger.pendingPreviousCrash.collectAsStateWithLifecycle()
            val firstLaunchLangDone by remember(prefs) {
                prefs.firstLaunchLanguageDone.map<Boolean, Boolean?> { it }
            }.collectAsStateWithLifecycle(initialValue = null)
            val strictTermsAccepted by remember(prefs) {
                prefs.strictTermsAccepted.map<Boolean, Boolean?> { it }
            }.collectAsStateWithLifecycle(initialValue = null)
            val currentLang by prefs.selectedLanguageCode.collectAsStateWithLifecycle(initialValue = "en")
            val currentCountry by prefs.selectedCountryCode.collectAsStateWithLifecycle(initialValue = "ZW")
            var reopenLanguageScreen by remember { mutableStateOf(false) }

            PocketCeoTheme(themePreference = themePref) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val crashText = pendingCrash
                    when {
                        // Crash-only trigger: only shown when the previous session crashed
                        !crashText.isNullOrBlank() -> {
                            CrashRecoveryScreen(
                                crashReport = crashText,
                                onContinueToApp = { CrashDiagnosticLogger.dismissPendingCrashBanner() }
                            )
                        }
                        firstLaunchLangDone == null || strictTermsAccepted == null -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        firstLaunchLangDone == false || reopenLanguageScreen -> {
                            FirstLaunchLanguageScreen(
                                currentLanguageCode = currentLang,
                                currentCountryCode = currentCountry,
                                onConfirmLanguage = { lang, country ->
                                    scope.launch {
                                        prefs.setLanguageAndCountry(lang, country, markFirstLaunchDone = true)
                                        reopenLanguageScreen = false
                                    }
                                }
                            )
                        }
                        strictTermsAccepted == false -> {
                            StrictTermsGateScreen(
                                onAcceptTerms = {
                                    scope.launch { prefs.setStrictTermsAccepted(true) }
                                },
                                onChangeLanguage = { reopenLanguageScreen = true }
                            )
                        }
                        else -> {
                            AppNavigation(activity = this@MainActivity, preferences = prefs)
                        }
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
    val scope = rememberCoroutineScope()
    val authFlow = remember(auth) { auth?.authStateFlow() ?: flowOf(null) }
    val firebaseUser by authFlow.collectAsStateWithLifecycle(initialValue = auth?.currentUser)
    var forcedFirebaseUser by remember(auth) { mutableStateOf(auth?.currentUser) }
    LaunchedEffect(firebaseUser) {
        forcedFirebaseUser = firebaseUser
    }

    val supabaseSession by preferences.supabaseSession.collectAsStateWithLifecycle(initialValue = null)
    val effectiveFirebaseUser = firebaseUser ?: forcedFirebaseUser

    val activeUserId = effectiveFirebaseUser?.uid ?: supabaseSession?.userId
    val activeEmail = effectiveFirebaseUser?.email ?: supabaseSession?.email.orEmpty()
    val activeDisplayName = effectiveFirebaseUser?.displayName ?: supabaseSession?.fullName.orEmpty()

    val currentLang by preferences.selectedLanguageCode.collectAsStateWithLifecycle(initialValue = "en")
    val currentCountry by preferences.selectedCountryCode.collectAsStateWithLifecycle(initialValue = "ZW")
    var authEntryCreateMode by remember { mutableStateOf<Boolean?>(null) }
    var showLandingLanguagePicker by remember { mutableStateOf(false) }
    var showLandingTutorial by remember { mutableStateOf(false) }

    if (activeUserId == null) {
        val createMode = authEntryCreateMode
        if (createMode == null) {
            PocketCeoLandingScreen(
                selectedLanguageCode = currentLang,
                selectedCountryCode = currentCountry,
                onSignInClick = { authEntryCreateMode = false },
                onCreateAccountClick = { authEntryCreateMode = true },
                onOpenLanguage = { showLandingLanguagePicker = true },
                onOpenTutorial = { showLandingTutorial = true }
            )
            if (showLandingLanguagePicker) {
                LanguageCountryPickerDialog(
                    currentLanguageCode = currentLang,
                    currentCountryCode = currentCountry,
                    onSelect = { lang, country ->
                        scope.launch { preferences.setLanguageAndCountry(lang, country, markFirstLaunchDone = true) }
                    },
                    onDismiss = { showLandingLanguagePicker = false }
                )
            }
            if (showLandingTutorial) {
                AppTutorialDialog(
                    onDismiss = { showLandingTutorial = false }
                )
            }
        } else {
            AuthScreen(
                initialCreateAccountMode = createMode,
                onBackToLanding = { authEntryCreateMode = null },
                onAuthSuccess = {
                    val refreshed = safeFirebaseAuth(activity)
                    forcedFirebaseUser = refreshed?.currentUser ?: auth?.currentUser
                }
            )
        }
    } else {
        LaunchedEffect(activeUserId) {
            authEntryCreateMode = null
        }
        key(activeUserId) {
            PocketCeoApp(
                currentUserId = activeUserId,
                currentUserEmail = activeEmail,
                currentUserDisplayName = activeDisplayName,
                supabaseSession = supabaseSession,
                preferences = preferences,
                activity = activity,
                onSignedOut = { forcedFirebaseUser = null }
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
    activity: FragmentActivity,
    onSignedOut: () -> Unit = {}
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
                    currentUserEmail = currentUserEmail,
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
    val selectedLanguageCode by viewModel.selectedLanguageCode.collectAsStateWithLifecycle()
    val selectedCountryCode by viewModel.selectedCountryCode.collectAsStateWithLifecycle()
    val tutorialSeen by viewModel.tutorialSeen.collectAsStateWithLifecycle()
    val finFontStyle by viewModel.finFontStyle.collectAsStateWithLifecycle()
    val selectedFinRole by viewModel.selectedFinRole.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isAiStreaming by viewModel.isAiStreaming.collectAsStateWithLifecycle()
    val aiChatError by viewModel.aiChatError.collectAsStateWithLifecycle()
    val aiPlanState by viewModel.aiPlanState.collectAsStateWithLifecycle()
    val receiptScanState by viewModel.receiptScanState.collectAsStateWithLifecycle()
    val productScanState by viewModel.productScanState.collectAsStateWithLifecycle()
    val isRestoringHistory by viewModel.isRestoringHistory.collectAsStateWithLifecycle()
    val lastRestoreSummary by viewModel.lastRestoreSummary.collectAsStateWithLifecycle()
    val isGeneratingTodos by viewModel.isGeneratingTodos.collectAsStateWithLifecycle()
    val isDiagnosingWallet by viewModel.isDiagnosingWallet.collectAsStateWithLifecycle()
    val walletDiagnosisPreview by viewModel.walletDiagnosisPreview.collectAsStateWithLifecycle()
    val isDraftingLedger by viewModel.isDraftingLedger.collectAsStateWithLifecycle()

    var biometricUnlocked by remember(currentUserId) { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }

    var showTutorialDialog by remember { mutableStateOf(false) }
    var showCreateWorkspaceDialog by remember { mutableStateOf(false) }
    var showCreateWalletDialog by remember { mutableStateOf(false) }
    var showLanguagePickerDialog by remember { mutableStateOf(false) }

    val localizedStrings = remember(selectedLanguageCode) {
        GlobalLocaleCatalog.stringsFor(selectedLanguageCode)
    }

    val navItems = remember(localizedStrings) {
        listOf(
            NavItem(ROUTE_DASHBOARD, localizedStrings.navHome, Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
            NavItem(ROUTE_FIN_AI, localizedStrings.navFinAi, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
            NavItem(ROUTE_OPERATIONS, localizedStrings.navOperate, Icons.Filled.Storefront, Icons.Outlined.Storefront),
            NavItem(ROUTE_PEOPLE, localizedStrings.navPeople, Icons.Filled.Groups, Icons.Outlined.Groups),
            NavItem(ROUTE_REPORTS_SETTINGS, localizedStrings.navHub, Icons.Filled.Analytics, Icons.Outlined.Analytics)
        )
    }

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
                    customCategories = extendedProfile.customCategories,
                    currencySymbol = extendedProfile.currencySymbol,
                    taxRatePercent = extendedProfile.taxRatePercent,
                    monthlyGoal = extendedProfile.monthlyGoal,
                    subscriptionTier = extendedProfile.subscriptionTier,
                    billingCycle = extendedProfile.billingCycle,
                    subscriptionExpiresAtMillis = extendedProfile.subscriptionExpiresAtMillis,
                    grantedByAdminEmail = extendedProfile.grantedByAdminEmail,
                    email = extendedProfile.email.ifBlank { currentUserEmail },
                    photoUrl = extendedProfile.photoUrl
                )
            }
            ProfileSetupScreen(
                initialEmail = currentUserEmail,
                initialProfile = prefilledProfile,
                isSaving = isSavingProfile,
                onCompleteSetup = viewModel::completeProfileSetup,
                onSignOut = {
                    signOut(credentialManager, preferences, scope, onSignOutComplete = onSignedOut)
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
                        navItems.forEach { item ->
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
                        navItems.forEach { item ->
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
                                strings = localizedStrings,
                                isGeneratingTodos = isGeneratingTodos,
                                isDiagnosingWallet = isDiagnosingWallet,
                                walletDiagnosisPreview = walletDiagnosisPreview,
                                onSelectWorkspace = viewModel::selectWorkspace,
                                onSelectWallet = viewModel::selectWallet,
                                onOpenCreateWorkspace = { showCreateWorkspaceDialog = true },
                                onOpenCreateWallet = { showCreateWalletDialog = true },
                                onOpenTutorial = { showTutorialDialog = true },
                                onGenerateWeeklyTodos = { viewModel.generateWeeklyTodosForActiveWallet(context) },
                                onUpdateTodoStatus = { todoId, status ->
                                    viewModel.updateTodoStatus(todoId, status, context)
                                },
                                onDiagnoseActiveWallet = { viewModel.diagnoseActiveWalletWithAi(context) },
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
                                effectiveTier = workspaceState.effectiveTier(),
                                usageQuota = workspaceState.usageQuota,
                                aiEngineLabel = viewModel.activeAiEngineLabel(),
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
                                productScanState = productScanState,
                                isDraftingLedger = isDraftingLedger,
                                onDraftLedgerWithAi = viewModel::draftLedgerEntryWithAi,
                                onCheckExportQuota = { fmt -> viewModel.canExportAndConsume(fmt, context) },
                                onScanReceipt = viewModel::scanReceiptImage,
                                onResetReceiptScan = viewModel::resetReceiptScan,
                                onScanProductLabel = viewModel::scanProductLabelImage,
                                onResetProductScan = viewModel::resetProductScan,
                                onAskFinInvoiceFollowUp = { tx ->
                                    val curSym = workspaceState.activeWallet()?.currencySymbol ?: workspaceState.profile.currencySymbol
                                    viewModel.selectFinRole(com.example.data.ai.FinRole.ACCOUNTANT)
                                    viewModel.askFin(
                                        "Draft a polite, professional payment follow-up reminder and cash recovery plan for ${tx.txType} '${tx.title}' ($curSym${PocketCeoViewModel.formatNum(tx.amount)}, status ${tx.status}, party ${tx.counterparty ?: "Client"})."
                                    )
                                    navigateTop(ROUTE_FIN_AI)
                                },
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
                                selectedLanguageCode = selectedLanguageCode,
                                selectedCountryCode = selectedCountryCode,
                                isRestoringHistory = isRestoringHistory,
                                lastRestoreSummary = lastRestoreSummary,
                                onRestoreHistoryNow = viewModel::restoreHistoryNow,
                                onExportFullBackupJson = viewModel::buildFullHistoryJsonBackup,
                                onSelectTheme = viewModel::setThemePreference,
                                onToggleBiometric = { enable ->
                                    if (enable) biometricUnlocked = true
                                    viewModel.setBiometricLock(enable)
                                },
                                onToggleNotifications = viewModel::setNotificationsEnabled,
                                onOpenLanguagePicker = { showLanguagePickerDialog = true },
                                onOpenTutorial = { showTutorialDialog = true },
                                onCheckExportQuota = { fmt -> viewModel.canExportAndConsume(fmt, context) },
                                onUpdateProfile = viewModel::updateProfile,
                                onSyncNow = viewModel::syncNow,
                                onSignOut = {
                                    signOut(credentialManager, preferences, scope, onSignOutComplete = onSignedOut)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (!tutorialSeen || showTutorialDialog) {
        AppTutorialDialog(
            onDismiss = {
                showTutorialDialog = false
                viewModel.markTutorialSeen(true)
            }
        )
    }

    if (showCreateWorkspaceDialog) {
        CreateWorkspaceDialog(
            existingCount = workspaceState.workspaces.size,
            maxWorkspaces = workspaceState.effectiveTier().maxWorkspaces,
            defaultCategories = workspaceState.extendedProfile.customCategories,
            onDismiss = { showCreateWorkspaceDialog = false },
            onCreate = { name, kind, cats ->
                viewModel.createWorkspace(name, kind, cats, context)
            }
        )
    }

    if (showCreateWalletDialog) {
        CreateWalletDialog(
            workspaces = workspaceState.workspaces,
            wallets = workspaceState.wallets,
            initialWorkspaceId = workspaceState.activeWorkspaceId,
            defaultCountryCode = selectedCountryCode,
            onDismiss = { showCreateWalletDialog = false },
            onCreateWallet = { wallet ->
                viewModel.createWallet(wallet, context)
            }
        )
    }

    if (showLanguagePickerDialog) {
        LanguageCountryPickerDialog(
            currentLanguageCode = selectedLanguageCode,
            currentCountryCode = selectedCountryCode,
            onSelect = viewModel::setLanguageAndCountry,
            onDismiss = { showLanguagePickerDialog = false }
        )
    }
}
