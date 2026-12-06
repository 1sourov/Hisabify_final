package com.example.data.repository

import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.*
import kotlin.math.max

enum class DashboardMetricType(val routeKey: String) {
    SALES("sales"),
    CASH("cash"),
    DUE("due"),
    PARTIAL("partial"),
    PRODUCTS_SOLD_QTY("products_sold_qty"),
    SALES_COUNT("sales_count"),
    STOCK_IN("stock_in"),
    TOTAL_STOCK("total_stock"),
    CUSTOMERS("customers"),
    TOTAL_CUSTOMER_DUE("total_customer_due");

    companion object {
        fun fromRouteKey(key: String?): DashboardMetricType {
            return entries.firstOrNull { it.routeKey.equals(key, ignoreCase = true) } ?: SALES
        }
    }
}

enum class MetricValueKind {
    TAKA,
    QUANTITY,
    COUNT
}

data class MonthlyMetricBreakdownRow(
    val month: Int, // 1..12
    val primaryAmount: Double,
    val secondaryAmount: Double = 0.0,
    val recordCount: Int = 0
)

data class MetricDetailRecord(
    val id: String,
    val date: String,
    val time: String,
    val title: String,
    val subtitle: String,
    val primaryValueText: String,
    val statusBadge: String = "",
    val linkedSale: SaleEntity? = null,
    val linkedCustomerId: String? = null,
    val linkedProductId: String? = null
)

data class DashboardMetricReportState(
    val metricType: DashboardMetricType,
    val valueKind: MetricValueKind,
    val selectedYear: Int,
    val currentYear: Int,
    val availableYears: List<Int>,
    val selectedMonth: Int?,
    val yearlyTotal: Double,
    val yearlySecondaryTotal: Double,
    val yearlyRecordCount: Int,
    val activeMonthsCount: Int,
    val monthlyRows: List<MonthlyMetricBreakdownRow>, // Always 12 entries: Jan (1) .. Dec (12)
    val records: List<MetricDetailRecord>
)

object DashboardMetricReportCalculator {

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

    fun compute(
        metricType: DashboardMetricType,
        selectedYear: Int,
        selectedMonth: Int?,
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        payments: List<CustomerPaymentEntity>,
        movements: List<StockMovementEntity>,
        customers: List<CustomerEntity>,
        products: List<ShopProductEntity>,
        strings: AppStrings,
        nowMs: Long = System.currentTimeMillis()
    ): DashboardMetricReportState {
        val currentYear = Formatters.dhakaYear(nowMs)
        val effectiveYear = selectedYear.coerceIn(2020, currentYear)
        val effectiveMonth = selectedMonth?.takeIf { it in 1..12 }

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
            val d = Formatters.resolveRecordDhakaDate(mv.movementDate, mv.createdAt)
            val y = Formatters.extractYear(d) ?: return@mapNotNull null
            val m = Formatters.extractMonth(d) ?: return@mapNotNull null
            ResolvedMovement(mv, d, y, m)
        }

        val yearsSet = buildSet {
            add(currentYear)
            add(effectiveYear)
            resolvedSales.forEach { add(it.year) }
            resolvedPayments.forEach { add(it.year) }
            resolvedMovements.forEach { add(it.year) }
        }
        val availableYears = yearsSet.sortedDescending()

        val yearSales = resolvedSales.filter { it.year == effectiveYear }
        val yearPayments = resolvedPayments.filter { it.year == effectiveYear }
        val yearMovements = resolvedMovements.filter { it.year == effectiveYear }
        val itemsBySaleId = saleItems.groupBy { it.saleId }
        val customerById = customers.associateBy { it.id }

        val valueKind = when (metricType) {
            DashboardMetricType.PRODUCTS_SOLD_QTY -> MetricValueKind.QUANTITY
            DashboardMetricType.SALES_COUNT,
            DashboardMetricType.CUSTOMERS -> MetricValueKind.COUNT
            else -> MetricValueKind.TAKA
        }

