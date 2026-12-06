package com.example.ui.retailer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppLanguage
import com.example.core.Formatters
import com.example.core.stringsFor
import com.example.data.local.*
import com.example.data.remote.ApiResult
import com.example.data.remote.SupabaseClient
import com.example.data.repository.DashboardSummaryCalculator
import com.example.data.repository.MultiProductSaleResult
import com.example.data.repository.ProductAutofillResult
import com.example.data.repository.ReportSummary
import com.example.data.repository.SaleLineRequest
import com.example.data.repository.ShopRepository
import com.example.data.repository.StockInsufficientException
import com.example.data.sync.SyncManager
import com.example.scanner.ProductPhotoManager
import com.example.scanner.ScanMatchResult
import com.example.ui.theme.FEEDBACK_AUTO_DISMISS_MS
import com.example.ui.theme.FeedbackType
import com.example.ui.theme.SyncUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToLong

data class SaleCartItem(
    val product: ShopProductEntity,
    val quantity: Double = 1.0,
    val customSalePrice: Double? = null
) {
    val unitPrice: Double get() = customSalePrice ?: product.sellingPrice
    val subtotal: Double get() = max(0.0, unitPrice * quantity)
}

data class TodayProductSoldSummary(
    val productId: String,
    val productName: String,
    val companyName: String,
    val packageSize: String,
    val unit: String,
    val totalQuantity: Double,
    val totalAmount: Double,
    val latestSale: SaleEntity,
    val photoLocalPath: String = "",
    val photoUrl: String = ""
)

data class MonthlySummaryState(
    val monthStartDate: String = "",
    val monthEndDate: String = "",
    val totalSales: Double = 0.0,
    val totalCashReceived: Double = 0.0,
    val totalOutstandingDue: Double = 0.0,
    val totalPartialPaymentsReceived: Double = 0.0,
    val totalProductsSoldQty: Double = 0.0,
    val salesCount: Int = 0,
    val totalStockInValue: Double = 0.0,
    val totalDueCollected: Double = 0.0,
    val activeCustomersCount: Int = 0
)

data class HomeDashboardState(
    val selectedDate: String = Formatters.todayDate(),
    val todayDate: String = Formatters.todayDate(),
    val todaySalesTotal: Double = 0.0,
    val todayCashTotal: Double = 0.0,
    val todayDueTotal: Double = 0.0,
    val todayPartialTotal: Double = 0.0,
    val todayTotalProductsSoldQty: Double = 0.0,
    val todayStockInValue: Double = 0.0,
    val todayExpensesTotal: Double = 0.0,
    val totalStockValue: Double = 0.0,
    val totalCustomers: Int = 0,
    val totalOutstandingDue: Double = 0.0,
    val todaySalesCount: Int = 0,
    val todayProductsSold: List<TodayProductSoldSummary> = emptyList(),
    val actualTodayProductsSold: List<TodayProductSoldSummary> = emptyList(),
    val todaySales: List<SaleEntity> = emptyList(),
    val lowStockProducts: List<ShopProductEntity> = emptyList(),
    val monthlySummary: MonthlySummaryState = MonthlySummaryState()
)

private data class DashboardLedgerSnapshot(
    val sales: List<SaleEntity>,
    val saleItems: List<SaleItemEntity>,
    val payments: List<CustomerPaymentEntity>,
    val movements: List<StockMovementEntity>,
    val expenses: List<ExpenseEntity>
)

data class DaeSyncUiState(
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
    val lastSyncedCount: Int? = null
)

data class RetailerUiFeedback(
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val type: FeedbackType = if (isError) FeedbackType.ERROR else FeedbackType.SUCCESS,
    val id: Long = 0L
)

