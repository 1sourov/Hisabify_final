package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.Formatters
import com.example.data.local.*
import com.example.data.remote.*
import com.example.data.sync.SyncManager
import com.example.scanner.ProductScannerEngine
import com.example.scanner.ScanExtraction
import com.example.scanner.ScanMatchResult
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URLEncoder
import java.util.UUID
import kotlin.math.max

enum class AutofillSource {
    SHOP_PRODUCT,
    SERVER_SHOP_PRODUCT,
    MASTER_PRODUCT,
    DAE_PRODUCT
}

data class ProductAutofillResult(
    val source: AutofillSource,
    val existingShopProductId: String? = null,
    val masterProductId: String? = null,
    val companyName: String = "",
    val brand: String = "",
    val productName: String = "",
    val category: String = "",
    val activeIngredient: String = "",
    val packageSize: String = "",
    val unit: String = "pcs",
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
    val currentStock: Double = 0.0,
    val minStock: Double = 5.0,
    val supplier: String = ""
)

data class ReportSummary(
    val totalSales: Double = 0.0,
    val cashSales: Double = 0.0,
    val dueSales: Double = 0.0,
    val partialCollected: Double = 0.0,
    val dueCollected: Double = 0.0,
    val totalStockIn: Double = 0.0,
    val totalProfit: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val netProfit: Double = 0.0,
    val totalCustomerDue: Double = 0.0,
    val totalStockValue: Double = 0.0,
    val salesCount: Int = 0,
    val topProducts: List<BreakdownRow> = emptyList(),
    val companySales: List<BreakdownRow> = emptyList(),
    val salesmanSales: List<BreakdownRow> = emptyList()
)

data class BreakdownRow(
    val label: String,
    val subLabel: String = "",
    val quantity: Double = 0.0,
    val amount: Double = 0.0,
    val profit: Double = 0.0
)

data class SaleLineRequest(
    val productId: String,
    val quantity: Double,
    val customSalePrice: Double? = null
)

class StockInsufficientException(val productName: String, val available: Double, val unit: String) :
    IllegalStateException("অপর্যাপ্ত স্টক: $productName")

data class MultiProductSaleResult(
    val sale: SaleEntity,
    val items: List<SaleItemEntity>
)