        val monthlyRows = (1..12).map { month ->
            computeMonthRow(
                metricType = metricType,
                month = month,
                monthSales = yearSales.filter { it.month == month },
                monthPayments = yearPayments.filter { it.month == month },
                monthMovements = yearMovements.filter { it.month == month },
                itemsBySaleId = itemsBySaleId
            )
        }

        val activeMonthsCount = monthlyRows.count { it.primaryAmount > 0.0 || it.recordCount > 0 }

        val (yearlyTotal, yearlySecondaryTotal, yearlyRecordCount) = when (metricType) {
            DashboardMetricType.TOTAL_STOCK -> {
                val liveStock = products.sumOf { max(0.0, it.quantity) * max(0.0, it.purchasePrice) }
                Triple(liveStock, monthlyRows.sumOf { it.primaryAmount }, products.size)
            }
            DashboardMetricType.CUSTOMERS -> {
                val yearlySalesAmt = yearSales.sumOf { max(0.0, it.sale.totalAmount) }
                Triple(customers.size.toDouble(), yearlySalesAmt, customers.size)
            }
            DashboardMetricType.TOTAL_CUSTOMER_DUE -> {
                val liveDue = customers.sumOf { max(0.0, it.totalDue) }
                val yearlyCollected = monthlyRows.sumOf { it.secondaryAmount }
                Triple(liveDue, yearlyCollected, customers.count { it.totalDue > 0.0 })
            }
            else -> {
                Triple(
                    monthlyRows.sumOf { it.primaryAmount },
                    monthlyRows.sumOf { it.secondaryAmount },
                    monthlyRows.sumOf { it.recordCount }
                )
            }
        }

        val records = buildDetailRecords(
            metricType = metricType,
            effectiveMonth = effectiveMonth,
            yearSales = yearSales,
            yearPayments = yearPayments,
            yearMovements = yearMovements,
            itemsBySaleId = itemsBySaleId,
            customerById = customerById,
            customers = customers,
            products = products,
            strings = strings
        )

