package com.example.admin

import com.example.data.local.SupabaseConfig
import com.example.data.remote.*
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class TokenRefreshOutcome {
    data object Refreshed : TokenRefreshOutcome()
    data class SessionInvalid(val reason: String) : TokenRefreshOutcome()
    data class TransientError(val reason: String) : TokenRefreshOutcome()
}

/**
 * Dedicated Supabase client for the separate ADMIN PANEL application.
 * Uses AdminPreferencesManager and enforces server-side admin verification on every login.
 */
class AdminSupabaseClient(private val prefs: AdminPreferencesManager) {

    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val refreshMutex = Mutex()

    private fun computeExpiresAtMs(expiresInSeconds: Long?): Long {
        return if (expiresInSeconds != null && expiresInSeconds > 0L) {
            System.currentTimeMillis() + (expiresInSeconds * 1000L)
        } else {
            0L
        }
    }

    private fun parseError(body: String, code: Int): String {
        val rawMsg = try {
            val json = JSONObject(body)
            json.optString("msg")
                .ifBlank { json.optString("error_description") }
                .ifBlank { json.optString("message") }
                .ifBlank { json.optString("error") }
                .ifBlank { json.optString("error_code") }
                .ifBlank { "HTTP $code" }
        } catch (_: Exception) {
            body.ifBlank { "HTTP $code" }
        }
        return when {
            rawMsg.contains("Invalid login credentials", ignoreCase = true) ||
                rawMsg.contains("invalid_credentials", ignoreCase = true) ->
                "Invalid admin email or password."
            rawMsg.contains("Email not confirmed", ignoreCase = true) ->
                "Admin email is not confirmed. Please confirm in authentication settings or update DB trigger."
            else -> rawMsg
        }
    }

    private suspend fun requireConfig(): SupabaseConfig = prefs.getSupabaseConfig()

