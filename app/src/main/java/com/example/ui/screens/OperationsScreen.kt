package com.example.ui.screens

import android.graphics.ImageDecoder
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.ai.AiDraftedLedgerEntry
import com.example.data.model.BusinessTransaction
import com.example.data.model.InventoryProduct
import com.example.data.model.TxStatus
import com.example.data.model.TxType
import com.example.security.CsvExportHelper
import com.example.ui.components.GlassCard
import com.example.ui.viewmodel.PocketCeoViewModel.Companion.formatNum
import com.example.ui.viewmodel.ProductScanUiState
import com.example.ui.viewmodel.ReceiptScanUiState
import com.example.ui.viewmodel.WorkspaceUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OperationsScreen(
    state: WorkspaceUiState,
    initialTab: Int,
    receiptScanState: ReceiptScanUiState,
    productScanState: ProductScanUiState = ProductScanUiState.Idle,
    isDraftingLedger: Boolean,
    onDraftLedgerWithAi: (prompt: String, onResult: (AiDraftedLedgerEntry) -> Unit) -> Unit,
    onCheckExportQuota: (formatLabel: String) -> Boolean,
    onScanReceipt: (android.graphics.Bitmap) -> Unit,
    onResetReceiptScan: () -> Unit,
    onScanProductLabel: (android.graphics.Bitmap) -> Unit = {},
    onResetProductScan: () -> Unit = {},
    onAskFinInvoiceFollowUp: (BusinessTransaction) -> Unit = {},
    onRecordTransaction: (String, TxType, String, Double, TxStatus, String?, String?) -> Unit,
    onMarkTxPaid: (String) -> Unit,
    onAddProduct: (String, String, String, String, String, Double, Double, Long, Long) -> Unit,
    onAdjustStock: (String, Long) -> Unit,
    onPosCheckout: (InventoryProduct, Long, String?) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var showAddTxDialog by remember { mutableStateOf(false) }
    var showAiLedgerDialog by remember { mutableStateOf(false) }
    var showAddProductDialog by remember { mutableStateOf(false) }
    var prefillTitle by remember { mutableStateOf("") }
    var prefillAmount by remember { mutableStateOf("") }
    var prefillCategory by remember { mutableStateOf("Operations") }
    var prefillCounterparty by remember { mutableStateOf("") }
    var prefillNotes by remember { mutableStateOf("") }
    var prefillType by remember { mutableStateOf(TxType.EXPENSE) }

    var prefillProdName by remember { mutableStateOf("") }
    var prefillProdSku by remember { mutableStateOf("") }
    var prefillProdCategory by remember { mutableStateOf("General") }
    var prefillProdCost by remember { mutableStateOf("") }
    var prefillProdSell by remember { mutableStateOf("") }

    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                @Suppress("DEPRECATION")
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri))
                } else {
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                onScanReceipt(bitmap)
            } catch (_: Exception) {
                onResetReceiptScan()
            }
        }
    }

    val productLabelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                @Suppress("DEPRECATION")
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri))
                } else {
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                onScanProductLabel(bitmap)
            } catch (_: Exception) {
                onResetProductScan()
            }
        }
    }

    LaunchedEffect(receiptScanState) {
        if (receiptScanState is ReceiptScanUiState.Extracted) {
            prefillTitle = receiptScanState.receipt.merchant
            prefillAmount = receiptScanState.receipt.totalAmount.toString()
            prefillCategory = receiptScanState.receipt.category
            prefillCounterparty = receiptScanState.receipt.merchant
            prefillNotes = receiptScanState.receipt.notes
            prefillType = TxType.EXPENSE
            showAddTxDialog = true
            onResetReceiptScan()
        }
    }

    LaunchedEffect(productScanState) {
        if (productScanState is ProductScanUiState.Extracted) {
            prefillProdName = productScanState.label.name
            prefillProdSku = productScanState.label.sku
            prefillProdCategory = productScanState.label.category
            prefillProdCost = if (productScanState.label.costPrice > 0.0) productScanState.label.costPrice.toString() else ""
            prefillProdSell = if (productScanState.label.sellPrice > 0.0) productScanState.label.sellPrice.toString() else ""
            showAddProductDialog = true
            onResetProductScan()
        }
    }

    if (showAddTxDialog || showAddProductDialog || showAiLedgerDialog) {
        BackHandler {
            showAddTxDialog = false
            showAddProductDialog = false
            showAiLedgerDialog = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Finance & Ledger") },
                modifier = Modifier.testTag("ops_tab_finance")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("POS & Sales") },
                modifier = Modifier.testTag("ops_tab_pos")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Inventory") },
                modifier = Modifier.testTag("ops_tab_inventory")
            )
        }

        when (selectedTab) {
            0 -> FinanceTab(
                state = state,
                receiptScanState = receiptScanState,
                isDraftingLedger = isDraftingLedger,
                onOpenAiDraft = { showAiLedgerDialog = true },
                onCheckExportQuota = onCheckExportQuota,
                onScanReceiptClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onNewTxClick = {
                    prefillTitle = ""
                    prefillAmount = ""
                    prefillCategory = "General"
                    prefillCounterparty = ""
                    prefillNotes = ""
                    prefillType = TxType.INCOME
                    showAddTxDialog = true
                },
                onMarkTxPaid = onMarkTxPaid,
                onAskFinFollowUp = onAskFinInvoiceFollowUp
            )
            1 -> PosSalesTab(
                state = state,
                onPosCheckout = onPosCheckout
            )
            2 -> InventoryTab(
                state = state,
                productScanState = productScanState,
                onScanProductLabelClick = {
                    productLabelPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onAddProductClick = {
                    prefillProdName = ""
                    prefillProdSku = ""
                    prefillProdCategory = "General"
                    prefillProdCost = ""
                    prefillProdSell = ""
                    showAddProductDialog = true
                },
                onAdjustStock = onAdjustStock
            )
        }
    }

    if (showAiLedgerDialog) {
        AiWriteLedgerDialog(
            currencyCode = state.activeWallet()?.currencyCode ?: "USD",
            isDrafting = isDraftingLedger,
            onDismiss = { showAiLedgerDialog = false },
            onDraft = { naturalPrompt ->
                onDraftLedgerWithAi(naturalPrompt) { drafted ->
                    prefillTitle = drafted.title
                    prefillType = drafted.txType
                    prefillCategory = drafted.category
                    prefillAmount = if (drafted.amount > 0.0) drafted.amount.toString() else ""
                    prefillCounterparty = drafted.counterparty
                    prefillNotes = drafted.notes
                    showAiLedgerDialog = false
                    showAddTxDialog = true
                }
            }
        )
    }

    if (showAddTxDialog) {
        AddTransactionDialog(
            initialTitle = prefillTitle,
            initialAmount = prefillAmount,
            initialCategory = prefillCategory,
            initialCounterparty = prefillCounterparty,
            initialNotes = prefillNotes,
            initialType = prefillType,
            onDismiss = { showAddTxDialog = false },
            onSave = { title, type, cat, amount, status, party, notes ->
                onRecordTransaction(title, type, cat, amount, status, party, notes)
                showAddTxDialog = false
            }
        )
    }

    if (showAddProductDialog) {
        AddProductDialog(
            initialName = prefillProdName,
            initialSku = prefillProdSku,
            initialCategory = prefillProdCategory,
            initialCost = prefillProdCost,
            initialSell = prefillProdSell,
            onDismiss = { showAddProductDialog = false },
            onSave = { name, sku, cat, sup, wh, cost, sell, qty, low ->
                onAddProduct(name, sku, cat, sup, wh, cost, sell, qty, low)
                showAddProductDialog = false
            }
        )
    }
}

