package com.example.data.local

import android.content.Context
import com.example.core.Formatters
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

@JsonClass(generateAdapter = true)
data class DaeCatalogRootJson(
    @Json(name = "catalog_version") val catalogVersion: Int = 1,
    @Json(name = "source_name") val sourceName: String = "",
    @Json(name = "primary_url") val primaryUrl: String = "https://prism.dae.gov.bd/pesticide-list",
    @Json(name = "secondary_url") val secondaryUrl: String = "https://ppw.krishi.gov.bd/",
    val companies: List<DaeCatalogCompanyJson> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DaeCatalogCompanyJson(
    val id: String = "",
    @Json(name = "company_name") val companyName: String = "",
    @Json(name = "company_name_bn") val companyNameBn: String = "",
    @Json(name = "normalized_name") val normalizedName: String = "",
    @Json(name = "is_official") val isOfficial: Boolean = true,
    val source: String = "dae",
    val products: List<DaeCatalogProductJson> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DaeCatalogProductJson(
    val id: String = "",
    @Json(name = "product_name") val productName: String = "",
    @Json(name = "product_name_bn") val productNameBn: String = "",
    @Json(name = "registration_number") val registrationNumber: String = "",
    @Json(name = "generic_name") val genericName: String = "",
    val formulation: String = "",
    val strength: String = "",
    @Json(name = "pesticide_category") val pesticideCategory: String = "",
    @Json(name = "recommended_crops") val recommendedCrops: String = "",
    @Json(name = "recommended_pests") val recommendedPests: String = "",
    val dosage: String = "",
    @Json(name = "pack_size") val packSize: String = "",
    val unit: String = ""
)

data class ParsedDaeCatalog(
    val version: Int,
    val companies: List<DaePesticideCompanyEntity>,
    val products: List<DaePesticideProductEntity>
)

object DaeCatalogSeedLoader {
    const val ASSET_FILE_NAME = "dae_pesticide_catalog.json"

    private val moshi: Moshi by lazy { Moshi.Builder().build() }

    fun loadFromAssets(
        context: Context,
        assetName: String = ASSET_FILE_NAME,
        timestamp: String = Formatters.nowIsoTimestamp()
    ): ParsedDaeCatalog {
        return context.assets.open(assetName).use { stream ->
            parseStream(stream, timestamp)
        }
    }

    fun parseStream(
        inputStream: InputStream,
        timestamp: String = Formatters.nowIsoTimestamp()
    ): ParsedDaeCatalog {
        val raw = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseJson(raw, timestamp)
    }

    fun parseJson(
        rawJson: String,
        timestamp: String = Formatters.nowIsoTimestamp()
    ): ParsedDaeCatalog {
        val adapter = moshi.adapter(DaeCatalogRootJson::class.java)
        val root = adapter.fromJson(rawJson)
            ?: return ParsedDaeCatalog(version = 0, companies = emptyList(), products = emptyList())

        val sourceUrl = root.primaryUrl.ifBlank { "https://prism.dae.gov.bd/pesticide-list" }
        val companies = mutableListOf<DaePesticideCompanyEntity>()
        val products = mutableListOf<DaePesticideProductEntity>()

        for (companyJson in root.companies) {
            val compName = companyJson.companyName.trim()
            if (compName.isBlank()) continue

            val normalizedComp = companyJson.normalizedName.ifBlank {
                CatalogNormalizer.normalizeCompanyName(compName)
            }
            val companyId = companyJson.id.trim().ifBlank {
                "dae_co_${shortSha(normalizedComp)}"
            }

            val mappedProducts = mutableListOf<DaePesticideProductEntity>()
            for (prodJson in companyJson.products) {
                val brandName = prodJson.productName.trim()
                if (brandName.isBlank()) continue

                val regNo = prodJson.registrationNumber.trim()
                val packSize = prodJson.packSize.trim()
                val normalizedProd = CatalogNormalizer.normalizeProductName(brandName)
                val prodId = prodJson.id.trim().ifBlank {
                    "dae_pr_${shortSha("$companyId|$regNo|$normalizedProd|$packSize")}"
                }

                val crops = prodJson.recommendedCrops.trim()
                val pests = prodJson.recommendedPests.trim()
                val dosage = prodJson.dosage.trim()
                val combinedCropUse = listOfNotNull(
                    crops.takeIf { it.isNotBlank() },
                    pests.takeIf { it.isNotBlank() },
                    dosage.takeIf { it.isNotBlank() }?.let { "মাত্রা: $it" }
                ).joinToString(" • ")

                mappedProducts.add(
                    DaePesticideProductEntity(
                        id = prodId,
                        companyId = companyId,
                        companyName = compName,
                        brandName = brandName,
                        brandNameBn = prodJson.productNameBn.trim(),
                        registrationNumber = regNo,
                        genericName = prodJson.genericName.trim(),
                        formulation = prodJson.formulation.trim(),
                        strength = prodJson.strength.trim(),
                        pesticideCategory = prodJson.pesticideCategory.trim().ifBlank { "Pesticide" },
                        cropUse = combinedCropUse,
                        packSize = packSize,
                        unit = prodJson.unit.trim().ifBlank { inferUnit(packSize) },
                        sourceUrl = sourceUrl,
                        isOfficiallyVerified = companyJson.isOfficial,
                        lastSyncedAt = timestamp,
                        normalizedProductName = normalizedProd,
                        recommendedCrops = crops,
                        recommendedPests = pests,
                        dosage = dosage,
                        source = companyJson.source.trim().ifBlank { "dae" },
                        createdAt = timestamp
                    )
                )
            }

            companies.add(
                DaePesticideCompanyEntity(
                    id = companyId,
                    name = compName,
                    nameBn = companyJson.companyNameBn.trim(),
                    sourceUrl = sourceUrl,
                    registeredProductCount = mappedProducts.size,
                    isOfficiallyVerified = companyJson.isOfficial,
                    lastSyncedAt = timestamp,
                    normalizedName = normalizedComp,
                    source = companyJson.source.trim().ifBlank { "dae" },
                    createdAt = timestamp
                )
            )
            products.addAll(mappedProducts)
        }

        return ParsedDaeCatalog(
            version = root.catalogVersion,
            companies = companies,
            products = products
        )
    }

    private fun inferUnit(packSize: String): String {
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
