package com.example.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.example.data.local.ShopProductEntity
import com.example.ui.theme.DueRed
import com.example.ui.theme.DueRedBg
import com.example.ui.theme.ProductPhotoView
import com.example.ui.theme.ProductSearchResultDetailCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors

enum class PhotoCameraMode {
    CAPTURE_FOR_PRODUCT,
    SEARCH_PRODUCT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductPhotoCameraScreen(
    mode: PhotoCameraMode,
    source: String = "GENERAL",
    strings: AppStrings,
    shopProducts: List<ShopProductEntity> = emptyList(),
    onBack: () -> Unit,
    onPhotoCaptured: (localPath: String, signature: String) -> Unit = { _, _ -> },
    onSellProduct: (ShopProductEntity) -> Unit = {},
    onSelectForStock: (ShopProductEntity) -> Unit = {},
    onOpenProductDetail: (String) -> Unit = {},
    onFallbackTextSearch: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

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

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    // Captured preview state
    var capturedLocalPath by remember { mutableStateOf<String?>(null) }
    var capturedSignature by remember { mutableStateOf("") }
    var searchTempPath by remember { mutableStateOf<String?>(null) }
    var matchResult by remember { mutableStateOf<PhotoMatchResult?>(null) }

    val latestShopProducts by rememberUpdatedState(shopProducts)

    DisposableEffect(Unit) {
        onDispose {
            searchTempPath?.let { path ->
                runCatching { File(path).delete() }
            }
        }
    }

    fun runSearchOnTempFile(tempFile: File) {
        scope.launch {
            isProcessing = true
            cameraError = null
            try {
                searchTempPath?.let { old -> if (old != tempFile.absolutePath) runCatching { File(old).delete() } }
                searchTempPath = tempFile.absolutePath
                val querySig = ProductPhotoManager.computeSignatureFromFile(tempFile.absolutePath)
                val ocrText = ProductPhotoManager.extractOptionalOcrText(tempFile.absolutePath)

                val productsWithPhotos = latestShopProducts.filter {
                    it.photoLocalPath.isNotBlank() || it.photoUrl.isNotBlank() || it.photoSignature.isNotBlank()
                }
                val sigMap = withContext(Dispatchers.IO) {
                    productsWithPhotos.associate { prod ->
                        val sig = ProductPhotoManager.resolveSignatureForProduct(
                            photoSignature = prod.photoSignature,
                            photoLocalPath = prod.photoLocalPath,
                            photoUrl = prod.photoUrl
                        )
                        prod.id to sig
                    }
                }
                matchResult = ProductPhotoMatcher.matchPhoto(
                    querySignatureEncoded = querySig,
                    queryOcrText = ocrText,
                    products = productsWithPhotos,
                    signatureResolver = { prod -> sigMap[prod.id].orEmpty() }
                )
            } finally {
                isProcessing = false
            }
        }
    }

    fun handleCaptureFileForProduct(tempFile: File) {
        scope.launch {
            isProcessing = true
            cameraError = null
            try {
                val saved = ProductPhotoManager.saveFromTempFile(context, tempFile)
                if (saved != null) {
                    capturedLocalPath?.let { old -> runCatching { File(old).delete() } }
                    capturedLocalPath = saved.localPath
                    capturedSignature = saved.signature
                } else {
                    cameraError = "ছবি প্রক্রিয়াকরণ করা যায়নি"
                }
            } finally {
                isProcessing = false
            }
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            if (mode == PhotoCameraMode.CAPTURE_FOR_PRODUCT) {
                scope.launch {
                    isProcessing = true
                    val saved = ProductPhotoManager.saveFromUri(context, uri)
                    if (saved != null) {
                        capturedLocalPath?.let { old -> runCatching { File(old).delete() } }
                        capturedLocalPath = saved.localPath
                        capturedSignature = saved.signature
                    }
                    isProcessing = false
                }
            } else {
                scope.launch {
                    isProcessing = true
                    val tempFile = withContext(Dispatchers.IO) {
                        runCatching {
                            val file = File(context.cacheDir, "search_pick_${UUID.randomUUID()}.jpg")
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                FileOutputStream(file).use { output -> input.copyTo(output) }
                            } ?: return@runCatching null
                            file
                        }.getOrNull()
                    }
                    if (tempFile != null) {
                        runSearchOnTempFile(tempFile)
                    } else {
                        isProcessing = false
                    }
                }
            }
        }
    }

