package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.BusinessTransaction
import com.example.data.model.TodoStatus
import com.example.data.model.TxType
import com.example.data.model.WalletAccount
import com.example.data.model.WalletTodoItem
import com.example.ui.viewmodel.PocketCeoViewModel.Companion.formatNum

@Composable
fun WalletPostClosingCard(
    wallet: WalletAccount,
    transactions: List<BusinessTransaction>,
    title: String,
    isDiagnosing: Boolean,
    aiDiagnosisPreview: String?,
    onAskFinDiagnose: () -> Unit
) {
    val cur = wallet.currencySymbol
    val walletTxs = remember(transactions, wallet.id) {
        transactions.filter { it.walletId == wallet.id }
    }
    val totalInflows = remember(wallet, walletTxs) {
        walletTxs.filter { it.typeEnum() == TxType.INCOME || it.typeEnum() == TxType.INVOICE }
            .sumOf { it.amount }
            .let { if (it > 0.0) it else wallet.openingIncome }
    }
    val totalOutflows = remember(wallet, walletTxs) {
        walletTxs.filter { it.typeEnum() == TxType.EXPENSE || it.typeEnum() == TxType.LOAN }
            .sumOf { it.amount }
            .let { if (it > 0.0) it else wallet.openingExpenses }
    }

    val currentBalance = (wallet.openingCapital + totalInflows - totalOutflows)
    val netChange = currentBalance - wallet.openingCapital
    val pctDelta = if (wallet.openingCapital > 0.0) (netChange / wallet.openingCapital) * 100.0 else 0.0
    val isGain = netChange >= 0.0

    val now = System.currentTimeMillis()
    val elapsedDays = (((now - wallet.cycleStartMillis).coerceAtLeast(0L)) / 86_400_000L).toInt()
        .coerceIn(1, wallet.closingCycleDays.coerceAtLeast(1))
    val cycleProgress = (elapsedDays.toFloat() / wallet.closingCycleDays.coerceAtLeast(1).toFloat()).coerceIn(0.03f, 1f)
    val daysRemaining = (wallet.closingCycleDays - elapsedDays).coerceAtLeast(0)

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$title · ${wallet.name}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${wallet.typeEnum().label} · ${wallet.countryName} (${wallet.currencyCode})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isGain) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isGain) Icons.Rounded.TrendingUp else Icons.Rounded.TrendingDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (isGain) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "${if (isGain) "+" else ""}${"%.1f".format(pctDelta)}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isGain) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricMiniBlock("Opening Capital", "$cur${formatNum(wallet.openingCapital)}", MaterialTheme.colorScheme.onSurface)
                MetricMiniBlock("Current Balance", "$cur${formatNum(currentBalance)}", MaterialTheme.colorScheme.primary)
                MetricMiniBlock(
                    if (isGain) "Increased" else "Decreased",
                    "${if (isGain) "+" else ""}$cur${formatNum(netChange)}",
                    if (isGain) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Closing Day Cycle: Day $elapsedDays of ${wallet.closingCycleDays}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = if (daysRemaining == 0) "Closing Window Reached" else "$daysRemaining days left",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                LinearProgressIndicator(
                    progress = { cycleProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (isGain) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            OutlinedButton(
                onClick = onAskFinDiagnose,
                enabled = !isDiagnosing,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wallet_ai_diagnose_btn")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isDiagnosing) "Fin AI Analyzing Growth & Failures..." else "Ask Fin AI How to Fix & Scale This Wallet")
            }

            if (!aiDiagnosisPreview.isNullOrBlank()) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        RichFinMessageContent(
                            messageId = "wallet_diag_${wallet.id}",
                            rawText = aiDiagnosisPreview,
                            fontStyle = FinFontStyle.SANS,
                            onSubmitQuestionReply = {},
                            onTogglePlanStep = { _, _, _ -> }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricMiniBlock(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
fun WalletPieChartCard(
    wallet: WalletAccount,
    transactions: List<BusinessTransaction>
) {
    val cur = wallet.currencySymbol
    val walletTxs = remember(transactions, wallet.id) { transactions.filter { it.walletId == wallet.id } }
    val inflows = remember(wallet, walletTxs) {
        walletTxs.filter { it.typeEnum() == TxType.INCOME || it.typeEnum() == TxType.INVOICE }
            .sumOf { it.amount }
            .let { if (it > 0.0) it else wallet.openingIncome }
    }
    val outflows = remember(wallet, walletTxs) {
        walletTxs.filter { it.typeEnum() == TxType.EXPENSE || it.typeEnum() == TxType.LOAN }
            .sumOf { it.amount }
            .let { if (it > 0.0) it else wallet.openingExpenses }
    }
    val capital = wallet.openingCapital.coerceAtLeast(0.0)
    val total = (capital + inflows + outflows).coerceAtLeast(1.0)

    val capColor = MaterialTheme.colorScheme.primary
    val inColor = MaterialTheme.colorScheme.secondary
    val outColor = MaterialTheme.colorScheme.error

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Wallet Allocation Pie Chart (${wallet.currencyCode})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .size(132.dp)
                        .testTag("wallet_pie_chart")
                ) {
                    val strokeWidth = 30.dp.toPx()
                    val diameter = size.minDimension - strokeWidth
                    val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                    val arcSize = Size(diameter, diameter)

                    val slices = listOf(
                        capital to capColor,
                        inflows to inColor,
                        outflows to outColor
                    )
                    var startAngle = -90f
                    slices.forEach { (amount, sliceColor) ->
                        val sweep = ((amount / total) * 360.0).toFloat().coerceAtLeast(if (amount > 0.0) 4f else 0f)
                        if (sweep > 0f) {
                            drawArc(
                                color = sliceColor,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                            )
                            startAngle += sweep
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PieLegendRow("Opening Capital", "$cur${formatNum(capital)}", ((capital / total) * 100).toInt(), capColor)
                    PieLegendRow("Inflows / Revenue", "$cur${formatNum(inflows)}", ((inflows / total) * 100).toInt(), inColor)
                    PieLegendRow("Outflows / Costs", "$cur${formatNum(outflows)}", ((outflows / total) * 100).toInt(), outColor)
                }
            }
        }
    }
}

@Composable
private fun PieLegendRow(label: String, amountText: String, pct: Int, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text("$amountText ($pct%)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun GrowthVsFailureBarChartCard(
    wallet: WalletAccount,
    transactions: List<BusinessTransaction>,
    todos: List<WalletTodoItem>
) {
    val cur = wallet.currencySymbol
    val walletTxs = remember(transactions, wallet.id) { transactions.filter { it.walletId == wallet.id } }
    val growthMap = remember(wallet, walletTxs) {
        val grouped = walletTxs.filter { it.typeEnum() == TxType.INCOME || it.typeEnum() == TxType.INVOICE }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .toMutableMap()
        if (grouped.isEmpty() && wallet.openingIncome > 0.0) {
            grouped["Opening Inflow"] = wallet.openingIncome
        }
        grouped.entries.sortedByDescending { it.value }.take(3)
    }
    val failureMap = remember(wallet, walletTxs) {
        val grouped = walletTxs.filter { it.typeEnum() == TxType.EXPENSE || it.typeEnum() == TxType.LOAN }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .toMutableMap()
        if (grouped.isEmpty() && wallet.openingExpenses > 0.0) {
            grouped["Opening Costs"] = wallet.openingExpenses
        }
        grouped.entries.sortedByDescending { it.value }.take(3)
    }

    val barItems = remember(growthMap, failureMap) {
        growthMap.map { Triple("+${it.key}", it.value, true) } +
            failureMap.map { Triple("-${it.key}", it.value, false) }
    }
    val maxVal = remember(barItems) { (barItems.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0) }
    val growthColor = MaterialTheme.colorScheme.secondary
    val failureColor = MaterialTheme.colorScheme.error
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    val failedTodoCount = todos.count { it.walletId == wallet.id && it.statusEnum() == TodoStatus.FAILED }
    val successTodoCount = todos.count { it.walletId == wallet.id && it.statusEnum() == TodoStatus.SUCCESS }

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
                Text(
                    text = "High Growth vs. Failures Bar Chart",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$successTodoCount wins · $failedTodoCount failed",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (barItems.isEmpty()) {
                Text(
                    text = "Record income and expense entries in this wallet to compare high-growth categories against cost leaks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                        .testTag("growth_failure_bar_chart")
                ) {
                    val slotWidth = size.width / barItems.size.coerceAtLeast(1)
                    val barW = (slotWidth * 0.52f).coerceAtMost(48.dp.toPx())
                    // Baseline
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, size.height - 4f),
                        end = Offset(size.width, size.height - 4f),
                        strokeWidth = 2f
                    )
                    barItems.forEachIndexed { idx, (_, value, isGrowth) ->
                        val ratio = (value / maxVal).toFloat().coerceIn(0.08f, 1f)
                        val barH = ratio * (size.height - 16f)
                        val left = idx * slotWidth + (slotWidth - barW) / 2f
                        val top = (size.height - 4f) - barH
                        drawRoundRect(
                            color = if (isGrowth) growthColor else failureColor,
                            topLeft = Offset(left, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(10f, 10f)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    barItems.forEach { (label, amount, isGrowth) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isGrowth) growthColor else failureColor,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "$cur${formatNum(amount)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WeeklyWalletTodoCard(
    wallet: WalletAccount,
    todos: List<WalletTodoItem>,
    title: String,
    isGenerating: Boolean,
    onGenerateWeeklyTodos: () -> Unit,
    onUpdateTodoStatus: (todoId: String, status: TodoStatus) -> Unit
) {
    val walletTodos = remember(todos, wallet.id) { todos.filter { it.walletId == wallet.id } }
    val successCount = walletTodos.count { it.statusEnum() == TodoStatus.SUCCESS }
    val failedCount = walletTodos.count { it.statusEnum() == TodoStatus.FAILED }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${walletTodos.size} tasks · $successCount Success · $failedCount Failed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onGenerateWeeklyTodos,
                    enabled = !isGenerating,
                    modifier = Modifier.testTag("generate_weekly_todos_btn")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isGenerating) "Building..." else "AI Refresh")
                }
            }

            if (walletTodos.isEmpty()) {
                Text(
                    text = "Tap AI Refresh to let Fin analyze ${wallet.name}'s stats and generate this week's financial improvement checklist.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                walletTodos.forEach { item ->
                    val status = item.statusEnum()
                    val borderColor = when (status) {
                        TodoStatus.SUCCESS -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
                        TodoStatus.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                        TodoStatus.PENDING -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                        ),
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Week ${item.weekNumber} · ${item.category}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = status.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = when (status) {
                                        TodoStatus.SUCCESS -> MaterialTheme.colorScheme.secondary
                                        TodoStatus.FAILED -> MaterialTheme.colorScheme.error
                                        TodoStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = item.suggestion,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = status == TodoStatus.SUCCESS,
                                    onClick = { onUpdateTodoStatus(item.id, TodoStatus.SUCCESS) },
                                    leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text("Success") },
                                    modifier = Modifier.testTag("todo_success_${item.id}")
                                )
                                FilterChip(
                                    selected = status == TodoStatus.FAILED,
                                    onClick = { onUpdateTodoStatus(item.id, TodoStatus.FAILED) },
                                    leadingIcon = { Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text("Failed") },
                                    modifier = Modifier.testTag("todo_failed_${item.id}")
                                )
                                FilterChip(
                                    selected = status == TodoStatus.PENDING,
                                    onClick = { onUpdateTodoStatus(item.id, TodoStatus.PENDING) },
                                    leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text("Pending") }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
