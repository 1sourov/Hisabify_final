package com.example.scanner

import com.example.data.local.DaePesticideProductEntity
import com.example.data.local.MasterProductEntity
import com.example.data.local.ShopProductEntity
import java.util.Locale

enum class CodeScanFilter {
    ALL,
    QR_ONLY,
    BARCODE_ONLY
}

data class ScanExtraction(
    val barcodes: List<String> = emptyList(),
    val qrCodes: List<String> = emptyList(),
    val detectedPackageSizes: List<String> = emptyList(),
    val detectedRegistrationNumbers: List<String> = emptyList(),
    val detectedFormulations: List<String> = emptyList(),
    val detectedStrengths: List<String> = emptyList(),
    val rawText: String = ""
)

sealed class ScanMatchResult {
    data class MatchedShopProduct(
        val product: ShopProductEntity,
        val extraction: ScanExtraction
    ) : ScanMatchResult()

    data class MatchedDaeProduct(
        val product: DaePesticideProductEntity,
        val extraction: ScanExtraction
    ) : ScanMatchResult()

    data class MatchedMasterProduct(
        val product: MasterProductEntity,
        val extraction: ScanExtraction
    ) : ScanMatchResult()

    data class NotIdentified(
        val extraction: ScanExtraction
    ) : ScanMatchResult()
}

object ProductScannerEngine {
    private val PACKAGE_REGEX = Regex(
        """\b(\d+(?:\.\d+)?)\s*(ml|mL|ML|l|L|ltr|LTR|g|gm|GM|kg|KG|mg|MG|pcs|PCS|tab|TAB)\b"""
    )

    private val REG_NUMBER_REGEX = Regex(
        """\b(AP(?:\s*-\s*BIO)?|PHP)\s*[-:]?\s*(\d{2,6})\b""",
        RegexOption.IGNORE_CASE
    )

    private val FORMULATION_REGEX = Regex(
        """\b(EC|WP|WG|WDG|SC|SG|SL|SP|GR|DP|CS|EW|OD|FS|ME|ULV)\b"""
    )

    private val STRENGTH_REGEX = Regex(
        """\b(\d+(?:\.\d+)?)\s*(%|(?:EC|WP|WG|WDG|SC|SG|SL|SP|GR|g/L|g/kg|mg/L|w/w|w/v)\b)""",
        RegexOption.IGNORE_CASE
    )

    fun extractPackageSizes(text: String): List<String> {
        return PACKAGE_REGEX.findAll(text)
            .map { match ->
                val num = match.groupValues[1]
                val unit = match.groupValues[2].lowercase(Locale.US)
                    .let { if (it == "l" || it == "ltr") "L" else if (it == "gm") "g" else it }
                "$num$unit"
            }
            .distinct()
            .toList()
    }

    fun extractRegistrationNumbers(text: String): List<String> {
        return REG_NUMBER_REGEX.findAll(text)
            .map { match ->
                val prefix = match.groupValues[1].uppercase(Locale.US).replace(Regex("\\s+"), "")
                val digits = match.groupValues[2]
                "$prefix-$digits"
            }
            .distinct()
            .toList()
    }

    fun extractFormulations(text: String): List<String> {
        return FORMULATION_REGEX.findAll(text)
            .map { it.groupValues[1].uppercase(Locale.US) }
            .distinct()
            .toList()
    }

    fun extractStrengths(text: String): List<String> {
        return STRENGTH_REGEX.findAll(text)
            .map { "${it.groupValues[1]}${it.groupValues[2]}" }
            .distinct()
            .toList()
    }

