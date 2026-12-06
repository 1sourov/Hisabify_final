package com.example.ui.retailer

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.core.ReceiptPrinter
import com.example.core.stringsFor
import com.example.data.local.SaleEntity
import com.example.data.repository.DashboardMetricType
import com.example.scanner.CameraScannerScreen
import com.example.scanner.PhotoCameraMode
import com.example.scanner.ProductPhotoCameraScreen
import com.example.scanner.ScannerMode
import com.example.ui.theme.FeedbackBanner
import com.example.ui.theme.UnifiedCameraSearchModalSheet

object RetailerRoutes {
    const val HOME = "home"
    const val SALES = "sales"
    const val PRICE_CHECK = "price_check"
    const val PRODUCTS = "products"
    const val CUSTOMERS = "customers"
    const val PRODUCT_ENTRY = "product_entry"
    const val PRODUCT_DETAIL = "product_detail/{productId}"
    const val CAMERA_SALE = "camera_sale"
    const val CAMERA_PRICE_CHECK = "camera_price_check"
    const val CAMERA_PHOTO_SEARCH = "camera_photo_search/{source}"
    const val CAMERA_SEARCH_QR = "camera_search_qr/{source}"
    const val CAMERA_SEARCH_BARCODE = "camera_search_barcode/{source}"
    const val CAMERA_ENTRY_BARCODE = "camera_entry_barcode"
    const val DAE_COMPANIES = "dae_companies"
    const val DAE_COMPANY_PRODUCTS = "dae_company_products"
    const val MANUAL_PESTICIDE_ENTRY = "manual_pesticide_entry"
    const val STOCK = "stock"
    const val STOCK_ENTRY = "stock_entry"
    const val STOCK_HISTORY = "stock_history"
    const val SALES_HISTORY = "sales_history/{todayOnly}"
    const val CUSTOMER_DETAIL = "customer_detail/{customerId}"
    const val DUE_LEDGER = "due_ledger"
    const val REPORTS = "reports"
    const val EXPENSES = "expenses"
    const val SALESMEN = "salesmen"
    const val SETTINGS = "settings"
    const val DASHBOARD_METRIC_REPORT = "dashboard_metric_report/{metricType}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RetailerAppScaffold(viewModel: RetailerViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    val language by viewModel.language.collectAsStateWithLifecycle()
    val strings = remember(language) { stringsFor(language) }
    val session by viewModel.session.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()

    var selectedSaleDetail by remember { mutableStateOf<SaleEntity?>(null) }
    var productPrefill by remember { mutableStateOf(ProductPrefill()) }
    var preselectedStockProductId by remember { mutableStateOf<String?>(null) }
    var selectedCompanyFilter by remember { mutableStateOf<String?>(null) }
    var cameraSearchSheetSource by remember { mutableStateOf<String?>(null) }

    val bottomRoutes = remember {
        setOf(
            RetailerRoutes.HOME,
            RetailerRoutes.SALES,
            RetailerRoutes.PRICE_CHECK,
            RetailerRoutes.PRODUCTS,
            RetailerRoutes.CUSTOMERS
        )
    }
    val showMainBars = currentRoute in bottomRoutes

