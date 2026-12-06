package com.example.data.repository

import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.*
import kotlin.math.abs
import kotlin.math.max

enum class ReportPeriodMode {
    DAILY,
    MONTHLY,
    YEARLY
}

enum class DailyTransactionKind {
    SALE,
    DUE_COLLECTION,
    EXPENSE,
    STOCK_IN
}

data class BusinessPeriodMetrics(
    val salesCount: Int = 0,
    val totalSalesRevenue: Double = 0.0,
    val costOfGoodsSold: Double = 0.0,
    val grossProfit: Double = 0.0,
    val cashFromSales: Double = 0.0,
    val dueCollectedFromPayments: Double = 0.0,
    val totalCashReceived: Double = 0.0,
    val totalOutstandingCredit: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val totalProductsAddedValue: Double = 0.0,
    val netResult: Double = 0.0,
    val totalProfit: Double = 0.0,
    val totalLoss: Double = 0.0
)

data class MonthlyBusinessRow(
    val month: Int,
    val metrics: BusinessPeriodMetrics
)

data class DailyBusinessRow(
    val date: String,
    val metrics: BusinessPeriodMetrics
)

data class DailyTransactionEntry(
    val id: String,
    val kind: DailyTransactionKind,
    val time: String,
    val title: String,
    val subtitle: String,
    val amount: Double,
    val cashPaid: Double = 0.0,
    val creditDue: Double = 0.0,
    val profitOrLoss: Double? = null
)

data class BusinessReportState(
    val mode: ReportPeriodMode,
    val selectedDate: String,
    val selectedYear: Int,
    val selectedMonth: Int,
    val todayDate: String,
    val currentYear: Int,
    val availableYears: List<Int>,
    val metrics: BusinessPeriodMetrics,
    val liveTotalCustomerCreditBalance: Double,
    val liveTotalStockValue: Double,
    val dailyTransactions: List<DailyTransactionEntry>,
    val dailyBreakdownInMonth: List<DailyBusinessRow>,
    val monthlyBreakdownInYear: List<MonthlyBusinessRow>,
    val topProducts: List<BreakdownRow>
)

object BusinessReportCalculator {

    private data class ResolvedSale(
        val sale: SaleEntity,
        val date: String,
        val year: Int,
        val month: Int
    )

    private data class ResolvedPayment(
        val payment: CustomerPaymentEntity,
        val date: String,
        val year: Int,
        val month: Int
    )

    private data class ResolvedMovement(
        val movement: StockMovementEntity,
        val date: String,
        val year: Int,
        val month: Int
    )

    private data class ResolvedExpense(
        val expense: ExpenseEntity,
        val date: String,
        val year: Int,
        val month: Int
    )

