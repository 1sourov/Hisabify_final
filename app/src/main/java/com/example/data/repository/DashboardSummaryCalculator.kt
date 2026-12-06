package com.example.data.repository

import com.example.core.Formatters
import com.example.data.local.*
import com.example.ui.retailer.HomeDashboardState
import com.example.ui.retailer.MonthlySummaryState
import com.example.ui.retailer.TodayProductSoldSummary
import kotlin.math.max

object DashboardSummaryCalculator {

    private data class PeriodFinancialTotals(
        val filteredSales: List<SaleEntity>,
        val totalSales: Double,
        val cashReceived: Double,
        val outstandingDue: Double,
        val partialPaymentsReceived: Double,
        val totalProductsSoldQuantity: Double,
        val productsSoldBreakdown: List<TodayProductSoldSummary>
    )

    fun compute(
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        payments: List<CustomerPaymentEntity>,
        movements: List<StockMovementEntity>,
        expenses: List<ExpenseEntity>,
        products: List<ShopProductEntity>,
        customers: List<CustomerEntity>,
        selectedDate: String,
        nowMs: Long = System.currentTimeMillis()
    ): HomeDashboardState {
        val today = Formatters.todayDate(nowMs)
        val effectiveSelectedDate = selectedDate.trim().ifBlank { today }.let {
            if (it > today) today else it
        }
        val monthStart = Formatters.monthStartDate(nowMs)

        val itemsBySaleId = saleItems.groupBy { it.saleId }
        val productById = products.associateBy { it.id }

        // 1. Daily Summary for effectiveSelectedDate (Asia/Dhaka)
        val dailySales = sales.filter {
            Formatters.resolveRecordDhakaDate(it.saleDate, it.createdAt) == effectiveSelectedDate
        }
        val dailyPayments = payments.filter {
            Formatters.resolveRecordDhakaDate(it.paymentDate, it.createdAt) == effectiveSelectedDate
        }
        val dailyTotals = computePeriodTotals(
            periodSales = dailySales,
            periodPayments = dailyPayments,
            itemsBySaleId = itemsBySaleId,
            productById = productById
        )

        val dailyStockIn = movements.filter {
            it.movementType == "STOCK_RECEIVED" &&
                Formatters.resolveRecordDhakaDate(it.movementDate, it.createdAt) == effectiveSelectedDate
        }
        val dailyExpenses = expenses.filter {
            Formatters.resolveRecordDhakaDate(it.expenseDate, it.createdAt) == effectiveSelectedDate
        }

        // 2. Actual Today's products sold for the Sales tab (always anchored to today in Asia/Dhaka)
        val actualTodayProductsSold = if (effectiveSelectedDate == today) {
            dailyTotals.productsSoldBreakdown
        } else {
            val actualTodaySales = sales.filter {
                Formatters.resolveRecordDhakaDate(it.saleDate, it.createdAt) == today
            }
            computePeriodTotals(
                periodSales = actualTodaySales,
                periodPayments = emptyList(),
                itemsBySaleId = itemsBySaleId,
                productById = productById
            ).productsSoldBreakdown
        }

        // 3. Monthly Summary for current calendar month (1st .. today in Asia/Dhaka), independent of selectedDate
        val monthlySales = sales.filter {
            val d = Formatters.resolveRecordDhakaDate(it.saleDate, it.createdAt)
            d in monthStart..today
        }
        val monthlyPayments = payments.filter {
            val d = Formatters.resolveRecordDhakaDate(it.paymentDate, it.createdAt)
            d in monthStart..today
        }
        val monthlyStockIn = movements.filter {
            it.movementType == "STOCK_RECEIVED" &&
                Formatters.resolveRecordDhakaDate(it.movementDate, it.createdAt) in monthStart..today
        }
        val monthlyDueCollected = monthlyPayments.sumOf { max(0.0, it.amount) }
        val monthlyActiveCustomers = buildSet {
            for (sale in monthlySales) {
                val cid = sale.customerId?.takeIf { it.isNotBlank() }
                if (cid != null) add("id:$cid")
                else if (sale.customerName.isNotBlank()) add("name:${sale.customerName.trim().lowercase()}")
            }
            for (pay in monthlyPayments) {
                if (pay.customerId.isNotBlank()) add("id:${pay.customerId}")
            }
        }.size
        val monthlyTotals = computePeriodTotals(
            periodSales = monthlySales,
            periodPayments = monthlyPayments,
            itemsBySaleId = itemsBySaleId,
            productById = productById
        )

        return HomeDashboardState(
            selectedDate = effectiveSelectedDate,
            todayDate = today,
            todaySalesTotal = dailyTotals.totalSales,
            todayCashTotal = dailyTotals.cashReceived,
            todayDueTotal = dailyTotals.outstandingDue,
            todayPartialTotal = dailyTotals.partialPaymentsReceived,
            todayTotalProductsSoldQty = dailyTotals.totalProductsSoldQuantity,
            todayStockInValue = dailyStockIn.sumOf { max(0.0, it.totalValue) },
            todayExpensesTotal = dailyExpenses.sumOf { max(0.0, it.amount) },
            totalStockValue = products.sumOf { max(0.0, it.quantity) * max(0.0, it.purchasePrice) },
            totalCustomers = customers.size,
            totalOutstandingDue = customers.sumOf { max(0.0, it.totalDue) },
            todaySalesCount = dailyTotals.filteredSales.size,
            todayProductsSold = dailyTotals.productsSoldBreakdown,
            actualTodayProductsSold = actualTodayProductsSold,
            todaySales = dailyTotals.filteredSales,
            lowStockProducts = products.filter { it.quantity <= it.minStock }.sortedBy { it.quantity },
            monthlySummary = MonthlySummaryState(
                monthStartDate = monthStart,
                monthEndDate = today,
                totalSales = monthlyTotals.totalSales,
                totalCashReceived = monthlyTotals.cashReceived,
                totalOutstandingDue = monthlyTotals.outstandingDue,
                totalPartialPaymentsReceived = monthlyTotals.partialPaymentsReceived,
                totalProductsSoldQty = monthlyTotals.totalProductsSoldQuantity,
                salesCount = monthlyTotals.filteredSales.size,
                totalStockInValue = monthlyStockIn.sumOf { max(0.0, it.totalValue) },
                totalDueCollected = monthlyDueCollected,
                activeCustomersCount = monthlyActiveCustomers
            )
        )
    }

