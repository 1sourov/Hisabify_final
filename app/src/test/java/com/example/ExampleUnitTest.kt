package com.example

import com.example.core.Formatters
import com.example.data.local.*
import com.example.data.repository.ShopRepository
import com.example.scanner.ProductScannerEngine
import com.example.scanner.ScanExtraction
import com.example.scanner.ScanMatchResult
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `package size extraction detects pesticide weights and volumes`() {
        val ocrText = "Syngenta Amistar Top 250 ml Broad Spectrum Fungicide 100g 1 L"
        val sizes = ProductScannerEngine.extractPackageSizes(ocrText)
        assertTrue(sizes.contains("250ml"))
        assertTrue(sizes.contains("100g"))
        assertTrue(sizes.contains("1L"))
    }

    @Test
    fun `scanner matches exact barcode and never guesses on unknown text`() {
        val shopProducts = listOf(
            ShopProductEntity(
                id = "p1",
                shopId = "s1",
                companyName = "Auto Crop Care",
                productName = "Virtako",
                packageSize = "100g",
                barcode = "8901234567890",
                purchasePrice = 250.0,
                sellingPrice = 350.0,
                quantity = 10.0
            )
        )

        val matched = ProductScannerEngine.matchExtraction(
            extraction = ScanExtraction(barcodes = listOf("8901234567890")),
            shopProducts = shopProducts,
            masterProducts = emptyList(),
            preferShopInventory = true
        )
        assertTrue(matched is ScanMatchResult.MatchedShopProduct)
        assertEquals("p1", (matched as ScanMatchResult.MatchedShopProduct).product.id)

        val unknown = ProductScannerEngine.matchExtraction(
            extraction = ScanExtraction(rawText = "Random unknown bottle label"),
            shopProducts = shopProducts,
            masterProducts = emptyList(),
            preferShopInventory = true
        )
        assertTrue(unknown is ScanMatchResult.NotIdentified)
    }

    @Test
    fun `phone normalization creates deterministic auth email`() {
        assertEquals("p8801712345678@hisabkhata.app", Formatters.toAuthEmail("01712345678"))
        assertEquals("p8801712345678@hisabkhata.app", Formatters.toAuthEmail("+8801712345678"))
        assertEquals("p8801712345678@hisabkhata.app", Formatters.toAuthEmail("008801712345678"))
        assertEquals("p8801712345678@hisabkhata.app", Formatters.toAuthEmail("০১৭১২৩৪৫৬৭৮"))
        assertEquals("01712345678", Formatters.normalizePhone("০১৭১২৩৪৫৬৭৮"))
        assertEquals("admin@hisabkhata.com", Formatters.toAuthEmail("Admin@HisabKhata.com"))
    }

    @Test
    fun `report computation calculates profit using actual sale price minus purchase price`() {
        val today = Formatters.todayDate()
        val sales = listOf(
            SaleEntity(
                id = "sale1",
                shopId = "s1",
                sellerId = "u1",
                sellerName = "Karim",
                productId = "p1",
                companyName = "AgroCo",
                productName = "Imida",
                packageSize = "250ml",
                quantity = 2.0,
                defaultSellingPrice = 350.0,
                actualSalePrice = 330.0,
                purchasePrice = 250.0,
                totalAmount = 660.0,
                paidAmount = 660.0,
                dueAmount = 0.0,
                profitAmount = 160.0,
                paymentType = "CASH",
                saleDate = today,
                saleTime = "10:15 AM"
            )
        )
        val expenses = listOf(
            ExpenseEntity(id = "e1", shopId = "s1", name = "Tea", amount = 60.0, expenseDate = today)
        )
        val report = ShopRepository.computeReport(
            sales = sales,
            movements = emptyList(),
            expenses = expenses,
            customers = emptyList(),
            products = emptyList(),
            startDate = today,
            endDate = today
        )
        assertEquals(660.0, report.totalSales, 0.01)
        assertEquals(160.0, report.totalProfit, 0.01)
        assertEquals(100.0, report.netProfit, 0.01)
    }

    @Test
    fun `subscription expiry and progress calculation work accurately`() {
        val nowMs = System.currentTimeMillis()
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        val pastStart = sdf.format(java.util.Date(nowMs - 10L * 24 * 60 * 60 * 1000))
        val futureEnd = sdf.format(java.util.Date(nowMs + 10L * 24 * 60 * 60 * 1000))
        val expiredEnd = sdf.format(java.util.Date(nowMs - 60_000L))

        assertEquals("01634391325", Formatters.SUPPORT_PHONE)
        assertFalse(Formatters.isSubscriptionExpired("ACTIVE", futureEnd))
        assertTrue(Formatters.isSubscriptionExpired("ACTIVE", expiredEnd))
        assertTrue(Formatters.isSubscriptionExpired("EXPIRED", futureEnd))

        val daysLeft = Formatters.computeSubscriptionDaysRemaining(futureEnd)
        assertTrue(daysLeft in 10..11)
        assertEquals(0, Formatters.computeSubscriptionDaysRemaining(expiredEnd))

        val pct = Formatters.computeSubscriptionProgressPercent(pastStart, futureEnd)
        assertTrue(pct in 45.0..55.0)
        assertEquals(0.0, Formatters.computeSubscriptionProgressPercent(pastStart, expiredEnd), 0.01)
    }

    @Test
    fun `admin session expiration leeway detects expiring tokens accurately`() {
        val now = 1_700_000_000_000L
        val freshSession = com.example.admin.AdminSession(
            accessToken = "tok",
            refreshToken = "ref",
            expiresAtEpochMs = now + 120_000L,
            userId = "u1",
            isVerifiedAdmin = true
        )
        assertFalse(freshSession.isAccessTokenExpiringSoon(nowMs = now))

        val expiringSoonSession = freshSession.copy(expiresAtEpochMs = now + 30_000L)
        assertTrue(expiringSoonSession.isAccessTokenExpiringSoon(nowMs = now))

        val unknownExpirySession = freshSession.copy(expiresAtEpochMs = 0L)
        assertFalse(unknownExpirySession.isAccessTokenExpiringSoon(nowMs = now))
    }

    @Test
    fun `admin verify access dto parses safely even when optional fields are null`() {
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.data.remote.AdminVerifyAccessDto::class.java)
        val parsed = adapter.fromJson(
            """{"is_admin":true,"user_id":"u-123","email":null,"full_name":null,"role":null}"""
        )
        assertNotNull(parsed)
        assertTrue(parsed!!.isAdmin)
        assertEquals("u-123", parsed.userId)
        assertNull(parsed.email)
    }

    @Test
    fun `dae html table parser extracts official companies and registered pesticide records without faking data`() {
        val sampleHtml = """
            <html><body>
            <table>
              <thead>
                <tr>
                  <th>Reg No</th>
                  <th>Trade Name</th>
                  <th>Generic Name</th>
                  <th>Formulation</th>
                  <th>Strength</th>
                  <th>Category</th>
                  <th>Company Name</th>
                  <th>Crop</th>
                  <th>Pack Size</th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td>AP-1024</td>
                  <td>Virtako</td>
                  <td>Thiamethoxam + Chlorantraniliprole</td>
                  <td>WG</td>
                  <td>40%</td>
                  <td>Insecticide</td>
                  <td>Syngenta Bangladesh Ltd</td>
                  <td>Rice</td>
                  <td>100g</td>
                </tr>
                <tr>
                  <td>AP-2099</td>
                  <td>Ridomil Gold</td>
                  <td>Metalaxyl + Mancozeb</td>
                  <td>WP</td>
                  <td>68%</td>
                  <td>Fungicide</td>
                  <td>Syngenta Bangladesh Ltd</td>
                  <td>Potato</td>
                  <td>250g</td>
                </tr>
                <tr>
                  <td>AP-3041</td>
                  <td>Mirtaz</td>
                  <td>Acetamiprid</td>
                  <td>SP</td>
                  <td>20%</td>
                  <td>Insecticide</td>
                  <td>Auto Crop Care Ltd</td>
                  <td>Vegetables</td>
                  <td>50g</td>
                </tr>
              </tbody>
            </table>
            </body></html>
        """.trimIndent()

        val products = com.example.data.remote.DaePesticideFetcher.parseHtmlTables(sampleHtml)
        assertEquals(3, products.size)
        assertTrue(products.all { it.isOfficiallyVerified })
        assertEquals("AP-1024", products[0].registrationNumber)
        assertEquals("WG", products[0].formulation)
        assertEquals("40%", products[0].strength)
        assertEquals("packet", products[0].unit)

        val companies = com.example.data.remote.DaePesticideFetcher.buildCompanySummaries(products)
        assertEquals(2, companies.size)
        val syngenta = companies.first { it.name == "Syngenta Bangladesh Ltd" }
        assertEquals(2, syngenta.registeredProductCount)

        // Empty / invalid HTML never generates fake rows
        assertTrue(com.example.data.remote.DaePesticideFetcher.parseHtmlTables("<html><body><p>Offline</p></body></html>").isEmpty())
    }

    @Test
    fun `scanner extracts AP registration number, formulation, strength and scopes DAE match to selected company`() {
        val text = "AP-1024 Virtako 40% WG 100g Syngenta Bangladesh Ltd"
        assertEquals(listOf("AP-1024"), ProductScannerEngine.extractRegistrationNumbers(text))
        assertEquals(listOf("WG"), ProductScannerEngine.extractFormulations(text))
        assertTrue(ProductScannerEngine.extractStrengths(text).contains("40%"))

        val daeList = listOf(
            DaePesticideProductEntity(
                id = "dae1",
                companyId = "c1",
                companyName = "Syngenta Bangladesh Ltd",
                brandName = "Virtako",
                registrationNumber = "AP-1024",
                genericName = "Thiamethoxam + Chlorantraniliprole",
                formulation = "WG",
                strength = "40%",
                packSize = "100g"
            ),
            DaePesticideProductEntity(
                id = "dae2",
                companyId = "c2",
                companyName = "Auto Crop Care Ltd",
                brandName = "Mirtaz",
                registrationNumber = "AP-3041",
                genericName = "Acetamiprid",
                formulation = "SP",
                strength = "20%",
                packSize = "50g"
            )
        )

        val extraction = ScanExtraction(
            detectedPackageSizes = ProductScannerEngine.extractPackageSizes(text),
            detectedRegistrationNumbers = ProductScannerEngine.extractRegistrationNumbers(text),
            detectedFormulations = ProductScannerEngine.extractFormulations(text),
            detectedStrengths = ProductScannerEngine.extractStrengths(text),
            rawText = text
        )

        // Matching under Syngenta finds Virtako
        val matchedSyngenta = ProductScannerEngine.matchExtraction(
            extraction = extraction,
            shopProducts = emptyList(),
            masterProducts = emptyList(),
            preferShopInventory = false,
            daeProducts = daeList,
            scopedCompanyName = "Syngenta Bangladesh Ltd"
        )
        assertTrue(matchedSyngenta is ScanMatchResult.MatchedDaeProduct)
        assertEquals("Virtako", (matchedSyngenta as ScanMatchResult.MatchedDaeProduct).product.brandName)

        // Scoping strictly to Auto Crop Care must NOT match Syngenta's Virtako
        val scopedWrongCompany = ProductScannerEngine.matchExtraction(
            extraction = extraction,
            shopProducts = emptyList(),
            masterProducts = emptyList(),
            preferShopInventory = false,
            daeProducts = daeList,
            scopedCompanyName = "Auto Crop Care Ltd"
        )
        assertTrue(scopedWrongCompany is ScanMatchResult.NotIdentified)
    }

    @Test
    fun `stock status, reference number, and plain text receipt format accurately`() {
        assertEquals(Formatters.StockStatus.OUT_OF_STOCK, Formatters.computeStockStatus(0.0, 5.0))
        assertEquals(Formatters.StockStatus.LOW_STOCK, Formatters.computeStockStatus(5.0, 5.0))
        assertEquals(Formatters.StockStatus.IN_STOCK, Formatters.computeStockStatus(6.0, 5.0))

        val ref = Formatters.generateSaleReferenceNumber()
        assertTrue(ref.startsWith("HK-"))

        val sale = SaleEntity(
            id = "sale-abc",
            shopId = "shop-1",
            sellerId = "u1",
            sellerName = "Karim",
            customerId = "cust-1",
            customerName = "Rafiq",
            productId = "p1",
            companyName = "Syngenta",
            productName = "Virtako",
            packageSize = "100g",
            unit = "packet",
            quantity = 2.0,
            defaultSellingPrice = 350.0,
            actualSalePrice = 340.0,
            purchasePrice = 280.0,
            totalAmount = 680.0,
            paidAmount = 400.0,
            dueAmount = 280.0,
            profitAmount = 120.0,
            paymentType = "PARTIAL",
            saleDate = "2026-11-29",
            saleTime = "10:30 AM",
            referenceNumber = ref
        )
        val strings = com.example.core.stringsFor(com.example.core.AppLanguage.EN)
        val receipt = com.example.core.ReceiptPrinter.buildPlainTextReceipt(
            sale = sale,
            shopName = "Bismillah Agro",
            customerPhone = "01711112222",
            strings = strings
        )
        assertTrue(receipt.contains(ref))
        assertTrue(receipt.contains("Bismillah Agro"))
        assertTrue(receipt.contains("Rafiq (01711112222)"))
        assertTrue(receipt.contains("Virtako"))
        assertTrue(receipt.contains("PARTIAL"))
    }

    @Test
    fun `product photo matcher matches visually similar photos including photo-only products and rejects dissimilar ones`() {
        fun makeBottleGrid(bgRgb: Int, labelRgb: Int, capRgb: Int, shift: Int = 0): com.example.scanner.PixelGrid {
            val w = 64
            val h = 64
            val pixels = IntArray(w * h)
            fun adjust(rgb: Int): Int {
                val r = (((rgb ushr 16) and 0xFF) + shift).coerceIn(0, 255)
                val g = (((rgb ushr 8) and 0xFF) + shift).coerceIn(0, 255)
                val b = ((rgb and 0xFF) + shift).coerceIn(0, 255)
                return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val color = when {
                        y in 4..12 && x in 24..39 -> capRgb
                        y in 20..48 && x in 14..49 -> labelRgb
                        else -> bgRgb
                    }
                    pixels[y * w + x] = adjust(color)
                }
            }
            return com.example.scanner.PixelGrid(w, h, pixels)
        }

        val greenBottleSig = com.example.scanner.ProductPhotoMatcher.computeSignature(
            makeBottleGrid(bgRgb = 0x228B22, labelRgb = 0xFFFFFF, capRgb = 0xCC0000)
        )
        val blueBottleSig = com.example.scanner.ProductPhotoMatcher.computeSignature(
            makeBottleGrid(bgRgb = 0x1E3A8A, labelRgb = 0xFACC15, capRgb = 0x111111)
        )
        val brightGreenQuerySig = com.example.scanner.ProductPhotoMatcher.computeSignature(
            makeBottleGrid(bgRgb = 0x228B22, labelRgb = 0xFFFFFF, capRgb = 0xCC0000, shift = 16)
        )
        val completelyDifferentQuerySig = com.example.scanner.ProductPhotoMatcher.computeSignature(
            makeBottleGrid(bgRgb = 0xF97316, labelRgb = 0x7C2D12, capRgb = 0x0EA5E9)
        )

        val storedProducts = listOf(
            // Photo-only product (no productName or companyName)
            ShopProductEntity(
                id = "photo-only-1",
                shopId = "s1",
                companyName = "",
                productName = "",
                photoLocalPath = "/tmp/green.jpg",
                photoSignature = greenBottleSig,
                sellingPrice = 420.0,
                quantity = 8.0
            ),
            ShopProductEntity(
                id = "named-blue-2",
                shopId = "s1",
                companyName = "Bayer",
                productName = "Nativo",
                photoLocalPath = "/tmp/blue.jpg",
                photoSignature = blueBottleSig,
                sellingPrice = 550.0,
                quantity = 5.0
            )
        )

        val matched = com.example.scanner.ProductPhotoMatcher.matchPhoto(
            querySignatureEncoded = brightGreenQuerySig,
            queryOcrText = "",
            products = storedProducts
        )
        assertTrue(matched is com.example.scanner.PhotoMatchResult.Matched)
        val hit = matched as com.example.scanner.PhotoMatchResult.Matched
        assertEquals("photo-only-1", hit.product.id)
        assertTrue(hit.confidence >= com.example.scanner.ProductPhotoMatcher.MIN_CONFIDENT_SCORE)

        val notMatched = com.example.scanner.ProductPhotoMatcher.matchPhoto(
            querySignatureEncoded = completelyDifferentQuerySig,
            queryOcrText = "",
            products = storedProducts
        )
        assertTrue(notMatched is com.example.scanner.PhotoMatchResult.NotConfidentlyMatched)
    }

    @Test
    fun `multi-product sale aggregates transaction count once while breaking down every product in reports and receipts`() {
        val today = Formatters.todayDate()
        val ref = Formatters.generateSaleReferenceNumber()
        val sale = SaleEntity(
            id = "multi-sale-1",
            shopId = "s1",
            sellerId = "u1",
            sellerName = "Karim",
            customerId = null,
            customerName = "",
            customerPhone = "",
            productId = "p1",
            companyName = "Syngenta, Bayer",
            productName = "Virtako + 1",
            packageSize = "",
            unit = "items",
            quantity = 5.0,
            defaultSellingPrice = 1450.0,
            actualSalePrice = 1450.0,
            purchasePrice = 1100.0,
            totalAmount = 1450.0,
            paidAmount = 1000.0,
            dueAmount = 450.0,
            profitAmount = 350.0,
            paymentType = "PARTIAL",
            saleDate = today,
            saleTime = "11:00 AM",
            referenceNumber = ref,
            itemCount = 2
        )
        val saleItems = listOf(
            SaleItemEntity(
                id = "si-1",
                saleId = sale.id,
                shopId = "s1",
                productId = "p1",
                companyName = "Syngenta",
                productName = "Virtako",
                packageSize = "100g",
                unit = "packet",
                quantity = 2.0,
                defaultSellingPrice = 350.0,
                actualSalePrice = 350.0,
                purchasePrice = 250.0,
                subtotal = 700.0,
                profitAmount = 200.0
            ),
            SaleItemEntity(
                id = "si-2",
                saleId = sale.id,
                shopId = "s1",
                productId = "p2",
                companyName = "Bayer",
                productName = "Nativo",
                packageSize = "50g",
                unit = "packet",
                quantity = 3.0,
                defaultSellingPrice = 250.0,
                actualSalePrice = 250.0,
                purchasePrice = 200.0,
                subtotal = 750.0,
                profitAmount = 150.0
            )
        )

        val report = ShopRepository.computeReport(
            sales = listOf(sale),
            movements = emptyList(),
            expenses = emptyList(),
            customers = emptyList(),
            products = emptyList(),
            startDate = today,
            endDate = today,
            saleItems = saleItems
        )
        assertEquals(1, report.salesCount)
        assertEquals(1450.0, report.totalSales, 0.01)
        assertEquals(350.0, report.totalProfit, 0.01)
        assertEquals(2, report.topProducts.size)
        assertEquals(2, report.companySales.size)
        assertTrue(report.topProducts.any { it.label.contains("Virtako") && it.quantity == 2.0 })
        assertTrue(report.topProducts.any { it.label.contains("Nativo") && it.quantity == 3.0 })

        val strings = com.example.core.stringsFor(com.example.core.AppLanguage.EN)
        val plainReceipt = com.example.core.ReceiptPrinter.buildPlainTextReceipt(
            sale = sale,
            shopName = "Agro Mart",
            customerPhone = "",
            strings = strings,
            items = saleItems
        )
        assertTrue(plainReceipt.contains(ref))
        assertTrue(plainReceipt.contains("Virtako (100g)"))
        assertTrue(plainReceipt.contains("Nativo (50g)"))
        assertTrue(plainReceipt.contains("Walk-in / Cash Customer"))

        val htmlReceipt = com.example.core.ReceiptPrinter.buildHtmlReceipt(
            sale = sale.copy(customerName = "Jamal", customerPhone = "01799998888"),
            shopName = "Agro Mart",
            customerPhone = "",
            strings = strings,
            items = saleItems
        )
        assertTrue(htmlReceipt.contains("Virtako (100g)"))
        assertTrue(htmlReceipt.contains("Nativo (50g)"))
        assertTrue(htmlReceipt.contains("Jamal (01799998888)"))
    }

    @Test
    fun `sale scanner mode matches only shop inventory and ignores unstocked master or dae catalogs`() {
        val masterOnly = listOf(
            MasterProductEntity(
                id = "m1",
                companyName = "Syngenta",
                productName = "Amistar Top",
                packageSize = "100ml",
                barcode = "8800112233445"
            )
        )
        val result = ProductScannerEngine.matchExtraction(
            extraction = ScanExtraction(barcodes = listOf("8800112233445")),
            shopProducts = emptyList(),
            masterProducts = masterOnly,
            preferShopInventory = true,
            shopInventoryOnly = true
        )
        assertTrue(result is ScanMatchResult.NotIdentified)
    }

    @Test
    fun `qr only and barcode only scan filters match strictly according to selected identification mode`() {
        val products = listOf(
            ShopProductEntity(
                id = "prod-qr",
                shopId = "s1",
                companyName = "Syngenta",
                productName = "Amistar Top",
                packageSize = "100ml",
                barcode = "8901112223334",
                qrCode = "QR-AMISTAR-100ML",
                sellingPrice = 450.0,
                quantity = 12.0
            )
        )

        val qrOnlyHit = ProductScannerEngine.matchExtraction(
            extraction = ScanExtraction(
                barcodes = listOf("9999999999999"),
                qrCodes = listOf("QR-AMISTAR-100ML")
            ),
            shopProducts = products,
            masterProducts = emptyList(),
            preferShopInventory = true,
            codeFilter = com.example.scanner.CodeScanFilter.QR_ONLY
        )
        assertTrue(qrOnlyHit is ScanMatchResult.MatchedShopProduct)
        assertEquals("prod-qr", (qrOnlyHit as ScanMatchResult.MatchedShopProduct).product.id)

        val qrOnlyIgnoresBarcode = ProductScannerEngine.matchExtraction(
            extraction = ScanExtraction(
                barcodes = listOf("8901112223334"),
                qrCodes = emptyList()
            ),
            shopProducts = products,
            masterProducts = emptyList(),
            preferShopInventory = true,
            codeFilter = com.example.scanner.CodeScanFilter.QR_ONLY
        )
        assertTrue(qrOnlyIgnoresBarcode is ScanMatchResult.NotIdentified)

        val barcodeOnlyHit = ProductScannerEngine.matchExtraction(
            extraction = ScanExtraction(
                barcodes = listOf("8901112223334"),
                qrCodes = listOf("OTHER-QR")
            ),
            shopProducts = products,
            masterProducts = emptyList(),
            preferShopInventory = true,
            codeFilter = com.example.scanner.CodeScanFilter.BARCODE_ONLY
        )
        assertTrue(barcodeOnlyHit is ScanMatchResult.MatchedShopProduct)
        assertEquals("prod-qr", (barcodeOnlyHit as ScanMatchResult.MatchedShopProduct).product.id)
    }

    @Test
    fun `bangla strings include all unified search, scanner, and autofill labels`() {
        val bn = com.example.core.stringsFor(com.example.core.AppLanguage.BN)
        assertEquals("পণ্যের ছবি দিয়ে খুঁজুন", bn.searchByPhoto)
        assertEquals("কিউআর কোড দিয়ে খুঁজুন", bn.searchByQrCode)
        assertEquals("বারকোড দিয়ে খুঁজুন", bn.searchByBarcode)
        assertEquals("ডাটাবেস ও সার্ভার থেকে পণ্যের তথ্য খোঁজা হচ্ছে...", bn.searchingDatabase)
        assertEquals("পণ্য পাওয়া যায়নি", bn.productNotFound)
        assertTrue(bn.ownerLabel.isNotBlank())
        assertTrue(bn.salesmanRoleLabel.isNotBlank())
        assertEquals(bn.statusPaid, bn.localizedStatus("CASH"))
        assertEquals(bn.statusPartial, bn.localizedStatus("PARTIAL"))
        assertEquals(bn.statusDue, bn.localizedStatus("DUE"))
        assertEquals("কোম্পানি খুঁজুন...", bn.searchCompany)
        assertEquals("+ নতুন কোম্পানি যোগ করুন", bn.addCompanyManually)
        assertEquals("+ নতুন পণ্য যোগ করুন", bn.addProductManually)
        assertTrue(bn.recommendedCropsLabel.isNotBlank())
        assertTrue(bn.recommendedPestsLabel.isNotBlank())
        assertTrue(bn.dosageLabel.isNotBlank())
    }

    @Test
    fun `bundled bangladesh dae catalog asset parses completely with valid company product relations`() {
        val candidatePaths = listOf(
            "src/main/assets/dae_pesticide_catalog.json",
            "app/src/main/assets/dae_pesticide_catalog.json"
        )
        val assetFile = candidatePaths.map { java.io.File(it) }.firstOrNull { it.exists() }
        assertNotNull("Bundled dae_pesticide_catalog.json must exist in assets", assetFile)

        val rawJson = assetFile!!.readText(Charsets.UTF_8)
        val parsed = DaeCatalogSeedLoader.parseJson(rawJson, timestamp = "2026-12-01T00:00:00Z")

        assertTrue(parsed.version >= 20261203)
        assertTrue("Expected at least 45 DAE companies, got ${parsed.companies.size}", parsed.companies.size >= 45)
        assertTrue("Expected at least 180 DAE products, got ${parsed.products.size}", parsed.products.size >= 180)

        val companyIds = parsed.companies.map { it.id }.toSet()
        assertEquals(parsed.companies.size, companyIds.size)
        assertTrue(parsed.companies.all { it.isOfficiallyVerified && it.source == "dae" && it.normalizedName.isNotBlank() })
        assertTrue(parsed.products.all {
            it.isOfficiallyVerified &&
                it.source == "dae" &&
                it.companyId in companyIds &&
                it.normalizedProductName.isNotBlank() &&
                it.brandName.isNotBlank() &&
                it.brandNameBn.isNotBlank() &&
                it.bilingualDisplayName.contains(it.brandName) &&
                it.bilingualDisplayName.contains(it.brandNameBn)
        })

        // Verify real registered companies & products and strict companyId isolation
        val syngenta = parsed.companies.first { it.name.contains("Syngenta", ignoreCase = true) }
        val bayer = parsed.companies.first { it.name.contains("Bayer", ignoreCase = true) }
        val syngentaProducts = parsed.products.filter { it.companyId == syngenta.id }
        val bayerProducts = parsed.products.filter { it.companyId == bayer.id }

        assertEquals(syngenta.registeredProductCount, syngentaProducts.size)
        assertTrue(syngentaProducts.any { it.brandName.contains("Amistar Top", ignoreCase = true) && it.brandNameBn.contains("অ্যামিস্টার") && it.registrationNumber == "AP-2312" })
        assertTrue(syngentaProducts.any { it.brandName.contains("Virtako", ignoreCase = true) })
        assertFalse("Syngenta filter must never leak Bayer products", syngentaProducts.any { it.brandName.contains("Nativo", ignoreCase = true) })
        assertTrue(bayerProducts.any { it.brandName.contains("Nativo", ignoreCase = true) && it.brandNameBn.contains("ন্যাটিভো") && it.registrationNumber == "AP-1502" })

        // Verify newly added companies and strict isolation between similarly named companies
        val corbelIntl = parsed.companies.first { it.name.contains("Corbel International", ignoreCase = true) }
        val corbelChem = parsed.companies.first { it.name.contains("Corbel Chemical", ignoreCase = true) }
        val mcDonaldBd = parsed.companies.first { it.name.contains("McDonald Bangladesh", ignoreCase = true) }
        val mcDonaldCrop = parsed.companies.first { it.name.contains("McDonald Crop Care", ignoreCase = true) }
        assertNotEquals(corbelIntl.id, corbelChem.id)
        assertNotEquals(mcDonaldBd.id, mcDonaldCrop.id)

        val corbelChemProducts = parsed.products.filter { it.companyId == corbelChem.id }
        val mcDonaldCropProducts = parsed.products.filter { it.companyId == mcDonaldCrop.id }
        assertTrue(corbelChemProducts.isNotEmpty())
        assertTrue(mcDonaldCropProducts.isNotEmpty())
        assertFalse(corbelChemProducts.any { it.companyId == corbelIntl.id })
        assertFalse(mcDonaldCropProducts.any { it.companyId == mcDonaldBd.id })

        val sortedCompanyNames = parsed.companies.sortedBy { it.name.lowercase() }.map { it.name }
        assertTrue(sortedCompanyNames.indexOfFirst { it.startsWith("Absolve", ignoreCase = true) } < sortedCompanyNames.indexOfFirst { it.startsWith("Syngenta", ignoreCase = true) })
    }

    @Test
    fun `product entry strings exclude camera add labels and include structured entry labels`() {
        val bn = com.example.core.stringsFor(com.example.core.AppLanguage.BN)
        val en = com.example.core.stringsFor(com.example.core.AppLanguage.EN)
        assertEquals("পণ্য যোগ করুন", bn.addProduct)
        assertEquals("ছবি আপলোড করুন", bn.uploadProductImage)
        assertEquals("বিবরণ", bn.descriptionLabel)
        assertEquals("একক নির্বাচন করুন", bn.selectUnitLabel)
        assertEquals("মজুদ পরিমাণ", bn.availableQuantityLabel)
        assertEquals("স্বয়ংক্রিয়ভাবে পূরণ হবে", bn.autoFilledHint)
        assertEquals("Upload Image", en.uploadProductImage)
        assertEquals("Description", en.descriptionLabel)
    }

    @Test
    fun `catalog normalizer handles spelling variants, partial queries, and bengali company and product names`() {
        assertEquals(
            CatalogNormalizer.canonicalCompanyKey("Syngenta Bangladesh Ltd."),
            CatalogNormalizer.canonicalCompanyKey("syngenta bangladesh limited")
        )
        assertEquals(
            CatalogNormalizer.canonicalCompanyKey("M/S Haychem (Bangladesh) Ltd"),
            CatalogNormalizer.canonicalCompanyKey("Haychem Bangladesh Limited")
        )
        assertNotEquals(
            CatalogNormalizer.canonicalCompanyKey("ACI Crop Care Limited"),
            CatalogNormalizer.canonicalCompanyKey("Auto Crop Care Limited")
        )

        assertEquals(
            "Amistar Top 325SC (অ্যামিস্টার টপ ৩২৫এসসি)",
            CatalogNormalizer.formatBilingualName("Amistar Top 325SC", "অ্যামিস্টার টপ ৩২৫এসসি")
        )
        assertEquals(
            "Virtako 40WG",
            CatalogNormalizer.formatBilingualName("Virtako 40WG", "")
        )

        assertTrue(
            CatalogNormalizer.matchesQuery(
                "সিনজেনটা",
                "Syngenta Bangladesh Limited",
                "সিনজেনটা বাংলাদেশ লিমিটেড"
            )
        )
        assertTrue(
            CatalogNormalizer.matchesQuery(
                "অ্যামিস্টার",
                "Amistar Top 325SC",
                "অ্যামিস্টার টপ ৩২৫এসসি",
                "AP-2312"
            )
        )
        assertTrue(
            CatalogNormalizer.matchesQuery(
                "amistar 2312",
                "Amistar Top 325SC",
                "AP-2312",
                "Azoxystrobin"
            )
        )
        assertFalse(
            CatalogNormalizer.matchesQuery(
                "nativo",
                "Amistar Top 325SC",
                "অ্যামিস্টার টপ ৩২৫এসসি",
                "AP-2312"
            )
        )
    }

    @Test
    fun `scanner matches bilingual shop product names against english bottle ocr`() {
        val shopProducts = listOf(
            ShopProductEntity(
                id = "shop-amistar",
                shopId = "s1",
                companyName = "Syngenta Bangladesh Limited",
                productName = "Amistar Top 325SC (অ্যামিস্টার টপ ৩২৫এসসি)",
                packageSize = "100ml",
                sellingPrice = 450.0,
                quantity = 10.0
            )
        )
        val result = ProductScannerEngine.matchExtraction(
            extraction = ScanExtraction(
                rawText = "Syngenta Amistar Top 325SC 100ml",
                detectedPackageSizes = listOf("100ml")
            ),
            shopProducts = shopProducts,
            masterProducts = emptyList(),
            preferShopInventory = true
        )
        assertTrue(result is ScanMatchResult.MatchedShopProduct)
        assertEquals("shop-amistar", (result as ScanMatchResult.MatchedShopProduct).product.id)
    }

    @Test
    fun `product entry strings provide size quantity examples and optional barcode labels`() {
        val bn = com.example.core.stringsFor(com.example.core.AppLanguage.BN)
        val en = com.example.core.stringsFor(com.example.core.AppLanguage.EN)

        assertTrue(bn.productSizeQtyRequired.isNotBlank())
        assertTrue(bn.productSizeExamplesHint.contains("মি.লি."))
        assertTrue(bn.productSizeExamplesHint.contains("ট্যাবলেট"))
        assertTrue(bn.requiredProductFieldsError.isNotBlank())
        assertTrue(bn.manualBarcodeEntryLabel.contains("ঐচ্ছিক"))
        assertTrue(bn.scanBarcodeOptional.contains("ঐচ্ছিক"))
        assertTrue(bn.stockQuantityOptional.contains("ঐচ্ছিক"))

        assertEquals("Product Size / Quantity", en.productSizeQtyRequired)
        assertTrue(en.productSizeExamplesHint.contains("ml"))
        assertTrue(en.productSizeExamplesHint.contains("tablet"))
        assertTrue(en.manualBarcodeEntryLabel.contains("Optional"))
        assertTrue(en.scanBarcodeOptional.contains("Optional"))
    }

    @Test
    fun `sales form decimal parser validates whole, decimal, and bengali digits while rejecting invalid values`() {
        assertEquals(180.0, Formatters.parseNonNegativeDecimal("180")!!, 0.001)
        assertEquals(180.5, Formatters.parseNonNegativeDecimal("180.5")!!, 0.001)
        assertEquals(0.5, Formatters.parseNonNegativeDecimal(".5")!!, 0.001)
        assertEquals(200.0, Formatters.parseNonNegativeDecimal("200.")!!, 0.001)
        assertEquals(200.5, Formatters.parseNonNegativeDecimal("২০০.৫")!!, 0.001)
        assertEquals(0.0, Formatters.parseNonNegativeDecimal("0")!!, 0.001)

        assertNull(Formatters.parseNonNegativeDecimal(""))
        assertNull(Formatters.parseNonNegativeDecimal("   "))
        assertNull(Formatters.parseNonNegativeDecimal("."))
        assertNull(Formatters.parseNonNegativeDecimal("-50"))
        assertNull(Formatters.parseNonNegativeDecimal("10d"))
        assertNull(Formatters.parseNonNegativeDecimal("10f"))
        assertNull(Formatters.parseNonNegativeDecimal("abc"))
        assertNull(Formatters.parseNonNegativeDecimal("NaN"))
        assertNull(Formatters.parseNonNegativeDecimal("Infinity"))
    }

    @Test
    fun `sales cart calculates live subtotals and grand total with custom sale price without mutating product default price`() {
        val productA = ShopProductEntity(
            id = "p-a",
            shopId = "s1",
            companyName = "Syngenta",
            productName = "Amistar Top",
            packageSize = "100ml",
            purchasePrice = 150.0,
            sellingPrice = 200.0,
            quantity = 10.0
        )
        val productB = ShopProductEntity(
            id = "p-b",
            shopId = "s1",
            companyName = "Bayer",
            productName = "Nativo",
            packageSize = "50g",
            purchasePrice = 110.0,
            sellingPrice = 150.0,
            quantity = 8.0
        )

        val initialCart = listOf(
            com.example.ui.retailer.SaleCartItem(product = productA, quantity = 5.0),
            com.example.ui.retailer.SaleCartItem(product = productB, quantity = 2.0)
        )
        assertEquals(1000.0, initialCart[0].subtotal, 0.001)
        assertEquals(300.0, initialCart[1].subtotal, 0.001)
        assertEquals(1300.0, initialCart.sumOf { it.subtotal }, 0.001)

        // Update selling price for current sale only (200 -> 180)
        val updatedCart = listOf(
            initialCart[0].copy(customSalePrice = 180.0),
            initialCart[1]
        )
        assertEquals(180.0, updatedCart[0].unitPrice, 0.001)
        assertEquals(900.0, updatedCart[0].subtotal, 0.001)
        assertEquals(300.0, updatedCart[1].subtotal, 0.001)
        assertEquals(1200.0, updatedCart.sumOf { it.subtotal }, 0.001)

        // Default product sellingPrice and purchasePrice remain untouched
        assertEquals(200.0, productA.sellingPrice, 0.001)
        assertEquals(150.0, productA.purchasePrice, 0.001)
    }

    @Test
    fun `sales form heading and picker strings reflect sell now and exclude add product heading`() {
        val bn = com.example.core.stringsFor(com.example.core.AppLanguage.BN)
        val en = com.example.core.stringsFor(com.example.core.AppLanguage.EN)

        assertEquals("বিক্রি করুন", bn.newSale)
        assertEquals("বিক্রি করুন", en.newSale)
        assertFalse(bn.addProductToSale.contains("পণ্য যোগ করুন"))
        assertFalse(en.addProductToSale.contains("Add Product"))
        assertTrue(bn.invalidSalePriceWarning.isNotBlank())
        assertTrue(bn.saleOnlyPriceNote.isNotBlank())
    }

    @Test
    fun `dhaka timezone date helpers handle midnight rollovers and picker conversions`() {
        // 2026-05-10T18:30:00Z = 2026-05-11 00:30 AM Asia/Dhaka (UTC+6)
        val afterDhakaMidnightMs = Formatters.parseIsoMillis("2026-05-10T18:30:00Z")!!
        // 2026-05-10T17:59:00Z = 2026-05-10 23:59 PM Asia/Dhaka (UTC+6)
        val beforeDhakaMidnightMs = Formatters.parseIsoMillis("2026-05-10T17:59:00Z")!!

        assertEquals("2026-05-11", Formatters.todayDate(afterDhakaMidnightMs))
        assertEquals("2026-05-10", Formatters.todayDate(beforeDhakaMidnightMs))
        assertEquals("2026-05-10", Formatters.yesterdayDate(afterDhakaMidnightMs))
        assertEquals("2026-05-01", Formatters.monthStartDate(afterDhakaMidnightMs))

        assertEquals("2026-05-09", Formatters.shiftDate("2026-05-11", -2))
        assertEquals("2026-05-12", Formatters.shiftDate("2026-05-11", 1))

        val pickerUtcMs = Formatters.utcPickerMillisFromDhakaDate("2026-05-08")!!
        assertEquals("2026-05-08", Formatters.dhakaDateFromUtcMillis(pickerUtcMs))

        assertEquals("2026-05-11", Formatters.resolveRecordDhakaDate("", "2026-05-10T18:30:00Z"))
        assertEquals("2026-05-04", Formatters.resolveRecordDhakaDate("2026-05-04", "2026-05-10T18:30:00Z"))

        assertTrue(Formatters.formatDisplayDate("2026-05-11", com.example.core.AppLanguage.BN).contains("১১"))
        assertEquals("11 May 2026", Formatters.formatDisplayDate("2026-05-11", com.example.core.AppLanguage.EN))
        assertTrue(Formatters.formatMonthYearTitle("2026-05-01", com.example.core.AppLanguage.BN).contains("মে"))
        assertEquals("May 2026", Formatters.formatMonthYearTitle("2026-05-01", com.example.core.AppLanguage.EN))
    }

    @Test
    fun `dashboard summary calculator computes selected date metrics and keeps monthly summary independent`() {
        // Now = 2026-05-15 12:00 UTC -> 18:00 Asia/Dhaka on 2026-05-15
        val nowMs = Formatters.parseIsoMillis("2026-05-15T12:00:00Z")!!

        val prodA = ShopProductEntity(
            id = "pa",
            shopId = "s1",
            companyName = "Syngenta",
            productName = "Amistar Top",
            packageSize = "100ml",
            unit = "পিস",
            purchasePrice = 100.0,
            sellingPrice = 150.0,
            quantity = 20.0
        )
        val prodB = ShopProductEntity(
            id = "pb",
            shopId = "s1",
            companyName = "Bayer",
            productName = "Nativo",
            packageSize = "50g",
            unit = "প্যাকেট",
            purchasePrice = 80.0,
            sellingPrice = 120.0,
            quantity = 3.0,
            minStock = 5.0
        )
        val customer = CustomerEntity(
            id = "c1",
            shopId = "s1",
            name = "Karim",
            totalDue = 350.0
        )

        val saleTodayCash = SaleEntity(
            id = "sale-1",
            shopId = "s1",
            sellerId = "u1",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 2.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 100.0,
            totalAmount = 300.0,
            paidAmount = 300.0,
            dueAmount = 0.0,
            profitAmount = 100.0,
            paymentType = "CASH",
            saleDate = "2026-05-15",
            saleTime = "10:00 AM"
        )
        val saleTodayPartial = SaleEntity(
            id = "sale-2",
            shopId = "s1",
            sellerId = "u1",
            customerId = "c1",
            customerName = "Karim",
            productId = "pb",
            companyName = "Bayer",
            productName = "Nativo",
            quantity = 3.0,
            defaultSellingPrice = 120.0,
            actualSalePrice = 120.0,
            purchasePrice = 80.0,
            totalAmount = 360.0,
            paidAmount = 160.0,
            dueAmount = 200.0,
            profitAmount = 120.0,
            paymentType = "PARTIAL",
            saleDate = "2026-05-15",
            saleTime = "11:00 AM"
        )
        val saleYesterdayDue = SaleEntity(
            id = "sale-3",
            shopId = "s1",
            sellerId = "u1",
            customerId = "c1",
            customerName = "Karim",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 4.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 100.0,
            totalAmount = 600.0,
            paidAmount = 0.0,
            dueAmount = 600.0,
            profitAmount = 200.0,
            paymentType = "DUE",
            saleDate = "2026-05-14",
            saleTime = "04:00 PM"
        )
        val salePreviousMonth = SaleEntity(
            id = "sale-prev-month",
            shopId = "s1",
            sellerId = "u1",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 10.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 100.0,
            totalAmount = 1500.0,
            paidAmount = 1500.0,
            dueAmount = 0.0,
            profitAmount = 500.0,
            paymentType = "CASH",
            saleDate = "2026-04-20",
            saleTime = "02:00 PM"
        )

        val saleItems = listOf(
            SaleItemEntity(id = "si-1", saleId = "sale-1", shopId = "s1", productId = "pa", companyName = "Syngenta", productName = "Amistar Top", unit = "পিস", quantity = 2.0, defaultSellingPrice = 150.0, actualSalePrice = 150.0, purchasePrice = 100.0, subtotal = 300.0, profitAmount = 100.0),
            SaleItemEntity(id = "si-2", saleId = "sale-2", shopId = "s1", productId = "pb", companyName = "Bayer", productName = "Nativo", unit = "প্যাকেট", quantity = 3.0, defaultSellingPrice = 120.0, actualSalePrice = 120.0, purchasePrice = 80.0, subtotal = 360.0, profitAmount = 120.0),
            SaleItemEntity(id = "si-3", saleId = "sale-3", shopId = "s1", productId = "pa", companyName = "Syngenta", productName = "Amistar Top", unit = "পিস", quantity = 4.0, defaultSellingPrice = 150.0, actualSalePrice = 150.0, purchasePrice = 100.0, subtotal = 600.0, profitAmount = 200.0),
            SaleItemEntity(id = "si-4", saleId = "sale-prev-month", shopId = "s1", productId = "pa", companyName = "Syngenta", productName = "Amistar Top", unit = "পিস", quantity = 10.0, defaultSellingPrice = 150.0, actualSalePrice = 150.0, purchasePrice = 100.0, subtotal = 1500.0, profitAmount = 500.0)
        )

        val paymentTodayDueCollection = CustomerPaymentEntity(
            id = "pay-1",
            shopId = "s1",
            customerId = "c1",
            amount = 150.0,
            paymentDate = "2026-05-15",
            paymentTime = "05:00 PM"
        )

        val allSales = listOf(saleTodayCash, saleTodayPartial, saleYesterdayDue, salePreviousMonth)
        val allPayments = listOf(paymentTodayDueCollection)

        // Case 1: Selected date = Today (2026-05-15)
        val todayState = com.example.data.repository.DashboardSummaryCalculator.compute(
            sales = allSales,
            saleItems = saleItems,
            payments = allPayments,
            movements = emptyList(),
            expenses = emptyList(),
            products = listOf(prodA, prodB),
            customers = listOf(customer),
            selectedDate = "2026-05-15",
            nowMs = nowMs
        )
        assertEquals("2026-05-15", todayState.selectedDate)
        assertEquals(660.0, todayState.todaySalesTotal, 0.001)
        assertEquals(610.0, todayState.todayCashTotal, 0.001) // 300 cash + 160 partial + 150 due collection
        assertEquals(200.0, todayState.todayDueTotal, 0.001)  // only unpaid dueAmount from partial sale
        assertEquals(160.0, todayState.todayPartialTotal, 0.001)
        assertEquals(5.0, todayState.todayTotalProductsSoldQty, 0.001) // 2 + 3
        assertEquals(2, todayState.todaySalesCount)
        assertEquals(2, todayState.todayProductsSold.size)

        // Monthly totals for May 2026 (excludes April sale):
        // Sales: 300 + 360 + 600 = 1260
        // Cash received: 300 + 160 + 0 + 150 (collection) = 610
        // Outstanding due: 200 + 600 = 800
        // Partial received: 160
        // Units sold: 2 + 3 + 4 = 9
        assertEquals("2026-05-01", todayState.monthlySummary.monthStartDate)
        assertEquals(1260.0, todayState.monthlySummary.totalSales, 0.001)
        assertEquals(610.0, todayState.monthlySummary.totalCashReceived, 0.001)
        assertEquals(800.0, todayState.monthlySummary.totalOutstandingDue, 0.001)
        assertEquals(160.0, todayState.monthlySummary.totalPartialPaymentsReceived, 0.001)
        assertEquals(9.0, todayState.monthlySummary.totalProductsSoldQty, 0.001)

        // Case 2: Select Yesterday (2026-05-14) -> daily updates, monthly stays unchanged, actualTodayProductsSold stays on 15th
        val yesterdayState = com.example.data.repository.DashboardSummaryCalculator.compute(
            sales = allSales,
            saleItems = saleItems,
            payments = allPayments,
            movements = emptyList(),
            expenses = emptyList(),
            products = listOf(prodA, prodB),
            customers = listOf(customer),
            selectedDate = "2026-05-14",
            nowMs = nowMs
        )
        assertEquals("2026-05-14", yesterdayState.selectedDate)
        assertEquals(600.0, yesterdayState.todaySalesTotal, 0.001)
        assertEquals(0.0, yesterdayState.todayCashTotal, 0.001)
        assertEquals(600.0, yesterdayState.todayDueTotal, 0.001)
        assertEquals(0.0, yesterdayState.todayPartialTotal, 0.001)
        assertEquals(4.0, yesterdayState.todayTotalProductsSoldQty, 0.001)
        assertEquals(1, yesterdayState.todaySalesCount)
        assertEquals(2, yesterdayState.actualTodayProductsSold.size) // Still anchored to today
        assertEquals(todayState.monthlySummary, yesterdayState.monthlySummary)

        // Case 3: Select empty date (2026-05-12) -> zeros and empty lists, monthly still unchanged
        val emptyDateState = com.example.data.repository.DashboardSummaryCalculator.compute(
            sales = allSales,
            saleItems = saleItems,
            payments = allPayments,
            movements = emptyList(),
            expenses = emptyList(),
            products = listOf(prodA, prodB),
            customers = listOf(customer),
            selectedDate = "2026-05-12",
            nowMs = nowMs
        )
        assertEquals(0.0, emptyDateState.todaySalesTotal, 0.001)
        assertEquals(0.0, emptyDateState.todayCashTotal, 0.001)
        assertEquals(0.0, emptyDateState.todayDueTotal, 0.001)
        assertEquals(0.0, emptyDateState.todayPartialTotal, 0.001)
        assertEquals(0.0, emptyDateState.todayTotalProductsSoldQty, 0.001)
        assertTrue(emptyDateState.todaySales.isEmpty())
        assertTrue(emptyDateState.todayProductsSold.isEmpty())
        assertEquals(todayState.monthlySummary, emptyDateState.monthlySummary)

        // Case 4: Future date clamps safely to today (2026-05-15)
        val futureClamped = com.example.data.repository.DashboardSummaryCalculator.compute(
            sales = allSales,
            saleItems = saleItems,
            payments = allPayments,
            movements = emptyList(),
            expenses = emptyList(),
            products = listOf(prodA, prodB),
            customers = listOf(customer),
            selectedDate = "2026-05-25",
            nowMs = nowMs
        )
        assertEquals("2026-05-15", futureClamped.selectedDate)

        // Case 5: New payment added in current month updates Monthly Cash Received immediately
        val extraPayment = CustomerPaymentEntity(
            id = "pay-2",
            shopId = "s1",
            customerId = "c1",
            amount = 100.0,
            paymentDate = "2026-05-13",
            paymentTime = "01:00 PM"
        )
        val afterPaymentState = com.example.data.repository.DashboardSummaryCalculator.compute(
            sales = allSales,
            saleItems = saleItems,
            payments = allPayments + extraPayment,
            movements = emptyList(),
            expenses = emptyList(),
            products = listOf(prodA, prodB),
            customers = listOf(customer),
            selectedDate = "2026-05-15",
            nowMs = nowMs
        )
        assertEquals(710.0, afterPaymentState.monthlySummary.totalCashReceived, 0.001)
        assertEquals(250.0, afterPaymentState.monthlySummary.totalDueCollected, 0.001) // 150 + 100
        assertEquals(1, afterPaymentState.monthlySummary.activeCustomersCount) // Karim (c1)
        assertEquals(610.0, afterPaymentState.todayCashTotal, 0.001) // today unaffected by May 13 payment

        // Case 6: Stock-in movement in current month updates monthlySummary.totalStockInValue
        val stockMoveMay = StockMovementEntity(
            id = "mv-may",
            shopId = "s1",
            productId = "pa",
            productName = "Amistar Top",
            companyName = "Syngenta",
            movementType = "STOCK_RECEIVED",
            quantityChange = 5.0,
            previousStock = 15.0,
            newStock = 20.0,
            unitPurchasePrice = 100.0,
            totalValue = 500.0,
            movementDate = "2026-05-03",
            movementTime = "09:00 AM"
        )
        val afterStockIn = com.example.data.repository.DashboardSummaryCalculator.compute(
            sales = allSales,
            saleItems = saleItems,
            payments = allPayments,
            movements = listOf(stockMoveMay),
            expenses = emptyList(),
            products = listOf(prodA, prodB),
            customers = listOf(customer),
            selectedDate = "2026-05-15",
            nowMs = nowMs
        )
        assertEquals(500.0, afterStockIn.monthlySummary.totalStockInValue, 0.001)
        assertEquals(0.0, afterStockIn.todayStockInValue, 0.001)
    }

    @Test
    fun `dashboard metric report calculator computes yearly summary, jan to dec rows, and month-filtered details for all 10 metrics`() {
        val nowMs = Formatters.parseIsoMillis("2026-06-15T12:00:00Z")!!
        val strings = com.example.core.stringsFor(com.example.core.AppLanguage.EN)

        val prodA = ShopProductEntity(
            id = "pa",
            shopId = "s1",
            companyName = "Syngenta",
            productName = "Amistar Top",
            packageSize = "100ml",
            unit = "পিস",
            purchasePrice = 100.0,
            sellingPrice = 150.0,
            quantity = 10.0 // Stock value = 1000.0
        )
        val cust1 = CustomerEntity(id = "c1", shopId = "s1", name = "Rahim", phone = "01711111111", totalPurchase = 1500.0, totalDue = 400.0)
        val cust2 = CustomerEntity(id = "c2", shopId = "s1", name = "Karim", phone = "01822222222", totalPurchase = 500.0, totalDue = 0.0)

        val janCashSale = SaleEntity(
            id = "s-jan",
            shopId = "s1",
            sellerId = "u1",
            customerId = "c1",
            customerName = "Rahim",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 2.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 100.0,
            totalAmount = 300.0,
            paidAmount = 300.0,
            dueAmount = 0.0,
            profitAmount = 100.0,
            paymentType = "CASH",
            saleDate = "2026-01-10",
            saleTime = "10:00 AM"
        )
        val mayPartialSale = SaleEntity(
            id = "s-may-p",
            shopId = "s1",
            sellerId = "u1",
            customerId = "c1",
            customerName = "Rahim",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 4.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 100.0,
            totalAmount = 600.0,
            paidAmount = 200.0,
            dueAmount = 400.0,
            profitAmount = 200.0,
            paymentType = "PARTIAL",
            saleDate = "2026-05-12",
            saleTime = "11:00 AM"
        )
        val mayDueSale = SaleEntity(
            id = "s-may-d",
            shopId = "s1",
            sellerId = "u1",
            customerId = "c2",
            customerName = "Karim",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 3.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 100.0,
            totalAmount = 450.0,
            paidAmount = 0.0,
            dueAmount = 450.0,
            profitAmount = 150.0,
            paymentType = "DUE",
            saleDate = "2026-05-20",
            saleTime = "03:00 PM"
        )
        val prevYearSale = janCashSale.copy(id = "s-2025", saleDate = "2025-12-01", totalAmount = 999.0, paidAmount = 999.0)

        val saleItems = listOf(
            SaleItemEntity(id = "i1", saleId = "s-jan", shopId = "s1", productId = "pa", productName = "Amistar Top", unit = "পিস", quantity = 2.0, defaultSellingPrice = 150.0, actualSalePrice = 150.0, purchasePrice = 100.0, subtotal = 300.0, profitAmount = 100.0),
            SaleItemEntity(id = "i2", saleId = "s-may-p", shopId = "s1", productId = "pa", productName = "Amistar Top", unit = "পিস", quantity = 4.0, defaultSellingPrice = 150.0, actualSalePrice = 150.0, purchasePrice = 100.0, subtotal = 600.0, profitAmount = 200.0),
            SaleItemEntity(id = "i3", saleId = "s-may-d", shopId = "s1", productId = "pa", productName = "Amistar Top", unit = "পিস", quantity = 3.0, defaultSellingPrice = 150.0, actualSalePrice = 150.0, purchasePrice = 100.0, subtotal = 450.0, profitAmount = 150.0),
            SaleItemEntity(id = "i4", saleId = "s-2025", shopId = "s1", productId = "pa", productName = "Amistar Top", unit = "পিস", quantity = 5.0, defaultSellingPrice = 150.0, actualSalePrice = 150.0, purchasePrice = 100.0, subtotal = 999.0, profitAmount = 499.0)
        )
        val payments = listOf(
            CustomerPaymentEntity(id = "pay-jun", shopId = "s1", customerId = "c1", amount = 150.0, paymentDate = "2026-06-02", paymentTime = "01:00 PM")
        )
        val movements = listOf(
            StockMovementEntity(
                id = "mv-mar",
                shopId = "s1",
                productId = "pa",
                productName = "Amistar Top",
                companyName = "Syngenta",
                movementType = "STOCK_RECEIVED",
                quantityChange = 12.0,
                previousStock = 0.0,
                newStock = 12.0,
                unitPurchasePrice = 100.0,
                totalValue = 1200.0,
                movementDate = "2026-03-08",
                movementTime = "09:30 AM"
            )
        )
        val allSales = listOf(janCashSale, mayPartialSale, mayDueSale, prevYearSale)
        val allCustomers = listOf(cust1, cust2)
        val allProducts = listOf(prodA)

        fun computeFor(
            type: com.example.data.repository.DashboardMetricType,
            month: Int? = null,
            year: Int = 2026
        ) = com.example.data.repository.DashboardMetricReportCalculator.compute(
            metricType = type,
            selectedYear = year,
            selectedMonth = month,
            sales = allSales,
            saleItems = saleItems,
            payments = payments,
            movements = movements,
            customers = allCustomers,
            products = allProducts,
            strings = strings,
            nowMs = nowMs
        )

        // 1. SALES: Jan=300, May=1050, Yearly=1350, Jan-Dec 12 ordered months
        val salesReport = computeFor(com.example.data.repository.DashboardMetricType.SALES)
        assertEquals((1..12).toList(), salesReport.monthlyRows.map { it.month })
        assertEquals(1350.0, salesReport.yearlyTotal, 0.001)
        assertEquals(300.0, salesReport.monthlyRows[0].primaryAmount, 0.001) // Jan
        assertEquals(0.0, salesReport.monthlyRows[1].primaryAmount, 0.001)   // Feb
        assertEquals(1050.0, salesReport.monthlyRows[4].primaryAmount, 0.001) // May
        assertEquals(3, salesReport.records.size)
        assertTrue(salesReport.availableYears.containsAll(listOf(2026, 2025)))

        val mayOnlySales = computeFor(com.example.data.repository.DashboardMetricType.SALES, month = 5)
        assertEquals(2, mayOnlySales.records.size)

        // 2. CASH: Jan=300, May=200 (partial paid), Jun=150 (due collection) => Yearly=650
        val cashReport = computeFor(com.example.data.repository.DashboardMetricType.CASH)
        assertEquals(650.0, cashReport.yearlyTotal, 0.001)
        assertEquals(150.0, cashReport.yearlySecondaryTotal, 0.001)
        assertEquals(150.0, cashReport.monthlyRows[5].primaryAmount, 0.001) // Jun
        assertEquals(3, cashReport.records.size) // Jan cash, May partial, Jun payment

        // 3. DUE: May = 400 + 450 = 850
        val dueReport = computeFor(com.example.data.repository.DashboardMetricType.DUE)
        assertEquals(850.0, dueReport.yearlyTotal, 0.001)
        assertEquals(2, dueReport.records.size)

        // 4. PARTIAL: May partial paid = 200
        val partialReport = computeFor(com.example.data.repository.DashboardMetricType.PARTIAL)
        assertEquals(200.0, partialReport.yearlyTotal, 0.001)
        assertEquals(1, partialReport.records.size)

        // 5. PRODUCTS_SOLD_QTY: Jan=2, May=7 => Yearly=9
        val qtyReport = computeFor(com.example.data.repository.DashboardMetricType.PRODUCTS_SOLD_QTY)
        assertEquals(9.0, qtyReport.yearlyTotal, 0.001)
        assertEquals(2.0, qtyReport.monthlyRows[0].primaryAmount, 0.001)
        assertEquals(7.0, qtyReport.monthlyRows[4].primaryAmount, 0.001)

        // 6. SALES_COUNT: Yearly=3 (Jan=1, May=2)
        val countReport = computeFor(com.example.data.repository.DashboardMetricType.SALES_COUNT)
        assertEquals(3.0, countReport.yearlyTotal, 0.001)
        assertEquals(1.0, countReport.monthlyRows[0].primaryAmount, 0.001)
        assertEquals(2.0, countReport.monthlyRows[4].primaryAmount, 0.001)

        // 7. STOCK_IN: March=1200
        val stockInReport = computeFor(com.example.data.repository.DashboardMetricType.STOCK_IN)
        assertEquals(1200.0, stockInReport.yearlyTotal, 0.001)
        assertEquals(1200.0, stockInReport.monthlyRows[2].primaryAmount, 0.001) // Mar
        assertEquals(1, stockInReport.records.size)

        // 8. TOTAL_STOCK: Live stock=1000, yearly secondary stock-in=1200
        val totalStockReport = computeFor(com.example.data.repository.DashboardMetricType.TOTAL_STOCK)
        assertEquals(1000.0, totalStockReport.yearlyTotal, 0.001)
        assertEquals(1200.0, totalStockReport.yearlySecondaryTotal, 0.001)
        assertEquals(1, totalStockReport.records.size)

        // 9. CUSTOMERS: Total=2, May active buyers=2 (Rahim + Karim)
        val customersReport = computeFor(com.example.data.repository.DashboardMetricType.CUSTOMERS)
        assertEquals(2.0, customersReport.yearlyTotal, 0.001)
        assertEquals(2.0, customersReport.monthlyRows[4].primaryAmount, 0.001) // May
        assertEquals(2, customersReport.records.size)

        // 10. TOTAL_CUSTOMER_DUE: Live customer due=400, yearly collected=150
        val totalDueReport = computeFor(com.example.data.repository.DashboardMetricType.TOTAL_CUSTOMER_DUE)
        assertEquals(400.0, totalDueReport.yearlyTotal, 0.001)
        assertEquals(150.0, totalDueReport.yearlySecondaryTotal, 0.001)
        assertEquals(1, totalDueReport.records.size) // Only cust1 has due > 0
    }

    @Test
    fun `bangla and english date selector and monthly card strings are populated`() {
        val bn = com.example.core.stringsFor(com.example.core.AppLanguage.BN)
        val en = com.example.core.stringsFor(com.example.core.AppLanguage.EN)

        assertEquals("এই মাসের বিক্রি", bn.thisMonthSalesLabel)
        assertEquals("এই মাসের নগদ", bn.thisMonthCashLabel)
        assertEquals("এই মাসের বাকি", bn.thisMonthDueLabel)
        assertEquals("এই মাসের আংশিক জমা", bn.thisMonthPartialLabel)
        assertEquals("এই মাসের পরিমাণ", bn.thisMonthQtyLabel)
        assertEquals("এই মাসের বিক্রির সংখ্যা", bn.thisMonthSalesCountLabel)
        assertEquals("এই মাসের স্টক ইন", bn.thisMonthStockInLabel)
        assertEquals("এই মাসের জমা", bn.thisMonthDueCollectedLabel)
        assertEquals("এই মাসের ক্রেতা", bn.thisMonthCustomersLabel)
        assertTrue(bn.yearlySummaryTitle.isNotBlank())
        assertTrue(bn.janToDecReportTitle.isNotBlank())
        assertTrue(bn.detailedTransactionsTitle.isNotBlank())
        assertTrue(bn.allMonthsLabel.isNotBlank())
        assertTrue(bn.noTransactionsInPeriod.isNotBlank())
        assertTrue(bn.transactionsLabel.isNotBlank())

        assertEquals("This Month Sales", en.thisMonthSalesLabel)
        assertEquals("January", Formatters.formatMonthName(1, com.example.core.AppLanguage.EN))
        assertEquals("ডিসেম্বর", Formatters.formatMonthName(12, com.example.core.AppLanguage.BN))
        assertEquals("২০২৬", Formatters.formatYearNumber(2026, com.example.core.AppLanguage.BN))
    }

    @Test
    fun `customer phone dialer helpers validate callable numbers and normalize dialable strings`() {
        assertTrue(Formatters.isCallablePhone("01712345678"))
        assertTrue(Formatters.isCallablePhone("+8801712-345678"))
        assertTrue(Formatters.isCallablePhone("০১৭১২৩৪৫৬৭৮"))
        assertTrue(Formatters.isCallablePhone("16263"))

        assertFalse(Formatters.isCallablePhone(null))
        assertFalse(Formatters.isCallablePhone(""))
        assertFalse(Formatters.isCallablePhone("   "))
        assertFalse(Formatters.isCallablePhone("---"))
        assertFalse(Formatters.isCallablePhone("abc"))
        assertFalse(Formatters.isCallablePhone("123"))

        assertEquals("01712345678", Formatters.dialablePhoneNumber("০১৭১২-৩৪৫ ৬৭৮"))
        assertEquals("+8801712345678", Formatters.dialablePhoneNumber("+880 1712-345678"))
        assertEquals("", Formatters.dialablePhoneNumber("   "))
        assertEquals("", Formatters.dialablePhoneNumber("N/A"))
    }

    @Test
    fun `customer search query helper matches names, bangla digits, and normalized phone numbers`() {
        assertTrue(Formatters.matchesCustomerQuery("রহিম মিয়া", "01712345678", ""))
        assertTrue(Formatters.matchesCustomerQuery("Rahim Mia", "01712345678", "rahim"))
        assertTrue(Formatters.matchesCustomerQuery("Rahim Mia", "01712345678", "12345"))
        assertTrue(Formatters.matchesCustomerQuery("রহিম মিয়া", "01712-345678", "০১৭১২"))
        assertTrue(Formatters.matchesCustomerQuery("Karim", "+8801811223344", "01811"))

        assertFalse(Formatters.matchesCustomerQuery("Rahim Mia", "01712345678", "karim"))
        assertFalse(Formatters.matchesCustomerQuery("Rahim Mia", "", "019"))
    }

    @Test
    fun `homepage product entry labels and customer management strings match requirements`() {
        val bn = com.example.core.stringsFor(com.example.core.AppLanguage.BN)
        val en = com.example.core.stringsFor(com.example.core.AppLanguage.EN)

        assertEquals("পণ্য এন্ট্রি", bn.stockEntry)
        assertEquals("Product Entry", en.stockEntry)
        assertEquals("আজকে পণ্য এন্ট্রি", bn.todayStockIn)
        assertEquals("Today's Product Entry", en.todayStockIn)

        assertFalse(bn.stockEntry.contains("মাল ঢোকানো"))
        assertFalse(bn.todayStockIn.contains("মাল ঢুকেছে"))

        assertTrue(bn.callCustomerDesc.isNotBlank())
        assertTrue(bn.noPhoneNumber.isNotBlank())
        assertTrue(bn.dueStatusDue.isNotBlank())
        assertTrue(bn.dueStatusPaid.isNotBlank())
        assertTrue(bn.togglePurchasePriceDesc.isNotBlank())
        assertTrue(bn.addServiceSectionTitle.isNotBlank())

        assertTrue(en.callCustomerDesc.isNotBlank())
        assertTrue(en.noPhoneNumber.isNotBlank())
        assertTrue(en.dueStatusDue.isNotBlank())
        assertTrue(en.dueStatusPaid.isNotBlank())
        assertTrue(en.togglePurchasePriceDesc.isNotBlank())
        assertTrue(en.addServiceSectionTitle.isNotBlank())
    }

    @Test
    fun `business report calculator computes daily, monthly, and yearly reports with accurate COGS profit loss and zero double counting`() {
        val nowMs = Formatters.parseIsoMillis("2026-06-15T12:00:00Z")!!
        val strings = com.example.core.stringsFor(com.example.core.AppLanguage.EN)

        val prodA = ShopProductEntity(
            id = "pa",
            shopId = "s1",
            companyName = "Syngenta",
            productName = "Amistar Top",
            packageSize = "100ml",
            unit = "pcs",
            purchasePrice = 100.0,
            sellingPrice = 150.0,
            quantity = 10.0
        )
        val cust1 = CustomerEntity(
            id = "c1",
            shopId = "s1",
            name = "Rahim",
            totalPurchase = 1200.0,
            totalPaid = 700.0,
            totalDue = 500.0
        )

        // Day 1 (2026-06-15): Profitable day
        // Sale 1: 4 units @ 150 = 600 revenue, COGS = 4 * 100 = 400 -> gross = 200. Partial paid = 250, due = 350.
        // Due payment collected on 2026-06-15 = 150.
        // Cash received = 250 + 150 = 400 (outstanding credit 350 NOT counted as cash).
        // Stock added on 2026-06-15 = 1000 (inventory added, NOT subtracted as operating expense!).
        // Shop expense on 2026-06-15 = 50.
        // Net Profit = 600 - 400 - 50 = 150 -> totalProfit = 150, totalLoss = 0.
        val saleProfitDay = SaleEntity(
            id = "s-jun-15",
            shopId = "s1",
            sellerId = "u1",
            customerId = "c1",
            customerName = "Rahim",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 4.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 400.0,
            totalAmount = 600.0,
            paidAmount = 250.0,
            dueAmount = 350.0,
            profitAmount = 200.0,
            paymentType = "PARTIAL",
            saleDate = "2026-06-15",
            saleTime = "10:00 AM"
        )
        val itemProfitDay = SaleItemEntity(
            id = "si-jun-15",
            saleId = "s-jun-15",
            shopId = "s1",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            packageSize = "100ml",
            unit = "pcs",
            quantity = 4.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 100.0,
            subtotal = 600.0,
            profitAmount = 200.0
        )

        // Day 2 (2026-06-10): Loss day (expenses exceed gross profit!)
        // Sale 2: 2 units @ 150 = 300 revenue, COGS = 2 * 100 = 200 -> gross = 100. DUE sale (0 cash, 300 due).
        // Shop expense on 2026-06-10 = 180.
        // Net Result = 300 - 200 - 180 = -80 -> totalProfit = 0, totalLoss = 80.
        val saleLossDay = SaleEntity(
            id = "s-jun-10",
            shopId = "s1",
            sellerId = "u1",
            customerId = "c1",
            customerName = "Rahim",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 2.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 200.0,
            totalAmount = 300.0,
            paidAmount = 0.0,
            dueAmount = 300.0,
            profitAmount = 100.0,
            paymentType = "DUE",
            saleDate = "2026-06-10",
            saleTime = "02:00 PM"
        )
        val itemLossDay = SaleItemEntity(
            id = "si-jun-10",
            saleId = "s-jun-10",
            shopId = "s1",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            packageSize = "100ml",
            unit = "pcs",
            quantity = 2.0,
            defaultSellingPrice = 150.0,
            actualSalePrice = 150.0,
            purchasePrice = 100.0,
            subtotal = 300.0,
            profitAmount = 100.0
        )

        // Earlier month in 2026 (2026-03-05): CASH sale 500, COGS 350 -> gross 150, expense 50 -> net 100.
        val saleMarch = SaleEntity(
            id = "s-mar-05",
            shopId = "s1",
            sellerId = "u1",
            productId = "pa",
            companyName = "Syngenta",
            productName = "Amistar Top",
            quantity = 3.0,
            defaultSellingPrice = 500.0,
            actualSalePrice = 500.0,
            purchasePrice = 350.0,
            totalAmount = 500.0,
            paidAmount = 500.0,
            dueAmount = 0.0,
            profitAmount = 150.0,
            paymentType = "CASH",
            saleDate = "2026-03-05",
            saleTime = "09:00 AM"
        )

        // Previous year (2025-12-20): must be excluded from 2026 reports
        val salePrevYear = saleMarch.copy(id = "s-2025", saleDate = "2025-12-20", totalAmount = 999.0, paidAmount = 999.0)

        val payments = listOf(
            CustomerPaymentEntity(
                id = "pay-jun-15",
                shopId = "s1",
                customerId = "c1",
                amount = 150.0,
                paymentDate = "2026-06-15",
                paymentTime = "05:00 PM"
            )
        )
        val movements = listOf(
            StockMovementEntity(
                id = "mv-jun-15",
                shopId = "s1",
                productId = "pa",
                productName = "Amistar Top",
                companyName = "Syngenta",
                movementType = "STOCK_RECEIVED",
                quantityChange = 10.0,
                previousStock = 0.0,
                newStock = 10.0,
                unitPurchasePrice = 100.0,
                totalValue = 1000.0,
                movementDate = "2026-06-15",
                movementTime = "09:00 AM"
            )
        )
        val expenses = listOf(
            ExpenseEntity(id = "exp-jun-15", shopId = "s1", name = "Tea & Transport", amount = 50.0, expenseDate = "2026-06-15"),
            ExpenseEntity(id = "exp-jun-10", shopId = "s1", name = "Shop Rent", amount = 180.0, expenseDate = "2026-06-10"),
            ExpenseEntity(id = "exp-mar-05", shopId = "s1", name = "Electricity", amount = 50.0, expenseDate = "2026-03-05")
        )

        val allSales = listOf(saleProfitDay, saleLossDay, saleMarch, salePrevYear)
        val allItems = listOf(itemProfitDay, itemLossDay)

        // 1. Daily Report on Profit Day (2026-06-15)
        val dailyProfitState = com.example.data.repository.BusinessReportCalculator.compute(
            mode = com.example.data.repository.ReportPeriodMode.DAILY,
            selectedDate = "2026-06-15",
            selectedYear = 2026,
            selectedMonth = 6,
            sales = allSales,
            saleItems = allItems,
            payments = payments,
            movements = movements,
            expenses = expenses,
            customers = listOf(cust1),
            products = listOf(prodA),
            strings = strings,
            nowMs = nowMs
        )
        assertEquals(1000.0, dailyProfitState.metrics.totalProductsAddedValue, 0.001)
        assertEquals(600.0, dailyProfitState.metrics.totalSalesRevenue, 0.001)
        assertEquals(400.0, dailyProfitState.metrics.costOfGoodsSold, 0.001)
        assertEquals(400.0, dailyProfitState.metrics.totalCashReceived, 0.001) // 250 + 150
        assertEquals(350.0, dailyProfitState.metrics.totalOutstandingCredit, 0.001)
        assertEquals(50.0, dailyProfitState.metrics.totalExpenses, 0.001)
        assertEquals(150.0, dailyProfitState.metrics.totalProfit, 0.001)
        assertEquals(0.0, dailyProfitState.metrics.totalLoss, 0.001)
        assertEquals(4, dailyProfitState.dailyTransactions.size) // 1 sale + 1 payment + 1 expense + 1 stock-in

        // 2. Daily Report on Loss Day (2026-06-10)
        val dailyLossState = com.example.data.repository.BusinessReportCalculator.compute(
            mode = com.example.data.repository.ReportPeriodMode.DAILY,
            selectedDate = "2026-06-10",
            selectedYear = 2026,
            selectedMonth = 6,
            sales = allSales,
            saleItems = allItems,
            payments = payments,
            movements = movements,
            expenses = expenses,
            customers = listOf(cust1),
            products = listOf(prodA),
            strings = strings,
            nowMs = nowMs
        )
        assertEquals(300.0, dailyLossState.metrics.totalSalesRevenue, 0.001)
        assertEquals(200.0, dailyLossState.metrics.costOfGoodsSold, 0.001)
        assertEquals(0.0, dailyLossState.metrics.totalCashReceived, 0.001) // DUE sale -> 0 cash
        assertEquals(300.0, dailyLossState.metrics.totalOutstandingCredit, 0.001)
        assertEquals(180.0, dailyLossState.metrics.totalExpenses, 0.001)
        assertEquals(0.0, dailyLossState.metrics.totalProfit, 0.001)
        assertEquals(80.0, dailyLossState.metrics.totalLoss, 0.001)

        // 3. Monthly Report (June 2026)
        // Sales = 600 + 300 = 900; COGS = 400 + 200 = 600; Cash = 250 + 150 = 400;
        // Credit = 350 + 300 = 650; Expenses = 50 + 180 = 230; Net = 900 - 600 - 230 = 70 profit.
        val monthlyState = com.example.data.repository.BusinessReportCalculator.compute(
            mode = com.example.data.repository.ReportPeriodMode.MONTHLY,
            selectedDate = "2026-06-15",
            selectedYear = 2026,
            selectedMonth = 6,
            sales = allSales,
            saleItems = allItems,
            payments = payments,
            movements = movements,
            expenses = expenses,
            customers = listOf(cust1),
            products = listOf(prodA),
            strings = strings,
            nowMs = nowMs
        )
        assertEquals(900.0, monthlyState.metrics.totalSalesRevenue, 0.001)
        assertEquals(600.0, monthlyState.metrics.costOfGoodsSold, 0.001)
        assertEquals(400.0, monthlyState.metrics.totalCashReceived, 0.001)
        assertEquals(650.0, monthlyState.metrics.totalOutstandingCredit, 0.001)
        assertEquals(230.0, monthlyState.metrics.totalExpenses, 0.001)
        assertEquals(70.0, monthlyState.metrics.totalProfit, 0.001)
        assertEquals(0.0, monthlyState.metrics.totalLoss, 0.001)
        assertEquals(listOf("2026-06-15", "2026-06-10"), monthlyState.dailyBreakdownInMonth.map { it.date })

        // 4. Yearly Report (2026) -> includes March + June, excludes 2025
        // Sales = 900 + 500 = 1400; COGS = 600 + 350 = 950; Expenses = 230 + 50 = 280; Net = 1400 - 950 - 280 = 170 profit.
        val yearlyState = com.example.data.repository.BusinessReportCalculator.compute(
            mode = com.example.data.repository.ReportPeriodMode.YEARLY,
            selectedDate = "2026-06-15",
            selectedYear = 2026,
            selectedMonth = 6,
            sales = allSales,
            saleItems = allItems,
            payments = payments,
            movements = movements,
            expenses = expenses,
            customers = listOf(cust1),
            products = listOf(prodA),
            strings = strings,
            nowMs = nowMs
        )
        assertEquals((1..12).toList(), yearlyState.monthlyBreakdownInYear.map { it.month })
        assertEquals(1400.0, yearlyState.metrics.totalSalesRevenue, 0.001)
        assertEquals(950.0, yearlyState.metrics.costOfGoodsSold, 0.001)
        assertEquals(280.0, yearlyState.metrics.totalExpenses, 0.001)
        assertEquals(170.0, yearlyState.metrics.totalProfit, 0.001)
        assertEquals(0.0, yearlyState.metrics.totalLoss, 0.001)
        assertEquals(500.0, yearlyState.monthlyBreakdownInYear[2].metrics.totalSalesRevenue, 0.001) // March
        assertEquals(900.0, yearlyState.monthlyBreakdownInYear[5].metrics.totalSalesRevenue, 0.001) // June
    }

    @Test
    fun `hisabnir branding and reports strings are localized cleanly in bangla and english`() {
        val bn = com.example.core.stringsFor(com.example.core.AppLanguage.BN)
        val en = com.example.core.stringsFor(com.example.core.AppLanguage.EN)

        assertEquals("Hisabify", bn.appName)
        assertEquals("Hisabify", en.appName)
        assertEquals("দৈনিক রিপোর্ট", bn.dailyReportTitle)
        assertEquals("মাসিক রিপোর্ট", bn.monthlyReportTitle)
        assertEquals("বার্ষিক রিপোর্ট", bn.yearlyReportTitle)
        assertEquals("Daily Report", en.dailyReportTitle)
        assertEquals("Monthly Report", en.monthlyReportTitle)
        assertEquals("Yearly Report", en.yearlyReportTitle)
        assertTrue(bn.totalProfitLabel.isNotBlank())
        assertTrue(bn.totalLossLabel.isNotBlank())
        assertTrue(en.totalProfitLabel.isNotBlank())
        assertTrue(en.totalLossLabel.isNotBlank())
    }

    @Test
    fun `top feedback notification constant and state models support timed auto dismiss and types`() {
        assertEquals(2000L, com.example.ui.theme.FEEDBACK_AUTO_DISMISS_MS)
        assertEquals(
            setOf(
                com.example.ui.theme.FeedbackType.SUCCESS,
                com.example.ui.theme.FeedbackType.ERROR,
                com.example.ui.theme.FeedbackType.WARNING
            ),
            com.example.ui.theme.FeedbackType.entries.toSet()
        )

        val defaultRetailerFeedback = com.example.ui.retailer.RetailerUiFeedback()
        assertFalse(defaultRetailerFeedback.isBusy)
        assertNull(defaultRetailerFeedback.message)
        assertEquals(com.example.ui.theme.FeedbackType.SUCCESS, defaultRetailerFeedback.type)
        assertEquals(0L, defaultRetailerFeedback.id)

        val warningAdminFeedback = com.example.admin.AdminAuthAndUiFeedback(
            message = "সতর্কতা",
            type = com.example.ui.theme.FeedbackType.WARNING,
            id = 42L
        )
        assertEquals(com.example.ui.theme.FeedbackType.WARNING, warningAdminFeedback.type)
        assertFalse(warningAdminFeedback.isError)
        assertEquals(42L, warningAdminFeedback.id)

        val errorAuthState = com.example.ui.auth.AuthUiState(
            errorMessage = "ত্রুটি",
            feedbackType = com.example.ui.theme.FeedbackType.ERROR,
            feedbackId = 7L
        )
        assertEquals(com.example.ui.theme.FeedbackType.ERROR, errorAuthState.feedbackType)
        assertEquals(7L, errorAuthState.feedbackId)
    }

    @Test
    fun `shop repository computeReport aggregates sales payments stockIn profit loss and breakdowns`() {
        val createdAtIso = "2026-07-10T10:00:00Z"
        val products = listOf(
            ShopProductEntity(
                id = "p1",
                shopId = "s1",
                companyName = "Syngenta",
                productName = "Amistar Top",
                packageSize = "100ml",
                purchasePrice = 100.0,
                sellingPrice = 150.0,
                quantity = 20.0
            ),
            ShopProductEntity(
                id = "p2",
                shopId = "s1",
                companyName = "Bayer",
                productName = "Nativo",
                packageSize = "50g",
                purchasePrice = 200.0,
                sellingPrice = 250.0,
                quantity = 5.0
            )
        )
        val customers = listOf(
            CustomerEntity(id = "c1", shopId = "s1", name = "Karim", totalDue = 450.0)
        )
        val sales = listOf(
            SaleEntity(
                id = "s1",
                shopId = "s1",
                sellerId = "u1",
                sellerName = "Owner",
                customerId = "c1",
                customerName = "Karim",
                productId = "p1",
                companyName = "Syngenta",
                productName = "Amistar Top",
                quantity = 3.0,
                defaultSellingPrice = 150.0,
                actualSalePrice = 150.0,
                purchasePrice = 300.0,
                totalAmount = 450.0,
                paidAmount = 450.0,
                dueAmount = 0.0,
                profitAmount = 150.0,
                paymentType = "CASH",
                saleDate = "2026-07-10",
                saleTime = "10:00 AM",
                createdAt = createdAtIso
            ),
            SaleEntity(
                id = "s2",
                shopId = "s1",
                sellerId = "u2",
                sellerName = "Rahim Salesman",
                customerId = "c1",
                customerName = "Karim",
                productId = "p2",
                companyName = "Bayer",
                productName = "Nativo",
                quantity = 2.0,
                defaultSellingPrice = 250.0,
                actualSalePrice = 250.0,
                purchasePrice = 400.0,
                totalAmount = 500.0,
                paidAmount = 200.0,
                dueAmount = 300.0,
                profitAmount = 100.0,
                paymentType = "PARTIAL",
                saleDate = "2026-07-10",
                saleTime = "11:30 AM",
                createdAt = createdAtIso
            )
        )
        val saleItems = listOf(
            SaleItemEntity(
                id = "si1",
                saleId = "s1",
                shopId = "s1",
                productId = "p1",
                companyName = "Syngenta",
                productName = "Amistar Top",
                packageSize = "100ml",
                unit = "pcs",
                quantity = 3.0,
                defaultSellingPrice = 150.0,
                actualSalePrice = 150.0,
                purchasePrice = 100.0,
                subtotal = 450.0,
                profitAmount = 150.0,
                createdAt = createdAtIso
            ),
            SaleItemEntity(
                id = "si2",
                saleId = "s2",
                shopId = "s1",
                productId = "p2",
                companyName = "Bayer",
                productName = "Nativo",
                packageSize = "50g",
                unit = "pcs",
                quantity = 2.0,
                defaultSellingPrice = 250.0,
                actualSalePrice = 250.0,
                purchasePrice = 200.0,
                subtotal = 500.0,
                profitAmount = 100.0,
                createdAt = createdAtIso
            )
        )
        val payments = listOf(
            CustomerPaymentEntity(
                id = "pay1",
                shopId = "s1",
                customerId = "c1",
                amount = 120.0,
                paymentDate = "2026-07-10",
                paymentTime = "01:00 PM",
                createdAt = createdAtIso
            ),
            CustomerPaymentEntity(
                id = "pay-outside",
                shopId = "s1",
                customerId = "c1",
                amount = 999.0,
                paymentDate = "2026-07-01",
                paymentTime = "01:00 PM",
                createdAt = "2026-07-01T10:00:00Z"
            )
        )
        val movements = listOf(
            StockMovementEntity(
                id = "mv1",
                shopId = "s1",
                productId = "p1",
                productName = "Amistar Top",
                companyName = "Syngenta",
                movementType = "STOCK_RECEIVED",
                quantityChange = 5.0,
                previousStock = 15.0,
                newStock = 20.0,
                unitPurchasePrice = 100.0,
                totalValue = 0.0, // exercises fallback: abs(quantityChange) * unitPurchasePrice
                movementDate = "2026-07-10",
                movementTime = "09:00 AM",
                createdAt = createdAtIso
            )
        )
        val expenses = listOf(
            ExpenseEntity(
                id = "exp1",
                shopId = "s1",
                name = "Transport",
                amount = 300.0, // exceeds 250 profit -> netProfit = -50
                expenseDate = "2026-07-10",
                createdAt = createdAtIso
            )
        )

        val summary = ShopRepository.computeReport(
            sales = sales,
            movements = movements,
            expenses = expenses,
            customers = customers,
            products = products,
            startDate = "2026-07-10",
            endDate = "2026-07-10",
            saleItems = saleItems,
            payments = payments
        )

        assertEquals(2, summary.salesCount)
        assertEquals(950.0, summary.totalSales, 0.001)
        assertEquals(450.0, summary.cashSales, 0.001)
        assertEquals(300.0, summary.dueSales, 0.001)
        assertEquals(200.0, summary.partialCollected, 0.001)
        assertEquals(120.0, summary.dueCollected, 0.001)
        assertEquals(500.0, summary.totalStockIn, 0.001)
        assertEquals(250.0, summary.totalProfit, 0.001)
        assertEquals(300.0, summary.totalExpenses, 0.001)
        assertEquals(-50.0, summary.netProfit, 0.001)
        assertEquals(450.0, summary.totalCustomerDue, 0.001)
        assertEquals(3000.0, summary.totalStockValue, 0.001)

        assertEquals(2, summary.topProducts.size)
        assertEquals("Nativo (50g)", summary.topProducts[0].label)
        assertEquals(500.0, summary.topProducts[0].amount, 0.001)
        assertEquals("Amistar Top (100ml)", summary.topProducts[1].label)

        assertEquals(2, summary.companySales.size)
        assertEquals("Bayer", summary.companySales[0].label)
        assertEquals("Syngenta", summary.companySales[1].label)

        assertEquals(2, summary.salesmanSales.size)
        assertEquals("Rahim Salesman", summary.salesmanSales[0].label)
        assertEquals(500.0, summary.salesmanSales[0].amount, 0.001)
        assertEquals("Owner", summary.salesmanSales[1].label)
    }

    @Test
    fun `admin user phone validation rejects email fallbacks and prepares tel dialer numbers`() {
        assertTrue(Formatters.isCallablePhone("+8801712345678"))
        assertTrue(Formatters.isCallablePhone("01712-345678"))
        assertEquals("+8801712345678", Formatters.dialablePhoneNumber("+880 1712-345678"))
        assertEquals("01712345678", Formatters.dialablePhoneNumber("01712-345678"))

        // Fallback email stored in phone column must never be treated as callable phone
        assertFalse(Formatters.isCallablePhone("p8801712345678@hisabkhata.app"))
        assertEquals("", Formatters.dialablePhoneNumber("p8801712345678@hisabkhata.app"))
        assertFalse(Formatters.isCallablePhone("admin@example.com"))
        assertFalse(Formatters.isCallablePhone(""))
        assertFalse(Formatters.isCallablePhone("123"))
    }

    @Test
    fun `admin account progress computation stays synchronized with subscription status and percentages`() {
        val activeHealthy = com.example.data.remote.AdminAccountDto(
            userId = "u1",
            fullName = "John",
            phone = "+8801712345678",
            subscriptionStatus = "active",
            remainingDays = 275,
            progressPercent = 75.4
        )
        val healthyState = com.example.admin.computeAdminAccountProgress(activeHealthy)
        assertEquals("active", healthyState.statusKey)
        assertEquals(0.754f, healthyState.progressFraction, 0.001f)
        assertEquals(75, healthyState.percentInt)
        assertEquals(275, healthyState.remainingDays)
        assertEquals("Active", healthyState.statusLabel)
        assertEquals("active", healthyState.barColorKey)

        val nearingExpiry = activeHealthy.copy(remainingDays = 25, progressPercent = 6.8)
        val nearingState = com.example.admin.computeAdminAccountProgress(nearingExpiry)
        assertEquals(7, nearingState.percentInt)
        assertEquals("Active • Nearing Expiry", nearingState.statusLabel)
        assertEquals("warning", nearingState.barColorKey)

        val expiringSoon = activeHealthy.copy(remainingDays = 10, progressPercent = 2.7)
        val soonState = com.example.admin.computeAdminAccountProgress(expiringSoon)
        assertEquals(3, soonState.percentInt)
        assertEquals("Active • Expiring Soon", soonState.statusLabel)
        assertEquals("critical", soonState.barColorKey)

        // Non-active statuses must always synchronize to 0% and 0 remaining days
        val expired = activeHealthy.copy(subscriptionStatus = "expired", remainingDays = 5, progressPercent = 12.0)
        val expiredState = com.example.admin.computeAdminAccountProgress(expired)
        assertEquals(0f, expiredState.progressFraction, 0.0001f)
        assertEquals(0, expiredState.percentInt)
        assertEquals(0, expiredState.remainingDays)
        assertEquals("Expired", expiredState.statusLabel)
        assertEquals("critical", expiredState.barColorKey)

        val pending = activeHealthy.copy(subscriptionStatus = "pending", remainingDays = 0, progressPercent = 0.0)
        val pendingState = com.example.admin.computeAdminAccountProgress(pending)
        assertEquals(0, pendingState.percentInt)
        assertEquals("Pending Approval", pendingState.statusLabel)
        assertEquals("warning", pendingState.barColorKey)

        val rejected = activeHealthy.copy(subscriptionStatus = "rejected")
        assertEquals("Rejected", com.example.admin.computeAdminAccountProgress(rejected).statusLabel)

        val blocked = activeHealthy.copy(subscriptionStatus = "blocked")
        assertEquals("Blocked", com.example.admin.computeAdminAccountProgress(blocked).statusLabel)
    }
}





