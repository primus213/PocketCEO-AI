package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.example.data.model.SubscriptionTier
import com.example.data.model.TxType
import com.example.security.BiometricLockHelper
import com.example.security.CsvExportHelper
import com.example.ui.components.DebugErrorLogDialog
import com.example.ui.components.GlassCard
import com.example.ui.components.ZimbabweVectorEmblem
import com.example.ui.theme.ThemePreference
import com.example.ui.viewmodel.PocketCeoViewModel.Companion.formatNum
import com.example.ui.viewmodel.WorkspaceUiState

@Composable
fun ReportsAndSettingsScreen(
    state: WorkspaceUiState,
    themePreference: ThemePreference,
    biometricEnabled: Boolean,
    notificationsEnabled: Boolean,
    onSelectTheme: (ThemePreference) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onUpdateProfile: (
        ownerName: String,
        businessName: String,
        industry: String,
        currency: String,
        taxRate: Double,
        monthlyGoal: Double,
        tier: SubscriptionTier
    ) -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val cur = state.profile.currencySymbol
    val k = state.kpis
    val ext = state.extendedProfile
    val estimatedTax = (k.netProfit.coerceAtLeast(0.0) * (state.profile.taxRatePercent / 100.0))

    var ownerName by remember(ext.ownerName) { mutableStateOf(ext.ownerName) }
    var businessName by remember(state.profile.businessName) { mutableStateOf(state.profile.businessName) }
    var industry by remember(ext.industry) { mutableStateOf(ext.industry) }
    var currency by remember(state.profile.currencySymbol) { mutableStateOf(state.profile.currencySymbol) }
    var taxRate by remember(state.profile.taxRatePercent) { mutableStateOf(state.profile.taxRatePercent.toString()) }
    var monthlyGoal by remember(ext.monthlyGoal) { mutableStateOf(ext.monthlyGoal.toInt().toString()) }
    var selectedTier by remember(state.profile.subscriptionTier) { mutableStateOf(state.profile.tierEnum()) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showDebugLogsDialog by remember { mutableStateOf(false) }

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
                text = "Reports, Security & Hub",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }

        // Financial & Tax Report Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Financial & Tax Summary", style = MaterialTheme.typography.titleMedium)
                    ReportLine("Gross Revenue", "$cur${formatNum(k.annualRevenue)}")
                    ReportLine("Operating Expenses", "$cur${formatNum(k.totalExpenses)}")
                    ReportLine("Net Profit", "$cur${formatNum(k.netProfit)}")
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
                                CsvExportHelper.shareTransactionsPdf(
                                    context,
                                    state.profile.businessName,
                                    cur,
                                    state.profile.taxRatePercent,
                                    state.transactions
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_pdf_button")
                        ) {
                            Text("PDF")
                        }
                        OutlinedButton(
                            onClick = {
                                CsvExportHelper.shareTransactionsExcel(
                                    context,
                                    state.profile.businessName,
                                    state.transactions
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_excel_button")
                        ) {
                            Text("Excel")
                        }
                        OutlinedButton(
                            onClick = {
                                CsvExportHelper.shareTransactionsCsv(
                                    context,
                                    state.profile.businessName,
                                    state.transactions
                                )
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

        // Security, Theme & Sync Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Security, Notifications & Theme", style = MaterialTheme.typography.titleMedium)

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
                                Text("Fin Local Notifications", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Low stock, overdue invoices, and pulse updates",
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
                        Text("Sync Offline Queue & Cloud Status")
                    }

                    OutlinedButton(
                        onClick = { showPrivacyDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("privacy_controls_button")
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Privacy Policy & Data Controls")
                    }

                    OutlinedButton(
                        onClick = { showDebugLogsDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("debug_logs_button")
                    ) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("View Error Logs & Debug Symbols")
                    }
                }
            }
        }

        // Account Profile, Workspace & Subscription Plans
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Founder Profile, Business & Plan", style = MaterialTheme.typography.titleMedium)
                    if (ext.email.isNotBlank()) {
                        Text(
                            text = "Account: ${ext.email}",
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
                        label = { Text("Business Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = industry,
                        onValueChange = { industry = it },
                        label = { Text("Industry Sector") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = currency,
                            onValueChange = { currency = it.take(5) },
                            label = { Text("Currency") },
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

                    Text("Subscription Tier", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SubscriptionTier.entries) { tier ->
                            FilterChip(
                                selected = selectedTier == tier,
                                onClick = { selectedTier = tier },
                                label = { Text(tier.name) }
                            )
                        }
                    }
                    Text(
                        text = when (selectedTier) {
                            SubscriptionTier.FREE -> "Free: Basic bookkeeping, expense tracking, Fin starter usage"
                            SubscriptionTier.PRO -> "Pro: Unlimited Fin AI, forecasting, multi-device sync"
                            SubscriptionTier.BUSINESS -> "Business: Teams, inventory, payroll, CRM, advanced analytics"
                            SubscriptionTier.ENTERPRISE -> "Enterprise: Unlimited users, white-label options, API access"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            onUpdateProfile(
                                ownerName,
                                businessName,
                                industry,
                                currency.ifBlank { "$" },
                                taxRate.toDoubleOrNull() ?: 15.0,
                                monthlyGoal.toDoubleOrNull() ?: 10_000.0,
                                selectedTier
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Profile & Workspace Settings")
                    }
                }
            }
        }

        // Contact & Support + Traxxion Tech Attribution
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
                    ContactRow(Icons.Rounded.Email, "ceo@stinger.co.zw · traxxiontech@gmail.com") {
                        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:traxxiontech@gmail.com")))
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
            title = { Text("Privacy Policy & Data Controls") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "PocketCEO AI protects your financial ledger using Google Sign-In & Supabase Auth isolation, Firebase App Check, TLS encryption, and local SQLite persistence.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Data Portability: Export full records anytime via PDF, Excel, or CSV.\n" +
                            "• AI Processing: Prompts sent to Fin use secure execution without third-party ad tracking.\n" +
                            "• Account & Deletion Requests: Contact traxxiontech@gmail.com or visit traxxiontech.com.",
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

    if (showDebugLogsDialog) {
        DebugErrorLogDialog(onDismiss = { showDebugLogsDialog = false })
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
