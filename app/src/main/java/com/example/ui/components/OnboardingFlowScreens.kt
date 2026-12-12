package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.GlobalLocaleCatalog
import com.example.data.model.LanguageCountryOption
import com.example.data.model.SUPER_ADMIN_EMAIL

@Composable
fun FirstLaunchLanguageScreen(
    currentLanguageCode: String,
    currentCountryCode: String,
    onConfirmLanguage: (languageCode: String, countryCode: String) -> Unit
) {
    val allOptions = remember { GlobalLocaleCatalog.allLanguagesByCountry }
    var search by remember { mutableStateOf("") }
    var selected by remember(currentLanguageCode, currentCountryCode) {
        mutableStateOf(
            allOptions.firstOrNull {
                it.languageCode == currentLanguageCode && it.countryCode == currentCountryCode
            } ?: allOptions.firstOrNull { it.languageCode == currentLanguageCode }
                ?: allOptions.first()
        )
    }

    val filtered = remember(allOptions, search) {
        if (search.isBlank()) allOptions
        else {
            val q = search.trim()
            allOptions.filter {
                it.languageName.contains(q, ignoreCase = true) ||
                    it.nativeName.contains(q, ignoreCase = true) ||
                    it.countryName.contains(q, ignoreCase = true) ||
                    it.languageCode.contains(q, ignoreCase = true)
            }
        }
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
                .widthIn(max = 560.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AsyncImage(
                    model = R.drawable.img_fin_mascot,
                    contentDescription = "PocketCEO AI Mascot",
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
                Column {
                    Text(
                        text = "Select Language & Region",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Choose your preferred app language across ${allOptions.size}+ global locales",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search language or country (e.g. Shona, English, French, Zimbabwe)") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("language_search_input")
            )

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Selected: ${selected.languageName} (${selected.nativeName})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Country / Region: ${selected.countryName} [${selected.languageCode}]",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(
                    items = filtered.take(120),
                    key = { "${it.languageCode}_${it.countryCode}" }
                ) { option ->
                    val isSelected = option == selected
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                            }
                        ),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = option }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${option.languageName} · ${option.nativeName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(
                                    text = "${option.countryName} (${option.languageCode})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = { onConfirmLanguage(selected.languageCode, selected.countryCode) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("confirm_language_button")
            ) {
                Text("Continue with ${selected.languageName}")
            }
        }
    }
}

