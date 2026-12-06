package com.example.admin

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.core.AppLanguage
import com.example.data.local.SHARED_BACKEND_KEY_KEY
import com.example.data.local.SHARED_BACKEND_URL_KEY
import com.example.data.local.SupabaseConfig
import com.example.data.local.sharedBackendDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.adminDataStore by preferencesDataStore(name = "hisab_khata_admin_prefs")

data class AdminSession(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtEpochMs: Long = 0L,
    val userId: String = "",
    val email: String = "",
    val fullName: String = "",
    val role: String = "",
    val isVerifiedAdmin: Boolean = false
) {
    val isLoggedIn: Boolean
        get() = accessToken.isNotBlank() && userId.isNotBlank() && isVerifiedAdmin

    fun isAccessTokenExpiringSoon(
        nowMs: Long = System.currentTimeMillis(),
        leewayMs: Long = 60_000L
    ): Boolean {
        return expiresAtEpochMs > 0L && nowMs >= (expiresAtEpochMs - leewayMs)
    }
}

/**
 * Completely isolated DataStore for the separate ADMIN PANEL application.
 * Logging into Admin never writes to or modifies User/Seller App credentials.
 */
class AdminPreferencesManager(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("admin_language")
        val SUPABASE_URL = stringPreferencesKey("admin_supabase_url")
        val SUPABASE_KEY = stringPreferencesKey("admin_supabase_key")
        val ACCESS_TOKEN = stringPreferencesKey("admin_access_token")
        val REFRESH_TOKEN = stringPreferencesKey("admin_refresh_token")
        val EXPIRES_AT = longPreferencesKey("admin_expires_at")
        val USER_ID = stringPreferencesKey("admin_user_id")
        val EMAIL = stringPreferencesKey("admin_email")
        val FULL_NAME = stringPreferencesKey("admin_full_name")
        val ROLE = stringPreferencesKey("admin_role")
        val IS_VERIFIED_ADMIN = booleanPreferencesKey("admin_verified")
    }

    val languageFlow: Flow<AppLanguage> = context.adminDataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[Keys.LANGUAGE])
    }

    val supabaseConfigFlow: Flow<SupabaseConfig> = combine(
        context.sharedBackendDataStore.data,
        context.adminDataStore.data
    ) { sharedPrefs, adminPrefs ->
        val sharedUrl = sharedPrefs[SHARED_BACKEND_URL_KEY].orEmpty().trim().trimEnd('/')
        val sharedKey = sharedPrefs[SHARED_BACKEND_KEY_KEY].orEmpty().trim()
        val legacyUrl = adminPrefs[Keys.SUPABASE_URL].orEmpty().trim().trimEnd('/')
        val legacyKey = adminPrefs[Keys.SUPABASE_KEY].orEmpty().trim()
        val buildUrl = runCatching { BuildConfig.SUPABASE_URL }.getOrDefault("").trim().trimEnd('/')
        val buildKey = runCatching { BuildConfig.SUPABASE_PUBLISHABLE_KEY }.getOrDefault("").trim()
        SupabaseConfig(
            url = sharedUrl.ifBlank { legacyUrl }.ifBlank { buildUrl },
            publishableKey = sharedKey.ifBlank { legacyKey }.ifBlank { buildKey }
        )
    }

    val sessionFlow: Flow<AdminSession> = context.adminDataStore.data.map { prefs ->
        AdminSession(
            accessToken = prefs[Keys.ACCESS_TOKEN].orEmpty(),
            refreshToken = prefs[Keys.REFRESH_TOKEN].orEmpty(),
            expiresAtEpochMs = prefs[Keys.EXPIRES_AT] ?: 0L,
            userId = prefs[Keys.USER_ID].orEmpty(),
            email = prefs[Keys.EMAIL].orEmpty(),
            fullName = prefs[Keys.FULL_NAME].orEmpty(),
            role = prefs[Keys.ROLE].orEmpty(),
            isVerifiedAdmin = prefs[Keys.IS_VERIFIED_ADMIN] ?: false
        )
    }

    suspend fun getSupabaseConfig(): SupabaseConfig = supabaseConfigFlow.first()

    suspend fun getSession(): AdminSession = sessionFlow.first()

    suspend fun setLanguage(language: AppLanguage) {
        context.adminDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setSupabaseConfig(url: String, key: String) {
        val cleanUrl = url.trim().trimEnd('/')
        val cleanKey = key.trim()
        context.sharedBackendDataStore.edit { prefs ->
            prefs[SHARED_BACKEND_URL_KEY] = cleanUrl
            prefs[SHARED_BACKEND_KEY_KEY] = cleanKey
        }
    }

    suspend fun saveSession(session: AdminSession) {
        context.adminDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = session.accessToken
            prefs[Keys.REFRESH_TOKEN] = session.refreshToken
            prefs[Keys.EXPIRES_AT] = session.expiresAtEpochMs
            prefs[Keys.USER_ID] = session.userId
            prefs[Keys.EMAIL] = session.email
            prefs[Keys.FULL_NAME] = session.fullName
            prefs[Keys.ROLE] = session.role
            prefs[Keys.IS_VERIFIED_ADMIN] = session.isVerifiedAdmin
        }
    }

    suspend fun clearSession() {
        context.adminDataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.EXPIRES_AT)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.EMAIL)
            prefs.remove(Keys.FULL_NAME)
            prefs.remove(Keys.ROLE)
            prefs.remove(Keys.IS_VERIFIED_ADMIN)
        }
    }
}
