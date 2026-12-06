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
import com.example.data.local.CatalogNormalizer
import com.example.data.local.DaePesticideCompanyEntity
import com.example.data.local.DaePesticideProductEntity
import com.example.data.local.MasterCompanyEntity
import com.example.data.local.MasterProductEntity
import com.example.data.local.ShopProductEntity
import com.example.data.local.StockMovementEntity
import com.example.data.repository.ProductAutofillResult
import com.example.scanner.ProductPhotoManager
import com.example.ui.theme.*
import kotlinx.coroutines.launch

data class ProductPrefill(
    val existingId: String? = null,
    val masterProductId: String? = null,
    val companyName: String = "",
    val brand: String = "",
    val productName: String = "",
    val category: String = "",
    val activeIngredient: String = "",
    val packageSize: String = "",
    val unit: String = "পিস",
    val barcode: String = "",
    val qrCode: String = "",
    val productCode: String = "",
    val registrationNumber: String = "",
    val formulation: String = "",
    val strength: String = "",
    val cropUse: String = "",
    val recommendedCrops: String = "",
    val recommendedPests: String = "",
    val dosage: String = "",
    val description: String = "",
    val isOfficiallyVerified: Boolean = false,
    val photoUrl: String = "",
    val photoLocalPath: String = "",
    val photoSignature: String = "",
    val purchasePrice: Double = 0.0,
    val sellingPrice: Double = 0.0,
    val quantity: Double = 0.0,
    val minStock: Double = 5.0,
    val supplier: String = "",
    val dateReceived: String = Formatters.todayDate()
)