class ShopRepository(
    private val db: HisabKhataDatabase,
    private val prefs: PreferencesManager,
    private val client: SupabaseClient,
    private val syncManager: SyncManager
) {
    private val moshi get() = client.moshi
    private val stockMutex = Mutex()
    private val saleMutex = Mutex()
    private val catalogSeedMutex = Mutex()

    fun observeDaeCompanies(query: String, limit: Int): Flow<List<DaePesticideCompanyEntity>> =
        db.daePesticideDao().observeCompanies(query.trim(), limit)

    fun observeAllDaeCompanies(): Flow<List<DaePesticideCompanyEntity>> =
        db.daePesticideDao().observeAllCompanies()

    fun observeDaeCompanyCount(): Flow<Int> =
        db.daePesticideDao().observeCompanyCount()

    fun observeDaeProductCount(): Flow<Int> =
        db.daePesticideDao().observeProductCount()

    fun observeDaeProductsByCompany(
        companyId: String,
        companyName: String,
        query: String,
        limit: Int
    ): Flow<List<DaePesticideProductEntity>> =
        db.daePesticideDao().observeProductsByCompany(companyId, companyName, query.trim(), limit)

    fun observeAllDaeProductsForCompany(
        companyId: String,
        companyName: String
    ): Flow<List<DaePesticideProductEntity>> =
        db.daePesticideDao().observeAllProductsForCompany(companyId, companyName)

    fun searchAllDaeProducts(query: String, limit: Int): Flow<List<DaePesticideProductEntity>> =
        db.daePesticideDao().searchAllProducts(query.trim(), limit)

    suspend fun getAllDaeProductsOnce(): List<DaePesticideProductEntity> =
        db.daePesticideDao().getAllProductsOnce()

    suspend fun getDaeProductsByCompanyOnce(companyId: String, companyName: String): List<DaePesticideProductEntity> =
        db.daePesticideDao().getProductsByCompanyOnce(companyId, companyName)

    suspend fun ensureDaeCatalogSeeded(context: android.content.Context) {
        catalogSeedMutex.withLock {
            runCatching {
                val seededVersion = prefs.getDaeCatalogVersion()
                val existingOfficialProducts = db.daePesticideDao().countOfficialProductsOnce()
                val parsed = DaeCatalogSeedLoader.loadFromAssets(context)
                if (parsed.companies.isEmpty()) return@runCatching

                if (seededVersion < parsed.version || existingOfficialProducts < parsed.products.size) {
                    reconcileAndUpsertOfficialCatalog(parsed.companies, parsed.products)
                    prefs.setDaeCatalogVersion(parsed.version)
                }
            }
        }
    }

    private suspend fun reconcileAndUpsertOfficialCatalog(
        incomingCompanies: List<DaePesticideCompanyEntity>,
        incomingProducts: List<DaePesticideProductEntity>
    ) {
        val dao = db.daePesticideDao()
        val existingCompanies = dao.getAllCompaniesOnce()
        val byNormalized = existingCompanies.associateBy { it.effectiveNormalizedName }.toMutableMap()
        val byCanonical = existingCompanies.associateBy { CatalogNormalizer.canonicalCompanyKey(it.name) }.toMutableMap()

        val companyIdRemap = mutableMapOf<String, Pair<String, String>>() // oldId -> (resolvedId, resolvedName)
        val mergedCompanies = mutableListOf<DaePesticideCompanyEntity>()

        for (comp in incomingCompanies) {
            val norm = comp.normalizedName.ifBlank { CatalogNormalizer.normalizeCompanyName(comp.name) }
            val canon = CatalogNormalizer.canonicalCompanyKey(comp.name)
            val existing = byNormalized[norm] ?: byCanonical[canon]
            val resolved = if (existing != null && existing.isOfficiallyVerified) {
                companyIdRemap[comp.id] = existing.id to existing.name
                existing.copy(
                    nameBn = existing.nameBn.ifBlank { comp.nameBn },
                    sourceUrl = comp.sourceUrl.ifBlank { existing.sourceUrl },
                    lastSyncedAt = comp.lastSyncedAt.ifBlank { existing.lastSyncedAt },
                    normalizedName = existing.normalizedName.ifBlank { norm },
                    source = existing.source.ifBlank { "dae" },
                    createdAt = existing.createdAt.ifBlank { comp.createdAt }
                )
            } else {
                val fixed = comp.copy(
                    normalizedName = norm,
                    isOfficiallyVerified = true,
                    source = "dae",
                    createdAt = comp.createdAt.ifBlank { comp.lastSyncedAt }
                )
                companyIdRemap[comp.id] = fixed.id to fixed.name
                byNormalized[norm] = fixed
                byCanonical[canon] = fixed
                fixed
            }
            mergedCompanies.add(resolved)
        }

        val existingProductsById = dao.getAllProductsOnce().associateBy { it.id }
        val mergedProducts = incomingProducts.map { prod ->
            val remapped = companyIdRemap[prod.companyId]
            val resolvedCompanyId = remapped?.first ?: prod.companyId
            val resolvedCompanyName = remapped?.second ?: prod.companyName
            val normProd = prod.normalizedProductName.ifBlank { CatalogNormalizer.normalizeProductName(prod.brandName) }
            val existingProd = existingProductsById[prod.id]
            prod.copy(
                companyId = resolvedCompanyId,
                companyName = resolvedCompanyName,
                brandNameBn = prod.brandNameBn.ifBlank { existingProd?.brandNameBn.orEmpty() },
                normalizedProductName = normProd,
                isOfficiallyVerified = true,
                source = "dae",
                createdAt = prod.createdAt.ifBlank { prod.lastSyncedAt }
            )
        }

        db.withTransaction {
            dao.upsertCompanies(mergedCompanies)
            mergedProducts.chunked(200).forEach { batch ->
                dao.upsertProducts(batch)
            }
            for (comp in dao.getAllCompaniesOnce()) {
                val actualCount = dao.countProductsForCompanyOnce(comp.id)
                if (actualCount != comp.registeredProductCount) {
                    dao.updateCompanyProductCount(comp.id, actualCount)
                }
            }
        }
    }

    suspend fun addManualDaeCompany(
        companyName: String,
        nameBn: String = ""
    ): Result<DaePesticideCompanyEntity> {
        val trimmedName = companyName.trim()
        if (trimmedName.isBlank()) {
            return Result.failure(IllegalArgumentException("কোম্পানির নাম লিখুন"))
        }
        val normalized = CatalogNormalizer.normalizeCompanyName(trimmedName)
        val canonical = CatalogNormalizer.canonicalCompanyKey(trimmedName)
        val dao = db.daePesticideDao()
        val existing = dao.getAllCompaniesOnce().firstOrNull {
            it.effectiveNormalizedName == normalized ||
                CatalogNormalizer.canonicalCompanyKey(it.name) == canonical
        }
        if (existing != null) {
            val trimmedBn = nameBn.trim()
            if (trimmedBn.isNotBlank() && existing.nameBn.isBlank()) {
                val updated = existing.copy(nameBn = trimmedBn)
                dao.upsertCompany(updated)
                return Result.success(updated)
            }
            return Result.success(existing)
        }

        val now = Formatters.nowIsoTimestamp()
        val newCompany = DaePesticideCompanyEntity(
            id = "user_co_${UUID.randomUUID()}",
            name = trimmedName,
            nameBn = nameBn.trim(),
            sourceUrl = "",
            registeredProductCount = 0,
            isOfficiallyVerified = false,
            lastSyncedAt = now,
            normalizedName = normalized,
            source = "user",
            createdAt = now
        )
        dao.upsertCompany(newCompany)
        return Result.success(newCompany)
    }

    suspend fun addManualDaeProduct(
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
        unit: String = "pcs"
    ): Result<DaePesticideProductEntity> {
        val trimmedProduct = productName.trim()
        val trimmedProductBn = productNameBn.trim()
        val trimmedCompany = companyName.trim()
        if (trimmedCompany.isBlank() || trimmedProduct.isBlank()) {
            return Result.failure(IllegalArgumentException("কোম্পানি ও পণ্যের নাম লিখুন"))
        }

        val dao = db.daePesticideDao()
        val resolvedCompany = dao.getCompanyById(companyId)
            ?: addManualDaeCompany(trimmedCompany).getOrElse { return Result.failure(it) }

        val normalizedProd = CatalogNormalizer.normalizeProductName(trimmedProduct)
        val existing = dao.findProductByCompanyAndNormalizedName(resolvedCompany.id, normalizedProd)
        if (existing != null) {
            if (trimmedProductBn.isNotBlank() && existing.brandNameBn.isBlank()) {
                val updated = existing.copy(brandNameBn = trimmedProductBn)
                dao.upsertProduct(updated)
                return Result.success(updated)
            }
            return Result.success(existing)
        }

        val now = Formatters.nowIsoTimestamp()
        val crops = recommendedCrops.trim()
        val pests = recommendedPests.trim()
        val dose = dosage.trim()
        val combinedCropUse = listOfNotNull(
            crops.takeIf { it.isNotBlank() },
            pests.takeIf { it.isNotBlank() },
            dose.takeIf { it.isNotBlank() }?.let { "মাত্রা: $it" }
        ).joinToString(" • ")

        val entity = DaePesticideProductEntity(
            id = "user_pr_${UUID.randomUUID()}",
            companyId = resolvedCompany.id,
            companyName = resolvedCompany.name,
            brandName = trimmedProduct,
            brandNameBn = trimmedProductBn,
            registrationNumber = registrationNumber.trim(),
            genericName = genericName.trim(),
            formulation = formulation.trim(),
            strength = strength.trim(),
            pesticideCategory = pesticideCategory.trim().ifBlank { "Pesticide" },
            cropUse = combinedCropUse,
            packSize = packSize.trim(),
            unit = unit.trim().ifBlank { "pcs" },
            sourceUrl = "",
            isOfficiallyVerified = false,
            lastSyncedAt = now,
            normalizedProductName = normalizedProd,
            recommendedCrops = crops,
            recommendedPests = pests,
            dosage = dose,
            source = "user",
            createdAt = now
        )
        dao.upsertProduct(entity)
        val count = dao.countProductsForCompanyOnce(resolvedCompany.id)
        dao.updateCompanyProductCount(resolvedCompany.id, count)
        return Result.success(entity)
    }

    suspend fun syncOfficialDaeDatabase(): Result<Pair<Int, Int>> {
        // 1. Fetch live from official DAE Bangladesh portal: https://prism.dae.gov.bd/pesticide-list
        return when (val liveResult = DaePesticideFetcher.fetchFromOfficialPortal()) {
            is DaeFetchResult.Success -> {
                reconcileAndUpsertOfficialCatalog(liveResult.companies, liveResult.products)
                // Also mirror to shared Supabase cache when authenticated
                runCatching {
                    val compType = Types.newParameterizedType(List::class.java, DaePesticideCompanyDto::class.java)
                    val compJson = moshi.adapter<List<DaePesticideCompanyDto>>(compType)
                        .toJson(liveResult.companies.map { it.toDto() })
                    client.upsertJson("dae_pesticide_companies", compJson)

                    liveResult.products.chunked(250).forEach { batch ->
                        val prodType = Types.newParameterizedType(List::class.java, DaePesticideProductDto::class.java)
                        val prodJson = moshi.adapter<List<DaePesticideProductDto>>(prodType)
                            .toJson(batch.map { it.toDto() })
                        client.upsertJson("dae_pesticide_products", prodJson)
                    }
                }
                Result.success(liveResult.companies.size to liveResult.products.size)
            }
            is DaeFetchResult.Unavailable -> {
                // Fallback: try pulling official cached DAE records from Supabase if present
                val remoteCompanies = client.getList<DaePesticideCompanyDto>("dae_pesticide_companies?select=*&order=name.asc&limit=5000")
                val remoteProducts = client.getList<DaePesticideProductDto>("dae_pesticide_products?select=*&order=brand_name.asc&limit=5000")
                if (remoteCompanies is ApiResult.Success && remoteProducts is ApiResult.Success && remoteProducts.data.isNotEmpty()) {
                    val officialComps = remoteCompanies.data.map { it.toEntity() }.filter { it.isOfficiallyVerified }
                    val officialProds = remoteProducts.data.map { it.toEntity() }.filter { it.isOfficiallyVerified }
                    reconcileAndUpsertOfficialCatalog(officialComps, officialProds)
                    Result.success(officialComps.size to officialProds.size)
                } else {
                    Result.failure(IllegalStateException(liveResult.reason))
                }
            }
        }
    }

    fun observeShopProducts(shopId: String): Flow<List<ShopProductEntity>> =
        db.shopProductDao().observeShopProducts(shopId)

    fun observeProductById(productId: String): Flow<ShopProductEntity?> =
        db.shopProductDao().observeProductById(productId)

    fun observeLowStockProducts(shopId: String): Flow<List<ShopProductEntity>> =
        db.shopProductDao().observeLowStockProducts(shopId)

    fun observeCustomers(shopId: String): Flow<List<CustomerEntity>> =
        db.customerDao().observeCustomers(shopId)

    fun observeCustomersWithDue(shopId: String): Flow<List<CustomerEntity>> =
        db.customerDao().observeCustomersWithDue(shopId)

    fun observeCustomerById(customerId: String): Flow<CustomerEntity?> =
        db.customerDao().observeCustomerById(customerId)

    fun observeAllPayments(shopId: String): Flow<List<CustomerPaymentEntity>> =
        db.customerDao().observeAllPayments(shopId)

    fun observeCustomerPayments(customerId: String): Flow<List<CustomerPaymentEntity>> =
        db.customerDao().observeCustomerPayments(customerId)

    fun observeAllSales(shopId: String): Flow<List<SaleEntity>> =
        db.saleDao().observeAllSales(shopId)

    fun observeSalesByDate(shopId: String, date: String): Flow<List<SaleEntity>> =
        db.saleDao().observeSalesByDate(shopId, date)

    fun observeSalesByCustomer(customerId: String): Flow<List<SaleEntity>> =
        db.saleDao().observeSalesByCustomer(customerId)

    fun observeSaleById(saleId: String): Flow<SaleEntity?> =
        db.saleDao().observeSaleById(saleId)

    fun observeAllSaleItems(shopId: String): Flow<List<SaleItemEntity>> =
        db.saleItemDao().observeAllSaleItems(shopId)

    fun observeItemsForSale(saleId: String): Flow<List<SaleItemEntity>> =
        db.saleItemDao().observeItemsForSale(saleId)

    fun observeStockMovements(shopId: String): Flow<List<StockMovementEntity>> =
        db.stockMovementDao().observeMovements(shopId)

    fun observeTodayStockIn(shopId: String, date: String): Flow<List<StockMovementEntity>> =
        db.stockMovementDao().observeTodayStockIn(shopId, date)

    fun observeExpenses(shopId: String): Flow<List<ExpenseEntity>> =
        db.expenseDao().observeExpenses(shopId)

    fun observeSalesmen(shopId: String): Flow<List<SalesmanEntity>> =
        db.salesmanDao().observeSalesmen(shopId)

    fun observeActiveMasterCompanies(): Flow<List<MasterCompanyEntity>> =
        db.masterCatalogDao().observeActiveCompanies()

    fun observeAllMasterCompanies(): Flow<List<MasterCompanyEntity>> =
        db.masterCatalogDao().observeAllCompanies()

    fun observeMasterBrands(): Flow<List<MasterBrandEntity>> =
        db.masterCatalogDao().observeBrands()

    fun observeMasterCategories(): Flow<List<MasterCategoryEntity>> =
        db.masterCatalogDao().observeCategories()

    fun observeActiveMasterProducts(): Flow<List<MasterProductEntity>> =
        db.masterCatalogDao().observeActiveMasterProducts()

    fun observeAllMasterProducts(): Flow<List<MasterProductEntity>> =
        db.masterCatalogDao().observeAllMasterProducts()

    suspend fun getAllMasterProductsOnce(): List<MasterProductEntity> =
        db.masterCatalogDao().getActiveMasterProductsOnce()

    suspend fun getShopProductsOnce(shopId: String): List<ShopProductEntity> =
        db.shopProductDao().getShopProductsOnce(shopId)

    suspend fun triggerSync(): ApiResult<Unit> = syncManager.syncAll()

    private fun encodeQueryParam(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8")

    private fun ShopProductEntity.toAutofillResult(source: AutofillSource) = ProductAutofillResult(
        source = source,
        existingShopProductId = id,
        masterProductId = masterProductId,
        companyName = companyName,
        brand = brand,
        productName = productName,
        category = category,
        activeIngredient = activeIngredient,
        packageSize = packageSize,
        unit = unit,
        barcode = barcode,
        qrCode = qrCode,
        productCode = productCode,
        registrationNumber = registrationNumber,
        formulation = formulation,
        strength = strength,
        cropUse = cropUse,
        recommendedCrops = recommendedCrops,
        recommendedPests = recommendedPests,
        dosage = dosage,
        description = description,
        isOfficiallyVerified = isOfficiallyVerified,
        photoUrl = photoUrl,
        photoLocalPath = photoLocalPath,
        photoSignature = photoSignature,
        purchasePrice = purchasePrice,
        sellingPrice = sellingPrice,
        currentStock = quantity,
        minStock = minStock,
        supplier = supplier
    )

    private fun MasterProductEntity.toAutofillResult() = ProductAutofillResult(
        source = AutofillSource.MASTER_PRODUCT,
        masterProductId = id,
        companyName = companyName,
        brand = brand,
        productName = productName,
        category = category,
        activeIngredient = activeIngredient,
        packageSize = packageSize,
        unit = unit,
        barcode = barcode,
        qrCode = qrCode,
        productCode = productCode
    )

    private fun DaePesticideProductEntity.toAutofillResult() = ProductAutofillResult(
        source = AutofillSource.DAE_PRODUCT,
        companyName = companyName,
        brand = brandName,
        productName = bilingualDisplayName,
        category = pesticideCategory,
        activeIngredient = genericName,
        packageSize = packSize,
        unit = unit.ifBlank { "pcs" },
        registrationNumber = registrationNumber,
        formulation = formulation,
        strength = strength,
        cropUse = cropUse,
        recommendedCrops = recommendedCrops,
        recommendedPests = recommendedPests,
        dosage = dosage,
        isOfficiallyVerified = isOfficiallyVerified
    )

    suspend fun lookupProductForAutofill(
        shopId: String,
        barcode: String = "",
        qrCode: String = "",
        productCode: String = "",
        registrationNumber: String = "",
        productName: String = "",
        companyName: String = "",
        packageSize: String = ""
    ): ProductAutofillResult? {
        val cleanShopId = shopId.ifBlank { prefs.getSession().shopId }
        val cleanBarcode = barcode.trim()
        val cleanQr = qrCode.trim()
        val cleanProductCode = productCode.trim()
        val cleanRegNo = registrationNumber.trim()
        val cleanProdName = productName.trim()
        val cleanCompName = companyName.trim()
        val cleanPkgSize = packageSize.trim()

        // 1. Check Local Shop Inventory first
        if (cleanShopId.isNotBlank()) {
            val localShopHit = when {
                cleanBarcode.isNotBlank() -> db.shopProductDao().findByBarcode(cleanShopId, cleanBarcode)
                cleanQr.isNotBlank() -> db.shopProductDao().findByQrCode(cleanShopId, cleanQr)
                cleanProductCode.isNotBlank() -> db.shopProductDao().findByProductCode(cleanShopId, cleanProductCode)
                cleanRegNo.isNotBlank() -> db.shopProductDao().findByRegistrationNumber(cleanShopId, cleanRegNo)
                cleanCompName.isNotBlank() && cleanProdName.isNotBlank() ->
                    db.shopProductDao().findMatchingProduct(cleanShopId, cleanCompName, cleanProdName, cleanPkgSize)
                else -> null
            }
            if (localShopHit != null) {
                return localShopHit.toAutofillResult(AutofillSource.SHOP_PRODUCT)
            }
        }

        // 2. Check Live Server Shop Inventory (Supabase)
        if (cleanShopId.isNotBlank()) {
            val encodedShop = encodeQueryParam(cleanShopId)
            val remoteShopQuery = when {
                cleanBarcode.isNotBlank() -> "shop_products?shop_id=eq.$encodedShop&is_active=eq.true&barcode=eq.${encodeQueryParam(cleanBarcode)}&limit=1"
                cleanQr.isNotBlank() -> "shop_products?shop_id=eq.$encodedShop&is_active=eq.true&qr_code=eq.${encodeQueryParam(cleanQr)}&limit=1"
                cleanProductCode.isNotBlank() -> "shop_products?shop_id=eq.$encodedShop&is_active=eq.true&product_code=eq.${encodeQueryParam(cleanProductCode)}&limit=1"
                cleanRegNo.isNotBlank() -> "shop_products?shop_id=eq.$encodedShop&is_active=eq.true&registration_number=ilike.${encodeQueryParam(cleanRegNo)}&limit=1"
                cleanCompName.isNotBlank() && cleanProdName.isNotBlank() ->
                    "shop_products?shop_id=eq.$encodedShop&is_active=eq.true&company_name=ilike.${encodeQueryParam(cleanCompName)}&product_name=ilike.${encodeQueryParam(cleanProdName)}&limit=1"
                else -> null
            }
            if (remoteShopQuery != null) {
                val remoteShopRes = client.getList<ShopProductDto>(remoteShopQuery)
                if (remoteShopRes is ApiResult.Success && remoteShopRes.data.isNotEmpty()) {
                    val entity = remoteShopRes.data.first().toEntity()
                    val existingLocal = db.shopProductDao().getProductById(entity.id)
                    val mergedEntity = entity.copy(
                        photoLocalPath = existingLocal?.photoLocalPath.orEmpty().ifBlank { entity.photoLocalPath }
                    )
                    db.shopProductDao().upsert(mergedEntity)
                    return mergedEntity.toAutofillResult(AutofillSource.SERVER_SHOP_PRODUCT)
                }
            }
        }

        // 3. Check Local Master Catalog
        val localMasterHit = when {
            cleanBarcode.isNotBlank() -> db.masterCatalogDao().findByBarcode(cleanBarcode)
            cleanQr.isNotBlank() -> db.masterCatalogDao().findByQrCode(cleanQr)
            cleanProductCode.isNotBlank() -> db.masterCatalogDao().findByProductCode(cleanProductCode)
            cleanCompName.isNotBlank() && cleanProdName.isNotBlank() ->
                db.masterCatalogDao().findMatchingMasterProduct(cleanCompName, cleanProdName, cleanPkgSize)
            else -> null
        }
        if (localMasterHit != null) {
            return localMasterHit.toAutofillResult()
        }

        // 4. Check Live Server Master Catalog (Supabase)
        val remoteMasterQuery = when {
            cleanBarcode.isNotBlank() -> "master_products?is_active=eq.true&barcode=eq.${encodeQueryParam(cleanBarcode)}&limit=1"
            cleanQr.isNotBlank() -> "master_products?is_active=eq.true&qr_code=eq.${encodeQueryParam(cleanQr)}&limit=1"
            cleanProductCode.isNotBlank() -> "master_products?is_active=eq.true&product_code=eq.${encodeQueryParam(cleanProductCode)}&limit=1"
            cleanCompName.isNotBlank() && cleanProdName.isNotBlank() ->
                "master_products?is_active=eq.true&company_name=ilike.${encodeQueryParam(cleanCompName)}&product_name=ilike.${encodeQueryParam(cleanProdName)}&limit=1"
            else -> null
        }
        if (remoteMasterQuery != null) {
            val remoteMasterRes = client.getList<MasterProductDto>(remoteMasterQuery)
            if (remoteMasterRes is ApiResult.Success && remoteMasterRes.data.isNotEmpty()) {
                val entity = remoteMasterRes.data.first().toEntity()
                db.masterCatalogDao().upsertMasterProduct(entity)
                return entity.toAutofillResult()
            }
        }

        // 5. Check Local DAE Registered Pesticide Database
        val localDaeHit = when {
            cleanRegNo.isNotBlank() -> db.daePesticideDao().findByRegistrationNumber(cleanRegNo)
            cleanProdName.isNotBlank() -> db.daePesticideDao().findByBrandAndCompany(cleanProdName, cleanCompName)
            else -> null
        }
        if (localDaeHit != null) {
            return localDaeHit.toAutofillResult()
        }

        // 6. Check Live Server DAE Cached Database (Supabase)
        val remoteDaeQuery = when {
            cleanRegNo.isNotBlank() -> "dae_pesticide_products?registration_number=ilike.${encodeQueryParam(cleanRegNo)}&limit=1"
            cleanProdName.isNotBlank() && cleanCompName.isNotBlank() ->
                "dae_pesticide_products?brand_name=ilike.${encodeQueryParam(cleanProdName)}&company_name=ilike.${encodeQueryParam(cleanCompName)}&limit=1"
            else -> null
        }
        if (remoteDaeQuery != null) {
            val remoteDaeRes = client.getList<DaePesticideProductDto>(remoteDaeQuery)
            if (remoteDaeRes is ApiResult.Success && remoteDaeRes.data.isNotEmpty()) {
                val entity = remoteDaeRes.data.first().toEntity()
                db.daePesticideDao().upsertProducts(listOf(entity))
                return entity.toAutofillResult()
            }
        }

        return null
    }

    suspend fun lookupProductByScannedCode(
        shopId: String,
        code: String,
        isQr: Boolean,
        shopInventoryOnly: Boolean = true
    ): ScanMatchResult? {
        val cleanCode = code.trim()
        if (cleanCode.isBlank()) return null
        val cleanShopId = shopId.ifBlank { prefs.getSession().shopId }
        val extraction = if (isQr) {
            ScanExtraction(qrCodes = listOf(cleanCode))
        } else {
            ScanExtraction(barcodes = listOf(cleanCode))
        }

        // Check local DB first (matching barcode/qr/productCode)
        if (cleanShopId.isNotBlank()) {
            val shopHit = (if (isQr) db.shopProductDao().findByQrCode(cleanShopId, cleanCode) else db.shopProductDao().findByBarcode(cleanShopId, cleanCode))
                ?: db.shopProductDao().findByBarcode(cleanShopId, cleanCode)
                ?: db.shopProductDao().findByQrCode(cleanShopId, cleanCode)
                ?: db.shopProductDao().findByProductCode(cleanShopId, cleanCode)
            if (shopHit != null) {
                return ScanMatchResult.MatchedShopProduct(shopHit, extraction)
            }

            // Query Supabase live shop_products
            val encShop = encodeQueryParam(cleanShopId)
            val encCode = encodeQueryParam(cleanCode)
            val col = if (isQr) "qr_code" else "barcode"
            val remotePrimary = client.getList<ShopProductDto>(
                "shop_products?shop_id=eq.$encShop&is_active=eq.true&$col=eq.$encCode&limit=1"
            )
            val remoteAlt = if (remotePrimary is ApiResult.Success && remotePrimary.data.isNotEmpty()) {
                remotePrimary
            } else {
                val altCol = if (isQr) "barcode" else "qr_code"
                client.getList<ShopProductDto>(
                    "shop_products?shop_id=eq.$encShop&is_active=eq.true&$altCol=eq.$encCode&limit=1"
                )
            }
            if (remoteAlt is ApiResult.Success && remoteAlt.data.isNotEmpty()) {
                val dto = remoteAlt.data.first()
                val existingLocal = db.shopProductDao().getProductById(dto.id)
                val entity = dto.toEntity().copy(
                    photoLocalPath = existingLocal?.photoLocalPath.orEmpty()
                )
                db.shopProductDao().upsert(entity)
                return ScanMatchResult.MatchedShopProduct(entity, extraction)
            }
        }

        if (!shopInventoryOnly) {
            val masterHit = (if (isQr) db.masterCatalogDao().findByQrCode(cleanCode) else db.masterCatalogDao().findByBarcode(cleanCode))
                ?: db.masterCatalogDao().findByProductCode(cleanCode)
            if (masterHit != null) {
                return ScanMatchResult.MatchedMasterProduct(masterHit, extraction)
            }
            val encCode = encodeQueryParam(cleanCode)
            val col = if (isQr) "qr_code" else "barcode"
            val remoteMaster = client.getList<MasterProductDto>(
                "master_products?is_active=eq.true&$col=eq.$encCode&limit=1"
            )
            if (remoteMaster is ApiResult.Success && remoteMaster.data.isNotEmpty()) {
                val entity = remoteMaster.data.first().toEntity()
                db.masterCatalogDao().upsertMasterProduct(entity)
                return ScanMatchResult.MatchedMasterProduct(entity, extraction)
            }
        }

        return null
    }

    suspend fun saveShopProduct(
        product: ShopProductEntity,
        recordInitialStockMovement: Boolean = true,
        clientRequestId: String = UUID.randomUUID().toString()
    ): Result<ShopProductEntity> = stockMutex.withLock {
        return@withLock runCatching {
            val session = prefs.getSession()
            val nowIso = Formatters.nowIsoTimestamp()
            val resolvedShopId = product.shopId.ifBlank { session.shopId }
            val existingById = db.shopProductDao().getProductById(product.id)

            // Deduplicate across barcode, qrCode, or exact (company + productName + packageSize)
            val matchedDuplicate = if (existingById == null && resolvedShopId.isNotBlank()) {
                (product.barcode.trim().takeIf { it.isNotBlank() }?.let {
                    db.shopProductDao().findByBarcode(resolvedShopId, it)
                })
                    ?: (product.qrCode.trim().takeIf { it.isNotBlank() }?.let {
                        db.shopProductDao().findByQrCode(resolvedShopId, it)
                    })
                    ?: (if (product.companyName.isNotBlank() && product.productName.isNotBlank()) {
                        db.shopProductDao().findMatchingProduct(
                            shopId = resolvedShopId,
                            companyName = product.companyName.trim(),
                            productName = product.productName.trim(),
                            packageSize = product.packageSize.trim()
                        )
                    } else null)
            } else null

            val targetExisting = existingById ?: matchedDuplicate
            if (targetExisting != null) {
                val isDuplicateNewIntake = existingById == null && recordInitialStockMovement
                if (isDuplicateNewIntake) {
                    val duplicate = db.stockMovementDao().findByClientRequestId(clientRequestId)
                    if (duplicate != null) return@runCatching targetExisting
                }

                val prevQty = targetExisting.quantity
                val added = if (isDuplicateNewIntake) max(0.0, product.quantity) else 0.0
                val newQty = if (isDuplicateNewIntake) (prevQty + added) else product.quantity
                val entryDate = product.dateReceived.ifBlank { targetExisting.dateReceived.ifBlank { Formatters.todayDate() } }

                val updated = targetExisting.copy(
                    masterProductId = product.masterProductId ?: targetExisting.masterProductId,
                    companyName = product.companyName.ifBlank { targetExisting.companyName },
                    brand = product.brand.ifBlank { targetExisting.brand },
                    productName = product.productName.ifBlank { targetExisting.productName },
                    category = product.category.ifBlank { targetExisting.category },
                    activeIngredient = product.activeIngredient.ifBlank { targetExisting.activeIngredient },
                    packageSize = product.packageSize.ifBlank { targetExisting.packageSize },
                    unit = product.unit.ifBlank { targetExisting.unit },
                    barcode = product.barcode.ifBlank { targetExisting.barcode },
                    qrCode = product.qrCode.ifBlank { targetExisting.qrCode },
                    productCode = product.productCode.ifBlank { targetExisting.productCode },
                    quantity = newQty,
                    minStock = if (product.minStock >= 0) product.minStock else targetExisting.minStock,
                    purchasePrice = if (product.purchasePrice > 0) product.purchasePrice else targetExisting.purchasePrice,
                    sellingPrice = if (product.sellingPrice > 0) product.sellingPrice else targetExisting.sellingPrice,
                    supplier = product.supplier.ifBlank { targetExisting.supplier },
                    registrationNumber = product.registrationNumber.ifBlank { targetExisting.registrationNumber },
                    formulation = product.formulation.ifBlank { targetExisting.formulation },
                    strength = product.strength.ifBlank { targetExisting.strength },
                    cropUse = product.cropUse.ifBlank { targetExisting.cropUse },
                    recommendedCrops = product.recommendedCrops.ifBlank { targetExisting.recommendedCrops },
                    recommendedPests = product.recommendedPests.ifBlank { targetExisting.recommendedPests },
                    dosage = product.dosage.ifBlank { targetExisting.dosage },
                    description = product.description.ifBlank { targetExisting.description },
                    isOfficiallyVerified = targetExisting.isOfficiallyVerified || product.isOfficiallyVerified,
                    photoUrl = product.photoUrl.ifBlank { targetExisting.photoUrl },
                    photoLocalPath = product.photoLocalPath.ifBlank { targetExisting.photoLocalPath },
                    photoSignature = product.photoSignature.ifBlank { targetExisting.photoSignature },
                    dateReceived = entryDate,
                    updatedAt = nowIso
                )
                db.shopProductDao().upsert(updated)
                syncManager.enqueueAndTriggerSync(
                    "SHOP_PRODUCT",
                    updated.id,
                    "UPSERT",
                    moshi.adapter(ShopProductDto::class.java).toJson(updated.toDto())
                )
                if (isDuplicateNewIntake && added > 0.0) {
                    val mv = StockMovementEntity(
                        id = UUID.randomUUID().toString(),
                        shopId = updated.shopId,
                        productId = updated.id,
                        productName = updated.productName,
                        companyName = updated.companyName,
                        movementType = "STOCK_RECEIVED",
                        quantityChange = added,
                        previousStock = prevQty,
                        newStock = newQty,
                        unitPurchasePrice = updated.purchasePrice,
                        unitSellingPrice = updated.sellingPrice,
                        totalValue = added * updated.purchasePrice,
                        supplier = updated.supplier,
                        movementDate = entryDate,
                        movementTime = Formatters.nowTime(),
                        userId = session.userId.ifBlank { null },
                        userName = session.fullName,
                        clientRequestId = clientRequestId,
                        note = "স্টক যোগ",
                        createdAt = nowIso
                    )
                    db.stockMovementDao().upsert(mv)
                    syncManager.enqueueAndTriggerSync(
                        "STOCK_MOVEMENT",
                        mv.id,
                        "UPSERT",
                        moshi.adapter(StockMovementDto::class.java).toJson(mv.toDto())
                    )
                }
                return@runCatching updated
            }

            val finalProduct = product.copy(
                shopId = resolvedShopId,
                updatedAt = nowIso
            )
            db.shopProductDao().upsert(finalProduct)
            val json = moshi.adapter(ShopProductDto::class.java).toJson(finalProduct.toDto())
            syncManager.enqueueAndTriggerSync("SHOP_PRODUCT", finalProduct.id, "UPSERT", json)

            if (recordInitialStockMovement && finalProduct.quantity > 0.0) {
                val duplicate = db.stockMovementDao().findByClientRequestId(clientRequestId)
                if (duplicate == null) {
                    val movement = StockMovementEntity(
                        id = UUID.randomUUID().toString(),
                        shopId = finalProduct.shopId,
                        productId = finalProduct.id,
                        productName = finalProduct.productName,
                        companyName = finalProduct.companyName,
                        movementType = "STOCK_RECEIVED",
                        quantityChange = finalProduct.quantity,
                        previousStock = 0.0,
                        newStock = finalProduct.quantity,
                        unitPurchasePrice = finalProduct.purchasePrice,
                        unitSellingPrice = finalProduct.sellingPrice,
                        totalValue = finalProduct.quantity * finalProduct.purchasePrice,
                        supplier = finalProduct.supplier,
                        movementDate = finalProduct.dateReceived.ifBlank { Formatters.todayDate() },
                        movementTime = Formatters.nowTime(),
                        userId = session.userId.ifBlank { null },
                        userName = session.fullName,
                        clientRequestId = clientRequestId,
                        note = "প্রাথমিক স্টক এন্ট্রি",
                        createdAt = nowIso
                    )
                    db.stockMovementDao().upsert(movement)
                    val mvJson = moshi.adapter(StockMovementDto::class.java).toJson(movement.toDto())
                    syncManager.enqueueAndTriggerSync("STOCK_MOVEMENT", movement.id, "UPSERT", mvJson)
                }
            }
            finalProduct
        }
    }

    suspend fun addStockEntry(
        productId: String,
        addedQuantity: Double,
        newPurchasePrice: Double,
        newSellingPrice: Double,
        supplier: String,
        movementType: String = "STOCK_RECEIVED",
        entryDate: String = Formatters.todayDate(),
        note: String = "",
        clientRequestId: String = UUID.randomUUID().toString()
    ): Result<StockMovementEntity> = stockMutex.withLock {
        if (addedQuantity == 0.0) {
            return@withLock Result.failure(IllegalArgumentException("পরিমাণ শূন্য হতে পারে না"))
        }
        val existingDup = db.stockMovementDao().findByClientRequestId(clientRequestId)
        if (existingDup != null) {
            return@withLock Result.success(existingDup)
        }
        val product = db.shopProductDao().getProductById(productId)
            ?: return@withLock Result.failure(IllegalStateException("পণ্য পাওয়া যায়নি"))

        val session = prefs.getSession()
        val nowIso = Formatters.nowIsoTimestamp()
        val resolvedDate = entryDate.trim().ifBlank { Formatters.todayDate() }
        val prevQty = product.quantity
        val newQty = max(0.0, prevQty + addedQuantity)

        val updatedProduct = product.copy(
            quantity = newQty,
            purchasePrice = if (newPurchasePrice > 0) newPurchasePrice else product.purchasePrice,
            sellingPrice = if (newSellingPrice > 0) newSellingPrice else product.sellingPrice,
            supplier = supplier.ifBlank { product.supplier },
            dateReceived = resolvedDate,
            updatedAt = nowIso
        )
        db.shopProductDao().upsert(updatedProduct)
        syncManager.enqueueAndTriggerSync(
            "SHOP_PRODUCT",
            updatedProduct.id,
            "UPSERT",
            moshi.adapter(ShopProductDto::class.java).toJson(updatedProduct.toDto())
        )

        val effectivePurchase = updatedProduct.purchasePrice
        val movement = StockMovementEntity(
            id = UUID.randomUUID().toString(),
            shopId = updatedProduct.shopId,
            productId = updatedProduct.id,
            productName = updatedProduct.productName,
            companyName = updatedProduct.companyName,
            movementType = movementType,
            quantityChange = addedQuantity,
            previousStock = prevQty,
            newStock = newQty,
            unitPurchasePrice = effectivePurchase,
            unitSellingPrice = updatedProduct.sellingPrice,
            totalValue = kotlin.math.abs(addedQuantity) * effectivePurchase,
            supplier = supplier,
            movementDate = resolvedDate,
            movementTime = Formatters.nowTime(),
            userId = session.userId.ifBlank { null },
            userName = session.fullName,
            clientRequestId = clientRequestId,
            note = note,
            createdAt = nowIso
        )
        db.stockMovementDao().upsert(movement)
        syncManager.enqueueAndTriggerSync(
            "STOCK_MOVEMENT",
            movement.id,
            "UPSERT",
            moshi.adapter(StockMovementDto::class.java).toJson(movement.toDto())
        )
        return@withLock Result.success(movement)
    }

    suspend fun createMultiProductSale(
        items: List<SaleLineRequest>,
        customerId: String? = null,
        customerName: String = "",
        customerPhone: String = "",
        paidAmount: Double,
        notes: String = "",
        clientRequestId: String = UUID.randomUUID().toString()
    ): Result<MultiProductSaleResult> = saleMutex.withLock {
        if (items.isEmpty()) {
            return@withLock Result.failure(IllegalArgumentException("কার্ট খালি আছে"))
        }
        val dupCheck = db.stockMovementDao().findByClientRequestId("${clientRequestId}_0")
            ?: db.stockMovementDao().findByClientRequestId(clientRequestId)
        if (dupCheck != null) {
            return@withLock Result.failure(IllegalStateException("একই বিক্রয় পুনরাবৃত্তি রোধ করা হয়েছে"))
        }

        // Consolidate quantities by productId to validate combined stock accurately
        val consolidatedMap = linkedMapOf<String, Pair<Double, Double?>>()
        for (line in items) {
            if (line.quantity <= 0.0) {
                return@withLock Result.failure(IllegalArgumentException("পরিমাণ সঠিক নয়"))
            }
            if (line.customSalePrice != null && line.customSalePrice < 0.0) {
                return@withLock Result.failure(IllegalArgumentException("মূল্য সঠিক নয়"))
            }
            val prev = consolidatedMap[line.productId]
            consolidatedMap[line.productId] = if (prev == null) {
                line.quantity to line.customSalePrice
            } else {
                (prev.first + line.quantity) to (line.customSalePrice ?: prev.second)
            }
        }

        val session = prefs.getSession()
        val nowIso = Formatters.nowIsoTimestamp()
        val saleDate = Formatters.todayDate()
        val saleTime = Formatters.nowTime()
        val refNo = Formatters.generateSaleReferenceNumber()
        val saleId = UUID.randomUUID().toString()

        return@withLock runCatching {
            lateinit var savedSale: SaleEntity
            lateinit var savedItems: List<SaleItemEntity>
            var savedCustomer: CustomerEntity? = null
            lateinit var updatedProducts: List<ShopProductEntity>
            lateinit var createdMovements: List<StockMovementEntity>

            db.withTransaction {
                val resolvedProducts = mutableListOf<Triple<ShopProductEntity, Double, Double?>>()
                for ((productId, qtyPricePair) in consolidatedMap) {
                    val product = db.shopProductDao().getProductById(productId)
                        ?: throw IllegalStateException("পণ্য পাওয়া যায়নি")
                    val reqQty = qtyPricePair.first
                    if (reqQty > product.quantity + 1e-6) {
                        throw StockInsufficientException(
                            productName = product.productName.ifBlank { product.companyName },
                            available = product.quantity,
                            unit = product.unit
                        )
                    }
                    resolvedProducts += Triple(product, reqQty, qtyPricePair.second)
                }

                val builtItems = mutableListOf<SaleItemEntity>()
                val productsToUpdate = mutableListOf<ShopProductEntity>()
                val movementsToInsert = mutableListOf<StockMovementEntity>()

                val shopIdResolved = resolvedProducts.first().first.shopId.ifBlank { session.shopId }
                val cleanName = customerName.trim()
                val cleanPhone = if (customerPhone.isNotBlank()) Formatters.normalizePhone(customerPhone) else ""

                // Optional Customer Resolution (never required for Cash, Partial, or Due)
                var matchedCustomer = customerId?.let { db.customerDao().getCustomerById(it) }
                if (matchedCustomer == null && (cleanName.isNotBlank() || cleanPhone.isNotBlank())) {
                    val existingCustomers = db.customerDao().getCustomersOnce(shopIdResolved)
                    matchedCustomer = when {
                        cleanPhone.isNotBlank() -> existingCustomers.firstOrNull {
                            Formatters.normalizePhone(it.phone) == cleanPhone
                        }
                        else -> existingCustomers.firstOrNull {
                            it.name.equals(cleanName, ignoreCase = true)
                        }
                    }
                }

                var totalAmount = 0.0
                var totalProfit = 0.0
                var totalPurchaseCost = 0.0
                var totalQtySum = 0.0

                resolvedProducts.forEachIndexed { index, (product, reqQty, customPrice) ->
                    val defaultPrice = product.sellingPrice
                    val actualPrice = customPrice ?: defaultPrice
                    val subtotal = actualPrice * reqQty
                    val profit = (actualPrice - product.purchasePrice) * reqQty

                    totalAmount += subtotal
                    totalProfit += profit
                    totalPurchaseCost += (product.purchasePrice * reqQty)
                    totalQtySum += reqQty

                    val displayName = product.productName.ifBlank {
                        if (product.photoLocalPath.isNotBlank() || product.photoUrl.isNotBlank()) "ছবির পণ্য" else "পণ্য"
                    }

                    builtItems += SaleItemEntity(
                        id = UUID.randomUUID().toString(),
                        saleId = saleId,
                        shopId = product.shopId,
                        productId = product.id,
                        companyName = product.companyName,
                        productName = displayName,
                        packageSize = product.packageSize,
                        unit = product.unit,
                        quantity = reqQty,
                        defaultSellingPrice = defaultPrice,
                        actualSalePrice = actualPrice,
                        purchasePrice = product.purchasePrice,
                        subtotal = subtotal,
                        profitAmount = profit,
                        photoUrl = product.photoUrl,
                        photoLocalPath = product.photoLocalPath,
                        createdAt = nowIso
                    )

                    val prevStock = product.quantity
                    val newStock = max(0.0, prevStock - reqQty)
                    val updatedProd = product.copy(quantity = newStock, updatedAt = nowIso)
                    productsToUpdate += updatedProd

                    movementsToInsert += StockMovementEntity(
                        id = UUID.randomUUID().toString(),
                        shopId = product.shopId,
                        productId = product.id,
                        productName = displayName,
                        companyName = product.companyName,
                        movementType = "SALE",
                        quantityChange = -reqQty,
                        previousStock = prevStock,
                        newStock = newStock,
                        unitPurchasePrice = product.purchasePrice,
                        unitSellingPrice = actualPrice,
                        totalValue = subtotal,
                        movementDate = saleDate,
                        movementTime = saleTime,
                        userId = session.userId.ifBlank { null },
                        userName = session.fullName,
                        clientRequestId = "${clientRequestId}_$index",
                        note = if (cleanName.isNotBlank()) "বিক্রয়: $cleanName ($refNo)" else "বিক্রয় ($refNo)",
                        createdAt = nowIso
                    )
                }

                if (paidAmount < -0.001 || paidAmount > totalAmount + 0.01) {
                    throw IllegalArgumentException("পরিশোধের পরিমাণ সঠিক নয়")
                }
                val finalPaid = paidAmount.coerceIn(0.0, totalAmount)
                val finalDue = max(0.0, totalAmount - finalPaid)
                val resolvedPaymentType = when {
                    finalDue <= 0.005 -> "CASH"
                    finalPaid <= 0.005 -> "DUE"
                    else -> "PARTIAL"
                }

                val finalCustomerName = cleanName.ifBlank { matchedCustomer?.name.orEmpty() }
                val finalCustomerPhone = cleanPhone.ifBlank { matchedCustomer?.phone.orEmpty() }

                val customerToPersist: CustomerEntity? = when {
                    matchedCustomer != null -> matchedCustomer.copy(
                        phone = matchedCustomer.phone.ifBlank { finalCustomerPhone },
                        totalPurchase = matchedCustomer.totalPurchase + totalAmount,
                        totalPaid = matchedCustomer.totalPaid + finalPaid,
                        totalDue = matchedCustomer.totalDue + finalDue,
                        updatedAt = nowIso
                    )
                    finalCustomerName.isNotBlank() -> CustomerEntity(
                        id = UUID.randomUUID().toString(),
                        shopId = shopIdResolved,
                        name = finalCustomerName,
                        phone = finalCustomerPhone,
                        address = "",
                        notes = "",
                        totalPurchase = totalAmount,
                        totalPaid = finalPaid,
                        totalDue = finalDue,
                        createdAt = nowIso,
                        updatedAt = nowIso
                    )
                    else -> null
                }

                val firstItem = builtItems.first()
                val headerSummaryName = if (builtItems.size == 1) {
                    firstItem.productName
                } else {
                    "${firstItem.productName} + ${builtItems.size - 1}"
                }
                val headerCompanySummary = if (builtItems.size == 1) {
                    firstItem.companyName
                } else {
                    builtItems.map { it.companyName }.filter { it.isNotBlank() }.distinct().take(2).joinToString(", ")
                }

                val saleHeader = SaleEntity(
                    id = saleId,
                    shopId = shopIdResolved,
                    sellerId = session.userId.ifBlank { "local_user" },
                    sellerName = session.fullName.ifBlank { session.role },
                    customerId = customerToPersist?.id,
                    customerName = finalCustomerName,
                    productId = firstItem.productId,
                    companyName = headerCompanySummary,
                    productName = headerSummaryName,
                    packageSize = if (builtItems.size == 1) firstItem.packageSize else "",
                    unit = if (builtItems.size == 1) firstItem.unit else "items",
                    quantity = totalQtySum,
                    defaultSellingPrice = if (builtItems.size == 1) firstItem.defaultSellingPrice else totalAmount,
                    actualSalePrice = if (builtItems.size == 1) firstItem.actualSalePrice else totalAmount,
                    purchasePrice = totalPurchaseCost,
                    totalAmount = totalAmount,
                    paidAmount = finalPaid,
                    dueAmount = finalDue,
                    profitAmount = totalProfit,
                    paymentType = resolvedPaymentType,
                    saleDate = saleDate,
                    saleTime = saleTime,
                    referenceNumber = refNo,
                    notes = notes.trim(),
                    createdAt = nowIso,
                    customerPhone = finalCustomerPhone,
                    itemCount = builtItems.size
                )

                db.saleDao().upsert(saleHeader)
                db.saleItemDao().upsertAll(builtItems)
                db.shopProductDao().upsertAll(productsToUpdate)
                db.stockMovementDao().upsertAll(movementsToInsert)
                if (customerToPersist != null) {
                    db.customerDao().upsert(customerToPersist)
                }

                savedSale = saleHeader
                savedItems = builtItems
                savedCustomer = customerToPersist
                updatedProducts = productsToUpdate
                createdMovements = movementsToInsert
            }

            // Enqueue sync AFTER transaction commits atomically
            savedCustomer?.let { cust ->
                syncManager.enqueueAndTriggerSync(
                    "CUSTOMER",
                    cust.id,
                    "UPSERT",
                    moshi.adapter(CustomerDto::class.java).toJson(cust.toDto())
                )
            }
            syncManager.enqueueAndTriggerSync(
                "SALE",
                savedSale.id,
                "UPSERT",
                moshi.adapter(SaleDto::class.java).toJson(savedSale.toDto())
            )
            savedItems.forEach { item ->
                syncManager.enqueueAndTriggerSync(
                    "SALE_ITEM",
                    item.id,
                    "UPSERT",
                    moshi.adapter(SaleItemDto::class.java).toJson(item.toDto())
                )
            }
            updatedProducts.forEach { prod ->
                syncManager.enqueueAndTriggerSync(
                    "SHOP_PRODUCT",
                    prod.id,
                    "UPSERT",
                    moshi.adapter(ShopProductDto::class.java).toJson(prod.toDto())
                )
            }
            createdMovements.forEach { mv ->
                syncManager.enqueueAndTriggerSync(
                    "STOCK_MOVEMENT",
                    mv.id,
                    "UPSERT",
                    moshi.adapter(StockMovementDto::class.java).toJson(mv.toDto())
                )
            }

            MultiProductSaleResult(savedSale, savedItems)
        }
    }

    suspend fun createSale(
        productId: String,
        quantity: Double,
        customSalePrice: Double?,
        customerId: String?,
        paymentType: String, // CASH, DUE, PARTIAL
        partialPaidAmount: Double,
        notes: String,
        clientRequestId: String = UUID.randomUUID().toString()
    ): Result<SaleEntity> {
        val product = db.shopProductDao().getProductById(productId)
            ?: return Result.failure(IllegalStateException("পণ্য পাওয়া যায়নি"))
        val unitPrice = customSalePrice ?: product.sellingPrice
        val total = max(0.0, unitPrice * quantity)
        val paid = when (paymentType.uppercase()) {
            "CASH" -> total
            "DUE" -> 0.0
            "PARTIAL" -> partialPaidAmount.coerceIn(0.0, total)
            else -> total
        }
        return createMultiProductSale(
            items = listOf(SaleLineRequest(productId, quantity, customSalePrice)),
            customerId = customerId,
            paidAmount = paid,
            notes = notes,
            clientRequestId = clientRequestId
        ).map { it.sale }
    }

    suspend fun saveCustomer(
        name: String,
        phone: String,
        address: String,
        notes: String,
        existingId: String? = null
    ): Result<CustomerEntity> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("নাম লিখুন"))
        val session = prefs.getSession()
        val nowIso = Formatters.nowIsoTimestamp()
        val existing = existingId?.let { db.customerDao().getCustomerById(it) }
        val customer = if (existing != null) {
            existing.copy(
                name = name.trim(),
                phone = phone.trim(),
                address = address.trim(),
                notes = notes.trim(),
                updatedAt = nowIso
            )
        } else {
            CustomerEntity(
                id = UUID.randomUUID().toString(),
                shopId = session.shopId,
                name = name.trim(),
                phone = phone.trim(),
                address = address.trim(),
                notes = notes.trim(),
                createdAt = nowIso,
                updatedAt = nowIso
            )
        }
        db.customerDao().upsert(customer)
        syncManager.enqueueAndTriggerSync(
            "CUSTOMER",
            customer.id,
            "UPSERT",
            moshi.adapter(CustomerDto::class.java).toJson(customer.toDto())
        )
        return Result.success(customer)
    }

    suspend fun recordCustomerDuePayment(
        customerId: String,
        amount: Double,
        note: String
    ): Result<CustomerPaymentEntity> {
        if (amount <= 0.0) return Result.failure(IllegalArgumentException("সঠিক পরিমাণ লিখুন"))
        val customer = db.customerDao().getCustomerById(customerId)
            ?: return Result.failure(IllegalStateException("কাস্টমার পাওয়া যায়নি"))

        val session = prefs.getSession()
        val nowIso = Formatters.nowIsoTimestamp()
        val payment = CustomerPaymentEntity(
            id = UUID.randomUUID().toString(),
            shopId = customer.shopId,
            customerId = customer.id,
            amount = amount,
            paymentDate = Formatters.todayDate(),
            paymentTime = Formatters.nowTime(),
            note = note.trim(),
            recordedBy = session.userId.ifBlank { null },
            recordedByName = session.fullName,
            createdAt = nowIso
        )
        db.customerDao().upsertPayment(payment)
        syncManager.enqueueAndTriggerSync(
            "CUSTOMER_PAYMENT",
            payment.id,
            "UPSERT",
            moshi.adapter(CustomerPaymentDto::class.java).toJson(payment.toDto())
        )

        val updatedCustomer = customer.copy(
            totalPaid = customer.totalPaid + amount,
            totalDue = max(0.0, customer.totalDue - amount),
            updatedAt = nowIso
        )
        db.customerDao().upsert(updatedCustomer)
        syncManager.enqueueAndTriggerSync(
            "CUSTOMER",
            updatedCustomer.id,
            "UPSERT",
            moshi.adapter(CustomerDto::class.java).toJson(updatedCustomer.toDto())
        )
        return Result.success(payment)
    }

    suspend fun addExpense(
        name: String,
        amount: Double,
        category: String,
        date: String,
        note: String
    ): Result<ExpenseEntity> {
        if (name.isBlank() || amount <= 0.0) {
            return Result.failure(IllegalArgumentException("খরচের নাম ও পরিমাণ লিখুন"))
        }
        val session = prefs.getSession()
        val expense = ExpenseEntity(
            id = UUID.randomUUID().toString(),
            shopId = session.shopId,
            name = name.trim(),
            amount = amount,
            category = category.trim().ifBlank { "সাধারণ" },
            expenseDate = date.ifBlank { Formatters.todayDate() },
            note = note.trim(),
            recordedBy = session.userId.ifBlank { null },
            createdAt = Formatters.nowIsoTimestamp()
        )
        db.expenseDao().upsert(expense)
        syncManager.enqueueAndTriggerSync(
            "EXPENSE",
            expense.id,
            "UPSERT",
            moshi.adapter(ExpenseDto::class.java).toJson(expense.toDto())
        )
        return Result.success(expense)
    }

    suspend fun setAllowNegativeStock(allowed: Boolean) {
        val session = prefs.getSession()
        prefs.updateAllowNegativeStock(allowed)
        if (session.shopId.isNotBlank()) {
            val json = moshi.adapter(ShopSettingsPatchDto::class.java)
                .toJson(ShopSettingsPatchDto(allowNegativeStock = allowed))
            syncManager.enqueueAndTriggerSync("SHOP_SETTINGS", session.shopId, "PATCH", json)
        }
    }

    suspend fun createSalesman(
        fullName: String,
        phone: String,
        password: String
    ): ApiResult<SalesmanEntity> {
        val session = prefs.getSession()
        val result = client.createSalesmanAccount(fullName, phone, password)
        return when (result) {
            is ApiResult.Success -> {
                val entity = SalesmanEntity(
                    id = result.data,
                    shopId = session.shopId,
                    fullName = fullName.trim(),
                    phone = Formatters.normalizePhone(phone),
                    role = "SALESMAN",
                    accountStatus = "ACTIVE",
                    createdAt = Formatters.nowIsoTimestamp()
                )
                db.salesmanDao().upsert(entity)
                ApiResult.Success(entity)
            }
            is ApiResult.Error -> result
        }
    }

    // ==================== MASTER CATALOG ====================

    suspend fun saveMasterCompany(name: String, existingId: String? = null, isActive: Boolean = true): Result<MasterCompanyEntity> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("কোম্পানির নাম লিখুন"))
        val entity = MasterCompanyEntity(
            id = existingId ?: UUID.randomUUID().toString(),
            name = name.trim(),
            isActive = isActive,
            updatedAt = Formatters.nowIsoTimestamp()
        )
        db.masterCatalogDao().upsertCompany(entity)
        syncManager.enqueueAndTriggerSync(
            "MASTER_COMPANY",
            entity.id,
            "UPSERT",
            moshi.adapter(MasterCompanyDto::class.java).toJson(entity.toDto())
        )
        return Result.success(entity)
    }

    suspend fun saveMasterBrand(name: String, companyName: String): Result<MasterBrandEntity> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("ব্র্যান্ডের নাম লিখুন"))
        val entity = MasterBrandEntity(
            id = UUID.randomUUID().toString(),
            companyName = companyName.trim(),
            name = name.trim(),
            isActive = true
        )
        db.masterCatalogDao().upsertBrand(entity)
        syncManager.enqueueAndTriggerSync(
            "MASTER_BRAND",
            entity.id,
            "UPSERT",
            moshi.adapter(MasterBrandDto::class.java).toJson(entity.toDto())
        )
        return Result.success(entity)
    }

    suspend fun saveMasterCategory(name: String, nameBn: String): Result<MasterCategoryEntity> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException("ক্যাটাগরির নাম লিখুন"))
        val entity = MasterCategoryEntity(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            nameBn = nameBn.trim(),
            isActive = true
        )
        db.masterCatalogDao().upsertCategory(entity)
        syncManager.enqueueAndTriggerSync(
            "MASTER_CATEGORY",
            entity.id,
            "UPSERT",
            moshi.adapter(MasterCategoryDto::class.java).toJson(entity.toDto())
        )
        return Result.success(entity)
    }

    suspend fun saveMasterProduct(product: MasterProductEntity): Result<MasterProductEntity> {
        if (product.companyName.isBlank() || product.productName.isBlank()) {
            return Result.failure(IllegalArgumentException("কোম্পানি ও পণ্যের নাম লিখুন"))
        }
        val finalProduct = product.copy(updatedAt = Formatters.nowIsoTimestamp())
        db.masterCatalogDao().upsertMasterProduct(finalProduct)
        syncManager.enqueueAndTriggerSync(
            "MASTER_PRODUCT",
            finalProduct.id,
            "UPSERT",
            moshi.adapter(MasterProductDto::class.java).toJson(finalProduct.toDto())
        )
        return Result.success(finalProduct)
    }

    companion object {
        fun resolveSaleItems(
            sale: SaleEntity,
            itemsBySaleId: Map<String, List<SaleItemEntity>>
        ): List<SaleItemEntity> {
            val explicit = itemsBySaleId[sale.id]
            if (!explicit.isNullOrEmpty()) return explicit
            return listOf(
                SaleItemEntity(
                    id = "${sale.id}_legacy",
                    saleId = sale.id,
                    shopId = sale.shopId,
                    productId = sale.productId,
                    companyName = sale.companyName,
                    productName = sale.productName,
                    packageSize = sale.packageSize,
                    unit = sale.unit,
                    quantity = sale.quantity,
                    defaultSellingPrice = sale.defaultSellingPrice,
                    actualSalePrice = sale.actualSalePrice,
                    purchasePrice = sale.purchasePrice,
                    subtotal = sale.totalAmount,
                    profitAmount = sale.profitAmount,
                    createdAt = sale.createdAt
                )
            )
        }

        fun computeReport(
            sales: List<SaleEntity>,
            movements: List<StockMovementEntity>,
            expenses: List<ExpenseEntity>,
            customers: List<CustomerEntity>,
            products: List<ShopProductEntity>,
            startDate: String,
            endDate: String,
            saleItems: List<SaleItemEntity> = emptyList(),
            payments: List<CustomerPaymentEntity> = emptyList()
        ): ReportSummary {
            val filteredSales = sales.filter {
                Formatters.resolveRecordDhakaDate(it.saleDate, it.createdAt) in startDate..endDate
            }
            val itemsBySaleId = saleItems.groupBy { it.saleId }
            val effectiveItems = filteredSales.flatMap { sale -> resolveSaleItems(sale, itemsBySaleId) }

            val filteredStockIn = movements.filter {
                it.movementType.equals("STOCK_RECEIVED", ignoreCase = true) &&
                    Formatters.resolveRecordDhakaDate(it.movementDate, it.createdAt) in startDate..endDate
            }
            val filteredExpenses = expenses.filter {
                Formatters.resolveRecordDhakaDate(it.expenseDate, it.createdAt) in startDate..endDate
            }
            val filteredPayments = payments.filter {
                Formatters.resolveRecordDhakaDate(it.paymentDate, it.createdAt) in startDate..endDate
            }

            val totalSales = filteredSales.sumOf { max(0.0, it.totalAmount) }
            val cashSales = filteredSales.filter { it.paymentType.equals("CASH", ignoreCase = true) }
                .sumOf { max(0.0, it.totalAmount) }
            val dueSales = filteredSales.sumOf { max(0.0, it.dueAmount) }
            val partialCollected = filteredSales.filter { it.paymentType.equals("PARTIAL", ignoreCase = true) }
                .sumOf { max(0.0, it.paidAmount) }
            val dueCollected = filteredPayments.sumOf { max(0.0, it.amount) }
            val totalStockIn = filteredStockIn.sumOf { mv ->
                if (mv.totalValue > 0.0) mv.totalValue else kotlin.math.abs(mv.quantityChange) * max(0.0, mv.unitPurchasePrice)
            }
            val totalProfit = filteredSales.sumOf { it.profitAmount }
            val totalExpenses = filteredExpenses.sumOf { max(0.0, it.amount) }
            val totalCustomerDue = customers.sumOf { max(0.0, it.totalDue) }
            val totalStockValue = products.sumOf { max(0.0, it.quantity) * max(0.0, it.purchasePrice) }

            val topProducts = effectiveItems.groupBy {
                val pkg = it.packageSize.takeIf { p -> p.isNotBlank() }?.let { p -> " ($p)" }.orEmpty()
                "${it.productName}$pkg"
            }.map { (name, list) ->
                BreakdownRow(
                    label = name,
                    subLabel = list.firstOrNull()?.companyName.orEmpty(),
                    quantity = list.sumOf { max(0.0, it.quantity) },
                    amount = list.sumOf { max(0.0, it.subtotal) },
                    profit = list.sumOf { it.profitAmount }
                )
            }.sortedByDescending { it.amount }

            val companySales = effectiveItems.filter { it.companyName.isNotBlank() }
                .groupBy { it.companyName }
                .map { (comp, list) ->
                    BreakdownRow(
                        label = comp,
                        quantity = list.sumOf { max(0.0, it.quantity) },
                        amount = list.sumOf { max(0.0, it.subtotal) },
                        profit = list.sumOf { it.profitAmount }
                    )
                }.sortedByDescending { it.amount }

            val salesmanSales = filteredSales.groupBy { it.sellerName.ifBlank { "Owner" } }
                .map { (seller, list) ->
                    BreakdownRow(
                        label = seller,
                        quantity = list.size.toDouble(),
                        amount = list.sumOf { max(0.0, it.totalAmount) },
                        profit = list.sumOf { it.profitAmount }
                    )
                }.sortedByDescending { it.amount }

            return ReportSummary(
                totalSales = totalSales,
                cashSales = cashSales,
                dueSales = dueSales,
                partialCollected = partialCollected,
                dueCollected = dueCollected,
                totalStockIn = totalStockIn,
                totalProfit = totalProfit,
                totalExpenses = totalExpenses,
                netProfit = totalProfit - totalExpenses,
                totalCustomerDue = totalCustomerDue,
                totalStockValue = totalStockValue,
                salesCount = filteredSales.size,
                topProducts = topProducts,
                companySales = companySales,
                salesmanSales = salesmanSales
            )
        }
    }
}
