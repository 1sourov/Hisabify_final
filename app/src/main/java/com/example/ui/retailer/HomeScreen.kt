package com.example.ui.retailer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.core.stringsFor
import com.example.data.local.SaleEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.UserSession
import com.example.data.repository.DashboardMetricType
import com.example.data.repository.ShopRepository
import com.example.ui.theme.*

private const val HOME_LIST_PAGE_SIZE = 30

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    strings: AppStrings,
    session: UserSession,
    dashboard: HomeDashboardState,
    itemsBySaleId: Map<String, List<SaleItemEntity>> = emptyMap(),
    onSelectDate: (String) -> Unit = {},
    onShiftDate: (Int) -> Unit = {},
    onOpenSaleDetail: (SaleEntity) -> Unit,
    onOpenStock: () -> Unit,
    onOpenStockEntry: () -> Unit,
    onOpenSalesHistory: () -> Unit,
    onOpenTodaySalesDetails: () -> Unit,
    onOpenDueLedger: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenSalesmen: () -> Unit,
    onOpenProductDetail: (String) -> Unit,
    onOpenMetricReport: (DashboardMetricType) -> Unit = {}
) {
    val isSelectedToday = dashboard.selectedDate == dashboard.todayDate
    val yesterdayDate = remember(dashboard.todayDate) { Formatters.shiftDate(dashboard.todayDate, -1) }
    val dayBeforeDate = remember(dashboard.todayDate) { Formatters.shiftDate(dashboard.todayDate, -2) }
    var showDatePicker by remember { mutableStateOf(false) }

    var soldProductsLimit by remember(dashboard.selectedDate) { mutableIntStateOf(HOME_LIST_PAGE_SIZE) }
    var salesLimit by remember(dashboard.selectedDate) { mutableIntStateOf(HOME_LIST_PAGE_SIZE) }

    val visibleSoldProducts = remember(dashboard.todayProductsSold, soldProductsLimit) {
        dashboard.todayProductsSold.take(soldProductsLimit)
    }
    val visibleSales = remember(dashboard.todaySales, salesLimit) {
        dashboard.todaySales.take(salesLimit)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_dashboard_list"),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Date Selector Card (for Daily Summary, Daily Products Sold & Daily Transactions)
        item(key = "home_date_selector", contentType = "date_selector") {
            HomeDateSelectorBar(
                strings = strings,
                selectedDate = dashboard.selectedDate,
                todayDate = dashboard.todayDate,
                yesterdayDate = yesterdayDate,
                dayBeforeDate = dayBeforeDate,
                onSelectDate = onSelectDate,
                onShiftDate = onShiftDate,
                onOpenCalendarPicker = { showDatePicker = true }
            )
        }

        // Daily Financial Summary Heading
        item(key = "home_daily_heading", contentType = "section_header") {
            val formattedSelected = remember(dashboard.selectedDate, strings.lang) {
                Formatters.formatDisplayDate(dashboard.selectedDate, strings.lang)
            }
            Text(
                text = if (isSelectedToday) {
                    strings.todaySummary
                } else {
                    "${strings.selectedDateSummaryTitle} • $formattedSelected"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.testTag("home_daily_summary_title")
            )
        }

        // Primary Row: Daily Total Sales + Daily Cash Received
        item(key = "kpi_row_primary", contentType = "kpi_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryKpiCard(
                    title = if (isSelectedToday) strings.todaySales else strings.navSales,
                    value = Formatters.formatTaka(dashboard.todaySalesTotal),
                    icon = Icons.Filled.PointOfSale,
                    accentColor = AgroGreenPrimary,
                    containerColor = AgroGreenContainer,
                    monthlyLabel = strings.thisMonthSalesLabel,
                    monthlyValue = Formatters.formatTaka(dashboard.monthlySummary.totalSales),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_today_sales"),
                    onClick = { onOpenMetricReport(DashboardMetricType.SALES) }
                )
                SummaryKpiCard(
                    title = if (isSelectedToday) strings.todayCash else strings.cashReceivedLabel,
                    value = Formatters.formatTaka(dashboard.todayCashTotal),
                    icon = Icons.Filled.Payments,
                    accentColor = CashGreen,
                    containerColor = CashGreenBg,
                    monthlyLabel = strings.thisMonthCashLabel,
                    monthlyValue = Formatters.formatTaka(dashboard.monthlySummary.totalCashReceived),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_today_cash"),
                    onClick = { onOpenMetricReport(DashboardMetricType.CASH) }
                )
            }
        }

        // Row 2: Daily Outstanding Due + Daily Partial Payments Received
        item(key = "kpi_row_due_partial", contentType = "kpi_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryKpiCard(
                    title = strings.todayDue,
                    value = Formatters.formatTaka(dashboard.todayDueTotal),
                    icon = Icons.Filled.AccountBalanceWallet,
                    accentColor = DueRed,
                    containerColor = DueRedBg,
                    monthlyLabel = strings.thisMonthDueLabel,
                    monthlyValue = Formatters.formatTaka(dashboard.monthlySummary.totalOutstandingDue),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_today_due"),
                    onClick = { onOpenMetricReport(DashboardMetricType.DUE) }
                )
                SummaryKpiCard(
                    title = strings.todayPartial,
                    value = Formatters.formatTaka(dashboard.todayPartialTotal),
                    icon = Icons.Filled.Savings,
                    accentColor = PartialAmber,
                    containerColor = PartialAmberBg,
                    monthlyLabel = strings.thisMonthPartialLabel,
                    monthlyValue = Formatters.formatTaka(dashboard.monthlySummary.totalPartialPaymentsReceived),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_today_partial"),
                    onClick = { onOpenMetricReport(DashboardMetricType.PARTIAL) }
                )
            }
        }

        // Row 3: Products Sold Quantity + Sales Count for Selected Date
        item(key = "kpi_row_sold_count", contentType = "kpi_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryKpiCard(
                    title = strings.productsSoldQtyLabel,
                    value = Formatters.formatQuantity(dashboard.todayTotalProductsSoldQty),
                    icon = Icons.Filled.ShoppingBag,
                    accentColor = AgroGreenPrimary,
                    containerColor = AgroGreenContainer,
                    monthlyLabel = strings.thisMonthQtyLabel,
                    monthlyValue = Formatters.formatQuantity(dashboard.monthlySummary.totalProductsSoldQty),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_today_products_qty"),
                    onClick = { onOpenMetricReport(DashboardMetricType.PRODUCTS_SOLD_QTY) }
                )
                SummaryKpiCard(
                    title = strings.todaySalesCount,
                    value = dashboard.todaySalesCount.toString(),
                    icon = Icons.AutoMirrored.Filled.ReceiptLong,
                    accentColor = InkBlack,
                    containerColor = SlateBorder,
                    monthlyLabel = strings.thisMonthSalesCountLabel,
                    monthlyValue = dashboard.monthlySummary.salesCount.toString(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_today_sales_count"),
                    onClick = { onOpenMetricReport(DashboardMetricType.SALES_COUNT) }
                )
            }
        }

        // Row 4: Stock In (Selected Date) + Total Stock Value
        item(key = "kpi_row_stock", contentType = "kpi_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryKpiCard(
                    title = strings.todayStockIn,
                    value = Formatters.formatTaka(dashboard.todayStockInValue),
                    icon = Icons.Filled.MoveToInbox,
                    accentColor = AgroGreenPrimary,
                    containerColor = AgroGreenContainer,
                    monthlyLabel = strings.thisMonthStockInLabel,
                    monthlyValue = Formatters.formatTaka(dashboard.monthlySummary.totalStockInValue),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_today_stock_in"),
                    onClick = { onOpenMetricReport(DashboardMetricType.STOCK_IN) }
                )
                SummaryKpiCard(
                    title = strings.totalStock,
                    value = Formatters.formatTaka(dashboard.totalStockValue),
                    icon = Icons.Filled.Inventory2,
                    accentColor = InkBlack,
                    containerColor = SlateBorder,
                    monthlyLabel = strings.thisMonthStockInLabel,
                    monthlyValue = Formatters.formatTaka(dashboard.monthlySummary.totalStockInValue),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_total_stock"),
                    onClick = { onOpenMetricReport(DashboardMetricType.TOTAL_STOCK) }
                )
            }
        }

        // Row 5: Total Customers + Live Total Customer Due
        item(key = "kpi_row_customers", contentType = "kpi_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryKpiCard(
                    title = strings.totalCustomers,
                    value = dashboard.totalCustomers.toString(),
                    icon = Icons.Filled.People,
                    accentColor = AgroGreenPrimary,
                    containerColor = AgroGreenContainer,
                    monthlyLabel = strings.thisMonthCustomersLabel,
                    monthlyValue = dashboard.monthlySummary.activeCustomersCount.toString(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_total_customers"),
                    onClick = { onOpenMetricReport(DashboardMetricType.CUSTOMERS) }
                )
                SummaryKpiCard(
                    title = strings.totalCustomerDue,
                    value = Formatters.formatTaka(dashboard.totalOutstandingDue),
                    icon = Icons.Filled.CreditScore,
                    accentColor = DueRed,
                    containerColor = DueRedBg,
                    monthlyLabel = strings.thisMonthDueCollectedLabel,
                    monthlyValue = Formatters.formatTaka(dashboard.monthlySummary.totalDueCollected),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_total_customer_due"),
                    onClick = { onOpenMetricReport(DashboardMetricType.TOTAL_CUSTOMER_DUE) }
                )
            }
        }

        // Quick Actions Grid
        item(key = "quick_actions_grid", contentType = "quick_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BigActionTile(
                        title = strings.stockEntry,
                        icon = Icons.Filled.AddBox,
                        onClick = onOpenStockEntry,
                        modifier = Modifier.weight(1f),
                        testTag = "quick_stock_entry_btn"
                    )
                    BigActionTile(
                        title = strings.stockScreen,
                        icon = Icons.Filled.Inventory,
                        onClick = onOpenStock,
                        modifier = Modifier.weight(1f),
                        testTag = "quick_stock_btn"
                    )
                    BigActionTile(
                        title = strings.dueLedger,
                        icon = Icons.Filled.RequestQuote,
                        tint = DueRed,
                        onClick = onOpenDueLedger,
                        modifier = Modifier.weight(1f),
                        testTag = "quick_due_ledger_btn"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BigActionTile(
                        title = strings.salesHistory,
                        icon = Icons.Filled.History,
                        onClick = onOpenSalesHistory,
                        modifier = Modifier.weight(1f),
                        testTag = "quick_sales_history_btn"
                    )
                    BigActionTile(
                        title = strings.reports,
                        icon = Icons.Filled.Assessment,
                        onClick = onOpenReports,
                        modifier = Modifier.weight(1f),
                        testTag = "quick_reports_btn"
                    )
                    if (session.isOwner) {
                        BigActionTile(
                            title = strings.expenses,
                            icon = Icons.Filled.MoneyOff,
                            tint = PartialAmber,
                            onClick = onOpenExpenses,
                            modifier = Modifier.weight(1f),
                            testTag = "quick_expenses_btn"
                        )
                    }
                }
                if (session.isOwner) {
                    BigActionTile(
                        title = strings.salesmen,
                        icon = Icons.Filled.Badge,
                        onClick = onOpenSalesmen,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "quick_salesmen_btn"
                    )
                }
            }
        }

        // Low Stock Alerts Section
        if (dashboard.lowStockProducts.isNotEmpty()) {
            item(key = "low_stock_header", contentType = "section_header") {
                Text(
                    text = "⚠️ ${strings.lowStockAlert}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = LowStockOrange
                )
            }
            items(
                items = dashboard.lowStockProducts.take(5),
                key = { "low_${it.id}" },
                contentType = { "low_stock_row" }
            ) { product ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenProductDetail(product.id) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = LowStockBg),
                    border = BorderStroke(1.dp, LowStockOrange.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductPhotoView(
                            photoLocalPath = product.photoLocalPath,
                            photoUrl = product.photoUrl,
                            contentDescription = product.productName,
                            modifier = Modifier.size(46.dp),
                            cornerRadius = 10.dp,
                            placeholderIconSize = 20.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${product.productName} (${product.packageSize})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack
                            )
                            Text(
                                text = product.companyName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MutedSlate
                            )
                        }
                        Text(
                            text = "${Formatters.formatQuantity(product.quantity, product.unit)} ${strings.remaining}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = LowStockOrange
                        )
                    }
                }
            }
        }

        // Selected Date's Products Sold Section
        item(key = "sold_products_header", contentType = "section_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isSelectedToday) strings.todayProductsSold else strings.selectedDateProductsSold,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onOpenTodaySalesDetails) {
                    Text(strings.viewAll)
                }
            }
        }

        if (dashboard.todayProductsSold.isEmpty()) {
            item(key = "sold_products_empty", contentType = "empty_state") {
                EmptyStateCard(
                    icon = Icons.Filled.ShoppingBag,
                    title = if (isSelectedToday) "আজ এখনো কোনো পণ্য বিক্রি হয়নি" else strings.noSalesOnDate
                )
            }
        } else {
            items(
                items = visibleSoldProducts,
                key = { "sold_${it.productId}" },
                contentType = { "sold_product_row" }
            ) { item ->
                val itemName = item.productName.ifBlank { strings.unnamedPhotoProduct }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSaleDetail(item.latestSale) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductPhotoView(
                            photoLocalPath = item.photoLocalPath,
                            photoUrl = item.photoUrl,
                            contentDescription = itemName,
                            modifier = Modifier.size(46.dp),
                            cornerRadius = 10.dp,
                            placeholderIconSize = 20.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$itemName${if (item.packageSize.isNotBlank()) " ${item.packageSize}" else ""}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = item.companyName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = Formatters.formatQuantity(item.totalQuantity, item.unit),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = Formatters.formatTaka(item.totalAmount),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = AgroGreenPrimary
                            )
                        }
                    }
                }
            }
            if (dashboard.todayProductsSold.size > visibleSoldProducts.size) {
                item(key = "sold_products_load_more", contentType = "load_more") {
                    OutlinedButton(
                        onClick = { soldProductsLimit += HOME_LIST_PAGE_SIZE },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${strings.viewAll} (${dashboard.todayProductsSold.size - visibleSoldProducts.size})")
                    }
                }
            }
        }

        // Selected Date's Sales Transactions List
        item(key = "sales_list_header", contentType = "section_header") {
            Text(
                text = if (isSelectedToday) strings.todaySalesList else strings.selectedDateSalesList,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        if (dashboard.todaySales.isEmpty()) {
            item(key = "sales_list_empty", contentType = "empty_state") {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Filled.ReceiptLong,
                    title = if (isSelectedToday) "আজকের বিক্রির তালিকা খালি" else strings.emptySalesListOnDate
                )
            }
        } else {
            items(
                items = visibleSales,
                key = { "sale_${it.id}" },
                contentType = { "sale_row" }
            ) { sale ->
                SaleTransactionRow(
                    sale = sale,
                    items = itemsBySaleId[sale.id].orEmpty(),
                    strings = strings,
                    onClick = { onOpenSaleDetail(sale) }
                )
            }
            if (dashboard.todaySales.size > visibleSales.size) {
                item(key = "sales_list_load_more", contentType = "load_more") {
                    OutlinedButton(
                        onClick = { salesLimit += HOME_LIST_PAGE_SIZE },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${strings.viewAll} (${dashboard.todaySales.size - visibleSales.size})")
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val initialUtcMillis = remember(dashboard.selectedDate) {
            Formatters.utcPickerMillisFromDhakaDate(dashboard.selectedDate)
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialUtcMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return Formatters.dhakaDateFromUtcMillis(utcTimeMillis) <= dashboard.todayDate
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMs ->
                            val picked = Formatters.dhakaDateFromUtcMillis(utcMs)
                            onSelectDate(if (picked > dashboard.todayDate) dashboard.todayDate else picked)
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.testTag("home_date_picker_confirm")
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(strings.cancel)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun HomeDateSelectorBar(
    strings: AppStrings,
    selectedDate: String,
    todayDate: String,
    yesterdayDate: String,
    dayBeforeDate: String,
    onSelectDate: (String) -> Unit,
    onShiftDate: (Int) -> Unit,
    onOpenCalendarPicker: () -> Unit
) {
    val displayDate = remember(selectedDate, strings.lang) {
        Formatters.formatDisplayDate(selectedDate, strings.lang)
    }
    val canGoNext = selectedDate < todayDate

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_date_selector_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { onShiftDate(-1) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_prev_date_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = strings.previousDayDesc
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(onClick = onOpenCalendarPicker)
                        .padding(horizontal = 8.dp)
                        .testTag("home_open_date_picker_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = strings.calendarPickerDesc,
                        tint = AgroGreenPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = displayDate,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selectedDate == todayDate) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AgroGreenContainer
                        ) {
                            Text(
                                text = strings.todayLabel,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AgroGreenDark
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { onShiftDate(1) },
                    enabled = canGoNext,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_next_date_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = strings.nextDayDesc
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedDate == todayDate,
                    onClick = { onSelectDate(todayDate) },
                    label = { Text(strings.todayLabel, maxLines = 1) },
                    modifier = Modifier.testTag("home_date_chip_today")
                )
                FilterChip(
                    selected = selectedDate == yesterdayDate,
                    onClick = { onSelectDate(yesterdayDate) },
                    label = { Text(strings.yesterdayLabel, maxLines = 1) },
                    modifier = Modifier.testTag("home_date_chip_yesterday")
                )
                FilterChip(
                    selected = selectedDate == dayBeforeDate,
                    onClick = { onSelectDate(dayBeforeDate) },
                    label = { Text(strings.dayBeforeYesterdayLabel, maxLines = 1) },
                    modifier = Modifier.testTag("home_date_chip_day_before")
                )
            }
        }
    }
}

@Composable
fun SaleTransactionRow(
    sale: SaleEntity,
    items: List<SaleItemEntity> = emptyList(),
    strings: AppStrings = stringsFor(AppLanguage.BN),
    onClick: () -> Unit
) {
    val lineItems = remember(sale, items) {
        if (items.isNotEmpty()) items else ShopRepository.resolveSaleItems(sale, emptyMap())
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val refSuffix = sale.referenceNumber.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                val headerCompany = if (lineItems.size <= 1 && sale.companyName.isNotBlank()) " • ${sale.companyName}" else ""
                Text(
                    text = "${sale.saleDate} ${sale.saleTime}$headerCompany$refSuffix",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (lineItems.size > 1) {
                    Text(
                        text = "${lineItems.size} ${strings.itemsCountLabel} • ${lineItems.joinToString(", ") { "${it.productName} × ${Formatters.formatQuantity(it.quantity, it.unit)}" }}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    val single = lineItems.firstOrNull()
                    val name = single?.productName?.ifBlank { sale.productName } ?: sale.productName
                    val pkg = single?.packageSize?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                    val qty = single?.quantity ?: sale.quantity
                    val unit = single?.unit ?: sale.unit
                    val price = single?.actualSalePrice ?: sale.actualSalePrice
                    Text(
                        text = "$name$pkg",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${Formatters.formatQuantity(qty, unit)} × ${Formatters.formatTaka(price)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val customerText = buildString {
                    if (sale.customerName.isNotBlank()) append(sale.customerName)
                    if (sale.customerPhone.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(sale.customerPhone)
                    }
                }
                if (customerText.isNotBlank()) {
                    Text(
                        text = customerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (sale.dueAmount > 0.0) {
                    Text(
                        text = "${strings.paidAmount} ${Formatters.formatTaka(sale.paidAmount)} • ${strings.dueAmount} ${Formatters.formatTaka(sale.dueAmount)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DueRed
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = Formatters.formatTaka(sale.totalAmount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                StatusBadge(status = sale.paymentType, strings = strings)
            }
        }
    }
}