        return DashboardMetricReportState(
            metricType = metricType,
            valueKind = valueKind,
            selectedYear = effectiveYear,
            currentYear = currentYear,
            availableYears = availableYears,
            selectedMonth = effectiveMonth,
            yearlyTotal = yearlyTotal,
            yearlySecondaryTotal = yearlySecondaryTotal,
            yearlyRecordCount = yearlyRecordCount,
            activeMonthsCount = activeMonthsCount,
            monthlyRows = monthlyRows,
            records = records
        )
    }

    private fun computeMonthRow(
        metricType: DashboardMetricType,
        month: Int,
        monthSales: List<ResolvedSale>,
        monthPayments: List<ResolvedPayment>,
        monthMovements: List<ResolvedMovement>,
        itemsBySaleId: Map<String, List<SaleItemEntity>>
    ): MonthlyMetricBreakdownRow {
        return when (metricType) {
            DashboardMetricType.SALES -> {
                val total = monthSales.sumOf { max(0.0, it.sale.totalAmount) }
                MonthlyMetricBreakdownRow(month, total, 0.0, monthSales.size)
            }
            DashboardMetricType.CASH -> {
                var cashSalesSum = 0.0
                var cashSaleCount = 0
                for (rs in monthSales) {
                    val paid = resolvedCashPaid(rs.sale)
                    if (paid > 0.0) {
                        cashSalesSum += paid
                        cashSaleCount++
                    }
                }
                val dueCollected = monthPayments.sumOf { max(0.0, it.payment.amount) }
                MonthlyMetricBreakdownRow(
                    month = month,
                    primaryAmount = cashSalesSum + dueCollected,
                    secondaryAmount = dueCollected,
                    recordCount = cashSaleCount + monthPayments.size
                )
            }
            DashboardMetricType.DUE -> {
                val dueSales = monthSales.filter { resolvedDueAmount(it.sale) > 0.0 }
                val dueTotal = dueSales.sumOf { resolvedDueAmount(it.sale) }
                MonthlyMetricBreakdownRow(month, dueTotal, 0.0, dueSales.size)
            }
            DashboardMetricType.PARTIAL -> {
                val partialSales = monthSales.filter { it.sale.paymentType.equals("PARTIAL", ignoreCase = true) }
                val partialPaid = partialSales.sumOf { it.sale.paidAmount.coerceIn(0.0, max(0.0, it.sale.totalAmount)) }
                MonthlyMetricBreakdownRow(month, partialPaid, 0.0, partialSales.size)
            }
            DashboardMetricType.PRODUCTS_SOLD_QTY -> {
                var qtySum = 0.0
                var amtSum = 0.0
                for (rs in monthSales) {
                    val resolvedItems = ShopRepository.resolveSaleItems(rs.sale, itemsBySaleId)
                    qtySum += resolvedItems.sumOf { max(0.0, it.quantity) }
                    amtSum += max(0.0, rs.sale.totalAmount)
                }
                MonthlyMetricBreakdownRow(month, qtySum, amtSum, monthSales.size)
            }
            DashboardMetricType.SALES_COUNT -> {
                val totalAmt = monthSales.sumOf { max(0.0, it.sale.totalAmount) }
                MonthlyMetricBreakdownRow(month, monthSales.size.toDouble(), totalAmt, monthSales.size)
            }
            DashboardMetricType.STOCK_IN,
            DashboardMetricType.TOTAL_STOCK -> {
                val stockInMoves = monthMovements.filter { it.movement.movementType == "STOCK_RECEIVED" }
                val totalVal = stockInMoves.sumOf { max(0.0, it.movement.totalValue) }
                val totalQty = stockInMoves.sumOf { max(0.0, it.movement.quantityChange) }
                MonthlyMetricBreakdownRow(month, totalVal, totalQty, stockInMoves.size)
            }
            DashboardMetricType.CUSTOMERS -> {
                val uniqueBuyers = buildSet {
                    for (rs in monthSales) {
                        val cid = rs.sale.customerId?.takeIf { it.isNotBlank() }
                        if (cid != null) add("id:$cid")
                        else if (rs.sale.customerName.isNotBlank()) add("name:${rs.sale.customerName.trim().lowercase()}")
                    }
                    for (rp in monthPayments) {
                        if (rp.payment.customerId.isNotBlank()) add("id:${rp.payment.customerId}")
                    }
                }
                val totalPurchaseAmt = monthSales.sumOf { max(0.0, it.sale.totalAmount) }
                MonthlyMetricBreakdownRow(month, uniqueBuyers.size.toDouble(), totalPurchaseAmt, monthSales.size)
            }
            DashboardMetricType.TOTAL_CUSTOMER_DUE -> {
                val dueGenerated = monthSales.sumOf { resolvedDueAmount(it.sale) }
                val dueCollected = monthPayments.sumOf { max(0.0, it.payment.amount) }
                val dueSalesCount = monthSales.count { resolvedDueAmount(it.sale) > 0.0 }
                MonthlyMetricBreakdownRow(month, dueGenerated, dueCollected, dueSalesCount + monthPayments.size)
            }
        }
    }

    private fun buildDetailRecords(
        metricType: DashboardMetricType,
        effectiveMonth: Int?,
        yearSales: List<ResolvedSale>,
        yearPayments: List<ResolvedPayment>,
        yearMovements: List<ResolvedMovement>,
        itemsBySaleId: Map<String, List<SaleItemEntity>>,
        customerById: Map<String, CustomerEntity>,
        customers: List<CustomerEntity>,
        products: List<ShopProductEntity>,
        strings: AppStrings
    ): List<MetricDetailRecord> {
        val monthSales = if (effectiveMonth == null) yearSales else yearSales.filter { it.month == effectiveMonth }
        val monthPayments = if (effectiveMonth == null) yearPayments else yearPayments.filter { it.month == effectiveMonth }
        val monthMovements = if (effectiveMonth == null) yearMovements else yearMovements.filter { it.month == effectiveMonth }

        return when (metricType) {
            DashboardMetricType.SALES,
            DashboardMetricType.SALES_COUNT -> {
                monthSales
                    .sortedWith(compareByDescending<ResolvedSale> { it.date }.thenByDescending { it.sale.createdAt })
                    .map { rs -> saleToDetailRecord(rs, itemsBySaleId, strings, Formatters.formatTaka(rs.sale.totalAmount)) }
            }
            DashboardMetricType.CASH -> {
                val saleRecs = monthSales.mapNotNull { rs ->
                    val paid = resolvedCashPaid(rs.sale)
                    if (paid <= 0.0) null
                    else saleToDetailRecord(rs, itemsBySaleId, strings, Formatters.formatTaka(paid))
                }
                val payRecs = monthPayments.map { rp ->
                    val custName = customerById[rp.payment.customerId]?.name?.ifBlank { null } ?: strings.dueLedger
                    MetricDetailRecord(
                        id = "pay_${rp.payment.id}",
                        date = rp.date,
                        time = rp.payment.paymentTime,
                        title = "${strings.dueLedger}: $custName",
                        subtitle = listOfNotNull(
                            rp.date,
                            rp.payment.paymentTime.takeIf { it.isNotBlank() },
                            rp.payment.note.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        primaryValueText = Formatters.formatTaka(rp.payment.amount),
                        statusBadge = "CASH",
                        linkedCustomerId = rp.payment.customerId
                    )
                }
                (saleRecs + payRecs).sortedWith(compareByDescending<MetricDetailRecord> { it.date }.thenByDescending { it.time })
            }
            DashboardMetricType.DUE -> {
                monthSales
                    .mapNotNull { rs ->
                        val dueAmt = resolvedDueAmount(rs.sale)
                        if (dueAmt <= 0.0) null
                        else saleToDetailRecord(rs, itemsBySaleId, strings, Formatters.formatTaka(dueAmt))
                    }
                    .sortedWith(compareByDescending<MetricDetailRecord> { it.date }.thenByDescending { it.time })
            }
            DashboardMetricType.PARTIAL -> {
                monthSales
                    .filter { it.sale.paymentType.equals("PARTIAL", ignoreCase = true) }
                    .sortedWith(compareByDescending<ResolvedSale> { it.date }.thenByDescending { it.sale.createdAt })
                    .map { rs -> saleToDetailRecord(rs, itemsBySaleId, strings, Formatters.formatTaka(rs.sale.paidAmount)) }
            }
            DashboardMetricType.PRODUCTS_SOLD_QTY -> {
                monthSales
                    .sortedWith(compareByDescending<ResolvedSale> { it.date }.thenByDescending { it.sale.createdAt })
                    .flatMap { rs ->
                        val resolved = ShopRepository.resolveSaleItems(rs.sale, itemsBySaleId)
                        resolved.mapIndexed { idx, item ->
                            val itemName = item.productName.ifBlank { strings.unnamedPhotoProduct }
                            val pkg = item.packageSize.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                            MetricDetailRecord(
                                id = "item_${rs.sale.id}_${item.id}_$idx",
                                date = rs.date,
                                time = rs.sale.saleTime,
                                title = "$itemName$pkg",
                                subtitle = listOfNotNull(
                                    rs.date,
                                    item.companyName.takeIf { it.isNotBlank() },
                                    rs.sale.customerName.takeIf { it.isNotBlank() }
                                ).joinToString(" • "),
                                primaryValueText = "${Formatters.formatQuantity(item.quantity, item.unit)} • ${Formatters.formatTaka(item.subtotal)}",
                                statusBadge = rs.sale.paymentType,
                                linkedSale = rs.sale
                            )
                        }
                    }
            }
            DashboardMetricType.STOCK_IN -> {
                monthMovements
                    .filter { it.movement.movementType == "STOCK_RECEIVED" }
                    .sortedWith(compareByDescending<ResolvedMovement> { it.date }.thenByDescending { it.movement.createdAt })
                    .map { rm ->
                        val mv = rm.movement
                        MetricDetailRecord(
                            id = "mv_${mv.id}",
                            date = rm.date,
                            time = mv.movementTime,
                            title = mv.productName,
                            subtitle = listOfNotNull(
                                rm.date,
                                mv.companyName.takeIf { it.isNotBlank() },
                                "${Formatters.formatQuantity(mv.quantityChange)} (${Formatters.formatQuantity(mv.previousStock)} → ${Formatters.formatQuantity(mv.newStock)})"
                            ).joinToString(" • "),
                            primaryValueText = Formatters.formatTaka(mv.totalValue),
                            statusBadge = "STOCK_RECEIVED",
                            linkedProductId = mv.productId.takeIf { it.isNotBlank() }
                        )
                    }
            }
            DashboardMetricType.TOTAL_STOCK -> {
                if (effectiveMonth == null) {
                    products
                        .sortedByDescending { max(0.0, it.quantity) * max(0.0, it.purchasePrice) }
                        .map { p ->
                            val stockVal = max(0.0, p.quantity) * max(0.0, p.purchasePrice)
                            val name = p.productName.ifBlank { strings.unnamedPhotoProduct }
                            val pkg = p.packageSize.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                            MetricDetailRecord(
                                id = "prod_${p.id}",
                                date = p.dateReceived,
                                time = "",
                                title = "$name$pkg",
                                subtitle = listOfNotNull(
                                    p.companyName.takeIf { it.isNotBlank() },
                                    "${strings.currentStock}: ${Formatters.formatQuantity(p.quantity, p.unit)}"
                                ).joinToString(" • "),
                                primaryValueText = Formatters.formatTaka(stockVal),
                                linkedProductId = p.id
                            )
                        }
                } else {
                    monthMovements
                        .filter { it.movement.movementType == "STOCK_RECEIVED" }
                        .sortedWith(compareByDescending<ResolvedMovement> { it.date }.thenByDescending { it.movement.createdAt })
                        .map { rm ->
                            val mv = rm.movement
                            MetricDetailRecord(
                                id = "mv_${mv.id}",
                                date = rm.date,
                                time = mv.movementTime,
                                title = mv.productName,
                                subtitle = "${rm.date} • ${Formatters.formatQuantity(mv.quantityChange)}",
                                primaryValueText = Formatters.formatTaka(mv.totalValue),
                                linkedProductId = mv.productId.takeIf { it.isNotBlank() }
                            )
                        }
                }
            }
            DashboardMetricType.CUSTOMERS -> {
                if (effectiveMonth == null) {
                    customers
                        .sortedByDescending { it.totalPurchase }
                        .map { c ->
                            MetricDetailRecord(
                                id = "cust_${c.id}",
                                date = "",
                                time = "",
                                title = c.name,
                                subtitle = listOfNotNull(
                                    c.phone.takeIf { it.isNotBlank() },
                                    c.address.takeIf { it.isNotBlank() },
                                    if (c.totalDue > 0.0) "${strings.totalDue}: ${Formatters.formatTaka(c.totalDue)}" else null
                                ).joinToString(" • ").ifBlank { strings.walkInCustomer },
                                primaryValueText = Formatters.formatTaka(c.totalPurchase),
                                linkedCustomerId = c.id
                            )
                        }
                } else {
                    monthSales
                        .sortedWith(compareByDescending<ResolvedSale> { it.date }.thenByDescending { it.sale.createdAt })
                        .map { rs -> saleToDetailRecord(rs, itemsBySaleId, strings, Formatters.formatTaka(rs.sale.totalAmount)) }
                }
            }
            DashboardMetricType.TOTAL_CUSTOMER_DUE -> {
                if (effectiveMonth == null) {
                    customers
                        .filter { it.totalDue > 0.0 }
                        .sortedByDescending { it.totalDue }
                        .map { c ->
                            MetricDetailRecord(
                                id = "due_cust_${c.id}",
                                date = "",
                                time = "",
                                title = c.name,
                                subtitle = listOfNotNull(
                                    c.phone.takeIf { it.isNotBlank() },
                                    "${strings.totalPurchase}: ${Formatters.formatTaka(c.totalPurchase)}"
                                ).joinToString(" • "),
                                primaryValueText = Formatters.formatTaka(c.totalDue),
                                statusBadge = "DUE",
                                linkedCustomerId = c.id
                            )
                        }
                } else {
                    val dueSaleRecs = monthSales.mapNotNull { rs ->
                        val dueAmt = resolvedDueAmount(rs.sale)
                        if (dueAmt <= 0.0) null
                        else saleToDetailRecord(rs, itemsBySaleId, strings, Formatters.formatTaka(dueAmt))
                    }
                    val payRecs = monthPayments.map { rp ->
                        val custName = customerById[rp.payment.customerId]?.name?.ifBlank { null } ?: strings.dueLedger
                        MetricDetailRecord(
                            id = "due_pay_${rp.payment.id}",
                            date = rp.date,
                            time = rp.payment.paymentTime,
                            title = "${strings.dueLedger}: $custName",
                            subtitle = "${rp.date} • ${strings.paidAmount}",
                            primaryValueText = Formatters.formatTaka(rp.payment.amount),
                            statusBadge = "CASH",
                            linkedCustomerId = rp.payment.customerId
                        )
                    }
                    (dueSaleRecs + payRecs).sortedWith(compareByDescending<MetricDetailRecord> { it.date }.thenByDescending { it.time })
                }
            }
        }
    }

    private fun saleToDetailRecord(
        rs: ResolvedSale,
        itemsBySaleId: Map<String, List<SaleItemEntity>>,
        strings: AppStrings,
        valueText: String
    ): MetricDetailRecord {
        val sale = rs.sale
        val lineItems = itemsBySaleId[sale.id].orEmpty().ifEmpty {
            ShopRepository.resolveSaleItems(sale, emptyMap())
        }
        val title = if (lineItems.size > 1) {
            "${lineItems.size} ${strings.itemsCountLabel} • ${lineItems.joinToString(", ") { it.productName }}"
        } else {
            val single = lineItems.firstOrNull()
            val name = single?.productName?.ifBlank { sale.productName } ?: sale.productName
            val pkg = single?.packageSize?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            "$name$pkg"
        }
        val subtitle = listOfNotNull(
            "${rs.date} ${sale.saleTime}".trim(),
            sale.customerName.takeIf { it.isNotBlank() },
            sale.referenceNumber.takeIf { it.isNotBlank() }
        ).joinToString(" • ")

        return MetricDetailRecord(
            id = "sale_${sale.id}",
            date = rs.date,
            time = sale.saleTime,
            title = title,
            subtitle = subtitle,
            primaryValueText = valueText,
            statusBadge = sale.paymentType,
            linkedSale = sale
        )
    }

    private fun resolvedCashPaid(sale: SaleEntity): Double {
        val saleTotal = max(0.0, sale.totalAmount)
        return when {
            sale.paymentType.equals("CASH", ignoreCase = true) ->
                if (sale.paidAmount > 0.0) sale.paidAmount.coerceAtMost(saleTotal) else saleTotal
            sale.paymentType.equals("DUE", ignoreCase = true) -> 0.0
            else -> sale.paidAmount.coerceIn(0.0, saleTotal)
        }
    }

    private fun resolvedDueAmount(sale: SaleEntity): Double {
        val saleTotal = max(0.0, sale.totalAmount)
        return when {
            sale.paymentType.equals("CASH", ignoreCase = true) -> 0.0
            sale.dueAmount > 0.0 -> sale.dueAmount.coerceAtMost(saleTotal)
            else -> max(0.0, saleTotal - resolvedCashPaid(sale))
        }
    }
}
