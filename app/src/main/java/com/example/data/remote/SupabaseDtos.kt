package com.example.data.remote

import com.example.data.local.*
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AuthSignUpRequest(
    val email: String,
    val password: String,
    val data: Map<String, String>
)

@JsonClass(generateAdapter = true)
data class AuthSignInRequest(
    val email: String,
    val password: String
)

@JsonClass(generateAdapter = true)
data class AuthRefreshRequest(
    @Json(name = "refresh_token") val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class AuthIdentityDto(
    val id: String? = null
)

@JsonClass(generateAdapter = true)
data class AuthUserDto(
    val id: String = "",
    val email: String? = null,
    val identities: List<AuthIdentityDto>? = null,
    @Json(name = "user_metadata") val userMetadata: Map<String, Any?>? = null
)

@JsonClass(generateAdapter = true)
data class AuthSessionResponse(
    @Json(name = "access_token") val accessToken: String? = null,
    @Json(name = "refresh_token") val refreshToken: String? = null,
    @Json(name = "expires_in") val expiresIn: Long? = null,
    val user: AuthUserDto? = null,
    val error: String? = null,
    @Json(name = "error_description") val errorDescription: String? = null,
    val msg: String? = null
)

@JsonClass(generateAdapter = true)
data class ProfileDto(
    val id: String,
    @Json(name = "full_name") val fullName: String = "",
    val phone: String = "",
    val email: String? = null,
    val role: String = "OWNER",
    @Json(name = "shop_id") val shopId: String? = null,
    @Json(name = "account_status") val accountStatus: String = "PENDING",
    @Json(name = "subscription_status") val subscriptionStatus: String = "pending",
    @Json(name = "rejection_reason") val rejectionReason: String = "",
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class MySubscriptionStatusDto(
    @Json(name = "user_id") val userId: String = "",
    @Json(name = "full_name") val fullName: String = "",
    val phone: String = "",
    val email: String? = null,
    val role: String = "OWNER",
    @Json(name = "shop_id") val shopId: String? = null,
    @Json(name = "shop_name") val shopName: String = "",
    @Json(name = "allow_negative_stock") val allowNegativeStock: Boolean = false,
    @Json(name = "subscription_status") val subscriptionStatus: String = "pending",
    @Json(name = "account_status") val accountStatus: String = "PENDING",
    @Json(name = "plan_name") val planName: String = "ANNUAL_1000",
    val amount: Double = 1000.0,
    @Json(name = "duration_days") val durationDays: Int = 365,
    @Json(name = "start_date") val startDate: String? = null,
    @Json(name = "expiry_date") val expiryDate: String? = null,
    @Json(name = "last_renewal_date") val lastRenewalDate: String? = null,
    @Json(name = "remaining_days") val remainingDays: Int = 0,
    @Json(name = "progress_percent") val progressPercent: Double = 0.0,
    @Json(name = "rejection_reason") val rejectionReason: String = "",
    @Json(name = "is_admin") val isAdmin: Boolean = false,
    val error: String? = null
)

@JsonClass(generateAdapter = true)
data class AdminExistsDto(
    val exists: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AdminVerifyAccessDto(
    @Json(name = "is_admin") val isAdmin: Boolean = false,
    @Json(name = "user_id") val userId: String? = "",
    val email: String? = "",
    @Json(name = "full_name") val fullName: String? = "",
    val role: String? = "ADMIN"
)

@JsonClass(generateAdapter = true)
data class AdminAccountDto(
    @Json(name = "user_id") val userId: String,
    @Json(name = "full_name") val fullName: String = "",
    val email: String? = null,
    val phone: String = "",
    val role: String = "OWNER",
    @Json(name = "shop_id") val shopId: String? = null,
    @Json(name = "shop_name") val shopName: String = "",
    val address: String = "",
    @Json(name = "subscription_status") val subscriptionStatus: String = "pending",
    @Json(name = "account_status") val accountStatus: String = "PENDING",
    @Json(name = "plan_name") val planName: String = "ANNUAL_1000",
    val amount: Double = 1000.0,
    @Json(name = "duration_days") val durationDays: Int = 365,
    @Json(name = "start_date") val startDate: String? = null,
    @Json(name = "expiry_date") val expiryDate: String? = null,
    @Json(name = "last_renewal_date") val lastRenewalDate: String? = null,
    @Json(name = "remaining_days") val remainingDays: Int = 0,
    @Json(name = "progress_percent") val progressPercent: Double = 0.0,
    val notes: String = "",
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class SubscriptionHistoryDto(
    val id: String,
    @Json(name = "user_id") val userId: String,
    @Json(name = "subscription_id") val subscriptionId: String? = null,
    @Json(name = "action_type") val actionType: String,
    val amount: Double = 0.0,
    @Json(name = "duration_days") val durationDays: Int = 0,
    @Json(name = "start_date") val startDate: String? = null,
    @Json(name = "expiry_date") val expiryDate: String? = null,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "admin_id") val adminId: String? = null,
    val notes: String = ""
)

@JsonClass(generateAdapter = true)
data class AdminActionRequestDto(
    @Json(name = "p_user_id") val userId: String,
    @Json(name = "p_notes") val notes: String = ""
)

@JsonClass(generateAdapter = true)
data class ShopDto(
    val id: String,
    val name: String = "",
    @Json(name = "owner_id") val ownerId: String? = null,
    val phone: String? = null,
    val address: String? = null,
    @Json(name = "account_status") val accountStatus: String = "PENDING",
    @Json(name = "subscription_plan") val subscriptionPlan: String? = null,
    @Json(name = "subscription_fee") val subscriptionFee: Double? = null,
    @Json(name = "subscription_start") val subscriptionStart: String? = null,
    @Json(name = "subscription_end") val subscriptionEnd: String? = null,
    @Json(name = "allow_negative_stock") val allowNegativeStock: Boolean = false,
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class MasterCompanyDto(
    val id: String,
    val name: String,
    @Json(name = "is_active") val isActive: Boolean = true,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class MasterBrandDto(
    val id: String,
    @Json(name = "company_id") val companyId: String? = null,
    @Json(name = "company_name") val companyName: String = "",
    val name: String,
    @Json(name = "is_active") val isActive: Boolean = true
)

@JsonClass(generateAdapter = true)
data class MasterCategoryDto(
    val id: String,
    val name: String,
    @Json(name = "name_bn") val nameBn: String = "",
    @Json(name = "is_active") val isActive: Boolean = true
)

@JsonClass(generateAdapter = true)
data class MasterProductDto(
    val id: String,
    @Json(name = "company_id") val companyId: String? = null,
    @Json(name = "company_name") val companyName: String,
    val brand: String = "",
    @Json(name = "product_name") val productName: String,
    val category: String = "",
    @Json(name = "active_ingredient") val activeIngredient: String = "",
    @Json(name = "package_size") val packageSize: String = "",
    val unit: String = "pcs",
    val barcode: String = "",
    @Json(name = "qr_code") val qrCode: String = "",
    @Json(name = "product_code") val productCode: String = "",
    @Json(name = "is_active") val isActive: Boolean = true,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class DaePesticideCompanyDto(
    val id: String,
    val name: String,
    @Json(name = "name_bn") val nameBn: String = "",
    @Json(name = "source_url") val sourceUrl: String = "https://prism.dae.gov.bd/pesticide-list",
    @Json(name = "registered_product_count") val registeredProductCount: Int = 0,
    @Json(name = "is_officially_verified") val isOfficiallyVerified: Boolean = true,
    @Json(name = "last_synced_at") val lastSyncedAt: String? = null,
    @Json(name = "normalized_name") val normalizedName: String = "",
    val source: String = "dae",
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class DaePesticideProductDto(
    val id: String,
    @Json(name = "company_id") val companyId: String,
    @Json(name = "company_name") val companyName: String,
    @Json(name = "brand_name") val brandName: String,
    @Json(name = "brand_name_bn") val brandNameBn: String = "",
    @Json(name = "registration_number") val registrationNumber: String = "",
    @Json(name = "generic_name") val genericName: String = "",
    val formulation: String = "",
    val strength: String = "",
    @Json(name = "pesticide_category") val pesticideCategory: String = "",
    @Json(name = "crop_use") val cropUse: String = "",
    @Json(name = "pack_size") val packSize: String = "",
    val unit: String = "pcs",
    @Json(name = "source_url") val sourceUrl: String = "https://prism.dae.gov.bd/pesticide-list",
    @Json(name = "is_officially_verified") val isOfficiallyVerified: Boolean = true,
    @Json(name = "last_synced_at") val lastSyncedAt: String? = null,
    @Json(name = "normalized_product_name") val normalizedProductName: String = "",
    @Json(name = "recommended_crops") val recommendedCrops: String = "",
    @Json(name = "recommended_pests") val recommendedPests: String = "",
    val dosage: String = "",
    val source: String = "dae",
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class ShopProductDto(
    val id: String,
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "master_product_id") val masterProductId: String? = null,
    @Json(name = "company_name") val companyName: String,
    val brand: String = "",
    @Json(name = "product_name") val productName: String,
    val category: String = "",
    @Json(name = "active_ingredient") val activeIngredient: String = "",
    @Json(name = "package_size") val packageSize: String = "",
    val unit: String = "pcs",
    val barcode: String = "",
    @Json(name = "qr_code") val qrCode: String = "",
    @Json(name = "product_code") val productCode: String = "",
    @Json(name = "registration_number") val registrationNumber: String = "",
    val formulation: String = "",
    val strength: String = "",
    @Json(name = "crop_use") val cropUse: String = "",
    @Json(name = "recommended_crops") val recommendedCrops: String = "",
    @Json(name = "recommended_pests") val recommendedPests: String = "",
    val dosage: String = "",
    val description: String = "",
    @Json(name = "is_officially_verified") val isOfficiallyVerified: Boolean = false,
    @Json(name = "photo_url") val photoUrl: String = "",
    @Json(name = "photo_signature") val photoSignature: String = "",
    @Json(name = "purchase_price") val purchasePrice: Double = 0.0,
    @Json(name = "selling_price") val sellingPrice: Double = 0.0,
    val quantity: Double = 0.0,
    @Json(name = "min_stock") val minStock: Double = 5.0,
    val supplier: String = "",
    @Json(name = "date_received") val dateReceived: String = "",
    @Json(name = "is_active") val isActive: Boolean = true,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class CustomerDto(
    val id: String,
    @Json(name = "shop_id") val shopId: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    @Json(name = "total_purchase") val totalPurchase: Double = 0.0,
    @Json(name = "total_paid") val totalPaid: Double = 0.0,
    @Json(name = "total_due") val totalDue: Double = 0.0,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
)

@JsonClass(generateAdapter = true)
data class SaleDto(
    val id: String,
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "seller_id") val sellerId: String,
    @Json(name = "seller_name") val sellerName: String = "",
    @Json(name = "customer_id") val customerId: String? = null,
    @Json(name = "customer_name") val customerName: String = "",
    @Json(name = "product_id") val productId: String,
    @Json(name = "company_name") val companyName: String,
    @Json(name = "product_name") val productName: String,
    @Json(name = "package_size") val packageSize: String = "",
    val unit: String = "pcs",
    val quantity: Double,
    @Json(name = "default_selling_price") val defaultSellingPrice: Double,
    @Json(name = "actual_sale_price") val actualSalePrice: Double,
    @Json(name = "purchase_price") val purchasePrice: Double,
    @Json(name = "total_amount") val totalAmount: Double,
    @Json(name = "paid_amount") val paidAmount: Double,
    @Json(name = "due_amount") val dueAmount: Double,
    @Json(name = "profit_amount") val profitAmount: Double,
    @Json(name = "payment_type") val paymentType: String,
    @Json(name = "sale_date") val saleDate: String,
    @Json(name = "sale_time") val saleTime: String,
    @Json(name = "reference_number") val referenceNumber: String = "",
    val notes: String = "",
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "customer_phone") val customerPhone: String = "",
    @Json(name = "item_count") val itemCount: Int = 1
)

@JsonClass(generateAdapter = true)
data class SaleItemDto(
    val id: String,
    @Json(name = "sale_id") val saleId: String,
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "product_id") val productId: String,
    @Json(name = "company_name") val companyName: String = "",
    @Json(name = "product_name") val productName: String,
    @Json(name = "package_size") val packageSize: String = "",
    val unit: String = "pcs",
    val quantity: Double,
    @Json(name = "default_selling_price") val defaultSellingPrice: Double,
    @Json(name = "actual_sale_price") val actualSalePrice: Double,
    @Json(name = "purchase_price") val purchasePrice: Double,
    val subtotal: Double,
    @Json(name = "profit_amount") val profitAmount: Double,
    @Json(name = "photo_url") val photoUrl: String = "",
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class CustomerPaymentDto(
    val id: String,
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "customer_id") val customerId: String,
    val amount: Double,
    @Json(name = "payment_date") val paymentDate: String,
    @Json(name = "payment_time") val paymentTime: String,
    val note: String = "",
    @Json(name = "recorded_by") val recordedBy: String? = null,
    @Json(name = "recorded_by_name") val recordedByName: String = "",
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class StockMovementDto(
    val id: String,
    @Json(name = "shop_id") val shopId: String,
    @Json(name = "product_id") val productId: String,
    @Json(name = "product_name") val productName: String,
    @Json(name = "company_name") val companyName: String,
    @Json(name = "movement_type") val movementType: String,
    @Json(name = "quantity_change") val quantityChange: Double,
    @Json(name = "previous_stock") val previousStock: Double,
    @Json(name = "new_stock") val newStock: Double,
    @Json(name = "unit_purchase_price") val unitPurchasePrice: Double = 0.0,
    @Json(name = "unit_selling_price") val unitSellingPrice: Double = 0.0,
    @Json(name = "total_value") val totalValue: Double = 0.0,
    val supplier: String = "",
    @Json(name = "movement_date") val movementDate: String,
    @Json(name = "movement_time") val movementTime: String,
    @Json(name = "user_id") val userId: String? = null,
    @Json(name = "user_name") val userName: String = "",
    @Json(name = "client_request_id") val clientRequestId: String = "",
    val note: String = "",
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class ExpenseDto(
    val id: String,
    @Json(name = "shop_id") val shopId: String,
    val name: String,
    val amount: Double,
    val category: String = "",
    @Json(name = "expense_date") val expenseDate: String,
    val note: String = "",
    @Json(name = "recorded_by") val recordedBy: String? = null,
    @Json(name = "created_at") val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class ShopStatusPatchDto(
    @Json(name = "account_status") val accountStatus: String,
    @Json(name = "subscription_start") val subscriptionStart: String? = null,
    @Json(name = "subscription_end") val subscriptionEnd: String? = null
)

@JsonClass(generateAdapter = true)
data class ProfileStatusPatchDto(
    @Json(name = "account_status") val accountStatus: String
)

@JsonClass(generateAdapter = true)
data class ShopSettingsPatchDto(
    @Json(name = "allow_negative_stock") val allowNegativeStock: Boolean
)

// Mappers
fun MasterCompanyDto.toEntity() = MasterCompanyEntity(id, name, isActive, updatedAt.orEmpty())
fun MasterCompanyEntity.toDto() = MasterCompanyDto(id, name, isActive, updatedAt.ifBlank { null })

fun MasterBrandDto.toEntity() = MasterBrandEntity(id, companyId, companyName, name, isActive)
fun MasterBrandEntity.toDto() = MasterBrandDto(id, companyId, companyName, name, isActive)

fun MasterCategoryDto.toEntity() = MasterCategoryEntity(id, name, nameBn, isActive)
fun MasterCategoryEntity.toDto() = MasterCategoryDto(id, name, nameBn, isActive)

fun MasterProductDto.toEntity() = MasterProductEntity(
    id, companyId, companyName, brand, productName, category, activeIngredient,
    packageSize, unit, barcode, qrCode, productCode, isActive, updatedAt.orEmpty()
)
fun MasterProductEntity.toDto() = MasterProductDto(
    id, companyId, companyName, brand, productName, category, activeIngredient,
    packageSize, unit, barcode, qrCode, productCode, isActive, updatedAt.ifBlank { null }
)

fun DaePesticideCompanyDto.toEntity() = DaePesticideCompanyEntity(
    id = id,
    name = name,
    nameBn = nameBn,
    sourceUrl = sourceUrl,
    registeredProductCount = registeredProductCount,
    isOfficiallyVerified = isOfficiallyVerified,
    lastSyncedAt = lastSyncedAt.orEmpty(),
    normalizedName = normalizedName.ifBlank { CatalogNormalizer.normalizeCompanyName(name) },
    source = source.ifBlank { if (isOfficiallyVerified) "dae" else "user" },
    createdAt = createdAt.orEmpty()
)

fun DaePesticideCompanyEntity.toDto() = DaePesticideCompanyDto(
    id = id,
    name = name,
    nameBn = nameBn,
    sourceUrl = sourceUrl,
    registeredProductCount = registeredProductCount,
    isOfficiallyVerified = isOfficiallyVerified,
    lastSyncedAt = lastSyncedAt.ifBlank { null },
    normalizedName = effectiveNormalizedName,
    source = source.ifBlank { if (isOfficiallyVerified) "dae" else "user" },
    createdAt = createdAt.ifBlank { null }
)

fun DaePesticideProductDto.toEntity() = DaePesticideProductEntity(
    id = id,
    companyId = companyId,
    companyName = companyName,
    brandName = brandName,
    brandNameBn = brandNameBn,
    registrationNumber = registrationNumber,
    genericName = genericName,
    formulation = formulation,
    strength = strength,
    pesticideCategory = pesticideCategory,
    cropUse = cropUse.ifBlank { recommendedCrops },
    packSize = packSize,
    unit = unit,
    sourceUrl = sourceUrl,
    isOfficiallyVerified = isOfficiallyVerified,
    lastSyncedAt = lastSyncedAt.orEmpty(),
    normalizedProductName = normalizedProductName.ifBlank { CatalogNormalizer.normalizeProductName(brandName) },
    recommendedCrops = recommendedCrops.ifBlank { cropUse },
    recommendedPests = recommendedPests,
    dosage = dosage,
    source = source.ifBlank { if (isOfficiallyVerified) "dae" else "user" },
    createdAt = createdAt.orEmpty()
)

fun DaePesticideProductEntity.toDto() = DaePesticideProductDto(
    id = id,
    companyId = companyId,
    companyName = companyName,
    brandName = brandName,
    brandNameBn = brandNameBn,
    registrationNumber = registrationNumber,
    genericName = genericName,
    formulation = formulation,
    strength = strength,
    pesticideCategory = pesticideCategory,
    cropUse = cropUse,
    packSize = packSize,
    unit = unit,
    sourceUrl = sourceUrl,
    isOfficiallyVerified = isOfficiallyVerified,
    lastSyncedAt = lastSyncedAt.ifBlank { null },
    normalizedProductName = effectiveNormalizedProductName,
    recommendedCrops = recommendedCrops.ifBlank { cropUse },
    recommendedPests = recommendedPests,
    dosage = dosage,
    source = source.ifBlank { if (isOfficiallyVerified) "dae" else "user" },
    createdAt = createdAt.ifBlank { null }
)

fun ShopProductDto.toEntity() = ShopProductEntity(
    id = id,
    shopId = shopId,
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
    photoLocalPath = "",
    photoSignature = photoSignature,
    purchasePrice = purchasePrice,
    sellingPrice = sellingPrice,
    quantity = quantity,
    minStock = minStock,
    supplier = supplier,
    dateReceived = dateReceived,
    isActive = isActive,
    updatedAt = updatedAt.orEmpty()
)
fun ShopProductEntity.toDto() = ShopProductDto(
    id = id,
    shopId = shopId,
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
    photoSignature = photoSignature,
    purchasePrice = purchasePrice,
    sellingPrice = sellingPrice,
    quantity = quantity,
    minStock = minStock,
    supplier = supplier,
    dateReceived = dateReceived,
    isActive = isActive,
    updatedAt = updatedAt.ifBlank { null }
)

fun CustomerDto.toEntity() = CustomerEntity(
    id, shopId, name, phone, address, notes, totalPurchase, totalPaid, totalDue,
    createdAt.orEmpty(), updatedAt.orEmpty()
)
fun CustomerEntity.toDto() = CustomerDto(
    id, shopId, name, phone, address, notes, totalPurchase, totalPaid, totalDue,
    createdAt.ifBlank { null }, updatedAt.ifBlank { null }
)

fun SaleDto.toEntity() = SaleEntity(
    id, shopId, sellerId, sellerName, customerId, customerName, productId,
    companyName, productName, packageSize, unit, quantity, defaultSellingPrice,
    actualSalePrice, purchasePrice, totalAmount, paidAmount, dueAmount, profitAmount,
    paymentType, saleDate, saleTime, referenceNumber, notes, createdAt.orEmpty(),
    customerPhone, itemCount
)
fun SaleEntity.toDto() = SaleDto(
    id, shopId, sellerId, sellerName, customerId, customerName, productId,
    companyName, productName, packageSize, unit, quantity, defaultSellingPrice,
    actualSalePrice, purchasePrice, totalAmount, paidAmount, dueAmount, profitAmount,
    paymentType, saleDate, saleTime, referenceNumber, notes, createdAt.ifBlank { null },
    customerPhone, itemCount
)

fun SaleItemDto.toEntity() = SaleItemEntity(
    id, saleId, shopId, productId, companyName, productName, packageSize, unit,
    quantity, defaultSellingPrice, actualSalePrice, purchasePrice, subtotal,
    profitAmount, photoUrl, "", createdAt.orEmpty()
)
fun SaleItemEntity.toDto() = SaleItemDto(
    id, saleId, shopId, productId, companyName, productName, packageSize, unit,
    quantity, defaultSellingPrice, actualSalePrice, purchasePrice, subtotal,
    profitAmount, photoUrl, createdAt.ifBlank { null }
)

fun CustomerPaymentDto.toEntity() = CustomerPaymentEntity(
    id, shopId, customerId, amount, paymentDate, paymentTime, note,
    recordedBy, recordedByName, createdAt.orEmpty()
)
fun CustomerPaymentEntity.toDto() = CustomerPaymentDto(
    id, shopId, customerId, amount, paymentDate, paymentTime, note,
    recordedBy, recordedByName, createdAt.ifBlank { null }
)

fun StockMovementDto.toEntity() = StockMovementEntity(
    id, shopId, productId, productName, companyName, movementType, quantityChange,
    previousStock, newStock, unitPurchasePrice, unitSellingPrice, totalValue, supplier,
    movementDate, movementTime, userId, userName, clientRequestId, note, createdAt.orEmpty()
)
fun StockMovementEntity.toDto() = StockMovementDto(
    id, shopId, productId, productName, companyName, movementType, quantityChange,
    previousStock, newStock, unitPurchasePrice, unitSellingPrice, totalValue, supplier,
    movementDate, movementTime, userId, userName, clientRequestId, note, createdAt.ifBlank { null }
)

fun ExpenseDto.toEntity() = ExpenseEntity(
    id, shopId, name, amount, category, expenseDate, note, recordedBy, createdAt.orEmpty()
)
fun ExpenseEntity.toDto() = ExpenseDto(
    id, shopId, name, amount, category, expenseDate, note, recordedBy, createdAt.ifBlank { null }
)

fun ProfileDto.toSalesmanEntity() = SalesmanEntity(
    id = id,
    shopId = shopId.orEmpty(),
    fullName = fullName,
    phone = phone,
    role = role,
    accountStatus = accountStatus,
    createdAt = createdAt.orEmpty()
)
