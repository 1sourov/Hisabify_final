package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "dae_pesticide_companies",
    indices = [
        Index(value = ["name"]),
        Index(value = ["normalizedName"])
    ]
)
data class DaePesticideCompanyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val nameBn: String = "",
    val sourceUrl: String = "https://prism.dae.gov.bd/pesticide-list",
    val registeredProductCount: Int = 0,
    val isOfficiallyVerified: Boolean = true,
    val lastSyncedAt: String = "",
    val normalizedName: String = "",
    val source: String = "dae", // "dae" or "user"
    val createdAt: String = ""
) {
    val effectiveNormalizedName: String
        get() = normalizedName.ifBlank { CatalogNormalizer.normalizeCompanyName(name) }
}

@Entity(
    tableName = "dae_pesticide_products",
    indices = [
        Index(value = ["companyId"]),
        Index(value = ["companyName"]),
        Index(value = ["brandName"]),
        Index(value = ["normalizedProductName"]),
        Index(value = ["registrationNumber"]),
        Index(value = ["genericName"]),
        Index(value = ["pesticideCategory"])
    ]
)
data class DaePesticideProductEntity(
    @PrimaryKey val id: String,
    val companyId: String,
    val companyName: String,
    val brandName: String,
    val brandNameBn: String = "",
    val registrationNumber: String = "",
    val genericName: String = "",
    val formulation: String = "",
    val strength: String = "",
    val pesticideCategory: String = "",
    val cropUse: String = "",
    val packSize: String = "",
    val unit: String = "pcs",
    val sourceUrl: String = "https://prism.dae.gov.bd/pesticide-list",
    val isOfficiallyVerified: Boolean = true,
    val lastSyncedAt: String = "",
    val normalizedProductName: String = "",
    val recommendedCrops: String = "",
    val recommendedPests: String = "",
    val dosage: String = "",
    val source: String = "dae", // "dae" or "user"
    val createdAt: String = ""
) {
    val effectiveNormalizedProductName: String
        get() = normalizedProductName.ifBlank { CatalogNormalizer.normalizeProductName(brandName) }

    val bilingualDisplayName: String
        get() = CatalogNormalizer.formatBilingualName(brandName, brandNameBn)
}

@Entity(tableName = "master_companies")
data class MasterCompanyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isActive: Boolean = true,
    val updatedAt: String = ""
)

@Entity(tableName = "master_brands")
data class MasterBrandEntity(
    @PrimaryKey val id: String,
    val companyId: String? = null,
    val companyName: String = "",
    val name: String,
    val isActive: Boolean = true
)

@Entity(tableName = "master_categories")
data class MasterCategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val nameBn: String = "",
    val isActive: Boolean = true
)

@Entity(tableName = "master_products")
data class MasterProductEntity(
    @PrimaryKey val id: String,
    val companyId: String? = null,
    val companyName: String,
    val brand: String = "",
    val productName: String,
    val category: String = "",
    val activeIngredient: String = "",
    val packageSize: String = "",
    val unit: String = "pcs",
    val barcode: String = "",
    val qrCode: String = "",
    val productCode: String = "",
    val isActive: Boolean = true,
    val updatedAt: String = ""
)

@Entity(
    tableName = "shop_products",
    indices = [
        Index(value = ["shopId"]),
        Index(value = ["shopId", "isActive"])
    ]
)
data class ShopProductEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val masterProductId: String? = null,
    val companyName: String,
    val brand: String = "",
    val productName: String,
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
    val quantity: Double = 0.0,
    val minStock: Double = 5.0,
    val supplier: String = "",
    val dateReceived: String = "",
    val isActive: Boolean = true,
    val updatedAt: String = ""
)

@Entity(
    tableName = "customers",
    indices = [
        Index(value = ["shopId"])
    ]
)
data class CustomerEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val totalPurchase: Double = 0.0,
    val totalPaid: Double = 0.0,
    val totalDue: Double = 0.0,
    val createdAt: String = "",
    val updatedAt: String = ""
)

