package com.example.data.sync

import com.example.core.Formatters
import com.example.data.local.*
import com.example.data.remote.*
import com.example.ui.theme.SyncUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SyncManager(
    private val db: HisabKhataDatabase,
    private val prefs: PreferencesManager,
    private val client: SupabaseClient,
    private val connectivity: ConnectivityObserver
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val _isSyncing = MutableStateFlow(false)
    private val _lastSyncError = MutableStateFlow<String?>(null)

    @Volatile
    private var lastMasterPullMs: Long = 0L

    @Volatile
    private var lastShopPullMs: Long = 0L

    @Volatile
    private var lastSyncedShopId: String = ""

    @Volatile
    private var scheduledSyncJob: Job? = null

    val pendingCount: StateFlow<Int> = db.syncQueueDao().observePendingCount()
        .stateIn(scope, SharingStarted.Eagerly, 0)

    val syncState: StateFlow<SyncUiState> = combine(
        connectivity.isOnline,
        _isSyncing,
        pendingCount
    ) { online, syncing, pending ->
        when {
            !online -> SyncUiState.OFFLINE
            syncing || pending > 0 -> SyncUiState.SYNCING
            else -> SyncUiState.SYNCED
        }
    }.stateIn(scope, SharingStarted.Eagerly, SyncUiState.OFFLINE)

    init {
        scope.launch {
            connectivity.isOnline
                .collect { online ->
                    if (online) {
                        syncAll(forceShopPull = true)
                    }
                }
        }
    }

    suspend fun enqueueAndTriggerSync(
        entityType: String,
        recordId: String,
        operationType: String = "UPSERT",
        payloadJson: String
    ) {
        val op = SyncOperationEntity(
            id = "${entityType}_$recordId",
            entityType = entityType,
            recordId = recordId,
            operationType = operationType,
            payloadJson = payloadJson
        )
        db.syncQueueDao().enqueue(op)
        if (connectivity.isOnline.value) {
            scheduleDebouncedPushSync()
        }
    }

    private fun scheduleDebouncedPushSync() {
        scheduledSyncJob?.cancel()
        scheduledSyncJob = scope.launch {
            delay(350L)
            syncAll(forceShopPull = false, forceMasterPull = false)
        }
    }

    suspend fun syncAll(
        forceShopPull: Boolean = true,
        forceMasterPull: Boolean = false
    ): ApiResult<Unit> = syncMutex.withLock {
        val config = prefs.getSupabaseConfig()
        val session = prefs.getSession()
        if (!connectivity.isOnline.value || !config.isConfigured || !session.isLoggedIn) {
            return ApiResult.Error("Offline or unauthenticated")
        }

        _isSyncing.value = true
        _lastSyncError.value = null
        try {
            // 1. Push pending operations FIFO immediately
            val pendingOps = db.syncQueueDao().getAllPending()
            for (op in pendingOps) {
                val pushRes = pushSingleOperation(op)
                if (pushRes is ApiResult.Success) {
                    db.syncQueueDao().deleteById(op.id)
                } else if (pushRes is ApiResult.Error) {
                    db.syncQueueDao().markRetry(op.id, pushRes.message)
                    _lastSyncError.value = pushRes.message
                }
            }

            val now = System.currentTimeMillis()
            val shopChanged = session.shopId != lastSyncedShopId
            if (forceShopPull || shopChanged || now - lastShopPullMs >= SHOP_REFRESH_COOLDOWN_MS) {
                client.refreshProfileAndShop()
            }
            val refreshedSession = prefs.getSession()

            // 2. Pull Master Database only when stale (15 min) or empty/forced
            val masterEmpty = db.daePesticideDao().countOfficialProductsOnce() == 0
            if (forceMasterPull || masterEmpty || lastMasterPullMs == 0L || now - lastMasterPullMs >= MASTER_PULL_COOLDOWN_MS) {
                pullMasterDatabase()
                lastMasterPullMs = System.currentTimeMillis()
            }

            // 3. Pull Seller Shop data (throttled across rapid mutation bursts)
            if (refreshedSession.shopId.isNotBlank() && refreshedSession.isSubscriptionActive) {
                if (forceShopPull || refreshedSession.shopId != lastSyncedShopId || now - lastShopPullMs >= SHOP_PULL_COOLDOWN_MS) {
                    pullShopData(refreshedSession.shopId)
                    lastSyncedShopId = refreshedSession.shopId
                    lastShopPullMs = System.currentTimeMillis()
                }
            }

            prefs.updateLastSync(Formatters.nowIsoTimestamp())
            ApiResult.Success(Unit)
        } catch (e: Exception) {
            ApiResult.Error(e.message ?: "Sync failed")
        } finally {
            _isSyncing.value = false
        }
    }

    companion object {
        private const val MASTER_PULL_COOLDOWN_MS = 15 * 60_000L
        private const val SHOP_PULL_COOLDOWN_MS = 15_000L
        private const val SHOP_REFRESH_COOLDOWN_MS = 20_000L
    }

    private suspend fun pushSingleOperation(op: SyncOperationEntity): ApiResult<Unit> {
        val effectivePayload = if (op.entityType == "SHOP_PRODUCT") {
            maybeUploadLocalProductPhoto(op.recordId, op.payloadJson)
        } else {
            op.payloadJson
        }
        val primary = when (op.entityType) {
            "SHOP_PRODUCT" -> client.upsertJson("shop_products", effectivePayload)
            "CUSTOMER" -> client.upsertJson("customers", effectivePayload)
            "SALE" -> client.upsertJson("sales", effectivePayload)
            "SALE_ITEM" -> client.upsertJson("sale_items", effectivePayload)
            "CUSTOMER_PAYMENT" -> client.upsertJson("customer_payments", effectivePayload)
            "STOCK_MOVEMENT" -> client.upsertJson("stock_movements", effectivePayload)
            "EXPENSE" -> client.upsertJson("expenses", effectivePayload)
            "MASTER_COMPANY" -> client.upsertJson("master_companies", effectivePayload)
            "MASTER_BRAND" -> client.upsertJson("master_brands", effectivePayload)
            "MASTER_CATEGORY" -> client.upsertJson("master_categories", effectivePayload)
            "MASTER_PRODUCT" -> client.upsertJson("master_products", effectivePayload)
            "SHOP_SETTINGS" -> client.patchJson("shops?id=eq.${op.recordId}", effectivePayload)
            else -> ApiResult.Success(Unit)
        }
        // Gracefully handle remote schema that has not yet run ALTER TABLE for new optional columns
        if (primary is ApiResult.Error && primary.message.contains("column", ignoreCase = true)) {
            val legacyJson = stripOptionalV2Keys(effectivePayload)
            return when (op.entityType) {
                "SHOP_PRODUCT" -> client.upsertJson("shop_products", legacyJson)
                "SALE" -> client.upsertJson("sales", legacyJson)
                "STOCK_MOVEMENT" -> client.upsertJson("stock_movements", legacyJson)
                else -> primary
            }
        }
        return primary
    }

    private suspend fun maybeUploadLocalProductPhoto(productId: String, payloadJson: String): String {
        val local = db.shopProductDao().getProductById(productId) ?: return payloadJson
        if (local.photoLocalPath.isBlank() || local.photoUrl.isNotBlank() || local.shopId.isBlank()) {
            return payloadJson
        }
        val file = java.io.File(local.photoLocalPath)
        if (!file.exists()) return payloadJson
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return payloadJson
        val uploadRes = client.uploadProductPhoto(local.shopId, local.id, bytes)
        if (uploadRes is ApiResult.Success) {
            val updated = local.copy(photoUrl = uploadRes.data)
            db.shopProductDao().upsert(updated)
            return runCatching {
                val obj = org.json.JSONObject(payloadJson)
                obj.put("photo_url", uploadRes.data)
                obj.toString()
            }.getOrDefault(payloadJson)
        }
        return payloadJson
    }

    private fun stripOptionalV2Keys(rawJson: String): String {
        return runCatching {
            val obj = org.json.JSONObject(rawJson)
            listOf(
                "registration_number",
                "formulation",
                "strength",
                "crop_use",
                "recommended_crops",
                "recommended_pests",
                "dosage",
                "description",
                "is_officially_verified",
                "photo_url",
                "photo_signature",
                "reference_number",
                "client_request_id",
                "customer_phone",
                "item_count"
            ).forEach { obj.remove(it) }
            obj.toString()
        }.getOrDefault(rawJson)
    }

    private suspend fun pullMasterDatabase() {
        val companies = client.getList<MasterCompanyDto>("master_companies?select=*&order=name.asc")
        if (companies is ApiResult.Success) {
            db.masterCatalogDao().upsertCompanies(companies.data.map { it.toEntity() })
        }
        val brands = client.getList<MasterBrandDto>("master_brands?select=*&order=name.asc")
        if (brands is ApiResult.Success) {
            db.masterCatalogDao().upsertBrands(brands.data.map { it.toEntity() })
        }
        val cats = client.getList<MasterCategoryDto>("master_categories?select=*&order=name.asc")
        if (cats is ApiResult.Success) {
            db.masterCatalogDao().upsertCategories(cats.data.map { it.toEntity() })
        }
        val products = client.getList<MasterProductDto>("master_products?select=*&order=product_name.asc")
        if (products is ApiResult.Success) {
            db.masterCatalogDao().upsertMasterProducts(products.data.map { it.toEntity() })
        }
        val daeCompanies = client.getList<DaePesticideCompanyDto>("dae_pesticide_companies?select=*&order=name.asc&limit=5000")
        if (daeCompanies is ApiResult.Success && daeCompanies.data.isNotEmpty()) {
            val existingById = db.daePesticideDao().getAllCompaniesOnce().associateBy { it.id }
            db.daePesticideDao().upsertCompanies(
                daeCompanies.data.map { dto ->
                    val mapped = dto.toEntity()
                    val local = existingById[mapped.id]
                    mapped.copy(nameBn = mapped.nameBn.ifBlank { local?.nameBn.orEmpty() })
                }
            )
        }
        val daeProducts = client.getList<DaePesticideProductDto>("dae_pesticide_products?select=*&order=brand_name.asc&limit=5000")
        if (daeProducts is ApiResult.Success && daeProducts.data.isNotEmpty()) {
            val existingById = db.daePesticideDao().getAllProductsOnce().associateBy { it.id }
            db.daePesticideDao().upsertProducts(
                daeProducts.data.map { dto ->
                    val mapped = dto.toEntity()
                    val local = existingById[mapped.id]
                    mapped.copy(brandNameBn = mapped.brandNameBn.ifBlank { local?.brandNameBn.orEmpty() })
                }
            )
        }
    }

    private suspend fun pullShopData(shopId: String) {
        val products = client.getList<ShopProductDto>("shop_products?shop_id=eq.$shopId&select=*")
        if (products is ApiResult.Success) {
            val existingLocal = db.shopProductDao().getShopProductsOnce(shopId).associateBy { it.id }
            db.shopProductDao().upsertAll(
                products.data.map { dto ->
                    val local = existingLocal[dto.id]
                    val mapped = dto.toEntity()
                    mapped.copy(
                        photoLocalPath = local?.photoLocalPath.orEmpty(),
                        photoUrl = mapped.photoUrl.ifBlank { local?.photoUrl.orEmpty() },
                        photoSignature = mapped.photoSignature.ifBlank { local?.photoSignature.orEmpty() }
                    )
                }
            )
        }
        val customers = client.getList<CustomerDto>("customers?shop_id=eq.$shopId&select=*")
        if (customers is ApiResult.Success) {
            db.customerDao().upsertAll(customers.data.map { it.toEntity() })
        }
        val sales = client.getList<SaleDto>("sales?shop_id=eq.$shopId&select=*&order=created_at.desc")
        if (sales is ApiResult.Success) {
            db.saleDao().upsertAll(sales.data.map { it.toEntity() })
        }
        val saleItems = client.getList<SaleItemDto>("sale_items?shop_id=eq.$shopId&select=*&order=created_at.desc")
        if (saleItems is ApiResult.Success) {
            val localPhotoByProductId = db.shopProductDao().getShopProductsOnce(shopId)
                .associate { it.id to it.photoLocalPath }
            db.saleItemDao().upsertAll(
                saleItems.data.map { dto ->
                    dto.toEntity().copy(
                        photoLocalPath = localPhotoByProductId[dto.productId].orEmpty()
                    )
                }
            )
        }
        val payments = client.getList<CustomerPaymentDto>("customer_payments?shop_id=eq.$shopId&select=*&order=created_at.desc")
        if (payments is ApiResult.Success) {
            db.customerDao().upsertPayments(payments.data.map { it.toEntity() })
        }
        val movements = client.getList<StockMovementDto>("stock_movements?shop_id=eq.$shopId&select=*&order=created_at.desc")
        if (movements is ApiResult.Success) {
            db.stockMovementDao().upsertAll(movements.data.map { it.toEntity() })
        }
        val expenses = client.getList<ExpenseDto>("expenses?shop_id=eq.$shopId&select=*&order=created_at.desc")
        if (expenses is ApiResult.Success) {
            db.expenseDao().upsertAll(expenses.data.map { it.toEntity() })
        }
        val salesmen = client.getList<ProfileDto>("profiles?shop_id=eq.$shopId&select=*")
        if (salesmen is ApiResult.Success) {
            db.salesmanDao().upsertAll(salesmen.data.map { it.toSalesmanEntity() })
        }
    }
}
