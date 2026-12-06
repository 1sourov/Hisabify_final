package com.example.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.AppStrings
import com.example.core.Formatters
import com.example.data.local.DaePesticideProductEntity
import com.example.data.local.MasterProductEntity
import com.example.data.local.ShopProductEntity
import com.example.ui.theme.AgroGreenContainer
import com.example.ui.theme.AgroGreenPrimary
import com.example.ui.theme.CashGreen
import com.example.ui.theme.DueRed
import com.example.ui.theme.ProductPhotoView
import com.example.ui.theme.PurchasePriceToggleRow
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class ScannerMode {
    SALE,
    PRICE_CHECK,
    SEARCH_QR_CODE,
    SEARCH_BARCODE,
    CAPTURE_BARCODE
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScannerScreen(
    mode: ScannerMode,
    strings: AppStrings,
    shopProducts: List<ShopProductEntity>,
    masterProducts: List<MasterProductEntity>,
    daeProducts: List<DaePesticideProductEntity> = emptyList(),
    scopedCompanyName: String? = null,
    source: String = "GENERAL",
    onBack: () -> Unit,
    onConfirmShopProduct: (ShopProductEntity) -> Unit,
    onConfirmMasterProduct: (MasterProductEntity) -> Unit,
    onConfirmDaeProduct: (DaePesticideProductEntity, detectedPkgSize: String, detectedBarcode: String) -> Unit = { _, _, _ -> },
    onEditMatchedProduct: (company: String, productName: String, brand: String, category: String, activeIngredient: String, pkgSize: String, unit: String, barcode: String, qrCode: String, productCode: String) -> Unit,
    onCodeCaptured: (String) -> Unit = {},
    onRemoteLookupCode: (suspend (code: String, isQr: Boolean, shopInventoryOnly: Boolean) -> ScanMatchResult?)? = null,
    onSelectForStock: (ShopProductEntity) -> Unit = {},
    onOpenProductDetail: (String) -> Unit = {},
    onFallbackSearchProduct: () -> Unit,
    onFallbackSelectCompany: () -> Unit,
    onFallbackManualEntry: (prefillBarcode: String, prefillPkgSize: String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val scope = rememberCoroutineScope()
    var isPaused by remember { mutableStateOf(false) }
    var isSearchingDb by remember { mutableStateOf(false) }
    var matchResult by remember { mutableStateOf<ScanMatchResult?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val latestShopProducts by rememberUpdatedState(shopProducts)
    val latestMasterProducts by rememberUpdatedState(masterProducts)
    val latestDaeProducts by rememberUpdatedState(daeProducts)
    val latestScopedCompany by rememberUpdatedState(scopedCompanyName)
    val latestPaused by rememberUpdatedState(isPaused)
    val latestOnRemoteLookup by rememberUpdatedState(onRemoteLookupCode)

    var hasCapturedCode by remember { mutableStateOf(false) }

    val isQrFocusedMode = mode == ScannerMode.SEARCH_QR_CODE
    val isBarcodeFocusedMode = mode == ScannerMode.SEARCH_BARCODE
    val isCaptureBarcodeMode = mode == ScannerMode.CAPTURE_BARCODE
    val isSaleAction = mode == ScannerMode.SALE || source == "SALE"
    val isStockEntryAction = source == "STOCK_ENTRY"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (mode) {
                            ScannerMode.SALE -> strings.scanProductForSale
                            ScannerMode.PRICE_CHECK -> strings.navPriceCheck
                            ScannerMode.SEARCH_QR_CODE -> strings.qrScannerTitle
                            ScannerMode.SEARCH_BARCODE, ScannerMode.CAPTURE_BARCODE -> strings.barcodeScannerTitle
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!hasCameraPermission) {
                // Permission Denied / Prompt Fallback (Never crashes)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = strings.cameraPermissionNeeded,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = strings.cameraPermissionNeeded,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("grant_camera_permission_btn")
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.grantCameraPermission)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            if (isCaptureBarcodeMode) {
                                onBack()
                            } else if (isSaleAction || isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) {
                                onFallbackSearchProduct()
                            } else {
                                onFallbackManualEntry("", "")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(
                            if (isCaptureBarcodeMode) Icons.Filled.Edit else if (isSaleAction || isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) Icons.Filled.Search else Icons.Filled.Edit,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (isCaptureBarcodeMode) strings.manualBarcodeEntryLabel else if (isSaleAction || isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) strings.searchManually else strings.manualEntry
                        )
                    }
                }
            } else {
                // Real CameraX Preview + Throttled ML Kit Analyzer
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color.Black)
                ) {
                    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
                    val barcodeClient = remember { BarcodeScanning.getClient() }
                    val textClient = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
                    val lastProcessedMs = remember { AtomicLong(0L) }

                    DisposableEffect(Unit) {
                        onDispose {
                            runCatching { cameraExecutor.shutdown() }
                            runCatching { barcodeClient.close() }
                            runCatching { textClient.close() }
                        }
                    }

                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val providerFuture = ProcessCameraProvider.getInstance(ctx)
                            providerFuture.addListener({
                                runCatching {
                                    val cameraProvider = providerFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .setTargetResolution(Size(1280, 720))
                                        .build()

                                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                        val now = System.currentTimeMillis()
                                        if (latestPaused || now - lastProcessedMs.get() < 550L) {
                                            imageProxy.close()
                                            return@setAnalyzer
                                        }
                                        val mediaImage = imageProxy.image
                                        if (mediaImage == null) {
                                            imageProxy.close()
                                            return@setAnalyzer
                                        }
                                        lastProcessedMs.set(now)
                                        val inputImage = InputImage.fromMediaImage(
                                            mediaImage,
                                            imageProxy.imageInfo.rotationDegrees
                                        )

                                        barcodeClient.process(inputImage)
                                            .addOnSuccessListener { barcodes ->
                                                val barList = barcodes.filter { it.format != Barcode.FORMAT_QR_CODE }
                                                    .mapNotNull { it.rawValue?.trim() }
                                                    .filter { it.isNotEmpty() }
                                                val qrList = barcodes.filter { it.format == Barcode.FORMAT_QR_CODE }
                                                    .mapNotNull { it.rawValue?.trim() }
                                                    .filter { it.isNotEmpty() }

                                                if (isCaptureBarcodeMode) {
                                                    val code = barList.firstOrNull() ?: qrList.firstOrNull()
                                                    if (!code.isNullOrBlank() && !hasCapturedCode) {
                                                        hasCapturedCode = true
                                                        isPaused = true
                                                        onCodeCaptured(code)
                                                    }
                                                    imageProxy.close()
                                                    return@addOnSuccessListener
                                                }

                                                if (isQrFocusedMode || isBarcodeFocusedMode) {
                                                    val code = if (isQrFocusedMode) qrList.firstOrNull() else barList.firstOrNull()
                                                    if (!code.isNullOrBlank()) {
                                                        isPaused = true
                                                        val extraction = ScanExtraction(
                                                            barcodes = if (isBarcodeFocusedMode) listOf(code) else emptyList(),
                                                            qrCodes = if (isQrFocusedMode) listOf(code) else emptyList()
                                                        )
                                                        val localRes = ProductScannerEngine.matchExtraction(
                                                            extraction = extraction,
                                                            shopProducts = latestShopProducts,
                                                            masterProducts = latestMasterProducts,
                                                            preferShopInventory = true,
                                                            daeProducts = latestDaeProducts,
                                                            scopedCompanyName = latestScopedCompany,
                                                            shopInventoryOnly = true,
                                                            codeFilter = if (isQrFocusedMode) CodeScanFilter.QR_ONLY else CodeScanFilter.BARCODE_ONLY
                                                        )
                                                        if (localRes is ScanMatchResult.MatchedShopProduct) {
                                                            matchResult = localRes
                                                        } else {
                                                            val remoteFn = latestOnRemoteLookup
                                                            if (remoteFn != null) {
                                                                isSearchingDb = true
                                                                scope.launch {
                                                                    val remoteRes = runCatching {
                                                                        remoteFn(code, isQrFocusedMode, true)
                                                                    }.getOrNull()
                                                                    isSearchingDb = false
                                                                    matchResult = remoteRes ?: localRes
                                                                }
                                                            } else {
                                                                matchResult = localRes
                                                            }
                                                        }
                                                    }
                                                    imageProxy.close()
                                                    return@addOnSuccessListener
                                                }

                                                textClient.process(inputImage)
                                                    .addOnSuccessListener { visionText ->
                                                        val rawText = visionText.text
                                                        val pkgSizes = ProductScannerEngine.extractPackageSizes(rawText)
                                                        val regNos = ProductScannerEngine.extractRegistrationNumbers(rawText)
                                                        val formulations = ProductScannerEngine.extractFormulations(rawText)
                                                        val strengths = ProductScannerEngine.extractStrengths(rawText)
                                                        val extraction = ScanExtraction(
                                                            barcodes = barList,
                                                            qrCodes = qrList,
                                                            detectedPackageSizes = pkgSizes,
                                                            detectedRegistrationNumbers = regNos,
                                                            detectedFormulations = formulations,
                                                            detectedStrengths = strengths,
                                                            rawText = rawText
                                                        )
                                                        val hasSignal = barList.isNotEmpty() ||
                                                            qrList.isNotEmpty() ||
                                                            pkgSizes.isNotEmpty() ||
                                                            regNos.isNotEmpty() ||
                                                            rawText.length >= 6

                                                        if (hasSignal) {
                                                            val preferShop = mode == ScannerMode.SALE || mode == ScannerMode.PRICE_CHECK
                                                            val res = ProductScannerEngine.matchExtraction(
                                                                extraction = extraction,
                                                                shopProducts = latestShopProducts,
                                                                masterProducts = latestMasterProducts,
                                                                preferShopInventory = preferShop,
                                                                daeProducts = latestDaeProducts,
                                                                scopedCompanyName = latestScopedCompany,
                                                                shopInventoryOnly = preferShop
                                                            )
                                                            if (res !is ScanMatchResult.NotIdentified) {
                                                                isPaused = true
                                                                matchResult = res
                                                            } else if (barList.isNotEmpty() || qrList.isNotEmpty()) {
                                                                isPaused = true
                                                                val remoteFn = latestOnRemoteLookup
                                                                val scannedCode = qrList.firstOrNull() ?: barList.first()
                                                                val isQr = qrList.isNotEmpty()
                                                                if (remoteFn != null) {
                                                                    isSearchingDb = true
                                                                    scope.launch {
                                                                        val remoteRes = runCatching {
                                                                            remoteFn(scannedCode, isQr, preferShop)
                                                                        }.getOrNull()
                                                                        isSearchingDb = false
                                                                        matchResult = remoteRes ?: res
                                                                    }
                                                                } else {
                                                                    matchResult = res
                                                                }
                                                            }
                                                        }
                                                    }
                                                    .addOnCompleteListener {
                                                        imageProxy.close()
                                                    }
                                            }
                                            .addOnFailureListener {
                                                imageProxy.close()
                                            }
                                    }

                                    cameraProvider.unbindAll()
                                    cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        analysis
                                    )
                                }.onFailure { err ->
                                    cameraError = err.localizedMessage ?: "ক্যামেরা চালু করা যায়নি"
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        }
                    )

                    // Scan framing overlay
                    Surface(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(0.8f)
                            .height(190.dp),
                        color = Color.Transparent,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            2.5.dp,
                            if (isPaused) CashGreen else Color.White.copy(alpha = 0.85f)
                        )
                    ) {}

                    if (isSearchingDb) {
                        Surface(
                            modifier = Modifier.align(Alignment.Center),
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Black.copy(alpha = 0.78f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = Color.White,
                                    strokeWidth = 2.5.dp
                                )
                                Text(
                                    text = strings.searchingDatabase,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (cameraError != null) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(12.dp),
                            color = DueRed,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = cameraError.orEmpty(),
                                color = Color.White,
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    // Compact fallback action button
                    if (!isPaused) {
                        Button(
                            onClick = {
                                if (isCaptureBarcodeMode) {
                                    onBack()
                                } else if (isSaleAction || isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) {
                                    onFallbackSearchProduct()
                                } else {
                                    isPaused = true
                                    matchResult = ScanMatchResult.NotIdentified(ScanExtraction())
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(14.dp)
                                .height(44.dp)
                                .testTag("manual_fallback_trigger_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Black.copy(alpha = 0.72f),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                if (isCaptureBarcodeMode) Icons.Filled.Edit else if (isSaleAction || isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) Icons.Filled.Search else Icons.Filled.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isCaptureBarcodeMode) strings.manualBarcodeEntryLabel else if (isSaleAction || isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) strings.searchManually else strings.manualEntry,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                // Bottom Result & Fallback Panel
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp
                ) {
                    val result = matchResult
                    if (isSearchingDb) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = strings.searchingDatabase,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else if (result == null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when (mode) {
                                    ScannerMode.SEARCH_QR_CODE -> strings.captureQrPrompt
                                    ScannerMode.SEARCH_BARCODE, ScannerMode.CAPTURE_BARCODE -> strings.captureBarcodePrompt
                                    else -> "বোতল/প্যাকেটের বারকোড, কিউআর কোড বা নাম ক্যামেরার সামনে ধরুন"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        when (result) {
                            is ScanMatchResult.MatchedShopProduct -> {
                                val p = result.product
                                val displayName = p.productName.ifBlank { strings.unnamedPhotoProduct }
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ProductPhotoView(
                                            photoLocalPath = p.photoLocalPath,
                                            photoUrl = p.photoUrl,
                                            contentDescription = displayName,
                                            modifier = Modifier.size(64.dp),
                                            cornerRadius = 12.dp
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            if (p.companyName.isNotBlank() || p.brand.isNotBlank()) {
                                                Text(
                                                    text = listOfNotNull(
                                                        p.companyName.takeIf { it.isNotBlank() },
                                                        p.brand.takeIf { it.isNotBlank() && !it.equals(p.companyName, true) }
                                                    ).joinToString(" • "),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Text(
                                                text = "$displayName${if (p.packageSize.isNotBlank()) " (${p.packageSize})" else ""}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${strings.availableStockLabel}: ${Formatters.formatQuantity(p.quantity, p.unit)}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (p.quantity <= 0.0) DueRed else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "${strings.sellingPrice}: ${Formatters.formatTaka(p.sellingPrice)}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = CashGreen
                                            )
                                            val codeMeta = listOfNotNull(
                                                p.qrCode.takeIf { it.isNotBlank() }?.let { "${strings.qrCode}: $it" },
                                                p.barcode.takeIf { it.isNotBlank() }?.let { "${strings.barcode}: $it" }
                                            )
                                            if (codeMeta.isNotEmpty()) {
                                                Text(
                                                    text = codeMeta.joinToString(" • "),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    if (!isSaleAction) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        PurchasePriceToggleRow(
                                            label = strings.purchasePrice,
                                            purchasePrice = p.purchasePrice
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    if (isSaleAction) {
                                        if (p.quantity <= 0.0) {
                                            Text(
                                                text = strings.notEnoughStock,
                                                color = DueRed,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.padding(bottom = 8.dp)
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    matchResult = null
                                                    isPaused = false
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(strings.scanAgain, maxLines = 1)
                                            }
                                            Button(
                                                onClick = { onConfirmShopProduct(p) },
                                                enabled = p.quantity > 0.0,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("scan_confirm_btn")
                                            ) {
                                                Icon(Icons.Filled.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(strings.addItem, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    } else if (isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = {
                                                    if (isStockEntryAction) onSelectForStock(p)
                                                    else onConfirmShopProduct(p)
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("scan_confirm_btn")
                                            ) {
                                                Icon(
                                                    if (isStockEntryAction) Icons.Filled.AddBox else Icons.Filled.ShoppingCart,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(if (isStockEntryAction) strings.selectForStock else strings.sellNow, maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = { onOpenProductDetail(p.id) },
                                                modifier = Modifier
                                                    .height(48.dp)
                                            ) {
                                                Text(strings.details, maxLines = 1)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        TextButton(
                                            onClick = {
                                                matchResult = null
                                                isPaused = false
                                            },
                                            modifier = Modifier.align(Alignment.CenterHorizontally)
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(strings.scanAgain)
                                        }
                                    } else {
                                        Text(
                                            text = strings.isProductCorrect,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(bottom = 8.dp)
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { onConfirmShopProduct(p) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("scan_confirm_btn")
                                            ) {
                                                Icon(Icons.Filled.Check, contentDescription = null)
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(strings.correct)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    onEditMatchedProduct(
                                                        p.companyName, p.productName, p.brand,
                                                        p.category, p.activeIngredient, p.packageSize,
                                                        p.unit, p.barcode, p.qrCode, p.productCode
                                                    )
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Text(strings.edit)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        TextButton(
                                            onClick = {
                                                matchResult = null
                                                isPaused = false
                                            },
                                            modifier = Modifier.align(Alignment.CenterHorizontally)
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(strings.scanAgain)
                                        }
                                    }
                                }
                            }

                            is ScanMatchResult.MatchedDaeProduct -> {
                                val d = result.product
                                val detectedPkg = result.extraction.detectedPackageSizes.firstOrNull().orEmpty()
                                    .ifBlank { d.packSize }
                                val detectedBarcode = result.extraction.barcodes.firstOrNull()
                                    ?: result.extraction.qrCodes.firstOrNull().orEmpty()
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = AgroGreenContainer
                                    ) {
                                        Text(
                                            text = "✓ ${strings.officiallyVerifiedDae}",
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = AgroGreenPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "${strings.company}: ${d.companyName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = d.brandName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (d.brandNameBn.isNotBlank() && !d.brandNameBn.equals(d.brandName, ignoreCase = true)) {
                                        Text(
                                            text = d.brandNameBn,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    val metaParts = listOfNotNull(
                                        d.registrationNumber.takeIf { it.isNotBlank() }?.let { "AP: $it" },
                                        d.genericName.takeIf { it.isNotBlank() },
                                        d.formulation.takeIf { it.isNotBlank() },
                                        d.strength.takeIf { it.isNotBlank() },
                                        detectedPkg.takeIf { it.isNotBlank() }
                                    )
                                    if (metaParts.isNotEmpty()) {
                                        Text(
                                            text = metaParts.joinToString(" • "),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                    if (d.cropUse.isNotBlank()) {
                                        Text(
                                            text = "${strings.cropUse}: ${d.cropUse}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = strings.isProductCorrect,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { onConfirmDaeProduct(d, detectedPkg, detectedBarcode) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("scan_confirm_dae_btn")
                                        ) {
                                            Icon(Icons.Filled.Check, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(strings.correct)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onEditMatchedProduct(
                                                    d.companyName, d.bilingualDisplayName, d.companyName,
                                                    strings.pesticidesCategory, d.genericName, detectedPkg,
                                                    d.unit, detectedBarcode, "", d.registrationNumber
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Text(strings.edit)
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            matchResult = null
                                            isPaused = false
                                        },
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.scanAgain)
                                    }
                                }
                            }

                            is ScanMatchResult.MatchedMasterProduct -> {
                                val p = result.product
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "${strings.company}: ${p.companyName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${strings.productName}: ${p.productName}",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${strings.packageSize}: ${p.packageSize}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = strings.isProductCorrect,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { onConfirmMasterProduct(p) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("scan_confirm_master_btn")
                                        ) {
                                            Icon(Icons.Filled.Check, contentDescription = null)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(strings.correct)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onEditMatchedProduct(
                                                    p.companyName, p.productName, p.brand,
                                                    p.category, p.activeIngredient, p.packageSize,
                                                    p.unit, p.barcode, p.qrCode, p.productCode
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Text(strings.edit)
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            matchResult = null
                                            isPaused = false
                                        },
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.scanAgain)
                                    }
                                }
                            }

                            is ScanMatchResult.NotIdentified -> {
                                val detectedBarcode = result.extraction.barcodes.firstOrNull().orEmpty()
                                val detectedQr = result.extraction.qrCodes.firstOrNull().orEmpty()
                                val detectedCode = detectedBarcode.ifBlank { detectedQr }
                                val detectedPkg = result.extraction.detectedPackageSizes.firstOrNull().orEmpty()
                                val detectedReg = result.extraction.detectedRegistrationNumbers.firstOrNull().orEmpty()
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = if (isSaleAction || isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) {
                                            strings.productNotFound
                                        } else {
                                            strings.productNotIdentified
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = DueRed
                                    )
                                    if (detectedBarcode.isNotBlank() || detectedQr.isNotBlank() || detectedPkg.isNotBlank() || detectedReg.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = listOfNotNull(
                                                detectedQr.takeIf { it.isNotBlank() }?.let { "${strings.qrCode}: $it" },
                                                detectedBarcode.takeIf { it.isNotBlank() }?.let { "${strings.barcode}: $it" },
                                                detectedReg.takeIf { it.isNotBlank() }?.let { "${strings.registrationNumber}: $it" },
                                                detectedPkg.takeIf { it.isNotBlank() }?.let { "${strings.packageSize}: $it" }
                                            ).joinToString(" • "),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                matchResult = null
                                                isPaused = false
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(strings.scanAgain, maxLines = 1)
                                        }
                                        Button(
                                            onClick = onFallbackSearchProduct,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("scan_not_found_search_manually_btn")
                                        ) {
                                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                if (isSaleAction || isQrFocusedMode || isBarcodeFocusedMode || mode == ScannerMode.PRICE_CHECK) strings.searchManually else strings.searchProduct,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    if (!isSaleAction && !isQrFocusedMode && !isBarcodeFocusedMode && mode != ScannerMode.PRICE_CHECK) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = onFallbackSelectCompany,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Icon(Icons.Filled.Business, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(strings.selectCompany, maxLines = 1)
                                            }
                                            Button(
                                                onClick = { onFallbackManualEntry(detectedCode, detectedPkg) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(strings.manualEntry, maxLines = 1)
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
    }
}