@Entity(
    tableName = "sales",
    indices = [
        Index(value = ["shopId"]),
        Index(value = ["shopId", "saleDate"]),
        Index(value = ["customerId"])
    ]
)
data class SaleEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val sellerId: String,
    val sellerName: String = "",
    val customerId: String? = null,
    val customerName: String = "",
    val productId: String,
    val companyName: String,
    val productName: String,
    val packageSize: String = "",
    val unit: String = "pcs",
    val quantity: Double,
    val defaultSellingPrice: Double,
    val actualSalePrice: Double,
    val purchasePrice: Double,
    val totalAmount: Double,
    val paidAmount: Double,
    val dueAmount: Double,
    val profitAmount: Double,
    val paymentType: String, // CASH, DUE, PARTIAL
    val saleDate: String,
    val saleTime: String,
    val referenceNumber: String = "",
    val notes: String = "",
    val createdAt: String = "",
    val customerPhone: String = "",
    val itemCount: Int = 1
)

@Entity(
    tableName = "sale_items",
    indices = [
        Index(value = ["saleId"]),
        Index(value = ["shopId"])
    ]
)
data class SaleItemEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val shopId: String,
    val productId: String,
    val companyName: String = "",
    val productName: String,
    val packageSize: String = "",
    val unit: String = "pcs",
    val quantity: Double,
    val defaultSellingPrice: Double,
    val actualSalePrice: Double,
    val purchasePrice: Double,
    val subtotal: Double,
    val profitAmount: Double,
    val photoUrl: String = "",
    val photoLocalPath: String = "",
    val createdAt: String = ""
)

@Entity(
    tableName = "customer_payments",
    indices = [
        Index(value = ["shopId"]),
        Index(value = ["shopId", "paymentDate"]),
        Index(value = ["customerId"])
    ]
)
data class CustomerPaymentEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val customerId: String,
    val amount: Double,
    val paymentDate: String,
    val paymentTime: String,
    val note: String = "",
    val recordedBy: String? = null,
    val recordedByName: String = "",
    val createdAt: String = ""
)

@Entity(
    tableName = "stock_movements",
    indices = [
        Index(value = ["shopId"]),
        Index(value = ["shopId", "movementDate"])
    ]
)
data class StockMovementEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val productId: String,
    val productName: String,
    val companyName: String,
    val movementType: String, // STOCK_RECEIVED, SALE, ADJUSTMENT, RETURN, OTHER
    val quantityChange: Double,
    val previousStock: Double,
    val newStock: Double,
    val unitPurchasePrice: Double = 0.0,
    val unitSellingPrice: Double = 0.0,
    val totalValue: Double = 0.0,
    val supplier: String = "",
    val movementDate: String,
    val movementTime: String,
    val userId: String? = null,
    val userName: String = "",
    val clientRequestId: String = "",
    val note: String = "",
    val createdAt: String = ""
)

@Entity(
    tableName = "expenses",
    indices = [
        Index(value = ["shopId"]),
        Index(value = ["shopId", "expenseDate"])
    ]
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val name: String,
    val amount: Double,
    val category: String = "",
    val expenseDate: String,
    val note: String = "",
    val recordedBy: String? = null,
    val createdAt: String = ""
)

@Entity(tableName = "salesmen")
data class SalesmanEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val fullName: String,
    val phone: String,
    val role: String,
    val accountStatus: String,
    val createdAt: String = ""
)

@Entity(tableName = "retailer_shops")
data class RetailerShopEntity(
    @PrimaryKey val id: String,
    val name: String,
    val ownerId: String? = null,
    val ownerName: String = "",
    val phone: String = "",
    val address: String = "",
    val accountStatus: String = "PENDING",
    val subscriptionStart: String? = null,
    val subscriptionEnd: String? = null,
    val allowNegativeStock: Boolean = false,
    val createdAt: String = ""
)

@Entity(tableName = "sync_operations")
data class SyncOperationEntity(
    @PrimaryKey val id: String,
    val entityType: String, // SHOP_PRODUCT, CUSTOMER, SALE, CUSTOMER_PAYMENT, STOCK_MOVEMENT, EXPENSE, SHOP_SETTINGS, MASTER_COMPANY, MASTER_PRODUCT
    val recordId: String,
    val operationType: String, // UPSERT, UPDATE, DELETE
    val payloadJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val retryCount: Int = 0,
    val lastError: String? = null
)
