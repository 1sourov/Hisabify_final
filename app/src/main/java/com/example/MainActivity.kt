package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.stringsFor
import com.example.ui.auth.AccountStatusGateScreen
import com.example.ui.auth.AuthGateScreen
import com.example.ui.auth.AuthViewModel
import com.example.ui.auth.SplashScreen
import com.example.ui.retailer.RetailerAppScaffold
import com.example.ui.retailer.RetailerViewModel
import com.example.ui.theme.HisabKhataTheme

/**
 * 1. SEPARATE USER / SELLER APPLICATION
 * Strictly contains User/Seller Auth, Subscription Status Gates, and Seller Shop Management.
 * NEVER imports, opens, or redirects to the Admin Panel.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as HisabKhataApplication

        setContent {
            val authViewModel: AuthViewModel = viewModel(
                factory = AuthViewModel.Factory(app.prefs, app.supabaseClient, app.syncManager)
            )
            val language by authViewModel.language.collectAsStateWithLifecycle()
            val session by authViewModel.session.collectAsStateWithLifecycle()
            val authUi by authViewModel.uiState.collectAsStateWithLifecycle()
            val strings = remember(language) { stringsFor(language) }
            var showSplash by rememberSaveable { mutableStateOf(true) }

            // Re-verify subscription state from backend whenever Seller App resumes
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, session.isLoggedIn) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME && session.isLoggedIn) {
                        authViewModel.refreshAccountStatus(silent = true)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            HisabKhataTheme(isAdminMode = false) {
                Crossfade(
                    targetState = showSplash,
                    animationSpec = tween(durationMillis = 350),
                    label = "splash_to_app"
                ) { isSplashVisible ->
                    if (isSplashVisible) {
                        SplashScreen(
                            strings = strings,
                            onFinished = { showSplash = false }
                        )
                    } else {
                        when {
                            !session.isLoggedIn -> {
                                AuthGateScreen(
                                    strings = strings,
                                    uiState = authUi,
                                    onLanguageChange = { authViewModel.setLanguage(it) },
                                    onSignIn = { id, pass -> authViewModel.signIn(id, pass) },
                                    onRegister = { name, shop, emailOrPhone, pass ->
                                        authViewModel.registerOwner(name, shop, emailOrPhone, pass)
                                    },
                                    onDismissMessage = { authViewModel.clearMessages() }
                                )
                            }

                            !session.isSubscriptionActive -> {
                                AccountStatusGateScreen(
                                    strings = strings,
                                    session = session,
                                    isLoading = authUi.isLoading,
                                    onRefreshStatus = { authViewModel.refreshAccountStatus() },
                                    onSignOut = { authViewModel.signOut() }
                                )
                            }

                            else -> {
                                val retailerViewModel: RetailerViewModel = viewModel(
                                    factory = RetailerViewModel.Factory(
                                        app.prefs, app.repository, app.supabaseClient, app.syncManager
                                    )
                                )
                                RetailerAppScaffold(viewModel = retailerViewModel)
                            }
                        }
                    }
                }
            }
        }
    }
}
