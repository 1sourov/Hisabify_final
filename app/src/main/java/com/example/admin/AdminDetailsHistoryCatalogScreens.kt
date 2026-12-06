package com.example.admin

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppLanguage
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.MasterCompanyEntity
import com.example.data.local.MasterProductEntity
import com.example.data.remote.AdminAccountDto
import com.example.data.remote.SubscriptionHistoryDto
import com.example.ui.theme.*

data class AdminAccountProgressUi(
    val statusKey: String,
    val progressFraction: Float,
    val percentInt: Int,
    val remainingDays: Int,
    val statusLabel: String,
    val barColorKey: String
)

fun computeAdminAccountProgress(account: AdminAccountDto): AdminAccountProgressUi {
    val status = account.subscriptionStatus.lowercase().trim().ifBlank { "pending" }
    val rawFraction = if (status == "active") {
        (account.progressPercent.toFloat() / 100f).coerceIn(0f, 1f)
    } else {
        0f
    }
    val pct = kotlin.math.round(rawFraction * 100f).toInt().coerceIn(0, 100)
    val days = if (status == "active") account.remainingDays.coerceAtLeast(0) else 0
    val statusLabel = when {
        status == "active" && days <= 15 -> "Active • Expiring Soon"
        status == "active" && days <= 30 -> "Active • Nearing Expiry"
        status == "active" -> "Active"
        status == "pending" -> "Pending Approval"
        status == "expired" -> "Expired"
        status == "rejected" -> "Rejected"
        status == "blocked" -> "Blocked"
        else -> status.replaceFirstChar { it.uppercase() }
    }
    val colorKey = when {
        status == "expired" || status == "rejected" || status == "blocked" -> "critical"
        status == "active" && days <= 15 -> "critical"
        status == "pending" || (status == "active" && days <= 30) -> "warning"
        else -> "active"
    }
    return AdminAccountProgressUi(
        statusKey = status,
        progressFraction = rawFraction,
        percentInt = pct,
        remainingDays = days,
        statusLabel = statusLabel,
        barColorKey = colorKey
    )
}

@Composable
fun AdminUserPhoneCallRow(
    phone: String,
    userId: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val trimmedPhone = phone.trim()
    val isEmailFallback = trimmedPhone.contains("@")
    val isCallable = Formatters.isCallablePhone(trimmedPhone)
    val displayPhone = when {
        isCallable -> trimmedPhone
        trimmedPhone.isNotEmpty() && !isEmailFallback -> "$trimmedPhone (Invalid)"
        else -> "No phone number"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isCallable) AdminBluePrimary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = isCallable) { Formatters.openDialer(context, trimmedPhone) }
                    .padding(vertical = 4.dp, horizontal = 2.dp)
                    .testTag("admin_user_phone_$userId"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Phone,
                    contentDescription = null,
                    tint = if (isCallable) AdminBluePrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = displayPhone,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCallable) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isCallable) AdminBluePrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = if (isCallable) TextDecoration.Underline else TextDecoration.None,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isCallable) {
                        Text(
                            text = "Dialer unavailable",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }
                }
            }

            FilledTonalIconButton(
                onClick = { Formatters.openDialer(context, trimmedPhone) },
                enabled = isCallable,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = CashGreenBg,
                    contentColor = CashGreen,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("admin_call_user_btn_$userId")
            ) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = if (isCallable) "Call $displayPhone" else "No valid phone number",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun AdminSubscriptionProgressSection(
    account: AdminAccountDto,
    showExtendedDates: Boolean = false,
    modifier: Modifier = Modifier
) {
    val progressState = remember(account.subscriptionStatus, account.progressPercent, account.remainingDays) {
        computeAdminAccountProgress(account)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progressState.progressFraction,
        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
        label = "admin_progress_${account.userId}"
    )

    val (barColor, trackColor, labelColor) = when (progressState.barColorKey) {
        "critical" -> Triple(DueRed, DueRedBg, DueRed)
        "warning" -> Triple(PartialAmber, PartialAmberBg, PartialAmber)
        else -> Triple(AdminBluePrimary, AdminBlueContainer, AdminBluePrimary)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Subscription Progress",
                        style = if (showExtendedDates) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = progressState.statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (showExtendedDates) {
                        "${progressState.percentInt}% • ${progressState.remainingDays} days remaining"
                    } else {
                        "${progressState.percentInt}% • ${progressState.remainingDays}d left"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = labelColor,
                    modifier = Modifier.testTag("admin_user_progress_text_${account.userId}")
                )
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (showExtendedDates) 10.dp else 8.dp)
                    .clip(RoundedCornerShape(50))
                    .testTag("admin_user_progress_bar_${account.userId}"),
                color = barColor,
                trackColor = trackColor
            )

            if (!account.startDate.isNullOrBlank() || !account.expiryDate.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Start: ${Formatters.formatShortDate(account.startDate)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Exp: ${Formatters.formatShortDate(account.expiryDate)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "Plan: ৳${account.amount.toInt()} / ${account.durationDays} days",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (showExtendedDates) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Text("Plan: ৳${account.amount.toInt()} / ${account.durationDays} Days")
                Text("Last Renewal Date: ${Formatters.formatShortDate(account.lastRenewalDate ?: account.startDate)}")
                Text("Next Expiry Date: ${Formatters.formatShortDate(account.expiryDate)}")
            }
        }
    }
}