    fun normalizeToken(value: String): String =
        value.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    fun matchExtraction(
        extraction: ScanExtraction,
        shopProducts: List<ShopProductEntity>,
        masterProducts: List<MasterProductEntity>,
        preferShopInventory: Boolean,
        daeProducts: List<DaePesticideProductEntity> = emptyList(),
        scopedCompanyName: String? = null,
        shopInventoryOnly: Boolean = false,
        codeFilter: CodeScanFilter = CodeScanFilter.ALL
    ): ScanMatchResult {
        val qrCodes = extraction.qrCodes.map { it.trim() }.filter { it.isNotEmpty() }
        val barcodes = extraction.barcodes.map { it.trim() }.filter { it.isNotEmpty() }
        val allCodes = when (codeFilter) {
            CodeScanFilter.QR_ONLY -> qrCodes
            CodeScanFilter.BARCODE_ONLY -> barcodes
            CodeScanFilter.ALL -> (barcodes + qrCodes).distinct()
        }

        val regNos = extraction.detectedRegistrationNumbers
            .map { normalizeToken(it) }
            .filter { it.isNotBlank() }

        val scopedDaeProducts = if (scopedCompanyName.isNullOrBlank()) {
            daeProducts
        } else {
            daeProducts.filter { it.companyName.equals(scopedCompanyName.trim(), ignoreCase = true) }
        }

        // 1. Exact Barcode / QR / Product Code match in Shop Inventory
        if (allCodes.isNotEmpty()) {
            val shopCodeMatch = when (codeFilter) {
                CodeScanFilter.QR_ONLY -> shopProducts.firstOrNull { p ->
                    allCodes.any { code ->
                        (p.qrCode.isNotBlank() && p.qrCode.equals(code, ignoreCase = true)) ||
                            (p.barcode.isNotBlank() && p.barcode.equals(code, ignoreCase = true)) ||
                            (p.productCode.isNotBlank() && p.productCode.equals(code, ignoreCase = true))
                    }
                }
                CodeScanFilter.BARCODE_ONLY -> shopProducts.firstOrNull { p ->
                    allCodes.any { code ->
                        (p.barcode.isNotBlank() && p.barcode.equals(code, ignoreCase = true)) ||
                            (p.qrCode.isNotBlank() && p.qrCode.equals(code, ignoreCase = true)) ||
                            (p.productCode.isNotBlank() && p.productCode.equals(code, ignoreCase = true))
                    }
                }
                CodeScanFilter.ALL -> shopProducts.firstOrNull { p ->
                    allCodes.any { code ->
                        (p.barcode.isNotBlank() && p.barcode.equals(code, ignoreCase = true)) ||
                            (p.qrCode.isNotBlank() && p.qrCode.equals(code, ignoreCase = true)) ||
                            (p.productCode.isNotBlank() && p.productCode.equals(code, ignoreCase = true))
                    }
                }
            }
            if (shopCodeMatch != null) {
                return ScanMatchResult.MatchedShopProduct(shopCodeMatch, extraction)
            }

            if (!preferShopInventory && !shopInventoryOnly) {
                val masterCodeMatch = masterProducts.firstOrNull { p ->
                    allCodes.any { code ->
                        (p.barcode.isNotBlank() && p.barcode.equals(code, ignoreCase = true)) ||
                            (p.qrCode.isNotBlank() && p.qrCode.equals(code, ignoreCase = true)) ||
                            (p.productCode.isNotBlank() && p.productCode.equals(code, ignoreCase = true))
                    }
                }
                if (masterCodeMatch != null) {
                    return ScanMatchResult.MatchedMasterProduct(masterCodeMatch, extraction)
                }
            }
        }

        // Strict code-only scans never fall through to fuzzy OCR text
        if (codeFilter != CodeScanFilter.ALL) {
            return ScanMatchResult.NotIdentified(extraction)
        }

        // 2. Exact Registration Number (AP-xxxx) match
        if (regNos.isNotEmpty()) {
            if (preferShopInventory || shopInventoryOnly) {
                val shopRegMatch = shopProducts.firstOrNull { p ->
                    p.registrationNumber.isNotBlank() && normalizeToken(p.registrationNumber) in regNos
                }
                if (shopRegMatch != null) {
                    return ScanMatchResult.MatchedShopProduct(shopRegMatch, extraction)
                }
            }

            if (!shopInventoryOnly) {
                val daeRegMatch = scopedDaeProducts.firstOrNull { d ->
                    d.registrationNumber.isNotBlank() && normalizeToken(d.registrationNumber) in regNos
                }
                if (daeRegMatch != null) {
                    return ScanMatchResult.MatchedDaeProduct(daeRegMatch, extraction)
                }

                if (!preferShopInventory) {
                    val shopRegMatch = shopProducts.firstOrNull { p ->
                        p.registrationNumber.isNotBlank() && normalizeToken(p.registrationNumber) in regNos
                    }
                    if (shopRegMatch != null) {
                        return ScanMatchResult.MatchedShopProduct(shopRegMatch, extraction)
                    }
                }
            }
        }

        // 3. High-confidence OCR text matching (requires clear product name match; never guess!)
        val normalizedText = extraction.rawText.lowercase(Locale.US)
        val detectedSizesNorm = extraction.detectedPackageSizes.map { normalizeToken(it) }

        if (normalizedText.isNotBlank()) {
            if (preferShopInventory || shopInventoryOnly) {
                val bestShop = findBestShopMatch(shopProducts, normalizedText, detectedSizesNorm)
                if (bestShop != null) return ScanMatchResult.MatchedShopProduct(bestShop, extraction)
            } else if (!scopedCompanyName.isNullOrBlank()) {
                val bestScopedDae = findBestDaeMatch(scopedDaeProducts, normalizedText, detectedSizesNorm, extraction)
                if (bestScopedDae != null) return ScanMatchResult.MatchedDaeProduct(bestScopedDae, extraction)
            }

            if (!preferShopInventory && !shopInventoryOnly) {
                val bestDae = findBestDaeMatch(scopedDaeProducts, normalizedText, detectedSizesNorm, extraction)
                if (bestDae != null) return ScanMatchResult.MatchedDaeProduct(bestDae, extraction)

                val bestMaster = masterProducts.mapNotNull { p ->
                    val score = scoreMatch(
                        productName = p.productName,
                        companyName = p.companyName,
                        brand = p.brand,
                        activeIngredient = p.activeIngredient,
                        packageSize = p.packageSize,
                        normalizedOcr = normalizedText,
                        detectedSizesNorm = detectedSizesNorm
                    )
                    if (score >= 10) p to score else null
                }.maxByOrNull { it.second }?.first
                if (bestMaster != null) return ScanMatchResult.MatchedMasterProduct(bestMaster, extraction)

                val bestShop = findBestShopMatch(shopProducts, normalizedText, detectedSizesNorm)
                if (bestShop != null) return ScanMatchResult.MatchedShopProduct(bestShop, extraction)
            }
        }

        return ScanMatchResult.NotIdentified(extraction)
    }

