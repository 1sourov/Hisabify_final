package com.example.ui.retailer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.DaePesticideCompanyEntity
import com.example.data.local.DaePesticideProductEntity
import com.example.data.repository.ProductAutofillResult
import com.example.scanner.ProductPhotoManager
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaeCompanyListScreen(
    strings: AppStrings,
    companies: List<DaePesticideCompanyEntity>,
    totalCompanyCount: Int,
    totalProductCount: Int,
    searchQuery: String,
    syncState: DaeSyncUiState,
    onSearchChange: (String) -> Unit,
    onLoadMore: () -> Unit,
    onSyncFromDae: () -> Unit,
    onSelectCompany: (DaePesticideCompanyEntity) -> Unit,
    onOpenManualPesticideEntry: () -> Unit,
    onAddManualCompany: (companyName: String, nameBn: String, onCreated: (DaePesticideCompanyEntity) -> Unit) -> Unit = { _, _, _ -> },
    onBack: () -> Unit
) {
    var showAddCompanyDialog by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.daeCompanyDirectory, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                },
                actions = {
                    IconButton(
                        onClick = onSyncFromDae,
                        enabled = !syncState.isSyncing,
                        modifier = Modifier.testTag("dae_sync_btn")
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = strings.syncFromDae)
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
            // Live DAE Portal Info & Status Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(14.dp),
                color = AgroGreenContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, AgroGreenPrimary.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.officiallyVerifiedDae,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AgroGreenPrimary
                            )
                            Text(
                                text = "ডিএই যাচাইকৃত তালিকা • কোম্পানি: $totalCompanyCount • পণ্য: $totalProductCount",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = onSyncFromDae,
                            enabled = !syncState.isSyncing,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            if (syncState.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(strings.syncFromDae, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (!syncState.errorMessage.isNullOrBlank()) {
                        Text(
                            text = syncState.errorMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = DueRed
                        )
                    }
                }
            }

            // Primary Action Button: Add Product (No Camera Entry)
            Button(
                onClick = onOpenManualPesticideEntry,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .height(44.dp)
                    .testTag("dae_manual_pesticide_btn")
            ) {
                Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.addProduct, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                label = { Text(strings.searchCompany) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("dae_company_search_input")
            )

            OutlinedButton(
                onClick = { showAddCompanyDialog = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
                    .height(42.dp)
                    .testTag("dae_add_company_btn")
            ) {
                Icon(Icons.Filled.AddBusiness, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.addCompanyManually, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (companies.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Filled.Business,
                            title = if (totalCompanyCount == 0) {
                                "DAE কোম্পানি তালিকা এখনো লোড হয়নি"
                            } else {
                                strings.noProductsFound
                            },
                            subtitle = "উপরের '${strings.syncFromDae}' বাটনে চাপ দিন অথবা ম্যানুয়াল এন্ট্রি ব্যবহার করুন"
                        )
                    }
                    item {
                        Button(
                            onClick = onOpenManualPesticideEntry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            Icon(Icons.Filled.EditNote, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.manualEntry)
                        }
                    }
                } else {
                    items(companies, key = { it.id }) { company ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCompany(company) }
                                .testTag("dae_company_card_${company.id}"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = company.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (company.nameBn.isNotBlank() && company.nameBn != company.name) {
                                        Text(
                                            text = company.nameBn,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    CatalogSourceBadge(isOfficiallyVerified = company.isOfficiallyVerified, strings = strings)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    if (company.registeredProductCount > 0) {
                                        Text(
                                            text = "${company.registeredProductCount}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = AgroGreenPrimary
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (companies.size < totalCompanyCount && searchQuery.isBlank()) {
                        item {
                            OutlinedButton(
                                onClick = onLoadMore,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text(strings.loadMore)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddCompanyDialog) {
        AddCatalogCompanyDialog(
            strings = strings,
            initialName = searchQuery,
            onDismiss = { showAddCompanyDialog = false },
            onConfirm = { name, nameBn ->
                showAddCompanyDialog = false
                onAddManualCompany(name, nameBn) { created ->
                    onSelectCompany(created)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaeCompanyProductsScreen(
    strings: AppStrings,
    company: DaePesticideCompanyEntity,
    products: List<DaePesticideProductEntity>,
    searchQuery: String,
    currentLimit: Int,
    onSearchChange: (String) -> Unit,
    onLoadMore: () -> Unit,
    onSelectProduct: (DaePesticideProductEntity) -> Unit,
    onOpenManualPesticideEntry: () -> Unit,
    onAddManualProduct: (
        companyId: String,
        companyName: String,
        productName: String,
        productNameBn: String,
        registrationNumber: String,
        genericName: String,
        formulation: String,
        onCreated: (DaePesticideProductEntity) -> Unit
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onBack: () -> Unit
) {
    var showAddProductDialog by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    val categories = remember(products) {
        products.mapNotNull { it.pesticideCategory.takeIf { cat -> cat.isNotBlank() } }
            .distinct()
            .sorted()
    }
    val visibleProducts = remember(products, selectedCategory) {
        if (selectedCategory == null) products
        else products.filter { it.pesticideCategory.equals(selectedCategory, ignoreCase = true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(company.name, maxLines = 1)
                        Text(
                            text = strings.daeProductsTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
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
            Button(
                onClick = onOpenManualPesticideEntry,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(44.dp)
            ) {
                Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.addProduct, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                label = { Text("${strings.searchProduct} (English / বাংলা / AP নং / জেনেরিক)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("dae_product_search_input")
            )

            OutlinedButton(
                onClick = { showAddProductDialog = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .height(42.dp)
                    .testTag("dae_add_product_btn")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.addProductManually, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            if (categories.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text(strings.allCategories) }
                        )
                    }
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (visibleProducts.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Filled.SearchOff,
                            title = strings.noProductsFound
                        )
                    }
                    item {
                        Button(
                            onClick = onOpenManualPesticideEntry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Icon(Icons.Filled.EditNote, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.manualEntry)
                        }
                    }
                } else {
                    items(visibleProducts, key = { it.id }) { prod ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectProduct(prod) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = prod.brandName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (prod.brandNameBn.isNotBlank() && !prod.brandNameBn.equals(prod.brandName, ignoreCase = true)) {
                                            Text(
                                                text = prod.brandNameBn,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    VerificationBadge(isOfficiallyVerified = prod.isOfficiallyVerified, strings = strings)
                                }
                                if (prod.registrationNumber.isNotBlank()) {
                                    Text(
                                        text = "${strings.registrationNumber}: ${prod.registrationNumber}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = AgroGreenPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                val details = listOfNotNull(
                                    prod.genericName.takeIf { it.isNotBlank() },
                                    prod.formulation.takeIf { it.isNotBlank() },
                                    prod.strength.takeIf { it.isNotBlank() },
                                    prod.pesticideCategory.takeIf { it.isNotBlank() },
                                    prod.packSize.takeIf { it.isNotBlank() }
                                )
                                if (details.isNotEmpty()) {
                                    Text(
                                        text = details.joinToString(" • "),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (prod.recommendedCrops.isNotBlank()) {
                                    Text(
                                        text = "${strings.recommendedCropsLabel}: ${prod.recommendedCrops}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (prod.recommendedPests.isNotBlank()) {
                                    Text(
                                        text = "${strings.recommendedPestsLabel}: ${prod.recommendedPests}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (prod.dosage.isNotBlank()) {
                                    Text(
                                        text = "${strings.dosageLabel}: ${prod.dosage}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = AgroGreenPrimary
                                    )
                                }
                                if (prod.recommendedCrops.isBlank() && prod.recommendedPests.isBlank() && prod.cropUse.isNotBlank()) {
                                    Text(
                                        text = "${strings.cropUse}: ${prod.cropUse}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (products.size >= currentLimit) {
                        item {
                            OutlinedButton(
                                onClick = onLoadMore,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text(strings.loadMore)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddProductDialog) {
        AddCatalogProductDialog(
            strings = strings,
            company = company,
            initialName = searchQuery,
            onDismiss = { showAddProductDialog = false },
            onConfirm = { prodName, prodNameBn, regNo, generic, formulation ->
                showAddProductDialog = false
                onAddManualProduct(
                    company.id,
                    company.name,
                    prodName,
                    prodNameBn,
                    regNo,
                    generic,
                    formulation
                ) { created ->
                    onSelectProduct(created)
                }
            }
        )
    }
}

@Composable
fun CatalogSourceBadge(isOfficiallyVerified: Boolean, strings: AppStrings) {
    val bg = if (isOfficiallyVerified) CashGreenBg else PartialAmberBg
    val fg = if (isOfficiallyVerified) CashGreen else PartialAmber
    val label = if (isOfficiallyVerified) strings.officiallyVerifiedDae else strings.userAddedBadge
    Surface(
        shape = RoundedCornerShape(50),
        color = bg
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AddCatalogCompanyDialog(
    strings: AppStrings,
    initialName: String = "",
    onDismiss: () -> Unit,
    onConfirm: (companyName: String, nameBn: String) -> Unit
) {
    var companyName by remember { mutableStateOf(initialName.trim()) }
    var nameBn by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.addCompanyManually) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = companyName,
                    onValueChange = { companyName = it },
                    label = { Text("${strings.company} *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_company_name_input")
                )
                OutlinedTextField(
                    value = nameBn,
                    onValueChange = { nameBn = it },
                    label = { Text(strings.companyNameBnOptional) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(companyName.trim(), nameBn.trim()) },
                enabled = companyName.isNotBlank(),
                modifier = Modifier.testTag("dialog_save_company_btn")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}

@Composable
fun AddCatalogProductDialog(
    strings: AppStrings,
    company: DaePesticideCompanyEntity,
    initialName: String = "",
    onDismiss: () -> Unit,
    onConfirm: (productName: String, productNameBn: String, regNo: String, genericName: String, formulation: String) -> Unit
) {
    var productName by remember { mutableStateOf(initialName.trim()) }
    var productNameBn by remember { mutableStateOf("") }
    var genericName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(strings.addProductManually)
                Text(
                    text = company.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = AgroGreenPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = productName,
                    onValueChange = { productName = it },
                    label = { Text("${strings.productName} (English) *") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_product_name_input")
                )
                OutlinedTextField(
                    value = productNameBn,
                    onValueChange = { productNameBn = it },
                    label = { Text(strings.productNameBnOptional) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_product_name_bn_input")
                )
                OutlinedTextField(
                    value = genericName,
                    onValueChange = { genericName = it },
                    label = { Text("${strings.genericName} (${strings.optionalLabel})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        productName.trim(),
                        productNameBn.trim(),
                        "",
                        genericName.trim(),
                        ""
                    )
                },
                enabled = productName.isNotBlank(),
                modifier = Modifier.testTag("dialog_save_product_btn")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualPesticideEntryScreen(
    strings: AppStrings,
    defaultCompanyName: String = "",
    isSubmitting: Boolean,
    isSearchingDb: Boolean = false,
    capturedBarcode: String? = null,
    onClearCapturedBarcode: () -> Unit = {},
    onOpenBarcodeScanner: () -> Unit = {},
    onLookupProduct: (
        barcode: String,
        qrCode: String,
        productCode: String,
        registrationNumber: String,
        productName: String,
        companyName: String,
        packageSize: String,
        onResult: (ProductAutofillResult?) -> Unit
    ) -> Unit = { _, _, _, _, _, _, _, cb -> cb(null) },
    onBack: () -> Unit,
    onSaveManualPesticide: (
        existingId: String?,
        companyName: String,
        brandName: String,
        genericName: String,
        registrationNumber: String,
        formulation: String,
        strength: String,
        packSize: String,
        unit: String,
        category: String,
        cropUse: String,
        recommendedCrops: String,
        recommendedPests: String,
        dosage: String,
        description: String,
        photoUrl: String,
        photoLocalPath: String,
        photoSignature: String,
        purchasePrice: Double,
        sellingPrice: Double,
        quantity: Double,
        minStock: Double,
        supplier: String,
        entryDate: String,
        barcode: String,
        qrCode: String
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val defaultUnit = remember(strings.lang) {
        if (strings.lang == AppLanguage.BN) "পিস" else "piece"
    }
    val availableUnits = remember(strings.lang) {
        if (strings.lang == AppLanguage.BN) {
            listOf("মি.লি.", "লিটার", "গ্রাম", "কেজি", "পিস", "ট্যাবলেট", "বোতল", "প্যাকেট", "ব্যাগ", "কার্টন")
        } else {
            listOf("ml", "liter", "gram", "kg", "piece", "tablet", "bottle", "pack", "bag", "carton")
        }
    }

    var unitDropdownExpanded by remember { mutableStateOf(false) }
    var showValidationErrors by remember { mutableStateOf(false) }

    var existingProductId by rememberSaveable { mutableStateOf<String?>(null) }
    var companyName by rememberSaveable { mutableStateOf(defaultCompanyName) }
    var brandName by rememberSaveable { mutableStateOf("") }
    var genericName by rememberSaveable { mutableStateOf("") }
    var registrationNumber by rememberSaveable { mutableStateOf("") }
    var formulation by rememberSaveable { mutableStateOf("") }
    var strength by rememberSaveable { mutableStateOf("") }
    var packSize by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf(defaultUnit) }
    var category by rememberSaveable { mutableStateOf("") }
    var cropUse by rememberSaveable { mutableStateOf("") }
    var recommendedCrops by rememberSaveable { mutableStateOf("") }
    var recommendedPests by rememberSaveable { mutableStateOf("") }
    var dosage by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var photoUrl by rememberSaveable { mutableStateOf("") }
    var photoLocalPath by rememberSaveable { mutableStateOf("") }
    var photoSignature by rememberSaveable { mutableStateOf("") }
    var purchasePrice by rememberSaveable { mutableStateOf("") }
    var sellingPrice by rememberSaveable { mutableStateOf("") }
    var quantity by rememberSaveable { mutableStateOf("") }
    var minStock by rememberSaveable { mutableStateOf("") }
    var supplier by rememberSaveable { mutableStateOf("") }
    var entryDate by rememberSaveable { mutableStateOf(Formatters.todayDate()) }
    var barcode by rememberSaveable { mutableStateOf("") }
    var qrCode by rememberSaveable { mutableStateOf("") }
    var autofillNotice by remember { mutableStateOf<String?>(null) }
    var autofillMatchedExisting by remember { mutableStateOf(false) }

    LaunchedEffect(capturedBarcode) {
        if (!capturedBarcode.isNullOrBlank()) {
            barcode = capturedBarcode
            autofillNotice = strings.barcodeCapturedMsg
            autofillMatchedExisting = false
            onClearCapturedBarcode()
        }
    }

    fun applyAutofill(hit: ProductAutofillResult) {
        if (!hit.existingShopProductId.isNullOrBlank()) existingProductId = hit.existingShopProductId
        if (hit.companyName.isNotBlank()) companyName = hit.companyName
        if (hit.productName.isNotBlank()) brandName = hit.productName
        if (hit.activeIngredient.isNotBlank()) genericName = hit.activeIngredient
        if (hit.registrationNumber.isNotBlank()) registrationNumber = hit.registrationNumber
        if (hit.formulation.isNotBlank()) formulation = hit.formulation
        if (hit.strength.isNotBlank()) strength = hit.strength
        if (hit.packageSize.isNotBlank()) packSize = hit.packageSize
        if (hit.unit.isNotBlank()) unit = hit.unit
        if (hit.category.isNotBlank()) category = hit.category
        if (hit.cropUse.isNotBlank()) cropUse = hit.cropUse
        if (hit.recommendedCrops.isNotBlank()) recommendedCrops = hit.recommendedCrops
        if (hit.recommendedPests.isNotBlank()) recommendedPests = hit.recommendedPests
        if (hit.dosage.isNotBlank()) dosage = hit.dosage
        if (hit.description.isNotBlank()) description = hit.description
        if (hit.photoUrl.isNotBlank() && photoLocalPath.isBlank()) photoUrl = hit.photoUrl
        if (hit.photoLocalPath.isNotBlank()) photoLocalPath = hit.photoLocalPath
        if (hit.photoSignature.isNotBlank()) photoSignature = hit.photoSignature
        if (hit.purchasePrice > 0.0 && (purchasePrice.isBlank() || purchasePrice.toDoubleOrNull() == 0.0)) {
            purchasePrice = hit.purchasePrice.toString()
        }
        if (hit.sellingPrice > 0.0 && (sellingPrice.isBlank() || sellingPrice.toDoubleOrNull() == 0.0)) {
            sellingPrice = hit.sellingPrice.toString()
        }
        if (hit.minStock > 0.0) minStock = hit.minStock.toString()
        if (hit.supplier.isNotBlank() && supplier.isBlank()) supplier = hit.supplier
        if (hit.barcode.isNotBlank()) barcode = hit.barcode
        if (hit.qrCode.isNotBlank()) qrCode = hit.qrCode
        autofillMatchedExisting = hit.existingShopProductId != null
        autofillNotice = if (hit.existingShopProductId != null) {
            strings.updatingExistingProductNotice
        } else {
            strings.productAutofilledFromDb
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = ProductPhotoManager.saveFromUri(context, uri)
                if (saved != null) {
                    photoLocalPath = saved.localPath
                    photoSignature = saved.signature
                    photoUrl = ""
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.addProduct) },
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isSearchingDb) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AgroGreenContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = strings.searchingDatabase,
                            style = MaterialTheme.typography.labelLarge,
                            color = AgroGreenOnContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else if (!autofillNotice.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (autofillMatchedExisting) PartialAmberBg else CashGreenBg,
                    border = BorderStroke(1.dp, if (autofillMatchedExisting) PartialAmber else CashGreen),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = autofillNotice.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (autofillMatchedExisting) PartialAmber else CashGreen,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // REQUIRED FIELDS (ONLY 3)
            OutlinedTextField(
                value = companyName,
                onValueChange = { companyName = it },
                label = { Text("${strings.company} *") },
                isError = showValidationErrors && companyName.isBlank(),
                supportingText = if (showValidationErrors && companyName.isBlank()) {
                    { Text(strings.requiredFieldHint) }
                } else null,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_pest_company_input")
            )
            OutlinedTextField(
                value = brandName,
                onValueChange = { brandName = it },
                label = { Text("${strings.productName} *") },
                isError = showValidationErrors && brandName.isBlank(),
                supportingText = if (showValidationErrors && brandName.isBlank()) {
                    { Text(strings.requiredFieldHint) }
                } else null,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_pest_brand_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = packSize,
                    onValueChange = { packSize = it },
                    label = { Text("${strings.productSizeQtyRequired} *") },
                    placeholder = { Text("১০০ / ৫০০ / ১") },
                    isError = showValidationErrors && packSize.isBlank(),
                    supportingText = if (showValidationErrors && packSize.isBlank()) {
                        { Text(strings.requiredFieldHint) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_pest_size_input")
                )
                ExposedDropdownMenuBox(
                    expanded = unitDropdownExpanded,
                    onExpandedChange = { unitDropdownExpanded = !unitDropdownExpanded },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        readOnly = false,
                        label = { Text("${strings.unit} *") },
                        placeholder = { Text(strings.selectUnitLabel) },
                        isError = showValidationErrors && unit.isBlank(),
                        supportingText = if (showValidationErrors && unit.isBlank()) {
                            { Text(strings.requiredFieldHint) }
                        } else null,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitDropdownExpanded) },
                        singleLine = true,
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .testTag("manual_pest_unit_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = unitDropdownExpanded,
                        onDismissRequest = { unitDropdownExpanded = false }
                    ) {
                        availableUnits.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    unit = option
                                    unitDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }
            Text(
                text = strings.productSizeExamplesHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // OPTIONAL FIELDS
            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                label = { Text("${strings.category} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sellingPrice,
                    onValueChange = { sellingPrice = it },
                    label = { Text("${strings.sellingPrice} (${strings.optionalLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = purchasePrice,
                    onValueChange = { purchasePrice = it },
                    label = { Text("${strings.purchasePrice} (${strings.optionalLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = it },
                    label = { Text(strings.stockQuantityOptional) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = minStock,
                    onValueChange = { minStock = it },
                    label = { Text("${strings.minStock} (${strings.optionalLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = recommendedCrops,
                onValueChange = { recommendedCrops = it },
                label = { Text("${strings.recommendedCropsLabel} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = dosage,
                onValueChange = { dosage = it },
                label = { Text("${strings.dosageLabel} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = recommendedPests,
                onValueChange = { recommendedPests = it },
                label = { Text("${strings.recommendedPestsLabel} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = genericName,
                onValueChange = { genericName = it },
                label = { Text("${strings.genericName} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            ProductPhotoPickerCard(
                strings = strings,
                photoLocalPath = photoLocalPath,
                photoUrl = photoUrl,
                showCameraButton = false,
                onPickFromGallery = {
                    galleryPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onRemovePhoto = {
                    photoLocalPath = ""
                    photoUrl = ""
                    photoSignature = ""
                }
            )

            OutlinedTextField(
                value = barcode,
                onValueChange = { barcode = it },
                label = { Text(strings.manualBarcodeEntryLabel) },
                placeholder = { Text(strings.barcodeOptional) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (barcode.isNotEmpty()) {
                            IconButton(onClick = { barcode = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                            }
                        }
                        IconButton(onClick = onOpenBarcodeScanner) {
                            Icon(
                                imageVector = Icons.Filled.QrCodeScanner,
                                contentDescription = strings.scanBarcodeOptional,
                                tint = AgroGreenPrimary
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_pest_barcode_input")
            )
            OutlinedButton(
                onClick = onOpenBarcodeScanner,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("manual_pest_scan_barcode_btn")
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.scanBarcodeOptional, style = MaterialTheme.typography.labelLarge)
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("${strings.descriptionLabel} (${strings.optionalLabel})") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = entryDate,
                    onValueChange = { entryDate = it },
                    label = { Text("${strings.entryDate} (${strings.optionalLabel})") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = supplier,
                    onValueChange = { supplier = it },
                    label = { Text("${strings.supplier} (${strings.optionalLabel})") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedButton(
                onClick = {
                    onLookupProduct(barcode, qrCode, registrationNumber, registrationNumber, brandName, companyName, packSize) { hit ->
                        if (hit != null) {
                            applyAutofill(hit)
                        } else {
                            autofillMatchedExisting = false
                            autofillNotice = strings.noMatchInDbCreateNew
                        }
                    }
                },
                enabled = !isSearchingDb,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .testTag("manual_pest_check_db_btn")
            ) {
                Icon(Icons.Filled.ManageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.checkingDbButton, style = MaterialTheme.typography.labelLarge)
            }

            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = {
                    val missingRequired = brandName.isBlank() ||
                        companyName.isBlank() ||
                        packSize.isBlank() ||
                        unit.isBlank()
                    showValidationErrors = missingRequired
                    onSaveManualPesticide(
                        existingProductId,
                        companyName,
                        brandName,
                        genericName,
                        registrationNumber,
                        formulation,
                        strength,
                        packSize,
                        unit,
                        category,
                        cropUse,
                        recommendedCrops,
                        recommendedPests,
                        dosage,
                        description,
                        photoUrl,
                        photoLocalPath,
                        photoSignature,
                        purchasePrice.toDoubleOrNull() ?: 0.0,
                        sellingPrice.toDoubleOrNull() ?: 0.0,
                        quantity.toDoubleOrNull() ?: 0.0,
                        minStock.toDoubleOrNull() ?: 5.0,
                        supplier,
                        entryDate,
                        barcode,
                        qrCode
                    )
                },
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_manual_pesticide_btn")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Filled.AddCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.addProduct, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