@Composable
fun AdminAccountDetailScreen(
    strings: AppStrings,
    account: AdminAccountDto,
    accountHistory: List<SubscriptionHistoryDto>,
    isBusy: Boolean,
    onBack: () -> Unit,
    onApprove: () -> Unit,
    onReject: (String) -> Unit,
    onBlock: (String) -> Unit,
    onUnblock: () -> Unit,
    onRenew: (String) -> Unit,
    onExpire: () -> Unit
) {
    BackHandler(onBack = onBack)

    var showRenewDialog by remember { mutableStateOf(false) }
    var showRejectDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }

    val status = account.subscriptionStatus.lowercase()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TextButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.accounts)
            }
        }

        // Full User & Account Details Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(account.fullName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        StatusBadge(status = status)
                    }
                    if (account.shopName.isNotBlank()) Text("Shop: ${account.shopName}", fontWeight = FontWeight.SemiBold)
                    Text("Account ID: ${account.userId}", style = MaterialTheme.typography.bodySmall)
                    if (!account.email.isNullOrBlank()) {
                        Text("Email: ${account.email}")
                    }
                    AdminUserPhoneCallRow(phone = account.phone, userId = "detail_${account.userId}")
                    Text("Registration Date: ${Formatters.formatShortDate(account.createdAt)}")
                    Text("Account Status: ${account.accountStatus}")
                    Text("Subscription Status: ${account.subscriptionStatus}")
                    if (account.notes.isNotBlank()) {
                        Text("Notes: ${account.notes}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Subscription & Dynamic Progress Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Box(modifier = Modifier.padding(12.dp)) {
                    AdminSubscriptionProgressSection(
                        account = account,
                        showExtendedDates = true
                    )
                }
            }
        }

        // Subscription Management Actions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (status == "pending" || status == "rejected") {
                        Button(
                            onClick = onApprove,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) {
                            Text("Approve / Activate")
                        }
                    }
                    if (status == "pending") {
                        OutlinedButton(
                            onClick = { showRejectDialog = true },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) {
                            Text(strings.reject, color = DueRed)
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showRenewDialog = true },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(50.dp)
                    ) {
                        Icon(Icons.Filled.Autorenew, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Renewal (1 Year)")
                    }
                    if (status == "blocked") {
                        Button(
                            onClick = onUnblock,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) {
                            Text(strings.unblock)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { showBlockDialog = true },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).height(50.dp)
                        ) {
                            Text(strings.block, color = DueRed)
                        }
                    }
                }

                if (status == "active") {
                    OutlinedButton(
                        onClick = onExpire,
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(strings.expireAccount)
                    }
                }
            }
        }

        // User's Renewal & Action History
        item {
            Text(
                text = "Renewal & Subscription History (${accountHistory.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        if (accountHistory.isEmpty()) {
            item {
                EmptyStateCard(icon = Icons.Filled.History, title = "No subscription history yet")
            }
        } else {
            items(accountHistory, key = { it.id }) { h ->
                HistoryRecordCard(record = h, userLabel = account.fullName)
            }
        }
    }

    if (showRenewDialog) {
        ConfirmRenewalDialog(
            accountName = account.fullName,
            onConfirm = { notes ->
                onRenew(notes)
                showRenewDialog = false
            },
            onDismiss = { showRenewDialog = false }
        )
    }

    if (showRejectDialog) {
        ReasonInputDialog(
            title = "Reject Account",
            label = "Rejection reason",
            confirmLabel = strings.reject,
            onConfirm = { reason ->
                onReject(reason)
                showRejectDialog = false
            },
            onDismiss = { showRejectDialog = false }
        )
    }

    if (showBlockDialog) {
        ReasonInputDialog(
            title = "Block Account",
            label = "Block reason (optional)",
            confirmLabel = strings.block,
            onConfirm = { reason ->
                onBlock(reason)
                showBlockDialog = false
            },
            onDismiss = { showBlockDialog = false }
        )
    }
}

