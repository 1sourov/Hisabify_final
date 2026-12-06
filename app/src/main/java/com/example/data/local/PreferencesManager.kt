package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.core.AppLanguage
import com.example.core.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "hisab_khata_prefs")
internal val Context.sharedBackendDataStore by preferencesDataStore(name = "hisab_khata_backend_prefs")
internal val SHARED_BACKEND_URL_KEY = stringPreferencesKey("shared_supabase_url")
internal val SHARED_BACKEND_KEY_KEY = stringPreferencesKey("shared_supabase_key")

data class UserSession(
    val accessToken: String = "",
    val refreshToken: String = "",
    val userId: String = "",
    val fullName: String = "",
    val phone: String = "",
    val email: String = "",
    val role: String = "OWNER", // OWNER, SALESMAN
    val shopId: String = "",
    val shopName: String = "",
    val accountStatus: String = "PENDING", // PENDING, ACTIVE, REJECTED, EXPIRED, BLOCKED
    val subscriptionStatus: String = "pending", // pending, active, rejected, expired, blocked
    val subscriptionStart: String? = null,
    val subscriptionEnd: String? = null,
    val lastRenewalDate: String? = null,
    val remainingDays: Int = 0,
    val progressPercent: Double = 0.0,
    val rejectionReason: String = "",
    val allowNegativeStock: Boolean = false
) {
    val isLoggedIn: Boolean get() = accessToken.isNotBlank() && userId.isNotBlank()
    val isOwner: Boolean get() = role.equals("OWNER", ignoreCase = true)
    val isSalesman: Boolean get() = role.equals("SALESMAN", ignoreCase = true)

    /**
     * Evaluates effective subscription status safely so a locally expired timestamp
     * never grants stale access to protected seller features.
     */
    val effectiveSubscriptionStatus: String
        get() {
            val base = subscriptionStatus.ifBlank { accountStatus }.lowercase()
            return if (Formatters.isSubscriptionExpired(base, subscriptionEnd)) "expired" else base
        }

    val isSubscriptionActive: Boolean
        get() = effectiveSubscriptionStatus == "active"
}

data class SupabaseConfig(
    val url: String,
    val publishableKey: String
) {
    val isConfigured: Boolean
        get() = url.startsWith("https://") &&
            !url.contains("YOUR_PROJECT_ID") &&
            publishableKey.isNotBlank() &&
            !publishableKey.contains("YOUR_SUPABASE")
}

