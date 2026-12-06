package com.example.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppLanguage
import com.example.core.Formatters
import com.example.core.stringsFor
import com.example.data.local.PreferencesManager
import com.example.data.local.SupabaseConfig
import com.example.data.local.UserSession
import com.example.data.remote.ApiResult
import com.example.data.remote.SupabaseClient
import com.example.data.remote.SupabaseRealtimeClient
import com.example.data.sync.SyncManager
import com.example.ui.theme.FEEDBACK_AUTO_DISMISS_MS
import com.example.ui.theme.FeedbackType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val feedbackType: FeedbackType = FeedbackType.SUCCESS,
    val feedbackId: Long = 0L
)

/**
 * AuthViewModel strictly for the USER / SELLER APP.
 * Never handles Admin Panel authentication or routing.
 */
class AuthViewModel(
    private val prefs: PreferencesManager,
    private val client: SupabaseClient,
    private val syncManager: SyncManager
) : ViewModel() {

    val language: StateFlow<AppLanguage> = prefs.languageFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppLanguage.BN)

    val session: StateFlow<UserSession> = prefs.sessionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSession())

    val supabaseConfig: StateFlow<SupabaseConfig> = prefs.supabaseConfigFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SupabaseConfig("", ""))

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var messageSeq: Long = 0L
    private var messageDismissJob: Job? = null

    private fun emitMessage(message: String, type: FeedbackType) {
        messageDismissJob?.cancel()
        val nextId = ++messageSeq
        _uiState.value = AuthUiState(
            isLoading = false,
            errorMessage = if (type != FeedbackType.SUCCESS) message else null,
            successMessage = if (type == FeedbackType.SUCCESS) message else null,
            feedbackType = type,
            feedbackId = nextId
        )
        messageDismissJob = viewModelScope.launch {
            delay(FEEDBACK_AUTO_DISMISS_MS)
            if (_uiState.value.feedbackId == nextId) {
                _uiState.value = _uiState.value.copy(errorMessage = null, successMessage = null)
            }
        }
    }

    private val realtimeClient = SupabaseRealtimeClient(
        tables = listOf("subscriptions", "profiles", "shops"),
        onDatabaseChange = {
            viewModelScope.launch {
                val res = client.refreshProfileAndShop()
                if (res is ApiResult.Success && res.data.isSubscriptionActive) {
                    syncManager.syncAll()
                }
            }
        }
    )

    init {
        // Connect Supabase Realtime whenever a seller session is active
        viewModelScope.launch {
            combine(supabaseConfig, session) { cfg, sess -> cfg to sess }
                .collect { (cfg, sess) ->
                    if (cfg.isConfigured && sess.isLoggedIn && !sess.role.equals("ADMIN", true)) {
                        realtimeClient.start(cfg.url, cfg.publishableKey, sess.accessToken)
                    } else {
                        realtimeClient.stop()
                    }
                }
        }

        // Fail-safe local + remote expiry guard so expired users cannot keep stale access
        viewModelScope.launch {
            while (isActive) {
                val sess = session.value
                if (sess.isLoggedIn) {
                    if (Formatters.isSubscriptionExpired(sess.subscriptionStatus, sess.subscriptionEnd) &&
                        !sess.subscriptionStatus.equals("expired", ignoreCase = true)
                    ) {
                        client.refreshProfileAndShop()
                    }
                }
                delay(20_000L)
            }
        }
    }

    override fun onCleared() {
        messageDismissJob?.cancel()
        messageDismissJob = null
        realtimeClient.stop()
        super.onCleared()
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { prefs.setLanguage(lang) }
    }

    fun saveSupabaseConfig(url: String, key: String) {
        viewModelScope.launch {
            if (!url.startsWith("https://") || key.isBlank()) {
                emitMessage("সঠিক সার্ভার URL এবং Key দিন", FeedbackType.WARNING)
                return@launch
            }
            prefs.setSupabaseConfig(url, key)
            emitMessage("সংযোগ সেভ হয়েছে", FeedbackType.SUCCESS)
        }
    }

    fun signIn(emailOrPhone: String, password: String) {
        if (emailOrPhone.isBlank() || password.isBlank()) {
            emitMessage("ইমেইল/মোবাইল নম্বর এবং পাসওয়ার্ড দিন", FeedbackType.WARNING)
            return
        }
        viewModelScope.launch {
            messageDismissJob?.cancel()
            _uiState.value = AuthUiState(isLoading = true)
            when (val res = client.signIn(emailOrPhone, password)) {
                is ApiResult.Success -> {
                    if (res.data.isSubscriptionActive) {
                        syncManager.syncAll()
                    }
                    _uiState.value = AuthUiState(isLoading = false)
                }
                is ApiResult.Error -> {
                    emitMessage(res.message, FeedbackType.ERROR)
                }
            }
        }
    }

    fun registerOwner(fullName: String, shopName: String, emailOrPhone: String, password: String) {
        if (fullName.isBlank() || emailOrPhone.isBlank() || password.length < 6) {
            emitMessage("নাম, ইমেইল/মোবাইল নম্বর এবং কমপক্ষে ৬ অক্ষরের পাসওয়ার্ড দিন", FeedbackType.WARNING)
            return
        }
        viewModelScope.launch {
            messageDismissJob?.cancel()
            _uiState.value = AuthUiState(isLoading = true)
            val effectiveShop = shopName.ifBlank { "${fullName.trim()} Agro" }
            when (val res = client.signUpOwner(fullName, effectiveShop, emailOrPhone, password)) {
                is ApiResult.Success -> {
                    emitMessage("নিবন্ধন সফল হয়েছে — অ্যাকাউন্ট অনুমোদনের অপেক্ষায়", FeedbackType.SUCCESS)
                }
                is ApiResult.Error -> {
                    emitMessage(res.message, FeedbackType.ERROR)
                }
            }
        }
    }

    fun refreshAccountStatus(silent: Boolean = false) {
        if (!session.value.isLoggedIn) return
        viewModelScope.launch {
            if (!silent) {
                messageDismissJob?.cancel()
                _uiState.value = AuthUiState(isLoading = true)
            }
            when (val res = client.refreshProfileAndShop()) {
                is ApiResult.Success -> {
                    if (res.data.isSubscriptionActive) {
                        syncManager.syncAll()
                    }
                    if (!silent) {
                        val localizedStatus = stringsFor(AppLanguage.BN).localizedStatus(res.data.effectiveSubscriptionStatus)
                        emitMessage("স্ট্যাটাস: $localizedStatus", FeedbackType.SUCCESS)
                    }
                }
                is ApiResult.Error -> {
                    if (!silent) {
                        emitMessage(res.message, FeedbackType.ERROR)
                    }
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            messageDismissJob?.cancel()
            realtimeClient.stop()
            client.signOut()
            _uiState.value = AuthUiState()
        }
    }

    fun clearMessages() {
        messageDismissJob?.cancel()
        messageDismissJob = null
        _uiState.value = _uiState.value.copy(errorMessage = null, successMessage = null)
    }

    class Factory(
        private val prefs: PreferencesManager,
        private val client: SupabaseClient,
        private val syncManager: SyncManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuthViewModel(prefs, client, syncManager) as T
        }
    }
}
