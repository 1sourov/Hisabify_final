package com.example.data.local

import java.util.Locale

/**
 * Normalizes company names, product names, and search queries so searches handle
 * capitalization, punctuation, spelling variants (e.g., Ltd/Limited/PLC, M/S),
 * extra spaces, and English + Bengali text cleanly without merging legally distinct entities.
 */
object CatalogNormalizer {
    private val PUNCT_REGEX = Regex("""[.,'"()/\-_&]+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun normalizeCompanyName(raw: String): String {
        val cleaned = raw
            .trim()
            .lowercase(Locale.US)
            .replace("m/s.", " ")
            .replace("m/s", " ")
            .replace("&", " and ")
            .replace(PUNCT_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
        return cleaned
    }

    /**
     * Stronger canonical key used for matching variants of the exact same legal entity
     * (e.g., "ACI Formulations Limited" vs "ACI Formulations PLC", "Ltd." vs "Limited").
     */
    fun canonicalCompanyKey(raw: String): String {
        val base = normalizeCompanyName(raw)
        if (base.isBlank()) return ""
        val tokens = base.split(" ").mapNotNull { token ->
            when (token) {
                "limited", "ltd", "plc", "pvt", "private", "inc", "corp", "corporation", "co", "company" -> null
                else -> token
            }
        }
        return tokens.joinToString(" ").ifBlank { base }
    }

    fun normalizeProductName(raw: String): String {
        return raw
            .trim()
            .lowercase(Locale.US)
            .replace(PUNCT_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    fun normalizeQuery(raw: String): String {
        return raw
            .trim()
            .lowercase(Locale.US)
            .replace(MULTI_SPACE_REGEX, " ")
    }

    fun matchesQuery(query: String, vararg fields: String): Boolean {
        val q = normalizeQuery(query)
        if (q.isBlank()) return true
        val normQ = normalizeCompanyName(q)
        val tokens = q.split(" ").filter { it.isNotBlank() }
        val combinedRaw = fields.joinToString(" ").lowercase(Locale.US)
        val combinedNorm = fields.joinToString(" ") { normalizeCompanyName(it) }
        if (combinedRaw.contains(q) || (normQ.isNotBlank() && combinedNorm.contains(normQ))) {
            return true
        }
        return tokens.isNotEmpty() && tokens.all { tok ->
            combinedRaw.contains(tok) || combinedNorm.contains(tok)
        }
    }

    fun formatBilingualName(primary: String, bn: String): String {
        val p = primary.trim()
        val b = bn.trim()
        return when {
            p.isBlank() -> b
            b.isBlank() || b.equals(p, ignoreCase = true) || p.contains(b) -> p
            else -> "$p ($b)"
        }
    }
}