    fun navigateBottomTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (showMainBars) {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.app_logo),
                                contentDescription = strings.appName,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = session.shopName.ifBlank { strings.appName },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${session.fullName} (${if (session.isOwner) strings.ownerLabel else strings.salesmanRoleLabel})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { navController.navigate(RetailerRoutes.SETTINGS) },
                            modifier = Modifier.testTag("top_settings_btn")
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = strings.settings)
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (showMainBars) {
                NavigationBar {
                    val items = remember(strings) {
                        listOf(
                            Triple(RetailerRoutes.HOME, strings.navHome, Icons.Filled.Home),
                            Triple(RetailerRoutes.SALES, strings.navSales, Icons.Filled.ShoppingBag),
                            Triple(RetailerRoutes.PRICE_CHECK, strings.navPriceCheck, Icons.Filled.QrCodeScanner),
                            Triple(RetailerRoutes.PRODUCTS, strings.navProducts, Icons.Filled.Inventory2),
                            Triple(RetailerRoutes.CUSTOMERS, strings.navCustomers, Icons.Filled.People)
                        )
                    }
                    items.forEach { (route, label, icon) ->
                        NavigationBarItem(
                            selected = currentRoute == route,
                            onClick = { navigateBottomTab(route) },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("bottom_nav_$route")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            FeedbackBanner(
                message = feedback.message,
                isError = feedback.isError,
                type = feedback.type,
                notificationKey = feedback.id,
                onDismiss = { viewModel.clearFeedback() }
            )

            NavHost(
                navController = navController,
                startDestination = RetailerRoutes.HOME,
                modifier = Modifier.weight(1f)
            ) {
                composable(RetailerRoutes.HOME) {
                    val dashboard by viewModel.homeDashboard.collectAsStateWithLifecycle()
                    val itemsBySaleId by viewModel.itemsBySaleId.collectAsStateWithLifecycle()
                    HomeDashboardScreen(
                        strings = strings,
                        session = session,
                        dashboard = dashboard,
                        itemsBySaleId = itemsBySaleId,
                        onSelectDate = { viewModel.setSelectedHomeDate(it) },
                        onShiftDate = { viewModel.shiftSelectedHomeDate(it) },
                        onOpenSaleDetail = { selectedSaleDetail = it },
                        onOpenStock = { navController.navigate(RetailerRoutes.STOCK) },
                        onOpenStockEntry = {
                            preselectedStockProductId = null
                            navController.navigate(RetailerRoutes.STOCK_ENTRY)
                        },
                        onOpenSalesHistory = { navController.navigate("sales_history/false") },
                        onOpenTodaySalesDetails = { navController.navigate("sales_history/true") },
                        onOpenDueLedger = { navController.navigate(RetailerRoutes.DUE_LEDGER) },
                        onOpenReports = { navController.navigate(RetailerRoutes.REPORTS) },
                        onOpenExpenses = { navController.navigate(RetailerRoutes.EXPENSES) },
                        onOpenSalesmen = { navController.navigate(RetailerRoutes.SALESMEN) },
                        onOpenProductDetail = { pid -> navController.navigate("product_detail/$pid") },
                        onOpenMetricReport = { metric ->
                            navController.navigate("dashboard_metric_report/${metric.routeKey}")
                        }
                    )
                }

                composable(RetailerRoutes.SALES) {
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val customers by viewModel.customers.collectAsStateWithLifecycle()
                    val saleCartItems by viewModel.saleCartItems.collectAsStateWithLifecycle()
                    val saleCustomerName by viewModel.saleCustomerName.collectAsStateWithLifecycle()
                    val saleCustomerPhone by viewModel.saleCustomerPhone.collectAsStateWithLifecycle()
                    val salePaidAmountText by viewModel.salePaidAmountText.collectAsStateWithLifecycle()
                    val saleNotes by viewModel.saleNotes.collectAsStateWithLifecycle()
                    val dashboard by viewModel.homeDashboard.collectAsStateWithLifecycle()
                    val isSubmittingSale by viewModel.isSubmittingSale.collectAsStateWithLifecycle()
                    val openManualSaleSearch by viewModel.openManualSaleSearch.collectAsStateWithLifecycle()

                    SalesScreen(
                        strings = strings,
                        products = shopProducts,
                        customers = customers,
                        cartItems = saleCartItems,
                        customerName = saleCustomerName,
                        customerPhone = saleCustomerPhone,
                        paidAmountText = salePaidAmountText,
                        saleNotes = saleNotes,
                        todayProductsSold = dashboard.actualTodayProductsSold,
                        isSubmitting = isSubmittingSale,
                        openManualSearchTrigger = openManualSaleSearch,
                        onConsumeOpenManualSearch = { viewModel.requestOpenManualSaleSearch(false) },
                        onAddProductToCart = { prod -> viewModel.addProductToCart(prod) },
                        onIncrementCartItem = { pid -> viewModel.incrementCartItem(pid) },
                        onDecrementCartItem = { pid -> viewModel.decrementCartItem(pid) },
                        onUpdateCartItemQty = { pid, qty -> viewModel.updateCartItemQuantity(pid, qty) },
                        onUpdateCartItemCustomPrice = { pid, price -> viewModel.updateCartItemCustomPrice(pid, price) },
                        onRemoveCartItem = { pid -> viewModel.removeCartItem(pid) },
                        onClearCart = { viewModel.clearSaleCart() },
                        onCustomerNameChange = { viewModel.setSaleCustomerName(it) },
                        onCustomerPhoneChange = { viewModel.setSaleCustomerPhone(it) },
                        onSelectExistingCustomer = { viewModel.selectExistingCustomerForSale(it) },
                        onPaidAmountChange = { viewModel.setSalePaidAmountText(it) },
                        onSetPaidFull = { viewModel.setSalePaidFull() },
                        onSetPaidZero = { viewModel.setSalePaidZero() },
                        onNotesChange = { viewModel.setSaleNotes(it) },
                        onOpenCameraSale = { navController.navigate(RetailerRoutes.CAMERA_SALE) },
                        onOpenPhotoSearchSale = { cameraSearchSheetSource = "SALE" },
                        onOpenUnifiedSearchSale = { cameraSearchSheetSource = "SALE" },
                        onOpenSalesHistory = { navController.navigate("sales_history/false") },
                        onPrintReceipt = { sale, items, customerPhone ->
                            ReceiptPrinter.printSaleReceipt(
                                context = context,
                                sale = sale,
                                shopName = session.shopName,
                                customerPhone = customerPhone,
                                strings = strings,
                                items = items
                            )
                        },
                        onShareReceipt = { sale, items, customerPhone ->
                            ReceiptPrinter.shareSaleReceipt(
                                context = context,
                                sale = sale,
                                shopName = session.shopName,
                                customerPhone = customerPhone,
                                strings = strings,
                                items = items
                            )
                        },
                        onCompleteSale = { onCompleted ->
                            viewModel.completeMultiProductSale(onCompleted)
                        }
                    )
                }

                composable(RetailerRoutes.PRICE_CHECK) {
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    PriceCheckScreen(
                        strings = strings,
                        products = shopProducts,
                        onOpenCameraPriceCheck = { navController.navigate(RetailerRoutes.CAMERA_PRICE_CHECK) },
                        onOpenPhotoSearch = { cameraSearchSheetSource = "GENERAL" },
                        onSellProduct = { p ->
                            viewModel.addProductToCart(p)
                            navigateBottomTab(RetailerRoutes.SALES)
                        },
                        onAddStock = { p ->
                            preselectedStockProductId = p.id
                            navController.navigate(RetailerRoutes.STOCK_ENTRY)
                        }
                    )
                }

                composable(RetailerRoutes.PRODUCTS) {
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    ProductsDirectoryScreen(
                        strings = strings,
                        products = shopProducts,
                        selectedCompany = selectedCompanyFilter,
                        onSelectCompany = { selectedCompanyFilter = it },
                        onOpenProductDetail = { pid -> navController.navigate("product_detail/$pid") },
                        onSellProduct = { p ->
                            viewModel.addProductToCart(p)
                            navigateBottomTab(RetailerRoutes.SALES)
                        },
                        onOpenManualAdd = {
                            productPrefill = ProductPrefill()
                            navController.navigate(RetailerRoutes.PRODUCT_ENTRY)
                        },
                        onOpenPhotoSearch = { cameraSearchSheetSource = "GENERAL" },
                        onOpenDaeCompanies = { navController.navigate(RetailerRoutes.DAE_COMPANIES) },
                        onOpenStockScreen = { navController.navigate(RetailerRoutes.STOCK) }
                    )
                }

                composable(RetailerRoutes.CUSTOMERS) {
                    val customers by viewModel.customers.collectAsStateWithLifecycle()
                    CustomersScreen(
                        strings = strings,
                        customers = customers,
                        onOpenCustomerDetail = { cid -> navController.navigate("customer_detail/$cid") },
                        onOpenDueLedger = { navController.navigate(RetailerRoutes.DUE_LEDGER) },
                        onCreateCustomer = { name, phone, addr, notes ->
                            viewModel.saveCustomer(name, phone, addr, notes)
                        }
                    )
                }

                composable(RetailerRoutes.PRODUCT_ENTRY) { entry ->
                    val capturedBarcode by entry.savedStateHandle
                        .getStateFlow<String?>("captured_barcode", null)
                        .collectAsStateWithLifecycle()
                    val masterCompanies by viewModel.masterCompanies.collectAsStateWithLifecycle()
                    val masterProducts by viewModel.masterProducts.collectAsStateWithLifecycle()
                    val allCatalogCompanies by viewModel.allCatalogCompanies.collectAsStateWithLifecycle()
                    val entrySelectedCompany by viewModel.entrySelectedCompany.collectAsStateWithLifecycle()
                    val entryCatalogProducts by viewModel.entryCatalogProducts.collectAsStateWithLifecycle()
                    val isSubmittingStock by viewModel.isSubmittingStock.collectAsStateWithLifecycle()
                    val isSearchingProductDb by viewModel.isSearchingProductDb.collectAsStateWithLifecycle()

                    ProductEntryScreen(
                        strings = strings,
                        prefill = productPrefill,
                        masterCompanies = masterCompanies,
                        masterProducts = masterProducts,
                        catalogCompanies = allCatalogCompanies,
                        selectedCatalogCompany = entrySelectedCompany,
                        catalogProductsForSelectedCompany = entryCatalogProducts,
                        onSelectCatalogCompany = { viewModel.selectEntryCatalogCompany(it) },
                        onAddManualCompany = { name, nameBn, onCreated ->
                            viewModel.addManualCatalogCompany(name, nameBn, onCreated)
                        },
                        onAddManualProduct = { compId, compName, prodName, prodNameBn, regNo, generic, form, onCreated ->
                            viewModel.addManualCatalogProduct(
                                companyId = compId,
                                companyName = compName,
                                productName = prodName,
                                productNameBn = prodNameBn,
                                registrationNumber = regNo,
                                genericName = generic,
                                formulation = form,
                                onCreated = onCreated
                            )
                        },
                        isSubmitting = isSubmittingStock,
                        isSearchingDb = isSearchingProductDb,
                        capturedBarcode = capturedBarcode,
                        onClearCapturedBarcode = { entry.savedStateHandle.remove<String>("captured_barcode") },
                        onOpenBarcodeScanner = { navController.navigate(RetailerRoutes.CAMERA_ENTRY_BARCODE) },
                        onBack = { navController.popBackStack() },
                        onLookupProduct = { bar, qr, code, reg, name, comp, pkg, cb ->
                            viewModel.lookupProductForAdd(bar, qr, code, reg, name, comp, pkg, cb)
                        },
                        onSave = { existingId, masterId, comp, brand, name, cat, ing, pkg, unit, bar, qr, code, regNo, form, str, crop, recCrops, recPests, dosage, desc, verified, pUrl, pLocal, pSig, pur, sell, qty, minS, sup, date ->
                            viewModel.saveProduct(
                                existingId = existingId,
                                masterProductId = masterId,
                                companyName = comp,
                                brand = brand,
                                productName = name,
                                category = cat,
                                activeIngredient = ing,
                                packageSize = pkg,
                                unit = unit,
                                barcode = bar,
                                qrCode = qr,
                                productCode = code,
                                registrationNumber = regNo,
                                formulation = form,
                                strength = str,
                                cropUse = crop,
                                recommendedCrops = recCrops,
                                recommendedPests = recPests,
                                dosage = dosage,
                                description = desc,
                                isOfficiallyVerified = verified,
                                photoUrl = pUrl,
                                photoLocalPath = pLocal,
                                photoSignature = pSig,
                                purchasePrice = pur,
                                sellingPrice = sell,
                                quantity = qty,
                                minStock = minS,
                                supplier = sup,
                                dateReceived = date
                            ) {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                composable(RetailerRoutes.PRODUCT_DETAIL) { entry ->
                    val pid = entry.arguments?.getString("productId").orEmpty()
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val product = remember(shopProducts, pid) { shopProducts.firstOrNull { it.id == pid } }
                    if (product != null) {
                        ProductDetailScreen(
                            strings = strings,
                            product = product,
                            onBack = { navController.popBackStack() },
                            onEdit = {
                                productPrefill = ProductPrefill(
                                    existingId = product.id,
                                    masterProductId = product.masterProductId,
                                    companyName = product.companyName,
                                    brand = product.brand,
                                    productName = product.productName,
                                    category = product.category,
                                    activeIngredient = product.activeIngredient,
                                    packageSize = product.packageSize,
                                    unit = product.unit,
                                    barcode = product.barcode,
                                    qrCode = product.qrCode,
                                    productCode = product.productCode,
                                    registrationNumber = product.registrationNumber,
                                    formulation = product.formulation,
                                    strength = product.strength,
                                    cropUse = product.cropUse,
                                    recommendedCrops = product.recommendedCrops,
                                    recommendedPests = product.recommendedPests,
                                    dosage = product.dosage,
                                    description = product.description,
                                    isOfficiallyVerified = product.isOfficiallyVerified,
                                    photoUrl = product.photoUrl,
                                    photoLocalPath = product.photoLocalPath,
                                    photoSignature = product.photoSignature,
                                    purchasePrice = product.purchasePrice,
                                    sellingPrice = product.sellingPrice,
                                    quantity = product.quantity,
                                    minStock = product.minStock,
                                    supplier = product.supplier,
                                    dateReceived = product.dateReceived
                                )
                                navController.navigate(RetailerRoutes.PRODUCT_ENTRY)
                            },
                            onSell = {
                                viewModel.addProductToCart(product)
                                navigateBottomTab(RetailerRoutes.SALES)
                            },
                            onStockEntry = {
                                preselectedStockProductId = product.id
                                navController.navigate(RetailerRoutes.STOCK_ENTRY)
                            }
                        )
                    }
                }

                composable(RetailerRoutes.CAMERA_SALE) {
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val masterProducts by viewModel.masterProducts.collectAsStateWithLifecycle()
                    val daeAllProductsForScan by viewModel.daeAllProductsForScan.collectAsStateWithLifecycle()
                    CameraScannerScreen(
                        mode = ScannerMode.SALE,
                        strings = strings,
                        shopProducts = shopProducts,
                        masterProducts = masterProducts,
                        daeProducts = daeAllProductsForScan,
                        onBack = { navController.popBackStack() },
                        onConfirmShopProduct = { p ->
                            val added = viewModel.addProductToCart(p)
                            if (added) {
                                navController.popBackStack()
                                navigateBottomTab(RetailerRoutes.SALES)
                            }
                        },
                        onConfirmMasterProduct = {},
                        onEditMatchedProduct = { _, _, _, _, _, _, _, _, _, _ ->
                            navController.popBackStack()
                            navigateBottomTab(RetailerRoutes.SALES)
                        },
                        onRemoteLookupCode = { code, isQr, shopOnly ->
                            viewModel.lookupScannedCodeRemote(code, isQr, shopOnly)
                        },
                        onFallbackSearchProduct = {
                            viewModel.requestOpenManualSaleSearch(true)
                            navController.popBackStack()
                            navigateBottomTab(RetailerRoutes.SALES)
                        },
                        onFallbackSelectCompany = {
                            selectedCompanyFilter = null
                            navController.popBackStack()
                            navigateBottomTab(RetailerRoutes.PRODUCTS)
                        },
                        onFallbackManualEntry = { _, _ ->
                            viewModel.requestOpenManualSaleSearch(true)
                            navController.popBackStack()
                            navigateBottomTab(RetailerRoutes.SALES)
                        }
                    )
                }

                composable(RetailerRoutes.CAMERA_PRICE_CHECK) {
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val masterProducts by viewModel.masterProducts.collectAsStateWithLifecycle()
                    val daeAllProductsForScan by viewModel.daeAllProductsForScan.collectAsStateWithLifecycle()
                    CameraScannerScreen(
                        mode = ScannerMode.PRICE_CHECK,
                        strings = strings,
                        shopProducts = shopProducts,
                        masterProducts = masterProducts,
                        daeProducts = daeAllProductsForScan,
                        onBack = { navController.popBackStack() },
                        onConfirmShopProduct = { p ->
                            navController.popBackStack()
                            navController.navigate("product_detail/${p.id}")
                        },
                        onConfirmMasterProduct = {},
                        onEditMatchedProduct = { _, _, _, _, _, _, _, _, _, _ ->
                            navController.popBackStack()
                        },
                        onRemoteLookupCode = { code, isQr, shopOnly ->
                            viewModel.lookupScannedCodeRemote(code, isQr, shopOnly)
                        },
                        onFallbackSearchProduct = {
                            navController.popBackStack()
                            navigateBottomTab(RetailerRoutes.PRICE_CHECK)
                        },
                        onFallbackSelectCompany = {
                            selectedCompanyFilter = null
                            navController.popBackStack()
                            navigateBottomTab(RetailerRoutes.PRODUCTS)
                        },
                        onFallbackManualEntry = { bar, pkg ->
                            productPrefill = ProductPrefill(barcode = bar, packageSize = pkg)
                            navController.popBackStack()
                            navController.navigate(RetailerRoutes.PRODUCT_ENTRY)
                        }
                    )
                }

                composable(RetailerRoutes.DAE_COMPANIES) {
                    val daeCompanies by viewModel.daeCompanies.collectAsStateWithLifecycle()
                    val daeCompanyCount by viewModel.daeCompanyCount.collectAsStateWithLifecycle()
                    val daeProductCount by viewModel.daeProductCount.collectAsStateWithLifecycle()
                    val daeCompanySearch by viewModel.daeCompanySearch.collectAsStateWithLifecycle()
                    val daeSyncState by viewModel.daeSyncState.collectAsStateWithLifecycle()
                    DaeCompanyListScreen(
                        strings = strings,
                        companies = daeCompanies,
                        totalCompanyCount = daeCompanyCount,
                        totalProductCount = daeProductCount,
                        searchQuery = daeCompanySearch,
                        syncState = daeSyncState,
                        onSearchChange = { viewModel.setDaeCompanySearch(it) },
                        onLoadMore = { viewModel.loadMoreDaeCompanies() },
                        onSyncFromDae = { viewModel.syncOfficialDaeDatabase() },
                        onSelectCompany = { company ->
                            viewModel.selectDaeCompany(company)
                            navController.navigate(RetailerRoutes.DAE_COMPANY_PRODUCTS)
                        },
                        onOpenManualPesticideEntry = {
                            productPrefill = ProductPrefill()
                            navController.navigate(RetailerRoutes.PRODUCT_ENTRY)
                        },
                        onAddManualCompany = { name, nameBn, onCreated ->
                            viewModel.addManualCatalogCompany(name, nameBn, onCreated)
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(RetailerRoutes.DAE_COMPANY_PRODUCTS) {
                    val selectedDaeCompany by viewModel.selectedDaeCompany.collectAsStateWithLifecycle()
                    val daeCompanyProducts by viewModel.daeCompanyProducts.collectAsStateWithLifecycle()
                    val daeProductSearch by viewModel.daeProductSearch.collectAsStateWithLifecycle()
                    val daeProductLimit by viewModel.daeProductLimit.collectAsStateWithLifecycle()
                    val company = selectedDaeCompany
                    if (company != null) {
                        DaeCompanyProductsScreen(
                            strings = strings,
                            company = company,
                            products = daeCompanyProducts,
                            searchQuery = daeProductSearch,
                            currentLimit = daeProductLimit,
                            onSearchChange = { viewModel.setDaeProductSearch(it) },
                            onLoadMore = { viewModel.loadMoreDaeProducts() },
                            onSelectProduct = { daeProd ->
                                viewModel.selectEntryCatalogCompany(company)
                                productPrefill = ProductPrefill(
                                    companyName = daeProd.companyName,
                                    brand = daeProd.companyName,
                                    productName = daeProd.bilingualDisplayName,
                                    category = daeProd.pesticideCategory.ifBlank { strings.pesticidesCategory },
                                    activeIngredient = daeProd.genericName,
                                    packageSize = daeProd.packSize,
                                    unit = daeProd.unit,
                                    productCode = daeProd.registrationNumber,
                                    registrationNumber = daeProd.registrationNumber,
                                    formulation = daeProd.formulation,
                                    strength = daeProd.strength,
                                    cropUse = daeProd.cropUse,
                                    recommendedCrops = daeProd.recommendedCrops.ifBlank { daeProd.cropUse },
                                    recommendedPests = daeProd.recommendedPests,
                                    dosage = daeProd.dosage,
                                    isOfficiallyVerified = daeProd.isOfficiallyVerified
                                )
                                navController.navigate(RetailerRoutes.PRODUCT_ENTRY)
                            },
                            onOpenManualPesticideEntry = {
                                viewModel.selectEntryCatalogCompany(company)
                                productPrefill = ProductPrefill(companyName = company.name, brand = company.name)
                                navController.navigate(RetailerRoutes.PRODUCT_ENTRY)
                            },
                            onAddManualProduct = { compId, compName, prodName, prodNameBn, regNo, generic, form, onCreated ->
                                viewModel.addManualCatalogProduct(
                                    companyId = compId,
                                    companyName = compName,
                                    productName = prodName,
                                    productNameBn = prodNameBn,
                                    registrationNumber = regNo,
                                    genericName = generic,
                                    formulation = form,
                                    onCreated = onCreated
                                )
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                composable(RetailerRoutes.MANUAL_PESTICIDE_ENTRY) { entry ->
                    val capturedBarcode by entry.savedStateHandle
                        .getStateFlow<String?>("captured_barcode", null)
                        .collectAsStateWithLifecycle()
                    val selectedDaeCompany by viewModel.selectedDaeCompany.collectAsStateWithLifecycle()
                    val isSubmittingStock by viewModel.isSubmittingStock.collectAsStateWithLifecycle()
                    val isSearchingProductDb by viewModel.isSearchingProductDb.collectAsStateWithLifecycle()
                    ManualPesticideEntryScreen(
                        strings = strings,
                        defaultCompanyName = selectedDaeCompany?.name.orEmpty(),
                        isSubmitting = isSubmittingStock,
                        isSearchingDb = isSearchingProductDb,
                        capturedBarcode = capturedBarcode,
                        onClearCapturedBarcode = { entry.savedStateHandle.remove<String>("captured_barcode") },
                        onOpenBarcodeScanner = { navController.navigate(RetailerRoutes.CAMERA_ENTRY_BARCODE) },
                        onLookupProduct = { bar, qr, code, reg, name, comp, pkg, cb ->
                            viewModel.lookupProductForAdd(bar, qr, code, reg, name, comp, pkg, cb)
                        },
                        onBack = { navController.popBackStack() },
                        onSaveManualPesticide = { existingId, comp, brandName, generic, regNo, form, str, pkg, unit, cat, crop, recCrops, recPests, dosage, desc, pUrl, pLocal, pSig, pur, sell, qty, minS, sup, entryDate, bar, qr ->
                            viewModel.saveProduct(
                                existingId = existingId,
                                masterProductId = null,
                                companyName = comp,
                                brand = comp,
                                productName = brandName,
                                category = cat,
                                activeIngredient = generic,
                                packageSize = pkg,
                                unit = unit,
                                barcode = bar,
                                qrCode = qr,
                                productCode = regNo,
                                registrationNumber = regNo,
                                formulation = form,
                                strength = str,
                                cropUse = crop,
                                recommendedCrops = recCrops,
                                recommendedPests = recPests,
                                dosage = dosage,
                                description = desc,
                                isOfficiallyVerified = false,
                                photoUrl = pUrl,
                                photoLocalPath = pLocal,
                                photoSignature = pSig,
                                purchasePrice = pur,
                                sellingPrice = sell,
                                quantity = qty,
                                minStock = minS,
                                supplier = sup,
                                dateReceived = entryDate
                            ) {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                composable(RetailerRoutes.CAMERA_PHOTO_SEARCH) { entry ->
                    val source = entry.arguments?.getString("source") ?: "GENERAL"
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    ProductPhotoCameraScreen(
                        mode = PhotoCameraMode.SEARCH_PRODUCT,
                        source = source,
                        strings = strings,
                        shopProducts = shopProducts,
                        onBack = { navController.popBackStack() },
                        onSellProduct = { prod ->
                            val added = viewModel.addProductToCart(prod)
                            if (added || source != "SALE") {
                                navController.popBackStack()
                                navigateBottomTab(RetailerRoutes.SALES)
                            }
                        },
                        onSelectForStock = { prod ->
                            preselectedStockProductId = prod.id
                            navController.popBackStack()
                        },
                        onOpenProductDetail = { pid ->
                            navController.popBackStack()
                            navController.navigate("product_detail/$pid")
                        },
                        onFallbackTextSearch = {
                            if (source == "SALE") {
                                viewModel.requestOpenManualSaleSearch(true)
                            }
                            navController.popBackStack()
                        }
                    )
                }

                composable(RetailerRoutes.CAMERA_SEARCH_QR) { entry ->
                    val source = entry.arguments?.getString("source") ?: "GENERAL"
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val masterProducts by viewModel.masterProducts.collectAsStateWithLifecycle()
                    val daeAllProductsForScan by viewModel.daeAllProductsForScan.collectAsStateWithLifecycle()
                    CameraScannerScreen(
                        mode = ScannerMode.SEARCH_QR_CODE,
                        source = source,
                        strings = strings,
                        shopProducts = shopProducts,
                        masterProducts = masterProducts,
                        daeProducts = daeAllProductsForScan,
                        onBack = { navController.popBackStack() },
                        onConfirmShopProduct = { prod ->
                            val added = viewModel.addProductToCart(prod)
                            if (added || source != "SALE") {
                                navController.popBackStack()
                                navigateBottomTab(RetailerRoutes.SALES)
                            }
                        },
                        onConfirmMasterProduct = {},
                        onEditMatchedProduct = { _, _, _, _, _, _, _, _, _, _ ->
                            navController.popBackStack()
                        },
                        onRemoteLookupCode = { code, isQr, shopOnly ->
                            viewModel.lookupScannedCodeRemote(code, isQr, shopOnly)
                        },
                        onSelectForStock = { prod ->
                            preselectedStockProductId = prod.id
                            navController.popBackStack()
                        },
                        onOpenProductDetail = { pid ->
                            navController.popBackStack()
                            navController.navigate("product_detail/$pid")
                        },
                        onFallbackSearchProduct = {
                            if (source == "SALE") {
                                viewModel.requestOpenManualSaleSearch(true)
                            }
                            navController.popBackStack()
                        },
                        onFallbackSelectCompany = {
                            navController.popBackStack()
                            navController.navigate(RetailerRoutes.DAE_COMPANIES)
                        },
                        onFallbackManualEntry = { _, _ -> navController.popBackStack() }
                    )
                }

                composable(RetailerRoutes.CAMERA_SEARCH_BARCODE) { entry ->
                    val source = entry.arguments?.getString("source") ?: "GENERAL"
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val masterProducts by viewModel.masterProducts.collectAsStateWithLifecycle()
                    val daeAllProductsForScan by viewModel.daeAllProductsForScan.collectAsStateWithLifecycle()
                    CameraScannerScreen(
                        mode = ScannerMode.SEARCH_BARCODE,
                        source = source,
                        strings = strings,
                        shopProducts = shopProducts,
                        masterProducts = masterProducts,
                        daeProducts = daeAllProductsForScan,
                        onBack = { navController.popBackStack() },
                        onConfirmShopProduct = { prod ->
                            val added = viewModel.addProductToCart(prod)
                            if (added || source != "SALE") {
                                navController.popBackStack()
                                navigateBottomTab(RetailerRoutes.SALES)
                            }
                        },
                        onConfirmMasterProduct = {},
                        onEditMatchedProduct = { _, _, _, _, _, _, _, _, _, _ ->
                            navController.popBackStack()
                        },
                        onRemoteLookupCode = { code, isQr, shopOnly ->
                            viewModel.lookupScannedCodeRemote(code, isQr, shopOnly)
                        },
                        onSelectForStock = { prod ->
                            preselectedStockProductId = prod.id
                            navController.popBackStack()
                        },
                        onOpenProductDetail = { pid ->
                            navController.popBackStack()
                            navController.navigate("product_detail/$pid")
                        },
                        onFallbackSearchProduct = {
                            if (source == "SALE") {
                                viewModel.requestOpenManualSaleSearch(true)
                            }
                            navController.popBackStack()
                        },
                        onFallbackSelectCompany = {
                            navController.popBackStack()
                            navController.navigate(RetailerRoutes.DAE_COMPANIES)
                        },
                        onFallbackManualEntry = { _, _ -> navController.popBackStack() }
                    )
                }

                composable(RetailerRoutes.CAMERA_ENTRY_BARCODE) {
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val masterProducts by viewModel.masterProducts.collectAsStateWithLifecycle()
                    val daeAllProductsForScan by viewModel.daeAllProductsForScan.collectAsStateWithLifecycle()
                    CameraScannerScreen(
                        mode = ScannerMode.CAPTURE_BARCODE,
                        strings = strings,
                        shopProducts = shopProducts,
                        masterProducts = masterProducts,
                        daeProducts = daeAllProductsForScan,
                        onBack = { navController.popBackStack() },
                        onConfirmShopProduct = {},
                        onConfirmMasterProduct = {},
                        onEditMatchedProduct = { _, _, _, _, _, _, _, _, _, _ -> navController.popBackStack() },
                        onCodeCaptured = { code ->
                            navController.previousBackStackEntry?.savedStateHandle?.set("captured_barcode", code)
                            navController.popBackStack()
                        },
                        onFallbackSearchProduct = { navController.popBackStack() },
                        onFallbackSelectCompany = { navController.popBackStack() },
                        onFallbackManualEntry = { _, _ -> navController.popBackStack() }
                    )
                }

                composable(RetailerRoutes.STOCK) {
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    StockScreen(
                        strings = strings,
                        products = shopProducts,
                        onBack = { navController.popBackStack() },
                        onOpenStockEntry = { pid ->
                            preselectedStockProductId = pid
                            navController.navigate(RetailerRoutes.STOCK_ENTRY)
                        },
                        onOpenStockHistory = { navController.navigate(RetailerRoutes.STOCK_HISTORY) },
                        onOpenProductDetail = { pid -> navController.navigate("product_detail/$pid") },
                        onOpenPhotoSearch = { cameraSearchSheetSource = "GENERAL" },
                        onSellProduct = { prod ->
                            viewModel.addProductToCart(prod)
                            navigateBottomTab(RetailerRoutes.SALES)
                        }
                    )
                }

                composable(RetailerRoutes.STOCK_ENTRY) {
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val isSubmittingStock by viewModel.isSubmittingStock.collectAsStateWithLifecycle()
                    StockEntryScreen(
                        strings = strings,
                        products = shopProducts,
                        initialProductId = preselectedStockProductId,
                        isSubmitting = isSubmittingStock,
                        onBack = { navController.popBackStack() },
                        onOpenPhotoSearch = { cameraSearchSheetSource = "STOCK_ENTRY" },
                        onOpenDaeCompanies = { navController.navigate(RetailerRoutes.DAE_COMPANIES) },
                        onOpenAddProduct = {
                            productPrefill = ProductPrefill()
                            navController.navigate(RetailerRoutes.PRODUCT_ENTRY)
                        },
                        onSubmit = { pid, qtyChange, pur, sell, sup, type, entryDate, note ->
                            viewModel.addStockEntry(
                                productId = pid,
                                quantityChange = qtyChange,
                                purchasePrice = pur,
                                sellingPrice = sell,
                                supplier = sup,
                                movementType = type,
                                entryDate = entryDate,
                                note = note
                            ) {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                composable(RetailerRoutes.STOCK_HISTORY) {
                    val stockMovements by viewModel.stockMovements.collectAsStateWithLifecycle()
                    StockHistoryScreen(
                        strings = strings,
                        movements = stockMovements,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(RetailerRoutes.SALES_HISTORY) { entry ->
                    val todayOnly = entry.arguments?.getString("todayOnly") == "true"
                    val allSales by viewModel.allSales.collectAsStateWithLifecycle()
                    val allSaleItems by viewModel.allSaleItems.collectAsStateWithLifecycle()
                    SalesHistoryScreen(
                        strings = strings,
                        sales = allSales,
                        saleItems = allSaleItems,
                        todayOnlyDefault = todayOnly,
                        onBack = { navController.popBackStack() },
                        onOpenSaleDetail = { selectedSaleDetail = it }
                    )
                }

                composable(RetailerRoutes.CUSTOMER_DETAIL) { entry ->
                    val cid = entry.arguments?.getString("customerId").orEmpty()
                    val customers by viewModel.customers.collectAsStateWithLifecycle()
                    val allSales by viewModel.allSales.collectAsStateWithLifecycle()
                    val allPayments by viewModel.allPayments.collectAsStateWithLifecycle()
                    val itemsBySaleId by viewModel.itemsBySaleId.collectAsStateWithLifecycle()
                    val customer = remember(customers, cid) { customers.firstOrNull { it.id == cid } }
                    val customerSales = remember(allSales, cid) { allSales.filter { it.customerId == cid } }
                    val customerPayments = remember(allPayments, cid) { allPayments.filter { it.customerId == cid } }
                    if (customer != null) {
                        CustomerDetailScreen(
                            strings = strings,
                            customer = customer,
                            sales = customerSales,
                            payments = customerPayments,
                            itemsBySaleId = itemsBySaleId,
                            onBack = { navController.popBackStack() },
                            onOpenSaleDetail = { selectedSaleDetail = it },
                            onRecordPayment = { amt, note ->
                                viewModel.recordDuePayment(cid, amt, note) {}
                            }
                        )
                    }
                }

                composable(RetailerRoutes.DUE_LEDGER) {
                    val customersWithDue by viewModel.customersWithDue.collectAsStateWithLifecycle()
                    DueLedgerScreen(
                        strings = strings,
                        customersWithDue = customersWithDue,
                        onBack = { navController.popBackStack() },
                        onOpenCustomerDetail = { cid -> navController.navigate("customer_detail/$cid") },
                        onRecordPayment = { cid, amt, note ->
                            viewModel.recordDuePayment(cid, amt, note) {}
                        }
                    )
                }

                composable(RetailerRoutes.REPORTS) {
                    val allSales by viewModel.allSales.collectAsStateWithLifecycle()
                    val stockMovements by viewModel.stockMovements.collectAsStateWithLifecycle()
                    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
                    val customers by viewModel.customers.collectAsStateWithLifecycle()
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()
                    val allSaleItems by viewModel.allSaleItems.collectAsStateWithLifecycle()
                    val allPayments by viewModel.allPayments.collectAsStateWithLifecycle()
                    ReportsScreen(
                        strings = strings,
                        sales = allSales,
                        movements = stockMovements,
                        expenses = expenses,
                        customers = customers,
                        products = shopProducts,
                        saleItems = allSaleItems,
                        payments = allPayments,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(RetailerRoutes.EXPENSES) {
                    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
                    ExpensesScreen(
                        strings = strings,
                        expenses = expenses,
                        onBack = { navController.popBackStack() },
                        onAddExpense = { name, amt, cat, date, note ->
                            viewModel.addExpense(name, amt, cat, date, note) {}
                        }
                    )
                }

                composable(RetailerRoutes.SALESMEN) {
                    val salesmen by viewModel.salesmen.collectAsStateWithLifecycle()
                    SalesmenScreen(
                        strings = strings,
                        salesmen = salesmen,
                        onBack = { navController.popBackStack() },
                        onCreateSalesman = { name, phone, pass ->
                            viewModel.createSalesman(name, phone, pass) {}
                        }
                    )
                }

                composable(RetailerRoutes.DASHBOARD_METRIC_REPORT) { entry ->
                    val metricType = DashboardMetricType.fromRouteKey(entry.arguments?.getString("metricType"))
                    val allSales by viewModel.allSales.collectAsStateWithLifecycle()
                    val allSaleItems by viewModel.allSaleItems.collectAsStateWithLifecycle()
                    val allPayments by viewModel.allPayments.collectAsStateWithLifecycle()
                    val stockMovements by viewModel.stockMovements.collectAsStateWithLifecycle()
                    val customers by viewModel.customers.collectAsStateWithLifecycle()
                    val shopProducts by viewModel.shopProducts.collectAsStateWithLifecycle()

                    DashboardMetricReportScreen(
                        strings = strings,
                        metricType = metricType,
                        sales = allSales,
                        saleItems = allSaleItems,
                        payments = allPayments,
                        movements = stockMovements,
                        customers = customers,
                        products = shopProducts,
                        onBack = { navController.popBackStack() },
                        onOpenSaleDetail = { selectedSaleDetail = it },
                        onOpenCustomerDetail = { cid -> navController.navigate("customer_detail/$cid") },
                        onOpenProductDetail = { pid -> navController.navigate("product_detail/$pid") },
                        onOpenShortcutRoute = { route ->
                            if (route == RetailerRoutes.STOCK_ENTRY) {
                                preselectedStockProductId = null
                            }
                            if (route in bottomRoutes) {
                                navigateBottomTab(route)
                            } else {
                                navController.navigate(route)
                            }
                        }
                    )
                }

                composable(RetailerRoutes.SETTINGS) {
                    SettingsScreen(
                        strings = strings,
                        session = session,
                        onBack = { navController.popBackStack() },
                        onLanguageChange = { viewModel.setLanguage(it) },
                        onToggleNegativeStock = { viewModel.setAllowNegativeStock(it) },
                        onSyncNow = { viewModel.triggerSync() },
                        onLogout = { viewModel.signOut() }
                    )
                }
            }
        }
    }

    selectedSaleDetail?.let { sale ->
        val customers by viewModel.customers.collectAsStateWithLifecycle()
        val itemsBySaleId by viewModel.itemsBySaleId.collectAsStateWithLifecycle()
        val customerPhone = remember(sale, customers) {
            sale.customerPhone.ifBlank {
                customers.firstOrNull { it.id == sale.customerId }?.phone.orEmpty()
            }
        }
        val itemsForSale = itemsBySaleId[sale.id].orEmpty()
        SaleDetailDialog(
            strings = strings,
            sale = sale,
            items = itemsForSale,
            customerPhone = customerPhone,
            onPrintReceipt = {
                ReceiptPrinter.printSaleReceipt(
                    context = context,
                    sale = sale,
                    shopName = session.shopName,
                    customerPhone = customerPhone,
                    strings = strings,
                    items = itemsForSale
                )
            },
            onShareReceipt = {
                ReceiptPrinter.shareSaleReceipt(
                    context = context,
                    sale = sale,
                    shopName = session.shopName,
                    customerPhone = customerPhone,
                    strings = strings,
                    items = itemsForSale
                )
            },
            onDismiss = { selectedSaleDetail = null }
        )
    }

    cameraSearchSheetSource?.let { src ->
        UnifiedCameraSearchModalSheet(
            strings = strings,
            onDismiss = { cameraSearchSheetSource = null },
            onSearchByPhoto = {
                cameraSearchSheetSource = null
                navController.navigate("camera_photo_search/$src")
            },
            onSearchByQrCode = {
                cameraSearchSheetSource = null
                navController.navigate("camera_search_qr/$src")
            },
            onSearchByBarcode = {
                cameraSearchSheetSource = null
                navController.navigate("camera_search_barcode/$src")
            }
        )
    }
}
