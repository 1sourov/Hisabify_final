package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DaePesticideCompanyEntity::class,
        DaePesticideProductEntity::class,
        MasterCompanyEntity::class,
        MasterBrandEntity::class,
        MasterCategoryEntity::class,
        MasterProductEntity::class,
        ShopProductEntity::class,
        CustomerEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        CustomerPaymentEntity::class,
        StockMovementEntity::class,
        ExpenseEntity::class,
        SalesmanEntity::class,
        RetailerShopEntity::class,
        SyncOperationEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class HisabKhataDatabase : RoomDatabase() {
    abstract fun daePesticideDao(): DaePesticideDao
    abstract fun masterCatalogDao(): MasterCatalogDao
    abstract fun shopProductDao(): ShopProductDao
    abstract fun customerDao(): CustomerDao
    abstract fun saleDao(): SaleDao
    abstract fun saleItemDao(): SaleItemDao
    abstract fun stockMovementDao(): StockMovementDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun salesmanDao(): SalesmanDao
    abstract fun adminShopDao(): AdminShopDao
    abstract fun syncQueueDao(): SyncQueueDao

    companion object {
        @Volatile
        private var INSTANCE: HisabKhataDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dae_pesticide_companies` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `nameBn` TEXT NOT NULL DEFAULT '',
                        `sourceUrl` TEXT NOT NULL DEFAULT 'https://prism.dae.gov.bd/pesticide-list',
                        `registeredProductCount` INTEGER NOT NULL DEFAULT 0,
                        `isOfficiallyVerified` INTEGER NOT NULL DEFAULT 1,
                        `lastSyncedAt` TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_companies_name` ON `dae_pesticide_companies` (`name`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dae_pesticide_products` (
                        `id` TEXT NOT NULL,
                        `companyId` TEXT NOT NULL,
                        `companyName` TEXT NOT NULL,
                        `brandName` TEXT NOT NULL,
                        `registrationNumber` TEXT NOT NULL DEFAULT '',
                        `genericName` TEXT NOT NULL DEFAULT '',
                        `formulation` TEXT NOT NULL DEFAULT '',
                        `strength` TEXT NOT NULL DEFAULT '',
                        `pesticideCategory` TEXT NOT NULL DEFAULT '',
                        `cropUse` TEXT NOT NULL DEFAULT '',
                        `packSize` TEXT NOT NULL DEFAULT '',
                        `unit` TEXT NOT NULL DEFAULT 'pcs',
                        `sourceUrl` TEXT NOT NULL DEFAULT 'https://prism.dae.gov.bd/pesticide-list',
                        `isOfficiallyVerified` INTEGER NOT NULL DEFAULT 1,
                        `lastSyncedAt` TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_products_companyId` ON `dae_pesticide_products` (`companyId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_products_companyName` ON `dae_pesticide_products` (`companyName`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_products_brandName` ON `dae_pesticide_products` (`brandName`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_products_registrationNumber` ON `dae_pesticide_products` (`registrationNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_products_genericName` ON `dae_pesticide_products` (`genericName`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_products_pesticideCategory` ON `dae_pesticide_products` (`pesticideCategory`)")

                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `registrationNumber` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `formulation` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `strength` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `cropUse` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `isOfficiallyVerified` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `sales` ADD COLUMN `referenceNumber` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `stock_movements` ADD COLUMN `clientRequestId` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `photoUrl` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `photoLocalPath` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `photoSignature` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `customerPhone` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `itemCount` INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sale_items` (
                        `id` TEXT NOT NULL,
                        `saleId` TEXT NOT NULL,
                        `shopId` TEXT NOT NULL,
                        `productId` TEXT NOT NULL,
                        `companyName` TEXT NOT NULL DEFAULT '',
                        `productName` TEXT NOT NULL,
                        `packageSize` TEXT NOT NULL DEFAULT '',
                        `unit` TEXT NOT NULL DEFAULT 'pcs',
                        `quantity` REAL NOT NULL,
                        `defaultSellingPrice` REAL NOT NULL,
                        `actualSalePrice` REAL NOT NULL,
                        `purchasePrice` REAL NOT NULL,
                        `subtotal` REAL NOT NULL,
                        `profitAmount` REAL NOT NULL,
                        `photoUrl` TEXT NOT NULL DEFAULT '',
                        `photoLocalPath` TEXT NOT NULL DEFAULT '',
                        `createdAt` TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sale_items_saleId` ON `sale_items` (`saleId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sale_items_shopId` ON `sale_items` (`shopId`)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `dae_pesticide_companies` ADD COLUMN `normalizedName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `dae_pesticide_companies` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'dae'")
                db.execSQL("ALTER TABLE `dae_pesticide_companies` ADD COLUMN `createdAt` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_companies_normalizedName` ON `dae_pesticide_companies` (`normalizedName`)")
                db.execSQL("UPDATE `dae_pesticide_companies` SET `normalizedName` = LOWER(TRIM(`name`)) WHERE `normalizedName` = ''")

                db.execSQL("ALTER TABLE `dae_pesticide_products` ADD COLUMN `normalizedProductName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `dae_pesticide_products` ADD COLUMN `recommendedCrops` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `dae_pesticide_products` ADD COLUMN `recommendedPests` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `dae_pesticide_products` ADD COLUMN `dosage` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `dae_pesticide_products` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'dae'")
                db.execSQL("ALTER TABLE `dae_pesticide_products` ADD COLUMN `createdAt` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_dae_pesticide_products_normalizedProductName` ON `dae_pesticide_products` (`normalizedProductName`)")
                db.execSQL("UPDATE `dae_pesticide_products` SET `normalizedProductName` = LOWER(TRIM(`brandName`)) WHERE `normalizedProductName` = ''")
                db.execSQL("UPDATE `dae_pesticide_products` SET `recommendedCrops` = `cropUse` WHERE `recommendedCrops` = ''")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `dae_pesticide_products` ADD COLUMN `brandNameBn` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `recommendedCrops` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `recommendedPests` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `dosage` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `shop_products` ADD COLUMN `description` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_shop_products_shopId` ON `shop_products` (`shopId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_shop_products_shopId_isActive` ON `shop_products` (`shopId`, `isActive`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_shopId` ON `customers` (`shopId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_shopId` ON `sales` (`shopId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_shopId_saleDate` ON `sales` (`shopId`, `saleDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_customerId` ON `sales` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payments_shopId` ON `customer_payments` (`shopId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payments_shopId_paymentDate` ON `customer_payments` (`shopId`, `paymentDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payments_customerId` ON `customer_payments` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movements_shopId` ON `stock_movements` (`shopId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movements_shopId_movementDate` ON `stock_movements` (`shopId`, `movementDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_shopId` ON `expenses` (`shopId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_shopId_expenseDate` ON `expenses` (`shopId`, `expenseDate`)")
            }
        }

        fun getInstance(context: Context): HisabKhataDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HisabKhataDatabase::class.java,
                    "hisab_khata.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
