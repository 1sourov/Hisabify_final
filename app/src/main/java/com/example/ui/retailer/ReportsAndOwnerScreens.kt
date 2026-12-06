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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.*
import com.example.data.repository.BreakdownRow
import com.example.data.repository.ReportSummary
import com.example.data.repository.ShopRepository
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

private enum class SalesReportFilter {
    DAILY,
    WEEKLY,
    MONTHLY,
    CUSTOM,
    YEARLY
}

private enum class ReportDatePickerTarget {
    PRIMARY,
    CUSTOM_START,
    CUSTOM_END
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    strings: AppStrings,
    sales: List<SaleEntity>,
    movements: List<StockMovementEntity>,
    expenses: List<ExpenseEntity>,
    customers: List<CustomerEntity>,
    products: List<ShopProductEntity>,
    saleItems: List<SaleItemEntity> = emptyList(),
    payments: List<CustomerPaymentEntity> = emptyList(),
    onBack: () -> Unit
) {
    val todayDate = remember { Formatters.todayDate() }
    val monthStartDefault = remember { Formatters.monthStartDate() }
    val currentYear = remember { Formatters.dhakaYear() }
    val currentMonth = remember(todayDate) { Formatters.extractMonth(todayDate) ?: 1 }

    var selectedFilter by remember { mutableStateOf(SalesReportFilter.DAILY) }
    var selectedDate by remember { mutableStateOf(todayDate) }
    var selectedYear by remember { mutableIntStateOf(currentYear) }
    var selectedMonth by remember { mutableIntStateOf(currentMonth) }
    var customStartDate by remember { mutableStateOf(monthStartDefault) }
    var customEndDate by remember { mutableStateOf(todayDate) }
    var datePickerTarget by remember { mutableStateOf<ReportDatePickerTarget?>(null) }

    val availableYears = remember(sales, movements, expenses, payments, currentYear, selectedYear) {
        buildSet {
            add(currentYear)
            add(selectedYear)
            sales.forEach { s ->
                Formatters.extractYear(Formatters.resolveRecordDhakaDate(s.saleDate, s.createdAt))?.let(::add)
            }
            movements.forEach { mv ->
                Formatters.extractYear(Formatters.resolveRecordDhakaDate(mv.movementDate, mv.createdAt))?.let(::add)
            }
            expenses.forEach { exp ->
                Formatters.extractYear(Formatters.resolveRecordDhakaDate(exp.expenseDate, exp.createdAt))?.let(::add)
            }
            payments.forEach { p ->
                Formatters.extractYear(Formatters.resolveRecordDhakaDate(p.paymentDate, p.createdAt))?.let(::add)
            }
        }.sortedDescending()
    }

    val (startDate, endDate) = remember(
        selectedFilter,
        selectedDate,
        selectedYear,
        selectedMonth,
        customStartDate,
        customEndDate,
        todayDate
    ) {
        when (selectedFilter) {
            SalesReportFilter.DAILY -> selectedDate to selectedDate
            SalesReportFilter.WEEKLY -> Formatters.shiftDate(selectedDate, -6) to selectedDate
            SalesReportFilter.MONTHLY -> {
                val cal = Calendar.getInstance(Formatters.DHAKA_TIMEZONE).apply {
                    set(Calendar.YEAR, selectedYear)
                    set(Calendar.MONTH, (selectedMonth - 1).coerceIn(0, 11))
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val lastDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val mStart = String.format(Locale.US, "%04d-%02d-01", selectedYear, selectedMonth)
                val rawEnd = String.format(Locale.US, "%04d-%02d-%02d", selectedYear, selectedMonth, lastDay)
                val mEnd = if (rawEnd > todayDate) todayDate else rawEnd
                mStart to mEnd
            }
            SalesReportFilter.CUSTOM -> {
                if (customStartDate <= customEndDate) customStartDate to customEndDate
                else customEndDate to customStartDate
            }
            SalesReportFilter.YEARLY -> {
                val yStart = String.format(Locale.US, "%04d-01-01", selectedYear)
                val rawEnd = String.format(Locale.US, "%04d-12-31", selectedYear)
                val yEnd = if (rawEnd > todayDate) todayDate else rawEnd
                yStart to yEnd
            }
        }
    }

    val reportState by produceState<ReportSummary?>(
        initialValue = null,
        startDate,
        endDate,
        sales,
        saleItems,
        payments,
        movements,
        expenses,
        customers,
        products
    ) {
        value = withContext(Dispatchers.Default) {
            ShopRepository.computeReport(
                sales = sales,
                movements = movements,
                expenses = expenses,
                customers = customers,
                products = products,
                startDate = startDate,
                endDate = endDate,
                saleItems = saleItems,
                payments = payments
            )
        }
    }

    Scaffold(
        containerColor = SoftPaper,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SoftPaper),
                title = {
                    Text(
                        text = strings.reports,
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
                            .testTag("reports_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = strings.cancel
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            datePickerTarget = if (selectedFilter == SalesReportFilter.CUSTOM) {
                                ReportDatePickerTarget.CUSTOM_START
                            } else {
                                ReportDatePickerTarget.PRIMARY
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reports_calendar_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = strings.calendarPickerDesc,
                            tint = AgroGreenPrimary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val report = reportState
        if (report == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AgroGreenPrimary)
            }
            return@Scaffold
        }

        val periodLabel = remember(selectedFilter, startDate, endDate, selectedYear, selectedMonth, strings.lang) {
            when (selectedFilter) {
                SalesReportFilter.DAILY -> Formatters.formatDisplayDate(startDate, strings.lang)
                SalesReportFilter.WEEKLY,
                SalesReportFilter.CUSTOM -> "${Formatters.formatDisplayDate(startDate, strings.lang)} – ${Formatters.formatDisplayDate(endDate, strings.lang)}"
                SalesReportFilter.MONTHLY -> "${Formatters.formatMonthName(selectedMonth, strings.lang)} ${Formatters.formatYearNumber(selectedYear, strings.lang)}"
                SalesReportFilter.YEARLY -> Formatters.formatYearNumber(selectedYear, strings.lang)
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("reports_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Filter Pills Row (matches reference: দৈনিক | সাপ্তাহিক | মাসিক | নির্দিষ্ট + বার্ষিক)
            item(key = "reports_filter_tabs", contentType = "filter_tabs") {
                ReportFilterPillsRow(
                    strings = strings,
                    selectedFilter = selectedFilter,
                    onSelectFilter = { selectedFilter = it }
                )
            }

            // 2. Clean Period Navigation Strip
            item(key = "reports_period_bar", contentType = "period_bar") {
                ReportPeriodControlStrip(
                    strings = strings,
                    filter = selectedFilter,
                    selectedDate = selectedDate,
                    todayDate = todayDate,
                    startDate = startDate,
                    endDate = endDate,
                    selectedYear = selectedYear,
                    selectedMonth = selectedMonth,
                    currentYear = currentYear,
                    availableYears = availableYears,
                    onShiftDate = { delta ->
                        val shifted = Formatters.shiftDate(selectedDate, delta)
                        val clamped = if (shifted > todayDate) todayDate else shifted
                        selectedDate = clamped
                        Formatters.extractYear(clamped)?.let { selectedYear = it }
                        Formatters.extractMonth(clamped)?.let { selectedMonth = it }
                    },
                    onOpenPrimaryCalendar = { datePickerTarget = ReportDatePickerTarget.PRIMARY },
                    onOpenCustomStart = { datePickerTarget = ReportDatePickerTarget.CUSTOM_START },
                    onOpenCustomEnd = { datePickerTarget = ReportDatePickerTarget.CUSTOM_END },
                    onShiftMonth = { delta ->
                        var m = selectedMonth + delta
                        var y = selectedYear
                        if (m < 1) {
                            m = 12
                            y -= 1
                        } else if (m > 12) {
                            m = 1
                            y += 1
                        }
                        if (y in 2020..currentYear) {
                            selectedYear = y
                            selectedMonth = m
                        }
                    },
                    onSelectMonth = { selectedMonth = it },
                    onSelectYear = { selectedYear = it }
                )
            }

            // 3. Main Unified Summary Card (matches reference card structure & colors, upgraded polish)
            item(key = "reports_summary_card", contentType = "summary_card") {
                ReportSummaryMainCard(
                    strings = strings,
                    filter = selectedFilter,
                    periodLabel = periodLabel,
                    report = report
                )
            }

            // 4. Top-Selling Products Card
            item(key = "reports_top_products", contentType = "breakdown_card") {
                BreakdownSection(
                    title = strings.topSellingProducts,
                    profitLabel = strings.profitLabel,
                    icon = Icons.Filled.Inventory2,
                    rows = report.topProducts,
                    isSalesmanCount = false,
                    strings = strings
                )
            }

            // 5. Company-wise Sales Card
            item(key = "reports_company_sales", contentType = "breakdown_card") {
                BreakdownSection(
                    title = strings.companyWiseSales,
                    profitLabel = strings.profitLabel,
                    icon = Icons.Filled.Business,
                    rows = report.companySales,
                    isSalesmanCount = false,
                    strings = strings
                )
            }

            // 6. Salesman-wise Sales Card
            item(key = "reports_salesman_sales", contentType = "breakdown_card") {
                BreakdownSection(
                    title = strings.salesmanWiseSales,
                    profitLabel = strings.profitLabel,
                    icon = Icons.Filled.Badge,
                    rows = report.salesmanSales,
                    isSalesmanCount = true,
                    strings = strings
                )
            }

            item(key = "reports_bottom_spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    val activeTarget = datePickerTarget
    if (activeTarget != null) {
        val initialDate = when (activeTarget) {
            ReportDatePickerTarget.PRIMARY -> selectedDate
            ReportDatePickerTarget.CUSTOM_START -> customStartDate
            ReportDatePickerTarget.CUSTOM_END -> customEndDate
        }
        val initialUtcMillis = remember(initialDate) {
            Formatters.utcPickerMillisFromDhakaDate(initialDate)
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialUtcMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return Formatters.dhakaDateFromUtcMillis(utcTimeMillis) <= todayDate
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { datePickerTarget = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMs ->
                            val picked = Formatters.dhakaDateFromUtcMillis(utcMs)
                            val clamped = if (picked > todayDate) todayDate else picked
                            when (activeTarget) {
                                ReportDatePickerTarget.PRIMARY -> {
                                    selectedDate = clamped
                                    Formatters.extractYear(clamped)?.let { selectedYear = it }
                                    Formatters.extractMonth(clamped)?.let { selectedMonth = it }
                                }
                                ReportDatePickerTarget.CUSTOM_START -> {
                                    customStartDate = clamped
                                    if (clamped > customEndDate) customEndDate = clamped
                                }
                                ReportDatePickerTarget.CUSTOM_END -> {
                                    customEndDate = clamped
                                    if (clamped < customStartDate) customStartDate = clamped
                                }
                            }
                        }
                        datePickerTarget = null
                    },
                    modifier = Modifier.testTag("reports_date_picker_confirm")
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { datePickerTarget = null }) {
                    Text(strings.cancel)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun ReportFilterPillsRow(
    strings: AppStrings,
    selectedFilter: SalesReportFilter,
    onSelectFilter: (SalesReportFilter) -> Unit
) {
    val yearlyShortLabel = if (strings.lang == AppLanguage.BN) "বার্ষিক" else "Yearly"
    val tabs = listOf(
        Triple(SalesReportFilter.DAILY, strings.dailyLabel, "report_tab_daily"),
        Triple(SalesReportFilter.WEEKLY, strings.weeklyLabel, "report_tab_weekly"),
        Triple(SalesReportFilter.MONTHLY, strings.monthlyLabel, "report_tab_monthly"),
        Triple(SalesReportFilter.CUSTOM, strings.customLabel, "report_tab_custom"),
        Triple(SalesReportFilter.YEARLY, yearlyShortLabel, "report_tab_yearly")
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tabs.forEach { (filter, label, tag) ->
            val selected = selectedFilter == filter
            Surface(
                modifier = Modifier
                    .defaultMinSize(minWidth = 76.dp, minHeight = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectFilter(filter) }
                    .testTag(tag),
                shape = RoundedCornerShape(12.dp),
                color = if (selected) AgroGreenPrimary else PureWhite,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) AgroGreenPrimary else SlateBorder
                ),
                shadowElevation = if (selected) 2.dp else 0.dp
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) PureWhite else InkBlack,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportPeriodControlStrip(
    strings: AppStrings,
    filter: SalesReportFilter,
    selectedDate: String,
    todayDate: String,
    startDate: String,
    endDate: String,
    selectedYear: Int,
    selectedMonth: Int,
    currentYear: Int,
    availableYears: List<Int>,
    onShiftDate: (Int) -> Unit,
    onOpenPrimaryCalendar: () -> Unit,
    onOpenCustomStart: () -> Unit,
    onOpenCustomEnd: () -> Unit,
    onShiftMonth: (Int) -> Unit,
    onSelectMonth: (Int) -> Unit,
    onSelectYear: (Int) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = PureWhite,
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (filter) {
                SalesReportFilter.DAILY -> {
                    val displayDate = remember(selectedDate, strings.lang) {
                        Formatters.formatDisplayDate(selectedDate, strings.lang)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { onShiftDate(-1) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reports_prev_day_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = strings.previousDayDesc)
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenPrimaryCalendar)
                                .padding(horizontal = 8.dp)
                                .testTag("reports_open_calendar_row"),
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
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (selectedDate == todayDate) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(shape = RoundedCornerShape(8.dp), color = AgroGreenContainer) {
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
                            enabled = selectedDate < todayDate,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reports_next_day_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = strings.nextDayDesc)
                        }
                    }
                }

                SalesReportFilter.WEEKLY -> {
                    val rangeLabel = remember(startDate, endDate, strings.lang) {
                        "${Formatters.formatDisplayDate(startDate, strings.lang)} – ${Formatters.formatDisplayDate(endDate, strings.lang)}"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { onShiftDate(-7) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = strings.previousDayDesc)
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenPrimaryCalendar)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DateRange,
                                contentDescription = strings.calendarPickerDesc,
                                tint = AgroGreenPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = rangeLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onShiftDate(7) },
                            enabled = selectedDate < todayDate,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = strings.nextDayDesc)
                        }
                    }
                }

                SalesReportFilter.MONTHLY -> {
                    val monthName = Formatters.formatMonthName(selectedMonth, strings.lang)
                    val yearText = Formatters.formatYearNumber(selectedYear, strings.lang)
                    val todayYear = Formatters.extractYear(todayDate) ?: currentYear
                    val todayMonth = Formatters.extractMonth(todayDate) ?: 12
                    val canGoNextMonth = selectedYear < todayYear ||
                        (selectedYear == todayYear && selectedMonth < todayMonth)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { onShiftMonth(-1) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reports_prev_month_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = strings.previousDayDesc)
                        }
                        Row(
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
                                text = "$monthName $yearText",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack
                            )
                        }
                        IconButton(
                            onClick = { onShiftMonth(1) },
                            enabled = canGoNextMonth,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reports_next_month_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = strings.nextDayDesc)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..12).forEach { m ->
                            FilterChip(
                                selected = selectedMonth == m,
                                onClick = { onSelectMonth(m) },
                                label = { Text(Formatters.formatMonthName(m, strings.lang), maxLines = 1) }
                            )
                        }
                    }
                }

                SalesReportFilter.CUSTOM -> {
                    val startLabel = if (strings.lang == AppLanguage.BN) "শুরু" else "From"
                    val endLabel = if (strings.lang == AppLanguage.BN) "শেষ" else "To"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onOpenCustomStart,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 46.dp)
                                .testTag("reports_custom_start_btn"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CalendarToday,
                                contentDescription = null,
                                tint = AgroGreenPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$startLabel: ${Formatters.formatDisplayDate(startDate, strings.lang)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenCustomEnd,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 46.dp)
                                .testTag("reports_custom_end_btn"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Event,
                                contentDescription = null,
                                tint = AgroGreenPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$endLabel: ${Formatters.formatDisplayDate(endDate, strings.lang)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                SalesReportFilter.YEARLY -> {
                    val yearText = Formatters.formatYearNumber(selectedYear, strings.lang)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { onSelectYear((selectedYear - 1).coerceAtLeast(2020)) },
                            enabled = selectedYear > 2020,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reports_prev_year_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = strings.previousDayDesc)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DateRange,
                                contentDescription = strings.selectYearLabel,
                                tint = AgroGreenPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${strings.yearlyReportTitle} • $yearText",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack
                            )
                        }
                        IconButton(
                            onClick = { onSelectYear((selectedYear + 1).coerceAtMost(currentYear)) },
                            enabled = selectedYear < currentYear,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reports_next_year_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = strings.nextDayDesc)
                        }
                    }
                    if (availableYears.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            availableYears.forEach { yr ->
                                FilterChip(
                                    selected = selectedYear == yr,
                                    onClick = { onSelectYear(yr) },
                                    label = { Text(Formatters.formatYearNumber(yr, strings.lang)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportSummaryMainCard(
    strings: AppStrings,
    filter: SalesReportFilter,
    periodLabel: String,
    report: ReportSummary
) {
    val salesCountLabel = when {
        filter == SalesReportFilter.DAILY -> strings.todaySalesCount
        strings.lang == AppLanguage.BN -> "মোট বিক্রির সংখ্যা"
        else -> "Total Sales Count"
    }
    val stockInLabel = when {
        filter == SalesReportFilter.DAILY -> strings.todayStockIn
        strings.lang == AppLanguage.BN -> "পণ্য এন্ট্রি"
        else -> "Product Entry"
    }
    val netIsLoss = report.netProfit < 0.0
    val netLabel = when {
        !netIsLoss -> strings.netProfit
        strings.lang == AppLanguage.BN -> "নিট ক্ষতি"
        else -> "Net Loss"
    }
    val summaryHeader = if (strings.lang == AppLanguage.BN) "বিক্রি ও ব্যবসার সারসংক্ষেপ" else "Sales & Business Summary"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reports_summary_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, AgroGreenPrimary.copy(alpha = 0.22f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Subtle structured header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = summaryHeader,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = AgroGreenDark
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AgroGreenContainer
                ) {
                    Text(
                        text = periodLabel,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = AgroGreenDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = SlateBorder.copy(alpha = 0.7f))

            ReportSummaryRow(
                label = salesCountLabel,
                value = if (strings.lang == AppLanguage.BN) {
                    Formatters.toBanglaDigits(report.salesCount.toString())
                } else {
                    report.salesCount.toString()
                },
                valueColor = InkBlack,
                icon = Icons.Filled.ReceiptLong,
                iconTint = AgroGreenPrimary,
                iconBg = AgroGreenContainer
            )

            ReportSummaryRow(
                label = strings.totalAmount,
                value = Formatters.formatTaka(report.totalSales),
                valueColor = InkBlack,
                icon = Icons.Filled.PointOfSale,
                iconTint = AgroGreenPrimary,
                iconBg = AgroGreenContainer,
                boldValue = true
            )

            ReportSummaryRow(
                label = strings.paymentCash,
                value = Formatters.formatTaka(report.cashSales),
                subNote = if (report.dueCollected > 0.0) {
                    "+ ${strings.dueCollectionTag}: ${Formatters.formatTaka(report.dueCollected)}"
                } else {
                    null
                },
                valueColor = CashGreen,
                icon = Icons.Filled.Payments,
                iconTint = CashGreen,
                iconBg = CashGreenBg
            )

            ReportSummaryRow(
                label = strings.paymentDue,
                value = Formatters.formatTaka(report.dueSales),
                valueColor = DueRed,
                icon = Icons.Filled.AccountBalanceWallet,
                iconTint = DueRed,
                iconBg = DueRedBg
            )

            ReportSummaryRow(
                label = strings.paymentPartial,
                value = Formatters.formatTaka(report.partialCollected),
                valueColor = PartialAmber,
                icon = Icons.Filled.PieChart,
                iconTint = PartialAmber,
                iconBg = PartialAmberBg
            )

            ReportSummaryRow(
                label = stockInLabel,
                value = Formatters.formatTaka(report.totalStockIn),
                valueColor = InkBlack,
                icon = Icons.Filled.MoveToInbox,
                iconTint = AgroGreenPrimary,
                iconBg = AgroGreenContainer
            )

            ReportSummaryRow(
                label = strings.profit,
                value = Formatters.formatTaka(report.totalProfit),
                valueColor = CashGreen,
                icon = Icons.AutoMirrored.Filled.TrendingUp,
                iconTint = CashGreen,
                iconBg = CashGreenBg
            )

            ReportSummaryRow(
                label = strings.expenses,
                value = Formatters.formatTaka(report.totalExpenses),
                valueColor = DueRed,
                icon = Icons.Filled.MoneyOff,
                iconTint = DueRed,
                iconBg = DueRedBg
            )

            // Net Profit / Loss highlight row
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = if (netIsLoss) DueRedBg.copy(alpha = 0.65f) else CashGreenBg.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (netIsLoss) {
                                Icons.AutoMirrored.Filled.TrendingDown
                            } else {
                                Icons.AutoMirrored.Filled.TrendingUp
                            },
                            contentDescription = netLabel,
                            tint = if (netIsLoss) DueRed else CashGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = netLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (netIsLoss) DueRed else AgroGreenDark
                        )
                    }
                    Text(
                        text = Formatters.formatTaka(abs(report.netProfit)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (netIsLoss) DueRed else CashGreen
                    )
                }
            }

            HorizontalDivider(color = SlateBorder)

            ReportSummaryRow(
                label = strings.totalCustomerDue,
                value = Formatters.formatTaka(report.totalCustomerDue),
                valueColor = DueRed,
                icon = Icons.Filled.People,
                iconTint = DueRed,
                iconBg = DueRedBg,
                boldValue = true
            )

            ReportSummaryRow(
                label = strings.totalStock,
                value = Formatters.formatTaka(report.totalStockValue),
                valueColor = InkBlack,
                icon = Icons.Filled.Storefront,
                iconTint = AgroGreenPrimary,
                iconBg = AgroGreenContainer,
                boldValue = true
            )
        }
    }
}

@Composable
private fun ReportSummaryRow(
    label: String,
    value: String,
    valueColor: Color,
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    subNote: String? = null,
    boldValue: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MutedSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subNote.isNullOrBlank()) {
                    Text(
                        text = subNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = CashGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (boldValue) FontWeight.ExtraBold else FontWeight.Bold,
            color = valueColor
        )
    }
}

@Composable
private fun BreakdownSection(
    title: String,
    profitLabel: String,
    icon: ImageVector,
    rows: List<BreakdownRow>,
    isSalesmanCount: Boolean,
    strings: AppStrings
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, SlateBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(AgroGreenContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = AgroGreenPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = InkBlack
                    )
                }
                if (rows.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(8.dp), color = SoftPaper) {
                        Text(
                            text = if (strings.lang == AppLanguage.BN) {
                                Formatters.toBanglaDigits(rows.size.toString())
                            } else {
                                rows.size.toString()
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = AgroGreenDark
                        )
                    }
                }
            }

            if (rows.isEmpty()) {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MutedSlate
                )
            } else {
                val visibleRows = rows.take(10)
                visibleRows.forEachIndexed { idx, r ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (idx == 0) AgroGreenContainer else SoftPaper
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (idx == 0) AgroGreenDark else MutedSlate
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = r.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = InkBlack,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val qtyText = if (isSalesmanCount) {
                                    val count = r.quantity.toInt()
                                    if (strings.lang == AppLanguage.BN) "$count টি বিক্রি" else "$count sales"
                                } else {
                                    Formatters.formatQuantity(r.quantity)
                                }
                                val detailLine = listOfNotNull(
                                    r.subLabel.takeIf { it.isNotBlank() },
                                    qtyText.takeIf { r.quantity > 0.0 }
                                ).joinToString(" • ")
                                if (detailLine.isNotBlank()) {
                                    Text(
                                        text = detailLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MutedSlate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = Formatters.formatTaka(r.amount),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = InkBlack
                            )
                            Text(
                                text = "$profitLabel: ${Formatters.formatTaka(r.profit)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (r.profit >= 0.0) CashGreen else DueRed
                            )
                        }
                    }
                    if (idx < visibleRows.lastIndex) {
                        HorizontalDivider(color = SlateBorder.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    strings: AppStrings,
    expenses: List<ExpenseEntity>,
    onBack: () -> Unit,
    onAddExpense: (name: String, amount: Double, category: String, date: String, note: String) -> Unit
) {
    var showAdd by remember { mutableStateOf(false) }

    var expensesLimit by remember { mutableIntStateOf(50) }
    val visibleExpenses = remember(expenses, expensesLimit) { expenses.take(expensesLimit) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.expenses) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }) {
                Icon(Icons.Filled.Add, contentDescription = strings.expenses)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (expenses.isEmpty()) {
                item(key = "expenses_empty", contentType = "empty_state") {
                    EmptyStateCard(
                        icon = Icons.Filled.MoneyOff,
                        title = "কোনো খরচ যোগ করা হয়নি"
                    )
                }
            } else {
                items(
                    items = visibleExpenses,
                    key = { it.id },
                    contentType = { "expense_card" }
                ) { exp ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(exp.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${exp.category} • ${exp.expenseDate}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (exp.note.isNotBlank()) Text(exp.note, style = MaterialTheme.typography.labelMedium)
                            }
                            Text(
                                Formatters.formatTaka(exp.amount),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = DueRed
                            )
                        }
                    }
                }
                if (expenses.size > visibleExpenses.size) {
                    item(key = "expenses_load_more", contentType = "load_more") {
                        OutlinedButton(
                            onClick = { expensesLimit += 50 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${strings.viewAll} (${expenses.size - visibleExpenses.size})")
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("দোকান ভাড়া / বিদ্যুৎ বিল") }
        var date by remember { mutableStateOf(Formatters.todayDate()) }
        var note by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(strings.expenses) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.name) }, singleLine = true)
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text(strings.totalAmount) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text(strings.category) }, singleLine = true)
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text(strings.dateReceived) }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text(strings.notes) })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amount.toDoubleOrNull() ?: 0.0
                    if (name.isNotBlank() && amt > 0) {
                        onAddExpense(name, amt, category, date, note)
                        showAdd = false
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text(strings.cancel) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesmenScreen(
    strings: AppStrings,
    salesmen: List<SalesmanEntity>,
    onBack: () -> Unit,
    onCreateSalesman: (name: String, phone: String, password: String) -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.salesmen) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Filled.PersonAdd, contentDescription = strings.salesmen)
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (salesmen.isEmpty()) {
                item(key = "salesmen_empty", contentType = "empty_state") {
                    EmptyStateCard(
                        icon = Icons.Filled.Badge,
                        title = "কোনো সেলসম্যান নেই"
                    )
                }
            } else {
                items(
                    items = salesmen,
                    key = { it.id },
                    contentType = { "salesman_card" }
                ) { s ->
                    val roleLabel = if (s.role.equals("OWNER", true)) strings.ownerLabel else strings.salesmanRoleLabel
                    Card(
                        modifier = Modifier.fillMaxWidth(),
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
                            Column {
                                Text(s.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${s.phone} • $roleLabel", style = MaterialTheme.typography.bodyMedium)
                            }
                            StatusBadge(status = s.accountStatus, strings = strings)
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text(strings.salesmen) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.name) }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.phoneNumber) }, singleLine = true)
                    OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text(strings.password) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateSalesman(name, phone, password)
                    showCreate = false
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text(strings.cancel) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    strings: AppStrings,
    session: UserSession,
    onBack: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onToggleNegativeStock: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.settings) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Add Service & Subscription Section
            Text(
                text = strings.addServiceSectionTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("add_service_subscription_title")
            )
            SubscriptionProgressCard(
                strings = strings,
                status = session.effectiveSubscriptionStatus,
                startIso = session.subscriptionStart,
                endIso = session.subscriptionEnd,
                modifier = Modifier.testTag("add_service_subscription_card")
            )
            OutlinedButton(
                onClick = { Formatters.openDialer(context) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_call_support_btn")
            ) {
                Icon(Icons.Filled.Call, contentDescription = strings.callNow)
                Spacer(modifier = Modifier.width(8.dp))
                Text("${strings.callNow}: ${Formatters.SUPPORT_PHONE} (${strings.annualFee})", fontWeight = FontWeight.SemiBold)
            }

            // Owner Negative Stock Permission
            if (session.isOwner) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "স্টকের চেয়ে বেশি বিক্রি অনুমতি",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "কেবল মালিক এই অনুমতি চালু করতে পারেন",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = session.allowNegativeStock,
                            onCheckedChange = onToggleNegativeStock
                        )
                    }
                }
            }

            Button(
                onClick = onLogout,
                colors = ButtonDefaults.buttonColors(containerColor = DueRed, contentColor = PureWhite),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("settings_logout_btn")
            ) {
                Icon(Icons.Filled.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.logout, fontWeight = FontWeight.Bold)
            }
        }
    }
}
