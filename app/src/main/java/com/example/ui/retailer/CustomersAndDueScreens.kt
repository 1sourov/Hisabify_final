package com.example.ui.retailer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.CustomerEntity
import com.example.data.local.CustomerPaymentEntity
import com.example.data.local.SaleEntity
import com.example.data.local.SaleItemEntity
import com.example.ui.theme.*

@Composable
fun CustomersScreen(
    strings: AppStrings,
    customers: List<CustomerEntity>,
    onOpenCustomerDetail: (String) -> Unit,
    onOpenDueLedger: () -> Unit,
    onCreateCustomer: (name: String, phone: String, address: String, notes: String) -> Unit
) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var showDueOnly by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var customerLimit by remember(search, showDueOnly) { mutableIntStateOf(50) }

    val dueCustomersCount = remember(customers) { customers.count { it.totalDue > 0.0 } }
    val filtered = remember(customers, search, showDueOnly) {
        customers.filter { c ->
            (!showDueOnly || c.totalDue > 0.0) &&
                Formatters.matchesCustomerQuery(c.name, c.phone, search)
        }
    }
    val visibleCustomers = remember(filtered, customerLimit) { filtered.take(customerLimit) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("new_customer_btn")
            ) {
                Icon(Icons.Filled.PersonAdd, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.newCustomer, maxLines = 1)
            }
            OutlinedButton(
                onClick = onOpenDueLedger,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("open_due_ledger_btn")
            ) {
                Icon(Icons.Filled.RequestQuote, contentDescription = null, tint = DueRed)
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.dueLedger, maxLines = 1)
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("${strings.name} / ${strings.phoneNumber}") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (search.isNotEmpty()) {
                    IconButton(
                        onClick = { search = "" },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Filled.Clear, contentDescription = strings.cancel)
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("customer_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !showDueOnly,
                onClick = { showDueOnly = false },
                label = { Text("${strings.allLabel} (${customers.size})") },
                modifier = Modifier.testTag("customers_filter_all")
            )
            FilterChip(
                selected = showDueOnly,
                onClick = { showDueOnly = true },
                label = { Text("${strings.dueStatusDue} ($dueCustomersCount)") },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(DueRed)
                    )
                },
                modifier = Modifier.testTag("customers_filter_due")
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("customers_list"),
            contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item(key = "customers_empty", contentType = "empty_state") {
                    EmptyStateCard(
                        icon = Icons.Filled.People,
                        title = "কোনো কাস্টমার নেই"
                    )
                }
            } else {
                items(
                    items = visibleCustomers,
                    key = { it.id },
                    contentType = { "customer_card" }
                ) { c ->
                    val hasDue = c.totalDue > 0.0
                    val hasCallablePhone = Formatters.isCallablePhone(c.phone)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenCustomerDetail(c.id) }
                            .testTag("customer_card_${c.id}"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (hasDue) DueRed.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(if (hasDue) DueRed else CashGreen)
                                            .testTag("customer_due_indicator_${c.id}")
                                    )
                                    Text(
                                        text = c.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (c.phone.isNotBlank()) c.phone else strings.noPhoneNumber,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IconButton(
                                        onClick = { Formatters.openDialer(context, c.phone) },
                                        enabled = hasCallablePhone,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("customer_call_btn_${c.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Call,
                                            contentDescription = strings.callCustomerDesc,
                                            tint = if (hasCallablePhone) {
                                                AgroGreenPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (c.address.isNotBlank()) {
                                    Text(
                                        text = c.address,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (hasDue) DueRedBg else CashGreenBg,
                                    modifier = Modifier.testTag("customer_due_badge_${c.id}")
                                ) {
                                    Text(
                                        text = if (hasDue) strings.dueStatusDue else strings.dueStatusPaid,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hasDue) DueRed else CashGreen,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = Formatters.formatTaka(c.totalDue),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (hasDue) DueRed else CashGreen
                                )
                            }
                        }
                    }
                }
                if (filtered.size > visibleCustomers.size) {
                    item(key = "customers_load_more", contentType = "load_more") {
                        OutlinedButton(
                            onClick = { customerLimit += 50 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${strings.viewAll} (${filtered.size - visibleCustomers.size})")
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CustomerFormDialog(
            strings = strings,
            onDismiss = { showCreateDialog = false },
            onSave = { name, phone, address, notes ->
                onCreateCustomer(name, phone, address, notes)
                showCreateDialog = false
            }
        )
    }
}

@Composable
fun CustomerFormDialog(
    strings: AppStrings,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.newCustomer) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("${strings.name} *") },
                    singleLine = true,
                    modifier = Modifier.testTag("customer_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(strings.phoneNumber) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.testTag("customer_phone_input")
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(strings.address) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(strings.notes) }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, phone, address, notes) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_customer_btn")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDetailScreen(
    strings: AppStrings,
    customer: CustomerEntity,
    sales: List<SaleEntity>,
    payments: List<CustomerPaymentEntity>,
    itemsBySaleId: Map<String, List<SaleItemEntity>> = emptyMap(),
    onBack: () -> Unit,
    onOpenSaleDetail: (SaleEntity) -> Unit = {},
    onRecordPayment: (amount: Double, note: String) -> Unit
) {
    val context = LocalContext.current
    var showPayDialog by remember { mutableStateOf(false) }
    var paymentLimit by remember(customer.id) { mutableIntStateOf(30) }
    var salesLimit by remember(customer.id) { mutableIntStateOf(30) }
    val visiblePayments = remember(payments, paymentLimit) { payments.take(paymentLimit) }
    val visibleSales = remember(sales, salesLimit) { sales.take(salesLimit) }
    val hasDue = customer.totalDue > 0.0
    val hasCallablePhone = Formatters.isCallablePhone(customer.phone)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(customer.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        },
        floatingActionButton = {
            if (customer.totalDue > 0) {
                ExtendedFloatingActionButton(
                    onClick = { showPayDialog = true },
                    icon = { Icon(Icons.Filled.Payments, contentDescription = null) },
                    text = { Text(strings.payDue) }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "cust_summary_card", contentType = "customer_summary") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = customer.name,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (hasDue) DueRedBg else CashGreenBg,
                                modifier = Modifier.testTag("customer_detail_due_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (hasDue) DueRed else CashGreen)
                                    )
                                    Text(
                                        text = if (hasDue) strings.dueStatusDue else strings.dueStatusPaid,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hasDue) DueRed else CashGreen
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${strings.phoneNumber}: ${if (customer.phone.isNotBlank()) customer.phone else strings.noPhoneNumber}",
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { Formatters.openDialer(context, customer.phone) },
                                enabled = hasCallablePhone,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("customer_detail_call_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Call,
                                    contentDescription = strings.callCustomerDesc,
                                    tint = if (hasCallablePhone) {
                                        AgroGreenPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    }
                                )
                            }
                        }
                        if (customer.address.isNotBlank()) Text("${strings.address}: ${customer.address}")
                        if (customer.notes.isNotBlank()) Text("${strings.notes}: ${customer.notes}")
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(strings.totalPurchase, style = MaterialTheme.typography.labelMedium)
                                Text(Formatters.formatTaka(customer.totalPurchase), fontWeight = FontWeight.Bold)
                            }
                            Column {
                                Text(strings.totalPaid, style = MaterialTheme.typography.labelMedium, color = CashGreen)
                                Text(Formatters.formatTaka(customer.totalPaid), fontWeight = FontWeight.Bold, color = CashGreen)
                            }
                            Column {
                                Text(strings.totalDue, style = MaterialTheme.typography.labelMedium, color = DueRed)
                                Text(
                                    text = Formatters.formatTaka(customer.totalDue),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (hasDue) DueRed else CashGreen
                                )
                            }
                        }
                    }
                }
            }

            item(key = "payment_history_header", contentType = "section_header") {
                Text(strings.paymentHistory, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (payments.isEmpty()) {
                item(key = "payments_empty", contentType = "empty_state") {
                    Text(
                        text = "কোনো পেমেন্ট রেকর্ড নেই",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(
                    items = visiblePayments,
                    key = { "pay_${it.id}" },
                    contentType = { "payment_row" }
                ) { pay ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("${pay.paymentDate} • ${pay.paymentTime}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                if (pay.note.isNotBlank()) Text(pay.note, style = MaterialTheme.typography.labelMedium)
                            }
                            Text(Formatters.formatTaka(pay.amount), fontWeight = FontWeight.Bold, color = CashGreen)
                        }
                    }
                }
                if (payments.size > visiblePayments.size) {
                    item(key = "payments_load_more", contentType = "load_more") {
                        OutlinedButton(
                            onClick = { paymentLimit += 30 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${strings.viewAll} (${payments.size - visiblePayments.size})")
                        }
                    }
                }
            }

            item(key = "purchase_history_header", contentType = "section_header") {
                Text(strings.purchaseHistory, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (sales.isEmpty()) {
                item(key = "cust_sales_empty", contentType = "empty_state") {
                    Text(
                        text = "কোনো কেনাকাটার ইতিহাস নেই",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(
                    items = visibleSales,
                    key = { "cust_sale_${it.id}" },
                    contentType = { "sale_row" }
                ) { s ->
                    SaleTransactionRow(
                        sale = s,
                        items = itemsBySaleId[s.id].orEmpty(),
                        strings = strings,
                        onClick = { onOpenSaleDetail(s) }
                    )
                }
                if (sales.size > visibleSales.size) {
                    item(key = "cust_sales_load_more", contentType = "load_more") {
                        OutlinedButton(
                            onClick = { salesLimit += 30 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${strings.viewAll} (${sales.size - visibleSales.size})")
                        }
                    }
                }
            }
        }
    }

    if (showPayDialog) {
        PayDueDialog(
            strings = strings,
            customer = customer,
            onDismiss = { showPayDialog = false },
            onSubmit = { amount, note ->
                onRecordPayment(amount, note)
                showPayDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DueLedgerScreen(
    strings: AppStrings,
    customersWithDue: List<CustomerEntity>,
    onBack: () -> Unit,
    onOpenCustomerDetail: (String) -> Unit,
    onRecordPayment: (customerId: String, amount: Double, note: String) -> Unit
) {
    val context = LocalContext.current
    var payingCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var dueLimit by remember { mutableIntStateOf(50) }
    val totalDue = remember(customersWithDue) { customersWithDue.sumOf { it.totalDue } }
    val visibleDueCustomers = remember(customersWithDue, dueLimit) { customersWithDue.take(dueLimit) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.dueLedger) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "due_summary_kpi", contentType = "kpi_card") {
                SummaryKpiCard(
                    title = strings.totalCustomerDue,
                    value = Formatters.formatTaka(totalDue),
                    icon = Icons.Filled.RequestQuote,
                    accentColor = DueRed,
                    containerColor = DueRedBg
                )
            }
            if (customersWithDue.isEmpty()) {
                item(key = "due_empty", contentType = "empty_state") {
                    EmptyStateCard(
                        icon = Icons.Filled.CheckCircle,
                        title = "কোনো বাকি নেই"
                    )
                }
            } else {
                items(
                    items = visibleDueCustomers,
                    key = { it.id },
                    contentType = { "due_customer_card" }
                ) { c ->
                    val hasCallablePhone = Formatters.isCallablePhone(c.phone)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenCustomerDetail(c.id) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (c.phone.isNotBlank()) c.phone else strings.noPhoneNumber,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    IconButton(
                                        onClick = { Formatters.openDialer(context, c.phone) },
                                        enabled = hasCallablePhone,
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Call,
                                            contentDescription = strings.callCustomerDesc,
                                            tint = if (hasCallablePhone) {
                                                AgroGreenPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            },
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    "${strings.totalDue}: ${Formatters.formatTaka(c.totalDue)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = DueRed
                                )
                            }
                            Button(onClick = { payingCustomer = c }) {
                                Text(strings.payDue)
                            }
                        }
                    }
                }
                if (customersWithDue.size > visibleDueCustomers.size) {
                    item(key = "due_load_more", contentType = "load_more") {
                        OutlinedButton(
                            onClick = { dueLimit += 50 },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${strings.viewAll} (${customersWithDue.size - visibleDueCustomers.size})")
                        }
                    }
                }
            }
        }
    }

    payingCustomer?.let { c ->
        PayDueDialog(
            strings = strings,
            customer = c,
            onDismiss = { payingCustomer = null },
            onSubmit = { amount, note ->
                onRecordPayment(c.id, amount, note)
                payingCustomer = null
            }
        )
    }
}

@Composable
private fun PayDueDialog(
    strings: AppStrings,
    customer: CustomerEntity,
    onDismiss: () -> Unit,
    onSubmit: (Double, String) -> Unit
) {
    var amountText by remember { mutableStateOf(customer.totalDue.toString()) }
    var note by remember { mutableStateOf("") }
    val amtVal = amountText.toDoubleOrNull() ?: 0.0
    val remaining = kotlin.math.max(0.0, customer.totalDue - amtVal)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.payDue} • ${customer.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${strings.previousDue}: ${Formatters.formatTaka(customer.totalDue)}",
                    color = DueRed,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(strings.paidAmount) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("due_payment_amount_input")
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (remaining <= 0.0) CashGreenBg else PartialAmberBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(strings.remainingDue, style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = Formatters.formatTaka(remaining),
                            fontWeight = FontWeight.ExtraBold,
                            color = if (remaining <= 0.0) CashGreen else PartialAmber
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(strings.notes) },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (amtVal > 0.0) onSubmit(amtVal, note)
                },
                enabled = amtVal > 0.0,
                modifier = Modifier.testTag("confirm_due_payment_btn")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}
