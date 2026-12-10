package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ExtendedAccountProfile
import com.example.data.model.SubscriptionTier
import com.example.ui.components.FinGlyphKind
import com.example.ui.components.FinGummyGlyphBadge

private val INDUSTRIES = listOf(
    "Retail & Commerce",
    "Restaurant & Food",
    "Manufacturing",
    "Freelance & Agency",
    "Tech & SaaS",
    "Wholesale & Supply"
)

private val CURRENCIES = listOf("$", "ZWL", "ZAR", "EUR", "GBP")

@Composable
fun ProfileSetupScreen(
    initialEmail: String,
    initialProfile: ExtendedAccountProfile,
    isSaving: Boolean,
    onCompleteSetup: (profile: ExtendedAccountProfile, loadStarterTemplate: Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    var ownerName by remember(initialProfile.ownerName) {
        mutableStateOf(
            initialProfile.ownerName.ifBlank {
                initialEmail.substringBefore("@").replaceFirstChar { it.uppercase() }
            }
        )
    }
    var businessName by remember(initialProfile.businessName) {
        mutableStateOf(initialProfile.businessName.takeIf { it.isNotBlank() } ?: "My Business")
    }
    var industry by remember(initialProfile.industry) {
        mutableStateOf(initialProfile.industry.ifBlank { INDUSTRIES.first() })
    }
    var currency by remember(initialProfile.currencySymbol) {
        mutableStateOf(initialProfile.currencySymbol.ifBlank { "$" })
    }
    var taxRateText by remember(initialProfile.taxRatePercent) {
        mutableStateOf(initialProfile.taxRatePercent.toString())
    }
    var goalText by remember(initialProfile.monthlyGoal) {
        mutableStateOf(initialProfile.monthlyGoal.toInt().toString())
    }
    var selectedTier by remember(initialProfile.subscriptionTier) {
        mutableStateOf(initialProfile.subscriptionTier)
    }
    var loadStarter by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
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
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    AsyncImage(
                        model = R.drawable.img_fin_mascot,
                        contentDescription = "Fin Blue Teddy Mascot",
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    Column {
                        Text(
                            text = "Set Up Your CEO Profile",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = initialEmail.ifBlank { "Personalize Fin for your business" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onSignOut) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Switch")
                }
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FinGummyGlyphBadge(
                            kind = FinGlyphKind.WALLET_3D,
                            tint = MaterialTheme.colorScheme.primary,
                            secondaryTint = MaterialTheme.colorScheme.secondary,
                            badgeSize = 36.dp
                        )
                        Text(
                            text = "Owner & Business Identity",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    OutlinedTextField(
                        value = ownerName,
                        onValueChange = { ownerName = it },
                        label = { Text("Your Full Name (Founder / CEO)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_owner_name_input"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it },
                        label = { Text("Business / Company Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_business_name_input"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    Text("Industry Sector", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(INDUSTRIES) { sector ->
                            FilterChip(
                                selected = industry == sector,
                                onClick = { industry = sector },
                                label = { Text(sector) }
                            )
                        }
                    }

                    Text("Operating Currency", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CURRENCIES) { sym ->
                            FilterChip(
                                selected = currency == sym,
                                onClick = { currency = sym },
                                label = { Text(sym) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = taxRateText,
                            onValueChange = { taxRateText = it },
                            label = { Text("Tax Rate %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        OutlinedTextField(
                            value = goalText,
                            onValueChange = { goalText = it },
                            label = { Text("Monthly Goal ($currency)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        )
                    }

                    Text("Workspace Tier", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SubscriptionTier.entries) { tier ->
                            FilterChip(
                                selected = selectedTier == tier,
                                onClick = { selectedTier = tier },
                                label = { Text(tier.name) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = loadStarter,
                            onCheckedChange = { loadStarter = it },
                            modifier = Modifier.testTag("profile_starter_checkbox")
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Preload Starter Business Workspace",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Optional sample revenue, POS stock, CRM & alerts so you can test Fin immediately.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val profile = ExtendedAccountProfile(
                        ownerName = ownerName.trim().ifBlank { "Business Owner" },
                        businessName = businessName.trim().ifBlank { "My Business" },
                        industry = industry,
                        currencySymbol = currency.trim().ifBlank { "$" },
                        taxRatePercent = (taxRateText.toDoubleOrNull() ?: 15.0).coerceIn(0.0, 100.0),
                        monthlyGoal = (goalText.toDoubleOrNull() ?: 10_000.0).coerceAtLeast(100.0),
                        subscriptionTier = selectedTier,
                        email = initialEmail
                    )
                    onCompleteSetup(profile, loadStarter)
                },
                enabled = !isSaving && businessName.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("complete_profile_setup_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Launch PocketCEO AI Workspace")
                }
            }
        }
    }
}