    fun compute(
        mode: ReportPeriodMode,
        selectedDate: String,
        selectedYear: Int,
        selectedMonth: Int,
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        payments: List<CustomerPaymentEntity>,
        movements: List<StockMovementEntity>,
        expenses: List<ExpenseEntity>,
        customers: List<CustomerEntity>,
        products: List<ShopProductEntity>,
        strings: AppStrings,
        nowMs: Long = System.currentTimeMillis()
    ): BusinessReportState {
        val today = Formatters.todayDate(nowMs)
        val currentYear = Formatters.dhakaYear(nowMs)
        val effectiveDate = selectedDate.trim().ifBlank { today }.let {
            if (it > today) today else it
        }
        val effectiveYear = selectedYear.coerceIn(2020, currentYear)
        val effectiveMonth = selectedMonth.coerceIn(1, 12)

        val resolvedSales = sales.mapNotNull { s ->
            val d = Formatters.resolveRecordDhakaDate(s.saleDate, s.createdAt)
            val y = Formatters.extractYear(d) ?: return@mapNotNull null
            val m = Formatters.extractMonth(d) ?: return@mapNotNull null
            ResolvedSale(s, d, y, m)
        }
        val resolvedPayments = payments.mapNotNull { p ->
            val d = Formatters.resolveRecordDhakaDate(p.paymentDate, p.createdAt)
            val y = Formatters.extractYear(d) ?: return@mapNotNull null
            val m = Formatters.extractMonth(d) ?: return@mapNotNull null
            ResolvedPayment(p, d, y, m)
        }
        val resolvedMovements = movements.mapNotNull { mv ->
            if (!mv.movementType.equals("STOCK_RECEIVED", ignoreCase = true)) return@mapNotNull null
            val d = Formatters.resolveRecordDhakaDate(mv.movementDate, mv.createdAt)
            val y = Formatters.extractYear(d) ?: return@mapNotNull null
            val m = Formatters.extractMonth(d) ?: return@mapNotNull null
            ResolvedMovement(mv, d, y, m)
        }
        val resolvedExpenses = expenses.mapNotNull { exp ->
            val d = Formatters.resolveRecordDhakaDate(exp.expenseDate, exp.createdAt)
            val y = Formatters.extractYear(d) ?: return@mapNotNull null
            val m = Formatters.extractMonth(d) ?: return@mapNotNull null
            ResolvedExpense(exp, d, y, m)
        }

        val availableYears = buildSet {
            add(currentYear)
            add(effectiveYear)
            resolvedSales.forEach { add(it.year) }
            resolvedPayments.forEach { add(it.year) }
            resolvedMovements.forEach { add(it.year) }
            resolvedExpenses.forEach { add(it.year) }
        }.sortedDescending()

        val itemsBySaleId = saleItems.groupBy { it.saleId }
        val customerById = customers.associateBy { it.id }

        val periodSales = when (mode) {
            ReportPeriodMode.DAILY -> resolvedSales.filter { it.date == effectiveDate }
            ReportPeriodMode.MONTHLY -> resolvedSales.filter { it.year == effectiveYear && it.month == effectiveMonth }
            ReportPeriodMode.YEARLY -> resolvedSales.filter { it.year == effectiveYear }
        }
        val periodPayments = when (mode) {
            ReportPeriodMode.DAILY -> resolvedPayments.filter { it.date == effectiveDate }
            ReportPeriodMode.MONTHLY -> resolvedPayments.filter { it.year == effectiveYear && it.month == effectiveMonth }
            ReportPeriodMode.YEARLY -> resolvedPayments.filter { it.year == effectiveYear }
        }
        val periodMovements = when (mode) {
            ReportPeriodMode.DAILY -> resolvedMovements.filter { it.date == effectiveDate }
            ReportPeriodMode.MONTHLY -> resolvedMovements.filter { it.year == effectiveYear && it.month == effectiveMonth }
            ReportPeriodMode.YEARLY -> resolvedMovements.filter { it.year == effectiveYear }
        }
        val periodExpenses = when (mode) {
            ReportPeriodMode.DAILY -> resolvedExpenses.filter { it.date == effectiveDate }
            ReportPeriodMode.MONTHLY -> resolvedExpenses.filter { it.year == effectiveYear && it.month == effectiveMonth }
            ReportPeriodMode.YEARLY -> resolvedExpenses.filter { it.year == effectiveYear }
        }

        val metrics = computeMetrics(
            sales = periodSales.map { it.sale },
            payments = periodPayments.map { it.payment },
            stockInMovements = periodMovements.map { it.movement },
            expenses = periodExpenses.map { it.expense },
            itemsBySaleId = itemsBySaleId
        )

        val dailyTransactions = if (mode == ReportPeriodMode.DAILY) {
            buildDailyTransactions(
                sales = periodSales.map { it.sale },
                payments = periodPayments.map { it.payment },
                stockInMovements = periodMovements.map { it.movement },
                expenses = periodExpenses.map { it.expense },
                itemsBySaleId = itemsBySaleId,
                customerById = customerById,
                strings = strings
            )
        } else {
            emptyList()
        }

        val dailyBreakdownInMonth = if (mode == ReportPeriodMode.MONTHLY) {
            val activeDates = buildSet {
                periodSales.forEach { add(it.date) }
                periodPayments.forEach { add(it.date) }
                periodMovements.forEach { add(it.date) }
                periodExpenses.forEach { add(it.date) }
            }.sortedDescending()

            activeDates.map { date ->
                DailyBusinessRow(
                    date = date,
                    metrics = computeMetrics(
                        sales = periodSales.filter { it.date == date }.map { it.sale },
                        payments = periodPayments.filter { it.date == date }.map { it.payment },
                        stockInMovements = periodMovements.filter { it.date == date }.map { it.movement },
                        expenses = periodExpenses.filter { it.date == date }.map { it.expense },
                        itemsBySaleId = itemsBySaleId
                    )
                )
            }
        } else {
            emptyList()
        }

        val monthlyBreakdownInYear = if (mode == ReportPeriodMode.YEARLY) {
            (1..12).map { month ->
                MonthlyBusinessRow(
                    month = month,
                    metrics = computeMetrics(
                        sales = periodSales.filter { it.month == month }.map { it.sale },
                        payments = periodPayments.filter { it.month == month }.map { it.payment },
                        stockInMovements = periodMovements.filter { it.month == month }.map { it.movement },
                        expenses = periodExpenses.filter { it.month == month }.map { it.expense },
                        itemsBySaleId = itemsBySaleId
                    )
                )
            }
        } else {
            emptyList()
        }

        val topProducts = periodSales.flatMap { ShopRepository.resolveSaleItems(it.sale, itemsBySaleId) }
            .groupBy {
                val pkg = it.packageSize.takeIf { p -> p.isNotBlank() }?.let { p -> " ($p)" }.orEmpty()
                "${it.productName}$pkg"
            }
            .map { (name, list) ->
                val revenue = list.sumOf { max(0.0, it.subtotal) }
                val cogs = list.sumOf { max(0.0, it.purchasePrice) * max(0.0, it.quantity) }
                BreakdownRow(
                    label = name,
                    subLabel = list.firstOrNull()?.companyName.orEmpty(),
                    quantity = list.sumOf { max(0.0, it.quantity) },
                    amount = revenue,
                    profit = revenue - cogs
                )
            }
            .sortedByDescending { it.amount }

        return BusinessReportState(
            mode = mode,
            selectedDate = effectiveDate,
            selectedYear = effectiveYear,
            selectedMonth = effectiveMonth,
            todayDate = today,
            currentYear = currentYear,
            availableYears = availableYears,
            metrics = metrics,
            liveTotalCustomerCreditBalance = customers.sumOf { max(0.0, it.totalDue) },
            liveTotalStockValue = products.sumOf { max(0.0, it.quantity) * max(0.0, it.purchasePrice) },
            dailyTransactions = dailyTransactions,
            dailyBreakdownInMonth = dailyBreakdownInMonth,
            monthlyBreakdownInYear = monthlyBreakdownInYear,
            topProducts = topProducts
        )
    }