    fun clearPreviewAndRetake() {
        capturedLocalPath?.let { path -> runCatching { File(path).delete() } }
        capturedLocalPath = null
        capturedSignature = ""
        searchTempPath?.let { path -> runCatching { File(path).delete() } }
        searchTempPath = null
        matchResult = null
        cameraError = null
    }

    fun capturePhoto() {
        val capture = imageCapture ?: return
        if (isProcessing) return
        isProcessing = true
        cameraError = null
        val tempFile = File(context.cacheDir, "cam_${UUID.randomUUID()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    if (mode == PhotoCameraMode.CAPTURE_FOR_PRODUCT) {
                        handleCaptureFileForProduct(tempFile)
                    } else {
                        runSearchOnTempFile(tempFile)
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    runCatching { tempFile.delete() }
                    cameraError = exception.localizedMessage ?: "ছবি তোলা যায়নি"
                    isProcessing = false
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (mode == PhotoCameraMode.CAPTURE_FOR_PRODUCT) {
                            strings.takeProductPhoto
                        } else {
                            strings.photoSearchTitle
                        },
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (mode == PhotoCameraMode.CAPTURE_FOR_PRODUCT) {
                            capturedLocalPath?.let { runCatching { File(it).delete() } }
                        }
                        onBack()
                    }) {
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
            val showCameraFeed = when (mode) {
                PhotoCameraMode.CAPTURE_FOR_PRODUCT -> capturedLocalPath == null
                PhotoCameraMode.SEARCH_PRODUCT -> matchResult == null
            }

            if (showCameraFeed) {
                if (!hasCameraPermission) {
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
                                .height(50.dp)
                                .testTag("photo_grant_camera_btn")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.grantCameraPermission)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                galleryPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("photo_pick_gallery_fallback_btn")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.chooseFromGallery)
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(Color.Black)
                    ) {
                        val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
                        DisposableEffect(Unit) {
                            onDispose { runCatching { cameraExecutor.shutdown() } }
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
                                        val captureUseCase = ImageCapture.Builder()
                                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                            .setTargetResolution(Size(1280, 960))
                                            .build()
                                        imageCapture = captureUseCase
                                        cameraProvider.unbindAll()
                                        cameraProvider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            captureUseCase
                                        )
                                    }.onFailure { err ->
                                        cameraError = err.localizedMessage ?: "ক্যামেরা চালু করা যায়নি"
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            }
                        )

                        // Simple framing guide (no barcode/QR line)
                        Surface(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth(0.76f)
                                .aspectRatio(1f),
                            color = Color.Transparent,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(2.dp, Color.White.copy(alpha = 0.85f))
                        ) {}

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

                        if (isProcessing) {
                            Surface(
                                modifier = Modifier.align(Alignment.Center),
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Black.copy(alpha = 0.72f)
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
                                        text = if (mode == PhotoCameraMode.SEARCH_PRODUCT) strings.matchingPhoto else "অপেক্ষা করুন...",
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        // Bottom shutter & gallery controls inside camera box
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 20.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    galleryPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isProcessing,
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("camera_gallery_btn")
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = strings.chooseFromGallery)
                            }

                            FilledIconButton(
                                onClick = { capturePhoto() },
                                enabled = !isProcessing && imageCapture != null,
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.White,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier
                                    .size(72.dp)
                                    .testTag("camera_shutter_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = strings.takeProductPhoto,
                                    modifier = Modifier.size(34.dp)
                                )
                            }

                            if (mode == PhotoCameraMode.SEARCH_PRODUCT) {
                                FilledTonalIconButton(
                                    onClick = onFallbackTextSearch,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .testTag("camera_text_search_btn")
                                ) {
                                    Icon(Icons.Filled.Search, contentDescription = strings.openTextSearch)
                                }
                            } else {
                                Spacer(modifier = Modifier.size(52.dp))
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp
                    ) {
                        Text(
                            text = if (mode == PhotoCameraMode.SEARCH_PRODUCT) strings.photoSearchHint else strings.productPhotoOptional,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else if (mode == PhotoCameraMode.CAPTURE_FOR_PRODUCT) {
                // Confirmation Preview for captured product photo
                val localPath = capturedLocalPath.orEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ProductPhotoView(
                        photoLocalPath = localPath,
                        photoUrl = "",
                        contentDescription = strings.productPhotoOptional,
                        cornerRadius = 16.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { clearPreviewAndRetake() },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("retake_captured_photo_btn")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.retakePhoto, maxLines = 1)
                        }
                        Button(
                            onClick = { onPhotoCaptured(localPath, capturedSignature) },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("use_captured_photo_btn")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.useThisPhoto, maxLines = 1, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                // SEARCH_PRODUCT Result View
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (val res = matchResult) {
                        is PhotoMatchResult.Matched -> {
                            val primaryLabel = when (source) {
                                "STOCK_ENTRY" -> strings.selectForStock
                                "SALE" -> strings.addItem
                                else -> strings.sellNow
                            }
                            val primaryIcon = when (source) {
                                "STOCK_ENTRY" -> Icons.Filled.AddBox
                                "SALE" -> Icons.Filled.AddShoppingCart
                                else -> Icons.Filled.ShoppingCart
                            }
                            ProductSearchResultDetailCard(
                                strings = strings,
                                product = res.product,
                                confidence = res.confidence,
                                primaryActionLabel = primaryLabel,
                                primaryActionIcon = primaryIcon,
                                onPrimaryAction = {
                                    if (source == "STOCK_ENTRY") {
                                        onSelectForStock(res.product)
                                    } else {
                                        onSellProduct(res.product)
                                    }
                                },
                                onOpenDetails = if (source == "SALE") null else ({ onOpenProductDetail(res.product.id) }),
                                onRetake = { clearPreviewAndRetake() }
                            )

                            if (res.alternateCandidates.isNotEmpty()) {
                                Text(
                                    text = strings.allProducts,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                res.alternateCandidates.forEach { alt ->
                                    val altName = alt.product.productName.ifBlank { strings.unnamedPhotoProduct }
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            ProductPhotoView(
                                                photoLocalPath = alt.product.photoLocalPath,
                                                photoUrl = alt.product.photoUrl,
                                                contentDescription = altName,
                                                modifier = Modifier.size(48.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(altName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                Text(alt.product.companyName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            FilledTonalButton(
                                                onClick = {
                                                    if (source == "STOCK_ENTRY") onSelectForStock(alt.product) else onSellProduct(alt.product)
                                                }
                                            ) {
                                                Text(primaryLabel)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        is PhotoMatchResult.NotConfidentlyMatched, null -> {
                            searchTempPath?.let { previewPath ->
                                ProductPhotoView(
                                    photoLocalPath = previewPath,
                                    photoUrl = "",
                                    contentDescription = strings.photoSearchTitle,
                                    cornerRadius = 14.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                )
                            }

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = DueRedBg,
                                border = BorderStroke(1.dp, DueRed)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.SearchOff, contentDescription = null, tint = DueRed)
                                    Text(
                                        text = if (source == "SALE") strings.productNotFound else strings.productNotConfidentlyMatched,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = DueRed
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { clearPreviewAndRetake() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("photo_search_retake_btn")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(strings.retakePhoto, maxLines = 1)
                                }
                                Button(
                                    onClick = onFallbackTextSearch,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("photo_search_text_fallback_btn")
                                ) {
                                    Icon(Icons.Filled.Search, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        if (source == "SALE") strings.searchManually else strings.openTextSearch,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
