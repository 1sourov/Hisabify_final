package com.example.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.ShopProductEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class SyncUiState {
    OFFLINE, SYNCING, SYNCED
}

enum class FeedbackType {
    SUCCESS, ERROR, WARNING
}

const val FEEDBACK_AUTO_DISMISS_MS = 2000L

/**
 * Functional purchase-price visibility toggle:
 * Hidden by default as "•••••• 👁️" and reveals real purchase price on tap.
 */
@Composable
fun PurchasePriceToggleRow(
    label: String,
    purchasePrice: Double,
    modifier: Modifier = Modifier,
    testTag: String = "purchase_price_eye_toggle"
) {
    var isVisible by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isVisible) Formatters.formatTaka(purchasePrice) else "••••••",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = { isVisible = !isVisible },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(testTag)
            ) {
                Icon(
                    imageVector = if (isVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (isVisible) "ক্রয় মূল্য লুকান" else "ক্রয় মূল্য দেখুন",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun SyncStatusChip(
    syncState: SyncUiState,
    pendingCount: Int,
    strings: AppStrings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bg, fg, icon, text) = when (syncState) {
        SyncUiState.OFFLINE -> Quad(DueRedBg, DueRed, Icons.Filled.CloudOff, "${strings.statusOffline}${if (pendingCount > 0) " ($pendingCount)" else ""}")
        SyncUiState.SYNCING -> Quad(PartialAmberBg, PartialAmber, Icons.Filled.Sync, "${strings.statusSyncing}${if (pendingCount > 0) " ($pendingCount)" else ""}")
        SyncUiState.SYNCED -> Quad(CashGreenBg, CashGreen, Icons.Filled.CloudDone, strings.statusSynced)
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag("sync_status_chip"),
        shape = RoundedCornerShape(50),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun SummaryKpiCard(
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    monthlyLabel: String? = null,
    monthlyValue: String? = null,
    onClick: (() -> Unit)? = null
) {
    Card(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
        ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!monthlyLabel.isNullOrBlank() && !monthlyValue.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = buildAnnotatedString {
                        append("$monthlyLabel: ")
                        withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Bold)) {
                            append(monthlyValue)
                        }
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun BigActionTile(
    title: String,
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = ""
) {
    Card(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = tint,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SubscriptionProgressCard(
    strings: AppStrings,
    status: String,
    startIso: String?,
    endIso: String?,
    modifier: Modifier = Modifier
) {
    val daysLeft = remember(endIso, status) {
        if (status.equals("EXPIRED", true) || status.equals("BLOCKED", true) || status.equals("REJECTED", true)) 0
        else Formatters.computeSubscriptionDaysRemaining(endIso)
    }
    val progress = remember(startIso, endIso, status) {
        if (status.equals("ACTIVE", true)) Formatters.computeSubscriptionProgress(startIso, endIso) else 0f
    }
    val percentInt = kotlin.math.round(progress * 100f).toInt()

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = strings.subscriptionTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${strings.annualFee} • $percentInt%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                StatusBadge(status = status)
            }
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(50)),
                color = if (daysLeft <= 15) DueRed else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${strings.startDate}: ${Formatters.formatShortDate(startIso)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$daysLeft ${strings.daysRemaining}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (daysLeft <= 15) DueRed else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${strings.endDate}: ${Formatters.formatShortDate(endIso)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun StatusBadge(status: String, strings: AppStrings? = null) {
    val (bg, fg) = when (status.uppercase()) {
        "ACTIVE", "CASH", "ACTIVATION", "RENEWAL", "UNBLOCKING" -> CashGreenBg to CashGreen
        "PENDING", "PARTIAL" -> PartialAmberBg to PartialAmber
        "BLOCKED", "EXPIRED", "REJECTED", "DUE", "REJECTION", "EXPIRATION", "BLOCKING" -> DueRedBg to DueRed
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg
    ) {
        Text(
            text = strings?.localizedStatus(status) ?: status.uppercase(),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fg
        )
    }
}

@Composable
fun VerificationBadge(isOfficiallyVerified: Boolean, strings: AppStrings) {
    val bg = if (isOfficiallyVerified) CashGreenBg else PartialAmberBg
    val fg = if (isOfficiallyVerified) CashGreen else PartialAmber
    val text = if (isOfficiallyVerified) strings.officiallyVerifiedDae else strings.manualNotVerifiedWarning
    Surface(
        shape = RoundedCornerShape(50),
        color = bg
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StockStatusBadge(quantity: Double, minStock: Double, strings: AppStrings) {
    val status = Formatters.computeStockStatus(quantity, minStock)
    val (bg, fg, label) = when (status) {
        Formatters.StockStatus.IN_STOCK -> Triple(CashGreenBg, CashGreen, strings.inStock)
        Formatters.StockStatus.LOW_STOCK -> Triple(LowStockBg, LowStockOrange, strings.lowStockAlert)
        Formatters.StockStatus.OUT_OF_STOCK -> Triple(DueRedBg, DueRed, strings.outOfStock)
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FeedbackBanner(
    message: String?,
    isError: Boolean = false,
    type: FeedbackType = if (isError) FeedbackType.ERROR else FeedbackType.SUCCESS,
    notificationKey: Any? = message,
    autoDismissMillis: Long = FEEDBACK_AUTO_DISMISS_MS,
    onDismiss: () -> Unit
) {
    val resolvedType = if (type == FeedbackType.SUCCESS && isError) FeedbackType.ERROR else type
    val hasMessage = !message.isNullOrBlank()
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    var lastVisibleMessage by remember { mutableStateOf("") }
    var lastVisibleType by remember { mutableStateOf(resolvedType) }
    if (hasMessage) {
        lastVisibleMessage = message.orEmpty()
        lastVisibleType = resolvedType
    }

    LaunchedEffect(notificationKey, message, resolvedType) {
        if (hasMessage && autoDismissMillis > 0L) {
            delay(autoDismissMillis)
            currentOnDismiss()
        }
    }

    val (bgColor, accentColor, icon) = when (lastVisibleType) {
        FeedbackType.SUCCESS -> Triple(CashGreenBg, CashGreen, Icons.Filled.CheckCircle)
        FeedbackType.ERROR -> Triple(DueRedBg, DueRed, Icons.Filled.Error)
        FeedbackType.WARNING -> Triple(LowStockBg, LowStockOrange, Icons.Filled.WarningAmber)
    }

    AnimatedVisibility(
        visible = hasMessage,
        enter = fadeIn(animationSpec = tween(durationMillis = 200)) +
            expandVertically(expandFrom = Alignment.Top, animationSpec = tween(durationMillis = 200)),
        exit = fadeOut(animationSpec = tween(durationMillis = 220)) +
            shrinkVertically(shrinkTowards = Alignment.Top, animationSpec = tween(durationMillis = 220))
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clickable(onClick = onDismiss)
                .testTag("feedback_banner"),
            shape = RoundedCornerShape(12.dp),
            color = bgColor,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f)),
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = lastVisibleMessage,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor
                )
            }
        }
    }
}

private object LocalFileExistenceCache {
    private val cache = ConcurrentHashMap<String, Boolean>()

    fun peek(path: String): Boolean? = cache[path]

    suspend fun check(path: String): Boolean {
        if (path.isBlank()) return false
        cache[path]?.let { return it }
        val exists = withContext(Dispatchers.IO) {
            runCatching { File(path).exists() }.getOrDefault(false)
        }
        if (cache.size > 500) {
            cache.clear()
        }
        cache[path] = exists
        return exists
    }
}

@Composable
fun ProductPhotoView(
    photoLocalPath: String,
    photoUrl: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    placeholderIconSize: Dp = 26.dp,
    targetSizePx: Int = 192
) {
    val context = LocalContext.current
    val localExists by produceState(
        initialValue = if (photoLocalPath.isNotBlank()) LocalFileExistenceCache.peek(photoLocalPath) == true else false,
        key1 = photoLocalPath
    ) {
        value = LocalFileExistenceCache.check(photoLocalPath)
    }

    val model: Any? = remember(photoLocalPath, photoUrl, localExists) {
        when {
            photoLocalPath.isNotBlank() && localExists -> File(photoLocalPath)
            photoUrl.isNotBlank() -> photoUrl
            else -> null
        }
    }

    Surface(
        modifier = modifier.clip(RoundedCornerShape(cornerRadius)),
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        if (model != null) {
            val request = remember(model, context, targetSizePx) {
                ImageRequest.Builder(context)
                    .data(model)
                    .size(targetSizePx)
                    .scale(Scale.FILL)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Inventory2,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(placeholderIconSize)
                )
            }
        }
    }
}

@Composable
fun ProductPhotoPickerCard(
    strings: AppStrings,
    photoLocalPath: String,
    photoUrl: String,
    onTakePhoto: () -> Unit = {},
    onPickFromGallery: () -> Unit,
    onRemovePhoto: () -> Unit,
    showCameraButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    val localExists by produceState(
        initialValue = if (photoLocalPath.isNotBlank()) LocalFileExistenceCache.peek(photoLocalPath) == true else false,
        key1 = photoLocalPath
    ) {
        value = LocalFileExistenceCache.check(photoLocalPath)
    }
    val hasPhoto = remember(photoLocalPath, photoUrl, localExists) {
        (photoLocalPath.isNotBlank() && localExists) || photoUrl.isNotBlank()
    }
    val previewClickAction = if (showCameraButton) onTakePhoto else onPickFromGallery

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasPhoto) {
                Box {
                    ProductPhotoView(
                        photoLocalPath = photoLocalPath,
                        photoUrl = photoUrl,
                        contentDescription = if (showCameraButton) strings.productPhotoOptional else strings.productImageLabel,
                        modifier = Modifier
                            .size(64.dp)
                            .clickable(onClick = previewClickAction)
                    )
                }
            } else {
                Surface(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = previewClickAction),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (showCameraButton) Icons.Filled.CameraAlt else Icons.Filled.Image,
                            contentDescription = if (showCameraButton) strings.productPhotoOptional else strings.productImageLabel,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (showCameraButton) strings.productPhotoOptional else "${strings.productImageLabel} (${strings.optionalLabel})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (hasPhoto) {
                        IconButton(
                            onClick = onRemovePhoto,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("remove_product_photo_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = strings.removePhoto,
                                tint = DueRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showCameraButton) {
                        FilledTonalButton(
                            onClick = onTakePhoto,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("take_product_photo_btn")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (hasPhoto) strings.retakePhoto else strings.takeProductPhoto,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onPickFromGallery,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("pick_product_gallery_btn")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = strings.chooseFromGallery,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onPickFromGallery,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .testTag("pick_product_gallery_btn")
                        ) {
                            Icon(Icons.Filled.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = strings.uploadProductImage,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedCameraSearchModalSheet(
    strings: AppStrings,
    onDismiss: () -> Unit,
    onSearchByPhoto: () -> Unit,
    onSearchByQrCode: () -> Unit,
    onSearchByBarcode: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = strings.searchMethodTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            CameraSearchOptionRow(
                icon = Icons.Filled.PhotoCamera,
                label = strings.searchByPhoto,
                accentColor = AgroGreenPrimary,
                testTag = "search_opt_photo",
                onClick = {
                    onDismiss()
                    onSearchByPhoto()
                }
            )
            CameraSearchOptionRow(
                icon = Icons.Filled.QrCodeScanner,
                label = strings.searchByQrCode,
                accentColor = MaterialTheme.colorScheme.primary,
                testTag = "search_opt_qr",
                onClick = {
                    onDismiss()
                    onSearchByQrCode()
                }
            )
            CameraSearchOptionRow(
                icon = Icons.Filled.ViewWeek,
                label = strings.searchByBarcode,
                accentColor = MaterialTheme.colorScheme.secondary,
                testTag = "search_opt_barcode",
                onClick = {
                    onDismiss()
                    onSearchByBarcode()
                }
            )
        }
    }
}

@Composable
private fun CameraSearchOptionRow(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun ProductSearchResultDetailCard(
    strings: AppStrings,
    product: ShopProductEntity,
    confidence: Double? = null,
    primaryActionLabel: String = strings.sellNow,
    primaryActionIcon: ImageVector = Icons.Filled.ShoppingCart,
    onPrimaryAction: () -> Unit,
    onOpenDetails: (() -> Unit)? = null,
    onRetake: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val displayName = product.productName.ifBlank { strings.unnamedPhotoProduct }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, AgroGreenPrimary)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                ProductPhotoView(
                    photoLocalPath = product.photoLocalPath,
                    photoUrl = product.photoUrl,
                    contentDescription = displayName,
                    modifier = Modifier.size(92.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (confidence != null) {
                        val pct = kotlin.math.round(confidence * 100).toInt().coerceIn(1, 100)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = CashGreenBg
                        ) {
                            Text(
                                text = "${strings.productResultTitle} ($pct%)",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = CashGreen
                            )
                        }
                    }
                    if (product.companyName.isNotBlank() || product.brand.isNotBlank()) {
                        Text(
                            text = listOfNotNull(
                                product.companyName.takeIf { it.isNotBlank() },
                                product.brand.takeIf { it.isNotBlank() && !it.equals(product.companyName, true) }
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelLarge,
                            color = AgroGreenPrimary
                        )
                    }
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (product.packageSize.isNotBlank()) {
                        Text(
                            text = "${strings.packageSize}: ${product.packageSize}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StockStatusBadge(product.quantity, product.minStock, strings)
                        if (product.isOfficiallyVerified) {
                            VerificationBadge(true, strings)
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(strings.currentStock, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = Formatters.formatQuantity(product.quantity, product.unit),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(strings.sellingPrice, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = Formatters.formatTaka(product.sellingPrice),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = AgroGreenPrimary
                    )
                }
            }

            if (product.dateReceived.isNotBlank()) {
                Text(
                    text = "${strings.entryDate}: ${product.dateReceived}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val extraMeta = listOfNotNull(
                product.category.takeIf { it.isNotBlank() },
                product.activeIngredient.takeIf { it.isNotBlank() },
                product.registrationNumber.takeIf { it.isNotBlank() }?.let { "AP: $it" },
                product.qrCode.takeIf { it.isNotBlank() }?.let { "${strings.qrCode}: $it" },
                product.barcode.takeIf { it.isNotBlank() }?.let { "${strings.barcode}: $it" }
            )
            if (extraMeta.isNotEmpty()) {
                Text(
                    text = extraMeta.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            PurchasePriceToggleRow(
                label = strings.purchasePrice,
                purchasePrice = product.purchasePrice,
                testTag = "photo_match_purchase_eye"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPrimaryAction,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("photo_match_primary_btn")
                ) {
                    Icon(primaryActionIcon, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(primaryActionLabel, maxLines = 1, fontWeight = FontWeight.Bold)
                }
                if (onOpenDetails != null) {
                    OutlinedButton(
                        onClick = onOpenDetails,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("photo_match_details_btn")
                    ) {
                        Text(strings.details, maxLines = 1)
                    }
                }
            }

            if (onRetake != null) {
                TextButton(
                    onClick = onRetake,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.retakePhoto)
                }
            }
        }
    }
}
