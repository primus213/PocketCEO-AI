package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.example.data.model.GlobalLocaleCatalog
import com.example.data.model.SUPER_ADMIN_EMAIL
import com.example.data.model.SubscriptionTier
import com.example.ui.components.FinGlyphKind
import com.example.ui.components.FinGummyGlyphBadge

private val PRESET_CATEGORIES = listOf(
    "Retail & Commerce",
    "Church & Ministry",
    "Hospital & Clinic",
    "Restaurant & Food",
    "Manufacturing",
    "Freelance & Agency",
    "Family & Domestic",
    "Savings & Cooperative",
    "Community / NGO",
    "Tech & SaaS"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSetupScreen(
    initialEmail: String,
    initialProfile: ExtendedAccountProfile,
    isSaving: Boolean,
    onCompleteSetup: (profile: ExtendedAccountProfile) -> Unit,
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
        mutableStateOf(initialProfile.businessName.takeIf { it.isNotBlank() } ?: "My Organization")
    }
    val selectedCategories = remember(initialProfile.customCategories, initialProfile.industry) {
        mutableStateListOf<String>().apply {
            val seed = initialProfile.customCategories.ifEmpty {
                listOf(initialProfile.industry.ifBlank { PRESET_CATEGORIES.first() })
            }
            addAll(seed.distinct())
        }
    }
    var customCategoryInput by remember { mutableStateOf("") }
    val popularCurrencies = remember {
        GlobalLocaleCatalog.allCountriesWithCurrencies.distinctBy { it.currencySymbol }.take(12)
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
                            text = "Set Up Your Account",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = initialEmail.ifBlank { "Personalize Fin for your workspaces" },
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
                            text = "Owner & Organization Identity",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    OutlinedTextField(
                        value = ownerName,
                        onValueChange = { ownerName = it },
                        label = { Text("Your Full Name (Founder / Admin)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_owner_name_input"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it },
                        label = { Text("Business / Organization Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_business_name_input"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    Text("Categories (Select or Add Your Own)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        (PRESET_CATEGORIES + selectedCategories).distinct().forEach { cat ->
                            val selected = cat in selectedCategories
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (selected && selectedCategories.size > 1) selectedCategories.remove(cat)
                                    else if (!selected) selectedCategories.add(cat)
                                },
                                label = { Text(cat) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = customCategoryInput,
                            onValueChange = { customCategoryInput = it },
                            label = { Text("Other Category (enter custom)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_custom_category_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                        OutlinedButton(
                            onClick = {
                                val clean = customCategoryInput.trim()
                                if (clean.isNotBlank() && clean !in selectedCategories) {
                                    selectedCategories.add(clean)
                                    customCategoryInput = ""
                                }
                            },
                            modifier = Modifier.testTag("profile_add_category_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add Category", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }

                    Text("Default Currency (Each wallet can pick any global currency)", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(popularCurrencies, key = { it.countryCode }) { opt ->
                            FilterChip(
                                selected = currency == opt.currencySymbol,
                                onClick = { currency = opt.currencySymbol },
                                label = { Text("${opt.currencyCode} (${opt.currencySymbol})") }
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

                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Starting Plan: ${initialProfile.effectiveTier().displayName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = SubscriptionTier.FREE.summaryText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Plan upgrades (Standard, Pro, Premium, Enterprise) are granted by admin $SUPER_ADMIN_EMAIL via the PocketCEO Web Portal. After setup, create your Domestic & Business workspaces and wallets with real opening figures.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val cats = selectedCategories.toList().ifEmpty { listOf("Retail & Commerce") }
                    val profile = initialProfile.copy(
                        ownerName = ownerName.trim().ifBlank { "Business Owner" },
                        businessName = businessName.trim().ifBlank { "My Business" },
                        industry = cats.joinToString(", "),
                        customCategories = cats,
                        currencySymbol = currency.trim().ifBlank { "$" },
                        taxRatePercent = (taxRateText.toDoubleOrNull() ?: 15.0).coerceIn(0.0, 100.0),
                        monthlyGoal = (goalText.toDoubleOrNull() ?: 10_000.0).coerceAtLeast(100.0),
                        email = initialEmail.ifBlank { initialProfile.email }
                    )
                    onCompleteSetup(profile)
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
                    Text("Save & Enter Workspaces")
                }
            }
        }
    }
}
