package com.example.ui.retailer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.*
import com.example.data.repository.DashboardMetricReportCalculator
import com.example.data.repository.DashboardMetricReportState
import com.example.data.repository.DashboardMetricType
import com.example.data.repository.MetricValueKind
import com.example.data.repository.MonthlyMetricBreakdownRow
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val METRIC_REPORT_PAGE_SIZE = 40

private data class MetricVisualStyle(
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val container: Color,
    val shortcutLabel: String? = null,
    val shortcutRoute: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardMetricReportScreen(
    strings: AppStrings,
    metricType: DashboardMetricType,
    sales: List<SaleEntity>,
    saleItems: List<SaleItemEntity>,
    payments: List<CustomerPaymentEntity>,
    movements: List<StockMovementEntity>,
    customers: List<CustomerEntity>,
    products: List<ShopProductEntity>,
    onBack: () -> Unit,
    onOpenSaleDetail: (SaleEntity) -> Unit,
    onOpenCustomerDetail: (String) -> Unit,
    onOpenProductDetail: (String) -> Unit,
    onOpenShortcutRoute: (String) -> Unit
) {
    val style = remember(metricType, strings) { resolveMetricStyle(metricType, strings) }
    val currentYear = remember { Formatters.dhakaYear() }
    var selectedYear by remember(metricType) { mutableIntStateOf(currentYear) }
    var selectedMonth by remember(metricType) { mutableStateOf<Int?>(null) }
    var recordsLimit by remember(metricType, selectedYear, selectedMonth) {
        mutableIntStateOf(METRIC_REPORT_PAGE_SIZE)
    }

    val reportState by produceState<DashboardMetricReportState?>(
        initialValue = null,
        metricType,
        selectedYear,
        selectedMonth,
        sales,
        saleItems,
        payments,
        movements,
        customers,
        products,
        strings
    ) {
        value = withContext(Dispatchers.Default) {
            DashboardMetricReportCalculator.compute(
                metricType = metricType,
                selectedYear = selectedYear,
                selectedMonth = selectedMonth,
                sales = sales,
                saleItems = saleItems,
                payments = payments,
                movements = movements,
                customers = customers,
                products = products,
                strings = strings
            )
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = style.title,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("metric_report_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.cancel
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val state = reportState
        if (state == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val visibleRecords = remember(state.records, recordsLimit) {
            state.records.take(recordsLimit)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("metric_report_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Year Selector Bar
            item(key = "year_selector", contentType = "year_selector") {
                YearSelectorCard(
                    strings = strings,
                    selectedYear = state.selectedYear,
                    currentYear = state.currentYear,
                    availableYears = state.availableYears,
                    onSelectYear = { newYear ->
                        selectedYear = newYear
                        selectedMonth = null
                    }
                )
            }

            // 2. Yearly Summary Card
            item(key = "yearly_summary", contentType = "yearly_summary") {
                YearlySummaryCard(
                    strings = strings,
                    style = style,
                    state = state,
                    onOpenShortcut = {
                        style.shortcutRoute?.let(onOpenShortcutRoute)
                    }
                )
            }

            // 3. January – December Monthly Report Header
            item(key = "jan_dec_header", contentType = "section_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${strings.janToDecReportTitle} (${Formatters.formatYearNumber(state.selectedYear, strings.lang)})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (selectedMonth != null) {
                        TextButton(
                            onClick = { selectedMonth = null },
                            modifier = Modifier.testTag("metric_report_clear_month_btn")
                        ) {
                            Text(strings.allMonthsLabel)
                        }
                    }
                }
            }

            // 4. All 12 Month Rows (January -> December)
            items(
                items = state.monthlyRows,
                key = { "month_${it.month}" },
                contentType = { "monthly_breakdown_row" }
            ) { row ->
                val isSelected = selectedMonth == row.month
                MonthlyBreakdownCard(
                    strings = strings,
                    metricType = metricType,
                    valueKind = state.valueKind,
                    row = row,
                    isSelected = isSelected,
                    accentColor = style.accent,
                    onClick = {
                        selectedMonth = if (isSelected) null else row.month
                    }
                )
            }

            // 5. Detailed Transaction Records Header
            item(key = "records_header", contentType = "section_header") {
                val periodLabel = selectedMonth?.let {
                    "${Formatters.formatMonthName(it, strings.lang)} ${Formatters.formatYearNumber(state.selectedYear, strings.lang)}"
                } ?: "${strings.allMonthsLabel} ${Formatters.formatYearNumber(state.selectedYear, strings.lang)}"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.detailedTransactionsTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$periodLabel • ${state.records.size} ${strings.transactionsLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = style.accent
                        )
                    }
                }
            }

            // 6. Transaction Records List (or Empty State)
            if (state.records.isEmpty()) {
                item(key = "records_empty", contentType = "empty_state") {
                    EmptyStateCard(
                        icon = style.icon,
                        title = strings.noTransactionsInPeriod
                    )
                }
            } else {
                items(
                    items = visibleRecords,
                    key = { it.id },
                    contentType = { "metric_detail_record" }
                ) { record ->
                    val canOpen = record.linkedSale != null ||
                        !record.linkedCustomerId.isNullOrBlank() ||
                        !record.linkedProductId.isNullOrBlank()
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (canOpen) {
                                    Modifier.clickable {
                                        when {
                                            record.linkedSale != null -> onOpenSaleDetail(record.linkedSale)
                                            !record.linkedCustomerId.isNullOrBlank() -> onOpenCustomerDetail(record.linkedCustomerId)
                                            !record.linkedProductId.isNullOrBlank() -> onOpenProductDetail(record.linkedProductId)
                                        }
                                    }
                                } else Modifier
                            )
                            .testTag("metric_record_${record.id}"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = record.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (record.subtitle.isNotBlank()) {
                                    Text(
                                        text = record.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = record.primaryValueText,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = style.accent
                                )
                                if (record.statusBadge.isNotBlank()) {
                                    StatusBadge(status = record.statusBadge, strings = strings)
                                }
                            }
                        }
                    }
                }

                if (state.records.size > visibleRecords.size) {
                    item(key = "records_load_more", contentType = "load_more") {
                        OutlinedButton(
                            onClick = { recordsLimit += METRIC_REPORT_PAGE_SIZE },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("metric_report_load_more_btn")
                        ) {
                            Text("${strings.viewAll} (${state.records.size - visibleRecords.size})")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearSelectorCard(
    strings: AppStrings,
    selectedYear: Int,
    currentYear: Int,
    availableYears: List<Int>,
    onSelectYear: (Int) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("metric_report_year_selector"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onSelectYear((selectedYear - 1).coerceAtLeast(2020)) },
                    enabled = selectedYear > 2020,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("metric_report_prev_year_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = strings.previousDayDesc
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DateRange,
                        contentDescription = null,
                        tint = AgroGreenPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = Formatters.formatYearNumber(selectedYear, strings.lang),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                IconButton(
                    onClick = { onSelectYear((selectedYear + 1).coerceAtMost(currentYear)) },
                    enabled = selectedYear < currentYear,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("metric_report_next_year_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = strings.nextDayDesc
                    )
                }
            }

            if (availableYears.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableYears.forEach { yr ->
                        FilterChip(
                            selected = yr == selectedYear,
                            onClick = { onSelectYear(yr) },
                            label = { Text(Formatters.formatYearNumber(yr, strings.lang)) },
                            modifier = Modifier.testTag("metric_report_year_chip_$yr")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YearlySummaryCard(
    strings: AppStrings,
    style: MetricVisualStyle,
    state: DashboardMetricReportState,
    onOpenShortcut: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("metric_report_yearly_summary"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(style.container),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = style.icon,
                        contentDescription = style.title,
                        tint = style.accent,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${strings.yearlySummaryTitle} • ${Formatters.formatYearNumber(state.selectedYear, strings.lang)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatMetricValue(state.valueKind, state.yearlyTotal),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = style.accent
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${state.yearlyRecordCount} ${strings.transactionsLabel} • ${state.activeMonthsCount}/12",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                secondarySummaryText(state, strings)?.let { extra ->
                    Text(
                        text = extra,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            style.shortcutLabel?.let { label ->
                OutlinedButton(
                    onClick = onOpenShortcut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("metric_report_shortcut_btn")
                ) {
                    Text(label, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun MonthlyBreakdownCard(
    strings: AppStrings,
    metricType: DashboardMetricType,
    valueKind: MetricValueKind,
    row: MonthlyMetricBreakdownRow,
    isSelected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val monthName = remember(row.month, strings.lang) {
        Formatters.formatMonthName(row.month, strings.lang)
    }
    val secondaryText = remember(metricType, row, strings) {
        when (metricType) {
            DashboardMetricType.CASH ->
                if (row.secondaryAmount > 0.0) "${strings.thisMonthDueCollectedLabel}: ${Formatters.formatTaka(row.secondaryAmount)}" else null
            DashboardMetricType.TOTAL_CUSTOMER_DUE ->
                if (row.secondaryAmount > 0.0) "${strings.thisMonthDueCollectedLabel}: ${Formatters.formatTaka(row.secondaryAmount)}" else null
            DashboardMetricType.PRODUCTS_SOLD_QTY,
            DashboardMetricType.SALES_COUNT,
            DashboardMetricType.CUSTOMERS ->
                if (row.secondaryAmount > 0.0) "${strings.navSales}: ${Formatters.formatTaka(row.secondaryAmount)}" else null
            DashboardMetricType.STOCK_IN,
            DashboardMetricType.TOTAL_STOCK ->
                if (row.secondaryAmount > 0.0) Formatters.formatQuantity(row.secondaryAmount) else null
            else -> null
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("metric_report_month_${row.month}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) accentColor.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) accentColor else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = monthName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold
                )
                val metaParts = listOfNotNull(
                    if (row.recordCount > 0) "${row.recordCount} ${strings.transactionsLabel}" else null,
                    secondaryText
                )
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = formatMetricValue(valueKind, row.primaryAmount),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (row.primaryAmount > 0.0) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatMetricValue(kind: MetricValueKind, value: Double): String = when (kind) {
    MetricValueKind.TAKA -> Formatters.formatTaka(value)
    MetricValueKind.QUANTITY -> Formatters.formatQuantity(value)
    MetricValueKind.COUNT -> kotlin.math.round(value).toLong().toString()
}

private fun secondarySummaryText(state: DashboardMetricReportState, strings: AppStrings): String? {
    if (state.yearlySecondaryTotal <= 0.0) return null
    return when (state.metricType) {
        DashboardMetricType.CASH,
        DashboardMetricType.TOTAL_CUSTOMER_DUE ->
            "${strings.thisMonthDueCollectedLabel}: ${Formatters.formatTaka(state.yearlySecondaryTotal)}"
        DashboardMetricType.TOTAL_STOCK ->
            "${strings.thisMonthStockInLabel}: ${Formatters.formatTaka(state.yearlySecondaryTotal)}"
        DashboardMetricType.PRODUCTS_SOLD_QTY,
        DashboardMetricType.SALES_COUNT,
        DashboardMetricType.CUSTOMERS ->
            "${strings.navSales}: ${Formatters.formatTaka(state.yearlySecondaryTotal)}"
        DashboardMetricType.STOCK_IN ->
            Formatters.formatQuantity(state.yearlySecondaryTotal)
        else -> null
    }
}

private fun resolveMetricStyle(metricType: DashboardMetricType, strings: AppStrings): MetricVisualStyle =
    when (metricType) {
        DashboardMetricType.SALES -> MetricVisualStyle(
            title = strings.todaySales,
            icon = Icons.Filled.PointOfSale,
            accent = AgroGreenPrimary,
            container = AgroGreenContainer,
            shortcutLabel = strings.salesHistory,
            shortcutRoute = "sales_history/false"
        )
        DashboardMetricType.CASH -> MetricVisualStyle(
            title = strings.todayCash,
            icon = Icons.Filled.Payments,
            accent = CashGreen,
            container = CashGreenBg,
            shortcutLabel = strings.salesHistory,
            shortcutRoute = "sales_history/false"
        )
        DashboardMetricType.DUE -> MetricVisualStyle(
            title = strings.todayDue,
            icon = Icons.Filled.AccountBalanceWallet,
            accent = DueRed,
            container = DueRedBg,
            shortcutLabel = strings.dueLedger,
            shortcutRoute = RetailerRoutes.DUE_LEDGER
        )
        DashboardMetricType.PARTIAL -> MetricVisualStyle(
            title = strings.todayPartial,
            icon = Icons.Filled.Savings,
            accent = PartialAmber,
            container = PartialAmberBg,
            shortcutLabel = strings.salesHistory,
            shortcutRoute = "sales_history/false"
        )
        DashboardMetricType.PRODUCTS_SOLD_QTY -> MetricVisualStyle(
            title = strings.productsSoldQtyLabel,
            icon = Icons.Filled.ShoppingBag,
            accent = AgroGreenPrimary,
            container = AgroGreenContainer,
            shortcutLabel = strings.salesHistory,
            shortcutRoute = "sales_history/false"
        )
        DashboardMetricType.SALES_COUNT -> MetricVisualStyle(
            title = strings.todaySalesCount,
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            accent = InkBlack,
            container = SlateBorder,
            shortcutLabel = strings.salesHistory,
            shortcutRoute = "sales_history/false"
        )
        DashboardMetricType.STOCK_IN -> MetricVisualStyle(
            title = strings.todayStockIn,
            icon = Icons.Filled.MoveToInbox,
            accent = AgroGreenPrimary,
            container = AgroGreenContainer,
            shortcutLabel = strings.stockEntry,
            shortcutRoute = RetailerRoutes.STOCK_ENTRY
        )
        DashboardMetricType.TOTAL_STOCK -> MetricVisualStyle(
            title = strings.totalStock,
            icon = Icons.Filled.Inventory2,
            accent = InkBlack,
            container = SlateBorder,
            shortcutLabel = strings.stockScreen,
            shortcutRoute = RetailerRoutes.STOCK
        )
        DashboardMetricType.CUSTOMERS -> MetricVisualStyle(
            title = strings.totalCustomers,
            icon = Icons.Filled.People,
            accent = AgroGreenPrimary,
            container = AgroGreenContainer,
            shortcutLabel = strings.navCustomers,
            shortcutRoute = RetailerRoutes.CUSTOMERS
        )
        DashboardMetricType.TOTAL_CUSTOMER_DUE -> MetricVisualStyle(
            title = strings.totalCustomerDue,
            icon = Icons.Filled.CreditScore,
            accent = DueRed,
            container = DueRedBg,
            shortcutLabel = strings.dueLedger,
            shortcutRoute = RetailerRoutes.DUE_LEDGER
        )
    }