@OptIn(ExperimentalCoroutinesApi::class)
class RetailerViewModel(
    private val prefs: PreferencesManager,
    private val repository: ShopRepository,
    private val client: SupabaseClient,
    private val syncManager: SyncManager
) : ViewModel() {

    val language: StateFlow<AppLanguage> = prefs.languageFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppLanguage.BN)

    val session: StateFlow<UserSession> = prefs.sessionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSession())

    val syncState: StateFlow<SyncUiState> = syncManager.syncState
    val pendingSyncCount: StateFlow<Int> = syncManager.pendingCount

    val supabaseConfig: StateFlow<SupabaseConfig> = prefs.supabaseConfigFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SupabaseConfig("", ""))

    private val _feedback = MutableStateFlow(RetailerUiFeedback())
    val feedback: StateFlow<RetailerUiFeedback> = _feedback.asStateFlow()

    private var feedbackSeq: Long = 0L
    private var feedbackDismissJob: Job? = null

    private fun setBusyFeedback() {
        feedbackDismissJob?.cancel()
        feedbackDismissJob = null
        _feedback.value = RetailerUiFeedback(isBusy = true, id = ++feedbackSeq)
    }

    private fun emitFeedback(message: String, type: FeedbackType = FeedbackType.SUCCESS) {
        feedbackDismissJob?.cancel()
        val cleanMsg = message.trim()
        if (cleanMsg.isEmpty()) {
            _feedback.value = RetailerUiFeedback()
            return
        }
        val nextId = ++feedbackSeq
        _feedback.value = RetailerUiFeedback(
            isBusy = false,
            message = cleanMsg,
            isError = type == FeedbackType.ERROR,
            type = type,
            id = nextId
        )
        feedbackDismissJob = viewModelScope.launch {
            delay(FEEDBACK_AUTO_DISMISS_MS)
            if (_feedback.value.id == nextId) {
                _feedback.value = RetailerUiFeedback()
            }
        }
    }

    override fun onCleared() {
        feedbackDismissJob?.cancel()
        feedbackDismissJob = null
        super.onCleared()
    }

    private val _isSubmittingStock = MutableStateFlow(false)
    val isSubmittingStock: StateFlow<Boolean> = _isSubmittingStock.asStateFlow()

    private val _isSubmittingSale = MutableStateFlow(false)
    val isSubmittingSale: StateFlow<Boolean> = _isSubmittingSale.asStateFlow()

    private val _isSearchingProductDb = MutableStateFlow(false)
    val isSearchingProductDb: StateFlow<Boolean> = _isSearchingProductDb.asStateFlow()

    private val _daeSyncState = MutableStateFlow(DaeSyncUiState())
    val daeSyncState: StateFlow<DaeSyncUiState> = _daeSyncState.asStateFlow()

    private val shopIdFlow = session.map { it.shopId }.distinctUntilChanged()

    val shopProducts: StateFlow<List<ShopProductEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeShopProducts(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val lowStockProducts: StateFlow<List<ShopProductEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeLowStockProducts(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val customers: StateFlow<List<CustomerEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeCustomers(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val customersWithDue: StateFlow<List<CustomerEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeCustomersWithDue(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allPayments: StateFlow<List<CustomerPaymentEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeAllPayments(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allSales: StateFlow<List<SaleEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeAllSales(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allSaleItems: StateFlow<List<SaleItemEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeAllSaleItems(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val itemsBySaleId: StateFlow<Map<String, List<SaleItemEntity>>> = allSaleItems
        .map { items -> items.groupBy { it.saleId } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val stockMovements: StateFlow<List<StockMovementEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeStockMovements(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val expenses: StateFlow<List<ExpenseEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeExpenses(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val salesmen: StateFlow<List<SalesmanEntity>> = shopIdFlow
        .flatMapLatest { id -> if (id.isBlank()) flowOf(emptyList()) else repository.observeSalesmen(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ==================== PERSISTENT MULTI-PRODUCT SALE CART ====================

    private val _rawSaleCartItems = MutableStateFlow<List<SaleCartItem>>(emptyList())
    val saleCartItems: StateFlow<List<SaleCartItem>> = combine(_rawSaleCartItems, shopProducts) { cart, products ->
        val byId = products.associateBy { it.id }
        cart.map { item -> item.copy(product = byId[item.product.id] ?: item.product) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _saleCustomerId = MutableStateFlow<String?>(null)
    val saleCustomerId: StateFlow<String?> = _saleCustomerId.asStateFlow()

    private val _saleCustomerName = MutableStateFlow("")
    val saleCustomerName: StateFlow<String> = _saleCustomerName.asStateFlow()

    private val _saleCustomerPhone = MutableStateFlow("")
    val saleCustomerPhone: StateFlow<String> = _saleCustomerPhone.asStateFlow()

    private val _salePaidAmountText = MutableStateFlow("")
    val salePaidAmountText: StateFlow<String> = _salePaidAmountText.asStateFlow()

    private val _isAutoFullPaid = MutableStateFlow(true)

    private val _saleNotes = MutableStateFlow("")
    val saleNotes: StateFlow<String> = _saleNotes.asStateFlow()

    private val _openManualSaleSearch = MutableStateFlow(false)
    val openManualSaleSearch: StateFlow<Boolean> = _openManualSaleSearch.asStateFlow()

    val masterCompanies: StateFlow<List<MasterCompanyEntity>> =
        repository.observeActiveMasterCompanies()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val masterCategories: StateFlow<List<MasterCategoryEntity>> =
        repository.observeMasterCategories()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val masterProducts: StateFlow<List<MasterProductEntity>> =
        repository.observeActiveMasterProducts()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ==================== DAE OFFICIAL PESTICIDE REGISTRY ====================

    private val _daeCompanySearch = MutableStateFlow("")
    val daeCompanySearch: StateFlow<String> = _daeCompanySearch.asStateFlow()

    private val _daeCompanyLimit = MutableStateFlow(60)
    val daeCompanyLimit: StateFlow<Int> = _daeCompanyLimit.asStateFlow()

    val daeCompanyCount: StateFlow<Int> = repository.observeDaeCompanyCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val daeProductCount: StateFlow<Int> = repository.observeDaeProductCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val daeCompanies: StateFlow<List<DaePesticideCompanyEntity>> = combine(
        _daeCompanySearch,
        _daeCompanyLimit
    ) { query, limit -> query to limit }
        .flatMapLatest { (query, limit) ->
            repository.observeDaeCompanies(query, limit)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedDaeCompany = MutableStateFlow<DaePesticideCompanyEntity?>(null)
    val selectedDaeCompany: StateFlow<DaePesticideCompanyEntity?> = _selectedDaeCompany.asStateFlow()

    private val _daeProductSearch = MutableStateFlow("")
    val daeProductSearch: StateFlow<String> = _daeProductSearch.asStateFlow()

    private val _daeProductLimit = MutableStateFlow(60)
    val daeProductLimit: StateFlow<Int> = _daeProductLimit.asStateFlow()

    val daeCompanyProducts: StateFlow<List<DaePesticideProductEntity>> = combine(
        _selectedDaeCompany,
        _daeProductSearch,
        _daeProductLimit
    ) { company, query, limit -> Triple(company, query, limit) }
        .flatMapLatest { (company, query, limit) ->
            if (company == null) flowOf(emptyList())
            else repository.observeDaeProductsByCompany(company.id, company.name, query, limit)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val daeAllProductsForScan: StateFlow<List<DaePesticideProductEntity>> =
        repository.searchAllDaeProducts("", 3000)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allCatalogCompanies: StateFlow<List<DaePesticideCompanyEntity>> =
        repository.observeAllDaeCompanies()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _entrySelectedCompany = MutableStateFlow<DaePesticideCompanyEntity?>(null)
    val entrySelectedCompany: StateFlow<DaePesticideCompanyEntity?> = _entrySelectedCompany.asStateFlow()

    val entryCatalogProducts: StateFlow<List<DaePesticideProductEntity>> = _entrySelectedCompany
        .flatMapLatest { company ->
            if (company == null) flowOf(emptyList())
            else repository.observeAllDaeProductsForCompany(company.id, company.name)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun selectEntryCatalogCompany(company: DaePesticideCompanyEntity?) {
        _entrySelectedCompany.value = company
    }

    fun addManualCatalogCompany(
        companyName: String,
        nameBn: String = "",
        onCreated: (DaePesticideCompanyEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.addManualDaeCompany(companyName, nameBn)
                .onSuccess { created ->
                    emitFeedback(
                        message = "${currentStrings().companyAddedSuccess}: ${created.name}",
                        type = FeedbackType.SUCCESS
                    )
                    onCreated(created)
                }
                .onFailure { err ->
                    emitFeedback(
                        message = err.message ?: "কোম্পানি যোগ করা যায়নি",
                        type = FeedbackType.ERROR
                    )
                }
        }
    }

    fun addManualCatalogProduct(
        companyId: String,
        companyName: String,
        productName: String,
        productNameBn: String = "",
        registrationNumber: String = "",
        genericName: String = "",
        formulation: String = "",
        strength: String = "",
        pesticideCategory: String = "Pesticide",
        recommendedCrops: String = "",
        recommendedPests: String = "",
        dosage: String = "",
        packSize: String = "",
        unit: String = "pcs",
        onCreated: (DaePesticideProductEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.addManualDaeProduct(
                companyId = companyId,
                companyName = companyName,
                productName = productName,
                productNameBn = productNameBn,
                registrationNumber = registrationNumber,
                genericName = genericName,
                formulation = formulation,
                strength = strength,
                pesticideCategory = pesticideCategory,
                recommendedCrops = recommendedCrops,
                recommendedPests = recommendedPests,
                dosage = dosage,
                packSize = packSize,
                unit = unit
            ).onSuccess { created ->
                emitFeedback(
                    message = "${currentStrings().productAddedSuccess}: ${created.bilingualDisplayName}",
                    type = FeedbackType.SUCCESS
                )
                onCreated(created)
            }.onFailure { err ->
                emitFeedback(
                    message = err.message ?: "পণ্য যোগ করা যায়নি",
                    type = FeedbackType.ERROR
                )
            }
        }
    }

    fun setDaeCompanySearch(query: String) {
        _daeCompanySearch.value = query
        _daeCompanyLimit.value = 60
    }

    fun loadMoreDaeCompanies() {
        _daeCompanyLimit.value += 60
    }

    fun selectDaeCompany(company: DaePesticideCompanyEntity?) {
        _selectedDaeCompany.value = company
        _daeProductSearch.value = ""
        _daeProductLimit.value = 60
    }

    fun setDaeProductSearch(query: String) {
        _daeProductSearch.value = query
        _daeProductLimit.value = 60
    }

    fun loadMoreDaeProducts() {
        _daeProductLimit.value += 60
    }

    fun syncOfficialDaeDatabase() {
        if (_daeSyncState.value.isSyncing) return
        viewModelScope.launch {
            _daeSyncState.value = DaeSyncUiState(isSyncing = true)
            try {
                repository.syncOfficialDaeDatabase()
                    .onSuccess { (_, productCount) ->
                        _daeSyncState.value = DaeSyncUiState(
                            isSyncing = false,
                            errorMessage = null,
                            lastSyncedCount = productCount
                        )
                        emitFeedback(
                            message = "DAE তালিকা আপডেট সম্পন্ন ($productCount টি পণ্য)",
                            type = FeedbackType.SUCCESS
                        )
                    }
                    .onFailure { err ->
                        val msg = err.message?.takeIf { it.isNotBlank() } ?: "DAE তালিকা সংযোগ ব্যর্থ হয়েছে"
                        _daeSyncState.value = DaeSyncUiState(isSyncing = false, errorMessage = msg)
                        emitFeedback(message = msg, type = FeedbackType.ERROR)
                    }
            } finally {
                if (_daeSyncState.value.isSyncing) {
                    _daeSyncState.value = _daeSyncState.value.copy(isSyncing = false)
                }
            }
        }
    }

    private val _selectedHomeDate = MutableStateFlow(Formatters.todayDate())
    val selectedHomeDate: StateFlow<String> = _selectedHomeDate.asStateFlow()

    fun setSelectedHomeDate(date: String) {
        val today = Formatters.todayDate()
        val clean = date.trim().ifBlank { today }
        _selectedHomeDate.value = if (clean > today) today else clean
    }

    fun shiftSelectedHomeDate(deltaDays: Int) {
        val today = Formatters.todayDate()
        val shifted = Formatters.shiftDate(_selectedHomeDate.value, deltaDays)
        _selectedHomeDate.value = if (shifted > today) today else shifted
    }

    fun resetHomeDateToToday() {
        _selectedHomeDate.value = Formatters.todayDate()
    }

    private val ledgerSnapshotFlow: Flow<DashboardLedgerSnapshot> = combine(
        allSales,
        allSaleItems,
        allPayments,
        stockMovements,
        expenses
    ) { sales, saleItems, payments, movements, exps ->
        DashboardLedgerSnapshot(
            sales = sales,
            saleItems = saleItems,
            payments = payments,
            movements = movements,
            expenses = exps
        )
    }

    val homeDashboard: StateFlow<HomeDashboardState> = combine(
        ledgerSnapshotFlow,
        shopProducts,
        customers,
        _selectedHomeDate
    ) { ledger, products, custs, selectedDate ->
        DashboardSummaryCalculator.compute(
            sales = ledger.sales,
            saleItems = ledger.saleItems,
            payments = ledger.payments,
            movements = ledger.movements,
            expenses = ledger.expenses,
            products = products,
            customers = custs,
            selectedDate = selectedDate
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeDashboardState())

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { prefs.setLanguage(lang) }
    }

    fun triggerSync() {
        viewModelScope.launch {
            repository.triggerSync()
        }
    }

    fun lookupProductForAdd(
        barcode: String = "",
        qrCode: String = "",
        productCode: String = "",
        registrationNumber: String = "",
        productName: String = "",
        companyName: String = "",
        packageSize: String = "",
        onResult: (ProductAutofillResult?) -> Unit
    ) {
        viewModelScope.launch {
            _isSearchingProductDb.value = true
            try {
                val hit = repository.lookupProductForAutofill(
                    shopId = session.value.shopId,
                    barcode = barcode,
                    qrCode = qrCode,
                    productCode = productCode,
                    registrationNumber = registrationNumber,
                    productName = productName,
                    companyName = companyName,
                    packageSize = packageSize
                )
                onResult(hit)
            } finally {
                _isSearchingProductDb.value = false
            }
        }
    }

    suspend fun lookupScannedCodeRemote(
        code: String,
        isQr: Boolean,
        shopInventoryOnly: Boolean
    ): ScanMatchResult? {
        return repository.lookupProductByScannedCode(
            shopId = session.value.shopId,
            code = code,
            isQr = isQr,
            shopInventoryOnly = shopInventoryOnly
        )
    }

    fun saveProduct(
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
        registrationNumber: String = "",
        formulation: String = "",
        strength: String = "",
        cropUse: String = "",
        recommendedCrops: String = "",
        recommendedPests: String = "",
        dosage: String = "",
        description: String = "",
        isOfficiallyVerified: Boolean = false,
        photoUrl: String = "",
        photoLocalPath: String = "",
        photoSignature: String = "",
        purchasePrice: Double,
        sellingPrice: Double,
        quantity: Double,
        minStock: Double,
        supplier: String,
        dateReceived: String,
        onSaved: (ShopProductEntity) -> Unit
    ) {
        if (_isSubmittingStock.value) return
        if (productName.isBlank() || companyName.isBlank() || packageSize.isBlank() || unit.isBlank()) {
            emitFeedback(
                message = currentStrings().requiredProductFieldsError,
                type = FeedbackType.WARNING
            )
            return
        }
        viewModelScope.launch {
            _isSubmittingStock.value = true
            setBusyFeedback()
            try {
                val resolvedSignature = when {
                    photoSignature.isNotBlank() -> photoSignature
                    photoLocalPath.isNotBlank() -> ProductPhotoManager.computeSignatureFromFile(photoLocalPath)
                    else -> ""
                }
                val resolvedCropUse = cropUse.trim().ifBlank {
                    listOfNotNull(
                        recommendedCrops.trim().takeIf { it.isNotBlank() },
                        recommendedPests.trim().takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                }
                val entity = ShopProductEntity(
                    id = existingId ?: UUID.randomUUID().toString(),
                    shopId = session.value.shopId,
                    masterProductId = masterProductId,
                    companyName = companyName.trim(),
                    brand = brand.trim().ifBlank { companyName.trim() },
                    productName = productName.trim(),
                    category = category.trim(),
                    activeIngredient = activeIngredient.trim(),
                    packageSize = packageSize.trim(),
                    unit = unit.trim(),
                    barcode = barcode.trim(),
                    qrCode = qrCode.trim(),
                    productCode = productCode.trim(),
                    registrationNumber = registrationNumber.trim(),
                    formulation = formulation.trim(),
                    strength = strength.trim(),
                    cropUse = resolvedCropUse,
                    recommendedCrops = recommendedCrops.trim(),
                    recommendedPests = recommendedPests.trim(),
                    dosage = dosage.trim(),
                    description = description.trim(),
                    isOfficiallyVerified = isOfficiallyVerified,
                    photoUrl = photoUrl.trim(),
                    photoLocalPath = photoLocalPath.trim(),
                    photoSignature = resolvedSignature,
                    purchasePrice = purchasePrice,
                    sellingPrice = sellingPrice,
                    quantity = quantity,
                    minStock = minStock,
                    supplier = supplier.trim(),
                    dateReceived = dateReceived.ifBlank { Formatters.todayDate() }
                )
                repository.saveShopProduct(
                    product = entity,
                    recordInitialStockMovement = existingId == null
                ).onSuccess {
                    val savedMsg = if (existingId != null) {
                        if (language.value == AppLanguage.BN) "পণ্য আপডেট সম্পন্ন" else "Product updated"
                    } else {
                        if (language.value == AppLanguage.BN) "পণ্য সংরক্ষণ সম্পন্ন" else "Product saved"
                    }
                    emitFeedback(message = savedMsg, type = FeedbackType.SUCCESS)
                    onSaved(it)
                }.onFailure {
                    emitFeedback(message = it.message ?: "পণ্য সংরক্ষণ ব্যর্থ হয়েছে", type = FeedbackType.ERROR)
                }
            } finally {
                _isSubmittingStock.value = false
            }
        }
    }

    fun addStockEntry(
        productId: String,
        quantityChange: Double,
        purchasePrice: Double,
        sellingPrice: Double,
        supplier: String,
        movementType: String,
        entryDate: String = Formatters.todayDate(),
        note: String,
        onDone: () -> Unit
    ) {
        if (_isSubmittingStock.value) return
        viewModelScope.launch {
            _isSubmittingStock.value = true
            setBusyFeedback()
            try {
                repository.addStockEntry(
                    productId = productId,
                    addedQuantity = quantityChange,
                    newPurchasePrice = purchasePrice,
                    newSellingPrice = sellingPrice,
                    supplier = supplier,
                    movementType = movementType,
                    entryDate = entryDate,
                    note = note
                ).onSuccess {
                    emitFeedback(message = "স্টক আপডেট হয়েছে", type = FeedbackType.SUCCESS)
                    onDone()
                }.onFailure {
                    emitFeedback(message = it.message ?: "স্টক আপডেট ব্যর্থ হয়েছে", type = FeedbackType.ERROR)
                }
            } finally {
                _isSubmittingStock.value = false
            }
        }
    }

    private fun currentStrings() = stringsFor(language.value)

    private fun latestProductSnapshot(product: ShopProductEntity): ShopProductEntity =
        shopProducts.value.firstOrNull { it.id == product.id } ?: product

    private fun formatNumberInput(value: Double): String =
        if (value % 1.0 == 0.0) value.roundToLong().toString()
        else String.format(Locale.US, "%.2f", value)

    private fun syncPaidAmountIfAuto(cart: List<SaleCartItem>) {
        if (!_isAutoFullPaid.value) return
        val total = cart.sumOf { item ->
            val p = latestProductSnapshot(item.product)
            (item.customSalePrice ?: p.sellingPrice) * item.quantity
        }
        _salePaidAmountText.value = if (total > 0.0) formatNumberInput(total) else ""
    }

    fun requestOpenManualSaleSearch(open: Boolean) {
        _openManualSaleSearch.value = open
    }

    fun addProductToCart(product: ShopProductEntity): Boolean {
        val strings = currentStrings()
        val latest = latestProductSnapshot(product)
        val displayName = latest.productName.ifBlank { strings.unnamedPhotoProduct }
        if (latest.quantity <= 0.0) {
            emitFeedback(
                message = "${strings.notEnoughStock} ($displayName: ${Formatters.formatQuantity(latest.quantity, latest.unit)})",
                type = FeedbackType.WARNING
            )
            return false
        }

        val current = _rawSaleCartItems.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.product.id == latest.id }
        if (existingIdx >= 0) {
            val existing = current[existingIdx]
            val nextQty = existing.quantity + 1.0
            if (nextQty > latest.quantity + 1e-6) {
                emitFeedback(
                    message = "${strings.notEnoughStock} ($displayName • ${strings.availableStockLabel}: ${Formatters.formatQuantity(latest.quantity, latest.unit)})",
                    type = FeedbackType.WARNING
                )
                return false
            }
            current[existingIdx] = existing.copy(product = latest, quantity = nextQty)
        } else {
            val initialQty = if (latest.quantity >= 1.0) 1.0 else latest.quantity
            current.add(SaleCartItem(product = latest, quantity = initialQty))
        }

        _rawSaleCartItems.value = current
        syncPaidAmountIfAuto(current)
        emitFeedback(
            message = "$displayName — ${strings.addedToSale}",
            type = FeedbackType.SUCCESS
        )
        return true
    }

    fun incrementCartItem(productId: String) {
        val existing = _rawSaleCartItems.value.firstOrNull { it.product.id == productId } ?: return
        val latest = latestProductSnapshot(existing.product)
        val nextQty = existing.quantity + 1.0
        updateCartItemQuantity(productId, nextQty, latest)
    }

    fun decrementCartItem(productId: String) {
        val existing = _rawSaleCartItems.value.firstOrNull { it.product.id == productId } ?: return
        val nextQty = existing.quantity - 1.0
        if (nextQty <= 0.0) {
            removeCartItem(productId)
        } else {
            updateCartItemQuantity(productId, nextQty)
        }
    }

    fun updateCartItemQuantity(
        productId: String,
        newQty: Double,
        overrideLatest: ShopProductEntity? = null
    ) {
        val strings = currentStrings()
        val current = _rawSaleCartItems.value.toMutableList()
        val idx = current.indexOfFirst { it.product.id == productId }
        if (idx < 0) return

        if (newQty <= 0.0) {
            removeCartItem(productId)
            return
        }

        val item = current[idx]
        val latest = overrideLatest ?: latestProductSnapshot(item.product)
        val displayName = latest.productName.ifBlank { strings.unnamedPhotoProduct }
        if (newQty > latest.quantity + 1e-6) {
            emitFeedback(
                message = "${strings.notEnoughStock} ($displayName • ${strings.availableStockLabel}: ${Formatters.formatQuantity(latest.quantity, latest.unit)})",
                type = FeedbackType.WARNING
            )
            return
        }

        current[idx] = item.copy(product = latest, quantity = newQty)
        _rawSaleCartItems.value = current
        syncPaidAmountIfAuto(current)
    }

    fun updateCartItemCustomPrice(productId: String, customPrice: Double?) {
        val current = _rawSaleCartItems.value.toMutableList()
        val idx = current.indexOfFirst { it.product.id == productId }
        if (idx < 0) return
        val sanitized = customPrice?.takeIf { it.isFinite() && it >= 0.0 }
        current[idx] = current[idx].copy(customSalePrice = sanitized)
        _rawSaleCartItems.value = current
        syncPaidAmountIfAuto(current)
    }

    fun removeCartItem(productId: String) {
        val updated = _rawSaleCartItems.value.filterNot { it.product.id == productId }
        _rawSaleCartItems.value = updated
        syncPaidAmountIfAuto(updated)
    }

    fun clearSaleCart() {
        _rawSaleCartItems.value = emptyList()
        _saleCustomerId.value = null
        _saleCustomerName.value = ""
        _saleCustomerPhone.value = ""
        _salePaidAmountText.value = ""
        _isAutoFullPaid.value = true
        _saleNotes.value = ""
    }

    fun setSaleCustomerName(name: String) {
        _saleCustomerName.value = name
        val selectedId = _saleCustomerId.value
        if (selectedId != null) {
            val existing = customers.value.firstOrNull { it.id == selectedId }
            if (existing != null && !existing.name.equals(name.trim(), ignoreCase = true)) {
                _saleCustomerId.value = null
            }
        }
    }

    fun setSaleCustomerPhone(phone: String) {
        _saleCustomerPhone.value = phone
    }

    fun selectExistingCustomerForSale(customer: CustomerEntity?) {
        if (customer == null) {
            _saleCustomerId.value = null
            _saleCustomerName.value = ""
            _saleCustomerPhone.value = ""
        } else {
            _saleCustomerId.value = customer.id
            _saleCustomerName.value = customer.name
            _saleCustomerPhone.value = customer.phone
        }
    }

    fun setSalePaidAmountText(text: String) {
        _isAutoFullPaid.value = false
        _salePaidAmountText.value = text
    }

    fun setSalePaidFull() {
        _isAutoFullPaid.value = true
        syncPaidAmountIfAuto(_rawSaleCartItems.value)
    }

    fun setSalePaidZero() {
        _isAutoFullPaid.value = false
        _salePaidAmountText.value = "0"
    }

    fun setSaleNotes(notes: String) {
        _saleNotes.value = notes
    }

    fun completeMultiProductSale(onSuccess: (MultiProductSaleResult) -> Unit) {
        if (_isSubmittingSale.value) return
        val strings = currentStrings()
        val cart = saleCartItems.value
        if (cart.isEmpty()) {
            emitFeedback(message = strings.emptyCartHint, type = FeedbackType.WARNING)
            return
        }

        // Validate real stock across all items
        for (item in cart) {
            val latest = latestProductSnapshot(item.product)
            if (item.quantity <= 0.0 || item.quantity > latest.quantity + 1e-6 || latest.quantity <= 0.0) {
                val name = latest.productName.ifBlank { strings.unnamedPhotoProduct }
                emitFeedback(
                    message = "${strings.notEnoughStock} ($name • ${strings.availableStockLabel}: ${Formatters.formatQuantity(latest.quantity, latest.unit)})",
                    type = FeedbackType.WARNING
                )
                return
            }
        }

        val totalAmount = cart.sumOf { it.subtotal }
        val paidRaw = _salePaidAmountText.value.trim()
        val paidAmount = if (paidRaw.isEmpty()) totalAmount else Formatters.parseNonNegativeDecimal(paidRaw)
        if (paidAmount == null || paidAmount < -0.001 || paidAmount > totalAmount + 0.01) {
            emitFeedback(message = strings.invalidPaymentWarning, type = FeedbackType.WARNING)
            return
        }

        val lineRequests = cart.map {
            SaleLineRequest(
                productId = it.product.id,
                quantity = it.quantity,
                customSalePrice = it.customSalePrice
            )
        }
        val customerId = _saleCustomerId.value
        val customerName = _saleCustomerName.value.trim()
        val customerPhone = _saleCustomerPhone.value.trim()
        val notes = _saleNotes.value.trim()

        _isSubmittingSale.value = true
        setBusyFeedback()
        viewModelScope.launch {
            try {
                repository.createMultiProductSale(
                    items = lineRequests,
                    customerId = customerId,
                    customerName = customerName,
                    customerPhone = customerPhone,
                    paidAmount = paidAmount.coerceIn(0.0, totalAmount),
                    notes = notes
                ).onSuccess { result ->
                    clearSaleCart()
                    emitFeedback(
                        message = "${strings.saleCompletedTitle} (${Formatters.formatTaka(result.sale.totalAmount)})",
                        type = FeedbackType.SUCCESS
                    )
                    onSuccess(result)
                }.onFailure { err ->
                    // Keep cart intact on failure so user does not lose items
                    val msg = when (err) {
                        is StockInsufficientException ->
                            "${strings.notEnoughStock} (${err.productName} • ${Formatters.formatQuantity(err.available, err.unit)})"
                        else -> strings.saleSaveFailedError
                    }
                    emitFeedback(
                        message = msg,
                        type = if (err is StockInsufficientException) FeedbackType.WARNING else FeedbackType.ERROR
                    )
                }
            } finally {
                _isSubmittingSale.value = false
            }
        }
    }

    fun createSale(
        productId: String,
        quantity: Double,
        customSalePrice: Double?,
        customerId: String?,
        paymentType: String,
        partialPaidAmount: Double,
        notes: String,
        onSuccess: (SaleEntity) -> Unit
    ) {
        if (_isSubmittingSale.value) return
        viewModelScope.launch {
            _isSubmittingSale.value = true
            setBusyFeedback()
            try {
                repository.createSale(
                    productId = productId,
                    quantity = quantity,
                    customSalePrice = customSalePrice,
                    customerId = customerId,
                    paymentType = paymentType,
                    partialPaidAmount = partialPaidAmount,
                    notes = notes
                ).onSuccess { sale ->
                    emitFeedback(
                        message = "বিক্রি সম্পন্ন (${Formatters.formatTaka(sale.totalAmount)})",
                        type = FeedbackType.SUCCESS
                    )
                    onSuccess(sale)
                }.onFailure {
                    emitFeedback(
                        message = it.message ?: currentStrings().saleSaveFailedError,
                        type = FeedbackType.ERROR
                    )
                }
            } finally {
                _isSubmittingSale.value = false
            }
        }
    }

    fun saveCustomer(
        name: String,
        phone: String,
        address: String,
        notes: String,
        existingId: String? = null,
        onSaved: (CustomerEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.saveCustomer(name, phone, address, notes, existingId)
                .onSuccess {
                    emitFeedback(message = "কাস্টমার সংরক্ষিত হয়েছে", type = FeedbackType.SUCCESS)
                    onSaved(it)
                }
                .onFailure {
                    emitFeedback(message = it.message ?: "কাস্টমার সংরক্ষণ ব্যর্থ হয়েছে", type = FeedbackType.ERROR)
                }
        }
    }

    fun recordDuePayment(customerId: String, amount: Double, note: String, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.recordCustomerDuePayment(customerId, amount, note)
                .onSuccess {
                    emitFeedback(
                        message = "বাকি আদায় হয়েছে (${Formatters.formatTaka(amount)})",
                        type = FeedbackType.SUCCESS
                    )
                    onDone()
                }
                .onFailure {
                    emitFeedback(message = it.message ?: "পেমেন্ট সংরক্ষণ ব্যর্থ হয়েছে", type = FeedbackType.ERROR)
                }
        }
    }

    fun addExpense(name: String, amount: Double, category: String, date: String, note: String, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.addExpense(name, amount, category, date, note)
                .onSuccess {
                    emitFeedback(message = "খরচ সংরক্ষিত হয়েছে", type = FeedbackType.SUCCESS)
                    onDone()
                }
                .onFailure {
                    emitFeedback(message = it.message ?: "খরচ সংরক্ষণ ব্যর্থ হয়েছে", type = FeedbackType.ERROR)
                }
        }
    }

    fun createSalesman(name: String, phone: String, password: String, onDone: () -> Unit) {
        if (name.isBlank() || phone.isBlank() || password.length < 6) {
            emitFeedback(
                message = "নাম, ফোন এবং কমপক্ষে ৬ অক্ষরের পাসওয়ার্ড দিন",
                type = FeedbackType.WARNING
            )
            return
        }
        viewModelScope.launch {
            setBusyFeedback()
            when (val res = repository.createSalesman(name, phone, password)) {
                is ApiResult.Success -> {
                    emitFeedback(message = "সেলসম্যান যুক্ত হয়েছে", type = FeedbackType.SUCCESS)
                    onDone()
                }
                is ApiResult.Error -> {
                    emitFeedback(message = res.message, type = FeedbackType.ERROR)
                }
            }
        }
    }

    fun setAllowNegativeStock(allowed: Boolean) {
        viewModelScope.launch {
            repository.setAllowNegativeStock(allowed)
            emitFeedback(
                message = if (allowed) "স্টকের চেয়ে বেশি বিক্রি অনুমতি চালু হয়েছে" else "স্টকের চেয়ে বেশি বিক্রি অনুমতি বন্ধ হয়েছে",
                type = if (allowed) FeedbackType.WARNING else FeedbackType.SUCCESS
            )
        }
    }

    fun saveSupabaseConfig(url: String, key: String) {
        viewModelScope.launch {
            prefs.setSupabaseConfig(url, key)
            emitFeedback(message = "সংযোগ সেটিংস সেভ হয়েছে", type = FeedbackType.SUCCESS)
        }
    }

    fun computeReport(startDate: String, endDate: String): ReportSummary {
        return ShopRepository.computeReport(
            sales = allSales.value,
            movements = stockMovements.value,
            expenses = expenses.value,
            customers = customers.value,
            products = shopProducts.value,
            startDate = startDate,
            endDate = endDate,
            saleItems = allSaleItems.value,
            payments = allPayments.value
        )
    }

    fun signOut() {
        viewModelScope.launch { client.signOut() }
    }

    fun clearFeedback() {
        feedbackDismissJob?.cancel()
        feedbackDismissJob = null
        _feedback.value = RetailerUiFeedback()
    }

    class Factory(
        private val prefs: PreferencesManager,
        private val repository: ShopRepository,
        private val client: SupabaseClient,
        private val syncManager: SyncManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RetailerViewModel(prefs, repository, client, syncManager) as T
        }
    }
}
