package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DaePesticideDao {
    @Query(
        """
        SELECT * FROM dae_pesticide_companies
        WHERE (
            :query = ''
            OR name LIKE '%' || :query || '%'
            OR nameBn LIKE '%' || :query || '%'
            OR normalizedName LIKE '%' || LOWER(:query) || '%'
        )
        ORDER BY name ASC
        LIMIT :limit
        """
    )
    fun observeCompanies(query: String, limit: Int): Flow<List<DaePesticideCompanyEntity>>

    @Query("SELECT * FROM dae_pesticide_companies ORDER BY name ASC")
    fun observeAllCompanies(): Flow<List<DaePesticideCompanyEntity>>

    @Query("SELECT * FROM dae_pesticide_companies")
    suspend fun getAllCompaniesOnce(): List<DaePesticideCompanyEntity>

    @Query("SELECT * FROM dae_pesticide_companies WHERE id = :id LIMIT 1")
    suspend fun getCompanyById(id: String): DaePesticideCompanyEntity?

    @Query("SELECT * FROM dae_pesticide_companies WHERE normalizedName = :normalized LIMIT 1")
    suspend fun findCompanyByNormalizedName(normalized: String): DaePesticideCompanyEntity?

    @Query("SELECT COUNT(*) FROM dae_pesticide_companies")
    fun observeCompanyCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM dae_pesticide_products")
    fun observeProductCount(): Flow<Int>

    @Query(
        """
        SELECT * FROM dae_pesticide_products
        WHERE (companyId = :companyId OR (:companyId = '' AND LOWER(companyName) = LOWER(:companyName)))
          AND (
            :query = ''
            OR brandName LIKE '%' || :query || '%'
            OR brandNameBn LIKE '%' || :query || '%'
            OR normalizedProductName LIKE '%' || LOWER(:query) || '%'
            OR registrationNumber LIKE '%' || :query || '%'
            OR genericName LIKE '%' || :query || '%'
            OR formulation LIKE '%' || :query || '%'
            OR strength LIKE '%' || :query || '%'
            OR pesticideCategory LIKE '%' || :query || '%'
            OR cropUse LIKE '%' || :query || '%'
            OR recommendedCrops LIKE '%' || :query || '%'
            OR recommendedPests LIKE '%' || :query || '%'
          )
        ORDER BY isOfficiallyVerified DESC, brandName ASC
        LIMIT :limit
        """
    )
    fun observeProductsByCompany(
        companyId: String,
        companyName: String,
        query: String,
        limit: Int
    ): Flow<List<DaePesticideProductEntity>>

    @Query(
        """
        SELECT * FROM dae_pesticide_products
        WHERE (companyId = :companyId OR (:companyId = '' AND LOWER(companyName) = LOWER(:companyName)))
        ORDER BY isOfficiallyVerified DESC, brandName ASC
        """
    )
    fun observeAllProductsForCompany(
        companyId: String,
        companyName: String
    ): Flow<List<DaePesticideProductEntity>>

    @Query(
        """
        SELECT * FROM dae_pesticide_products
        WHERE :query = ''
           OR brandName LIKE '%' || :query || '%'
           OR brandNameBn LIKE '%' || :query || '%'
           OR normalizedProductName LIKE '%' || LOWER(:query) || '%'
           OR companyName LIKE '%' || :query || '%'
           OR registrationNumber LIKE '%' || :query || '%'
           OR genericName LIKE '%' || :query || '%'
           OR formulation LIKE '%' || :query || '%'
           OR strength LIKE '%' || :query || '%'
           OR pesticideCategory LIKE '%' || :query || '%'
           OR cropUse LIKE '%' || :query || '%'
           OR recommendedCrops LIKE '%' || :query || '%'
           OR recommendedPests LIKE '%' || :query || '%'
        ORDER BY isOfficiallyVerified DESC, brandName ASC
        LIMIT :limit
        """
    )
    fun searchAllProducts(query: String, limit: Int): Flow<List<DaePesticideProductEntity>>

    @Query("SELECT * FROM dae_pesticide_products")
    suspend fun getAllProductsOnce(): List<DaePesticideProductEntity>

    @Query(
        """
        SELECT * FROM dae_pesticide_products
        WHERE companyId = :companyId OR (:companyId = '' AND LOWER(companyName) = LOWER(:companyName))
        ORDER BY isOfficiallyVerified DESC, brandName ASC
        """
    )
    suspend fun getProductsByCompanyOnce(companyId: String, companyName: String): List<DaePesticideProductEntity>

    @Query(
        """
        SELECT * FROM dae_pesticide_products
        WHERE companyId = :companyId AND normalizedProductName = :normalizedProductName
        LIMIT 1
        """
    )
    suspend fun findProductByCompanyAndNormalizedName(
        companyId: String,
        normalizedProductName: String
    ): DaePesticideProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompanies(items: List<DaePesticideCompanyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompany(item: DaePesticideCompanyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProducts(items: List<DaePesticideProductEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(item: DaePesticideProductEntity)

    @Query("SELECT COUNT(*) FROM dae_pesticide_companies")
    suspend fun countCompaniesOnce(): Int

    @Query("SELECT COUNT(*) FROM dae_pesticide_products")
    suspend fun countProductsOnce(): Int

    @Query("SELECT COUNT(*) FROM dae_pesticide_companies WHERE isOfficiallyVerified = 1")
    suspend fun countOfficialCompaniesOnce(): Int

    @Query("SELECT COUNT(*) FROM dae_pesticide_products WHERE isOfficiallyVerified = 1")
    suspend fun countOfficialProductsOnce(): Int

    @Query("SELECT COUNT(*) FROM dae_pesticide_products WHERE companyId = :companyId")
    suspend fun countProductsForCompanyOnce(companyId: String): Int

    @Query("UPDATE dae_pesticide_companies SET registeredProductCount = :count WHERE id = :companyId")
    suspend fun updateCompanyProductCount(companyId: String, count: Int)

    @Query(
        """
        SELECT * FROM dae_pesticide_products
        WHERE LOWER(REPLACE(REPLACE(registrationNumber, ' ', ''), '-', '')) = LOWER(REPLACE(REPLACE(:regNo, ' ', ''), '-', ''))
        LIMIT 1
        """
    )
    suspend fun findByRegistrationNumber(regNo: String): DaePesticideProductEntity?

    @Query(
        """
        SELECT * FROM dae_pesticide_products
        WHERE (LOWER(brandName) = LOWER(:brandName) OR brandNameBn = :brandName OR normalizedProductName = LOWER(:brandName))
          AND (:companyName = '' OR LOWER(companyName) = LOWER(:companyName))
        LIMIT 1
        """
    )
    suspend fun findByBrandAndCompany(brandName: String, companyName: String): DaePesticideProductEntity?
}

@Dao
interface MasterCatalogDao {
    @Query("SELECT * FROM master_companies WHERE isActive = 1 ORDER BY name ASC")
    fun observeActiveCompanies(): Flow<List<MasterCompanyEntity>>

    @Query("SELECT * FROM master_companies ORDER BY name ASC")
    fun observeAllCompanies(): Flow<List<MasterCompanyEntity>>

    @Query("SELECT * FROM master_brands WHERE isActive = 1 ORDER BY name ASC")
    fun observeBrands(): Flow<List<MasterBrandEntity>>

    @Query("SELECT * FROM master_categories WHERE isActive = 1 ORDER BY name ASC")
    fun observeCategories(): Flow<List<MasterCategoryEntity>>

    @Query("SELECT * FROM master_products WHERE isActive = 1 ORDER BY productName ASC")
    fun observeActiveMasterProducts(): Flow<List<MasterProductEntity>>

    @Query("SELECT * FROM master_products ORDER BY productName ASC")
    fun observeAllMasterProducts(): Flow<List<MasterProductEntity>>

    @Query("SELECT * FROM master_products WHERE isActive = 1")
    suspend fun getActiveMasterProductsOnce(): List<MasterProductEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompanies(items: List<MasterCompanyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompany(item: MasterCompanyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBrands(items: List<MasterBrandEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBrand(item: MasterBrandEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(items: List<MasterCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(item: MasterCategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMasterProducts(items: List<MasterProductEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMasterProduct(item: MasterProductEntity)

    @Query("SELECT * FROM master_products WHERE isActive = 1 AND LOWER(barcode) = LOWER(:barcode) AND barcode != '' LIMIT 1")
    suspend fun findByBarcode(barcode: String): MasterProductEntity?

    @Query("SELECT * FROM master_products WHERE isActive = 1 AND LOWER(qrCode) = LOWER(:qrCode) AND qrCode != '' LIMIT 1")
    suspend fun findByQrCode(qrCode: String): MasterProductEntity?

    @Query("SELECT * FROM master_products WHERE isActive = 1 AND LOWER(productCode) = LOWER(:productCode) AND productCode != '' LIMIT 1")
    suspend fun findByProductCode(productCode: String): MasterProductEntity?

    @Query(
        """
        SELECT * FROM master_products
        WHERE isActive = 1
          AND LOWER(companyName) = LOWER(:companyName)
          AND LOWER(productName) = LOWER(:productName)
          AND (:packageSize = '' OR LOWER(packageSize) = LOWER(:packageSize))
        LIMIT 1
        """
    )
    suspend fun findMatchingMasterProduct(
        companyName: String,
        productName: String,
        packageSize: String
    ): MasterProductEntity?
}

@Dao
interface ShopProductDao {
    @Query("SELECT * FROM shop_products WHERE shopId = :shopId AND isActive = 1 ORDER BY companyName ASC, productName ASC")
    fun observeShopProducts(shopId: String): Flow<List<ShopProductEntity>>

    @Query("SELECT * FROM shop_products WHERE shopId = :shopId AND isActive = 1")
    suspend fun getShopProductsOnce(shopId: String): List<ShopProductEntity>

    @Query("SELECT * FROM shop_products WHERE id = :productId LIMIT 1")
    fun observeProductById(productId: String): Flow<ShopProductEntity?>

    @Query("SELECT * FROM shop_products WHERE id = :productId LIMIT 1")
    suspend fun getProductById(productId: String): ShopProductEntity?

    @Query("SELECT * FROM shop_products WHERE shopId = :shopId AND isActive = 1 AND quantity <= minStock ORDER BY quantity ASC")
    fun observeLowStockProducts(shopId: String): Flow<List<ShopProductEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ShopProductEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ShopProductEntity)

    @Query(
        """
        SELECT * FROM shop_products
        WHERE shopId = :shopId AND isActive = 1
          AND LOWER(companyName) = LOWER(:companyName)
          AND LOWER(productName) = LOWER(:productName)
          AND LOWER(packageSize) = LOWER(:packageSize)
        LIMIT 1
        """
    )
    suspend fun findMatchingProduct(
        shopId: String,
        companyName: String,
        productName: String,
        packageSize: String
    ): ShopProductEntity?

    @Query(
        """
        SELECT * FROM shop_products
        WHERE shopId = :shopId AND isActive = 1
          AND barcode != '' AND LOWER(barcode) = LOWER(:barcode)
        LIMIT 1
        """
    )
    suspend fun findByBarcode(shopId: String, barcode: String): ShopProductEntity?

    @Query(
        """
        SELECT * FROM shop_products
        WHERE shopId = :shopId AND isActive = 1
          AND qrCode != '' AND LOWER(qrCode) = LOWER(:qrCode)
        LIMIT 1
        """
    )
    suspend fun findByQrCode(shopId: String, qrCode: String): ShopProductEntity?

    @Query(
        """
        SELECT * FROM shop_products
        WHERE shopId = :shopId AND isActive = 1
          AND productCode != '' AND LOWER(productCode) = LOWER(:productCode)
        LIMIT 1
        """
    )
    suspend fun findByProductCode(shopId: String, productCode: String): ShopProductEntity?

    @Query(
        """
        SELECT * FROM shop_products
        WHERE shopId = :shopId AND isActive = 1
          AND registrationNumber != ''
          AND LOWER(REPLACE(REPLACE(registrationNumber, ' ', ''), '-', '')) = LOWER(REPLACE(REPLACE(:regNo, ' ', ''), '-', ''))
        LIMIT 1
        """
    )
    suspend fun findByRegistrationNumber(shopId: String, regNo: String): ShopProductEntity?

    @Query("UPDATE shop_products SET quantity = :newQty, updatedAt = :updatedAt WHERE id = :productId")
    suspend fun updateQuantity(productId: String, newQty: Double, updatedAt: String)
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE shopId = :shopId ORDER BY name ASC")
    fun observeCustomers(shopId: String): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE shopId = :shopId AND totalDue > 0 ORDER BY totalDue DESC")
    fun observeCustomersWithDue(shopId: String): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    fun observeCustomerById(customerId: String): Flow<CustomerEntity?>

    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    suspend fun getCustomerById(customerId: String): CustomerEntity?

    @Query("SELECT * FROM customers WHERE shopId = :shopId")
    suspend fun getCustomersOnce(shopId: String): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CustomerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CustomerEntity)

    @Query("SELECT * FROM customer_payments WHERE shopId = :shopId ORDER BY createdAt DESC")
    fun observeAllPayments(shopId: String): Flow<List<CustomerPaymentEntity>>

    @Query("SELECT * FROM customer_payments WHERE customerId = :customerId ORDER BY createdAt DESC")
    fun observeCustomerPayments(customerId: String): Flow<List<CustomerPaymentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayments(items: List<CustomerPaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayment(item: CustomerPaymentEntity)
}

@Dao
interface SaleDao {
    @Query("SELECT * FROM sales WHERE shopId = :shopId ORDER BY createdAt DESC")
    fun observeAllSales(shopId: String): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales WHERE shopId = :shopId AND saleDate = :date ORDER BY createdAt DESC")
    fun observeSalesByDate(shopId: String, date: String): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales WHERE customerId = :customerId ORDER BY createdAt DESC")
    fun observeSalesByCustomer(customerId: String): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales WHERE id = :saleId LIMIT 1")
    fun observeSaleById(saleId: String): Flow<SaleEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<SaleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SaleEntity)
}

@Dao
interface SaleItemDao {
    @Query("SELECT * FROM sale_items WHERE shopId = :shopId ORDER BY createdAt DESC")
    fun observeAllSaleItems(shopId: String): Flow<List<SaleItemEntity>>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId ORDER BY createdAt ASC")
    fun observeItemsForSale(saleId: String): Flow<List<SaleItemEntity>>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId ORDER BY createdAt ASC")
    suspend fun getItemsForSaleOnce(saleId: String): List<SaleItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<SaleItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SaleItemEntity)
}

@Dao
interface StockMovementDao {
    @Query("SELECT * FROM stock_movements WHERE shopId = :shopId ORDER BY createdAt DESC")
    fun observeMovements(shopId: String): Flow<List<StockMovementEntity>>

    @Query("SELECT * FROM stock_movements WHERE shopId = :shopId AND movementDate = :date AND movementType = 'STOCK_RECEIVED' ORDER BY createdAt DESC")
    fun observeTodayStockIn(shopId: String, date: String): Flow<List<StockMovementEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<StockMovementEntity>)

    @Query("SELECT * FROM stock_movements WHERE clientRequestId = :requestId LIMIT 1")
    suspend fun findByClientRequestId(requestId: String): StockMovementEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: StockMovementEntity)
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE shopId = :shopId ORDER BY expenseDate DESC, createdAt DESC")
    fun observeExpenses(shopId: String): Flow<List<ExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ExpenseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ExpenseEntity)
}

@Dao
interface SalesmanDao {
    @Query("SELECT * FROM salesmen WHERE shopId = :shopId ORDER BY fullName ASC")
    fun observeSalesmen(shopId: String): Flow<List<SalesmanEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<SalesmanEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SalesmanEntity)
}

@Dao
interface AdminShopDao {
    @Query("SELECT * FROM retailer_shops ORDER BY createdAt DESC")
    fun observeAllShops(): Flow<List<RetailerShopEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<RetailerShopEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: RetailerShopEntity)
}

@Dao
interface SyncQueueDao {
    @Query("SELECT * FROM sync_operations ORDER BY createdAt ASC")
    suspend fun getAllPending(): List<SyncOperationEntity>

    @Query("SELECT COUNT(*) FROM sync_operations")
    fun observePendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(op: SyncOperationEntity)

    @Query("DELETE FROM sync_operations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE sync_operations SET retryCount = retryCount + 1, lastError = :error WHERE id = :id")
    suspend fun markRetry(id: String, error: String)

    @Query("DELETE FROM sync_operations")
    suspend fun clearAll()
}
