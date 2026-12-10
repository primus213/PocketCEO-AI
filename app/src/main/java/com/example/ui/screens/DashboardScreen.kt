package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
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
import com.example.ui.components.FinGlyphKind
import com.example.ui.components.FinGummyGlyphBadge
import com.example.ui.components.FinMascotGuideCard
import com.example.ui.components.FinOutlineVectorGlyph
import com.example.ui.components.GlassCard
import com.example.ui.components.HealthScoreGauge
import com.example.ui.components.InteractiveCashFlowChart
import com.example.ui.viewmodel.PocketCeoViewModel.Companion.formatNum
import com.example.ui.viewmodel.WorkspaceUiState

@Composable
fun DashboardScreen(
    state: WorkspaceUiState,
    onboardingSeen: Boolean,
    onLoadStarterWorkspace: () -> Unit,
    onDismissOnboarding: () -> Unit,
    onOpenFinAi: () -> Unit,
    onOpenFinance: () -> Unit,
    onOpenPos: () -> Unit,
    onOpenInventory: () -> Unit,
    onTriggerFinNotification: () -> Unit,
    onMarkAlertRead: (String) -> Unit
) {
    val cur = state.profile.currencySymbol
    val kpis = state.kpis
    val ext = state.extendedProfile
    val isEmpty = state.transactions.isEmpty() && state.products.isEmpty()
    val goalTarget = ext.monthlyGoal.coerceAtLeast(1.0)
    val goalProgress = (kpis.monthlyRevenue / goalTarget).toFloat().coerceIn(0f, 1f)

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
                        if (ext.ownerName.isNotBlank()) append("CEO: ${ext.ownerName} · ")
                        append(ext.industry)
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AssistChip(
                    onClick = onTriggerFinNotification,
                    label = { Text("Pulse Alert") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = "Send Fin Pulse Alert",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("pulse_alert_button")
                )
            }
        }

        item {
            AnimatedVisibility(visible = isEmpty && !onboardingSeen) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Welcome to PocketCEO AI",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Start with an empty ledger for your own business, or load a starter retail workspace to explore Fin's analytics immediately.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onLoadStarterWorkspace,
                                modifier = Modifier.testTag("load_starter_button")
                            ) {
                                Text("Load Starter Workspace")
                            }
                            OutlinedButton(
                                onClick = onDismissOnboarding,
                                modifier = Modifier.testTag("start_blank_button")
                            ) {
                                Text("Start Blank")
                            }
                        }
                    }
                }
            }
        }

        item {
            val tipText = when {
                kpis.lowStockCount > 0 ->
                    "${kpis.lowStockCount} SKU(s) are running low. Review reorder points or ask Fin to forecast stock."
                kpis.outstandingInvoices > 0.0 ->
                    "You have $cur${formatNum(kpis.outstandingInvoices)} in pending invoices. Tap Operations to track collections."
                else ->
                    "Net profit stands at $cur${formatNum(kpis.netProfit)}. Ask Fin how to expand margins this month."
            }
            FinMascotGuideCard(
                title = "Fin · AI Business Partner",
                tip = tipText,
                actionLabel = "Ask Fin",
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
                            text = "Business Health & Cash Flow",
                            style = MaterialTheme.typography.titleMedium
                        )
                        MetricLine("Net Profit", "$cur${formatNum(kpis.netProfit)}", MaterialTheme.colorScheme.secondary)
                        MetricLine("Operating Cash Flow", "$cur${formatNum(kpis.cashFlow)}", MaterialTheme.colorScheme.primary)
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
                    text = "Alerts & Fin Insights",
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
                            text = "No active alerts. Fin monitors low stock, unpaid invoices, and cash flow shifts automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.alerts.take(5).size, key = { state.alerts[it].id }) { index ->
                val alert = state.alerts[index]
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