    fun computeMetrics(
        sales: List<SaleEntity>,
        payments: List<CustomerPaymentEntity>,
        stockInMovements: List<StockMovementEntity>,
        expenses: List<ExpenseEntity>,
        itemsBySaleId: Map<String, List<SaleItemEntity>>
    ): BusinessPeriodMetrics {
        var totalSalesRevenue = 0.0
        var totalCogs = 0.0
        var cashFromSales = 0.0
        var totalOutstandingCredit = 0.0

        for (sale in sales) {
            val saleTotal = max(0.0, sale.totalAmount)
            val paid = resolveSaleCashPaid(sale, saleTotal)
            val due = resolveSaleDue(sale, saleTotal, paid)
            val cogs = resolveSaleCogs(sale, saleTotal, itemsBySaleId[sale.id].orEmpty())

            totalSalesRevenue += saleTotal
            totalCogs += cogs
            cashFromSales += paid
            totalOutstandingCredit += due
        }

        val dueCollected = payments.sumOf { max(0.0, it.amount) }
        val totalCashReceived = cashFromSales + dueCollected
        val totalExpenses = expenses.sumOf { max(0.0, it.amount) }
        val totalProductsAddedValue = stockInMovements.sumOf { mv ->
            if (mv.totalValue > 0.0) mv.totalValue
            else abs(mv.quantityChange) * max(0.0, mv.unitPurchasePrice)
        }

        val grossProfit = totalSalesRevenue - totalCogs
        val netResult = totalSalesRevenue - totalCogs - totalExpenses
        val totalProfit = if (netResult >= 0.0) netResult else 0.0
        val totalLoss = if (netResult < 0.0) -netResult else 0.0

        return BusinessPeriodMetrics(
            salesCount = sales.size,
            totalSalesRevenue = totalSalesRevenue,
            costOfGoodsSold = totalCogs,
            grossProfit = grossProfit,
            cashFromSales = cashFromSales,
            dueCollectedFromPayments = dueCollected,
            totalCashReceived = totalCashReceived,
            totalOutstandingCredit = totalOutstandingCredit,
            totalExpenses = totalExpenses,
            totalProductsAddedValue = totalProductsAddedValue,
            netResult = netResult,
            totalProfit = totalProfit,
            totalLoss = totalLoss
        )
    }

