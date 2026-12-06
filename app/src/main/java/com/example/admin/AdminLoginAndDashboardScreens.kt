package com.example.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.remote.AdminAccountDto
import com.example.ui.theme.*

@Composable
fun AdminLoginScreen(
    viewModel: AdminPanelViewModel,
    strings: AppStrings,
    onBackToMainApp: () -> Unit = {}
) {
    val language by viewModel.language.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()
    val supabaseConfig by viewModel.supabaseConfig.collectAsStateWithLifecycle()
    val adminExists by viewModel.adminExists.collectAsStateWithLifecycle()
    val isCheckingAdmin by viewModel.isCheckingAdminStatus.collectAsStateWithLifecycle()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var forceSetupMode by remember { mutableStateOf(false) }
    var showServerConfig by remember(supabaseConfig.isConfigured) {
        mutableStateOf(!supabaseConfig.isConfigured)
    }
    var configUrl by remember(supabaseConfig.url) { mutableStateOf(supabaseConfig.url) }
    var configKey by remember(supabaseConfig.publishableKey) { mutableStateOf(supabaseConfig.publishableKey) }

    // First-time Admin Setup is shown automatically when no admin exists (adminExists == false).
    // Once an admin account exists (adminExists == true), setup is permanently hidden and only Login is allowed.
    var userChoseLoginDuringFirstTime by remember { mutableStateOf(false) }
    val activeSetupMode = when (adminExists) {
        true -> false
        false -> !userChoseLoginDuringFirstTime
        null -> forceSetupMode
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBackToMainApp,
                    modifier = Modifier.testTag("admin_back_to_main_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.cancel,
                        tint = AdminBluePrimary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = AdminBlueContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = AdminBluePrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ADMIN PANEL", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = AdminBluePrimary)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AppLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = language == lang,
                        onClick = { viewModel.setLanguage(lang) },
                        label = { Text(lang.displayName) }
                    )
                }
                IconButton(
                    onClick = { showServerConfig = !showServerConfig },
                    modifier = Modifier.testTag("admin_server_config_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Server Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(AdminBluePrimary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (activeSetupMode) Icons.Filled.PersonAdd else Icons.Filled.Shield,
                contentDescription = strings.adminPanelTitle,
                tint = PureWhite,
                modifier = Modifier.size(46.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = if (activeSetupMode) "First-Time Admin Setup" else "Admin Login",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = if (activeSetupMode) {
                "Create the primary administrator account"
            } else {
                "Sign in to access the Hisab Khata Admin Panel"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (isCheckingAdmin) {
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(0.5f))
        }

        Spacer(modifier = Modifier.height(16.dp))

        FeedbackBanner(
            message = feedback.message,
            isError = feedback.isError,
            type = feedback.type,
            notificationKey = feedback.id,
            onDismiss = { viewModel.clearFeedback() }
        )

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
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(if (activeSetupMode) "Admin Email" else "Email") },
                    placeholder = { Text("admin@example.com") },
                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_email_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (activeSetupMode) "Admin Password" else strings.password) },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password"
                            )
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_password_input")
                )

                if (activeSetupMode) {
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Confirm Password") },
                        leadingIcon = { Icon(Icons.Filled.LockReset, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                                Icon(
                                    imageVector = if (showConfirmPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Toggle confirm password"
                                )
                            }
                        },
                        visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_confirm_password_input")
                    )
                }

                Button(
                    onClick = {
                        if (activeSetupMode) {
                            viewModel.setupInitialAdmin(email, password, confirmPassword)
                        } else {
                            viewModel.signInAdmin(email, password)
                        }
                    },
                    enabled = !feedback.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("admin_login_submit_btn")
                ) {
                    if (feedback.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = PureWhite, strokeWidth = 2.dp)
                    } else {
                        Text(
                            text = if (activeSetupMode) "Create Admin Account" else strings.login,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (adminExists == false) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = { userChoseLoginDuringFirstTime = !userChoseLoginDuringFirstTime }) {
                Text(
                    if (userChoseLoginDuringFirstTime) {
                        "Need first-time setup? Create Admin Account"
                    } else {
                        "Already have an admin account? Back to Login"
                    }
                )
            }
        } else if (adminExists == null && !isCheckingAdmin && supabaseConfig.isConfigured) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { viewModel.checkAdminAvailability() }) {
                    Text("Check Admin Status")
                }
                TextButton(onClick = { forceSetupMode = !forceSetupMode }) {
                    Text(if (forceSetupMode) "Back to Login" else "First-Time Admin Setup")
                }
            }
        }

        if (showServerConfig) {
            Spacer(modifier = Modifier.height(10.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Backend Configuration", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = configUrl,
                        onValueChange = { configUrl = it },
                        label = { Text("Project URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = configKey,
                        onValueChange = { configKey = it },
                        label = { Text("Publishable Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { viewModel.saveSupabaseConfig(configUrl, configKey) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(strings.saveConfig)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelRootScaffold(
    viewModel: AdminPanelViewModel,
    strings: AppStrings
) {
    val adminSession by viewModel.adminSession.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val accounts by viewModel.filteredAccounts.collectAsStateWithLifecycle()
    val allAccounts by viewModel.accounts.collectAsStateWithLifecycle()
    val history by viewModel.filteredHistory.collectAsStateWithLifecycle()
    val allHistory by viewModel.history.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val statusFilter by viewModel.statusFilter.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val historyFilter by viewModel.historyFilter.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedAccountId by remember { mutableStateOf<String?>(null) }

    val selectedAccount = remember(selectedAccountId, allAccounts) {
        selectedAccountId?.let { id -> allAccounts.firstOrNull { it.userId == id } }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AdminBluePrimary,
                    titleContentColor = PureWhite,
                    actionIconContentColor = PureWhite
                ),
                title = {
                    Column {
                        Text(strings.adminPanelTitle, fontWeight = FontWeight.Bold)
                        Text(
                            text = adminSession.email.ifBlank { "Administrator" },
                            style = MaterialTheme.typography.labelMedium,
                            color = PureWhite.copy(alpha = 0.85f)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshAll(silent = false) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = strings.syncNow)
                    }
                    IconButton(
                        onClick = { viewModel.signOut() },
                        modifier = Modifier.testTag("admin_logout_btn")
                    ) {
                        Icon(Icons.Filled.Logout, contentDescription = strings.logout)
                    }
                }
            )
        },
        bottomBar = {
            if (selectedAccount == null) {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Filled.Dashboard, contentDescription = strings.dashboard) },
                        label = { Text(strings.dashboard, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Filled.ManageAccounts, contentDescription = strings.accounts) },
                        label = { Text(strings.accounts, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Filled.History, contentDescription = strings.history) },
                        label = { Text(strings.history, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = strings.settings) },
                        label = { Text(strings.settings, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            FeedbackBanner(
                message = feedback.message,
                isError = feedback.isError,
                type = feedback.type,
                notificationKey = feedback.id,
                onDismiss = { viewModel.clearFeedback() }
            )

            if (selectedAccount != null) {
                AdminAccountDetailScreen(
                    strings = strings,
                    account = selectedAccount,
                    accountHistory = allHistory.filter { it.userId == selectedAccount.userId },
                    isBusy = feedback.isBusy,
                    onBack = { selectedAccountId = null },
                    onApprove = { viewModel.approveAndActivate(selectedAccount.userId) },
                    onReject = { reason -> viewModel.rejectAccount(selectedAccount.userId, reason) },
                    onBlock = { reason -> viewModel.blockAccount(selectedAccount.userId, reason) },
                    onUnblock = { viewModel.unblockAccount(selectedAccount.userId) },
                    onRenew = { notes -> viewModel.renewOneYear(selectedAccount.userId, notes) },
                    onExpire = { viewModel.expireAccount(selectedAccount.userId) }
                )
            } else {
                when (selectedTab) {
                    0 -> AdminDashboardOverviewTab(
                        stats = stats,
                        pendingAccounts = allAccounts.filter { it.subscriptionStatus.equals("pending", true) },
                        renewalAccounts = allAccounts.filter {
                            it.subscriptionStatus.equals("expired", true) ||
                                (it.subscriptionStatus.equals("active", true) && it.remainingDays <= 30)
                        },
                        onJumpToFilter = { filter ->
                            viewModel.setStatusFilter(filter)
                            selectedTab = 1
                        },
                        onSelectAccount = { selectedAccountId = it.userId },
                        onQuickApprove = { viewModel.approveAndActivate(it.userId) }
                    )
                    1 -> AdminAccountsListTab(
                        strings = strings,
                        accounts = accounts,
                        searchQuery = searchQuery,
                        statusFilter = statusFilter,
                        sortOption = sortOption,
                        onSearchChange = { viewModel.setSearchQuery(it) },
                        onFilterChange = { viewModel.setStatusFilter(it) },
                        onSortChange = { viewModel.setSortOption(it) },
                        onSelectAccount = { selectedAccountId = it.userId },
                        onApprove = { viewModel.approveAndActivate(it.userId) },
                        onReject = { acc, reason -> viewModel.rejectAccount(acc.userId, reason) },
                        onBlock = { acc, reason -> viewModel.blockAccount(acc.userId, reason) },
                        onUnblock = { viewModel.unblockAccount(it.userId) },
                        onRenew = { acc, notes -> viewModel.renewOneYear(acc.userId, notes) }
                    )
                    2 -> AdminHistoryTab(
                        history = history,
                        accountsById = allAccounts.associateBy { it.userId },
                        filter = historyFilter,
                        onFilterChange = { viewModel.setHistoryFilter(it) }
                    )
                    3 -> AdminSettingsAndCatalogTab(
                        viewModel = viewModel,
                        strings = strings
                    )
                }
            }
        }
    }
}

private data class StatCardItem(
    val title: String,
    val count: Int,
    val icon: ImageVector,
    val tint: Color,
    val bg: Color,
    val filter: String
)

@Composable
private fun AdminDashboardOverviewTab(
    stats: AdminDashboardStats,
    pendingAccounts: List<AdminAccountDto>,
    renewalAccounts: List<AdminAccountDto>,
    onJumpToFilter: (String) -> Unit,
    onSelectAccount: (AdminAccountDto) -> Unit,
    onQuickApprove: (AdminAccountDto) -> Unit
) {
    val statCards = remember(stats) {
        listOf(
            StatCardItem("Total Accounts", stats.totalAccounts, Icons.Filled.Groups, AdminBluePrimary, AdminBlueContainer, "ALL"),
            StatCardItem("Pending", stats.pendingAccounts, Icons.Filled.HourglassTop, PartialAmber, PartialAmberBg, "PENDING"),
            StatCardItem("Active", stats.activeAccounts, Icons.Filled.CheckCircle, CashGreen, CashGreenBg, "ACTIVE"),
            StatCardItem("Rejected", stats.rejectedAccounts, Icons.Filled.Cancel, DueRed, DueRedBg, "REJECTED"),
            StatCardItem("Expired", stats.expiredAccounts, Icons.Filled.EventBusy, DueRed, DueRedBg, "EXPIRED"),
            StatCardItem("Blocked", stats.blockedAccounts, Icons.Filled.Block, DueRed, DueRedBg, "BLOCKED"),
            StatCardItem("Nearing Expiry", stats.nearingExpiryAccounts, Icons.Filled.Schedule, PartialAmber, PartialAmberBg, "NEARING_EXPIRY"),
            StatCardItem("Renewal Required", stats.renewalRequiredAccounts, Icons.Filled.Autorenew, DueRed, DueRedBg, "RENEWAL_REQUIRED")
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val columns = if (maxWidth >= 600.dp) 4 else 2
        val statRows = remember(statCards, columns) { statCards.chunked(columns) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Subscription Overview",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Live database statistics (৳1,000 / 1 Year Plan)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            items(statRows.size, key = { idx -> "stat_row_${columns}_$idx" }) { rowIdx ->
                val rowItems = statRows[rowIdx]
                Row(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { card ->
                        AdminStatCard(
                            title = card.title,
                            count = card.count,
                            icon = card.icon,
                            tint = card.tint,
                            bg = card.bg,
                            modifier = Modifier.weight(1f),
                            onClick = { onJumpToFilter(card.filter) }
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Pending Approvals (${pendingAccounts.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxWidth()
                )
            }

            if (pendingAccounts.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.DoneAll,
                        title = "No pending approvals",
                        modifier = Modifier
                            .widthIn(max = 920.dp)
                            .fillMaxWidth()
                    )
                }
            } else {
                items(pendingAccounts.take(5), key = { "dash_pending_${it.userId}" }) { acc ->
                    val contactText = when {
                        Formatters.isCallablePhone(acc.phone) -> acc.phone.trim()
                        !acc.email.isNullOrBlank() -> acc.email
                        acc.shopName.isNotBlank() -> acc.shopName
                        else -> "No contact details"
                    }
                    Card(
                        modifier = Modifier
                            .widthIn(max = 920.dp)
                            .fillMaxWidth()
                            .clickable { onSelectAccount(acc) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = acc.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = contactText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Registered: ${Formatters.formatShortDate(acc.createdAt)}",
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Button(
                                onClick = { onQuickApprove(acc) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .height(42.dp)
                            ) {
                                Text("Approve")
                            }
                        }
                    }
                }
            }

            if (renewalAccounts.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Renewals / Expiring Soon (${renewalAccounts.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(max = 920.dp)
                            .fillMaxWidth()
                    )
                }
                items(renewalAccounts.take(5), key = { "dash_ren_${it.userId}" }) { acc ->
                    Card(
                        modifier = Modifier
                            .widthIn(max = 920.dp)
                            .fillMaxWidth()
                            .clickable { onSelectAccount(acc) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = acc.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "${acc.remainingDays} days left • Exp: ${Formatters.formatShortDate(acc.expiryDate)}",
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            StatusBadge(status = acc.subscriptionStatus)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminStatCard(
    title: String,
    count: Int,
    icon: ImageVector,
    tint: Color,
    bg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AdminAccountsListTab(
    strings: AppStrings,
    accounts: List<AdminAccountDto>,
    searchQuery: String,
    statusFilter: String,
    sortOption: AccountSortOption,
    onSearchChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onSortChange: (AccountSortOption) -> Unit,
    onSelectAccount: (AdminAccountDto) -> Unit,
    onApprove: (AdminAccountDto) -> Unit,
    onReject: (AdminAccountDto, String) -> Unit,
    onBlock: (AdminAccountDto, String) -> Unit,
    onUnblock: (AdminAccountDto) -> Unit,
    onRenew: (AdminAccountDto, String) -> Unit
) {
    var renewTarget by remember { mutableStateOf<AdminAccountDto?>(null) }
    var rejectTarget by remember { mutableStateOf<AdminAccountDto?>(null) }
    var blockTarget by remember { mutableStateOf<AdminAccountDto?>(null) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 920.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Total Users (${accounts.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = statusFilter.replace('_', ' '),
                        style = MaterialTheme.typography.labelMedium,
                        color = AdminBluePrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    label = { Text("Search Name, Phone, Email, Account ID") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("ALL", "PENDING", "ACTIVE", "REJECTED", "EXPIRED", "BLOCKED", "NEARING_EXPIRY").forEach { st ->
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { onFilterChange(st) },
                            label = { Text(st.replace('_', ' '), maxLines = 1) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Sort:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    AccountSortOption.entries.forEach { opt ->
                        FilterChip(
                            selected = sortOption == opt,
                            onClick = { onSortChange(opt) },
                            label = { Text(opt.labelEn, maxLines = 1) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (accounts.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Filled.PersonSearch,
                            title = "No matching accounts found",
                            modifier = Modifier
                                .widthIn(max = 920.dp)
                                .fillMaxWidth()
                        )
                    }
                } else {
                    items(accounts, key = { it.userId }) { acc ->
                        val status = acc.subscriptionStatus.lowercase()
                        val displayEmail = acc.email
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() && !it.endsWith("@hisabkhata.app", ignoreCase = true) }

                        Card(
                            modifier = Modifier
                                .widthIn(max = 920.dp)
                                .fillMaxWidth()
                                .clickable { onSelectAccount(acc) }
                                .testTag("admin_user_card_${acc.userId}"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = acc.fullName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (acc.shopName.isNotBlank()) {
                                            Text(
                                                text = acc.shopName,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (displayEmail != null) {
                                            Text(
                                                text = displayEmail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "ID: ${acc.userId.take(12)}... • Reg: ${Formatters.formatShortDate(acc.createdAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    StatusBadge(status = status)
                                }

                                // Clickable Phone Number + Dialer Call Button for Every User
                                AdminUserPhoneCallRow(
                                    phone = acc.phone,
                                    userId = acc.userId
                                )

                                // Synchronized Subscription Processing / Progress Bar Directly in Total Users
                                AdminSubscriptionProgressSection(
                                    account = acc,
                                    showExtendedDates = false
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onSelectAccount(acc) },
                                        modifier = Modifier.weight(1f).height(42.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) {
                                        Text(strings.details, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (status == "pending" || status == "rejected") {
                                        Button(
                                            onClick = { onApprove(acc) },
                                            modifier = Modifier.weight(1f).height(42.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text(strings.approve, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    if (status == "pending") {
                                        OutlinedButton(
                                            onClick = { rejectTarget = acc },
                                            modifier = Modifier.weight(1f).height(42.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text(strings.reject, color = DueRed, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    if (status == "active" || status == "expired") {
                                        Button(
                                            onClick = { renewTarget = acc },
                                            modifier = Modifier.weight(1f).height(42.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text("Renewal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    if (status == "blocked") {
                                        Button(
                                            onClick = { onUnblock(acc) },
                                            modifier = Modifier.weight(1f).height(42.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text(strings.unblock, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { blockTarget = acc },
                                            modifier = Modifier.weight(1f).height(42.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp)
                                        ) {
                                            Text(strings.block, color = DueRed, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renewTarget?.let { acc ->
        ConfirmRenewalDialog(
            accountName = acc.fullName,
            onConfirm = { notes ->
                onRenew(acc, notes)
                renewTarget = null
            },
            onDismiss = { renewTarget = null }
        )
    }

    rejectTarget?.let { acc ->
        ReasonInputDialog(
            title = "Reject Account",
            label = "Rejection reason",
            confirmLabel = strings.reject,
            onConfirm = { reason ->
                onReject(acc, reason)
                rejectTarget = null
            },
            onDismiss = { rejectTarget = null }
        )
    }

    blockTarget?.let { acc ->
        ReasonInputDialog(
            title = "Block Account",
            label = "Block reason (optional)",
            confirmLabel = strings.block,
            onConfirm = { reason ->
                onBlock(acc, reason)
                blockTarget = null
            },
            onDismiss = { blockTarget = null }
        )
    }
}
