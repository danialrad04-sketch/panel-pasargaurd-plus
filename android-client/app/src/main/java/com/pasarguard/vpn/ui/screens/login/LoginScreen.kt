package com.pasarguard.vpn.ui.screens.login

import android.Manifest
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.BuildConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.usecase.ValidateAndLoginUseCase
import com.pasarguard.vpn.ui.components.DeepSpaceBackground
import com.pasarguard.vpn.ui.components.GlassCard
import com.pasarguard.vpn.ui.components.GradientButton
import com.pasarguard.vpn.ui.components.PasarSheetHandle
import com.pasarguard.vpn.ui.screens.onboarding.EntryArtwork
import com.pasarguard.vpn.ui.screens.onboarding.EntryScene
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val input: String = "",
    val isLoading: Boolean = false,
    val errorRes: Int? = null,
    val errorDetail: String? = null,
    val loggedIn: Boolean = false
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val validateAndLogin: ValidateAndLoginUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onInputChange(value: String) {
        _uiState.update { it.copy(input = value, errorRes = null, errorDetail = null) }
    }

    fun submit(explicitInput: String? = null) {
        val raw = (explicitInput ?: _uiState.value.input).trim()
        if (raw.isEmpty()) {
            _uiState.update { it.copy(errorRes = R.string.login_error_empty) }
            return
        }
        if (explicitInput != null) {
            _uiState.update { it.copy(input = raw) }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorRes = null, errorDetail = null) }
            val result = validateAndLogin(raw)
            if (result.isSuccess) {
                _uiState.update { it.copy(isLoading = false, loggedIn = true) }
            } else {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorRes = R.string.login_error_invalid,
                        errorDetail = result.exceptionOrNull()?.localizedMessage
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    prefilledSubscriptionUrl: String? = null,
    onOpenAccount: () -> Unit,
    onLoginSuccess: () -> Unit,
    onBuySubscription: () -> Unit,
    onTrackPurchase: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = PasarGuardTheme.colors
    val clipboard = LocalClipboardManager.current
    var showQrSheet by remember { mutableStateOf(false) }

    LaunchedEffect(prefilledSubscriptionUrl) {
        if (!prefilledSubscriptionUrl.isNullOrBlank()) {
            viewModel.submit(prefilledSubscriptionUrl)
        }
    }

    LaunchedEffect(state.loggedIn) {
        if (state.loggedIn) onLoginSuccess()
    }

    val focus = LocalFocusManager.current
    val linkLabel = stringResource(R.string.login_input_label)
    val markHeight = (LocalConfiguration.current.screenHeightDp * .22f).dp.coerceIn(108.dp, 202.dp)
    val scheme = MaterialTheme.colorScheme
    var reveal by remember { mutableStateOf(false) }
    var emptyClipboard by remember { mutableStateOf(false) }
    val submit = {
        focus.clearFocus()
        reveal = false
        emptyClipboard = false
        if (!state.isLoading) viewModel.submit()
    }

    DeepSpaceBackground {
        Column(
            modifier = Modifier.align(Alignment.Center)
                .widthIn(max = 508.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = BrandConfig.appName,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary,
                textAlign = TextAlign.Start
            )
            Spacer(Modifier.height(12.dp))
            EntryArtwork(EntryScene.ROUTE, Modifier.fillMaxWidth().height(markHeight))
            Spacer(Modifier.height(12.dp))
            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 28.dp) {
                Text(
                    text = stringResource(R.string.entry_heading),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.entry_link_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    linkLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = state.input,
                    onValueChange = {
                        emptyClipboard = false
                        viewModel.onInputChange(it)
                    },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = linkLabel },
                    placeholder = {
                        Text(
                            stringResource(R.string.login_input_placeholder),
                            maxLines = 1,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                    leadingIcon = { Icon(Icons.Rounded.Link, null, tint = scheme.primary) },
                    trailingIcon = {
                        IconButton(onClick = { reveal = !reveal }, enabled = !state.isLoading) {
                            Icon(
                                if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                stringResource(if (reveal) R.string.entry_link_hide else R.string.entry_link_show)
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !state.isLoading,
                    visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    shape = RoundedCornerShape(16.dp),
                    isError = state.errorRes != null
                )
                val error = if (emptyClipboard) R.string.entry_empty_clipboard else state.errorRes
                if (error != null) {
                    Text(
                        stringResource(error),
                        modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImportButton(
                        stringResource(R.string.login_paste), Icons.Rounded.ContentPaste,
                        Modifier.weight(1f), !state.isLoading
                    ) {
                        val value = clipboard.getText()?.text.orEmpty().trim()
                        reveal = false
                        emptyClipboard = value.isEmpty()
                        if (!emptyClipboard) viewModel.onInputChange(value)
                    }
                    ImportButton(
                        stringResource(R.string.login_scan_qr), Icons.Rounded.QrCodeScanner,
                        Modifier.weight(1f), !state.isLoading
                    ) {
                        focus.clearFocus()
                        reveal = false
                        emptyClipboard = false
                        showQrSheet = true
                    }
                }
                Spacer(Modifier.height(16.dp))
                GradientButton(
                    text = stringResource(if (state.isLoading) R.string.login_validating else R.string.login_connect_cta),
                    onClick = submit,
                    isLoading = state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 5.dp),
                cornerRadius = 24.dp
            ) {
                if (BuildConfig.BILLING_BASE_URL.isNotBlank()) {
                    EntryAction(R.string.purchase_new_subscription, Icons.Rounded.ShoppingBag, !state.isLoading, onBuySubscription)
                    EntryAction(R.string.customer_portal, Icons.Rounded.AccountBalanceWallet, !state.isLoading, onOpenAccount)
                }
                EntryAction(R.string.purchase_track, Icons.AutoMirrored.Rounded.ReceiptLong, !state.isLoading, onTrackPurchase)
            }
        }
    }

    if (showQrSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(dragHandle = { PasarSheetHandle() },
            onDismissRequest = { showQrSheet = false },
            sheetState = sheetState,
            containerColor = colors.backgroundCanvas,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            QrScannerSheetContent(
                onCodeDetected = { code ->
                    showQrSheet = false
                    viewModel.submit(code)
                },
                onClose = { showQrSheet = false }
            )
        }
    }
}

@Composable
private fun ImportButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier,
    enabled: Boolean,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EntryAction(label: Int, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (enabled) scheme.primary else scheme.onSurface.copy(alpha = .38f)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(36.dp).background(tint.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
        }
        Text(
            text = stringResource(label),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) scheme.onSurface else tint
        )
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun QrScannerSheetContent(
    onCodeDetected: (String) -> Unit,
    onClose: () -> Unit
) {
    val colors = PasarGuardTheme.colors
    val cameraPermission = rememberPermissionState(Manifest.permission.CAMERA)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.qr_scanner_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
            }
        }
        Spacer(Modifier.height(Spacing.md))

        if (!cameraPermission.status.isGranted) {
            Icon(
                Icons.Rounded.QrCodeScanner, null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(74.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = .12f), RoundedCornerShape(24.dp))
                    .padding(16.dp)
            )
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = stringResource(R.string.qr_camera_permission),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.md))
            GradientButton(
                text = stringResource(R.string.grant_permission),
                onClick = { cameraPermission.launchPermissionRequest() },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            CameraQrPreview(
                onQrScanned = onCodeDetected,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(24.dp))
            )
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = stringResource(R.string.qr_scanner_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )
        }
        Spacer(Modifier.height(Spacing.md))
    }
}