@Composable
fun ProductsDirectoryScreen(
    strings: AppStrings,
    products: List<ShopProductEntity>,
    selectedCompany: String?,
    onSelectCompany: (String?) -> Unit,
    onOpenProductDetail: (String) -> Unit,
    onSellProduct: (ShopProductEntity) -> Unit = {},
    onOpenManualAdd: () -> Unit,
    onOpenPhotoSearch: () -> Unit = {},
    onOpenDaeCompanies: () -> Unit,
    onOpenStockScreen: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    val companies = remember(products) {
        products.map { it.companyName }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val companyCounts = remember(products) {
        products.filter { it.companyName.isNotBlank() }.groupingBy { it.companyName }.eachCount()
    }
    val unnamedPhotoProducts = remember(products) {
        products.filter { it.companyName.isBlank() }
    }
    val categories = remember(products) {
        products.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
    }
    var companiesLimit by remember { mutableIntStateOf(50) }
    var productsLimit by remember(selectedCompany, selectedCategory, searchQuery) { mutableIntStateOf(50) }

    val filteredProducts = remember(products, selectedCompany, selectedCategory, searchQuery) {
        products.filter { p ->
            val companyMatch = selectedCompany == null || p.companyName.equals(selectedCompany, ignoreCase = true)
            val catMatch = selectedCategory == null || p.category.equals(selectedCategory, ignoreCase = true)
            val qMatch = searchQuery.isBlank() ||
                p.productName.contains(searchQuery, ignoreCase = true) ||
                p.companyName.contains(searchQuery, ignoreCase = true) ||
                p.brand.contains(searchQuery, ignoreCase = true) ||
                p.category.contains(searchQuery, ignoreCase = true) ||
                p.activeIngredient.contains(searchQuery, ignoreCase = true) ||
                p.packageSize.contains(searchQuery, ignoreCase = true) ||
                p.unit.contains(searchQuery, ignoreCase = true) ||
                p.registrationNumber.contains(searchQuery, ignoreCase = true) ||
                p.barcode.contains(searchQuery, ignoreCase = true) ||
                p.qrCode.contains(searchQuery, ignoreCase = true) ||
                p.productCode.contains(searchQuery, ignoreCase = true)
            companyMatch && catMatch && qMatch
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Primary Product Entry Action: Only "পণ্য যোগ করুন" (opens structured manual form directly)
        Button(
            onClick = onOpenManualAdd,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 6.dp)
                .height(48.dp)
                .testTag("add_product_manual_btn")
        ) {
            Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(strings.addProduct, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        }

        OutlinedButton(
            onClick = onOpenDaeCompanies,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp)
                .height(40.dp)
                .testTag("open_dae_directory_btn")
        ) {
            Icon(Icons.Filled.Verified, contentDescription = null, tint = AgroGreenPrimary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(strings.daeCompanyDirectory, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }

        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text(strings.searchProduct) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                        }
                    }
                    IconButton(
                        onClick = onOpenPhotoSearch,
                        modifier = Modifier.testTag("products_photo_search_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = strings.photoSearchTitle,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        if (categories.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "cat_all", contentType = "category_chip") {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text(strings.allCategories) }
                    )
                }
                items(categories, key = { it }, contentType = { "category_chip" }) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text(cat) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedCompany != null) {
                TextButton(onClick = { onSelectCompany(null) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("${strings.companies} / $selectedCompany")
                }
            } else {
                Text(
                    text = if (selectedCategory != null || searchQuery.isNotBlank()) strings.allProducts else strings.companies,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            TextButton(onClick = onOpenStockScreen) {
                Icon(Icons.Filled.Inventory, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(strings.stockScreen)
            }
        }

        val visibleCompanies = remember(companies, companiesLimit) { companies.take(companiesLimit) }
        val visibleProducts = remember(filteredProducts, productsLimit) { filteredProducts.take(productsLimit) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectedCompany == null && selectedCategory == null && searchQuery.isBlank()) {
                if (companies.isEmpty() && unnamedPhotoProducts.isEmpty()) {
                    item(key = "products_empty", contentType = "empty_state") {
                        EmptyStateCard(
                            icon = Icons.Filled.Inventory2,
                            title = "এখনো কোনো পণ্য যোগ করা হয়নি",
                            subtitle = "উপরের '${strings.addProduct}' বাটনে চাপ দিয়ে নতুন পণ্য যোগ করুন"
                        )
                    }
                } else {
                    items(
                        items = visibleCompanies,
                        key = { "comp_$it" },
                        contentType = { "company_card" }
                    ) { company ->
                        val count = companyCounts[company] ?: 0
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCompany(company) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Business,
                                        contentDescription = company,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = company,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "$count",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (companies.size > visibleCompanies.size) {
                        item(key = "companies_load_more", contentType = "load_more") {
                            OutlinedButton(
                                onClick = { companiesLimit += 50 },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${strings.viewAll} (${companies.size - visibleCompanies.size})")
                            }
                        }
                    }

                    if (unnamedPhotoProducts.isNotEmpty()) {
                        items(
                            items = unnamedPhotoProducts,
                            key = { "unnamed_${it.id}" },
                            contentType = { "product_card" }
                        ) { p ->
                            ProductDirectoryItemCard(
                                p = p,
                                strings = strings,
                                onOpenDetail = { onOpenProductDetail(p.id) },
                                onSellProduct = { onSellProduct(p) }
                            )
                        }
                    }
                }
            } else {
                if (filteredProducts.isEmpty()) {
                    item(key = "filtered_empty", contentType = "empty_state") {
                        EmptyStateCard(
                            icon = Icons.Filled.SearchOff,
                            title = strings.noProductsFound
                        )
                    }
                    item(key = "filtered_add_btn", contentType = "action_btn") {
                        Button(
                            onClick = onOpenManualAdd,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("empty_search_manual_entry_btn")
                        ) {
                            Icon(Icons.Filled.AddCircle, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.addProduct)
                        }
                    }
                } else {
                    items(
                        items = visibleProducts,
                        key = { it.id },
                        contentType = { "product_card" }
                    ) { p ->
                        ProductDirectoryItemCard(
                            p = p,
                            strings = strings,
                            onOpenDetail = { onOpenProductDetail(p.id) },
                            onSellProduct = { onSellProduct(p) }
                        )
                    }
                    if (filteredProducts.size > visibleProducts.size) {
                        item(key = "products_load_more", contentType = "load_more") {
                            OutlinedButton(
                                onClick = { productsLimit += 50 },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${strings.viewAll} (${filteredProducts.size - visibleProducts.size})")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductDirectoryItemCard(
    p: ShopProductEntity,
    strings: AppStrings,
    onOpenDetail: () -> Unit,
    onSellProduct: () -> Unit
) {
    val displayName = p.productName.ifBlank { strings.unnamedPhotoProduct }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail),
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
                modifier = Modifier.size(56.dp),
                cornerRadius = 10.dp,
                placeholderIconSize = 22.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "${displayName}${if (p.packageSize.isNotBlank()) " (${p.packageSize})" else ""}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (p.companyName.isNotBlank() || p.activeIngredient.isNotBlank()) {
                    Text(
                        text = listOfNotNull(
                            p.companyName.takeIf { it.isNotBlank() },
                            p.activeIngredient.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StockStatusBadge(p.quantity, p.minStock, strings)
                    if (p.isOfficiallyVerified) {
                        VerificationBadge(true, strings)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = Formatters.formatTaka(p.sellingPrice),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = AgroGreenPrimary
                )
                Text(
                    text = Formatters.formatQuantity(p.quantity, p.unit),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalIconButton(
                    onClick = onSellProduct,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("product_quick_sell_${p.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ShoppingCart,
                        contentDescription = strings.sellNow,
                        tint = AgroGreenPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductEntryScreen(
    strings: AppStrings,
    prefill: ProductPrefill,
    masterCompanies: List<MasterCompanyEntity>,
    masterProducts: List<MasterProductEntity>,
    catalogCompanies: List<DaePesticideCompanyEntity> = emptyList(),
    selectedCatalogCompany: DaePesticideCompanyEntity? = null,
    catalogProductsForSelectedCompany: List<DaePesticideProductEntity> = emptyList(),
    onSelectCatalogCompany: (DaePesticideCompanyEntity?) -> Unit = {},
    onAddManualCompany: (companyName: String, nameBn: String, onCreated: (DaePesticideCompanyEntity) -> Unit) -> Unit = { _, _, _ -> },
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
    isSubmitting: Boolean = false,
    isSearchingDb: Boolean = false,
    capturedBarcode: String? = null,
    onClearCapturedBarcode: () -> Unit = {},
    onOpenBarcodeScanner: () -> Unit = {},
    onBack: () -> Unit,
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
    onSave: (
        existingId: String?,
        masterProductId: String?,
        companyName: String,
        brand: String,
        productName: String,
        category: String,
        activeIngredient: String,
        packageSize: String,
        unit: String,
        barcode: String,
        qrCode: String,
        productCode: String,
        registrationNumber: String,
        formulation: String,
        strength: String,
        cropUse: String,
        recommendedCrops: String,
        recommendedPests: String,
        dosage: String,
        description: String,
        isOfficiallyVerified: Boolean,
        photoUrl: String,
        photoLocalPath: String,
        photoSignature: String,
        purchasePrice: Double,
        sellingPrice: Double,
        quantity: Double,
        minStock: Double,
        supplier: String,
        dateReceived: String
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val defaultUnit = remember(prefill, strings.lang) {
        if (prefill.existingId == null && prefill.unit == "পিস" && strings.lang == AppLanguage.EN) {
            "piece"
        } else {
            prefill.unit.ifBlank { if (strings.lang == AppLanguage.BN) "পিস" else "piece" }
        }
    }

    var companyCatalogQuery by rememberSaveable { mutableStateOf("") }
    var productCatalogQuery by rememberSaveable { mutableStateOf("") }
    var companyDropdownExpanded by remember { mutableStateOf(false) }
    var productDropdownExpanded by remember { mutableStateOf(false) }
    var unitDropdownExpanded by remember { mutableStateOf(false) }
    var selectedCatalogProductPreview by remember { mutableStateOf<DaePesticideProductEntity?>(null) }
    var showAddCompanyDialog by remember { mutableStateOf(false) }
    var showAddProductDialog by remember { mutableStateOf(false) }
    var showValidationErrors by remember { mutableStateOf(false) }
    var didInitCompanyFromPrefill by rememberSaveable { mutableStateOf(false) }

    var existingProductId by rememberSaveable { mutableStateOf(prefill.existingId) }
    var masterProductId by rememberSaveable { mutableStateOf(prefill.masterProductId) }
    var companyName by rememberSaveable { mutableStateOf(prefill.companyName) }
    var brand by rememberSaveable { mutableStateOf(prefill.brand) }
    var productName by rememberSaveable { mutableStateOf(prefill.productName) }
    var category by rememberSaveable { mutableStateOf(prefill.category) }
    var activeIngredient by rememberSaveable { mutableStateOf(prefill.activeIngredient) }
    var packageSize by rememberSaveable { mutableStateOf(prefill.packageSize) }
    var unit by rememberSaveable { mutableStateOf(defaultUnit) }
    var barcode by rememberSaveable { mutableStateOf(prefill.barcode) }
    var qrCode by rememberSaveable { mutableStateOf(prefill.qrCode) }
    var productCode by rememberSaveable { mutableStateOf(prefill.productCode) }
    var registrationNumber by rememberSaveable { mutableStateOf(prefill.registrationNumber) }
    var formulation by rememberSaveable { mutableStateOf(prefill.formulation) }
    var strength by rememberSaveable { mutableStateOf(prefill.strength) }
    var cropUse by rememberSaveable { mutableStateOf(prefill.cropUse) }
    var recommendedCrops by rememberSaveable { mutableStateOf(prefill.recommendedCrops) }
    var recommendedPests by rememberSaveable { mutableStateOf(prefill.recommendedPests) }
    var dosage by rememberSaveable { mutableStateOf(prefill.dosage) }
    var description by rememberSaveable { mutableStateOf(prefill.description) }
    var isOfficiallyVerified by rememberSaveable { mutableStateOf(prefill.isOfficiallyVerified) }
    var photoUrl by rememberSaveable { mutableStateOf(prefill.photoUrl) }
    var photoLocalPath by rememberSaveable { mutableStateOf(prefill.photoLocalPath) }
    var photoSignature by rememberSaveable { mutableStateOf(prefill.photoSignature) }
    var purchasePrice by rememberSaveable { mutableStateOf(if (prefill.purchasePrice > 0) prefill.purchasePrice.toString() else "") }
    var sellingPrice by rememberSaveable { mutableStateOf(if (prefill.sellingPrice > 0) prefill.sellingPrice.toString() else "") }
    var quantity by rememberSaveable { mutableStateOf(if (prefill.quantity > 0) prefill.quantity.toString() else "") }
    var minStock by rememberSaveable { mutableStateOf(if (prefill.existingId != null && prefill.minStock > 0) prefill.minStock.toString() else "") }
    var supplier by rememberSaveable { mutableStateOf(prefill.supplier) }
    var dateReceived by rememberSaveable { mutableStateOf(prefill.dateReceived) }
    var autofillNotice by remember { mutableStateOf<String?>(null) }
    var autofillMatchedExisting by remember { mutableStateOf(prefill.existingId != null) }

    val availableUnits = remember(strings.lang) {
        if (strings.lang == AppLanguage.BN) {
            listOf("মি.লি.", "লিটার", "গ্রাম", "কেজি", "পিস", "ট্যাবলেট", "বোতল", "প্যাকেট", "ব্যাগ", "কার্টন")
        } else {
            listOf("ml", "liter", "gram", "kg", "piece", "tablet", "bottle", "pack", "bag", "carton")
        }
    }

    fun clearSelectedProductFields() {
        selectedCatalogProductPreview = null
        productCatalogQuery = ""
        productDropdownExpanded = false
        productName = ""
        activeIngredient = ""
        registrationNumber = ""
        recommendedCrops = ""
        recommendedPests = ""
        dosage = ""
        cropUse = ""
        formulation = ""
        strength = ""
        packageSize = ""
        productCode = ""
        isOfficiallyVerified = false
    }

    fun applyAutofill(hit: ProductAutofillResult) {
        if (!hit.existingShopProductId.isNullOrBlank()) existingProductId = hit.existingShopProductId
        if (!hit.masterProductId.isNullOrBlank()) masterProductId = hit.masterProductId
        if (hit.companyName.isNotBlank()) {
            companyName = hit.companyName
            val normTarget = CatalogNormalizer.normalizeCompanyName(hit.companyName)
            val canonTarget = CatalogNormalizer.canonicalCompanyKey(hit.companyName)
            catalogCompanies.firstOrNull {
                it.effectiveNormalizedName == normTarget ||
                    CatalogNormalizer.canonicalCompanyKey(it.name) == canonTarget
            }?.let { onSelectCatalogCompany(it) }
        }
        if (hit.brand.isNotBlank()) brand = hit.brand
        if (hit.productName.isNotBlank()) productName = hit.productName
        if (hit.category.isNotBlank()) category = hit.category
        if (hit.activeIngredient.isNotBlank()) activeIngredient = hit.activeIngredient
        if (hit.packageSize.isNotBlank()) packageSize = hit.packageSize
        if (hit.unit.isNotBlank()) unit = hit.unit
        if (hit.barcode.isNotBlank()) barcode = hit.barcode
        if (hit.qrCode.isNotBlank()) qrCode = hit.qrCode
        if (hit.productCode.isNotBlank()) productCode = hit.productCode
        if (hit.registrationNumber.isNotBlank()) registrationNumber = hit.registrationNumber
        if (hit.formulation.isNotBlank()) formulation = hit.formulation
        if (hit.strength.isNotBlank()) strength = hit.strength
        if (hit.cropUse.isNotBlank()) cropUse = hit.cropUse
        if (hit.recommendedCrops.isNotBlank()) recommendedCrops = hit.recommendedCrops
        if (hit.recommendedPests.isNotBlank()) recommendedPests = hit.recommendedPests
        if (hit.dosage.isNotBlank()) dosage = hit.dosage
        if (hit.description.isNotBlank()) description = hit.description
        if (hit.isOfficiallyVerified) isOfficiallyVerified = true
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
        autofillMatchedExisting = hit.existingShopProductId != null
        autofillNotice = if (hit.existingShopProductId != null) {
            strings.updatingExistingProductNotice
        } else {
            strings.productAutofilledFromDb
        }
    }

    fun applySelectedCatalogProduct(comp: DaePesticideCompanyEntity, prod: DaePesticideProductEntity) {
        companyName = comp.name
        brand = comp.name
        productName = prod.bilingualDisplayName
        category = prod.pesticideCategory.ifBlank { strings.pesticidesCategory }
        activeIngredient = prod.genericName
        registrationNumber = prod.registrationNumber
        formulation = prod.formulation
        strength = prod.strength
        if (prod.packSize.isNotBlank()) packageSize = prod.packSize
        if (prod.unit.isNotBlank()) unit = prod.unit
        recommendedCrops = prod.recommendedCrops.ifBlank { prod.cropUse }
        recommendedPests = prod.recommendedPests
        dosage = prod.dosage
        val formattedCropUse = listOfNotNull(
            prod.recommendedCrops.takeIf { it.isNotBlank() },
            prod.recommendedPests.takeIf { it.isNotBlank() },
            prod.dosage.takeIf { it.isNotBlank() }?.let { "${strings.dosageLabel}: $it" }
        ).joinToString(" • ").ifBlank { prod.cropUse }
        cropUse = formattedCropUse
        productCode = prod.registrationNumber
        isOfficiallyVerified = prod.isOfficiallyVerified
        selectedCatalogProductPreview = prod
        productCatalogQuery = ""
        productDropdownExpanded = false
        autofillMatchedExisting = false
        autofillNotice = strings.productAutofilledFromDb
    }

    LaunchedEffect(capturedBarcode) {
        if (!capturedBarcode.isNullOrBlank()) {
            barcode = capturedBarcode
            autofillNotice = strings.barcodeCapturedMsg
            autofillMatchedExisting = false
            onClearCapturedBarcode()
        }
    }

    LaunchedEffect(catalogCompanies) {
        if (!didInitCompanyFromPrefill) {
            if (prefill.companyName.isBlank()) {
                onSelectCatalogCompany(null)
                didInitCompanyFromPrefill = true
            } else if (catalogCompanies.isNotEmpty()) {
                val normTarget = CatalogNormalizer.normalizeCompanyName(prefill.companyName)
                val canonTarget = CatalogNormalizer.canonicalCompanyKey(prefill.companyName)
                val matched = catalogCompanies.firstOrNull {
                    it.effectiveNormalizedName == normTarget ||
                        CatalogNormalizer.canonicalCompanyKey(it.name) == canonTarget
                }
                if (matched != null) {
                    onSelectCatalogCompany(matched)
                }
                didInitCompanyFromPrefill = true
            }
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

    val sortedCatalogCompanies = remember(catalogCompanies) {
        catalogCompanies.sortedBy { it.name.lowercase() }
    }
    val filteredCatalogCompanies = remember(sortedCatalogCompanies, companyCatalogQuery) {
        sortedCatalogCompanies.filter { comp ->
            CatalogNormalizer.matchesQuery(
                companyCatalogQuery,
                comp.name,
                comp.nameBn,
                comp.effectiveNormalizedName
            )
        }
    }
    val filteredCatalogProducts = remember(catalogProductsForSelectedCompany, productCatalogQuery) {
        catalogProductsForSelectedCompany
            .sortedBy { it.brandName.lowercase() }
            .filter { prod ->
                CatalogNormalizer.matchesQuery(
                    productCatalogQuery,
                    prod.brandName,
                    prod.brandNameBn,
                    prod.effectiveNormalizedProductName,
                    prod.registrationNumber,
                    prod.genericName,
                    prod.formulation,
                    prod.recommendedCrops,
                    prod.recommendedPests
                )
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

            // 1. COMPANY DROPDOWN (Alphabetical + Searchable EN/BN)
            Text(
                text = "১. ${strings.company} *",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = AgroGreenPrimary
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        companyDropdownExpanded = !companyDropdownExpanded
                        if (companyDropdownExpanded) productDropdownExpanded = false
                    }
                    .testTag("company_dropdown_selector"),
                shape = RoundedCornerShape(12.dp),
                color = if (selectedCatalogCompany != null) AgroGreenContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (selectedCatalogCompany != null || companyDropdownExpanded) AgroGreenPrimary else MaterialTheme.colorScheme.outline
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                selectedCatalogCompany != null -> selectedCatalogCompany.name
                                companyName.isNotBlank() -> companyName
                                else -> strings.selectCompany
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (companyName.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (companyName.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selectedCatalogCompany != null && selectedCatalogCompany.nameBn.isNotBlank()) {
                            Text(
                                text = selectedCatalogCompany.nameBn,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedCatalogCompany != null) {
                            IconButton(
                                onClick = {
                                    onSelectCatalogCompany(null)
                                    companyName = ""
                                    brand = ""
                                    companyCatalogQuery = ""
                                    clearSelectedProductFields()
                                    companyDropdownExpanded = true
                                },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("clear_selected_company_btn")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = strings.cancel, modifier = Modifier.size(18.dp))
                            }
                        }
                        Icon(
                            imageVector = if (companyDropdownExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = strings.selectCompany
                        )
                    }
                }
            }

            if (companyDropdownExpanded) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    border = BorderStroke(1.dp, AgroGreenPrimary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = companyCatalogQuery,
                            onValueChange = { companyCatalogQuery = it },
                            label = { Text(strings.searchCompany) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (companyCatalogQuery.isNotEmpty()) {
                                    IconButton(onClick = { companyCatalogQuery = "" }) {
                                        Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("catalog_company_search_input")
                        )

                        if (filteredCatalogCompanies.isNotEmpty()) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(filteredCatalogCompanies, key = { it.id }) { comp ->
                                    val isCurrent = selectedCatalogCompany?.id == comp.id
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val changed = selectedCatalogCompany?.id != comp.id
                                                onSelectCatalogCompany(comp)
                                                companyName = comp.name
                                                brand = comp.name
                                                companyCatalogQuery = ""
                                                companyDropdownExpanded = false
                                                if (changed) {
                                                    clearSelectedProductFields()
                                                    productDropdownExpanded = true
                                                }
                                            }
                                            .testTag("catalog_company_item_${comp.id}"),
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isCurrent) AgroGreenContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = comp.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (comp.nameBn.isNotBlank()) {
                                                    Text(
                                                        text = comp.nameBn,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = "${comp.registeredProductCount} টি",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AgroGreenPrimary
                                                )
                                                CatalogSourceBadge(
                                                    isOfficiallyVerified = comp.isOfficiallyVerified,
                                                    strings = strings
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = strings.noProductsFound,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedButton(
                            onClick = { showAddCompanyDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .testTag("add_custom_company_btn")
                        ) {
                            Icon(Icons.Filled.AddBusiness, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.addCompanyManually, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // 2. PRODUCT / BRAND DROPDOWN (Strictly Dependent on Selected Company Only)
            Text(
                text = "২. ${strings.productName} / ${strings.brand} *",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = AgroGreenPrimary
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (selectedCatalogCompany != null) {
                            productDropdownExpanded = !productDropdownExpanded
                            if (productDropdownExpanded) companyDropdownExpanded = false
                        } else {
                            companyDropdownExpanded = true
                        }
                    }
                    .testTag("product_dropdown_selector"),
                shape = RoundedCornerShape(12.dp),
                color = if (selectedCatalogProductPreview != null) AgroGreenContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (selectedCatalogProductPreview != null || productDropdownExpanded) AgroGreenPrimary else MaterialTheme.colorScheme.outline
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                selectedCatalogCompany == null && productName.isBlank() -> strings.selectCompanyFirstHint
                                productName.isNotBlank() -> productName
                                else -> strings.selectProduct
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (productName.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (productName.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selectedCatalogCompany != null) {
                            Text(
                                text = "${selectedCatalogCompany.name} (${catalogProductsForSelectedCompany.size} টি পণ্য)",
                                style = MaterialTheme.typography.labelSmall,
                                color = AgroGreenPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = if (productDropdownExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = strings.selectProduct
                    )
                }
            }

            if (productDropdownExpanded && selectedCatalogCompany != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    border = BorderStroke(1.dp, AgroGreenPrimary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = productCatalogQuery,
                            onValueChange = { productCatalogQuery = it },
                            label = { Text("${strings.selectProduct} (${selectedCatalogCompany.name})") },
                            placeholder = { Text("English / বাংলা / জেনেরিক / AP নং") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (productCatalogQuery.isNotEmpty()) {
                                    IconButton(onClick = { productCatalogQuery = "" }) {
                                        Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("catalog_product_search_input")
                        )

                        if (filteredCatalogProducts.isNotEmpty()) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(filteredCatalogProducts, key = { it.id }) { prod ->
                                    val isSelected = selectedCatalogProductPreview?.id == prod.id
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                applySelectedCatalogProduct(selectedCatalogCompany, prod)
                                            }
                                            .testTag("catalog_product_item_${prod.id}"),
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) AgroGreenContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) AgroGreenPrimary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = prod.brandName,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    if (prod.brandNameBn.isNotBlank() && !prod.brandNameBn.equals(prod.brandName, ignoreCase = true)) {
                                                        Text(
                                                            text = prod.brandNameBn,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            fontWeight = FontWeight.Medium
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                                CatalogSourceBadge(
                                                    isOfficiallyVerified = prod.isOfficiallyVerified,
                                                    strings = strings
                                                )
                                            }
                                            val metaParts = listOfNotNull(
                                                prod.registrationNumber.takeIf { it.isNotBlank() },
                                                prod.genericName.takeIf { it.isNotBlank() },
                                                prod.formulation.takeIf { it.isNotBlank() },
                                                prod.packSize.takeIf { it.isNotBlank() }
                                            )
                                            if (metaParts.isNotEmpty()) {
                                                Text(
                                                    text = metaParts.joinToString(" • "),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = strings.noProductsFound,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedButton(
                            onClick = { showAddProductDialog = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .testTag("add_custom_product_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.addProductManually, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Allow manual entry / editing of Company & Product Name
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
                    .testTag("product_company_input")
            )

            OutlinedTextField(
                value = productName,
                onValueChange = { productName = it },
                label = { Text("${strings.productName} *") },
                isError = showValidationErrors && productName.isBlank(),
                supportingText = if (showValidationErrors && productName.isBlank()) {
                    { Text(strings.requiredFieldHint) }
                } else null,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_name_input")
            )

            // 3. PRODUCT SIZE / QUANTITY & UNIT (REQUIRED)
            Text(
                text = "৩. ${strings.productSizeQtyRequired} *",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = AgroGreenPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = packageSize,
                    onValueChange = { packageSize = it },
                    label = { Text("${strings.productSizeQtyRequired} *") },
                    placeholder = { Text("১০০ / ৫০০ / ১") },
                    isError = showValidationErrors && packageSize.isBlank(),
                    supportingText = if (showValidationErrors && packageSize.isBlank()) {
                        { Text(strings.requiredFieldHint) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("product_pack_size_input")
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
                            .testTag("product_unit_dropdown")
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
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_category_input")
            )

            // PRICE (Selling + Purchase — Optional)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sellingPrice,
                    onValueChange = { sellingPrice = it },
                    label = { Text("${strings.sellingPrice} (${strings.optionalLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("product_selling_price_input")
                )
                OutlinedTextField(
                    value = purchasePrice,
                    onValueChange = { purchasePrice = it },
                    label = { Text("${strings.purchasePrice} (${strings.optionalLabel})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("product_purchase_price_input")
                )
            }

            // STOCK QUANTITY & MIN STOCK (Optional)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = it },
                    label = { Text(strings.stockQuantityOptional) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("product_quantity_input")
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

            // CROP & APPLICATION DOSE (Optional)
            OutlinedTextField(
                value = recommendedCrops,
                onValueChange = { recommendedCrops = it },
                label = { Text("${strings.recommendedCropsLabel} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_crop_input")
            )

            OutlinedTextField(
                value = dosage,
                onValueChange = { dosage = it },
                label = { Text("${strings.dosageLabel} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_dosage_input")
            )

            // TARGET PEST / DISEASE & ACTIVE INGREDIENT (Optional)
            OutlinedTextField(
                value = recommendedPests,
                onValueChange = { recommendedPests = it },
                label = { Text("${strings.recommendedPestsLabel} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_pest_input")
            )

            OutlinedTextField(
                value = activeIngredient,
                onValueChange = { activeIngredient = it },
                label = { Text("${strings.genericName} / ${strings.activeIngredient} (${strings.optionalLabel})") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_generic_input")
            )

            // PRODUCT PHOTO UPLOAD (Optional)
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

            // BARCODE: Both Optional Manual Barcode Entry AND Optional Barcode Scanner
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
                        IconButton(
                            onClick = onOpenBarcodeScanner,
                            modifier = Modifier.testTag("scan_barcode_icon_btn")
                        ) {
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
                    .testTag("product_barcode_input")
            )

            OutlinedButton(
                onClick = onOpenBarcodeScanner,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("scan_barcode_entry_btn")
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.scanBarcodeOptional, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            // ADDITIONAL PRODUCT INFORMATION (Optional)
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("${strings.descriptionLabel} (${strings.optionalLabel})") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_description_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = supplier,
                    onValueChange = { supplier = it },
                    label = { Text("${strings.supplier} (${strings.optionalLabel})") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = dateReceived,
                    onValueChange = { dateReceived = it },
                    label = { Text("${strings.dateReceived} (${strings.optionalLabel})") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedButton(
                onClick = {
                    onLookupProduct(barcode, qrCode, productCode, registrationNumber, productName, companyName, packageSize) { hit ->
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
                    .height(42.dp)
                    .testTag("product_entry_check_db_btn")
            ) {
                Icon(Icons.Filled.ManageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.checkingDbButton, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = {
                    val missingRequired = productName.isBlank() ||
                        companyName.isBlank() ||
                        packageSize.isBlank() ||
                        unit.isBlank()
                    showValidationErrors = missingRequired
                    val resolvedCropUse = cropUse.ifBlank {
                        listOfNotNull(
                            recommendedCrops.takeIf { it.isNotBlank() },
                            recommendedPests.takeIf { it.isNotBlank() },
                            dosage.takeIf { it.isNotBlank() }?.let { "${strings.dosageLabel}: $it" }
                        ).joinToString(" • ")
                    }
                    onSave(
                        existingProductId,
                        masterProductId,
                        companyName,
                        brand.ifBlank { companyName },
                        productName,
                        category,
                        activeIngredient,
                        packageSize,
                        unit,
                        barcode,
                        qrCode,
                        productCode.ifBlank { registrationNumber },
                        registrationNumber,
                        formulation,
                        strength,
                        resolvedCropUse,
                        recommendedCrops,
                        recommendedPests,
                        dosage,
                        description,
                        isOfficiallyVerified,
                        photoUrl,
                        photoLocalPath,
                        photoSignature,
                        purchasePrice.toDoubleOrNull() ?: 0.0,
                        sellingPrice.toDoubleOrNull() ?: 0.0,
                        quantity.toDoubleOrNull() ?: 0.0,
                        minStock.toDoubleOrNull() ?: 5.0,
                        supplier,
                        dateReceived
                    )
                },
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_product_btn")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Filled.AddCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (existingProductId != null) strings.save else strings.addProduct,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showAddCompanyDialog) {
        AddCatalogCompanyDialog(
            strings = strings,
            initialName = companyCatalogQuery.ifBlank { companyName },
            onDismiss = { showAddCompanyDialog = false },
            onConfirm = { newName, newBn ->
                showAddCompanyDialog = false
                onAddManualCompany(newName, newBn) { created ->
                    onSelectCatalogCompany(created)
                    companyName = created.name
                    brand = created.name
                    companyCatalogQuery = ""
                    companyDropdownExpanded = false
                    clearSelectedProductFields()
                    isOfficiallyVerified = created.isOfficiallyVerified
                    productDropdownExpanded = true
                }
            }
        )
    }

    val activeComp = selectedCatalogCompany
    if (showAddProductDialog && activeComp != null) {
        AddCatalogProductDialog(
            strings = strings,
            company = activeComp,
            initialName = productCatalogQuery.ifBlank { productName },
            onDismiss = { showAddProductDialog = false },
            onConfirm = { pName, pNameBn, pReg, pGeneric, pForm ->
                showAddProductDialog = false
                onAddManualProduct(
                    activeComp.id,
                    activeComp.name,
                    pName,
                    pNameBn,
                    pReg,
                    pGeneric,
                    pForm
                ) { created ->
                    applySelectedCatalogProduct(activeComp, created)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDetailScreen(
    strings: AppStrings,
    product: ShopProductEntity,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onSell: () -> Unit,
    onStockEntry: () -> Unit
) {
    val totalStockValue = kotlin.math.max(0.0, product.quantity) * product.purchasePrice
    val displayName = product.productName.ifBlank { strings.unnamedPhotoProduct }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(displayName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                },
                actions = {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Filled.Edit, contentDescription = strings.edit)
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (product.photoLocalPath.isNotBlank() || product.photoUrl.isNotBlank()) {
                ProductPhotoView(
                    photoLocalPath = product.photoLocalPath,
                    photoUrl = product.photoUrl,
                    contentDescription = displayName,
                    cornerRadius = 16.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(product.companyName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        StockStatusBadge(product.quantity, product.minStock, strings)
                    }
                    Text(
                        "${displayName}${if (product.packageSize.isNotBlank()) " (${product.packageSize})" else ""}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    VerificationBadge(isOfficiallyVerified = product.isOfficiallyVerified, strings = strings)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    DetailLine(strings.brand, product.brand)
                    DetailLine(strings.category, product.category)
                    DetailLine(strings.registrationNumber, product.registrationNumber)
                    DetailLine(strings.genericName, product.activeIngredient)
                    DetailLine(strings.formulation, product.formulation)
                    DetailLine(strings.strength, product.strength)
                    DetailLine(strings.recommendedCropsLabel, product.recommendedCrops)
                    DetailLine(strings.recommendedPestsLabel, product.recommendedPests)
                    DetailLine(strings.dosageLabel, product.dosage)
                    DetailLine(strings.cropUse, product.cropUse)
                    DetailLine(strings.packSizeLabel, "${product.packageSize} (${product.unit})")
                    DetailLine(strings.descriptionLabel, product.description)
                    DetailLine(strings.barcode, product.barcode)
                    DetailLine(strings.qrCode, product.qrCode)
                    DetailLine(strings.productCode, product.productCode)
                    DetailLine(strings.currentStock, Formatters.formatQuantity(product.quantity, product.unit))
                    DetailLine(strings.minStock, Formatters.formatQuantity(product.minStock, product.unit))
                    DetailLine(strings.sellingPrice, Formatters.formatTaka(product.sellingPrice))
                    DetailLine(strings.totalStockValueLabel, Formatters.formatTaka(totalStockValue))
                    DetailLine(strings.supplier, product.supplier)
                    DetailLine(strings.entryDate, product.dateReceived)
                }
            }

            // Masked Purchase Price with Working Eye Icon Toggle
            PurchasePriceToggleRow(
                label = strings.purchasePrice,
                purchasePrice = product.purchasePrice,
                testTag = "product_detail_purchase_eye"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSell,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Filled.ShoppingCart, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.navSales)
                }
                OutlinedButton(
                    onClick = onStockEntry,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Filled.AddBox, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.stockEntry)
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockScreen(
    strings: AppStrings,
    products: List<ShopProductEntity>,
    onBack: () -> Unit,
    onOpenStockEntry: (String?) -> Unit,
    onOpenStockHistory: () -> Unit,
    onOpenProductDetail: (String) -> Unit,
    onOpenPhotoSearch: () -> Unit = {},
    onSellProduct: (ShopProductEntity) -> Unit = {}
) {
    var stockSearch by remember { mutableStateOf("") }
    var stockLimit by remember(stockSearch) { mutableIntStateOf(50) }
    val filteredStock = remember(products, stockSearch) {
        if (stockSearch.isBlank()) products
        else products.filter {
            it.productName.contains(stockSearch, ignoreCase = true) ||
                it.companyName.contains(stockSearch, ignoreCase = true) ||
                it.brand.contains(stockSearch, ignoreCase = true) ||
                it.packageSize.contains(stockSearch, ignoreCase = true) ||
                it.registrationNumber.contains(stockSearch, ignoreCase = true) ||
                it.barcode.contains(stockSearch, ignoreCase = true) ||
                it.productCode.contains(stockSearch, ignoreCase = true)
        }
    }
    val visibleStock = remember(filteredStock, stockLimit) { filteredStock.take(stockLimit) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.stockScreen) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenStockHistory) {
                        Icon(Icons.Filled.History, contentDescription = strings.stockHistory)
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onOpenStockEntry(null) },
                icon = { Icon(Icons.Filled.AddBox, contentDescription = null) },
                text = { Text(strings.stockEntry) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = stockSearch,
                onValueChange = { stockSearch = it },
                label = { Text(strings.searchProduct) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (stockSearch.isNotEmpty()) {
                            IconButton(onClick = { stockSearch = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                            }
                        }
                        IconButton(
                            onClick = onOpenPhotoSearch,
                            modifier = Modifier.testTag("stock_photo_search_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = strings.photoSearchTitle,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredStock.isEmpty()) {
                    item(key = "stock_empty", contentType = "empty_state") {
                        EmptyStateCard(
                            icon = Icons.Filled.Inventory,
                            title = if (stockSearch.isNotBlank()) strings.noProductsFound else "স্টক খালি"
                        )
                    }
                } else {
                    items(
                        items = visibleStock,
                        key = { it.id },
                        contentType = { "stock_card" }
                    ) { p ->
                        val stockValue = kotlin.math.max(0.0, p.quantity) * p.purchasePrice
                        val displayName = p.productName.ifBlank { strings.unnamedPhotoProduct }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenProductDetail(p.id) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (p.quantity <= p.minStock) LowStockOrange else MaterialTheme.colorScheme.outline
                            )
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
                                        modifier = Modifier.size(52.dp),
                                        cornerRadius = 10.dp,
                                        placeholderIconSize = 20.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${displayName}${if (p.packageSize.isNotBlank()) " (${p.packageSize})" else ""}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (p.companyName.isNotBlank()) {
                                            Text(p.companyName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StockStatusBadge(p.quantity, p.minStock, strings)
                                            if (p.isOfficiallyVerified) {
                                                VerificationBadge(true, strings)
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = Formatters.formatQuantity(p.quantity, p.unit),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (p.quantity <= p.minStock) LowStockOrange else AgroGreenPrimary
                                        )
                                        Text(
                                            text = "${strings.sellingPrice}: ${Formatters.formatTaka(p.sellingPrice)}",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        FilledTonalIconButton(
                                            onClick = { onSellProduct(p) },
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("stock_quick_sell_${p.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ShoppingCart,
                                                contentDescription = strings.sellNow,
                                                tint = AgroGreenPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                PurchasePriceToggleRow(
                                    label = "${strings.purchasePrice} • ${strings.totalStockValueLabel}: ${Formatters.formatTaka(stockValue)}",
                                    purchasePrice = p.purchasePrice
                                )
                            }
                        }
                    }
                    if (filteredStock.size > visibleStock.size) {
                        item(key = "stock_load_more", contentType = "load_more") {
                            OutlinedButton(
                                onClick = { stockLimit += 50 },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${strings.viewAll} (${filteredStock.size - visibleStock.size})")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockEntryScreen(
    strings: AppStrings,
    products: List<ShopProductEntity>,
    initialProductId: String?,
    isSubmitting: Boolean = false,
    onBack: () -> Unit,
    onOpenPhotoSearch: () -> Unit = {},
    onOpenDaeCompanies: () -> Unit = {},
    onOpenAddProduct: () -> Unit = {},
    onSubmit: (
        productId: String,
        qtyChange: Double,
        purchasePrice: Double,
        sellingPrice: Double,
        supplier: String,
        movementType: String,
        entryDate: String,
        note: String
    ) -> Unit
) {
    var selectedCategoryChoice by remember { mutableStateOf("PESTICIDES") }
    var searchProductFilter by remember { mutableStateOf("") }
    var selectedProduct by remember(initialProductId, products) {
        mutableStateOf(products.firstOrNull { it.id == initialProductId } ?: products.firstOrNull())
    }
    var productMenuOpen by remember { mutableStateOf(false) }
    var quantityText by remember { mutableStateOf("") }
    var purchaseText by remember(selectedProduct) {
        mutableStateOf(selectedProduct?.purchasePrice?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var sellingText by remember(selectedProduct) {
        mutableStateOf(selectedProduct?.sellingPrice?.takeIf { it > 0 }?.toString().orEmpty())
    }
    var supplier by remember(selectedProduct) { mutableStateOf(selectedProduct?.supplier.orEmpty()) }
    var movementType by remember { mutableStateOf("STOCK_RECEIVED") }
    var entryDate by remember { mutableStateOf(Formatters.todayDate()) }
    var note by remember { mutableStateOf("") }

    val filteredExistingProducts = remember(products, searchProductFilter) {
        if (searchProductFilter.isBlank()) products
        else products.filter {
            it.productName.contains(searchProductFilter, true) ||
                it.companyName.contains(searchProductFilter, true) ||
                it.registrationNumber.contains(searchProductFilter, true) ||
                it.barcode.contains(searchProductFilter, true)
        }
    }

    val qtyVal = quantityText.toDoubleOrNull() ?: 0.0
    val purVal = purchaseText.toDoubleOrNull() ?: 0.0
    val totalInValue = kotlin.math.abs(qtyVal) * purVal

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.stockEntry) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Category Selector & DAE / Camera / Manual Flow
            Text(strings.category, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedCategoryChoice == "PESTICIDES",
                    onClick = { selectedCategoryChoice = "PESTICIDES" },
                    label = { Text(strings.pesticidesCategory, maxLines = 1) },
                    modifier = Modifier.testTag("stock_category_pesticides")
                )
                FilterChip(
                    selected = selectedCategoryChoice == "FERTILIZER_SEED",
                    onClick = { selectedCategoryChoice = "FERTILIZER_SEED" },
                    label = { Text("সার / বীজ / অন্যান্য", maxLines = 1) }
                )
            }

            // Stock Intake: Add New Product & DAE Companies (No Camera Product Entry)
            Button(
                onClick = onOpenAddProduct,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("stock_entry_manual_btn")
            ) {
                Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.addProduct, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            if (selectedCategoryChoice == "PESTICIDES") {
                OutlinedButton(
                    onClick = onOpenDaeCompanies,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("stock_entry_dae_companies_btn")
                ) {
                    Icon(Icons.Filled.Verified, contentDescription = null, tint = AgroGreenPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.daeCompanyDirectory, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider()

            if (products.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.Inventory,
                    title = "এখনো দোকানে পণ্য যোগ হয়নি",
                    subtitle = "উপরের '${strings.addProduct}' বা DAE কোম্পানি তালিকা ব্যবহার করুন"
                )
            } else {
                OutlinedTextField(
                    value = searchProductFilter,
                    onValueChange = { searchProductFilter = it },
                    label = { Text(strings.searchProduct) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchProductFilter.isNotEmpty()) {
                                IconButton(onClick = { searchProductFilter = "" }) {
                                    Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                                }
                            }
                            IconButton(
                                onClick = onOpenPhotoSearch,
                                modifier = Modifier.testTag("stock_entry_photo_search_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = strings.photoSearchTitle,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                selectedProduct?.let { sel ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProductPhotoView(
                                photoLocalPath = sel.photoLocalPath,
                                photoUrl = sel.photoUrl,
                                contentDescription = sel.productName.ifBlank { strings.unnamedPhotoProduct },
                                modifier = Modifier.size(48.dp),
                                cornerRadius = 8.dp,
                                placeholderIconSize = 20.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sel.productName.ifBlank { strings.unnamedPhotoProduct },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = listOfNotNull(
                                        sel.companyName.takeIf { it.isNotBlank() },
                                        sel.packageSize.takeIf { it.isNotBlank() },
                                        "${strings.currentStock}: ${Formatters.formatQuantity(sel.quantity, sel.unit)}"
                                    ).joinToString(" • "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = productMenuOpen,
                    onExpandedChange = { productMenuOpen = it }
                ) {
                    OutlinedTextField(
                        value = selectedProduct?.let {
                            val name = it.productName.ifBlank { strings.unnamedPhotoProduct }
                            "$name (${it.packageSize}) - ${it.companyName}"
                        }.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(strings.productName) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = productMenuOpen) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = productMenuOpen,
                        onDismissRequest = { productMenuOpen = false }
                    ) {
                        filteredExistingProducts.forEach { p ->
                            val name = p.productName.ifBlank { strings.unnamedPhotoProduct }
                            DropdownMenuItem(
                                leadingIcon = {
                                    ProductPhotoView(
                                        photoLocalPath = p.photoLocalPath,
                                        photoUrl = p.photoUrl,
                                        contentDescription = name,
                                        modifier = Modifier.size(34.dp),
                                        cornerRadius = 6.dp,
                                        placeholderIconSize = 16.dp
                                    )
                                },
                                text = { Text("$name (${p.packageSize}) • ${p.companyName}") },
                                onClick = {
                                    selectedProduct = p
                                    productMenuOpen = false
                                }
                            )
                        }
                    }
                }

                // Movement Type Chips (localized in Bangla)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("STOCK_RECEIVED", "ADJUSTMENT", "RETURN").forEach { type ->
                        val typeLabel = when (type) {
                            "STOCK_RECEIVED" -> strings.stockReceivedLabel
                            "ADJUSTMENT" -> strings.adjustmentLabel
                            "RETURN" -> strings.returnLabel
                            else -> type
                        }
                        FilterChip(
                            selected = movementType == type,
                            onClick = { movementType = type },
                            label = { Text(typeLabel, maxLines = 1) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text(strings.quantity) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stock_entry_qty_input")
                    )
                    OutlinedTextField(
                        value = entryDate,
                        onValueChange = { entryDate = it },
                        label = { Text(strings.entryDate) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stock_entry_date_input")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = purchaseText,
                        onValueChange = { purchaseText = it },
                        label = { Text(strings.purchasePrice) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellingText,
                        onValueChange = { sellingText = it },
                        label = { Text(strings.sellingPrice) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = supplier,
                    onValueChange = { supplier = it },
                    label = { Text(strings.supplier) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(strings.notes) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AgroGreenContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(strings.todayStockIn, style = MaterialTheme.typography.labelMedium, color = AgroGreenOnContainer)
                        Text(
                            text = "${Formatters.formatQuantity(kotlin.math.abs(qtyVal), selectedProduct?.unit.orEmpty())} × ${Formatters.formatTaka(purVal)} = ${Formatters.formatTaka(totalInValue)}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = AgroGreenOnContainer
                        )
                    }
                }

                Button(
                    onClick = {
                        val prod = selectedProduct ?: return@Button
                        val signedQty = if (movementType == "ADJUSTMENT") qtyVal else kotlin.math.abs(qtyVal)
                        onSubmit(
                            prod.id,
                            signedQty,
                            purVal,
                            sellingText.toDoubleOrNull() ?: 0.0,
                            supplier,
                            movementType,
                            entryDate,
                            note
                        )
                    },
                    enabled = !isSubmitting && selectedProduct != null && qtyVal != 0.0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("confirm_stock_entry_btn")
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text(strings.save, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockHistoryScreen(
    strings: AppStrings,
    movements: List<StockMovementEntity>,
    onBack: () -> Unit
) {
    var movementsLimit by remember { mutableIntStateOf(50) }
    val visibleMovements = remember(movements, movementsLimit) { movements.take(movementsLimit) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.stockHistory) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (movements.isEmpty()) {
                item(key = "movements_empty", contentType = "empty_state") {
                    EmptyStateCard(
                        icon = Icons.Filled.History,
                        title = "স্টক পরিবর্তনের ইতিহাস নেই"
                    )
                }
            } else {
                items(
                    items = visibleMovements,
                    key = { it.id },
                    contentType = { "movement_card" }
                ) { mv ->
                    val localizedMoveType = when (mv.movementType.uppercase()) {
                        "STOCK_RECEIVED" -> strings.stockReceivedLabel
                        "ADJUSTMENT" -> strings.adjustmentLabel
                        "RETURN" -> strings.returnLabel
                        "SALE" -> strings.navSales
                        else -> mv.movementType
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(mv.productName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${if (mv.quantityChange >= 0) "+" else ""}${Formatters.formatQuantity(mv.quantityChange)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (mv.quantityChange >= 0) CashGreen else DueRed
                                )
                            }
                            Text("${mv.companyName} • $localizedMoveType", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "${Formatters.formatQuantity(mv.previousStock)} → ${Formatters.formatQuantity(mv.newStock)} • ${mv.movementDate} ${mv.movementTime}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (mv.userName.isNotBlank()) {
                                Text("${strings.userLabel}: ${mv.userName}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (movements.size > visibleMovements.size) {
                    item(key = "movements_load_more", contentType = "load_more") {
                        OutlinedButton(
                            onClick = { movementsLimit += 50 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${strings.viewAll} (${movements.size - visibleMovements.size})")
                        }
                    }
                }
            }
        }
    }
}