@Composable
fun LanguageCountryPickerDialog(
    currentLanguageCode: String,
    currentCountryCode: String,
    onSelect: (languageCode: String, countryCode: String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }
    val allOptions = remember { GlobalLocaleCatalog.allLanguagesByCountry }
    var search by remember { mutableStateOf("") }
    val filtered = remember(allOptions, search) {
        if (search.isBlank()) allOptions
        else {
            val q = search.trim()
            allOptions.filter {
                it.languageName.contains(q, ignoreCase = true) ||
                    it.nativeName.contains(q, ignoreCase = true) ||
                    it.countryName.contains(q, ignoreCase = true) ||
                    it.languageCode.contains(q, ignoreCase = true)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("App Language & Country", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close language picker")
                    }
                }
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search any language or country") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered.take(150), key = { "${it.languageCode}_${it.countryCode}" }) { option ->
                        val active = option.languageCode == currentLanguageCode && option.countryCode == currentCountryCode
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelect(option.languageCode, option.countryCode)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${option.languageName} (${option.nativeName})", style = MaterialTheme.typography.titleSmall)
                                    Text("${option.countryName} · ${option.languageCode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (active) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StrictTermsGateScreen(
    onAcceptTerms: () -> Unit,
    onChangeLanguage: () -> Unit
) {
    var acceptTermsChecked by remember { mutableStateOf(false) }
    var acceptPrivacyChecked by remember { mutableStateOf(false) }
    var acceptComplianceChecked by remember { mutableStateOf(false) }
    val allAccepted = acceptTermsChecked && acceptPrivacyChecked && acceptComplianceChecked

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f),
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
                .widthIn(max = 560.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                    Icon(
                        imageVector = Icons.Rounded.Gavel,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                    Column {
                        Text(
                            text = "Strict Terms, Privacy & Guidelines",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "PocketCEO LLC · Vincent Ganiza (Traxxion Tech)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onChangeLanguage) {
                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Language")
                }
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PolicySection(
                        title = "1. Binding Agreement & Account Authenticity",
                        body = "By accessing PocketCEO AI, you confirm that all workspace, wallet, tax, and financial records belong to a lawful personal, domestic, church, health, community, or business entity. Impersonation, fraudulent ledger manipulation, or unauthorized scraping is strictly prohibited and grounds for immediate account termination."
                    )
                    PolicySection(
                        title = "2. Financial & AI Advisory Disclaimer",
                        body = "Fin AI provides automated financial modeling, KaTeX analytics, closing-day forecasts, and weekly to-do plans based exclusively on the numbers you supply. Fin does not replace certified public accountants, statutory tax auditors, or licensed legal counsel. You remain solely responsible for verifying invoices, tax filings, and cash disbursements."
                    )
                    PolicySection(
                        title = "3. Subscription Enforcement & Expiration Depreciation",
                        body = "Free accounts include 1 workspace, 3 daily AI chats, 18 monthly AI chats, and 3 document exports/month. Paid upgrades (Standard $5/mo or $58/yr, Pro $15/mo or $180/yr, Premium $25/mo or $300/yr, Enterprise custom) are valid strictly for 1 month (30 days) or 1 year (365 days) when granted by authorized administrator $SUPER_ADMIN_EMAIL. Upon expiration, all paid benefits automatically depreciate back to Free."
                    )
                    PolicySection(
                        title = "4. Data Privacy, Security & Zero Cross-Tenant Access",
                        body = "Your Google Sign-In and Email accounts isolate your workspaces, wallets, transactions, and chat history under strict per-user access controls. Offline records stay safely cached on your device and sync over encrypted HTTPS/TLS channels."
                    )
                    PolicySection(
                        title = "5. Intellectual Property & Contact",
                        body = "PocketCEO AI and Fin AI are proprietary creations of Vincent Ganiza (Traxxion Tech), Founder of PocketCEO LLC. Reverse-engineering, reselling, or redistributing the platform without written authorization from $SUPER_ADMIN_EMAIL is prohibited."
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ConsentCheckRow(
                    checked = acceptTermsChecked,
                    onCheckedChange = { acceptTermsChecked = it },
                    text = "I accept the Strict Terms of Service & Subscription Expiration Policy.",
                    tag = "terms_checkbox_1"
                )
                ConsentCheckRow(
                    checked = acceptPrivacyChecked,
                    onCheckedChange = { acceptPrivacyChecked = it },
                    text = "I accept the Privacy Policy & encrypted per-account data isolation.",
                    tag = "terms_checkbox_2"
                )
                ConsentCheckRow(
                    checked = acceptComplianceChecked,
                    onCheckedChange = { acceptComplianceChecked = it },
                    text = "I agree to use lawful financial figures and abide by PocketCEO LLC guidelines.",
                    tag = "terms_checkbox_3"
                )
            }

            Button(
                onClick = onAcceptTerms,
                enabled = allAccepted,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("accept_strict_terms_button")
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Agree & Enter PocketCEO AI")
            }
        }
    }
}

@Composable
private fun PolicySection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ConsentCheckRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: String,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private data class TutorialCardStep(
    val title: String,
    val badge: String,
    val icon: ImageVector,
    val description: String,
    val bulletPoints: List<String>
)

@Composable
fun AppTutorialDialog(
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }
    val steps = remember {
        listOf(
            TutorialCardStep(
                title = "Welcome to PocketCEO AI",
                badge = "Step 1 of 6 · Overview",
                icon = Icons.Rounded.Security,
                description = "Your all-in-one executive finance, wallet, operations, and AI CEO platform engineered for real businesses—with zero fake demo clutter.",
                bulletPoints = listOf(
                    "All analytics compute live from your actual workspaces, wallets, and ledger entries.",
                    "Switch languages anytime in Hub Settings or enable Biometric Lock for financial privacy."
                )
            ),
            TutorialCardStep(
                title = "Workspaces: Domestic & Business",
                badge = "Step 2 of 6 · Structure",
                icon = Icons.Rounded.Workspaces,
                description = "Organize life and operations cleanly using Domestic, Business, or custom workspaces.",
                bulletPoints = listOf(
                    "Each workspace holds up to 2 dedicated wallets (e.g., Family + Savings, or Business + Company).",
                    "Free plans include 1 workspace; Standard (2), Pro (5), Premium (10), and Enterprise (Unlimited)."
                )
            ),
            TutorialCardStep(
                title = "Global Multi-Currency Wallet Generator",
                badge = "Step 3 of 6 · Wallets",
                icon = Icons.Rounded.AccountBalanceWallet,
                description = "Create wallets for Business, Church, Hospital, Personal, Health, Family, Savings, Community, or Company.",
                bulletPoints = listOf(
                    "Pick any country & international currency in the world (USD, ZWG, ZAR, EUR, GBP, NGN, KES, etc.).",
                    "Enter real Opening Capital, Income, Expenses, Target Reserve, and a 25–30 Day Closing Cycle."
                )
            ),
            TutorialCardStep(
                title = "Closing Results, Pie & Bar Analytics",
                badge = "Step 4 of 6 · Insights",
                icon = Icons.Rounded.PieChart,
                description = "Watch each wallet evolve over its 25–30 day closing window with visual diagnostics.",
                bulletPoints = listOf(
                    "Pie Charts reveal capital vs. income vs. expense balance at a glance.",
                    "Growth vs. Failure Bar Charts highlight surplus wins vs. deficits, paired with real-time push alerts."
                )
            ),
            TutorialCardStep(
                title = "Fin AI & Weekly Action To-Dos",
                badge = "Step 5 of 6 · AI Partner",
                icon = Icons.Rounded.AutoAwesome,
                description = "Fin automatically builds a Weekly To-Do List from your wallet numbers and can write ledger records for you.",
                bulletPoints = listOf(
                    "Tick weekly tasks as Success or Failed and ask Fin how to fix deficits.",
                    "In Operate -> Finance, tap 'AI Write Ledger' to turn plain sentences into formatted ledger entries."
                )
            ),
            TutorialCardStep(
                title = "Subscriptions & Admin Portal",
                badge = "Step 6 of 6 · Plans",
                icon = Icons.Rounded.Gavel,
                description = "Your usage limits automatically track daily AI chats, monthly AI chats, and PDF/Excel/CSV exports.",
                bulletPoints = listOf(
                    "Subscriptions (Standard $5/mo or $58/yr, Pro $15/mo, Premium $25/mo, Enterprise) are granted by $SUPER_ADMIN_EMAIL.",
                    "Expired monthly or yearly upgrades automatically depreciate back to Free."
                )
            )
        )
    }

    var page by remember { mutableIntStateOf(0) }
    val current = steps[page]

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("app_tutorial_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = current.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Skip")
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = current.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = current.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                HorizontalDivider()

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    current.bulletPoints.forEach { bullet ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Progress dots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    steps.indices.forEach { idx ->
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(if (idx == page) 10.dp else 7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == page) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (page > 0) {
                        OutlinedButton(
                            onClick = { page-- },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Back")
                        }
                    }
                    Button(
                        onClick = {
                            if (page < steps.lastIndex) page++ else onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tutorial_next_button")
                    ) {
                        Text(if (page < steps.lastIndex) "Next" else "Start Using App")
                        if (page < steps.lastIndex) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