@Composable
private fun CameraQrPreview(
    onQrScanned: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val onCode by rememberUpdatedState(onQrScanned)
    val previewView = remember(context) { PreviewView(context) }

    DisposableEffect(previewView, lifecycleOwner) {
        val active = AtomicBoolean(true)
        val delivered = AtomicBoolean(false)
        val decoder = CameraBarcodeDecoder()
        val background = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val preview = Preview.Builder().build().apply { surfaceProvider = previewView.surfaceProvider }
        val analysis = ImageAnalysis.Builder()
            .setTargetResolution(Size(1280, 720))
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        analysis.setAnalyzer(background) { image ->
            try {
                if (active.get() && !delivered.get()) {
                    val crop = image.cropRect
                    val plane = image.planes.first()
                    val code = decoder.decode(
                        plane.buffer, crop.width(), crop.height(), plane.rowStride, plane.pixelStride,
                        crop.top * plane.rowStride + crop.left * plane.pixelStride, image.imageInfo.rotationDegrees
                    )
                    if (!code.isNullOrBlank() && delivered.compareAndSet(false, true)) {
                        main.execute { if (active.get()) onCode(code) }
                    }
                }
            } finally {
                image.close()
            }
        }

        providerFuture.addListener({
            if (active.get()) {
                runCatching {
                    providerFuture.get().bindToLifecycle(
                        lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
                    )
                }
            }
        }, main)

        onDispose {
            active.set(false)
            analysis.clearAnalyzer()
            if (providerFuture.isDone) {
                runCatching { providerFuture.get().unbind(preview, analysis) }
            }
            background.shutdown()
        }
    }

    AndroidView(modifier = modifier, factory = { previewView })
}
