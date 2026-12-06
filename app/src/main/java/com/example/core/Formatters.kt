package com.example.core

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.roundToLong

object Formatters {
    private val bdNumberFormat: NumberFormat
        get() = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
            maximumFractionDigits = 2
            minimumFractionDigits = 0
        }

    fun formatTaka(amount: Double): String {
        val cleaned = if (amount == -0.0) 0.0 else amount
        val rounded = if (cleaned % 1.0 == 0.0) {
            bdNumberFormat.format(cleaned.roundToLong())
        } else {
            String.format(Locale.US, "%,.2f", cleaned)
        }
        return "৳$rounded"
    }

    fun formatQuantity(qty: Double, unit: String = ""): String {
        val qStr = if (qty % 1.0 == 0.0) qty.roundToLong().toString() else String.format(Locale.US, "%.2f", qty)
        return if (unit.isBlank()) qStr else "$qStr $unit"
    }

    val DHAKA_TIMEZONE: TimeZone = TimeZone.getTimeZone("Asia/Dhaka")

    fun todayDate(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = DHAKA_TIMEZONE
        return sdf.format(Date(nowMs))
    }

    fun yesterdayDate(nowMs: Long = System.currentTimeMillis()): String = daysAgoDate(1, nowMs)

    fun daysAgoDate(days: Int, nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(DHAKA_TIMEZONE)
        cal.timeInMillis = nowMs
        cal.add(Calendar.DAY_OF_YEAR, -days)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = DHAKA_TIMEZONE
        return sdf.format(cal.time)
    }

    fun monthStartDate(nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(DHAKA_TIMEZONE)
        cal.timeInMillis = nowMs
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = DHAKA_TIMEZONE
        return sdf.format(cal.time)
    }

    fun shiftDate(yyyyMmDd: String, deltaDays: Int): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = DHAKA_TIMEZONE
            isLenient = false
        }
        val parsed = runCatching { sdf.parse(yyyyMmDd.trim()) }.getOrNull() ?: return yyyyMmDd
        val cal = Calendar.getInstance(DHAKA_TIMEZONE).apply {
            time = parsed
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return sdf.format(cal.time)
    }

    fun dhakaDateFromUtcMillis(utcMillis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(utcMillis))
    }

    fun utcPickerMillisFromDhakaDate(yyyyMmDd: String): Long? {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        return runCatching { sdf.parse(yyyyMmDd.trim())?.time }.getOrNull()
    }

    private val DATE_ONLY_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun resolveRecordDhakaDate(recordedDate: String?, createdAtIso: String?): String {
        val trimmed = recordedDate?.trim().orEmpty()
        if (DATE_ONLY_REGEX.matches(trimmed)) {
            return trimmed
        }
        if (trimmed.length >= 10 && DATE_ONLY_REGEX.matches(trimmed.substring(0, 10)) && !trimmed.contains("T")) {
            return trimmed.substring(0, 10)
        }
        val ms = parseIsoMillis(createdAtIso) ?: parseIsoMillis(trimmed)
        if (ms != null) {
            return todayDate(ms)
        }
        return ""
    }

    private val bnMonthShort = arrayOf(
        "জানু", "ফেব্রু", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টে", "অক্টো", "নভে", "ডিসে"
    )
    private val bnMonthFull = arrayOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )
    private val enMonthShort = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )
    private val enMonthFull = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    fun toBanglaDigits(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                in '0'..'9' -> append(('০'.code + (ch.code - '0'.code)).toChar())
                else -> append(ch)
            }
        }
    }

    fun formatDisplayDate(yyyyMmDd: String, language: AppLanguage): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = DHAKA_TIMEZONE
            isLenient = false
        }
        val parsed = runCatching { sdf.parse(yyyyMmDd.trim()) }.getOrNull() ?: return yyyyMmDd
        val cal = Calendar.getInstance(DHAKA_TIMEZONE).apply { time = parsed }
        val day = String.format(Locale.US, "%02d", cal.get(Calendar.DAY_OF_MONTH))
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        val year = cal.get(Calendar.YEAR).toString()
        return if (language == AppLanguage.BN) {
            "${toBanglaDigits(day)} ${bnMonthShort[monthIdx]} ${toBanglaDigits(year)}"
        } else {
            "$day ${enMonthShort[monthIdx]} $year"
        }
    }

    fun formatMonthYearTitle(yyyyMmDd: String, language: AppLanguage): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = DHAKA_TIMEZONE
            isLenient = false
        }
        val parsed = runCatching { sdf.parse(yyyyMmDd.trim()) }.getOrNull() ?: return yyyyMmDd
        val cal = Calendar.getInstance(DHAKA_TIMEZONE).apply { time = parsed }
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        val year = cal.get(Calendar.YEAR).toString()
        return if (language == AppLanguage.BN) {
            "${bnMonthFull[monthIdx]} ${toBanglaDigits(year)}"
        } else {
            "${enMonthFull[monthIdx]} $year"
        }
    }

    fun dhakaYear(nowMs: Long = System.currentTimeMillis()): Int {
        val cal = Calendar.getInstance(DHAKA_TIMEZONE)
        cal.timeInMillis = nowMs
        return cal.get(Calendar.YEAR)
    }

    fun extractYear(yyyyMmDd: String): Int? {
        if (yyyyMmDd.length < 4) return null
        return yyyyMmDd.substring(0, 4).toIntOrNull()
    }

    fun extractMonth(yyyyMmDd: String): Int? {
        if (yyyyMmDd.length < 7) return null
        val m = yyyyMmDd.substring(5, 7).toIntOrNull() ?: return null
        return m.takeIf { it in 1..12 }
    }

    fun formatMonthName(month1To12: Int, language: AppLanguage): String {
        val idx = (month1To12 - 1).coerceIn(0, 11)
        return if (language == AppLanguage.BN) bnMonthFull[idx] else enMonthFull[idx]
    }

    fun formatYearNumber(year: Int, language: AppLanguage): String =
        if (language == AppLanguage.BN) toBanglaDigits(year.toString()) else year.toString()

    fun nowTime(): String {
        val sdf = SimpleDateFormat("hh:mm a", Locale.US)
        sdf.timeZone = DHAKA_TIMEZONE
        return sdf.format(Date())
    }

    fun nowIsoTimestamp(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    fun addYearsIso(fromIso: String?, years: Int = 1): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val parsed = parseIsoMillis(fromIso)
        if (parsed != null && parsed > System.currentTimeMillis()) {
            cal.timeInMillis = parsed
        }
        cal.add(Calendar.YEAR, years)
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(cal.time)
    }

    fun parseIsoMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val d = sdf.parse(iso)
                if (d != null) return d.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun formatShortDate(iso: String?): String {
        if (iso.isNullOrBlank()) return "—"
        val ms = parseIsoMillis(iso) ?: return iso.take(10)
        return SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(ms))
    }

    const val SUPPORT_PHONE = "01634391325"

    fun isCallablePhone(phoneNumber: String?): Boolean {
        val raw = phoneNumber?.trim().orEmpty()
        if (raw.isEmpty() || raw.contains("@")) return false
        return toAsciiDigits(raw).length >= 5
    }

    fun dialablePhoneNumber(phoneNumber: String?): String {
        val raw = phoneNumber?.trim().orEmpty()
        if (raw.isEmpty() || raw.contains("@")) return ""
        val digits = toAsciiDigits(raw)
        if (digits.isEmpty()) return ""
        return if (raw.startsWith("+")) "+$digits" else normalizePhone(raw)
    }

    fun openDialer(context: android.content.Context, phoneNumber: String = SUPPORT_PHONE) {
        val cleanNumber = dialablePhoneNumber(phoneNumber)
        if (cleanNumber.isEmpty()) return
        val intent = android.content.Intent(
            android.content.Intent.ACTION_DIAL,
            android.net.Uri.parse("tel:$cleanNumber")
        ).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun computeSubscriptionDaysRemaining(endIso: String?): Int {
        val endMs = parseIsoMillis(endIso) ?: return 0
        val diff = endMs - System.currentTimeMillis()
        if (diff <= 0L) return 0
        val dayMs = 1000.0 * 60.0 * 60.0 * 24.0
        return kotlin.math.ceil(diff / dayMs).toInt().coerceAtLeast(0)
    }

    fun computeSubscriptionProgress(startIso: String?, endIso: String?): Float {
        val startMs = parseIsoMillis(startIso) ?: return 0f
        val endMs = parseIsoMillis(endIso) ?: return 0f
        if (endMs <= startMs || System.currentTimeMillis() >= endMs) return 0f
        val total = max(1L, endMs - startMs).toFloat()
        val remaining = (endMs - System.currentTimeMillis()).coerceAtLeast(0L).toFloat()
        return (remaining / total).coerceIn(0f, 1f)
    }

    fun computeSubscriptionProgressPercent(startIso: String?, endIso: String?): Double {
        return kotlin.math.round(computeSubscriptionProgress(startIso, endIso) * 1000.0) / 10.0
    }

    fun isSubscriptionExpired(status: String?, endIso: String?): Boolean {
        if (status.equals("EXPIRED", ignoreCase = true)) return true
        val endMs = parseIsoMillis(endIso) ?: return false
        return status.equals("ACTIVE", ignoreCase = true) && System.currentTimeMillis() >= endMs
    }

    private fun toAsciiDigits(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                in '০'..'৯' -> append(('0'.code + (ch.code - '০'.code)).toChar())
                in '0'..'9' -> append(ch)
            }
        }
    }

    fun parseNonNegativeDecimal(input: String): Double? {
        val normalized = buildString(input.length) {
            for (ch in input.trim()) {
                when (ch) {
                    in '০'..'৯' -> append(('0'.code + (ch.code - '০'.code)).toChar())
                    else -> append(ch)
                }
            }
        }
        if (normalized.isEmpty()) return null
        if (!Regex("^(\\d+(\\.\\d*)?|\\.\\d+)$").matches(normalized)) return null
        val parsed = normalized.toDoubleOrNull() ?: return null
        return parsed.takeIf { it.isFinite() && it >= 0.0 }
    }

    /**
     * Converts a Bangladesh phone number (or email) into a deterministic Supabase Auth email
     * when the user signs up/in with Phone + Password without OTP.
     */
    fun toAuthEmail(phoneOrEmail: String): String {
        val trimmed = phoneOrEmail.trim()
        if (trimmed.contains("@")) return trimmed.lowercase(Locale.US)
        val rawDigits = toAsciiDigits(trimmed)
        val digits = if (rawDigits.startsWith("00880")) rawDigits.drop(2) else rawDigits
        val normalized = when {
            digits.startsWith("880") -> digits
            digits.startsWith("0") -> "88$digits"
            else -> "880$digits"
        }
        return "p${normalized}@hisabkhata.app"
    }

    fun normalizePhone(input: String): String {
        val rawDigits = toAsciiDigits(input)
        val digits = if (rawDigits.startsWith("00880")) rawDigits.drop(2) else rawDigits
        return when {
            digits.startsWith("880") && digits.length >= 13 -> "0${digits.drop(3)}"
            digits.startsWith("0") -> digits
            digits.length == 10 && digits.startsWith("1") -> "0$digits"
            digits.isNotEmpty() -> digits
            else -> input.trim()
        }
    }

    fun matchesCustomerQuery(name: String, phone: String, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        if (name.contains(q, ignoreCase = true) || phone.contains(q, ignoreCase = true)) {
            return true
        }
        val queryDigits = toAsciiDigits(q)
        if (queryDigits.isEmpty()) return false
        val phoneDigits = toAsciiDigits(phone)
        if (phoneDigits.contains(queryDigits)) return true
        val normalizedPhone = normalizePhone(phone)
        val normalizedQuery = normalizePhone(q)
        return normalizedPhone.contains(queryDigits) ||
            (normalizedQuery.isNotEmpty() && normalizedPhone.contains(normalizedQuery))
    }

    fun generateSaleReferenceNumber(): String {
        val datePart = SimpleDateFormat("yyMMdd", Locale.US).apply { timeZone = DHAKA_TIMEZONE }.format(Date())
        val timePart = SimpleDateFormat("HHmmss", Locale.US).apply { timeZone = DHAKA_TIMEZONE }.format(Date())
        val suffix = ((System.nanoTime() and 0xFFF) % 900 + 100).toString()
        return "HK-$datePart-$timePart-$suffix"
    }

    enum class StockStatus {
        IN_STOCK,
        LOW_STOCK,
        OUT_OF_STOCK
    }

    fun computeStockStatus(quantity: Double, minStock: Double): StockStatus {
        return when {
            quantity <= 0.0 -> StockStatus.OUT_OF_STOCK
            quantity <= minStock -> StockStatus.LOW_STOCK
            else -> StockStatus.IN_STOCK
        }
    }
}
