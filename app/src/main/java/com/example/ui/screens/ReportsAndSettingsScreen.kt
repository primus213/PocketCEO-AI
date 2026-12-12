package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.SUPER_ADMIN_EMAIL
import com.example.data.model.SubscriptionTier
import com.example.data.model.TxType
import com.example.data.repository.RestoreHistorySummary
import com.example.security.BiometricLockHelper
import com.example.security.CsvExportHelper
import com.example.ui.components.GlassCard
import com.example.ui.components.ZimbabweVectorEmblem
import com.example.ui.theme.ThemePreference
import com.example.ui.viewmodel.PocketCeoViewModel.Companion.formatNum
import com.example.ui.viewmodel.WorkspaceUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReportsAndSettingsScreen(
    state: WorkspaceUiState,
    themePreference: ThemePreference,
    biometricEnabled: Boolean,
    notificationsEnabled: Boolean,
    selectedLanguageCode: String,
    selectedCountryCode: String,
    isRestoringHistory: Boolean = false,
    lastRestoreSummary: RestoreHistorySummary? = null,
    onRestoreHistoryNow: () -> Unit = {},
    onExportFullBackupJson: () -> String = { "{}" },
    onSelectTheme: (ThemePreference) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onOpenTutorial: () -> Unit,
    onCheckExportQuota: (String) -> Boolean,
    onUpdateProfile: (
        ownerName: String,
        businessName: String,
        industry: String,
        currency: String,
        taxRate: Double,
        monthlyGoal: Double
    ) -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val cur = state.profile.currencySymbol
    val k = state.kpis
    val ext = state.extendedProfile
    val activeTier = state.effectiveTier()
    val quota = state.usageQuota
    val estimatedTax = (k.netProfit.coerceAtLeast(0.0) * (state.profile.taxRatePercent / 100.0))

    var ownerName by remember(ext.ownerName) { mutableStateOf(ext.ownerName) }
    var businessName by remember(state.profile.businessName) { mutableStateOf(state.profile.businessName) }
    var industry by remember(ext.industry) { mutableStateOf(ext.industry) }
    var currency by remember(state.profile.currencySymbol) { mutableStateOf(state.profile.currencySymbol) }
    var taxRate by remember(state.profile.taxRatePercent) { mutableStateOf(state.profile.taxRatePercent.toString()) }
    var monthlyGoal by remember(ext.monthlyGoal) { mutableStateOf(ext.monthlyGoal.toInt().toString()) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    if (showPrivacyDialog) {
        BackHandler { showPrivacyDialog = false }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onToggleNotifications(granted)
    }

    val categoryTotals = remember(state.transactions) {
        state.transactions
            .filter { it.typeEnum() == TxType.EXPENSE }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .entries
            .sortedByDescending { it.value }
            .take(5)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Reports, Plans & Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }

        // Financial & Tax Report Card (with Monthly Export Quota Enforcement)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Financial & Tax Summary", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (activeTier.maxMonthlyDocExports == Int.MAX_VALUE) {
                                "${quota.docExportsMonth} exports (50+)"
                            } else {
                                "${quota.docExportsMonth}/${activeTier.maxMonthlyDocExports} exports/mo"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    ReportLine("Gross Revenue", "$cur${formatNum(k.annualRevenue)}")
                    ReportLine("Operating Expenses", "$cur${formatNum(k.totalExpenses)}")
                    ReportLine("Net Profit", "$cur${formatNum(k.netProfit)}")
                    ReportLine("Net Margin", "${formatNum(k.grossMarginPercent)}%")
                    ReportLine("Daily Burn Rate", "$cur${formatNum(k.dailyBurnRate)}/day")
                    ReportLine("Estimated Cash Runway", "${k.cashRunwayDays} days")
                    ReportLine("Estimated Tax (${state.profile.taxRatePercent}%)", "$cur${formatNum(estimatedTax)}")
                    ReportLine("Inventory Asset Value", "$cur${formatNum(k.inventoryValue)}")

                    if (categoryTotals.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Top Expense Categories", style = MaterialTheme.typography.labelLarge)
                        categoryTotals.forEach { (cat, sum) ->
                            ReportLine(cat, "$cur${formatNum(sum)}")
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (onCheckExportQuota("PDF")) {
                                    CsvExportHelper.shareTransactionsPdf(
                                        context,
                                        state.profile.businessName,
                                        cur,
                                        state.profile.taxRatePercent,
                                        state.transactions
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_pdf_button")
                        ) {
                            Text("PDF")
                        }
                        OutlinedButton(
                            onClick = {
                                if (onCheckExportQuota("Excel")) {
                                    CsvExportHelper.shareTransactionsExcel(
                                        context,
                                        state.profile.businessName,
                                        state.transactions
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_excel_button")
                        ) {
                            Text("Excel")
                        }
                        OutlinedButton(
                            onClick = {
                                if (onCheckExportQuota("CSV")) {
                                    CsvExportHelper.shareTransactionsCsv(
                                        context,
                                        state.profile.businessName,
                                        state.transactions
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_csv_button")
                        ) {
                            Text("CSV")
                        }
                    }
                }
            }
        }

        // Cloud Data History Store, Restore & Full Backup Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Account History, Restore & Backup",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Your workspaces, wallets, ledger records, CRM contacts, and Fin AI conversation history are saved automatically and restored whenever you sign in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val s = lastRestoreSummary
                    if (s != null) {
                        ReportLine(
                            "Last Cloud Restore",
                            "${s.workspaces} workspaces · ${s.wallets} wallets · ${s.transactions} entries · ${s.chatMessages} chats"
                        )
                    } else {
                        ReportLine(
                            "Active Local Cache",
                            "${state.workspaces.size} workspaces · ${state.wallets.size} wallets · ${state.transactions.size} entries"
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRestoreHistoryNow,
                            enabled = !isRestoringHistory,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("restore_history_button")
                        ) {
                            if (isRestoringHistory) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isRestoringHistory) "Restoring..." else "Restore History")
                        }
                        OutlinedButton(
                            onClick = {
                                val json = onExportFullBackupJson()
                                CsvExportHelper.shareJsonBackup(
                                    context = context,
                                    businessName = state.profile.businessName,
                                    jsonContent = json
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_full_backup_button")
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("JSON Backup")
                        }
                    }
                }
            }
        }

        // Subscription Plans & Admin-Granted Entitlement Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = "Current Plan: ${activeTier.displayName}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val expiryText = if (activeTier == SubscriptionTier.FREE) {
                                "Free starter entitlement · Expired plans depreciate automatically to Free"
                            } else if (ext.subscriptionExpiresAtMillis > 0L) {
                                val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(ext.subscriptionExpiresAtMillis))
                                "${ext.billingCycle.label} · Valid until $dateStr (granted by ${ext.grantedByAdminEmail.ifBlank { SUPER_ADMIN_EMAIL }})"
                            } else {
                                "Active (${ext.billingCycle.label})"
                            }
                            Text(
                                text = expiryText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    ReportLine(
                        "Workspaces",
                        "${state.workspaces.size} / ${if (activeTier.maxWorkspaces == Int.MAX_VALUE) "Unlimited" else activeTier.maxWorkspaces}"
                    )
                    ReportLine(
                        "AI Daily Chats",
                        "${quota.aiChatsToday} / ${if (activeTier.isUnlimitedAi()) "Unlimited" else activeTier.maxAiDailyChats}"
                    )
                    ReportLine(
                        "AI Monthly Chats",
                        "${quota.aiChatsMonth} / ${if (activeTier.isUnlimitedAi()) "Unlimited" else activeTier.maxAiMonthlyChats}"
                    )
                    ReportLine(
                        "Doc Exports (Month)",
                        "${quota.docExportsMonth} / ${if (activeTier.maxMonthlyDocExports == Int.MAX_VALUE) "50+" else activeTier.maxMonthlyDocExports}"
                    )

                    HorizontalDivider()
                    Text("Available Subscription Plans (1 Month or 1 Year)", style = MaterialTheme.typography.labelLarge)
                    SubscriptionTier.entries.forEach { tier ->
                        val isCurrent = tier == activeTier
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = tier.displayName + if (isCurrent) " (Active)" else "",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val priceLabel = when (tier) {
                                        SubscriptionTier.FREE -> "$0"
                                        SubscriptionTier.STANDARD -> "$5/mo · $58/yr (Save 2%)"
                                        SubscriptionTier.PRO -> "$15/mo · $180/yr"
                                        SubscriptionTier.PREMIUM -> "$25/mo · $300/yr"
                                        SubscriptionTier.ENTERPRISE -> "Custom Pricing"
                                    }
                                    Text(
                                        text = priceLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = tier.summaryText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = "Upgrades are verified and activated solely by administrator $SUPER_ADMIN_EMAIL via the PocketCEO Web Portal. Tap Sync below after an upgrade is granted.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Security, Language, Tutorial & Theme Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Security, Language & Preferences", style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("Biometric App Lock", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (BiometricLockHelper.canAuthenticate(context))
                                        "Require fingerprint or device unlock on open"
                                    else "Configure screen lock in device settings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = biometricEnabled,
                            onCheckedChange = { wantEnable ->
                                if (!wantEnable || BiometricLockHelper.canAuthenticate(context)) {
                                    onToggleBiometric(wantEnable)
                                }
                            },
                            modifier = Modifier.testTag("biometric_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("Real-Time Push Notifications", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Wallet closing updates, new ledger records, to-dos & low stock",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = notificationsEnabled,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onToggleNotifications(wantEnable)
                                }
                            },
                            modifier = Modifier.testTag("notifications_switch")
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenLanguagePicker,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_language_button")
                    ) {
                        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("App Language & Country ($selectedLanguageCode · $selectedCountryCode)")
                    }

                    OutlinedButton(
                        onClick = onOpenTutorial,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_tutorial_button")
                    ) {
                        Icon(Icons.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Interactive App Tutorial Cards")
                    }

                    Text("Appearance", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ThemePreference.entries) { pref ->
                            FilterChip(
                                selected = themePreference == pref,
                                onClick = { onSelectTheme(pref) },
                                label = { Text(pref.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                modifier = Modifier.testTag("theme_${pref.name.lowercase()}")
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onSyncNow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sync_now_button")
                    ) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sync Cloud, Offline Queue & Subscription")
                    }

                    OutlinedButton(
                        onClick = { showPrivacyDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("privacy_controls_button")
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Terms, Privacy Policy & Data Controls")
                    }
                }
            }
        }

        // Account Profile Card (No fake self-upgrade tier chips)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Founder & Organization Profile", style = MaterialTheme.typography.titleMedium)
                    if (ext.email.isNotBlank()) {
                        Text(
                            text = "Synced Email: ${ext.email}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedTextField(
                        value = ownerName,
                        onValueChange = { ownerName = it },
                        label = { Text("Founder / CEO Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it },
                        label = { Text("Business / Organization Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = industry,
                        onValueChange = { industry = it },
                        label = { Text("Categories / Sectors") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = currency,
                            onValueChange = { currency = it.take(5) },
                            label = { Text("Default Currency") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = taxRate,
                            onValueChange = { taxRate = it },
                            label = { Text("Tax Rate %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = monthlyGoal,
                        onValueChange = { monthlyGoal = it },
                        label = { Text("Monthly Revenue Goal ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            onUpdateProfile(
                                ownerName,
                                businessName,
                                industry,
                                currency.ifBlank { "$" },
                                taxRate.toDoubleOrNull() ?: 15.0,
                                monthlyGoal.toDoubleOrNull() ?: 10_000.0
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Profile Settings")
                    }
                }
            }
        }

        // Contact & Support
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Contact & Support", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Developed by Vincent Ganiza (Traxxion Tech) · Founder of PocketCEO LLC",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ContactRow(Icons.Rounded.Language, "traxxiontech.com") {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://traxxiontech.com")))
                    }
                    ContactRow(Icons.Rounded.Email, "ceo@stinger.co.zw · $SUPER_ADMIN_EMAIL") {
                        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPER_ADMIN_EMAIL")))
                    }
                    ContactRow(Icons.Rounded.Phone, "WhatsApp +263 71 685 7999 · Call +263 78 007 8177") {
                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+263780078177")))
                    }
                    ContactRow(Icons.Rounded.Language, "GitHub: github.com/LGT09 · Telegram: @traxxion") {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/LGT09")))
                    }
                    Text(
                        text = "LinkedIn: Vincent Ganiza · Facebook: Traxxion Tech",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ZimbabweVectorEmblem()
                        Text(
                            text = "© 2026 PocketCEO AI. Developed by Traxxion Tech. Proudly Made in Zimbabwe. All Rights Reserved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("Strict Terms, Privacy & Guidelines") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "PocketCEO AI protects your financial ledger and chat history using Google Sign-In and Email account isolation, encrypted HTTPS/TLS channels, and protected offline device caching.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Subscription Expiration: Upgrades granted by $SUPER_ADMIN_EMAIL expire after 1 month or 1 year and depreciate automatically back to Free.\n" +
                            "• Data Portability: Export full records anytime via PDF, Excel, or CSV.\n" +
                            "• Account & Deletion Requests: Contact $SUPER_ADMIN_EMAIL or visit traxxiontech.com.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPrivacyDialog = false
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://traxxiontech.com")))
                    }
                ) {
                    Text("Visit Website")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun ReportLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ContactRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
