package com.example.data.remote

import com.example.core.Formatters
import com.example.data.local.DaePesticideCompanyEntity
import com.example.data.local.DaePesticideProductEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed class DaeFetchResult {
    data class Success(
        val companies: List<DaePesticideCompanyEntity>,
        val products: List<DaePesticideProductEntity>,
        val sourceUrl: String
    ) : DaeFetchResult()

    data class Unavailable(
        val reason: String
    ) : DaeFetchResult()
}

/**
 * Fetches and parses official registered pesticide companies & products directly from
 * Bangladesh Department of Agricultural Extension (DAE): https://prism.dae.gov.bd/pesticide-list
 * Never generates fake, placeholder, or hardcoded product/company rows.
 */
object DaePesticideFetcher {
    const val OFFICIAL_DAE_URL = "https://prism.dae.gov.bd/pesticide-list"
    const val SECONDARY_DAE_PPW_URL = "https://ppw.krishi.gov.bd/"
    private const val MAX_PAGES = 40

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun fetchFromOfficialPortal(
        targetUrl: String = OFFICIAL_DAE_URL
    ): DaeFetchResult = withContext(Dispatchers.IO) {
        val syncedAt = Formatters.nowIsoTimestamp()
        val collectedProducts = linkedMapOf<String, DaePesticideProductEntity>()
        val discoveredEndpoints = linkedSetOf<String>()
        val visitedUrls = hashSetOf<String>()
        var lastError: String? = null
        var successfulSourceUrl = targetUrl

        suspend fun crawlPortal(entryUrl: String) {
            var nextUrl: String? = entryUrl
            var pagesFetched = 0

            while (nextUrl != null && pagesFetched < MAX_PAGES) {
                val currentUrl = nextUrl
                nextUrl = null
                if (!visitedUrls.add(currentUrl)) break
                pagesFetched++

                val bodyResult = executeGet(currentUrl)
                if (bodyResult.isFailure) {
                    lastError = bodyResult.exceptionOrNull()?.localizedMessage
                        ?: "Failed to reach $currentUrl"
                    break
                }

                val (contentType, body) = bodyResult.getOrThrow()
                if (body.isBlank()) break

                val isJson = contentType.contains("json", ignoreCase = true) ||
                    body.trimStart().startsWith("{") ||
                    body.trimStart().startsWith("[")

                if (isJson) {
                    val parsed = parseJsonPayload(body, currentUrl, syncedAt)
                    parsed.forEach { collectedProducts[it.id] = it }
                } else {
                    parseHtmlTables(body, currentUrl, syncedAt).forEach {
                        collectedProducts[it.id] = it
                    }

                    extractEmbeddedJsonBlobs(body).forEach { blob ->
                        parseJsonPayload(blob, currentUrl, syncedAt).forEach {
                            collectedProducts[it.id] = it
                        }
                    }

                    if (collectedProducts.isEmpty()) {
                        discoverAjaxEndpoints(body, currentUrl).forEach { ep ->
                            if (ep !in visitedUrls) discoveredEndpoints.add(ep)
                        }
                    }

                    nextUrl = discoverNextPageUrl(body, currentUrl)?.takeIf { it !in visitedUrls }
                }
            }

            for (endpoint in discoveredEndpoints.take(10)) {
                if (!visitedUrls.add(endpoint)) continue
                val res = executeGet(endpoint)
                if (res.isSuccess) {
                    val (_, epBody) = res.getOrThrow()
                    if (epBody.trimStart().startsWith("{") || epBody.trimStart().startsWith("[")) {
                        parseJsonPayload(epBody, endpoint, syncedAt).forEach {
                            collectedProducts[it.id] = it
                        }
                    } else {
                        parseHtmlTables(epBody, endpoint, syncedAt).forEach {
                            collectedProducts[it.id] = it
                        }
                    }
                }
            }
        }

        crawlPortal(targetUrl)

        if (collectedProducts.isEmpty() && targetUrl == OFFICIAL_DAE_URL) {
            crawlPortal(SECONDARY_DAE_PPW_URL)
            if (collectedProducts.isNotEmpty()) {
                successfulSourceUrl = SECONDARY_DAE_PPW_URL
            }
        }

        if (collectedProducts.isEmpty()) {
            return@withContext DaeFetchResult.Unavailable(
                lastError ?: "DAE পোর্টাল থেকে নিবন্ধিত পণ্যের তালিকা লোড করা যায়নি / Could not load official DAE list from prism.dae.gov.bd"
            )
        }

        val productsList = collectedProducts.values.toList()
        val companies = buildCompanySummaries(productsList, successfulSourceUrl, syncedAt)
        DaeFetchResult.Success(
            companies = companies,
            products = productsList,
            sourceUrl = successfulSourceUrl
        )
    }

