package com.example.ui.retailer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.CustomerEntity
import com.example.data.local.SaleEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.ShopProductEntity
import com.example.data.repository.MultiProductSaleResult
import com.example.data.repository.ShopRepository
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesScreen(
    strings: AppStrings,
    products: List<ShopProductEntity>,
    customers: List<CustomerEntity>,
    cartItems: List<SaleCartItem>,
    customerName: String,
    customerPhone: String,
    paidAmountText: String,
    saleNotes: String,
    todayProductsSold: List<TodayProductSoldSummary> = emptyList(),
    isSubmitting: Boolean = false,
    openManualSearchTrigger: Boolean = false,
    onConsumeOpenManualSearch: () -> Unit = {},
    onAddProductToCart: (ShopProductEntity) -> Boolean,
    onIncrementCartItem: (String) -> Unit,
    onDecrementCartItem: (String) -> Unit,
    onUpdateCartItemQty: (String, Double) -> Unit,
    onUpdateCartItemCustomPrice: (String, Double?) -> Unit,
    onRemoveCartItem: (String) -> Unit,
    onClearCart: () -> Unit,
    onCustomerNameChange: (String) -> Unit,
    onCustomerPhoneChange: (String) -> Unit,
    onSelectExistingCustomer: (CustomerEntity?) -> Unit,
    onPaidAmountChange: (String) -> Unit,
    onSetPaidFull: () -> Unit,
    onSetPaidZero: () -> Unit,
    onNotesChange: (String) -> Unit,
    onOpenCameraSale: () -> Unit,
    onOpenPhotoSearchSale: () -> Unit,
    onOpenUnifiedSearchSale: () -> Unit = onOpenPhotoSearchSale,
    onOpenSalesHistory: () -> Unit,
    onPrintReceipt: (SaleEntity, List<SaleItemEntity>, String) -> Unit = { _, _, _ -> },
    onShareReceipt: (SaleEntity, List<SaleItemEntity>, String) -> Unit = { _, _, _ -> },
    onCompleteSale: ((MultiProductSaleResult) -> Unit) -> Unit
) {
    var showAddMethodSheet by remember { mutableStateOf(false) }
    var showManualSearchDialog by remember { mutableStateOf(false) }
    var showCustomerPickerDialog by remember { mutableStateOf(false) }
    var editingQtyItem by remember { mutableStateOf<SaleCartItem?>(null) }
    var activePriceEditIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var priceInputsById by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var invalidPriceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var revealedPurchasePriceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var completedSaleResult by remember { mutableStateOf<MultiProductSaleResult?>(null) }
    var manualStockWarning by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cartItems) {
        val currentIds = cartItems.map { it.product.id }.toSet()
        activePriceEditIds = activePriceEditIds.intersect(currentIds)
        priceInputsById = priceInputsById.filterKeys { it in currentIds }
        invalidPriceIds = invalidPriceIds.intersect(currentIds)
        revealedPurchasePriceIds = revealedPurchasePriceIds.intersect(currentIds)
    }

    LaunchedEffect(openManualSearchTrigger) {
        if (openManualSearchTrigger) {
            manualStockWarning = null
            showManualSearchDialog = true
            onConsumeOpenManualSearch()
        }
    }

    val totalAmount = remember(cartItems) { cartItems.sumOf { it.subtotal } }
    val parsedPaid: Double? = remember(paidAmountText, totalAmount) {
        val raw = paidAmountText.trim()
        if (raw.isEmpty()) totalAmount else Formatters.parseNonNegativeDecimal(raw)
    }
    val isPaidValid = parsedPaid != null && parsedPaid >= -0.001 && parsedPaid <= totalAmount + 0.01
    val effectivePaid = (parsedPaid ?: 0.0).coerceIn(0.0, totalAmount)
    val dueAmount = max(0.0, totalAmount - effectivePaid)
    val saleStatus = when {
        cartItems.isEmpty() -> "CASH"
        dueAmount <= 0.005 -> "CASH"
        effectivePaid <= 0.005 -> "DUE"
        else -> "PARTIAL"
    }
    val hasStockViolation = remember(cartItems) {
        cartItems.any { it.product.quantity <= 0.0 || it.quantity > it.product.quantity + 1e-6 }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sales_screen_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header row: New Sale + Item badge + Clear + History
        item(key = "sales_header", contentType = "sales_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.newSale,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("sales_form_heading")
                    )
                    if (cartItems.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AgroGreenContainer
                        ) {
                            Text(
                                text = "${cartItems.size} ${strings.itemsCountLabel}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = AgroGreenPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (cartItems.isNotEmpty()) {
                        TextButton(
                            onClick = onClearCart,
                            modifier = Modifier.testTag("sale_clear_cart_btn")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp), tint = DueRed)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.clearCart, color = DueRed)
                        }
                    }
                    OutlinedIconButton(
                        onClick = onOpenSalesHistory,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("sales_history_nav_btn")
                    ) {
                        Icon(Icons.Filled.History, contentDescription = strings.salesHistory)
                    }
                }
            }
        }

        // Single Prominent "পণ্য নির্বাচন করুন" / "Select Product" Button
        item(key = "sales_select_product_btn", contentType = "sales_primary_action") {
            Button(
                onClick = { showAddMethodSheet = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("add_product_to_sale_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.ShoppingBag, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = strings.addProductToSale,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (cartItems.isEmpty()) {
            item(key = "sales_empty_cart", contentType = "empty_state") {
                EmptyStateCard(
                    icon = Icons.Filled.ShoppingBag,
                    title = strings.emptyCartHint
                )
            }
        } else {
            item(key = "sales_cart_header", contentType = "section_header") {
                Text(
                    text = "${strings.currentSaleItems} (${cartItems.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            items(
                items = cartItems,
                key = { it.product.id },
                contentType = { "sale_cart_item" }
            ) { item ->
                val prod = item.product
                val displayName = prod.productName.ifBlank { strings.unnamedPhotoProduct }
                val isOverStock = prod.quantity <= 0.0 || item.quantity > prod.quantity + 1e-6
                val isPriceEditing = prod.id in activePriceEditIds
                val isPriceInvalid = prod.id in invalidPriceIds
                val isPurchasePriceVisible = prod.id in revealedPurchasePriceIds
                val isCustomPriceActive = item.customSalePrice != null && abs(item.unitPrice - prod.sellingPrice) > 0.001

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sale_cart_item_${prod.id}"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isOverStock) DueRedBg.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, if (isOverStock || isPriceInvalid) DueRed else MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProductPhotoView(
                                photoLocalPath = prod.photoLocalPath,
                                photoUrl = prod.photoUrl,
                                contentDescription = displayName,
                                modifier = Modifier.size(54.dp),
                                cornerRadius = 10.dp,
                                placeholderIconSize = 22.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$displayName${if (prod.packageSize.isNotBlank()) " (${prod.packageSize})" else ""}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (prod.companyName.isNotBlank()) {
                                    Text(
                                        text = prod.companyName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${Formatters.formatTaka(item.unitPrice)} / ${prod.unit}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPriceInvalid) DueRed else AgroGreenPrimary
                                    )
                                    if (isCustomPriceActive) {
                                        Text(
                                            text = "(${Formatters.formatTaka(prod.sellingPrice)})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!isPriceEditing) {
                                        IconButton(
                                            onClick = {
                                                priceInputsById = priceInputsById + (prod.id to formatEditablePrice(item.unitPrice))
                                                invalidPriceIds = invalidPriceIds - prod.id
                                                activePriceEditIds = activePriceEditIds + prod.id
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("cart_edit_price_${prod.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Edit,
                                                contentDescription = strings.customSalePrice,
                                                tint = AgroGreenPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${strings.availableStockLabel}: ${Formatters.formatQuantity(prod.quantity, prod.unit)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isOverStock || prod.quantity <= prod.minStock) DueRed else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (isPurchasePriceVisible) {
                                            "${strings.purchasePrice}: ${Formatters.formatTaka(prod.purchasePrice)}"
                                        } else {
                                            "${strings.purchasePrice}: ••••"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("cart_purchase_price_text_${prod.id}")
                                    )
                                    IconButton(
                                        onClick = {
                                            revealedPurchasePriceIds = if (isPurchasePriceVisible) {
                                                revealedPurchasePriceIds - prod.id
                                            } else {
                                                revealedPurchasePriceIds + prod.id
                                            }
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("cart_purchase_price_eye_${prod.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isPurchasePriceVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = strings.togglePurchasePriceDesc,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onRemoveCartItem(prod.id) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("cart_remove_${prod.id}")
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = strings.removePhoto, tint = DueRed)
                            }
                        }

                        if (isPriceEditing) {
                            val currentPriceText = priceInputsById[prod.id] ?: formatEditablePrice(item.unitPrice)
                            OutlinedTextField(
                                value = currentPriceText,
                                onValueChange = { newText ->
                                    priceInputsById = priceInputsById + (prod.id to newText)
                                    val parsed = Formatters.parseNonNegativeDecimal(newText)
                                    if (parsed != null) {
                                        invalidPriceIds = invalidPriceIds - prod.id
                                        onUpdateCartItemCustomPrice(prod.id, parsed)
                                    } else {
                                        invalidPriceIds = invalidPriceIds + prod.id
                                    }
                                },
                                label = { Text(strings.customSalePrice) },
                                prefix = { Text("৳") },
                                isError = isPriceInvalid,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                supportingText = {
                                    Text(
                                        text = if (isPriceInvalid) {
                                            strings.invalidSalePriceWarning
                                        } else {
                                            "${strings.saleOnlyPriceNote}: ${Formatters.formatTaka(prod.sellingPrice)}"
                                        },
                                        color = if (isPriceInvalid) DueRed else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (item.customSalePrice != null || isPriceInvalid) {
                                            IconButton(
                                                onClick = {
                                                    invalidPriceIds = invalidPriceIds - prod.id
                                                    priceInputsById = priceInputsById + (prod.id to formatEditablePrice(prod.sellingPrice))
                                                    onUpdateCartItemCustomPrice(prod.id, null)
                                                },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("cart_price_reset_${prod.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.RestartAlt,
                                                    contentDescription = strings.cancel
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                if (!isPriceInvalid) {
                                                    activePriceEditIds = activePriceEditIds - prod.id
                                                }
                                            },
                                            enabled = !isPriceInvalid,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("cart_price_done_${prod.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = strings.confirm,
                                                tint = if (isPriceInvalid) MaterialTheme.colorScheme.onSurfaceVariant else AgroGreenPrimary
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cart_price_input_${prod.id}")
                            )
                        }

                        // Quantity Stepper + Direct Qty Edit + Item Subtotal
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { onDecrementCartItem(prod.id) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("cart_minus_${prod.id}")
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "-")
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clickable { editingQtyItem = item }
                                        .testTag("cart_qty_${prod.id}")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = Formatters.formatQuantity(item.quantity, prod.unit),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                FilledTonalIconButton(
                                    onClick = { onIncrementCartItem(prod.id) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("cart_plus_${prod.id}")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "+")
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = strings.subtotalLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = Formatters.formatTaka(item.subtotal),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = AgroGreenPrimary
                                )
                            }
                        }

                        if (isOverStock) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = DueRedBg,
                                border = BorderStroke(1.dp, DueRed),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "⚠️ ${strings.notEnoughStock} (${strings.availableStockLabel}: ${Formatters.formatQuantity(prod.quantity, prod.unit)})",
                                    color = DueRed,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Optional Customer Details Card
            item(key = "sales_customer_card", contentType = "customer_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.customerInfoOptional,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = { showCustomerPickerDialog = true },
                                modifier = Modifier.testTag("sale_pick_customer_btn")
                            ) {
                                Icon(Icons.Filled.People, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.selectCustomer)
                            }
                        }
                        OutlinedTextField(
                            value = customerName,
                            onValueChange = onCustomerNameChange,
                            label = { Text(strings.customerNameOptional) },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                            trailingIcon = {
                                if (customerName.isNotEmpty()) {
                                    IconButton(onClick = { onSelectExistingCustomer(null) }) {
                                        Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sale_customer_name_input")
                        )
                        OutlinedTextField(
                            value = customerPhone,
                            onValueChange = onCustomerPhoneChange,
                            label = { Text(strings.customerPhoneOptional) },
                            leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sale_customer_phone_input")
                        )
                    }
                }
            }

            // Live Payment & Totals Card
            item(key = "sales_payment_card", contentType = "payment_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.totalAmount, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = Formatters.formatTaka(totalAmount),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = AgroGreenPrimary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onSetPaidFull,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("sale_full_paid_btn")
                            ) {
                                Text(strings.fullPaidQuick, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = onSetPaidZero,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("sale_full_due_btn")
                            ) {
                                Text(strings.fullDueQuick, color = DueRed, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        OutlinedTextField(
                            value = paidAmountText,
                            onValueChange = onPaidAmountChange,
                            label = { Text(strings.paidAmount) },
                            isError = !isPaidValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sale_paid_amount_input")
                        )

                        if (!isPaidValid) {
                            Text(
                                text = strings.invalidPaymentWarning,
                                color = DueRed,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(strings.dueAmount, style = MaterialTheme.typography.bodyMedium, color = DueRed)
                                Text(
                                    text = Formatters.formatTaka(dueAmount),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (dueAmount > 0.0) DueRed else CashGreen
                                )
                            }
                            StatusBadge(status = saleStatus, strings = strings)
                        }

                        OutlinedTextField(
                            value = saleNotes,
                            onValueChange = onNotesChange,
                            label = { Text(strings.notes) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Complete Sale Action Button
            item(key = "sales_complete_btn_item", contentType = "submit_button") {
                Button(
                    onClick = {
                        onCompleteSale { result ->
                            completedSaleResult = result
                        }
                    },
                    enabled = cartItems.isNotEmpty() && !isSubmitting && !hasStockViolation && isPaidValid && invalidPriceIds.isEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("complete_sale_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${strings.completeSale} (${Formatters.formatTaka(totalAmount)})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Today's Sold Products Summary (quick-add to cart)
        if (todayProductsSold.isNotEmpty()) {
            item(key = "sales_today_sold_header", contentType = "section_header") {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = strings.todayProductsSold,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(
                items = todayProductsSold,
                key = { "today_sold_${it.productId}" },
                contentType = { "today_sold_card" }
            ) { sold ->
                val soldName = sold.productName.ifBlank { strings.unnamedPhotoProduct }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            products.firstOrNull { it.id == sold.productId }?.let { matched ->
                                onAddProductToCart(matched)
                            }
                        },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductPhotoView(
                            photoLocalPath = sold.photoLocalPath,
                            photoUrl = sold.photoUrl,
                            contentDescription = soldName,
                            modifier = Modifier.size(46.dp),
                            cornerRadius = 10.dp,
                            placeholderIconSize = 20.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "$soldName${if (sold.packageSize.isNotBlank()) " (${sold.packageSize})" else ""}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (sold.companyName.isNotBlank()) {
                                Text(
                                    sold.companyName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                Formatters.formatQuantity(sold.totalQuantity, sold.unit),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                Formatters.formatTaka(sold.totalAmount),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AgroGreenPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheet with STRICTLY 3 Add Methods
    if (showAddMethodSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddMethodSheet = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = strings.chooseAddMethod,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                // 1. Camera / Product Photo
                ElevatedButton(
                    onClick = {
                        showAddMethodSheet = false
                        onOpenPhotoSearchSale()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("sale_method_camera_photo_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(strings.cameraProductPhoto, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                // 2. Manual Search
                ElevatedButton(
                    onClick = {
                        showAddMethodSheet = false
                        manualStockWarning = null
                        showManualSearchDialog = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("sale_method_manual_search_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(strings.manualSearch, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                // 3. Barcode / QR Scanner
                ElevatedButton(
                    onClick = {
                        showAddMethodSheet = false
                        onOpenCameraSale()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("sale_method_barcode_qr_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(strings.barcodeQrScan, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    // Method 2: Manual Product Search Dialog
    if (showManualSearchDialog) {
        ManualSaleProductSearchDialog(
            strings = strings,
            products = products,
            cartItems = cartItems,
            stockWarning = manualStockWarning,
            onDismiss = {
                manualStockWarning = null
                showManualSearchDialog = false
            },
            onOpenCameraSearch = {
                manualStockWarning = null
                showManualSearchDialog = false
                onOpenUnifiedSearchSale()
            },
            onAddProduct = { prod ->
                val ok = onAddProductToCart(prod)
                if (ok) {
                    manualStockWarning = null
                    showManualSearchDialog = false
                } else {
                    val name = prod.productName.ifBlank { strings.unnamedPhotoProduct }
                    manualStockWarning = "${strings.notEnoughStock} ($name • ${Formatters.formatQuantity(prod.quantity, prod.unit)})"
                }
            }
        )
    }

    // Existing Customer Picker Dialog
    if (showCustomerPickerDialog) {
        CustomerPickerDialog(
            strings = strings,
            customers = customers,
            onSelect = { cust ->
                onSelectExistingCustomer(cust)
                showCustomerPickerDialog = false
            },
            onDismiss = { showCustomerPickerDialog = false }
        )
    }

    // Edit Quantity Dialog
    editingQtyItem?.let { item ->
        var qtyText by remember(item) {
            mutableStateOf(
                if (item.quantity % 1.0 == 0.0) item.quantity.toLong().toString()
                else item.quantity.toString()
            )
        }
        val parsed = qtyText.toDoubleOrNull()
        val exceedsStock = parsed != null && parsed > item.product.quantity + 1e-6
        AlertDialog(
            onDismissRequest = { editingQtyItem = null },
            title = { Text("${strings.quantity} • ${item.product.productName.ifBlank { strings.unnamedPhotoProduct }}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${strings.availableStockLabel}: ${Formatters.formatQuantity(item.product.quantity, item.product.unit)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AgroGreenPrimary
                    )
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("${strings.quantity} (${item.product.unit})") },
                        isError = exceedsStock || parsed == null || parsed <= 0.0,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (exceedsStock) {
                        Text(strings.notEnoughStock, color = DueRed, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (parsed != null && parsed > 0.0 && !exceedsStock) {
                            onUpdateCartItemQty(item.product.id, parsed)
                            editingQtyItem = null
                        }
                    },
                    enabled = parsed != null && parsed > 0.0 && !exceedsStock
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingQtyItem = null }) { Text(strings.cancel) }
            }
        )
    }

    // Completed Sale Receipt Dialog
    completedSaleResult?.let { result ->
        val phone = result.sale.customerPhone.ifBlank {
            customers.firstOrNull { it.id == result.sale.customerId }?.phone.orEmpty()
        }
        SaleDetailDialog(
            strings = strings,
            sale = result.sale,
            items = result.items,
            customerPhone = phone,
            onPrintReceipt = { onPrintReceipt(result.sale, result.items, phone) },
            onShareReceipt = { onShareReceipt(result.sale, result.items, phone) },
            onDismiss = { completedSaleResult = null }
        )
    }
}

private fun formatEditablePrice(price: Double): String {
    val rounded = (price * 100.0).roundToLong() / 100.0
    return if (abs(rounded - rounded.toLong().toDouble()) < 0.001) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
    }
}

@Composable
private fun ManualSaleProductSearchDialog(
    strings: AppStrings,
    products: List<ShopProductEntity>,
    cartItems: List<SaleCartItem>,
    stockWarning: String?,
    onDismiss: () -> Unit,
    onOpenCameraSearch: () -> Unit = {},
    onAddProduct: (ShopProductEntity) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var visibleLimit by remember(query) { mutableIntStateOf(50) }
    val cartQtyById = remember(cartItems) { cartItems.associate { it.product.id to it.quantity } }
    val filtered = remember(products, query) {
        val base = if (query.isBlank()) {
            products
        } else {
            products.filter {
                it.productName.contains(query, ignoreCase = true) ||
                    it.companyName.contains(query, ignoreCase = true) ||
                    it.brand.contains(query, ignoreCase = true) ||
                    it.productCode.contains(query, ignoreCase = true) ||
                    it.barcode.contains(query, ignoreCase = true) ||
                    it.qrCode.contains(query, ignoreCase = true) ||
                    it.activeIngredient.contains(query, ignoreCase = true) ||
                    it.registrationNumber.contains(query, ignoreCase = true) ||
                    it.packageSize.contains(query, ignoreCase = true)
            }
        }
        base.sortedByDescending { it.quantity > 0.0 }
    }
    val visibleProducts = remember(filtered, visibleLimit) { filtered.take(visibleLimit) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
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
                    Text(
                        text = strings.manualSearch,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = strings.cancel)
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(strings.searchProduct) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                                }
                            }
                            IconButton(
                                onClick = onOpenCameraSearch,
                                modifier = Modifier.testTag("manual_sale_camera_search_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = strings.searchMethodTitle,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_sale_search_input")
                )

                if (!stockWarning.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DueRedBg,
                        border = BorderStroke(1.dp, DueRed),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "⚠️ $stockWarning",
                            color = DueRed,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item(key = "manual_search_empty", contentType = "empty_state") {
                            EmptyStateCard(
                                icon = Icons.Filled.SearchOff,
                                title = strings.productNotFound
                            )
                        }
                    } else {
                        items(
                            items = visibleProducts,
                            key = { it.id },
                            contentType = { "search_product_row" }
                        ) { p ->
                            val displayName = p.productName.ifBlank { strings.unnamedPhotoProduct }
                            val inCartQty = cartQtyById[p.id] ?: 0.0
                            val remainingAfterCart = max(0.0, p.quantity - inCartQty)
                            val outOfStock = p.quantity <= 0.0 || remainingAfterCart <= 0.0

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ProductPhotoView(
                                        photoLocalPath = p.photoLocalPath,
                                        photoUrl = p.photoUrl,
                                        contentDescription = displayName,
                                        modifier = Modifier.size(52.dp),
                                        cornerRadius = 10.dp,
                                        placeholderIconSize = 20.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "$displayName${if (p.packageSize.isNotBlank()) " (${p.packageSize})" else ""}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (p.companyName.isNotBlank()) {
                                            Text(
                                                text = p.companyName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = Formatters.formatTaka(p.sellingPrice),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = AgroGreenPrimary
                                        )
                                        Text(
                                            text = "${strings.availableStockLabel}: ${Formatters.formatQuantity(p.quantity, p.unit)}${if (inCartQty > 0.0) " (${strings.cartLabel}: ${Formatters.formatQuantity(inCartQty, "")})" else ""}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (outOfStock) DueRed else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = { onAddProduct(p) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("manual_add_product_${p.id}"),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (outOfStock) DueRed else AgroGreenPrimary
                                        )
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.addItem)
                                    }
                                }
                            }
                        }
                        if (filtered.size > visibleProducts.size) {
                            item(key = "manual_search_load_more", contentType = "load_more") {
                                OutlinedButton(
                                    onClick = { visibleLimit += 50 },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("${strings.viewAll} (${filtered.size - visibleProducts.size})")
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
private fun CustomerPickerDialog(
    strings: AppStrings,
    customers: List<CustomerEntity>,
    onSelect: (CustomerEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var customerLimit by remember(search) { mutableIntStateOf(40) }
    val filtered = remember(customers, search) {
        if (search.isBlank()) customers
        else customers.filter {
            it.name.contains(search, ignoreCase = true) ||
                it.phone.contains(search, ignoreCase = true)
        }
    }
    val visibleCustomers = remember(filtered, customerLimit) { filtered.take(customerLimit) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.selectCustomer) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("${strings.name} / ${strings.phoneNumber}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (filtered.isEmpty()) {
                        item(key = "picker_cust_empty", contentType = "empty_state") {
                            Text(
                                text = strings.noProductsFound.replace("পণ্য", "কাস্টমার").replace("products", "customers"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(
                            items = visibleCustomers,
                            key = { it.id },
                            contentType = { "customer_picker_row" }
                        ) { cust ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(cust) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(cust.name, fontWeight = FontWeight.Bold)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(cust.phone.ifBlank { "-" }, style = MaterialTheme.typography.bodySmall)
                                        if (cust.totalDue > 0.0) {
                                            Text(
                                                "${strings.totalDue}: ${Formatters.formatTaka(cust.totalDue)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DueRed
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (filtered.size > visibleCustomers.size) {
                            item(key = "picker_cust_load_more", contentType = "load_more") {
                                TextButton(
                                    onClick = { customerLimit += 40 },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("${strings.viewAll} (${filtered.size - visibleCustomers.size})")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun PriceCheckScreen(
    strings: AppStrings,
    products: List<ShopProductEntity>,
    onOpenCameraPriceCheck: () -> Unit,
    onOpenPhotoSearch: () -> Unit = {},
    onSellProduct: (ShopProductEntity) -> Unit,
    onAddStock: (ShopProductEntity) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var priceLimit by remember(query) { mutableIntStateOf(50) }
    val filtered = remember(products, query) {
        if (query.isBlank()) products
        else products.filter {
            it.productName.contains(query, ignoreCase = true) ||
                it.companyName.contains(query, ignoreCase = true) ||
                it.barcode.contains(query, ignoreCase = true) ||
                it.qrCode.contains(query, ignoreCase = true) ||
                it.productCode.contains(query, ignoreCase = true)
        }
    }
    val visibleProducts = remember(filtered, priceLimit) { filtered.take(priceLimit) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onOpenCameraPriceCheck,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("price_check_camera_btn")
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.barcodeQrScan, style = MaterialTheme.typography.labelLarge)
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(strings.searchProduct) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                            }
                        }
                        IconButton(
                            onClick = onOpenPhotoSearch,
                            modifier = Modifier.testTag("price_check_photo_search_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = strings.searchMethodTitle,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item(key = "price_check_empty", contentType = "empty_state") {
                    EmptyStateCard(
                        icon = Icons.Filled.PriceCheck,
                        title = strings.noProductsFound
                    )
                }
            } else {
                items(
                    items = visibleProducts,
                    key = { it.id },
                    contentType = { "price_check_card" }
                ) { p ->
                    val displayName = p.productName.ifBlank { strings.unnamedPhotoProduct }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProductPhotoView(
                                    photoLocalPath = p.photoLocalPath,
                                    photoUrl = p.photoUrl,
                                    contentDescription = displayName,
                                    modifier = Modifier.size(56.dp),
                                    cornerRadius = 10.dp,
                                    placeholderIconSize = 22.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    if (p.companyName.isNotBlank()) {
                                        Text(p.companyName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(
                                        "$displayName${if (p.packageSize.isNotBlank()) " (${p.packageSize})" else ""}",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${strings.currentStock}: ${Formatters.formatQuantity(p.quantity, p.unit)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (p.quantity <= p.minStock) LowStockOrange else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(strings.sellingPrice, style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        Formatters.formatTaka(p.sellingPrice),
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = AgroGreenPrimary
                                    )
                                }
                            }

                            PurchasePriceToggleRow(
                                label = strings.purchasePrice,
                                purchasePrice = p.purchasePrice
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onSellProduct(p) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text(strings.navSales)
                                }
                                OutlinedButton(
                                    onClick = { onAddStock(p) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text(strings.stockEntry)
                                }
                            }
                        }
                    }
                }
                if (filtered.size > visibleProducts.size) {
                    item(key = "price_check_load_more", contentType = "load_more") {
                        OutlinedButton(
                            onClick = { priceLimit += 50 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${strings.viewAll} (${filtered.size - visibleProducts.size})")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesHistoryScreen(
    strings: AppStrings,
    sales: List<SaleEntity>,
    saleItems: List<SaleItemEntity> = emptyList(),
    todayOnlyDefault: Boolean,
    onBack: () -> Unit,
    onOpenSaleDetail: (SaleEntity) -> Unit
) {
    var dateRangeFilter by remember(todayOnlyDefault) {
        mutableStateOf(if (todayOnlyDefault) "TODAY" else "ALL")
    }
    var paymentFilter by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var customStartDate by remember { mutableStateOf(Formatters.monthStartDate()) }
    var customEndDate by remember { mutableStateOf(Formatters.todayDate()) }

    val itemsBySaleId = remember(saleItems) { saleItems.groupBy { it.saleId } }

    var salesLimit by remember(dateRangeFilter, paymentFilter, searchQuery, customStartDate, customEndDate) {
        mutableIntStateOf(50)
    }

    val filteredSales = remember(sales, itemsBySaleId, dateRangeFilter, paymentFilter, searchQuery, customStartDate, customEndDate) {
        val today = Formatters.todayDate()
        val yesterday = Formatters.yesterdayDate()
        val weekStart = Formatters.daysAgoDate(7)
        val monthStart = Formatters.monthStartDate()

        sales.filter { s ->
            val dateOk = when (dateRangeFilter) {
                "TODAY" -> s.saleDate == today
                "YESTERDAY" -> s.saleDate == yesterday
                "WEEK" -> s.saleDate in weekStart..today
                "MONTH" -> s.saleDate in monthStart..today
                "CUSTOM" -> s.saleDate in customStartDate..customEndDate
                else -> true
            }
            val payOk = paymentFilter == "ALL" || s.paymentType.equals(paymentFilter, ignoreCase = true)
            val lineItems = itemsBySaleId[s.id].orEmpty()
            val qOk = searchQuery.isBlank() ||
                s.productName.contains(searchQuery, true) ||
                s.companyName.contains(searchQuery, true) ||
                s.customerName.contains(searchQuery, true) ||
                s.customerPhone.contains(searchQuery, true) ||
                s.referenceNumber.contains(searchQuery, true) ||
                s.sellerName.contains(searchQuery, true) ||
                lineItems.any { it.productName.contains(searchQuery, true) || it.companyName.contains(searchQuery, true) }
            dateOk && payOk && qOk
        }
    }
    val visibleSales = remember(filteredSales, salesLimit) { filteredSales.take(salesLimit) }

    val totalAmount = remember(filteredSales) { filteredSales.sumOf { it.totalAmount } }
    val cashAmount = remember(filteredSales) { filteredSales.filter { it.paymentType == "CASH" }.sumOf { it.totalAmount } }
    val dueAmount = remember(filteredSales) { filteredSales.sumOf { it.dueAmount } }
    val partialAmount = remember(filteredSales) { filteredSales.filter { it.paymentType == "PARTIAL" }.sumOf { it.paidAmount } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (todayOnlyDefault) strings.todaySales else strings.salesHistory) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val options = listOf("TODAY", "YESTERDAY", "WEEK", "MONTH", "CUSTOM", "ALL")
                items(options) { opt ->
                    val optLabel = when (opt) {
                        "TODAY" -> strings.todayLabel
                        "YESTERDAY" -> strings.yesterdayLabel
                        "WEEK" -> strings.weekLabel
                        "MONTH" -> strings.monthLabel
                        "CUSTOM" -> strings.customLabel
                        else -> strings.allLabel
                    }
                    FilterChip(
                        selected = dateRangeFilter == opt,
                        onClick = { dateRangeFilter = opt },
                        label = { Text(optLabel) }
                    )
                }
            }

            if (dateRangeFilter == "CUSTOM") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customStartDate,
                        onValueChange = { customStartDate = it },
                        label = { Text(strings.startDate) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = customEndDate,
                        onValueChange = { customEndDate = it },
                        label = { Text(strings.endDate) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL", "CASH", "DUE", "PARTIAL").forEach { pType ->
                    val payLabel = when (pType) {
                        "CASH" -> strings.paymentCash
                        "DUE" -> strings.paymentDue
                        "PARTIAL" -> strings.paymentPartial
                        else -> strings.allLabel
                    }
                    FilterChip(
                        selected = paymentFilter == pType,
                        onClick = { paymentFilter = pType },
                        label = { Text(payLabel) }
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("${strings.productName} / ${strings.company} / ${strings.selectCustomer}") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("${strings.totalAmount} (${filteredSales.size})", style = MaterialTheme.typography.labelMedium)
                        Text(Formatters.formatTaka(totalAmount), fontWeight = FontWeight.Bold)
                    }
                    Column {
                        Text(strings.paymentCash, style = MaterialTheme.typography.labelMedium, color = CashGreen)
                        Text(Formatters.formatTaka(cashAmount), fontWeight = FontWeight.Bold, color = CashGreen)
                    }
                    Column {
                        Text(strings.paymentPartial, style = MaterialTheme.typography.labelMedium, color = PartialAmber)
                        Text(Formatters.formatTaka(partialAmount), fontWeight = FontWeight.Bold, color = PartialAmber)
                    }
                    Column {
                        Text(strings.paymentDue, style = MaterialTheme.typography.labelMedium, color = DueRed)
                        Text(Formatters.formatTaka(dueAmount), fontWeight = FontWeight.Bold, color = DueRed)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredSales.isEmpty()) {
                    item(key = "sales_history_empty", contentType = "empty_state") {
                        EmptyStateCard(
                            icon = Icons.Filled.Receipt,
                            title = "কোনো বিক্রি পাওয়া যায়নি"
                        )
                    }
                } else {
                    items(
                        items = visibleSales,
                        key = { it.id },
                        contentType = { "sale_row" }
                    ) { sale ->
                        SaleTransactionRow(
                            sale = sale,
                            items = itemsBySaleId[sale.id].orEmpty(),
                            strings = strings,
                            onClick = { onOpenSaleDetail(sale) }
                        )
                    }
                    if (filteredSales.size > visibleSales.size) {
                        item(key = "sales_history_load_more", contentType = "load_more") {
                            OutlinedButton(
                                onClick = { salesLimit += 50 },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${strings.viewAll} (${filteredSales.size - visibleSales.size})")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SaleDetailDialog(
    strings: AppStrings,
    sale: SaleEntity,
    items: List<SaleItemEntity> = emptyList(),
    customerPhone: String = "",
    onPrintReceipt: () -> Unit = {},
    onShareReceipt: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val refNo = sale.referenceNumber.ifBlank { sale.id.take(8).uppercase() }
    val lineItems = remember(sale, items) {
        if (items.isNotEmpty()) items else ShopRepository.resolveSaleItems(sale, emptyMap())
    }
    val resolvedPhone = sale.customerPhone.ifBlank { customerPhone }
    val custLine = buildString {
        append(sale.customerName.ifBlank { strings.walkInCustomer })
        if (resolvedPhone.isNotBlank()) append(" ($resolvedPhone)")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = if (lineItems.size > 1) "${strings.saleCompletedTitle} (${lineItems.size} ${strings.itemsCountLabel})"
                    else "${lineItems.firstOrNull()?.productName ?: sale.productName}${if (sale.packageSize.isNotBlank()) " (${sale.packageSize})" else ""}"
                )
                Text(
                    text = "${strings.transactionIdLabel}: $refNo",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                lineItems.forEachIndexed { idx, item ->
                    val pkg = if (item.packageSize.isNotBlank()) " (${item.packageSize})" else ""
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = "${idx + 1}. ${item.productName}$pkg",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (item.companyName.isNotBlank()) {
                                Text(
                                    text = item.companyName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${Formatters.formatQuantity(item.quantity, item.unit)} × ${Formatters.formatTaka(item.actualSalePrice)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = Formatters.formatTaka(item.subtotal),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AgroGreenPrimary
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.totalAmount, fontWeight = FontWeight.Bold)
                    Text(Formatters.formatTaka(sale.totalAmount), fontWeight = FontWeight.ExtraBold)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.paidAmount, color = CashGreen)
                    Text(Formatters.formatTaka(sale.paidAmount), fontWeight = FontWeight.Bold, color = CashGreen)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.dueAmount, color = DueRed)
                    Text(Formatters.formatTaka(sale.dueAmount), fontWeight = FontWeight.Bold, color = DueRed)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.profit, color = AgroGreenPrimary)
                    Text(Formatters.formatTaka(sale.profitAmount), fontWeight = FontWeight.Bold, color = AgroGreenPrimary)
                }
                HorizontalDivider()
                Text("${strings.selectCustomer}: $custLine", style = MaterialTheme.typography.bodySmall)
                Text("${strings.salesmen}: ${sale.sellerName.ifBlank { strings.ownerLabel }}", style = MaterialTheme.typography.bodySmall)
                Text("${sale.saleDate} • ${sale.saleTime} • ${strings.localizedStatus(sale.paymentType)}", style = MaterialTheme.typography.bodySmall)
                if (sale.notes.isNotBlank()) {
                    Text("${strings.notes}: ${sale.notes}", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onShareReceipt,
                    modifier = Modifier.testTag("share_receipt_btn")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.shareReceipt)
                }
                Button(
                    onClick = onPrintReceipt,
                    modifier = Modifier.testTag("print_receipt_btn")
                ) {
                    Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.printReceipt)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