@Composable
private fun FinanceTab(
    state: WorkspaceUiState,
    receiptScanState: ReceiptScanUiState,
    isDraftingLedger: Boolean,
    onOpenAiDraft: () -> Unit,
    onCheckExportQuota: (String) -> Boolean,
    onScanReceiptClick: () -> Unit,
    onNewTxClick: () -> Unit,
    onMarkTxPaid: (String) -> Unit,
    onAskFinFollowUp: (BusinessTransaction) -> Unit
) {
    var filterType by remember { mutableStateOf<TxType?>(null) }
    val context = LocalContext.current
    val activeWallet = state.activeWallet()
    val cur = activeWallet?.currencySymbol ?: state.profile.currencySymbol
    val scoped = remember(state.transactions, activeWallet?.id) {
        if (activeWallet == null) state.transactions
        else state.transactions.filter { it.walletId == null || it.walletId == activeWallet.id }
    }
    val filtered = remember(scoped, filterType) {
        if (filterType == null) scoped
        else scoped.filter { it.typeEnum() == filterType }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeWallet != null) {
            item {
                Text(
                    text = "Active Wallet Ledger: ${activeWallet.name} (${activeWallet.currencyCode})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onNewTxClick,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_transaction_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Ledger Entry")
                    }
                    OutlinedButton(
                        onClick = onOpenAiDraft,
                        enabled = !isDraftingLedger,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_write_ledger_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isDraftingLedger) "Writing..." else "AI Write Ledger")
                    }
                }
                OutlinedButton(
                    onClick = onScanReceiptClick,
                    enabled = receiptScanState !is ReceiptScanUiState.Scanning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_receipt_button")
                ) {
                    if (receiptScanState is ReceiptScanUiState.Scanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Scan Receipt Photo with Fin AI")
                }
            }
        }

        if (receiptScanState is ReceiptScanUiState.Error) {
            item {
                Text(
                    text = receiptScanState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filterType == null,
                        onClick = { filterType = null },
                        label = { Text("All") }
                    )
                }
                items(TxType.entries) { type ->
                    FilterChip(
                        selected = filterType == type,
                        onClick = { filterType = type },
                        label = { Text(type.name) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Receipt, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "No ledger entries yet. Tap New Ledger Entry or let Fin AI draft a record from plain language.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { tx ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tx.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${tx.txType} · ${tx.category} · ${tx.status}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!tx.counterparty.isNullOrBlank()) {
                                Text(
                                    text = tx.counterparty,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val sign = if (tx.typeEnum() == TxType.EXPENSE || tx.typeEnum() == TxType.LOAN) "-" else "+"
                            val color = if (sign == "-") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                            Text(
                                text = "$sign$cur${formatNum(tx.amount)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = color
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (tx.typeEnum() == TxType.INVOICE || tx.typeEnum() == TxType.QUOTATION) {
                                    IconButton(
                                        onClick = {
                                            if (onCheckExportQuota("Invoice PDF")) {
                                                CsvExportHelper.shareInvoicePdf(
                                                    context = context,
                                                    businessName = state.profile.businessName,
                                                    currencySymbol = cur,
                                                    tx = tx
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("share_invoice_pdf_${tx.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PictureAsPdf,
                                            contentDescription = "Share ${tx.txType} PDF",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (tx.statusEnum() == TxStatus.PENDING || tx.statusEnum() == TxStatus.OVERDUE) {
                                    TextButton(onClick = { onMarkTxPaid(tx.id) }) {
                                        Text("Mark Paid")
                                    }
                                    TextButton(
                                        onClick = { onAskFinFollowUp(tx) },
                                        modifier = Modifier.testTag("invoice_fin_followup_${tx.id}")
                                    ) {
                                        Text("Fin Notice")
                                    }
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
private fun AiWriteLedgerDialog(
    currencyCode: String,
    isDrafting: Boolean,
    onDismiss: () -> Unit,
    onDraft: (String) -> Unit
) {
    var prompt by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
        title = { Text("Fin AI Ledger Writer ($currencyCode)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Describe any transaction, invoice, tithe, medical bill, or expense. Fin AI will categorize accounts and amounts for your review.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("e.g. Received 450 from Sunday offerings or Paid 120 electricity") },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_ledger_prompt_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onDraft(prompt) },
                enabled = !isDrafting && prompt.isNotBlank(),
                modifier = Modifier.testTag("ai_ledger_submit_btn")
            ) {
                Text(if (isDrafting) "Drafting..." else "Draft Entry")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PosSalesTab(
    state: WorkspaceUiState,
    onPosCheckout: (InventoryProduct, Long, String?) -> Unit
) {
    val cur = state.profile.currencySymbol
    var customerName by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = customerName,
                onValueChange = { customerName = it },
                label = { Text("Customer Name (optional)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        if (state.products.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PointOfSale, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "Add inventory products first to ring up instant Point-of-Sale transactions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.products, key = { it.id }) { prod ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prod.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "$cur${formatNum(prod.sellPrice)} · ${prod.stockQty} in stock",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onPosCheckout(prod, 1L, customerName) },
                            enabled = prod.stockQty > 0L,
                            modifier = Modifier.testTag("pos_sell_${prod.sku}")
                        ) {
                            Icon(Icons.Rounded.AddShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sell 1")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InventoryTab(
    state: WorkspaceUiState,
    productScanState: ProductScanUiState,
    onScanProductLabelClick: () -> Unit,
    onAddProductClick: () -> Unit,
    onAdjustStock: (String, Long) -> Unit
) {
    val cur = state.profile.currencySymbol
    var query by remember { mutableStateOf("") }
    val filtered = remember(state.products, query) {
        if (query.isBlank()) state.products
        else state.products.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.sku.contains(query, ignoreCase = true) ||
                it.category.contains(query, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search SKU, name, category") },
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    Button(
                        onClick = onAddProductClick,
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("add_product_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add Product")
                    }
                }
                OutlinedButton(
                    onClick = onScanProductLabelClick,
                    enabled = productScanState !is ProductScanUiState.Scanning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_product_label_button")
                ) {
                    if (productScanState is ProductScanUiState.Scanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Scan Product / Price Label Photo with Fin AI")
                }
                if (productScanState is ProductScanUiState.Error) {
                    Text(
                        text = productScanState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "No matching inventory SKUs. Tap + to add products, suppliers, and reorder thresholds.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { prod ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prod.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${prod.sku} · ${prod.category} · ${prod.warehouse}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Cost $cur${formatNum(prod.costPrice)} · Sell $cur${formatNum(prod.sellPrice)} (${prod.marginPercent().toInt()}% margin)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (prod.isLowStock()) {
                                Text(
                                    text = "LOW STOCK (Threshold ${prod.lowStockThreshold})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { if (prod.stockQty > 0) onAdjustStock(prod.id, prod.stockQty - 1) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Text("-", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = "${prod.stockQty}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { onAdjustStock(prod.id, prod.stockQty + 1) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Text("+", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddTransactionDialog(
    initialTitle: String,
    initialAmount: String,
    initialCategory: String,
    initialCounterparty: String,
    initialNotes: String,
    initialType: TxType,
    onDismiss: () -> Unit,
    onSave: (String, TxType, String, Double, TxStatus, String?, String?) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var amountText by remember { mutableStateOf(initialAmount) }
    var category by remember { mutableStateOf(initialCategory) }
    var counterparty by remember { mutableStateOf(initialCounterparty) }
    var notes by remember { mutableStateOf(initialNotes) }
    var selectedType by remember { mutableStateOf(initialType) }
    var selectedStatus by remember { mutableStateOf(TxStatus.PAID) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Financial Entry") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(TxType.entries) { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = {
                                selectedType = t
                                if (t == TxType.INVOICE || t == TxType.QUOTATION) selectedStatus = TxStatus.PENDING
                            },
                            label = { Text(t.name) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title / Account Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = counterparty,
                    onValueChange = { counterparty = it },
                    label = { Text("Client / Vendor / Member (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(TxStatus.entries) { st ->
                        FilterChip(
                            selected = selectedStatus == st,
                            onClick = { selectedStatus = st },
                            label = { Text(st.name) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    if (title.isNotBlank() && amt >= 0.0) {
                        onSave(
                            title,
                            selectedType,
                            category.ifBlank { "General" },
                            amt,
                            selectedStatus,
                            counterparty.ifBlank { null },
                            notes.ifBlank { null }
                        )
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddProductDialog(
    initialName: String = "",
    initialSku: String = "",
    initialCategory: String = "General",
    initialCost: String = "",
    initialSell: String = "",
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, Double, Double, Long, Long) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var sku by remember { mutableStateOf(initialSku) }
    var category by remember { mutableStateOf(initialCategory.ifBlank { "General" }) }
    var supplier by remember { mutableStateOf("") }
    var warehouse by remember { mutableStateOf("Main Hub") }
    var costText by remember { mutableStateOf(initialCost) }
    var sellText by remember { mutableStateOf(initialSell) }
    var qtyText by remember { mutableStateOf("10") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Inventory Product") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Product Name") }, singleLine = true)
                OutlinedTextField(value = sku, onValueChange = { sku = it }, label = { Text("SKU / Barcode") }, singleLine = true)
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = { Text("Cost") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellText,
                        onValueChange = { sellText = it },
                        label = { Text("Sell") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Stock Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = warehouse,
                        onValueChange = { warehouse = it },
                        label = { Text("Warehouse") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(value = supplier, onValueChange = { supplier = it }, label = { Text("Supplier") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            name,
                            sku.ifBlank { "SKU-${System.currentTimeMillis() % 1000}" },
                            category.ifBlank { "General" },
                            supplier,
                            warehouse.ifBlank { "Main Hub" },
                            costText.toDoubleOrNull() ?: 0.0,
                            sellText.toDoubleOrNull() ?: 0.0,
                            qtyText.toLongOrNull() ?: 0L,
                            5L
                        )
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
