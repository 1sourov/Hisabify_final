package com.example.admin

import android.util.Patterns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppLanguage
import com.example.core.Formatters
import com.example.data.local.*
import com.example.data.remote.*
import com.example.ui.theme.FEEDBACK_AUTO_DISMISS_MS
import com.example.ui.theme.FeedbackType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

enum class AccountSortOption(val labelEn: String, val labelBn: String) {
    NEWEST("Newest", "নতুন আগে"),
    OLDEST("Oldest", "পুরাতন আগে"),
    EXPIRY_DATE("Expiry Date", "মেয়াদের তারিখ"),
    REMAINING_DAYS("Remaining Days", "বাকি দিন")
}

data class AdminDashboardStats(
    val totalAccounts: Int = 0,
    val pendingAccounts: Int = 0,
    val activeAccounts: Int = 0,
    val rejectedAccounts: Int = 0,
    val expiredAccounts: Int = 0,
    val blockedAccounts: Int = 0,
    val nearingExpiryAccounts: Int = 0,
    val renewalRequiredAccounts: Int = 0
)

data class AdminAuthAndUiFeedback(
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val type: FeedbackType = if (isError) FeedbackType.ERROR else FeedbackType.SUCCESS,
    val id: Long = 0L
)

/**
 * ViewModel exclusively for the SEPARATE ADMIN PANEL application.
 * Uses the same Supabase backend with isolated admin session, server-side RBAC,
 * first-time admin setup detection, and session expiry protection.
 */
