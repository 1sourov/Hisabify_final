package com.example.core

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.local.SaleEntity
import com.example.data.local.SaleItemEntity
import com.example.data.repository.ShopRepository

object ReceiptPrinter {

    fun buildPlainTextReceipt(
        sale: SaleEntity,
        shopName: String,
        customerPhone: String,
        strings: AppStrings,
        items: List<SaleItemEntity> = emptyList()
    ): String {
        val isBn = strings.lang == AppLanguage.BN
        val refNo = sale.referenceNumber.ifBlank { sale.id.take(8).uppercase() }
        val custName = sale.customerName.ifBlank { strings.walkInCustomer }
        val resolvedPhone = sale.customerPhone.ifBlank { customerPhone }
        val custLine = if (resolvedPhone.isNotBlank()) "$custName ($resolvedPhone)" else custName
        val headerShop = shopName.ifBlank { strings.appName }
        val lineItems = if (items.isNotEmpty()) items else ShopRepository.resolveSaleItems(sale, emptyMap())

        return buildString {
            appendLine("===============================")
            appendLine(headerShop)
            appendLine(if (isBn) "বিক্রয় রসিদ" else "Sales Receipt")
            appendLine("===============================")
            appendLine("${if (isBn) "রসিদ নং" else "Ref No"}: $refNo")
            appendLine("${if (isBn) "তারিখ" else "Date"}: ${sale.saleDate} ${sale.saleTime}")
            appendLine("${if (isBn) "কাস্টমার" else "Customer"}: $custLine")
            appendLine("-------------------------------")
            lineItems.forEachIndexed { idx, item ->
                val pkg = if (item.packageSize.isNotBlank()) " (${item.packageSize})" else ""
                appendLine("${idx + 1}. ${item.productName}$pkg")
                if (item.companyName.isNotBlank()) {
                    appendLine("   ${item.companyName}")
                }
                appendLine(
                    "   ${Formatters.formatQuantity(item.quantity, item.unit)} × ${Formatters.formatTaka(item.actualSalePrice)} = ${Formatters.formatTaka(item.subtotal)}"
                )
            }
            appendLine("-------------------------------")
            appendLine("${strings.totalAmount}: ${Formatters.formatTaka(sale.totalAmount)}")
            appendLine("${strings.paidAmount}: ${Formatters.formatTaka(sale.paidAmount)}")
            appendLine("${strings.dueAmount}: ${Formatters.formatTaka(sale.dueAmount)}")
            val statusText = if (isBn) strings.localizedStatus(sale.paymentType) else sale.paymentType
            appendLine("${if (isBn) "অবস্থা" else "Status"}: $statusText")
            if (sale.sellerName.isNotBlank()) {
                val sellerDisplay = if (isBn && sale.sellerName.equals("OWNER", true)) strings.ownerLabel
                else if (isBn && sale.sellerName.equals("SALESMAN", true)) strings.salesmanRoleLabel
                else sale.sellerName
                appendLine("${if (isBn) "বিক্রেতা" else "Seller"}: $sellerDisplay")
            }
            if (sale.notes.isNotBlank()) {
                appendLine("${strings.notes}: ${sale.notes}")
            }
            appendLine("===============================")
        }
    }