    private fun computePeriodTotals(
        periodSales: List<SaleEntity>,
        periodPayments: List<CustomerPaymentEntity>,
        itemsBySaleId: Map<String, List<SaleItemEntity>>,
        productById: Map<String, ShopProductEntity>
    ): PeriodFinancialTotals {
        var totalSales = 0.0
        var cashFromSales = 0.0
        var partialReceived = 0.0
        var outstandingDue = 0.0

        for (sale in periodSales) {
            val saleTotal = max(0.0, sale.totalAmount)
            val paid = when {
                sale.paymentType.equals("CASH", ignoreCase = true) ->
                    if (sale.paidAmount > 0.0) sale.paidAmount.coerceAtMost(saleTotal) else saleTotal
                sale.paymentType.equals("DUE", ignoreCase = true) -> 0.0
                else -> sale.paidAmount.coerceIn(0.0, saleTotal)
            }
            val due = when {
                sale.paymentType.equals("CASH", ignoreCase = true) -> 0.0
                sale.dueAmount > 0.0 -> sale.dueAmount.coerceAtMost(saleTotal)
                else -> max(0.0, saleTotal - paid)
            }
            totalSales += saleTotal
            cashFromSales += paid
            outstandingDue += due
            if (sale.paymentType.equals("PARTIAL", ignoreCase = true)) {
                partialReceived += paid
            }
        }

        val duePaymentsCollected = periodPayments.sumOf { max(0.0, it.amount) }
        val totalCashReceived = cashFromSales + duePaymentsCollected

        val saleById = periodSales.associateBy { it.id }
        val effectiveItems = periodSales.flatMap { sale ->
            ShopRepository.resolveSaleItems(sale, itemsBySaleId)
        }
        val totalUnitsSold = effectiveItems.sumOf { max(0.0, it.quantity) }

        val productsSold = effectiveItems.groupBy { it.productId }
            .mapNotNull { (pid, list) ->
                val first = list.firstOrNull() ?: return@mapNotNull null
                val linkedSale = saleById[first.saleId] ?: return@mapNotNull null
                val matchedProduct = productById[pid]
                TodayProductSoldSummary(
                    productId = pid,
                    productName = first.productName,
                    companyName = first.companyName,
                    packageSize = first.packageSize,
                    unit = first.unit,
                    totalQuantity = list.sumOf { max(0.0, it.quantity) },
                    totalAmount = list.sumOf { max(0.0, it.subtotal) },
                    latestSale = linkedSale,
                    photoLocalPath = matchedProduct?.photoLocalPath.orEmpty(),
                    photoUrl = matchedProduct?.photoUrl.orEmpty()
                )
            }
            .sortedByDescending { it.totalAmount }

        return PeriodFinancialTotals(
            filteredSales = periodSales,
            totalSales = totalSales,
            cashReceived = totalCashReceived,
            outstandingDue = outstandingDue,
            partialPaymentsReceived = partialReceived,
            totalProductsSoldQuantity = totalUnitsSold,
            productsSoldBreakdown = productsSold
        )
    }
}
