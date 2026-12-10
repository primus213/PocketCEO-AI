package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.CountryCurrencyOption
import com.example.data.model.GlobalLocaleCatalog
import com.example.data.model.WalletAccount
import com.example.data.model.WalletType
import com.example.data.model.WorkspaceKind
import com.example.data.model.WorkspaceRecord
import kotlin.math.roundToInt

@Composable
fun CreateWorkspaceDialog(
    existingCount: Int,
    maxWorkspaces: Int,
    defaultCategories: List<String>,
    onDismiss: () -> Unit,
    onCreate: (name: String, kind: WorkspaceKind, categories: String) -> Unit
) {
    BackHandler { onDismiss() }
    var selectedKind by remember {
        mutableStateOf(if (existingCount == 0) WorkspaceKind.BUSINESS else WorkspaceKind.DOMESTIC)
    }
    var workspaceName by remember(selectedKind) {
        mutableStateOf(
            when (selectedKind) {
                WorkspaceKind.DOMESTIC -> "Domestic"
                WorkspaceKind.BUSINESS -> "Business"
                WorkspaceKind.CUSTOM -> ""
            }
        )
    }
    var categoriesText by remember { mutableStateOf(defaultCategories.joinToString(", ")) }
    val limitReached = existingCount >= maxWorkspaces

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Workspaces, contentDescription = null) },
        title = { Text("Create Workspace") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Workspaces used: $existingCount / ${if (maxWorkspaces == Int.MAX_VALUE) "Unlimited" else maxWorkspaces}. Each workspace collects up to 2 wallets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (limitReached) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("Workspace Type (Defaults: Domestic & Business)", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(WorkspaceKind.entries) { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(kind.label) },
                            modifier = Modifier.testTag("ws_kind_${kind.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = workspaceName,
                    onValueChange = { workspaceName = it },
                    label = { Text("Workspace Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("workspace_name_input")
                )

                OutlinedTextField(
                    value = categoriesText,
                    onValueChange = { categoriesText = it },
                    label = { Text("Categories (comma-separated, optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = workspaceName.trim().ifBlank { selectedKind.label }
                    onCreate(cleanName, selectedKind, categoriesText.trim())
                    onDismiss()
                },
                enabled = !limitReached && workspaceName.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_workspace_btn")
            ) {
                Text("Create Workspace")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CreateWalletDialog(
    workspaces: List<WorkspaceRecord>,
    wallets: List<WalletAccount>,
    initialWorkspaceId: String,
    defaultCountryCode: String,
    onDismiss: () -> Unit,
    onCreateWallet: (WalletAccount) -> Unit
) {
    BackHandler { onDismiss() }
    val allCountries = remember { GlobalLocaleCatalog.allCountriesWithCurrencies }
    var selectedWorkspaceId by remember(initialWorkspaceId, workspaces) {
        mutableStateOf(
            workspaces.firstOrNull { ws ->
                ws.id == initialWorkspaceId && wallets.count { it.workspaceId == ws.id } < ws.maxWallets
            }?.id ?: workspaces.firstOrNull { ws ->
                wallets.count { it.workspaceId == ws.id } < ws.maxWallets
            }?.id ?: workspaces.firstOrNull()?.id.orEmpty()
        )
    }
    var walletName by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(WalletType.BUSINESS) }
    var selectedCountry by remember(defaultCountryCode) {
        mutableStateOf(
            allCountries.firstOrNull { it.countryCode == defaultCountryCode }
                ?: allCountries.firstOrNull { it.countryCode == "ZW-USD" }
                ?: allCountries.first()
        )
    }
    var showCountryPicker by remember { mutableStateOf(false) }

    var capitalText by remember { mutableStateOf("") }
    var incomeText by remember { mutableStateOf("") }
    var expensesText by remember { mutableStateOf("") }
    var reserveText by remember { mutableStateOf("") }
    var closingDays by remember { mutableIntStateOf(30) }

    val selectedWs = workspaces.firstOrNull { it.id == selectedWorkspaceId }
    val wsWalletCount = wallets.count { it.workspaceId == selectedWorkspaceId }
    val wsFull = selectedWs != null && wsWalletCount >= selectedWs.maxWallets

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null) },
        title = { Text("Create Real Wallet Account") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (workspaces.isEmpty()) {
                    Text(
                        text = "Create a Workspace first (Domestic or Business), then add up to 2 wallets inside it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text("Target Workspace (max 2 wallets each)", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(workspaces, key = { it.id }) { ws ->
                            val count = wallets.count { it.workspaceId == ws.id }
                            FilterChip(
                                selected = ws.id == selectedWorkspaceId,
                                onClick = { selectedWorkspaceId = ws.id },
                                label = { Text("${ws.name} ($count/${ws.maxWallets})") }
                            )
                        }
                    }
                    if (wsFull) {
                        Text(
                            text = "This workspace already has ${selectedWs?.maxWallets} wallets. Select another workspace or create a new workspace.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                OutlinedTextField(
                    value = walletName,
                    onValueChange = { walletName = it },
                    label = { Text("Wallet Account Name (e.g. Store Ops, Family Savings)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wallet_name_input")
                )

                Text("Wallet Category", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(WalletType.entries) { wt ->
                        FilterChip(
                            selected = selectedType == wt,
                            onClick = { selectedType = wt },
                            label = { Text(wt.label) },
                            modifier = Modifier.testTag("wallet_type_${wt.name.lowercase()}")
                        )
                    }
                }

                Text("Country & International Currency", style = MaterialTheme.typography.labelLarge)
                OutlinedButton(
                    onClick = { showCountryPicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pick_wallet_currency_btn")
                ) {
                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${selectedCountry.countryName} · ${selectedCountry.currencyCode} (${selectedCountry.currencySymbol})")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = capitalText,
                        onValueChange = { capitalText = it },
                        label = { Text("Opening Capital (${selectedCountry.currencySymbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("wallet_capital_input")
                    )
                    OutlinedTextField(
                        value = reserveText,
                        onValueChange = { reserveText = it },
                        label = { Text("Target Reserve (${selectedCountry.currencySymbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = incomeText,
                        onValueChange = { incomeText = it },
                        label = { Text("Initial Income") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = expensesText,
                        onValueChange = { expensesText = it },
                        label = { Text("Initial Expenses") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Post-Closing Cycle Window: $closingDays Days (25–30 days)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "Tracks net wallet increase/decrease, charts & push alerts over $closingDays days.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = closingDays.toFloat(),
                        onValueChange = { closingDays = it.roundToInt().coerceIn(25, 30) },
                        valueRange = 25f..30f,
                        steps = 4
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val wallet = WalletAccount(
                        workspaceId = selectedWorkspaceId,
                        name = walletName.trim(),
                        walletType = selectedType.name,
                        countryCode = selectedCountry.countryCode,
                        countryName = selectedCountry.countryName,
                        currencyCode = selectedCountry.currencyCode,
                        currencySymbol = selectedCountry.currencySymbol,
                        openingCapital = capitalText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                        openingIncome = incomeText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                        openingExpenses = expensesText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                        targetReserve = reserveText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                        closingCycleDays = closingDays.coerceIn(25, 30),
                        cycleStartMillis = System.currentTimeMillis()
                    )
                    onCreateWallet(wallet)
                    onDismiss()
                },
                enabled = workspaces.isNotEmpty() && selectedWorkspaceId.isNotBlank() && !wsFull && walletName.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_wallet_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Generate Wallet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showCountryPicker) {
        CountryCurrencyPickerDialog(
            allCountries = allCountries,
            selected = selectedCountry,
            onSelect = {
                selectedCountry = it
                showCountryPicker = false
            },
            onDismiss = { showCountryPicker = false }
        )
    }
}

@Composable
private fun CountryCurrencyPickerDialog(
    allCountries: List<CountryCurrencyOption>,
    selected: CountryCurrencyOption,
    onSelect: (CountryCurrencyOption) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }
    var search by remember { mutableStateOf("") }
    val filtered = remember(allCountries, search) {
        if (search.isBlank()) allCountries
        else {
            val q = search.trim()
            allCountries.filter {
                it.countryName.contains(q, ignoreCase = true) ||
                    it.currencyCode.contains(q, ignoreCase = true) ||
                    it.currencyDisplayName.contains(q, ignoreCase = true) ||
                    it.countryCode.contains(q, ignoreCase = true)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Country & Currency (${allCountries.size})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search country or currency code (USD, ZWG, ZAR, EUR)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.countryCode }) { opt ->
                        val active = opt.countryCode == selected.countryCode
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(opt) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(opt.countryName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(opt.currencyDisplayName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = "${opt.currencyCode} (${opt.currencySymbol})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
