package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ai.FinRole
import com.example.data.model.SubscriptionTier
import com.example.data.model.UsageQuotaSnapshot
import com.example.ui.components.FinFontStyle
import com.example.ui.components.FinGlyphKind
import com.example.ui.components.FinGummyGlyphBadge
import com.example.ui.components.FinOutlineVectorGlyph
import com.example.ui.components.GlassCard
import com.example.ui.components.RichFinMessageContent
import com.example.ui.viewmodel.AiPlanUiState
import com.example.ui.viewmodel.FinChatMessage

private val FIN_PROMPT_CHIPS = listOf(
    "How can I increase my profits? Show a KaTeX margin formula & Plan",
    "Predict next month's revenue and ask me any missing inputs",
    "Analyze my active wallet closing delta & cash runway",
    "Build this week's financial improvement checklist",
    "Create a 30-day growth campaign plan",
    "Who created Fin and PocketCEO AI?"
)

@Composable
fun FinAiScreen(
    selectedRole: FinRole,
    fontStyle: FinFontStyle,
    effectiveTier: SubscriptionTier,
    usageQuota: UsageQuotaSnapshot,
    aiEngineLabel: String,
    messages: List<FinChatMessage>,
    streamingReply: String?,
    isStreaming: Boolean,
    errorMessage: String?,
    planState: AiPlanUiState,
    onSelectRole: (FinRole) -> Unit,
    onSelectFontStyle: (FinFontStyle) -> Unit,
    onAskFin: (String) -> Unit,
    onTogglePlanStep: (messageId: String, planBlockIndex: Int, itemIndex: Int) -> Unit,
    onClearChat: () -> Unit,
    onGeneratePlan: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var showPlanCard by remember { mutableStateOf(messages.isEmpty() || planState != AiPlanUiState.Idle) }

    val quotaText = if (effectiveTier.isUnlimitedAi()) {
        "${effectiveTier.displayName} · Unlimited AI Chats · $aiEngineLabel"
    } else {
        "${effectiveTier.displayName} · Today ${usageQuota.aiChatsToday}/${effectiveTier.maxAiDailyChats} · Month ${usageQuota.aiChatsMonth}/${effectiveTier.maxAiMonthlyChats}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.14f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        AsyncImage(
                            model = R.drawable.img_fin_mascot,
                            contentDescription = "Fin Blue Teddy Mascot",
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Column {
                            Text(
                                text = "Fin · ${selectedRole.label}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = quotaText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = { showPlanCard = !showPlanCard },
                            modifier = Modifier.testTag("toggle_action_plan_btn")
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showPlanCard) "Hide Plan" else "Plan")
                        }
                        if (messages.isNotEmpty()) {
                            IconButton(
                                onClick = onClearChat,
                                modifier = Modifier.testTag("clear_chat_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddComment,
                                    contentDescription = "New Chat",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FinRole.entries) { role ->
                        FilterChip(
                            selected = role == selectedRole,
                            onClick = { onSelectRole(role) },
                            label = { Text(role.label, style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.testTag("fin_role_${role.name.lowercase()}")
                        )
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TextFields,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Font:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(FinFontStyle.entries) { style ->
                        FilterChip(
                            selected = fontStyle == style,
                            onClick = { onSelectFontStyle(style) },
                            label = {
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = style.fontFamily)
                                )
                            },
                            modifier = Modifier.testTag("fin_font_${style.name.lowercase()}")
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showPlanCard) {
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
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FinGummyGlyphBadge(
                                        kind = FinGlyphKind.CHART_LINE,
                                        tint = MaterialTheme.colorScheme.primary,
                                        secondaryTint = MaterialTheme.colorScheme.secondary,
                                        badgeSize = 36.dp
                                    )
                                    Text(
                                        text = "Executive Action Plan",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = onGeneratePlan,
                                    enabled = planState !is AiPlanUiState.Loading,
                                    modifier = Modifier.testTag("generate_action_plan_btn")
                                ) {
                                    if (planState is AiPlanUiState.Loading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Text("Analyze")
                                    }
                                }
                            }

                            when (planState) {
                                AiPlanUiState.Idle -> {
                                    Text(
                                        text = "Tap Analyze to generate a live executive verdict, profit opportunity, risk watch, and 3-step roadmap.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AiPlanUiState.Loading -> {
                                    Text(
                                        text = "Fin is analyzing your margins, cash flow, and inventory...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                is AiPlanUiState.Error -> {
                                    Text(
                                        text = planState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                is AiPlanUiState.Success -> {
                                    val p = planState.plan
                                    Text(
                                        text = p.healthVerdict,
                                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = fontStyle.fontFamily),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    PlanDetailRow("Priority Action", p.priorityAction, fontStyle)
                                    PlanDetailRow("Profit Opportunity", p.profitOpportunity, fontStyle)
                                    PlanDetailRow("Risk Watch", p.riskWatch, fontStyle)
                                    if (p.actionSteps.isNotEmpty()) {
                                        p.actionSteps.forEachIndexed { idx, step ->
                                            Text(
                                                text = "${idx + 1}. $step",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = fontStyle.fontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (messages.isEmpty() && streamingReply == null) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = R.drawable.img_fin_mascot,
                                contentDescription = "Fin Blue Teddy Mascot",
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Text(
                                text = "Ask Fin Anything About Your Workspaces & Wallets",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Powered by $aiEngineLabel · Supports rich formatting, KaTeX equations, interactive Question Windows, and Plan Windows.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FIN_PROMPT_CHIPS) { prompt ->
                        AssistChip(
                            onClick = { onAskFin(prompt) },
                            label = { Text(prompt) },
                            leadingIcon = {
                                FinOutlineVectorGlyph(
                                    kind = FinGlyphKind.FIN_SPARK,
                                    color = MaterialTheme.colorScheme.primary,
                                    accentColor = MaterialTheme.colorScheme.tertiary,
                                    size = 15.dp
                                )
                            }
                        )
                    }
                }
            }

            if (errorMessage != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                ChatBubble(
                    message = msg,
                    fontStyle = fontStyle,
                    onSubmitQuestionReply = onAskFin,
                    onTogglePlanStep = onTogglePlanStep
                )
            }

            if (streamingReply != null) {
                item {
                    ChatBubble(
                        message = FinChatMessage(
                            id = "streaming",
                            isUser = false,
                            roleLabel = "Fin · ${selectedRole.label} · Analyzing",
                            text = streamingReply.ifBlank { "Analyzing live workspace & wallet numbers..." }
                        ),
                        fontStyle = fontStyle,
                        onSubmitQuestionReply = onAskFin,
                        onTogglePlanStep = onTogglePlanStep
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            border = BorderStroke(
                1.dp,
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.7f), MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                )
            ),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Message Fin (${selectedRole.label})...") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("fin_chat_input"),
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp)
                )
                Surface(
                    shape = CircleShape,
                    color = if (!isStreaming && inputText.isNotBlank()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    IconButton(
                        onClick = {
                            val q = inputText.trim()
                            if (q.isNotEmpty()) {
                                onAskFin(q)
                                inputText = ""
                            }
                        },
                        enabled = !isStreaming && inputText.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("fin_send_button")
                    ) {
                        if (isStreaming) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send prompt to Fin",
                                tint = if (inputText.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanDetailRow(label: String, value: String, fontStyle: FinFontStyle) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = fontStyle.fontFamily),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ChatBubble(
    message: FinChatMessage,
    fontStyle: FinFontStyle,
    onSubmitQuestionReply: (String) -> Unit,
    onTogglePlanStep: (messageId: String, planBlockIndex: Int, itemIndex: Int) -> Unit
) {
    if (message.isUser) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
                modifier = Modifier.fillMaxWidth(0.84f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = fontStyle.fontFamily),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.Top
        ) {
            AsyncImage(
                model = R.drawable.img_fin_mascot,
                contentDescription = "Fin avatar",
                modifier = Modifier
                    .padding(top = 4.dp, end = 8.dp)
                    .size(32.dp)
                    .clip(CircleShape),
                contentScale = ContentScale.Crop
            )
            GlassCard(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FinOutlineVectorGlyph(
                            kind = FinGlyphKind.FIN_SPARK,
                            color = MaterialTheme.colorScheme.primary,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            size = 14.dp
                        )
                        Text(
                            text = message.roleLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    RichFinMessageContent(
                        messageId = message.id,
                        rawText = message.text,
                        fontStyle = fontStyle,
                        onSubmitQuestionReply = onSubmitQuestionReply,
                        onTogglePlanStep = onTogglePlanStep
                    )
                }
            }
        }
    }
}
