package com.example.data.remote

import com.example.core.Formatters
import com.example.data.local.PreferencesManager
import com.example.data.local.SupabaseConfig
import com.example.data.local.UserSession
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>()
    data class Error(val message: String, val code: Int = -1) : ApiResult<Nothing>()
}

class SupabaseClient(private val prefs: PreferencesManager) {

    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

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
                "ভুল ইমেইল/মোবাইল নম্বর বা পাসওয়ার্ড"
            rawMsg.contains("Email not confirmed", ignoreCase = true) ||
                rawMsg.contains("email_not_confirmed", ignoreCase = true) ->
                "ইমেইল কনফার্ম হয়নি"
            else -> rawMsg
        }
    }

    private suspend fun requireConfig(): SupabaseConfig {
        return prefs.getSupabaseConfig()
    }

    suspend fun signUpOwner(
        fullName: String,
        shopName: String,
        phone: String,
        password: String
    ): ApiResult<UserSession> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        if (!config.isConfigured) {
            return@withContext ApiResult.Error("সার্ভার সংযোগ কনফিগার করা হয়নি")
        }
        val authEmail = Formatters.toAuthEmail(phone)
        val normalizedPhone = Formatters.normalizePhone(phone)
        val reqObj = AuthSignUpRequest(
            email = authEmail,
            password = password,
            data = mapOf(
                "role" to "OWNER",
                "full_name" to fullName.trim(),
                "shop_name" to shopName.trim(),
                "phone" to normalizedPhone
            )
        )
        val bodyJson = moshi.adapter(AuthSignUpRequest::class.java).toJson(reqObj)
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
                val accessToken = parsed?.accessToken
                val userId = parsed?.user?.id.orEmpty()
                if (accessToken.isNullOrBlank()) {
                    val alreadyRegistered = parsed?.user?.identities != null && parsed.user.identities.isEmpty()
                    kotlinx.coroutines.delay(250)
                    val loginRes = signIn(normalizedPhone, password)
                    if (loginRes is ApiResult.Error && alreadyRegistered) {
                        return@withContext ApiResult.Error(
                            "এই মোবাইল নম্বরটি ইতিমধ্যে নিবন্ধিত। অনুগ্রহ করে লগইন ট্যাবে গিয়ে সঠিক পাসওয়ার্ড দিয়ে লগইন করুন।"
                        )
                    }
                    return@withContext loginRes
                }
                val baseSession = UserSession(
                    accessToken = accessToken,
                    refreshToken = parsed.refreshToken.orEmpty(),
                    userId = userId,
                    fullName = fullName.trim(),
                    phone = normalizedPhone,
                    email = authEmail,
                    role = "OWNER",
                    shopName = shopName.trim(),
                    accountStatus = "PENDING",
                    subscriptionStatus = "pending"
                )
                prefs.saveSession(baseSession)
                refreshProfileAndShop()
            }
        }.getOrElse { ApiResult.Error(it.message ?: "নেটওয়ার্ক সমস্যা") }
    }

    suspend fun signIn(
        phoneOrEmail: String,
        password: String
    ): ApiResult<UserSession> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        if (!config.isConfigured) {
            return@withContext ApiResult.Error("সার্ভার সংযোগ কনফিগার করা হয়নি")
        }
        val authEmail = Formatters.toAuthEmail(phoneOrEmail)
        val reqObj = AuthSignInRequest(email = authEmail, password = password)
        val bodyJson = moshi.adapter(AuthSignInRequest::class.java).toJson(reqObj)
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
                if (token.isNullOrBlank() || userId.isBlank()) {
                    return@withContext ApiResult.Error("সঠিক প্রমাণীকরণ তথ্য পাওয়া যায়নি")
                }
                val initial = UserSession(
                    accessToken = token,
                    refreshToken = parsed.refreshToken.orEmpty(),
                    userId = userId,
                    phone = if (phoneOrEmail.contains("@")) "" else Formatters.normalizePhone(phoneOrEmail),
                    email = authEmail
                )
                prefs.saveSession(initial)
                when (val profileRes = refreshProfileAndShop()) {
                    is ApiResult.Success -> {
                        val session = profileRes.data
                        if (session.role.equals("ADMIN", ignoreCase = true)) {
                            signOut()
                            return@withContext ApiResult.Error(
                                "অ্যাডমিন অ্যাকাউন্ট এখানে লগইন করা যাবে না।"
                            )
                        }
                        profileRes
                    }
                    is ApiResult.Error -> {
                        if (profileRes.message.contains("Admin", ignoreCase = true)) {
                            signOut()
                        }
                        profileRes
                    }
                }
            }
        }.getOrElse { ApiResult.Error(it.message ?: "নেটওয়ার্ক সমস্যা") }
    }

    suspend fun createSalesmanAccount(
        fullName: String,
        phone: String,
        password: String
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        val ownerSession = prefs.getSession()
        if (!config.isConfigured || !ownerSession.isLoggedIn || ownerSession.shopId.isBlank()) {
            return@withContext ApiResult.Error("দোকানের সেশন প্রয়োজন")
        }
        val authEmail = Formatters.toAuthEmail(phone)
        val normalizedPhone = Formatters.normalizePhone(phone)
        val reqObj = AuthSignUpRequest(
            email = authEmail,
            password = password,
            data = mapOf(
                "role" to "SALESMAN",
                "full_name" to fullName.trim(),
                "phone" to normalizedPhone,
                "shop_id" to ownerSession.shopId,
                "invited_by" to ownerSession.userId
            )
        )
        val bodyJson = moshi.adapter(AuthSignUpRequest::class.java).toJson(reqObj)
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
                val newUserId = parsed?.user?.id.orEmpty()
                if (newUserId.isBlank()) {
                    ApiResult.Error("বিক্রয়কর্মীর অ্যাকাউন্ট আইডি পাওয়া যায়নি")
                } else {
                    ApiResult.Success(newUserId)
                }
            }
        }.getOrElse { ApiResult.Error(it.message ?: "নেটওয়ার্ক সমস্যা") }
    }

    suspend fun refreshAuthToken(): Boolean = withContext(Dispatchers.IO) {
        val config = requireConfig()
        val current = prefs.getSession()
        if (!config.isConfigured || current.refreshToken.isBlank()) return@withContext false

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
                if (!resp.isSuccessful) return@withContext false
                val raw = resp.body?.string().orEmpty()
                val parsed = moshi.adapter(AuthSessionResponse::class.java).fromJson(raw)
                val newToken = parsed?.accessToken ?: return@withContext false
                prefs.saveSession(
                    current.copy(
                        accessToken = newToken,
                        refreshToken = parsed.refreshToken ?: current.refreshToken
                    )
                )
                true
            }
        }.getOrDefault(false)
    }

    suspend fun refreshProfileAndShop(): ApiResult<UserSession> = withContext(Dispatchers.IO) {
        val current = prefs.getSession()
        if (!current.isLoggedIn) return@withContext ApiResult.Error("সাইন ইন করা নেই")

        // Prefer server-side RPC which enforces automatic expiration on Supabase PostgreSQL
        val rpcRes = rpcPostRaw("get_my_subscription_status", "{}")
        if (rpcRes is ApiResult.Success) {
            val dto = runCatching {
                moshi.adapter(MySubscriptionStatusDto::class.java).fromJson(rpcRes.data)
            }.getOrNull()
            if (dto != null && dto.error.isNullOrBlank() && dto.userId.isNotBlank()) {
                if (dto.isAdmin || dto.role.equals("ADMIN", ignoreCase = true)) {
                    signOut()
                    return@withContext ApiResult.Error(
                        "অ্যাডমিন অ্যাকাউন্ট এখানে অনুমোদিত নয়।"
                    )
                }
                var subStatus = dto.subscriptionStatus.lowercase()
                if (Formatters.isSubscriptionExpired(subStatus, dto.expiryDate)) {
                    subStatus = "expired"
                }
                val updated = current.copy(
                    fullName = dto.fullName.ifBlank { current.fullName },
                    phone = dto.phone.ifBlank { current.phone },
                    email = dto.email ?: current.email,
                    role = dto.role,
                    shopId = dto.shopId.orEmpty(),
                    shopName = dto.shopName.ifBlank { current.shopName },
                    accountStatus = subStatus.uppercase(),
                    subscriptionStatus = subStatus,
                    subscriptionStart = dto.startDate,
                    subscriptionEnd = dto.expiryDate,
                    lastRenewalDate = dto.lastRenewalDate,
                    remainingDays = dto.remainingDays,
                    progressPercent = dto.progressPercent,
                    rejectionReason = dto.rejectionReason,
                    allowNegativeStock = dto.allowNegativeStock
                )
                prefs.saveSession(updated)
                return@withContext ApiResult.Success(updated)
            }
        }

        // Fallback direct table read
        val profilesResult = getList<ProfileDto>("profiles?id=eq.${current.userId}&select=*")
        if (profilesResult is ApiResult.Error) return@withContext profilesResult
        val profile = (profilesResult as ApiResult.Success).data.firstOrNull()
            ?: return@withContext ApiResult.Error("প্রোফাইল পাওয়া যায়নি")

        if (profile.role.equals("ADMIN", ignoreCase = true)) {
            signOut()
            return@withContext ApiResult.Error(
                "অ্যাডমিন অ্যাকাউন্ট এখানে অনুমোদিত নয়।"
            )
        }

        var shop: ShopDto? = null
        val shopId = profile.shopId.orEmpty()
        if (shopId.isNotBlank()) {
            val shopsResult = getList<ShopDto>("shops?id=eq.$shopId&select=*")
            if (shopsResult is ApiResult.Success) {
                shop = shopsResult.data.firstOrNull()
            }
        }

        var subStatus = profile.subscriptionStatus.ifBlank { shop?.accountStatus ?: profile.accountStatus }.lowercase()
        val endDate = shop?.subscriptionEnd
        if (Formatters.isSubscriptionExpired(subStatus, endDate)) {
            subStatus = "expired"
        }

        val updated = current.copy(
            fullName = profile.fullName,
            phone = profile.phone,
            email = profile.email ?: current.email,
            role = profile.role,
            shopId = shopId,
            shopName = shop?.name ?: current.shopName,
            accountStatus = subStatus.uppercase(),
            subscriptionStatus = subStatus,
            subscriptionStart = shop?.subscriptionStart,
            subscriptionEnd = endDate,
            remainingDays = Formatters.computeSubscriptionDaysRemaining(endDate),
            progressPercent = Formatters.computeSubscriptionProgressPercent(shop?.subscriptionStart, endDate),
            rejectionReason = profile.rejectionReason,
            allowNegativeStock = shop?.allowNegativeStock ?: false
        )
        prefs.saveSession(updated)
        ApiResult.Success(updated)
    }

    suspend fun rpcPostRaw(
        functionName: String,
        jsonBody: String = "{}",
        retryOnAuth: Boolean = true
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        val session = prefs.getSession()
        if (!config.isConfigured || session.accessToken.isBlank()) {
            return@withContext ApiResult.Error("অফলাইন বা সার্ভার সংযোগ বিচ্ছিন্ন")
        }

        val request = Request.Builder()
            .url("${config.url}/rest/v1/rpc/$functionName")
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${session.accessToken}")
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401 && retryOnAuth && refreshAuthToken()) {
                    return@withContext rpcPostRaw(functionName, jsonBody, retryOnAuth = false)
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                ApiResult.Success(raw)
            }
        }.getOrElse { ApiResult.Error(it.message ?: "নেটওয়ার্ক সমস্যা") }
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        val config = requireConfig()
        val session = prefs.getSession()
        if (config.isConfigured && session.accessToken.isNotBlank()) {
            val request = Request.Builder()
                .url("${config.url}/auth/v1/logout")
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer ${session.accessToken}")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            runCatching { httpClient.newCall(request).execute().close() }
        }
        prefs.clearSession()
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
        val session = prefs.getSession()
        if (!config.isConfigured || session.accessToken.isBlank()) {
            return@withContext ApiResult.Error("অফলাইন বা সার্ভার সংযোগ বিচ্ছিন্ন")
        }

        val request = Request.Builder()
            .url("${config.url}/rest/v1/$pathWithQuery")
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${session.accessToken}")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401 && retryOnAuth && refreshAuthToken()) {
                    return@withContext executeGet(pathWithQuery, adapter, retryOnAuth = false)
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                val list = adapter.fromJson(raw).orEmpty()
                ApiResult.Success(list)
            }
        }.getOrElse { ApiResult.Error(it.message ?: "নেটওয়ার্ক সমস্যা") }
    }

    suspend fun upsertJson(
        table: String,
        jsonBody: String,
        retryOnAuth: Boolean = true
    ): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        val session = prefs.getSession()
        if (!config.isConfigured || session.accessToken.isBlank()) {
            return@withContext ApiResult.Error("অফলাইন বা সার্ভার সংযোগ বিচ্ছিন্ন")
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
                if (resp.code == 401 && retryOnAuth && refreshAuthToken()) {
                    return@withContext upsertJson(table, jsonBody, retryOnAuth = false)
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                ApiResult.Success(Unit)
            }
        }.getOrElse { ApiResult.Error(it.message ?: "নেটওয়ার্ক সমস্যা") }
    }

    suspend fun patchJson(
        pathWithFilter: String,
        jsonBody: String,
        retryOnAuth: Boolean = true
    ): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        val session = prefs.getSession()
        if (!config.isConfigured || session.accessToken.isBlank()) {
            return@withContext ApiResult.Error("অফলাইন বা সার্ভার সংযোগ বিচ্ছিন্ন")
        }

        val request = Request.Builder()
            .url("${config.url}/rest/v1/$pathWithFilter")
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("Prefer", "return=minimal")
            .patch(jsonBody.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401 && retryOnAuth && refreshAuthToken()) {
                    return@withContext patchJson(pathWithFilter, jsonBody, retryOnAuth = false)
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                ApiResult.Success(Unit)
            }
        }.getOrElse { ApiResult.Error(it.message ?: "নেটওয়ার্ক সমস্যা") }
    }

    suspend fun uploadProductPhoto(
        shopId: String,
        productId: String,
        imageBytes: ByteArray,
        retryOnAuth: Boolean = true
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        val config = requireConfig()
        val session = prefs.getSession()
        if (!config.isConfigured || session.accessToken.isBlank() || shopId.isBlank()) {
            return@withContext ApiResult.Error("অফলাইন বা সার্ভার সংযোগ বিচ্ছিন্ন")
        }
        val objectPath = "$shopId/$productId.jpg"
        val uploadUrl = "${config.url}/storage/v1/object/product-photos/$objectPath"
        val body = imageBytes.toRequestBody("image/jpeg".toMediaType())
        val request = Request.Builder()
            .url(uploadUrl)
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer ${session.accessToken}")
            .header("x-upsert", "true")
            .post(body)
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (resp.code == 401 && retryOnAuth && refreshAuthToken()) {
                    return@withContext uploadProductPhoto(shopId, productId, imageBytes, retryOnAuth = false)
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ApiResult.Error(parseError(raw, resp.code), resp.code)
                }
                val publicUrl = "${config.url}/storage/v1/object/public/product-photos/$objectPath"
                ApiResult.Success(publicUrl)
            }
        }.getOrElse { ApiResult.Error(it.message ?: "ছবি আপলোড ব্যর্থ হয়েছে") }
    }
}
