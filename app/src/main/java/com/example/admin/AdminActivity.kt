package com.example.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.HisabKhataApplication
import com.example.core.stringsFor
import com.example.ui.theme.HisabKhataTheme

/**
 * 2. COMPLETELY SEPARATE ADMIN PANEL APPLICATION
 * Dedicated non-launcher Activity launched from the discreet corner icon in MainActivity,
 * with isolated taskAffinity, isolated admin session, and protected auth flow.
 * NEVER redirects an authenticated Admin to the User/Seller App.
 */
class AdminActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as HisabKhataApplication

        setContent {
            val viewModel: AdminPanelViewModel = viewModel(
                factory = AdminPanelViewModel.Factory(
                    app.adminPrefs,
                    app.adminSupabaseClient,
                    app.database
                )
            )
            val language by viewModel.language.collectAsStateWithLifecycle()
            val adminSession by viewModel.adminSession.collectAsStateWithLifecycle()
            val strings = remember(language) { stringsFor(language) }

            val lifecycleOwner = LocalLifecycleOwner.current
            androidx.compose.runtime.DisposableEffect(lifecycleOwner, adminSession.isLoggedIn) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        if (adminSession.isLoggedIn) {
                            viewModel.refreshAll(silent = true)
                        } else {
                            viewModel.checkAdminAvailability()
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            HisabKhataTheme(isAdminMode = true) {
                if (!adminSession.isLoggedIn) {
                    AdminLoginScreen(
                        viewModel = viewModel,
                        strings = strings,
                        onBackToMainApp = { finish() }
                    )
                } else {
                    AdminPanelRootScaffold(viewModel = viewModel, strings = strings)
                }
            }
        }
    }
}
