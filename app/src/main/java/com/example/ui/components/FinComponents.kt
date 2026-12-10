package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.BusinessTransaction
import com.example.data.model.TxType
import com.example.ui.viewmodel.PocketCeoViewModel.Companion.formatNum

/**
 * Liquid Glass container combining translucent frosted surface layers, specular rim highlight,
 * and soft neumorphic elevation.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    val glassBg = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    )
    val specularBorder = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.70f),
            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        )
    )
    Box(
        modifier = modifier
            .shadow(
                elevation = 6.dp,
                shape = shape,
                ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            )
            .clip(shape)
            .background(glassBg)
            .border(width = 1.dp, brush = specularBorder, shape = shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        content()
    }
}

@Composable
fun FinMascotGuideCard(
    title: String,
    tip: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    val gradient = Brush.linearGradient(
        listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.48f),
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.36f)
        )
    )
    Card(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ),
        shape = shape,
        border = BorderStroke(
            1.dp,
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.75f), MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            )
        ),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Row(
            modifier = Modifier
                .background(gradient)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                modifier = Modifier.size(60.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.8f)),
                tonalElevation = 2.dp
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = tip,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.height(42.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
fun HealthScoreGauge(
    score: Int,
    modifier: Modifier = Modifier
) {
    val animatedSweep by animateFloatAsState(
        targetValue = (score.coerceIn(0, 100) / 100f) * 240f,
        animationSpec = spring(),
        label = "health_gauge"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = when {
        score >= 75 -> MaterialTheme.colorScheme.secondary
        score >= 50 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.error
    }
    Box(modifier = modifier.size(104.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            drawArc(
                color = trackColor,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = activeColor,
                startAngle = 150f,
                sweepAngle = animatedSweep,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$score",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "HEALTH",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

data class ChartPeriodPoint(
    val label: String,
    val revenue: Double,
    val expense: Double
)

@Composable
fun InteractiveCashFlowChart(
    transactions: List<BusinessTransaction>,
    currencySymbol: String,
    modifier: Modifier = Modifier
) {
    val points = remember(transactions) {
        if (transactions.isEmpty()) {
            listOf(
                ChartPeriodPoint("P1", 0.0, 0.0),
                ChartPeriodPoint("P2", 0.0, 0.0),
                ChartPeriodPoint("P3", 0.0, 0.0),
                ChartPeriodPoint("P4", 0.0, 0.0),
                ChartPeriodPoint("P5", 0.0, 0.0),
                ChartPeriodPoint("P6", 0.0, 0.0)
            )
        } else {
            val grouped = transactions.take(18).chunked(3).take(6).reversed()
            grouped.mapIndexed { idx, bucket ->
                val rev = bucket.filter {
                    it.typeEnum() == TxType.INCOME || it.typeEnum() == TxType.INVOICE
                }.sumOf { it.amount }
                val exp = bucket.filter {
                    it.typeEnum() == TxType.EXPENSE || it.typeEnum() == TxType.LOAN
                }.sumOf { it.amount }
                ChartPeriodPoint("B${idx + 1}", rev, exp)
            }
        }
    }

    var selectedIndex by remember(points) { mutableIntStateOf(points.lastIndex.coerceAtLeast(0)) }
    val selected = points.getOrNull(selectedIndex)

    val revColor = MaterialTheme.colorScheme.primary
    val expColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.72f)
    val lineColor = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

    GlassCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Revenue vs. Expense Trend",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (selected != null) {
                        Text(
                            text = "${selected.label}: In $currencySymbol${formatNum(selected.revenue)} · Out $currencySymbol${formatNum(selected.expense)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendDot(color = revColor, label = "In")
                    LegendDot(color = expColor, label = "Out")
                    LegendDot(color = lineColor, label = "Net")
                }
            }

            Spacer(Modifier.height(14.dp))

            val maxVal = remember(points) {
                points.maxOfOrNull { maxOf(it.revenue, it.expense) }?.coerceAtLeast(100.0) ?: 100.0
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .pointerInput(points) {
                        detectTapGestures { offset ->
                            if (points.isNotEmpty()) {
                                val step = size.width.toFloat() / points.size
                                selectedIndex = (offset.x / step).toInt().coerceIn(0, points.lastIndex)
                            }
                        }
                    }
            ) {
                val count = points.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.24f).coerceAtLeast(8.dp.toPx())
                val chartHeight = size.height - 16.dp.toPx()

                for (i in 0..3) {
                    val y = (chartHeight / 3f) * i + 4.dp.toPx()
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val netPath = Path()
                points.forEachIndexed { idx, p ->
                    val centerX = slotWidth * idx + slotWidth / 2f
                    val revH = ((p.revenue / maxVal).toFloat() * chartHeight).coerceIn(4f, chartHeight)
                    val expH = ((p.expense / maxVal).toFloat() * chartHeight).coerceIn(4f, chartHeight)
                    val baseY = chartHeight + 4.dp.toPx()

                    if (idx == selectedIndex) {
                        drawRoundRect(
                            color = revColor.copy(alpha = 0.08f),
                            topLeft = Offset(slotWidth * idx + 4.dp.toPx(), 0f),
                            size = Size(slotWidth - 8.dp.toPx(), size.height),
                            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                        )
                    }

                    drawRoundRect(
                        color = revColor,
                        topLeft = Offset(centerX - barWidth - 2.dp.toPx(), baseY - revH),
                        size = Size(barWidth, revH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                    drawRoundRect(
                        color = expColor,
                        topLeft = Offset(centerX + 2.dp.toPx(), baseY - expH),
                        size = Size(barWidth, expH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )

                    val netNorm = (((p.revenue - p.expense) + maxVal) / (2.0 * maxVal)).toFloat().coerceIn(0f, 1f)
                    val netY = baseY - (netNorm * chartHeight)
                    if (idx == 0) netPath.moveTo(centerX, netY) else netPath.lineTo(centerX, netY)
                }

                drawPath(
                    path = netPath,
                    color = lineColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Vector flag emblem for Zimbabwe (avoiding Unicode flag emojis).
 */
@Composable
fun ZimbabweVectorEmblem(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .size(width = 22.dp, height = 14.dp)
            .clip(RoundedCornerShape(3.dp))
    ) {
        val h = size.height / 7f
        val stripes = listOf(
            Color(0xFF2B7A4B),
            Color(0xFFD4A72C),
            Color(0xFFB53D47),
            Color(0xFF1F242D),
            Color(0xFFB53D47),
            Color(0xFFD4A72C),
            Color(0xFF2B7A4B)
        )
        stripes.forEachIndexed { idx, c ->
            drawRect(
                color = c,
                topLeft = Offset(0f, idx * h),
                size = Size(size.width, h + 1f)
            )
        }
        val triangle = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width * 0.42f, size.height / 2f)
            lineTo(0f, size.height)
            close()
        }
        drawPath(triangle, color = Color.White)
    }
}