    fun buildHtmlReceipt(
        sale: SaleEntity,
        shopName: String,
        customerPhone: String,
        strings: AppStrings,
        items: List<SaleItemEntity> = emptyList()
    ): String {
        val isBn = strings.lang == AppLanguage.BN
        val refNo = escapeHtml(sale.referenceNumber.ifBlank { sale.id.take(8).uppercase() })
        val headerShop = escapeHtml(shopName.ifBlank { strings.appName })
        val custName = escapeHtml(sale.customerName.ifBlank { strings.walkInCustomer })
        val resolvedPhone = sale.customerPhone.ifBlank { customerPhone }
        val phoneHtml = if (resolvedPhone.isNotBlank()) " (${escapeHtml(resolvedPhone)})" else ""
        val totalStr = escapeHtml(Formatters.formatTaka(sale.totalAmount))
        val paidStr = escapeHtml(Formatters.formatTaka(sale.paidAmount))
        val dueStr = escapeHtml(Formatters.formatTaka(sale.dueAmount))
        val rawSeller = sale.sellerName.ifBlank { strings.ownerLabel }
        val seller = escapeHtml(
            if (isBn && rawSeller.equals("OWNER", true)) strings.ownerLabel
            else if (isBn && rawSeller.equals("SALESMAN", true)) strings.salesmanRoleLabel
            else rawSeller
        )
        val paymentLabel = escapeHtml(if (isBn) strings.localizedStatus(sale.paymentType) else sale.paymentType)
        val lineItems = if (items.isNotEmpty()) items else ShopRepository.resolveSaleItems(sale, emptyMap())

        val itemsHtml = lineItems.joinToString("\n") { item ->
            val pkg = if (item.packageSize.isNotBlank()) " (${item.packageSize})" else ""
            val title = escapeHtml("${item.productName}$pkg")
            val comp = if (item.companyName.isNotBlank()) {
                """<div style="font-size:11px;color:#555;">${escapeHtml(item.companyName)}</div>"""
            } else ""
            val qtyPrice = escapeHtml("${Formatters.formatQuantity(item.quantity, item.unit)} × ${Formatters.formatTaka(item.actualSalePrice)}")
            val subStr = escapeHtml(Formatters.formatTaka(item.subtotal))
            """
            <div style="margin:6px 0;">
              <div class="bold" style="font-size:13px;">$title</div>
              $comp
              <div class="row"><span>$qtyPrice</span><span class="bold">$subStr</span></div>
            </div>
            """.trimIndent()
        }

        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <style>
                body { font-family: sans-serif; color: #111; margin: 18px; }
                .box { max-width: 360px; margin: 0 auto; border: 1px solid #ccc; padding: 16px; border-radius: 8px; }
                h2 { margin: 0 0 4px 0; text-align: center; color: #145A32; }
                .sub { text-align: center; font-size: 13px; color: #555; margin-bottom: 12px; }
                .row { display: flex; justify-content: space-between; font-size: 13px; margin: 4px 0; }
                .hr { border-top: 1px dashed #999; margin: 10px 0; }
                .bold { font-weight: bold; }
                .total { font-size: 16px; font-weight: bold; color: #145A32; }
                .due { color: #B91C1C; font-weight: bold; }
                .foot { text-align: center; font-size: 12px; color: #666; margin-top: 14px; }
              </style>
            </head>
            <body>
              <div class="box">
                <h2>$headerShop</h2>
                <div class="sub">${if (isBn) "বিক্রয় রসিদ • Hisabify" else "Sales Receipt • Hisabify"}</div>
                <div class="row"><span>${if (isBn) "রসিদ নং" else "Ref No"}</span><span class="bold">$refNo</span></div>
                <div class="row"><span>${if (isBn) "তারিখ" else "Date"}</span><span>${escapeHtml(sale.saleDate)} ${escapeHtml(sale.saleTime)}</span></div>
                <div class="row"><span>${if (isBn) "কাস্টমার" else "Customer"}</span><span>$custName$phoneHtml</span></div>
                <div class="hr"></div>
                $itemsHtml
                <div class="hr"></div>
                <div class="row total"><span>${escapeHtml(strings.totalAmount)}</span><span>$totalStr</span></div>
                <div class="row"><span>${escapeHtml(strings.paidAmount)}</span><span>$paidStr</span></div>
                <div class="row due"><span>${escapeHtml(strings.dueAmount)}</span><span>$dueStr</span></div>
                <div class="row"><span>${if (isBn) "পেমেন্ট" else "Payment"}</span><span class="bold">$paymentLabel</span></div>
                <div class="row"><span>${if (isBn) "বিক্রেতা" else "Seller"}</span><span>$seller</span></div>
                <div class="foot">${if (isBn) "ধন্যবাদ!" else "Thank you!"}</div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun printSaleReceipt(
        context: Context,
        sale: SaleEntity,
        shopName: String,
        customerPhone: String,
        strings: AppStrings,
        items: List<SaleItemEntity> = emptyList()
    ) {
        val html = buildHtmlReceipt(sale, shopName, customerPhone, strings, items)
        val webView = WebView(context)
        val ref = sale.referenceNumber.ifBlank { sale.id.take(8) }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                val jobName = "HisabKhata_Receipt_$ref"
                val adapter = view.createPrintDocumentAdapter(jobName)
                printManager.print(jobName, adapter, PrintAttributes.Builder().build())
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }

    fun shareSaleReceipt(
        context: Context,
        sale: SaleEntity,
        shopName: String,
        customerPhone: String,
        strings: AppStrings,
        items: List<SaleItemEntity> = emptyList()
    ) {
        val text = buildPlainTextReceipt(sale, shopName, customerPhone, strings, items)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${shopName.ifBlank { strings.appName }} - ${sale.referenceNumber}")
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, strings.printReceipt).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