    private fun resolveSaleCashPaid(sale: SaleEntity, saleTotal: Double): Double = when {
        sale.paymentType.equals("CASH", ignoreCase = true) ->
            if (sale.paidAmount > 0.0) sale.paidAmount.coerceAtMost(saleTotal) else saleTotal
        sale.paymentType.equals("DUE", ignoreCase = true) -> 0.0
        else -> sale.paidAmount.coerceIn(0.0, saleTotal)
    }

    private fun resolveSaleDue(sale: SaleEntity, saleTotal: Double, paid: Double): Double = when {
        sale.paymentType.equals("CASH", ignoreCase = true) -> 0.0
        sale.dueAmount > 0.0 -> sale.dueAmount.coerceAtMost(saleTotal)
        else -> max(0.0, saleTotal - paid)
    }

    private fun resolveSaleCogs(
        sale: SaleEntity,
        saleTotal: Double,
        explicitItems: List<SaleItemEntity>
    ): Double {
        if (explicitItems.isNotEmpty()) {
            return explicitItems.sumOf { max(0.0, it.purchasePrice) * max(0.0, it.quantity) }
        }
        return when {
            sale.profitAmount != 0.0 -> max(0.0, saleTotal - sale.profitAmount)
            sale.purchasePrice <= 0.0 -> 0.0
            else -> saleTotal
        }
    }

    private fun buildDailyTransactions(
        sales: List<SaleEntity>,
        payments: List<CustomerPaymentEntity>,
        stockInMovements: List<StockMovementEntity>,
        expenses: List<ExpenseEntity>,
        itemsBySaleId: Map<String, List<SaleItemEntity>>,
        customerById: Map<String, CustomerEntity>,
        strings: AppStrings
    ): List<DailyTransactionEntry> {
        val entries = mutableListOf<DailyTransactionEntry>()

        for (sale in sales) {
            val saleTotal = max(0.0, sale.totalAmount)
            val paid = resolveSaleCashPaid(sale, saleTotal)
            val due = resolveSaleDue(sale, saleTotal, paid)
            val cogs = resolveSaleCogs(sale, saleTotal, itemsBySaleId[sale.id].orEmpty())
            val customerLabel = sale.customerName.ifBlank { strings.walkInCustomer }
            val refPrefix = sale.referenceNumber.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
            entries += DailyTransactionEntry(
                id = "sale_${sale.id}",
                kind = DailyTransactionKind.SALE,
                time = sale.saleTime,
                title = sale.productName.ifBlank { strings.saleTag },
                subtitle = "$refPrefix$customerLabel • ${strings.localizedStatus(sale.paymentType)}",
                amount = saleTotal,
                cashPaid = paid,
                creditDue = due,
                profitOrLoss = saleTotal - cogs
            )
        }

        for (pay in payments) {
            val custName = customerById[pay.customerId]?.name?.ifBlank { null } ?: strings.navCustomers
            entries += DailyTransactionEntry(
                id = "pay_${pay.id}",
                kind = DailyTransactionKind.DUE_COLLECTION,
                time = pay.paymentTime,
                title = "${strings.dueCollectionTag}: $custName",
                subtitle = pay.note.ifBlank { strings.payDue },
                amount = max(0.0, pay.amount),
                cashPaid = max(0.0, pay.amount)
            )
        }

        for (exp in expenses) {
            val cat = exp.category.ifBlank { strings.expenseTag }
            val sub = if (exp.note.isNotBlank()) "$cat • ${exp.note}" else cat
            entries += DailyTransactionEntry(
                id = "exp_${exp.id}",
                kind = DailyTransactionKind.EXPENSE,
                time = "",
                title = "${strings.expenseTag}: ${exp.name}",
                subtitle = sub,
                amount = max(0.0, exp.amount)
            )
        }

        for (mv in stockInMovements) {
            val addedVal = if (mv.totalValue > 0.0) mv.totalValue else abs(mv.quantityChange) * max(0.0, mv.unitPurchasePrice)
            val qtyTxt = Formatters.formatQuantity(abs(mv.quantityChange))
            val sup = mv.supplier.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
            entries += DailyTransactionEntry(
                id = "stock_${mv.id}",
                kind = DailyTransactionKind.STOCK_IN,
                time = mv.movementTime,
                title = "${strings.stockAddedTag}: ${mv.productName}",
                subtitle = "${mv.companyName} • +$qtyTxt$sup",
                amount = addedVal
            )
        }

        return entries
    }
}