@Composable
fun ConfirmRenewalDialog(
    accountName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var notes by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Subscription Renewal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Renew this subscription for another 1 year for ৳1,000?")
                Text("Account: $accountName", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(notes) }) {
                Text("Confirm Renewal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ReasonInputDialog(
    title: String,
    label: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text(label) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(reason) }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AdminHistoryTab(
    history: List<SubscriptionHistoryDto>,
    accountsById: Map<String, AdminAccountDto>,
    filter: String,
    onFilterChange: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("ALL", "activation", "renewal", "rejection", "expiration", "blocking", "unblocking").forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { onFilterChange(f) },
                    label = { Text(f.uppercase(), maxLines = 1) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (history.isEmpty()) {
                item {
                    EmptyStateCard(icon = Icons.Filled.History, title = "No subscription history records")
                }
            } else {
                items(history, key = { it.id }) { record ->
                    val acc = accountsById[record.userId]
                    val label = acc?.let { "${it.fullName} (${it.email ?: it.phone})" } ?: record.userId
                    HistoryRecordCard(record = record, userLabel = label)
                }
            }
        }
    }
}

@Composable
fun HistoryRecordCard(
    record: SubscriptionHistoryDto,
    userLabel: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(userLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                StatusBadge(status = record.actionType)
            }
            if (record.amount > 0 || record.durationDays > 0) {
                Text("Amount: ৳${record.amount.toInt()} • Duration: ${record.durationDays} days", style = MaterialTheme.typography.bodyMedium, color = AdminBluePrimary)
            }
            if (!record.startDate.isNullOrBlank() || !record.expiryDate.isNullOrBlank()) {
                Text("Period: ${Formatters.formatShortDate(record.startDate)} → ${Formatters.formatShortDate(record.expiryDate)}", style = MaterialTheme.typography.labelMedium)
            }
            Text("Recorded: ${Formatters.formatShortDate(record.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (record.notes.isNotBlank()) {
                Text(record.notes, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun AdminSettingsAndCatalogTab(
    viewModel: AdminPanelViewModel,
    strings: AppStrings
) {
    val language by viewModel.language.collectAsStateWithLifecycle()
    val companies by viewModel.masterCompanies.collectAsStateWithLifecycle()
    val products by viewModel.masterProducts.collectAsStateWithLifecycle()

    var companyName by remember { mutableStateOf("") }
    var showProductForm by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<MasterProductEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.settings, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = language == lang,
                        onClick = { viewModel.setLanguage(lang) },
                        label = { Text(lang.displayName) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = { viewModel.refreshAll(silent = false) }, modifier = Modifier.fillMaxWidth()) {
                Text(strings.syncNow)
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = { viewModel.signOut() },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_settings_logout_btn")
            ) {
                Icon(Icons.Filled.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.logout)
            }
        }

        item {
            HorizontalDivider()
            Spacer(modifier = Modifier.height(6.dp))
            Text("${strings.masterDatabase} (${companies.size} Companies • ${products.size} Products)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        item {
            Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.addCompany, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = companyName, onValueChange = { companyName = it }, label = { Text(strings.company) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            if (companyName.isNotBlank()) {
                                viewModel.saveMasterCompany(companyName, null, true)
                                companyName = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(strings.save) }
                }
            }
        }

        items(companies, key = { "adm_co_${it.id}" }) { c: MasterCompanyEntity ->
            Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(c.name, fontWeight = FontWeight.Bold)
                    Switch(checked = c.isActive, onCheckedChange = { active -> viewModel.saveMasterCompany(c.name, c.id, active) })
                }
            }
        }

        item {
            Button(
                onClick = {
                    editingProduct = null
                    showProductForm = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.addMasterProduct)
            }
        }

        items(products, key = { "adm_mp_${it.id}" }) { mp ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable {
                    editingProduct = mp
                    showProductForm = true
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${mp.productName} (${mp.packageSize})", fontWeight = FontWeight.Bold)
                        Text(mp.companyName, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = mp.isActive,
                        onCheckedChange = { active ->
                            viewModel.saveMasterProduct(
                                mp.id, mp.companyName, mp.brand, mp.productName, mp.category,
                                mp.activeIngredient, mp.packageSize, mp.unit, mp.barcode, mp.qrCode, mp.productCode, active
                            )
                        }
                    )
                }
            }
        }
    }

    if (showProductForm) {
        val ep = editingProduct
        var comp by remember(ep) { mutableStateOf(ep?.companyName ?: companies.firstOrNull()?.name.orEmpty()) }
        var brand by remember(ep) { mutableStateOf(ep?.brand.orEmpty()) }
        var name by remember(ep) { mutableStateOf(ep?.productName.orEmpty()) }
        var cat by remember(ep) { mutableStateOf(ep?.category.orEmpty()) }
        var ing by remember(ep) { mutableStateOf(ep?.activeIngredient.orEmpty()) }
        var pkg by remember(ep) { mutableStateOf(ep?.packageSize.orEmpty()) }
        var unit by remember(ep) { mutableStateOf(ep?.unit ?: "bottle") }
        var bar by remember(ep) { mutableStateOf(ep?.barcode.orEmpty()) }
        var qr by remember(ep) { mutableStateOf(ep?.qrCode.orEmpty()) }
        var code by remember(ep) { mutableStateOf(ep?.productCode.orEmpty()) }

        AlertDialog(
            onDismissRequest = { showProductForm = false },
            title = { Text(if (ep == null) strings.addMasterProduct else strings.edit) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = comp, onValueChange = { comp = it }, label = { Text("${strings.company} *") }, singleLine = true)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("${strings.productName} *") }, singleLine = true)
                    OutlinedTextField(value = brand, onValueChange = { brand = it }, label = { Text(strings.brand) }, singleLine = true)
                    OutlinedTextField(value = cat, onValueChange = { cat = it }, label = { Text(strings.category) }, singleLine = true)
                    OutlinedTextField(value = ing, onValueChange = { ing = it }, label = { Text(strings.activeIngredient) }, singleLine = true)
                    OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text(strings.packageSize) }, singleLine = true)
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text(strings.unit) }, singleLine = true)
                    OutlinedTextField(value = bar, onValueChange = { bar = it }, label = { Text(strings.barcode) }, singleLine = true)
                    OutlinedTextField(value = qr, onValueChange = { qr = it }, label = { Text(strings.qrCode) }, singleLine = true)
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text(strings.productCode) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveMasterProduct(ep?.id, comp, brand, name, cat, ing, pkg, unit, bar, qr, code, ep?.isActive ?: true)
                    showProductForm = false
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showProductForm = false }) { Text(strings.cancel) } }
        )
    }
}