    private fun executeGet(url: String): Result<Pair<String, String>> = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/json,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .get()
            .build()
        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} from $url")
            }
            val contentType = resp.header("Content-Type").orEmpty()
            val body = resp.body?.string().orEmpty()
            contentType to body
        }
    }

    fun buildCompanySummaries(
        products: List<DaePesticideProductEntity>,
        sourceUrl: String = OFFICIAL_DAE_URL,
        syncedAt: String = Formatters.nowIsoTimestamp()
    ): List<DaePesticideCompanyEntity> {
        return products
            .groupBy { it.companyId }
            .map { (compId, list) ->
                val sample = list.first()
                DaePesticideCompanyEntity(
                    id = compId,
                    name = sample.companyName,
                    nameBn = "",
                    sourceUrl = sourceUrl,
                    registeredProductCount = list.size,
                    isOfficiallyVerified = true,
                    lastSyncedAt = syncedAt,
                    normalizedName = com.example.data.local.CatalogNormalizer.normalizeCompanyName(sample.companyName),
                    source = "dae",
                    createdAt = syncedAt
                )
            }
            .sortedBy { it.name.lowercase(Locale.US) }
    }

    fun parseJsonPayload(
        rawJson: String,
        sourceUrl: String = OFFICIAL_DAE_URL,
        syncedAt: String = Formatters.nowIsoTimestamp()
    ): List<DaePesticideProductEntity> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()

        val arraysToInspect = mutableListOf<JSONArray>()
        if (trimmed.startsWith("[")) {
            runCatching { JSONArray(trimmed) }.getOrNull()?.let { arraysToInspect.add(it) }
        } else if (trimmed.startsWith("{")) {
            runCatching { JSONObject(trimmed) }.getOrNull()?.let { root ->
                collectArraysFromJsonObject(root, arraysToInspect, depth = 0)
            }
        }

        val results = mutableListOf<DaePesticideProductEntity>()
        for (arr in arraysToInspect) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                mapJsonObjectToProduct(obj, sourceUrl, syncedAt)?.let { results.add(it) }
            }
        }
        return results
    }

    private fun collectArraysFromJsonObject(obj: JSONObject, out: MutableList<JSONArray>, depth: Int) {
        if (depth > 4) return
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val value = obj.opt(k)
            when (value) {
                is JSONArray -> if (value.length() > 0 && value.optJSONObject(0) != null) out.add(value)
                is JSONObject -> collectArraysFromJsonObject(value, out, depth + 1)
            }
        }
    }

    private fun mapJsonObjectToProduct(
        obj: JSONObject,
        sourceUrl: String,
        syncedAt: String
    ): DaePesticideProductEntity? {
        val lowerMap = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)
            when (v) {
                is JSONObject -> {
                    val nestedName = v.optString("name")
                        .ifBlank { v.optString("title") }
                        .ifBlank { v.optString("company_name") }
                        .ifBlank { v.optString("brand_name") }
                    if (nestedName.isNotBlank()) {
                        lowerMap[k.lowercase(Locale.US)] = nestedName
                    }
                }
                is JSONArray -> Unit
                else -> {
                    val str = v?.toString()?.takeIf { it != "null" }?.trim().orEmpty()
                    if (str.isNotBlank()) lowerMap[k.lowercase(Locale.US)] = str
                }
            }
        }

        val brand = firstMatchingField(
            lowerMap,
            "brand_name", "trade_name", "pesticide_name", "product_name", "brand", "name",
            "ট্রেড নাম", "বালাইনাশকের নাম"
        )
        val brandBn = firstMatchingField(
            lowerMap,
            "brand_name_bn", "product_name_bn", "trade_name_bn", "বাংলা নাম"
        )
        val regNo = firstMatchingField(
            lowerMap,
            "registration_number", "registration_no", "reg_no", "ap_no", "reg_number", "registration",
            "রেজিস্ট্রেশন", "নিবন্ধন"
        )
        val company = firstMatchingField(
            lowerMap,
            "company_name", "company", "importer_name", "importer", "registration_holder", "manufacturer",
            "কোম্পানির নাম", "কোম্পানি", "আমদানিকারক"
        )
        val generic = firstMatchingField(
            lowerMap,
            "generic_name", "active_ingredient", "common_name", "generic", "ingredient",
            "জেনেরিক নাম", "সক্রিয় উপাদান"
        )
        val formulation = firstMatchingField(lowerMap, "formulation", "formulation_type", "ফর্মুলেশন")
        val strength = firstMatchingField(lowerMap, "strength", "concentration", "percentage", "dose", "মাত্রা")
        val category = firstMatchingField(
            lowerMap,
            "pesticide_category", "category", "pesticide_type", "group", "type", "ধরন", "শ্রেণি"
        )
        val cropUse = firstMatchingField(lowerMap, "crop_use", "crop", "crops", "recommended_crops", "ফসল")
        val recommendedPests = firstMatchingField(lowerMap, "target_pest", "pest", "pests", "recommended_pests", "বালাই", "পোকা")
        val dosage = firstMatchingField(lowerMap, "dosage", "dose", "application_rate", "মাত্রা")
        val packSize = firstMatchingField(lowerMap, "pack_size", "package_size", "pack", "প্যাক")

        if (brand.isBlank() || (company.isBlank() && regNo.isBlank())) return null
        val effectiveCompany = company.ifBlank { "Unknown Company" }
        val compId = stableCompanyId(effectiveCompany)
        val prodId = stableProductId(compId, regNo, brand, packSize)
        val combinedCropUse = listOfNotNull(
            cropUse.takeIf { it.isNotBlank() },
            recommendedPests.takeIf { it.isNotBlank() },
            dosage.takeIf { it.isNotBlank() }?.let { "মাত্রা: $it" }
        ).joinToString(" • ")

        return DaePesticideProductEntity(
            id = prodId,
            companyId = compId,
            companyName = effectiveCompany,
            brandName = brand,
            brandNameBn = brandBn,
            registrationNumber = regNo,
            genericName = generic,
            formulation = formulation,
            strength = strength,
            pesticideCategory = category.ifBlank { "Pesticide" },
            cropUse = combinedCropUse,
            packSize = packSize,
            unit = inferUnitFromPack(packSize),
            sourceUrl = sourceUrl,
            isOfficiallyVerified = true,
            lastSyncedAt = syncedAt,
            normalizedProductName = com.example.data.local.CatalogNormalizer.normalizeProductName(brand),
            recommendedCrops = cropUse,
            recommendedPests = recommendedPests,
            dosage = dosage,
            source = "dae",
            createdAt = syncedAt
        )
    }

    fun parseHtmlTables(
        html: String,
        sourceUrl: String = OFFICIAL_DAE_URL,
        syncedAt: String = Formatters.nowIsoTimestamp()
    ): List<DaePesticideProductEntity> {
        val results = mutableListOf<DaePesticideProductEntity>()
        val tableRegex = Regex("""<table\b[^>]*>(.*?)</table>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val trRegex = Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val thOrTdRegex = Regex("""<(t[hd])\b[^>]*>(.*?)</\1>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

        for (tableMatch in tableRegex.findAll(html)) {
            val tableBody = tableMatch.groupValues[1]
            val rows = trRegex.findAll(tableBody).toList()
            if (rows.size < 2) continue

            var headerColumns: List<String>? = null
            for (rowMatch in rows) {
                val cells = thOrTdRegex.findAll(rowMatch.groupValues[1]).toList()
                if (cells.isEmpty()) continue
                val isHeaderRow = cells.all { it.groupValues[1].equals("th", ignoreCase = true) }
                val cellTexts = cells.map { cleanHtmlText(it.groupValues[2]) }

                if (headerColumns == null && (isHeaderRow || looksLikePesticideHeader(cellTexts))) {
                    headerColumns = cellTexts.map { it.lowercase(Locale.US) }
                    continue
                }

                if (headerColumns != null && cellTexts.size >= 3) {
                    mapTableRowToProduct(headerColumns, cellTexts, sourceUrl, syncedAt)
                        ?.let { results.add(it) }
                }
            }
        }
        return results
    }

    private fun looksLikePesticideHeader(cells: List<String>): Boolean {
        val joined = cells.joinToString(" ").lowercase(Locale.US)
        val hasBrand = joined.contains("trade") || joined.contains("brand") || joined.contains("ট্রেড") || joined.contains("বালাইনাশক")
        val hasRegOrCompany = joined.contains("reg") || joined.contains("company") || joined.contains("রেজিস্ট্রেশন") || joined.contains("কোম্পানি")
        return hasBrand && hasRegOrCompany
    }

    private fun mapTableRowToProduct(
        headers: List<String>,
        cells: List<String>,
        sourceUrl: String,
        syncedAt: String
    ): DaePesticideProductEntity? {
        val rowMap = mutableMapOf<String, String>()
        headers.forEachIndexed { idx, header ->
            if (idx < cells.size) {
                val v = cells[idx].trim()
                if (v.isNotBlank() && v != "-" && v != "—") {
                    rowMap[header] = v
                }
            }
        }

        val brand = firstMatchingField(rowMap, "trade", "brand", "product", "pesticide", "ট্রেড", "বালাইনাশকের নাম", "ব্র্যান্ড")
        val brandBn = firstMatchingField(rowMap, "brand_name_bn", "product_name_bn", "বাংলা নাম")
        val regNo = firstMatchingField(rowMap, "reg", "ap", "registration", "রেজিস্ট্রেশন", "নিবন্ধন")
        val company = firstMatchingField(rowMap, "company", "importer", "holder", "manufacturer", "কোম্পানি", "আমদানিকারক")
        val generic = firstMatchingField(rowMap, "generic", "active", "common", "ingredient", "জেনেরিক", "উপাদান")
        val formulation = firstMatchingField(rowMap, "formulation", "ফর্মুলেশন")
        val strength = firstMatchingField(rowMap, "strength", "concentration", "dose", "মাত্রা")
        val category = firstMatchingField(rowMap, "category", "group", "class", "type", "ধরন", "শ্রেণি")
        val cropUse = firstMatchingField(rowMap, "crop", "use", "ফসল")
        val recommendedPests = firstMatchingField(rowMap, "pest", "target", "বালাই", "পোকা")
        val dosage = firstMatchingField(rowMap, "dosage", "dose", "rate", "প্রয়োগ")
        val packSize = firstMatchingField(rowMap, "pack", "size", "প্যাক")

        if (brand.isBlank() || company.isBlank()) return null

        val compId = stableCompanyId(company)
        val prodId = stableProductId(compId, regNo, brand, packSize)
        val combinedCropUse = listOfNotNull(
            cropUse.takeIf { it.isNotBlank() },
            recommendedPests.takeIf { it.isNotBlank() },
            dosage.takeIf { it.isNotBlank() }?.let { "মাত্রা: $it" }
        ).joinToString(" • ")

        return DaePesticideProductEntity(
            id = prodId,
            companyId = compId,
            companyName = company,
            brandName = brand,
            brandNameBn = brandBn,
            registrationNumber = regNo,
            genericName = generic,
            formulation = formulation,
            strength = strength,
            pesticideCategory = category.ifBlank { "Pesticide" },
            cropUse = combinedCropUse,
            packSize = packSize,
            unit = inferUnitFromPack(packSize),
            sourceUrl = sourceUrl,
            isOfficiallyVerified = true,
            lastSyncedAt = syncedAt,
            normalizedProductName = com.example.data.local.CatalogNormalizer.normalizeProductName(brand),
            recommendedCrops = cropUse,
            recommendedPests = recommendedPests,
            dosage = dosage,
            source = "dae",
            createdAt = syncedAt
        )
    }

    private fun firstMatchingField(map: Map<String, String>, vararg keys: String): String {
        for (k in keys) {
            val exact = map[k]
            if (!exact.isNullOrBlank()) return exact
            val partial = map.entries.firstOrNull { (header, _) -> header.contains(k) }?.value
            if (!partial.isNullOrBlank()) return partial
        }
        return ""
    }

    private fun extractEmbeddedJsonBlobs(html: String): List<String> {
        val blobs = mutableListOf<String>()
        val nextDataRegex = Regex("""<script[^>]*id="__NEXT_DATA__"[^>]*>(.*?)</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        nextDataRegex.find(html)?.groupValues?.getOrNull(1)?.let { blobs.add(it) }

        val inertiaRegex = Regex("""data-page="([^"]+)"""")
        inertiaRegex.find(html)?.groupValues?.getOrNull(1)?.let { encoded ->
            blobs.add(decodeHtmlEntities(encoded))
        }
        return blobs
    }

    private fun discoverAjaxEndpoints(html: String, baseUrl: String): List<String> {
        val endpoints = linkedSetOf<String>()
        val urlRegex = Regex("""["']((?:https?://prism\.dae\.gov\.bd)?/[a-zA-Z0-9_\-/]*pesticide[a-zA-Z0-9_\-/]*(?:\?[^"']*)?)["']""")
        for (m in urlRegex.findAll(html)) {
            val candidate = m.groupValues[1]
            val resolved = resolveUrl(baseUrl, candidate)
            if (resolved != baseUrl) endpoints.add(resolved)
        }
        return endpoints.toList()
    }

    private fun discoverNextPageUrl(html: String, baseUrl: String): String? {
        val relNext = Regex("""<a[^>]*rel=["']next["'][^>]*href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
        val hrefBeforeRel = Regex("""<a[^>]*href=["']([^"']+)["'][^>]*rel=["']next["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
        val raw = relNext ?: hrefBeforeRel ?: return null
        return resolveUrl(baseUrl, decodeHtmlEntities(raw))
    }

    private fun resolveUrl(baseUrl: String, relative: String): String {
        if (relative.startsWith("http://") || relative.startsWith("https://")) return relative
        val origin = Regex("""^(https?://[^/]+)""").find(baseUrl)?.groupValues?.getOrNull(1)
            ?: "https://prism.dae.gov.bd"
        return if (relative.startsWith("/")) "$origin$relative" else "$origin/$relative"
    }

    private fun cleanHtmlText(fragment: String): String {
        val withoutTags = fragment.replace(Regex("""<[^>]+>"""), " ")
        return decodeHtmlEntities(withoutTags).replace(Regex("""\s+"""), " ").trim()
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    fun stableCompanyId(companyName: String): String {
        val normalized = com.example.data.local.CatalogNormalizer.normalizeCompanyName(companyName)
        return "dae_co_${shortSha(normalized)}"
    }

    fun stableProductId(
        companyId: String,
        registrationNumber: String,
        brandName: String,
        packSize: String
    ): String {
        val key = "${companyId}|${registrationNumber.trim().lowercase(Locale.US)}|${brandName.trim().lowercase(Locale.US)}|${packSize.trim().lowercase(Locale.US)}"
        return "dae_pr_${shortSha(key)}"
    }

    private fun inferUnitFromPack(packSize: String): String {
        val lower = packSize.lowercase(Locale.US)
        return when {
            lower.contains("ml") || lower.contains("ltr") || Regex("""\d\s*l\b""").containsMatchIn(lower) -> "bottle"
            lower.contains("g") || lower.contains("kg") -> "packet"
            else -> "pcs"
        }
    }

    private fun shortSha(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(10).joinToString("") { "%02x".format(it) }
    }
}