    suspend fun checkAdminExists(): ApiResult<Boolean> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        if (!config.isConfigured) {
            return@withContext ApiResult.Error("Backend connection is not configured")
        }
        val request = Request.Builder()
            .url("${config.url}/rest/v1/rpc/admin_exists")
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${config.publishableKey}")
            .post("{}".toRequestBody(jsonMediaType))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                val dto = runCatching {
                    moshi.adapter(AdminExistsDto::class.java).fromJson(raw)
                }.getOrNull()
                if (dto == null) {
                    ApiResult.Error("Invalid response checking admin availability")
                } else {
                    ApiResult.Success(dto.exists)
                }
            }
        }.getOrElse { ApiResult.Error(it.message ?: "Network error") }
    }

    suspend fun setupInitialAdmin(email: String, password: String): ApiResult<AdminSession> =
        withContext(Dispatchers.IO) {
            val config = requireConfig()
            if (!config.isConfigured) {
                return@withContext ApiResult.Error("Backend connection is not configured")
            }

            when (val existsRes = checkAdminExists()) {
                is ApiResult.Success -> {
                    if (existsRes.data) {
                        return@withContext ApiResult.Error("An administrator account already exists. Please log in.")
                    }
                }
                is ApiResult.Error -> {
                    if (existsRes.code != 404) {
                        return@withContext ApiResult.Error(existsRes.message, existsRes.code)
                    }
                }
            }

            val cleanEmail = email.trim().lowercase()
            val signUpReq = AuthSignUpRequest(
                email = cleanEmail,
                password = password,
                data = mapOf(
                    "role" to "ADMIN",
                    "full_name" to "Administrator"
                )
            )
            val bodyJson = moshi.adapter(AuthSignUpRequest::class.java).toJson(signUpReq)
            val request = Request.Builder()
                .url("${config.url}/auth/v1/signup")
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer ${config.publishableKey}")
                .post(bodyJson.toRequestBody(jsonMediaType))
                .build()

            runCatching {
                httpClient.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                    }
                    val parsed = moshi.adapter(AuthSessionResponse::class.java).fromJson(raw)
                    val token = parsed?.accessToken
                    val refreshToken = parsed?.refreshToken.orEmpty()
                    val userId = parsed?.user?.id.orEmpty()
                    val expiresAtMs = computeExpiresAtMs(parsed?.expiresIn)

                    if (token.isNullOrBlank()) {
                        kotlinx.coroutines.delay(250)
                        return@withContext signInAdmin(cleanEmail, password)
                    }

                    if (userId.isBlank()) {
                        prefs.clearSession()
                        return@withContext ApiResult.Error("Invalid administrator registration response")
                    }

                    prefs.saveSession(
                        AdminSession(
                            accessToken = token,
                            refreshToken = refreshToken,
                            expiresAtEpochMs = expiresAtMs,
                            userId = userId,
                            email = cleanEmail,
                            isVerifiedAdmin = false
                        )
                    )

                    // Atomically claim initial admin role when zero admins exist
                    val claimRes = rpcPostRaw("claim_initial_admin", "{\"p_full_name\":\"Administrator\"}")
                    if (claimRes is ApiResult.Error && claimRes.message.contains("already exists", ignoreCase = true)) {
                        signOut()
                        return@withContext ApiResult.Error("An administrator account already exists. Please log in.", 403)
                    }

                    when (val verify = verifyAdminAccess()) {
                        is ApiResult.Success -> {
                            val latestSession = prefs.getSession()
                            val verified = AdminSession(
                                accessToken = latestSession.accessToken.ifBlank { token },
                                refreshToken = latestSession.refreshToken.ifBlank { refreshToken },
                                expiresAtEpochMs = latestSession.expiresAtEpochMs.takeIf { it > 0L } ?: expiresAtMs,
                                userId = verify.data.userId.orEmpty().ifBlank { userId },
                                email = verify.data.email.orEmpty().ifBlank { cleanEmail },
                                fullName = verify.data.fullName.orEmpty().ifBlank { "Administrator" },
                                role = verify.data.role.orEmpty().ifBlank { "SUPER_ADMIN" },
                                isVerifiedAdmin = true
                            )
                            prefs.saveSession(verified)
                            ApiResult.Success(verified)
                        }
                        is ApiResult.Error -> {
                            signOut()
                            ApiResult.Error(verify.message, verify.code)
                        }
                    }
                }
            }.getOrElse {
                prefs.clearSession()
                ApiResult.Error(it.message ?: "Network error")
            }
        }

    suspend fun signInAdmin(email: String, password: String): ApiResult<AdminSession> =
        withContext(Dispatchers.IO) {
            val config = requireConfig()
            if (!config.isConfigured) {
                return@withContext ApiResult.Error("Backend connection is not configured")
            }
            val cleanEmail = email.trim().lowercase()
            val bodyJson = moshi.adapter(AuthSignInRequest::class.java)
                .toJson(AuthSignInRequest(email = cleanEmail, password = password))
            val request = Request.Builder()
                .url("${config.url}/auth/v1/token?grant_type=password")
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer ${config.publishableKey}")
                .post(bodyJson.toRequestBody(jsonMediaType))
                .build()

            runCatching {
                httpClient.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                    }
                    val parsed = moshi.adapter(AuthSessionResponse::class.java).fromJson(raw)
                    val token = parsed?.accessToken
                    val userId = parsed?.user?.id.orEmpty()
                    val refreshToken = parsed?.refreshToken.orEmpty()
                    val expiresAtMs = computeExpiresAtMs(parsed?.expiresIn)
                    if (token.isNullOrBlank() || userId.isBlank()) {
                        return@withContext ApiResult.Error("Invalid authentication response")
                    }

                    // Temporarily stage session so verifyAdminAccess can verify Bearer token
                    prefs.saveSession(
                        AdminSession(
                            accessToken = token,
                            refreshToken = refreshToken,
                            expiresAtEpochMs = expiresAtMs,
                            userId = userId,
                            email = cleanEmail,
                            isVerifiedAdmin = false
                        )
                    )

                    when (val verify = verifyAdminAccess()) {
                        is ApiResult.Success -> {
                            val latestSession = prefs.getSession()
                            val verified = AdminSession(
                                accessToken = latestSession.accessToken.ifBlank { token },
                                refreshToken = latestSession.refreshToken.ifBlank { refreshToken },
                                expiresAtEpochMs = latestSession.expiresAtEpochMs.takeIf { it > 0L } ?: expiresAtMs,
                                userId = verify.data.userId.orEmpty().ifBlank { userId },
                                email = verify.data.email.orEmpty().ifBlank { cleanEmail },
                                fullName = verify.data.fullName.orEmpty().ifBlank { "Administrator" },
                                role = verify.data.role.orEmpty().ifBlank { "ADMIN" },
                                isVerifiedAdmin = true
                            )
                            prefs.saveSession(verified)
                            ApiResult.Success(verified)
                        }
                        is ApiResult.Error -> {
                            signOut()
                            val msg = if (verify.code == 403 || verify.code == 400) {
                                "Access denied: This account does not have administrator permissions."
                            } else {
                                verify.message
                            }
                            ApiResult.Error(msg, verify.code)
                        }
                    }
                }
            }.getOrElse {
                prefs.clearSession()
                ApiResult.Error(it.message ?: "Network error")
            }
        }

    suspend fun verifyAdminAccess(): ApiResult<AdminVerifyAccessDto> = withContext(Dispatchers.IO) {
        when (val res = rpcPostRaw("admin_verify_access", "{}")) {
            is ApiResult.Success -> {
                val dto = runCatching {
                    moshi.adapter(AdminVerifyAccessDto::class.java).fromJson(res.data)
                }.getOrNull()
                when {
                    dto == null -> ApiResult.Error("Invalid administrator verification response", -1)
                    dto.isAdmin -> ApiResult.Success(dto)
                    else -> ApiResult.Error("Unauthorized: Admin privileges required", 403)
                }
            }
            is ApiResult.Error -> {
                if (res.code == 400 && res.message.contains("Unauthorized", ignoreCase = true)) {
                    ApiResult.Error(res.message, 403)
                } else {
                    res
                }
            }
        }
    }

    suspend fun refreshAuthToken(): Boolean =
        refreshAuthTokenWithOutcome() is TokenRefreshOutcome.Refreshed

    suspend fun refreshAuthTokenWithOutcome(
        staleAccessToken: String? = null
    ): TokenRefreshOutcome = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            val config = requireConfig()
            val current = prefs.getSession()
            if (!config.isConfigured) {
                return@withLock TokenRefreshOutcome.TransientError("Backend connection is not configured")
            }
            if (current.accessToken.isBlank()) {
                return@withLock TokenRefreshOutcome.SessionInvalid("Admin session is missing")
            }
            // Single-flight guard: another coroutine already rotated the token
            if (staleAccessToken != null &&
                current.accessToken != staleAccessToken &&
                !current.isAccessTokenExpiringSoon()
            ) {
                return@withLock TokenRefreshOutcome.Refreshed
            }
            if (staleAccessToken == null && !current.isAccessTokenExpiringSoon()) {
                return@withLock TokenRefreshOutcome.Refreshed
            }
            if (current.refreshToken.isBlank()) {
                return@withLock TokenRefreshOutcome.SessionInvalid("Admin refresh token is missing")
            }

            val bodyJson = moshi.adapter(AuthRefreshRequest::class.java)
                .toJson(AuthRefreshRequest(current.refreshToken))
            val request = Request.Builder()
                .url("${config.url}/auth/v1/token?grant_type=refresh_token")
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer ${config.publishableKey}")
                .post(bodyJson.toRequestBody(jsonMediaType))
                .build()

            runCatching {
                httpClient.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = parseError(raw, resp.code)
                        return@withLock if (resp.code in listOf(400, 401, 403)) {
                            TokenRefreshOutcome.SessionInvalid(msg)
                        } else {
                            TokenRefreshOutcome.TransientError(msg)
                        }
                    }
                    val parsed = moshi.adapter(AuthSessionResponse::class.java).fromJson(raw)
                    val newToken = parsed?.accessToken
                    if (newToken.isNullOrBlank()) {
                        return@withLock TokenRefreshOutcome.SessionInvalid("Invalid refresh token response")
                    }
                    prefs.saveSession(
                        current.copy(
                            accessToken = newToken,
                            refreshToken = parsed.refreshToken?.takeIf { it.isNotBlank() } ?: current.refreshToken,
                            expiresAtEpochMs = computeExpiresAtMs(parsed.expiresIn)
                        )
                    )
                    TokenRefreshOutcome.Refreshed
                }
            }.getOrElse {
                TokenRefreshOutcome.TransientError(it.message ?: "Network error")
            }
        }
    }

    private suspend fun ensureValidSession(): ApiResult<AdminSession> {
        val current = prefs.getSession()
        if (current.accessToken.isBlank()) {
            return ApiResult.Error("Admin session expired. Please login again.", 401)
        }
        if (current.isAccessTokenExpiringSoon() && current.refreshToken.isNotBlank()) {
            when (val outcome = refreshAuthTokenWithOutcome(staleAccessToken = current.accessToken)) {
                TokenRefreshOutcome.Refreshed -> Unit
                is TokenRefreshOutcome.SessionInvalid -> {
                    return ApiResult.Error("Admin session expired. Please login again.", 401)
                }
                is TokenRefreshOutcome.TransientError -> {
                    // Proceed with current token if network temporarily fails; the HTTP call will report cleanly
                }
            }
        }
        val latest = prefs.getSession()
        return if (latest.accessToken.isBlank()) {
            ApiResult.Error("Admin session expired. Please login again.", 401)
        } else {
            ApiResult.Success(latest)
        }
    }

    suspend fun fetchAccounts(): ApiResult<List<AdminAccountDto>> = withContext(Dispatchers.IO) {
        when (val res = rpcPostRaw("admin_get_accounts", "{}")) {
            is ApiResult.Success -> {
                val type = Types.newParameterizedType(List::class.java, AdminAccountDto::class.java)
                val adapter: JsonAdapter<List<AdminAccountDto>> = moshi.adapter(type)
                val list = runCatching { adapter.fromJson(res.data) }.getOrNull().orEmpty()
                ApiResult.Success(list)
            }
            is ApiResult.Error -> res
        }
    }

    suspend fun fetchSubscriptionHistory(): ApiResult<List<SubscriptionHistoryDto>> =
        getList("subscription_history?select=*&order=created_at.desc")

    suspend fun activateSubscription(userId: String, notes: String = ""): ApiResult<String> =
        rpcAdminAction("admin_activate_subscription", userId, notes)

    suspend fun renewSubscription(userId: String, notes: String = ""): ApiResult<String> =
        rpcAdminAction("admin_renew_subscription", userId, notes)

    suspend fun rejectAccount(userId: String, notes: String = ""): ApiResult<String> =
        rpcAdminAction("admin_reject_account", userId, notes)

    suspend fun blockAccount(userId: String, notes: String = ""): ApiResult<String> =
        rpcAdminAction("admin_block_account", userId, notes)

    suspend fun unblockAccount(userId: String, notes: String = ""): ApiResult<String> =
        rpcAdminAction("admin_unblock_account", userId, notes)

    suspend fun expireAccount(userId: String, notes: String = ""): ApiResult<String> =
        rpcAdminAction("admin_expire_account", userId, notes)

    private suspend fun rpcAdminAction(fn: String, userId: String, notes: String): ApiResult<String> {
        val body = moshi.adapter(AdminActionRequestDto::class.java)
            .toJson(AdminActionRequestDto(userId = userId, notes = notes.trim()))
        return rpcPostRaw(fn, body)
    }

    suspend inline fun <reified T> getList(pathWithQuery: String): ApiResult<List<T>> {
        val type = Types.newParameterizedType(List::class.java, T::class.java)
        val adapter: JsonAdapter<List<T>> = moshi.adapter(type)
        return executeGet(pathWithQuery, adapter)
    }

    suspend fun <T> executeGet(
        pathWithQuery: String,
        adapter: JsonAdapter<List<T>>,
        retryOnAuth: Boolean = true
    ): ApiResult<List<T>> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        if (!config.isConfigured) {
            return@withContext ApiResult.Error("Backend connection is not configured")
        }
        val session = when (val sRes = ensureValidSession()) {
            is ApiResult.Success -> sRes.data
            is ApiResult.Error -> return@withContext sRes
        }

        val request = Request.Builder()
            .url("${config.url}/rest/v1/$pathWithQuery")
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${session.accessToken}")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401) {
                    if (retryOnAuth) {
                        when (val outcome = refreshAuthTokenWithOutcome(staleAccessToken = session.accessToken)) {
                            TokenRefreshOutcome.Refreshed -> {
                                return@withContext executeGet(pathWithQuery, adapter, retryOnAuth = false)
                            }
                            is TokenRefreshOutcome.SessionInvalid -> {
                                return@withContext ApiResult.Error("Admin session expired. Please login again.", 401)
                            }
                            is TokenRefreshOutcome.TransientError -> {
                                return@withContext ApiResult.Error(outcome.reason, 503)
                            }
                        }
                    }
                    return@withContext ApiResult.Error("Admin session expired. Please login again.", 401)
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                ApiResult.Success(adapter.fromJson(raw).orEmpty())
            }
        }.getOrElse { ApiResult.Error(it.message ?: "Network error") }
    }

    suspend fun upsertJson(
        table: String,
        jsonBody: String,
        retryOnAuth: Boolean = true
    ): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        if (!config.isConfigured) {
            return@withContext ApiResult.Error("Backend connection is not configured")
        }
        val session = when (val sRes = ensureValidSession()) {
            is ApiResult.Success -> sRes.data
            is ApiResult.Error -> return@withContext sRes
        }

        val request = Request.Builder()
            .url("${config.url}/rest/v1/$table?on_conflict=id")
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Prefer", "resolution=merge-duplicates,return=minimal")
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401) {
                    if (retryOnAuth) {
                        when (val outcome = refreshAuthTokenWithOutcome(staleAccessToken = session.accessToken)) {
                            TokenRefreshOutcome.Refreshed -> {
                                return@withContext upsertJson(table, jsonBody, retryOnAuth = false)
                            }
                            is TokenRefreshOutcome.SessionInvalid -> {
                                return@withContext ApiResult.Error("Admin session expired. Please login again.", 401)
                            }
                            is TokenRefreshOutcome.TransientError -> {
                                return@withContext ApiResult.Error(outcome.reason, 503)
                            }
                        }
                    }
                    return@withContext ApiResult.Error("Admin session expired. Please login again.", 401)
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                ApiResult.Success(Unit)
            }
        }.getOrElse { ApiResult.Error(it.message ?: "Network error") }
    }

    suspend fun rpcPostRaw(
        functionName: String,
        jsonBody: String = "{}",
        retryOnAuth: Boolean = true
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        if (!config.isConfigured) {
            return@withContext ApiResult.Error("Backend connection is not configured")
        }
        val session = when (val sRes = ensureValidSession()) {
            is ApiResult.Success -> sRes.data
            is ApiResult.Error -> return@withContext sRes
        }

        val request = Request.Builder()
            .url("${config.url}/rest/v1/rpc/$functionName")
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${session.accessToken}")
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401) {
                    if (retryOnAuth) {
                        when (val outcome = refreshAuthTokenWithOutcome(staleAccessToken = session.accessToken)) {
                            TokenRefreshOutcome.Refreshed -> {
                                return@withContext rpcPostRaw(functionName, jsonBody, retryOnAuth = false)
                            }
                            is TokenRefreshOutcome.SessionInvalid -> {
                                return@withContext ApiResult.Error("Admin session expired. Please login again.", 401)
                            }
                            is TokenRefreshOutcome.TransientError -> {
                                return@withContext ApiResult.Error(outcome.reason, 503)
                            }
                        }
                    }
                    return@withContext ApiResult.Error("Admin session expired. Please login again.", 401)
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                ApiResult.Success(raw)
            }
        }.getOrElse { ApiResult.Error(it.message ?: "Network error") }
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        val config = requireConfig()
        val session = prefs.getSession()
        if (config.isConfigured && session.accessToken.isNotBlank()) {
            val request = Request.Builder()
                .url("${config.url}/auth/v1/logout?scope=local")
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer ${session.accessToken}")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            runCatching { httpClient.newCall(request).execute().close() }
        }
        prefs.clearSession()
    }
}