    private fun findBestShopMatch(
        shopProducts: List<ShopProductEntity>,
        normalizedText: String,
        detectedSizesNorm: List<String>
    ): ShopProductEntity? {
        return shopProducts.mapNotNull { p ->
            val score = scoreMatch(
                productName = p.productName,
                companyName = p.companyName,
                brand = p.brand,
                activeIngredient = p.activeIngredient,
                packageSize = p.packageSize,
                normalizedOcr = normalizedText,
                detectedSizesNorm = detectedSizesNorm
            )
            if (score >= 10) p to score else null
        }.maxByOrNull { it.second }?.first
    }

    private fun findBestDaeMatch(
        daeProducts: List<DaePesticideProductEntity>,
        normalizedText: String,
        detectedSizesNorm: List<String>,
        extraction: ScanExtraction
    ): DaePesticideProductEntity? {
        return daeProducts.mapNotNull { d ->
            var score = scoreMatch(
                productName = d.brandName,
                companyName = d.companyName,
                brand = d.formulation,
                activeIngredient = d.genericName,
                packageSize = d.packSize,
                normalizedOcr = normalizedText,
                detectedSizesNorm = detectedSizesNorm
            )
            if (score > 0 && d.formulation.isNotBlank() &&
                extraction.detectedFormulations.any { it.equals(d.formulation, ignoreCase = true) }
            ) {
                score += 2
            }
            if (score > 0 && d.strength.isNotBlank() &&
                normalizedText.contains(d.strength.lowercase(Locale.US))
            ) {
                score += 2
            }
            if (score >= 10) d to score else null
        }.maxByOrNull { it.second }?.first
    }

    private fun scoreMatch(
        productName: String,
        companyName: String,
        brand: String,
        activeIngredient: String,
        packageSize: String,
        normalizedOcr: String,
        detectedSizesNorm: List<String>
    ): Int {
        val prodNameClean = productName.trim().lowercase(Locale.US)
        if (prodNameClean.length < 3) return 0
        val prodNamePrimary = productName.replace(Regex("""\s*\([^)]*\)"""), "").trim().lowercase(Locale.US)
        val candidates = listOf(prodNameClean, prodNamePrimary).filter { it.length >= 3 }.distinct()

        var score = 0
        for (candidate in candidates) {
            if (normalizedOcr.contains(candidate)) {
                score = 10
                break
            }
            val tokens = candidate.split(Regex("\\s+")).filter { it.length >= 4 }
            val matchedTokens = tokens.count { normalizedOcr.contains(it) }
            if (tokens.isNotEmpty() && matchedTokens == tokens.size) {
                score = 8
                break
            }
        }
        if (score == 0) return 0

        if (companyName.length >= 3 && normalizedOcr.contains(companyName.lowercase(Locale.US))) {
            score += 3
        }
        if (brand.length >= 3 && normalizedOcr.contains(brand.lowercase(Locale.US))) {
            score += 2
        }
        if (activeIngredient.length >= 4 && normalizedOcr.contains(activeIngredient.lowercase(Locale.US))) {
            score += 2
        }
        val pkgNorm = normalizeToken(packageSize)
        if (pkgNorm.isNotBlank() && detectedSizesNorm.contains(pkgNorm)) {
            score += 4
        }
        return score
    }
}

