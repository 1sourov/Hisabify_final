package com.example.ui.auth

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.admin.AdminActivity
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.UserSession
import com.example.ui.theme.*

/**
 * Pure USER / SELLER APP authentication screen.
 * Contains only a very small discreet Admin Panel corner icon linking to AdminActivity.
 */
@Composable
fun AuthGateScreen(
    strings: AppStrings,
    uiState: AuthUiState,
    onLanguageChange: (AppLanguage) -> Unit,
    onSignIn: (emailOrPhone: String, password: String) -> Unit,
    onRegister: (name: String, shopName: String, emailOrPhone: String, password: String) -> Unit,
    onDismissMessage: () -> Unit
) {
    var isRegisterTab by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var shopName by remember { mutableStateOf("") }
    var emailOrPhone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            // App Logo
            Surface(
                modifier = Modifier.size(92.dp),
                shape = RoundedCornerShape(22.dp),
                color = PureWhite,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                shadowElevation = 2.dp
            ) {
                Image(
                    painter = painterResource(id = R.drawable.app_logo),
                    contentDescription = strings.appName,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = strings.appName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = strings.appSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            FeedbackBanner(
                message = uiState.errorMessage ?: uiState.successMessage,
                isError = uiState.errorMessage != null,
                type = uiState.feedbackType,
                notificationKey = uiState.feedbackId,
                onDismiss = onDismissMessage
            )

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                SegmentedButton(
                    selected = !isRegisterTab,
                    onClick = { isRegisterTab = false },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                ) {
                    Text(strings.login)
                }
                SegmentedButton(
                    selected = isRegisterTab,
                    onClick = { isRegisterTab = true },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                ) {
                    Text(strings.register)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isRegisterTab) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(strings.name) },
                            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_name_input")
                        )
                        OutlinedTextField(
                            value = shopName,
                            onValueChange = { shopName = it },
                            label = { Text(strings.shopName) },
                            leadingIcon = { Icon(Icons.Filled.Store, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("register_shop_input")
                        )
                    }

                    OutlinedTextField(
                        value = emailOrPhone,
                        onValueChange = { emailOrPhone = it },
                        label = { Text(strings.emailOrPhone) },
                        placeholder = { Text("example@email.com / 01XXXXXXXXX") },
                        leadingIcon = { Icon(Icons.Filled.AlternateEmail, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_phone_input")
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(strings.password) },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "পাসওয়ার্ড দেখুন / লুকান"
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_password_input")
                    )

                    Button(
                        onClick = {
                            if (isRegisterTab) {
                                onRegister(name, shopName, emailOrPhone, password)
                            } else {
                                onSignIn(emailOrPhone, password)
                            }
                        },
                        enabled = !uiState.isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("auth_submit_btn")
                    ) {
                        if (uiState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(
                                text = if (isRegisterTab) strings.register else strings.login,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Discreet bottom-corner Admin Panel icon (no text or large button)
        IconButton(
            onClick = { context.startActivity(Intent(context, AdminActivity::class.java)) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(4.dp)
                .testTag("open_admin_corner_icon")
        ) {
            Icon(
                imageVector = Icons.Outlined.AdminPanelSettings,
                contentDescription = "অ্যাডমিন",
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Subscription Status Gate for Pending, Rejected, Expired, and Blocked states.
 * Features exact activation/renewal instructions and direct phone dialer button for 01634391325.
 */
@Composable
fun AccountStatusGateScreen(
    strings: AppStrings,
    session: UserSession,
    isLoading: Boolean,
    onRefreshStatus: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val status = session.effectiveSubscriptionStatus.lowercase()

    val (icon, title, subtitle, tint) = when (status) {
        "expired" -> QuadGate(
            Icons.Filled.EventBusy,
            strings.expiredTitle,
            "${strings.expiredSubTitle}\n${strings.expiredRenewLine}",
            PartialAmber
        )
        "rejected" -> QuadGate(
            Icons.Filled.Cancel,
            strings.rejectedTitle,
            session.rejectionReason.ifBlank { strings.rejectedMessage },
            DueRed
        )
        "blocked" -> QuadGate(
            Icons.Filled.Block,
            strings.blockedTitle,
            strings.blockedMessage,
            DueRed
        )
        else -> QuadGate(
            Icons.Filled.HourglassTop,
            strings.pendingTitle,
            "${strings.subscriptionFeeLine}\n${strings.contactToActivateLine}",
            MaterialTheme.colorScheme.primary
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = tint,
                    modifier = Modifier.size(48.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Direct Contact & "Call Now" Card (01634391325)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "যোগাযোগ: ${Formatters.SUPPORT_PHONE}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Button(
                        onClick = { Formatters.openDialer(context, Formatters.SUPPORT_PHONE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("call_now_btn")
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.callNow,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (status == "expired") {
                SubscriptionProgressCard(
                    strings = strings,
                    status = "EXPIRED",
                    startIso = session.subscriptionStart,
                    endIso = session.subscriptionEnd
                )
                Spacer(modifier = Modifier.height(14.dp))
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${strings.name}: ${session.fullName}", style = MaterialTheme.typography.bodyMedium)
                    if (session.shopName.isNotBlank()) {
                        Text("${strings.shopName}: ${session.shopName}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (session.email.isNotBlank()) {
                        Text("ইমেইল: ${session.email}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (session.phone.isNotBlank()) {
                        Text("${strings.phoneNumber}: ${session.phone}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("স্ট্যাটাস: ${strings.localizedStatus(status)}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onRefreshStatus,
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("refresh_status_btn")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = PureWhite)
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.checkStatus)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("gate_logout_btn")
            ) {
                Icon(Icons.Filled.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.logout)
            }
        }
    }
}

private data class QuadGate(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val message: String,
    val tint: androidx.compose.ui.graphics.Color
)
