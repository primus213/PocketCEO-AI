package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.LocalizedUiStrings
import com.example.data.model.TodoStatus
import com.example.ui.components.FinGlyphKind
import com.example.ui.components.FinGummyGlyphBadge
import com.example.ui.components.FinMascotGuideCard
import com.example.ui.components.FinOutlineVectorGlyph
import com.example.ui.components.GlassCard
import com.example.ui.components.GrowthVsFailureBarChartCard
import com.example.ui.components.HealthScoreGauge
import com.example.ui.components.InteractiveCashFlowChart
import com.example.ui.components.WalletPieChartCard
import com.example.ui.components.WalletPostClosingCard
import com.example.ui.components.WeeklyWalletTodoCard
import com.example.ui.viewmodel.PocketCeoViewModel.Companion.formatNum
import com.example.ui.viewmodel.WorkspaceUiState

@Composable
fun DashboardScreen(
    state: WorkspaceUiState,
    strings: LocalizedUiStrings,
    isGeneratingTodos: Boolean,
    isDiagnosingWallet: Boolean,
    walletDiagnosisPreview: String?,
    onSelectWorkspace: (String) -> Unit,
    onSelectWallet: (String) -> Unit,
    onOpenCreateWorkspace: () -> Unit,
    onOpenCreateWallet: () -> Unit,
    onOpenTutorial: () -> Unit,
    onGenerateWeeklyTodos: () -> Unit,
    onUpdateTodoStatus: (String, TodoStatus) -> Unit,
    onDiagnoseActiveWallet: () -> Unit,
    onOpenFinAi: () -> Unit,
    onOpenFinance: () -> Unit,
    onOpenPos: () -> Unit,
    onOpenInventory: () -> Unit,
    onTriggerFinNotification: () -> Unit,
    onMarkAlertRead: (String) -> Unit
) {
    val activeWallet = state.activeWallet()
    val activeWorkspace = state.activeWorkspace()
    val cur = activeWallet?.currencySymbol ?: state.profile.currencySymbol
    val kpis = state.kpis
    val ext = state.extendedProfile
    val goalTarget = ext.monthlyGoal.coerceAtLeast(1.0)
    val goalProgress = (kpis.monthlyRevenue / goalTarget).toFloat().coerceIn(0f, 1f)
    val workspaceWallets = state.wallets.filter { activeWorkspace != null && it.workspaceId == activeWorkspace.id }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.profile.businessName,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    val subtitle = buildString {
                        if (ext.ownerName.isNotBlank()) append("Founder: ${ext.ownerName} · ")
                        append("${state.effectiveTier().displayName} Plan")
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = onOpenTutorial,
                        label = { Text("Guide") },
                        leadingIcon = {
                            Icon(Icons.Rounded.HelpOutline, contentDescription = "App Tutorial", modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("open_tutorial_chip")
                    )
                    AssistChip(
                        onClick = onTriggerFinNotification,
                        label = { Text("Pulse") },
                        leadingIcon = {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = "Send Fin Pulse Alert", modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("pulse_alert_button")
                    )
                }
            }
        }

        // Workspaces & Wallets Switcher / Generator (Strictly Real User Data)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Workspaces, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "${strings.workspacesTitle} (${state.workspaces.size}/${if (state.effectiveTier().maxWorkspaces == Int.MAX_VALUE) "∞" else state.effectiveTier().maxWorkspaces})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TextButton(
                            onClick = onOpenCreateWorkspace,
                            modifier = Modifier.testTag("dashboard_create_workspace_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.newWorkspaceCta)
                        }
                    }

                    if (state.workspaces.isEmpty()) {
                        Text(
                            text = "No workspaces created yet. Create a Domestic or Business workspace (each holds 2 wallets with any world currency & real opening balances).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenCreateWorkspace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("empty_create_workspace_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.newWorkspaceCta)
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.workspaces, key = { it.id }) { ws ->
                                val count = state.wallets.count { it.workspaceId == ws.id }
                                FilterChip(
                                    selected = ws.id == activeWorkspace?.id,
                                    onClick = { onSelectWorkspace(ws.id) },
                                    label = { Text("${ws.name} (${ws.kindEnum().label} · $count/${ws.maxWallets})") },
                                    modifier = Modifier.testTag("workspace_chip_${ws.id}")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "${strings.walletsTitle} (${workspaceWallets.size}/${activeWorkspace?.maxWallets ?: 2})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            TextButton(
                                onClick = onOpenCreateWallet,
                                modifier = Modifier.testTag("dashboard_create_wallet_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.newWalletCta)
                            }
                        }

                        if (workspaceWallets.isEmpty()) {
                            OutlinedButton(
                                onClick = onOpenCreateWallet,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("empty_create_wallet_btn")
                            ) {
                                Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Wallet to ${activeWorkspace?.name ?: "Workspace"}")
                            }
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(workspaceWallets, key = { it.id }) { wallet ->
                                    FilterChip(
                                        selected = wallet.id == activeWallet?.id,
                                        onClick = { onSelectWallet(wallet.id) },
                                        label = {
                                            Text("${wallet.name} · ${wallet.currencyCode} (${wallet.typeEnum().label})")
                                        },
                                        modifier = Modifier.testTag("wallet_chip_${wallet.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Wallet Closing Analytics, Pie Chart, Growth vs Failure Bars & Weekly AI To-Dos
        if (activeWallet != null) {
            item {
                WalletPostClosingCard(
                    wallet = activeWallet,
                    transactions = state.transactions,
                    title = strings.closingResultsTitle,
                    isDiagnosing = isDiagnosingWallet,
                    aiDiagnosisPreview = walletDiagnosisPreview,
                    onAskFinDiagnose = onDiagnoseActiveWallet
                )
            }
            item {
                WalletPieChartCard(
                    wallet = activeWallet,
                    transactions = state.transactions
                )
            }
            item {
                GrowthVsFailureBarChartCard(
                    wallet = activeWallet,
                    transactions = state.transactions,
                    todos = state.walletTodos
                )
            }
            item {
                WeeklyWalletTodoCard(
                    wallet = activeWallet,
                    todos = state.walletTodos,
                    title = strings.weeklyTodoTitle,
                    isGenerating = isGeneratingTodos,
                    onGenerateWeeklyTodos = onGenerateWeeklyTodos,
                    onUpdateTodoStatus = onUpdateTodoStatus
                )
            }
        }

        item {
            val tipText = when {
                activeWallet == null ->
                    "Create a Workspace and Wallet with your real capital, income, expenses & currency to unlock Fin AI analytics."
                kpis.lowStockCount > 0 ->
                    "${kpis.lowStockCount} SKU(s) are running low. Ask Fin to forecast stock replenishment."
                kpis.outstandingInvoices > 0.0 ->
                    "You have $cur${formatNum(kpis.outstandingInvoices)} in pending invoices. Tap Operate to collect."
                else ->
                    "Net profit in ${activeWallet.name} stands at $cur${formatNum(kpis.netProfit)}. Ask Fin how to grow before day ${activeWallet.closingCycleDays}."
            }
            FinMascotGuideCard(
                title = "Fin · AI Business Partner",
                tip = tipText,
                actionLabel = strings.askFinLabel,
                onAction = onOpenFinAi,
                modifier = Modifier.testTag("fin_guide_card")
            )
        }

        // Monthly Revenue Goal Tracker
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
                        Text(
                            text = "Monthly Goal Progress",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "$cur${formatNum(kpis.monthlyRevenue)} / $cur${formatNum(goalTarget)} (${(goalProgress * 100).toInt()}%)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { goalProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    HealthScoreGauge(score = kpis.healthScore)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Health & Cash Flow",
                            style = MaterialTheme.typography.titleMedium
                        )
                        MetricLine("Net Profit", "$cur${formatNum(kpis.netProfit)}", MaterialTheme.colorScheme.secondary)
                        MetricLine("Cash Flow (incl. capital)", "$cur${formatNum(kpis.cashFlow)}", MaterialTheme.colorScheme.primary)
                        MetricLine("Outstanding Invoices", "$cur${formatNum(kpis.outstandingInvoices)}", MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    QuickActionPill("POS Checkout", FinGlyphKind.POS_TERMINAL, "quick_pos_btn", onOpenPos)
                }
                item {
                    QuickActionPill("New Entry", FinGlyphKind.WALLET_3D, "quick_finance_btn", onOpenFinance)
                }
                item {
                    QuickActionPill("Inventory", FinGlyphKind.INVENTORY_CUBE, "quick_inventory_btn", onOpenInventory)
                }
                item {
                    QuickActionPill("Fin CEO", FinGlyphKind.FIN_SPARK, "quick_fin_btn", onOpenFinAi)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiSmallCard(
                        title = "Today / Weekly",
                        value = "$cur${formatNum(kpis.todayOrWeekDisplay())}",
                        subtitle = "Week: $cur${formatNum(kpis.weeklyRevenue)}",
                        glyph = FinGlyphKind.CHART_LINE,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiSmallCard(
                        title = "Total Revenue",
                        value = "$cur${formatNum(kpis.annualRevenue)}",
                        subtitle = "Expenses: $cur${formatNum(kpis.totalExpenses)}",
                        glyph = FinGlyphKind.WALLET_3D,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiSmallCard(
                        title = "Inventory Value",
                        value = "$cur${formatNum(kpis.inventoryValue)}",
                        subtitle = "${state.products.size} SKUs · ${kpis.lowStockCount} low",
                        glyph = FinGlyphKind.INVENTORY_CUBE,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiSmallCard(
                        title = "CRM & Team",
                        value = "${kpis.customerCount} Clients",
                        subtitle = "Staff Perf: ${kpis.avgEmployeePerformance}%",
                        glyph = FinGlyphKind.USERS_OUTLINE,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            InteractiveCashFlowChart(
                transactions = state.transactions,
                currencySymbol = cur
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Real-Time Alerts & Logs",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${state.alerts.count { !it.readFlag }} unread",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (state.alerts.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "No active alerts. Alerts trigger automatically on wallet creation, low stock, overdue invoices, and weekly to-dos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.alerts.take(6), key = { it.id }) { alert ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { if (!alert.readFlag) onMarkAlertRead(alert.id) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (alert.readFlag) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (alert.readFlag) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = alert.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (alert.readFlag) FontWeight.Normal else FontWeight.SemiBold
                            )
                            Text(
                                text = alert.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!alert.readFlag) {
                            TextButton(onClick = { onMarkAlertRead(alert.id) }) {
                                Text("Ack")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun com.example.ui.viewmodel.DashboardKpis.todayOrWeekDisplay(): Double =
    if (revenueToday > 0.0) revenueToday else weeklyRevenue

@Composable
private fun MetricLine(label: String, value: String, valueColor: Color) {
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
            color = valueColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    glyph: FinGlyphKind,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 2.dp,
        modifier = Modifier
            .height(48.dp)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FinOutlineVectorGlyph(
                kind = glyph,
                color = MaterialTheme.colorScheme.primary,
                accentColor = MaterialTheme.colorScheme.secondary,
                size = 18.dp
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun KpiSmallCard(
    title: String,
    value: String,
    subtitle: String,
    glyph: FinGlyphKind,
    tint: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FinGummyGlyphBadge(
                    kind = glyph,
                    tint = tint,
                    secondaryTint = MaterialTheme.colorScheme.secondary,
                    badgeSize = 30.dp
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