class AdminPanelViewModel(
    private val adminPrefs: AdminPreferencesManager,
    private val adminClient: AdminSupabaseClient,
    private val database: HisabKhataDatabase
) : ViewModel() {

    val language: StateFlow<AppLanguage> = adminPrefs.languageFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppLanguage.BN)

    val adminSession: StateFlow<AdminSession> = adminPrefs.sessionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AdminSession())

    val supabaseConfig: StateFlow<SupabaseConfig> = adminPrefs.supabaseConfigFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SupabaseConfig("", ""))

    private val _adminExists = MutableStateFlow<Boolean?>(null)
    val adminExists: StateFlow<Boolean?> = _adminExists.asStateFlow()

    private val _isCheckingAdminStatus = MutableStateFlow(false)
    val isCheckingAdminStatus: StateFlow<Boolean> = _isCheckingAdminStatus.asStateFlow()

    private val _accounts = MutableStateFlow<List<AdminAccountDto>>(emptyList())
    val accounts: StateFlow<List<AdminAccountDto>> = _accounts.asStateFlow()

    private val _history = MutableStateFlow<List<SubscriptionHistoryDto>>(emptyList())
    val history: StateFlow<List<SubscriptionHistoryDto>> = _history.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusFilter = MutableStateFlow("ALL")
    val statusFilter: StateFlow<String> = _statusFilter.asStateFlow()

    private val _sortOption = MutableStateFlow(AccountSortOption.NEWEST)
    val sortOption: StateFlow<AccountSortOption> = _sortOption.asStateFlow()

    private val _historyFilter = MutableStateFlow("ALL")
    val historyFilter: StateFlow<String> = _historyFilter.asStateFlow()

    private val _feedback = MutableStateFlow(AdminAuthAndUiFeedback())
    val feedback: StateFlow<AdminAuthAndUiFeedback> = _feedback.asStateFlow()

    private var feedbackSeq: Long = 0L
    private var feedbackDismissJob: Job? = null

    private fun setBusyFeedback() {
        feedbackDismissJob?.cancel()
        feedbackDismissJob = null
        _feedback.value = AdminAuthAndUiFeedback(isBusy = true, id = ++feedbackSeq)
    }

    private fun emitFeedback(message: String, type: FeedbackType = FeedbackType.SUCCESS) {
        feedbackDismissJob?.cancel()
        val cleanMsg = message.trim()
        if (cleanMsg.isEmpty()) {
            _feedback.value = AdminAuthAndUiFeedback()
            return
        }
        val nextId = ++feedbackSeq
        _feedback.value = AdminAuthAndUiFeedback(
            isBusy = false,
            message = cleanMsg,
            isError = type == FeedbackType.ERROR,
            type = type,
            id = nextId
        )
        feedbackDismissJob = viewModelScope.launch {
            delay(FEEDBACK_AUTO_DISMISS_MS)
            if (_feedback.value.id == nextId) {
                _feedback.value = AdminAuthAndUiFeedback()
            }
        }
    }

    val masterCompanies: StateFlow<List<MasterCompanyEntity>> =
        database.masterCatalogDao().observeAllCompanies()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val masterBrands: StateFlow<List<MasterBrandEntity>> =
        database.masterCatalogDao().observeBrands()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val masterCategories: StateFlow<List<MasterCategoryEntity>> =
        database.masterCatalogDao().observeCategories()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val masterProducts: StateFlow<List<MasterProductEntity>> =
        database.masterCatalogDao().observeAllMasterProducts()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val stats: StateFlow<AdminDashboardStats> = _accounts.map { list ->
        AdminDashboardStats(
            totalAccounts = list.size,
            pendingAccounts = list.count { it.subscriptionStatus.equals("pending", true) },
            activeAccounts = list.count { it.subscriptionStatus.equals("active", true) },
            rejectedAccounts = list.count { it.subscriptionStatus.equals("rejected", true) },
            expiredAccounts = list.count { it.subscriptionStatus.equals("expired", true) },
            blockedAccounts = list.count { it.subscriptionStatus.equals("blocked", true) },
            nearingExpiryAccounts = list.count {
                it.subscriptionStatus.equals("active", true) && it.remainingDays in 1..30
            },
            renewalRequiredAccounts = list.count {
                it.subscriptionStatus.equals("expired", true) ||
                    (it.subscriptionStatus.equals("active", true) && it.remainingDays <= 7)
            }
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdminDashboardStats())

    val filteredAccounts: StateFlow<List<AdminAccountDto>> = combine(
        _accounts,
        _searchQuery,
        _statusFilter,
        _sortOption
    ) { list, query, filter, sort ->
        val q = query.trim().lowercase()
        val byStatus = when (filter.uppercase()) {
            "ALL" -> list
            "NEARING_EXPIRY" -> list.filter { it.subscriptionStatus.equals("active", true) && it.remainingDays in 1..30 }
            "RENEWAL_REQUIRED" -> list.filter {
                it.subscriptionStatus.equals("expired", true) ||
                    (it.subscriptionStatus.equals("active", true) && it.remainingDays <= 7)
            }
            else -> list.filter { it.subscriptionStatus.equals(filter, true) }
        }
        val bySearch = if (q.isBlank()) byStatus else {
            byStatus.filter {
                it.fullName.lowercase().contains(q) ||
                    it.email.orEmpty().lowercase().contains(q) ||
                    it.userId.lowercase().contains(q) ||
                    it.shopName.lowercase().contains(q) ||
                    it.phone.lowercase().contains(q)
            }
        }
        when (sort) {
            AccountSortOption.NEWEST -> bySearch.sortedByDescending { it.createdAt.orEmpty() }
            AccountSortOption.OLDEST -> bySearch.sortedBy { it.createdAt.orEmpty() }
            AccountSortOption.EXPIRY_DATE -> bySearch.sortedBy { it.expiryDate ?: "9999-12-31" }
            AccountSortOption.REMAINING_DAYS -> bySearch.sortedBy { it.remainingDays }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val filteredHistory: StateFlow<List<SubscriptionHistoryDto>> = combine(
        _history,
        _historyFilter
    ) { list, filter ->
        if (filter == "ALL") list else list.filter { it.actionType.equals(filter, ignoreCase = true) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val refreshMutex = Mutex()
    private val sessionExpiryMutex = Mutex()

    private val realtimeClient = SupabaseRealtimeClient(
        tables = listOf("subscriptions", "profiles", "shops", "subscription_history"),
        onDatabaseChange = { refreshAll(silent = true) }
    )

    init {
        viewModelScope.launch {
            combine(supabaseConfig, adminSession) { cfg, sess -> cfg to sess }
                .distinctUntilChangedBy { (cfg, sess) ->
                    "${cfg.url}|${cfg.publishableKey}|${sess.isLoggedIn}|${sess.userId}"
                }
                .collect { (cfg, sess) ->
                    if (cfg.isConfigured && sess.isLoggedIn) {
                        realtimeClient.start(cfg.url, cfg.publishableKey, sess.accessToken)
                        refreshAll(silent = true)
                    } else {
                        realtimeClient.stop()
                        if (cfg.isConfigured) {
                            checkAdminAvailability()
                        }
                    }
                }
        }

        // Keep realtime socket aligned with rotated access tokens without re-running refreshAll
        viewModelScope.launch {
            combine(supabaseConfig, adminSession) { cfg, sess -> cfg to sess }
                .distinctUntilChangedBy { (cfg, sess) ->
                    "${cfg.url}|${cfg.publishableKey}|${sess.accessToken}"
                }
                .collect { (cfg, sess) ->
                    if (cfg.isConfigured && sess.isLoggedIn) {
                        realtimeClient.start(cfg.url, cfg.publishableKey, sess.accessToken)
                    }
                }
        }

        // Periodic server-side session & role verification to guard against expired/revoked sessions
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                if (adminPrefs.getSession().isLoggedIn) {
                    val verify = adminClient.verifyAdminAccess()
                    if (verify is ApiResult.Error && verify.code in listOf(401, 403)) {
                        handleSessionExpired()
                    }
                }
            }
        }
    }

    override fun onCleared() {
        feedbackDismissJob?.cancel()
        feedbackDismissJob = null
        realtimeClient.stop()
        super.onCleared()
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { adminPrefs.setLanguage(lang) }
    }

    fun saveSupabaseConfig(url: String, key: String) {
        viewModelScope.launch {
            if (!url.startsWith("https://") || key.isBlank()) {
                emitFeedback("Enter valid backend URL and Publishable Key", FeedbackType.WARNING)
                return@launch
            }
            adminPrefs.setSupabaseConfig(url, key)
            emitFeedback("Backend configuration saved", FeedbackType.SUCCESS)
            checkAdminAvailability()
        }
    }

    fun checkAdminAvailability() {
        viewModelScope.launch {
            val cfg = adminPrefs.getSupabaseConfig()
            if (!cfg.isConfigured) return@launch
            _isCheckingAdminStatus.value = true
            when (val res = adminClient.checkAdminExists()) {
                is ApiResult.Success -> _adminExists.value = res.data
                is ApiResult.Error -> {
                    // Keep null if unavailable/not yet migrated so login screen stays usable
                    if (_adminExists.value == null) {
                        _adminExists.value = null
                    }
                }
            }
            _isCheckingAdminStatus.value = false
        }
    }

    fun setupInitialAdmin(email: String, password: String, confirmPassword: String) {
        val cleanEmail = email.trim()
        when {
            cleanEmail.isBlank() || !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches() -> {
                emitFeedback("Enter a valid administrator email", FeedbackType.WARNING)
                return
            }
            password.length < 6 -> {
                emitFeedback("Password must be at least 6 characters", FeedbackType.WARNING)
                return
            }
            password != confirmPassword -> {
                emitFeedback("Passwords do not match", FeedbackType.WARNING)
                return
            }
        }

        viewModelScope.launch {
            setBusyFeedback()
            when (val res = adminClient.setupInitialAdmin(cleanEmail, password)) {
                is ApiResult.Success -> {
                    _adminExists.value = true
                    clearFeedback()
                    refreshAll(silent = true)
                }
                is ApiResult.Error -> {
                    if (res.message.contains("already exists", ignoreCase = true)) {
                        _adminExists.value = true
                    }
                    emitFeedback(res.message, FeedbackType.ERROR)
                }
            }
        }
    }

    fun signInAdmin(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            emitFeedback("Enter admin email and password", FeedbackType.WARNING)
            return
        }
        viewModelScope.launch {
            setBusyFeedback()
            when (val res = adminClient.signInAdmin(email, password)) {
                is ApiResult.Success -> {
                    _adminExists.value = true
                    clearFeedback()
                    refreshAll(silent = true)
                }
                is ApiResult.Error -> {
                    emitFeedback(res.message, FeedbackType.ERROR)
                }
            }
        }
    }

    private suspend fun handleSessionExpired() = sessionExpiryMutex.withLock {
        if (!adminPrefs.getSession().isLoggedIn) return@withLock
        realtimeClient.stop()
        adminClient.signOut()
        _accounts.value = emptyList()
        _history.value = emptyList()
        emitFeedback("Admin session expired. Please login again.", FeedbackType.WARNING)
        checkAdminAvailability()
    }

    fun refreshAll(silent: Boolean = false) {
        if (!adminSession.value.isLoggedIn) return
        if (silent && refreshMutex.isLocked) return
        viewModelScope.launch {
            refreshMutex.withLock {
                if (!adminPrefs.getSession().isLoggedIn) return@withLock
                if (!silent) setBusyFeedback()

                // Always verify admin role & token against Supabase database
                val verifyRes = adminClient.verifyAdminAccess()
                if (verifyRes is ApiResult.Error) {
                    if (verifyRes.code in listOf(401, 403)) {
                        handleSessionExpired()
                    } else if (!silent) {
                        emitFeedback(verifyRes.message, FeedbackType.ERROR)
                    }
                    return@withLock
                }

                val accRes = adminClient.fetchAccounts()
                if (accRes is ApiResult.Error && accRes.code == 401) {
                    handleSessionExpired()
                    return@withLock
                }
                if (accRes is ApiResult.Success) {
                    _accounts.value = accRes.data
                }

                val histRes = adminClient.fetchSubscriptionHistory()
                if (histRes is ApiResult.Error && histRes.code == 401) {
                    handleSessionExpired()
                    return@withLock
                }
                if (histRes is ApiResult.Success) {
                    _history.value = histRes.data
                }

                // Pull master database tables
                val compRes = adminClient.getList<MasterCompanyDto>("master_companies?select=*&order=name.asc")
                if (compRes is ApiResult.Error && compRes.code == 401) {
                    handleSessionExpired()
                    return@withLock
                }
                if (compRes is ApiResult.Success) database.masterCatalogDao().upsertCompanies(compRes.data.map { it.toEntity() })

                val brandRes = adminClient.getList<MasterBrandDto>("master_brands?select=*&order=name.asc")
                if (brandRes is ApiResult.Error && brandRes.code == 401) {
                    handleSessionExpired()
                    return@withLock
                }
                if (brandRes is ApiResult.Success) database.masterCatalogDao().upsertBrands(brandRes.data.map { it.toEntity() })

                val catRes = adminClient.getList<MasterCategoryDto>("master_categories?select=*&order=name.asc")
                if (catRes is ApiResult.Error && catRes.code == 401) {
                    handleSessionExpired()
                    return@withLock
                }
                if (catRes is ApiResult.Success) database.masterCatalogDao().upsertCategories(catRes.data.map { it.toEntity() })

                val prodRes = adminClient.getList<MasterProductDto>("master_products?select=*&order=product_name.asc")
                if (prodRes is ApiResult.Error && prodRes.code == 401) {
                    handleSessionExpired()
                    return@withLock
                }
                if (prodRes is ApiResult.Success) database.masterCatalogDao().upsertMasterProducts(prodRes.data.map { it.toEntity() })

                if (!silent) {
                    if (accRes is ApiResult.Error) {
                        emitFeedback(accRes.message, FeedbackType.ERROR)
                    } else {
                        emitFeedback("Admin data synced", FeedbackType.SUCCESS)
                    }
                }
            }
        }
    }

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setStatusFilter(filter: String) { _statusFilter.value = filter }
    fun setSortOption(option: AccountSortOption) { _sortOption.value = option }
    fun setHistoryFilter(filter: String) { _historyFilter.value = filter }

    fun approveAndActivate(userId: String, notes: String = "") = runAdminSubscriptionOp(
        op = { adminClient.activateSubscription(userId, notes) },
        successMsg = "Account approved & 1-year subscription activated"
    )

    fun renewOneYear(userId: String, notes: String = "") = runAdminSubscriptionOp(
        op = { adminClient.renewSubscription(userId, notes) },
        successMsg = "Subscription renewed for 1 year (৳1,000)"
    )

    fun rejectAccount(userId: String, notes: String = "") = runAdminSubscriptionOp(
        op = { adminClient.rejectAccount(userId, notes) },
        successMsg = "Account rejected"
    )

    fun blockAccount(userId: String, notes: String = "") = runAdminSubscriptionOp(
        op = { adminClient.blockAccount(userId, notes) },
        successMsg = "Account blocked"
    )

    fun unblockAccount(userId: String, notes: String = "") = runAdminSubscriptionOp(
        op = { adminClient.unblockAccount(userId, notes) },
        successMsg = "Account unblocked"
    )

    fun expireAccount(userId: String, notes: String = "") = runAdminSubscriptionOp(
        op = { adminClient.expireAccount(userId, notes) },
        successMsg = "Account marked expired"
    )

    private fun runAdminSubscriptionOp(
        op: suspend () -> ApiResult<String>,
        successMsg: String
    ) {
        viewModelScope.launch {
            setBusyFeedback()
            when (val res = op()) {
                is ApiResult.Success -> {
                    emitFeedback(successMsg, FeedbackType.SUCCESS)
                    refreshAll(silent = true)
                }
                is ApiResult.Error -> {
                    if (res.code == 401) {
                        handleSessionExpired()
                    } else {
                        emitFeedback(res.message, FeedbackType.ERROR)
                    }
                }
            }
        }
    }

    fun saveMasterCompany(name: String, existingId: String?, isActive: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val entity = MasterCompanyEntity(
                id = existingId ?: UUID.randomUUID().toString(),
                name = name.trim(),
                isActive = isActive,
                updatedAt = Formatters.nowIsoTimestamp()
            )
            val json = adminClient.moshi.adapter(MasterCompanyDto::class.java).toJson(entity.toDto())
            when (val res = adminClient.upsertJson("master_companies", json)) {
                is ApiResult.Success -> {
                    database.masterCatalogDao().upsertCompany(entity)
                    emitFeedback("Company saved: ${entity.name}", FeedbackType.SUCCESS)
                }
                is ApiResult.Error -> {
                    if (res.code == 401) handleSessionExpired()
                    else emitFeedback(res.message, FeedbackType.ERROR)
                }
            }
        }
    }

    fun saveMasterBrand(name: String, companyName: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val entity = MasterBrandEntity(id = UUID.randomUUID().toString(), companyName = companyName.trim(), name = name.trim(), isActive = true)
            val json = adminClient.moshi.adapter(MasterBrandDto::class.java).toJson(entity.toDto())
            when (val res = adminClient.upsertJson("master_brands", json)) {
                is ApiResult.Success -> {
                    database.masterCatalogDao().upsertBrand(entity)
                    emitFeedback("Brand saved: ${entity.name}", FeedbackType.SUCCESS)
                }
                is ApiResult.Error -> {
                    if (res.code == 401) handleSessionExpired()
                    else emitFeedback(res.message, FeedbackType.ERROR)
                }
            }
        }
    }

    fun saveMasterCategory(name: String, nameBn: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val entity = MasterCategoryEntity(id = UUID.randomUUID().toString(), name = name.trim(), nameBn = nameBn.trim(), isActive = true)
            val json = adminClient.moshi.adapter(MasterCategoryDto::class.java).toJson(entity.toDto())
            when (val res = adminClient.upsertJson("master_categories", json)) {
                is ApiResult.Success -> {
                    database.masterCatalogDao().upsertCategory(entity)
                    emitFeedback("Category saved: ${entity.name}", FeedbackType.SUCCESS)
                }
                is ApiResult.Error -> {
                    if (res.code == 401) handleSessionExpired()
                    else emitFeedback(res.message, FeedbackType.ERROR)
                }
            }
        }
    }

    fun saveMasterProduct(
        existingId: String?,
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
        isActive: Boolean
    ) {
        if (companyName.isBlank() || productName.isBlank()) return
        viewModelScope.launch {
            val entity = MasterProductEntity(
                id = existingId ?: UUID.randomUUID().toString(),
                companyName = companyName.trim(),
                brand = brand.trim(),
                productName = productName.trim(),
                category = category.trim(),
                activeIngredient = activeIngredient.trim(),
                packageSize = packageSize.trim(),
                unit = unit.trim().ifBlank { "pcs" },
                barcode = barcode.trim(),
                qrCode = qrCode.trim(),
                productCode = productCode.trim(),
                isActive = isActive,
                updatedAt = Formatters.nowIsoTimestamp()
            )
            val json = adminClient.moshi.adapter(MasterProductDto::class.java).toJson(entity.toDto())
            when (val res = adminClient.upsertJson("master_products", json)) {
                is ApiResult.Success -> {
                    database.masterCatalogDao().upsertMasterProduct(entity)
                    emitFeedback("Master product saved: ${entity.productName}", FeedbackType.SUCCESS)
                }
                is ApiResult.Error -> {
                    if (res.code == 401) handleSessionExpired()
                    else emitFeedback(res.message, FeedbackType.ERROR)
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            realtimeClient.stop()
            adminClient.signOut()
            _accounts.value = emptyList()
            _history.value = emptyList()
            clearFeedback()
            checkAdminAvailability()
        }
    }

    fun clearFeedback() {
        feedbackDismissJob?.cancel()
        feedbackDismissJob = null
        _feedback.value = _feedback.value.copy(isBusy = false, message = null, isError = false)
    }

    class Factory(
        private val adminPrefs: AdminPreferencesManager,
        private val adminClient: AdminSupabaseClient,
        private val database: HisabKhataDatabase
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AdminPanelViewModel(adminPrefs, adminClient, database) as T
        }
    }
}