class PreferencesManager(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val SUPABASE_URL = stringPreferencesKey("supabase_url")
        val SUPABASE_KEY = stringPreferencesKey("supabase_key")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val USER_ID = stringPreferencesKey("user_id")
        val FULL_NAME = stringPreferencesKey("full_name")
        val PHONE = stringPreferencesKey("phone")
        val EMAIL = stringPreferencesKey("email")
        val ROLE = stringPreferencesKey("role")
        val SHOP_ID = stringPreferencesKey("shop_id")
        val SHOP_NAME = stringPreferencesKey("shop_name")
        val ACCOUNT_STATUS = stringPreferencesKey("account_status")
        val SUB_STATUS = stringPreferencesKey("sub_status")
        val SUB_START = stringPreferencesKey("sub_start")
        val SUB_END = stringPreferencesKey("sub_end")
        val LAST_RENEWAL = stringPreferencesKey("last_renewal")
        val REMAINING_DAYS = intPreferencesKey("remaining_days")
        val PROGRESS_PERCENT = doublePreferencesKey("progress_percent")
        val REJECTION_REASON = stringPreferencesKey("rejection_reason")
        val ALLOW_NEG_STOCK = booleanPreferencesKey("allow_neg_stock")
        val LAST_SYNC = stringPreferencesKey("last_sync")
        val DAE_CATALOG_VERSION = intPreferencesKey("dae_catalog_version")
    }

    val languageFlow: Flow<AppLanguage> = context.dataStore.data.map {
        AppLanguage.BN
    }

    val supabaseConfigFlow: Flow<SupabaseConfig> = kotlinx.coroutines.flow.combine(
        context.sharedBackendDataStore.data,
        context.dataStore.data
    ) { sharedPrefs, legacyPrefs ->
        val sharedUrl = sharedPrefs[SHARED_BACKEND_URL_KEY].orEmpty().trim().trimEnd('/')
        val sharedKey = sharedPrefs[SHARED_BACKEND_KEY_KEY].orEmpty().trim()
        val legacyUrl = legacyPrefs[Keys.SUPABASE_URL].orEmpty().trim().trimEnd('/')
        val legacyKey = legacyPrefs[Keys.SUPABASE_KEY].orEmpty().trim()
        val buildUrl = runCatching { BuildConfig.SUPABASE_URL }.getOrDefault("").trim().trimEnd('/')
        val buildKey = runCatching { BuildConfig.SUPABASE_PUBLISHABLE_KEY }.getOrDefault("").trim()
        SupabaseConfig(
            url = sharedUrl.ifBlank { legacyUrl }.ifBlank { buildUrl },
            publishableKey = sharedKey.ifBlank { legacyKey }.ifBlank { buildKey }
        )
    }

    val sessionFlow: Flow<UserSession> = context.dataStore.data.map { prefs ->
        val accountStatus = prefs[Keys.ACCOUNT_STATUS] ?: "PENDING"
        UserSession(
            accessToken = prefs[Keys.ACCESS_TOKEN].orEmpty(),
            refreshToken = prefs[Keys.REFRESH_TOKEN].orEmpty(),
            userId = prefs[Keys.USER_ID].orEmpty(),
            fullName = prefs[Keys.FULL_NAME].orEmpty(),
            phone = prefs[Keys.PHONE].orEmpty(),
            email = prefs[Keys.EMAIL].orEmpty(),
            role = prefs[Keys.ROLE] ?: "OWNER",
            shopId = prefs[Keys.SHOP_ID].orEmpty(),
            shopName = prefs[Keys.SHOP_NAME].orEmpty(),
            accountStatus = accountStatus,
            subscriptionStatus = prefs[Keys.SUB_STATUS] ?: accountStatus.lowercase(),
            subscriptionStart = prefs[Keys.SUB_START],
            subscriptionEnd = prefs[Keys.SUB_END],
            lastRenewalDate = prefs[Keys.LAST_RENEWAL],
            remainingDays = prefs[Keys.REMAINING_DAYS] ?: 0,
            progressPercent = prefs[Keys.PROGRESS_PERCENT] ?: 0.0,
            rejectionReason = prefs[Keys.REJECTION_REASON].orEmpty(),
            allowNegativeStock = prefs[Keys.ALLOW_NEG_STOCK] ?: false
        )
    }

    val lastSyncFlow: Flow<String?> = context.dataStore.data.map { it[Keys.LAST_SYNC] }

    suspend fun getSupabaseConfig(): SupabaseConfig = supabaseConfigFlow.first()

    suspend fun getSession(): UserSession = sessionFlow.first()

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setSupabaseConfig(url: String, key: String) {
        val cleanUrl = url.trim().trimEnd('/')
        val cleanKey = key.trim()
        context.sharedBackendDataStore.edit { prefs ->
            prefs[SHARED_BACKEND_URL_KEY] = cleanUrl
            prefs[SHARED_BACKEND_KEY_KEY] = cleanKey
        }
    }

    suspend fun saveSession(session: UserSession) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = session.accessToken
            prefs[Keys.REFRESH_TOKEN] = session.refreshToken
            prefs[Keys.USER_ID] = session.userId
            prefs[Keys.FULL_NAME] = session.fullName
            prefs[Keys.PHONE] = session.phone
            prefs[Keys.EMAIL] = session.email
            prefs[Keys.ROLE] = session.role
            prefs[Keys.SHOP_ID] = session.shopId
            prefs[Keys.SHOP_NAME] = session.shopName
            prefs[Keys.ACCOUNT_STATUS] = session.accountStatus
            prefs[Keys.SUB_STATUS] = session.subscriptionStatus
            if (session.subscriptionStart != null) prefs[Keys.SUB_START] = session.subscriptionStart else prefs.remove(Keys.SUB_START)
            if (session.subscriptionEnd != null) prefs[Keys.SUB_END] = session.subscriptionEnd else prefs.remove(Keys.SUB_END)
            if (session.lastRenewalDate != null) prefs[Keys.LAST_RENEWAL] = session.lastRenewalDate else prefs.remove(Keys.LAST_RENEWAL)
            prefs[Keys.REMAINING_DAYS] = session.remainingDays
            prefs[Keys.PROGRESS_PERCENT] = session.progressPercent
            prefs[Keys.REJECTION_REASON] = session.rejectionReason
            prefs[Keys.ALLOW_NEG_STOCK] = session.allowNegativeStock
        }
    }

    suspend fun updateAllowNegativeStock(allowed: Boolean) {
        context.dataStore.edit { it[Keys.ALLOW_NEG_STOCK] = allowed }
    }

    suspend fun updateLastSync(timestamp: String) {
        context.dataStore.edit { it[Keys.LAST_SYNC] = timestamp }
    }

    suspend fun getDaeCatalogVersion(): Int =
        context.dataStore.data.map { it[Keys.DAE_CATALOG_VERSION] ?: 0 }.first()

    suspend fun setDaeCatalogVersion(version: Int) {
        context.dataStore.edit { it[Keys.DAE_CATALOG_VERSION] = version }
    }

    suspend fun clearSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.FULL_NAME)
            prefs.remove(Keys.PHONE)
            prefs.remove(Keys.ROLE)
            prefs.remove(Keys.SHOP_ID)
            prefs.remove(Keys.SHOP_NAME)
            prefs.remove(Keys.ACCOUNT_STATUS)
            prefs.remove(Keys.SUB_STATUS)
            prefs.remove(Keys.SUB_START)
            prefs.remove(Keys.SUB_END)
            prefs.remove(Keys.LAST_RENEWAL)
            prefs.remove(Keys.REMAINING_DAYS)
            prefs.remove(Keys.PROGRESS_PERCENT)
            prefs.remove(Keys.REJECTION_REASON)
            prefs.remove(Keys.ALLOW_NEG_STOCK)
        }
    }
}
