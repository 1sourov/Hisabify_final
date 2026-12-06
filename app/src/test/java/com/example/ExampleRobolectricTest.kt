package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppLanguage
import com.example.core.Formatters
import com.example.core.stringsFor
import com.example.data.local.*
import com.example.data.remote.SupabaseClient
import com.example.data.repository.ShopRepository
import com.example.data.sync.ConnectivityObserver
import com.example.data.sync.SyncManager
import com.example.ui.retailer.ProductEntryScreen
import com.example.ui.retailer.ProductPrefill
import com.example.ui.retailer.RetailerViewModel
import com.example.ui.theme.HisabKhataTheme
import com.example.ui.theme.PurchasePriceToggleRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: HisabKhataDatabase
    private lateinit var prefs: PreferencesManager
    private lateinit var repo: ShopRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HisabKhataDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesManager(context)
        val client = SupabaseClient(prefs)
        val connectivity = ConnectivityObserver(context)
        val syncManager = SyncManager(db, prefs, client, connectivity)
        repo = ShopRepository(db, prefs, client, syncManager)

        runBlocking {
            prefs.saveSession(
                UserSession(
                    accessToken = "test_token",
                    userId = "owner_1",
                    fullName = "Rahim Uddin",
                    phone = "01711111111",
                    role = "OWNER",
                    shopId = "shop_1",
                    shopName = "Rahim Agro",
                    accountStatus = "ACTIVE",
                    allowNegativeStock = false
                )
            )
        }
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `app name matches Hisabify`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("Hisabify", appName)
    }

    @Test
    fun `purchase price eye toggle hides by default reveals on click and hides again`() {
        composeTestRule.setContent {
            HisabKhataTheme {
                PurchasePriceToggleRow(label = "Purchase Price", purchasePrice = 280.0)
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("••••••").assertIsDisplayed()

        composeTestRule.onNodeWithTag("purchase_price_eye_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("৳280").assertIsDisplayed()

        composeTestRule.onNodeWithTag("purchase_price_eye_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("••••••").assertIsDisplayed()
    }

    @Test
    fun `offline sale reduces stock preserves default price updates due and enqueues sync`() = runBlocking {
        val product = ShopProductEntity(
            id = "prod_1",
            shopId = "shop_1",
            companyName = "Bayer CropScience",
            productName = "Admire",
            packageSize = "100g",
            unit = "pcs",
            purchasePrice = 250.0,
            sellingPrice = 350.0,
            quantity = 20.0,
            minStock = 5.0,
            dateReceived = Formatters.todayDate()
        )
        repo.saveShopProduct(product).getOrThrow()

        val customer = repo.saveCustomer("Jamal Farmer", "01800000000", "Bogura", "").getOrThrow()

        // Sell 3 pcs with custom price 330, partial paid 500
        val sale = repo.createSale(
            productId = "prod_1",
            quantity = 3.0,
            customSalePrice = 330.0,
            customerId = customer.id,
            paymentType = "PARTIAL",
            partialPaidAmount = 500.0,
            notes = "Discounted"
        ).getOrThrow()

        assertEquals(990.0, sale.totalAmount, 0.01)
        assertEquals(500.0, sale.paidAmount, 0.01)
        assertEquals(490.0, sale.dueAmount, 0.01)
        assertEquals(240.0, sale.profitAmount, 0.01) // (330 - 250) * 3

        val updatedProd = db.shopProductDao().getProductById("prod_1")!!
        assertEquals(17.0, updatedProd.quantity, 0.01)
        assertEquals(350.0, updatedProd.sellingPrice, 0.01) // Default selling price preserved!

        val updatedCust = db.customerDao().getCustomerById(customer.id)!!
        assertEquals(490.0, updatedCust.totalDue, 0.01)

        // Pay 200 due
        repo.recordCustomerDuePayment(customer.id, 200.0, "Cash received").getOrThrow()
        val afterPayCust = db.customerDao().getCustomerById(customer.id)!!
        assertEquals(290.0, afterPayCust.totalDue, 0.01)

        // Attempt overselling when negative stock is disabled
        val overSell = repo.createSale(
            productId = "prod_1",
            quantity = 25.0,
            customSalePrice = null,
            customerId = null,
            paymentType = "CASH",
            partialPaidAmount = 0.0,
            notes = ""
        )
        assertTrue(overSell.isFailure)

        // Verify sync queue captured offline operations
        val pendingCount = db.syncQueueDao().observePendingCount().first()
        assertTrue(pendingCount > 0)
    }

    @Test
    fun `viewmodel saveProduct requires only product name company name and product size unit`() = runBlocking {
        val client = SupabaseClient(prefs)
        val connectivity = ConnectivityObserver(context)
        val syncManager = SyncManager(db, prefs, client, connectivity)
        val vm = RetailerViewModel(prefs, repo, client, syncManager)

        var savedProduct: ShopProductEntity? = null

        // Missing packageSize must fail validation
        vm.saveProduct(
            existingId = null,
            masterProductId = null,
            companyName = "Syngenta",
            brand = "",
            productName = "Amistar Top",
            category = "",
            activeIngredient = "",
            packageSize = "",
            unit = "ml",
            barcode = "",
            qrCode = "",
            productCode = "",
            purchasePrice = 0.0,
            sellingPrice = 0.0,
            quantity = 0.0,
            minStock = 0.0,
            supplier = "",
            dateReceived = ""
        ) { savedProduct = it }
        assertNull(savedProduct)
        assertTrue(vm.feedback.value.isError)

        // Providing ONLY Product Name, Company Name, and Product Size + Unit succeeds
        vm.saveProduct(
            existingId = null,
            masterProductId = null,
            companyName = "Syngenta",
            brand = "",
            productName = "Amistar Top",
            category = "",
            activeIngredient = "",
            packageSize = "100",
            unit = "ml",
            barcode = "",
            qrCode = "",
            productCode = "",
            purchasePrice = 0.0,
            sellingPrice = 0.0,
            quantity = 0.0,
            minStock = 0.0,
            supplier = "",
            dateReceived = ""
        ) { savedProduct = it }

        // Wait briefly for coroutine on Main/Default to persist in in-memory Room
        val deadline = System.currentTimeMillis() + 3000L
        while (savedProduct == null && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(25)
        }

        assertNotNull("Product must save with only the 3 required fields", savedProduct)
        val saved = requireNotNull(savedProduct)
        assertEquals("Amistar Top", saved.productName)
        assertEquals("Syngenta", saved.companyName)
        assertEquals("100", saved.packageSize)
        assertEquals("ml", saved.unit)
        assertEquals("", saved.photoLocalPath)
        assertEquals("", saved.barcode)
        assertEquals("", saved.registrationNumber)
    }

    @Test
    fun `product entry screen removes license number keeps optional photo barcode and saves with 3 required fields`() {
        val enStrings = stringsFor(AppLanguage.EN)
        var capturedCompany = ""
        var capturedName = ""
        var capturedSize = ""
        var capturedUnit = ""
        var saveCalled = false

        composeTestRule.setContent {
            HisabKhataTheme {
                ProductEntryScreen(
                    strings = enStrings,
                    prefill = ProductPrefill(),
                    masterCompanies = emptyList(),
                    masterProducts = emptyList(),
                    onBack = {},
                    onSave = { _, _, comp, _, name, _, _, pkg, unit, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ ->
                        capturedCompany = comp
                        capturedName = name
                        capturedSize = pkg
                        capturedUnit = unit
                        saveCalled = true
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        // License / Registration number input must not exist
        assertEquals(0, composeTestRule.onAllNodesWithTag("product_registration_input").fetchSemanticsNodes().size)

        // Optional Photo Upload, Manual Barcode Entry, and Barcode Scanner exist
        composeTestRule.onNodeWithTag("pick_product_gallery_btn").assertExists()
        composeTestRule.onNodeWithTag("product_barcode_input").assertExists()
        composeTestRule.onNodeWithTag("scan_barcode_entry_btn").assertExists()

        // Fill ONLY the 3 required fields
        composeTestRule.onNodeWithTag("product_company_input").performScrollTo().performTextInput("Bayer CropScience")
        composeTestRule.onNodeWithTag("product_name_input").performScrollTo().performTextInput("Nativo")
        composeTestRule.onNodeWithTag("product_pack_size_input").performScrollTo().performTextInput("50")

        composeTestRule.onNodeWithTag("save_product_btn").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertTrue("Saving must succeed when only the 3 required fields are provided", saveCalled)
        assertEquals("Bayer CropScience", capturedCompany)
        assertEquals("Nativo", capturedName)
        assertEquals("50", capturedSize)
        assertEquals("piece", capturedUnit)
    }
}
