package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.access.AccessConfig
import com.example.access.AccessSessionState
import com.example.access.SubscriptionAccessStatus
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CriticalRed
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.AccessUiState

@Composable
fun AccessGateScreen(
    uiState: AccessUiState,
    onAccessCodeInputChanged: (String) -> Unit,
    onSubmitAccessCode: () -> Unit,
    onRecheckAccess: () -> Unit,
    onSwitchCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    AccessBackdropBox(modifier = modifier) {
        when (val session = uiState.session) {
            AccessSessionState.Unactivated -> {
                AccessCodeActivationScreen(
                    uiState = uiState,
                    onAccessCodeInputChanged = onAccessCodeInputChanged,
                    onSubmitAccessCode = onSubmitAccessCode,
                    modifier = Modifier.fillMaxSize()
                )
            }

            is AccessSessionState.Checking -> {
                CheckingAccessStatusCard(
                    identifier = session.email,
                    onSwitchCode = onSwitchCode,
                    modifier = Modifier.fillMaxSize()
                )
            }

            is AccessSessionState.ClientBlocked -> {
                NequiSubscriptionPaywall(
                    blocked = session,
                    codeInput = uiState.accessCodeInput,
                    codeError = uiState.codeErrorMessage,
                    isRefreshing = uiState.isRefreshingAccess || uiState.isActivatingCode,
                    onAccessCodeInputChanged = onAccessCodeInputChanged,
                    onSubmitNewCode = onSubmitAccessCode,
                    onRecheckAccess = onRecheckAccess,
                    onSwitchCode = onSwitchCode,
                    modifier = Modifier.fillMaxSize()
                )
            }

            is AccessSessionState.AdminAuthorized,
            is AccessSessionState.ClientAuthorized -> Unit
        }
    }
}

@Composable
private fun AccessCodeActivationScreen(
    uiState: AccessUiState,
    onAccessCodeInputChanged: (String) -> Unit,
    onSubmitAccessCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    var showNequiPayment by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = CyberCyan.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.5f)),
                modifier = Modifier.size(76.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.SatelliteAlt,
                        contentDescription = stringResource(R.string.app_name),
                        tint = CyberCyan,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = CyberCyan,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.5.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "OpenStreetMap • LSPosed / Root / Sin Root",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.96f)),
                border = BorderStroke(1.dp, CardSurface),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_access_code")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.access_code_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(R.string.access_code_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    OutlinedTextField(
                        value = uiState.accessCodeInput,
                        onValueChange = onAccessCodeInputChanged,
                        label = { Text(stringResource(R.string.access_code_field_label)) },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.access_code_field_placeholder),
                                fontSize = 12.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                tint = CyberCyan
                            )
                        },
                        trailingIcon = {
                            if (uiState.accessCodeInput.isNotEmpty()) {
                                IconButton(
                                    onClick = { onAccessCodeInputChanged("") },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Limpiar código",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        enabled = !uiState.isActivatingCode,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                onSubmitAccessCode()
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyberCyan,
                            unfocusedBorderColor = CardSurface,
                            focusedLabelColor = CyberCyan,
                            unfocusedLabelColor = TextSecondary,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = CyberCyan
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("et_access_code")
                    )

                    AnimatedVisibility(visible = !uiState.codeErrorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CriticalRed.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, CriticalRed.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .testTag("card_code_error")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = CriticalRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = uiState.codeErrorMessage.orEmpty(),
                                    color = CriticalRed,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onSubmitAccessCode()
                        },
                        enabled = !uiState.isActivatingCode,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyberCyan,
                            contentColor = DeepSpace
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("btn_activate_access_code")
                    ) {
                        if (uiState.isActivatingCode) {
                            CircularProgressIndicator(
                                color = DeepSpace,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.access_code_activating),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.access_code_activate_button),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = CardSurface)
                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedButton(
                        onClick = { openAccessWebPage(context) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("btn_open_webpage")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.access_open_webpage_button),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FilledTonalButton(
                        onClick = { showNequiPayment = !showNequiPayment },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ActiveGreen.copy(alpha = 0.16f),
                            contentColor = ActiveGreen
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("btn_toggle_nequi_info")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalanceWallet,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.access_request_nequi_button),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showNequiPayment) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showNequiPayment) {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    NequiPaymentDetailsCard(
                        planValue = AccessConfig.PLAN_PRICE_VALUE,
                        nequiNumber = AccessConfig.NEQUI_NUMBER,
                        nequiHolder = AccessConfig.NEQUI_ACCOUNT_HOLDER,
                        whatsappNumber = AccessConfig.WHATSAPP_NUMBER,
                        referenceIdentifier = uiState.accessCodeInput.ifBlank { "Nuevo usuario" },
                        currentStatus = SubscriptionAccessStatus.PENDIENTE
                    )
                }
            }
        }
    }
}

@Composable
private fun AccessBackdropBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpace)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(CyberCyan.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.2f, size.height * 0.12f),
                        radius = size.maxDimension * 0.55f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ElectricBlue.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.85f),
                        radius = size.maxDimension * 0.5f
                    )
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
    ) {
        content()
    }
}

@Composable
private fun CheckingAccessStatusCard(
    identifier: String,
    onSwitchCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.95f)),
            border = BorderStroke(1.dp, CardSurface),
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .testTag("card_checking_access")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CircularProgressIndicator(
                    color = CyberCyan,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = stringResource(R.string.access_checking_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                if (identifier.isNotBlank()) {
                    Text(
                        text = identifier,
                        color = CyberCyan,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
                OutlinedButton(
                    onClick = onSwitchCode,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CardSurface),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.paywall_switch_code_button), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun NequiSubscriptionPaywall(
    blocked: AccessSessionState.ClientBlocked,
    codeInput: String,
    codeError: String?,
    isRefreshing: Boolean,
    onAccessCodeInputChanged: (String) -> Unit,
    onSubmitNewCode: () -> Unit,
    onRecheckAccess: () -> Unit,
    onSwitchCode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()

    val isRevoked = blocked.status == SubscriptionAccessStatus.REVOCADO
    val isExpired = blocked.status == SubscriptionAccessStatus.VENCIDO
    val statusAccent = if (isExpired || isRevoked) CriticalRed else WarningAmber
    val statusTitle = when (blocked.status) {
        SubscriptionAccessStatus.REVOCADO -> "Código revocado por el administrador"
        SubscriptionAccessStatus.VENCIDO -> stringResource(R.string.paywall_title_expired)
        else -> stringResource(R.string.paywall_title_pending)
    }
    val statusBadgeText = when (blocked.status) {
        SubscriptionAccessStatus.REVOCADO -> "REVOCADO"
        SubscriptionAccessStatus.VENCIDO -> "VENCIDO"
        else -> "PENDIENTE"
    }

    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.95f)),
                border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_paywall_status")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = statusAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "GPS ANTHI",
                                color = CyberCyan,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = statusAccent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = statusBadgeText,
                                color = statusAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag("tv_paywall_badge")
                            )
                        }
                    }

                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = "Código actual: ${blocked.accessCode.ifBlank { blocked.email }}",
                        color = CyberCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("tv_blocked_email")
                    )

                    Text(
                        text = if (!blocked.expiresAt.isNullOrBlank()) {
                            "Fecha de vencimiento: ${blocked.expiresAt}"
                        } else {
                            "Sin vigencia activa registrada"
                        },
                        color = TextSecondary,
                        fontSize = 12.sp
                    )

                    Text(
                        text = stringResource(R.string.paywall_subtitle),
                        color = TextSecondary,
                        fontSize = 13.sp
                    )

                    AnimatedVisibility(visible = !blocked.errorMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CriticalRed.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, CriticalRed.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = blocked.errorMessage.orEmpty(),
                                color = CriticalRed,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = CardSurface, modifier = Modifier.padding(vertical = 4.dp))

                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = onAccessCodeInputChanged,
                        label = { Text("Ingresar nuevo código de acceso") },
                        placeholder = { Text(stringResource(R.string.access_code_field_placeholder), fontSize = 12.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                onSubmitNewCode()
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyberCyan,
                            unfocusedBorderColor = CardSurface,
                            focusedLabelColor = CyberCyan,
                            unfocusedLabelColor = TextSecondary,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = CyberCyan
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("et_paywall_new_code")
                    )

                    if (!codeError.isNullOrBlank()) {
                        Text(
                            text = codeError,
                            color = CriticalRed,
                            fontSize = 12.sp
                        )
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onSubmitNewCode()
                        },
                        enabled = !isRefreshing && codeInput.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyberCyan,
                            contentColor = DeepSpace
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_paywall_activate_new_code")
                    ) {
                        Text("Activar nuevo código", fontWeight = FontWeight.Bold)
                    }
                }
            }

            NequiPaymentDetailsCard(
                planValue = blocked.planValue,
                nequiNumber = blocked.nequiNumber,
                nequiHolder = blocked.nequiHolder,
                whatsappNumber = blocked.whatsappNumber,
                referenceIdentifier = blocked.accessCode.ifBlank { blocked.email },
                currentStatus = blocked.status
            )

            OutlinedButton(
                onClick = { openAccessWebPage(context) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("btn_paywall_open_webpage")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.access_open_webpage_button),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            OutlinedButton(
                onClick = onRecheckAccess,
                enabled = !isRefreshing,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("btn_recheck_access")
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        color = CyberCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Verificando acceso…", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.paywall_recheck_button),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            OutlinedButton(
                onClick = onSwitchCode,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CardSurface),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_switch_account")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.paywall_switch_code_button),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun NequiPaymentDetailsCard(
    planValue: String,
    nequiNumber: String,
    nequiHolder: String,
    whatsappNumber: String,
    referenceIdentifier: String,
    currentStatus: SubscriptionAccessStatus
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var copiedNotice by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.96f)),
            border = BorderStroke(1.dp, CardSurface),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_nequi_payment")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalanceWallet,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Pago mensual por Nequi",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ActiveGreen.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ActiveGreen.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = planValue,
                            color = ActiveGreen,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("tv_plan_price")
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF210022),
                    border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.qr_nequi),
                        contentDescription = "Código QR Nequi de $nequiHolder",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp, max = 310.dp)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .testTag("img_qr_nequi")
                    )
                }

                HorizontalDivider(color = CardSurface)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.paywall_nequi_holder_label),
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                        Text(
                            text = nequiHolder,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.paywall_nequi_number_label),
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                        Text(
                            text = nequiNumber,
                            color = CyberCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            letterSpacing = 1.sp,
                            modifier = Modifier.testTag("tv_nequi_number")
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    FilledTonalButton(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(nequiNumber))
                            copiedNotice = true
                            Toast.makeText(
                                context,
                                "Número Nequi $nequiNumber copiado",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = CardSurface,
                            contentColor = CyberCyan
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("btn_copy_nequi")
                    ) {
                        Icon(
                            imageVector = if (copiedNotice) Icons.Default.CheckCircle else Icons.Default.ContentCopy,
                            contentDescription = stringResource(R.string.paywall_copy_nequi_button),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (copiedNotice) "Copiado" else stringResource(R.string.paywall_copy_nequi_button),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                AnimatedVisibility(visible = copiedNotice) {
                    Text(
                        text = stringResource(R.string.paywall_copied_nequi_feedback),
                        color = ActiveGreen,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Button(
            onClick = {
                openWhatsAppWithProof(
                    context = context,
                    whatsappNumber = whatsappNumber,
                    referenceIdentifier = referenceIdentifier,
                    planValue = planValue,
                    nequiNumber = nequiNumber,
                    nequiHolder = nequiHolder,
                    currentStatus = currentStatus
                )
            },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = ActiveGreen,
                contentColor = DeepSpace
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("btn_send_whatsapp_proof")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.paywall_whatsapp_button),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )
        }
    }
}

private fun openAccessWebPage(context: android.content.Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AccessConfig.ACCESS_WEB_PAGE_URL)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val started = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    if (!started) {
        Toast.makeText(
            context,
            "No se encontró navegador para abrir ${AccessConfig.ACCESS_WEB_PAGE_URL}",
            Toast.LENGTH_LONG
        ).show()
    }
}

private fun openWhatsAppWithProof(
    context: android.content.Context,
    whatsappNumber: String,
    referenceIdentifier: String,
    planValue: String,
    nequiNumber: String,
    nequiHolder: String,
    currentStatus: SubscriptionAccessStatus
) {
    val cleanPhone = whatsappNumber.filter(Char::isDigit).ifEmpty { AccessConfig.WHATSAPP_NUMBER }
    val message = buildString {
        appendLine("Hola, envío comprobante de pago Nequi para obtener mi Código de Acceso de GPS ANTHI.")
        appendLine("Referencia / código: $referenceIdentifier")
        appendLine("Estado actual en app: ${currentStatus.displayLabel}")
        appendLine("Plan: $planValue")
        appendLine("Consignación Nequi: $nequiNumber ($nequiHolder)")
        append("Adjunto mi captura de comprobante:")
    }
    val uri = Uri.parse("https://wa.me/$cleanPhone?text=${Uri.encode(message)}")
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val started = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    if (!started) {
        Toast.makeText(
            context,
            "No se encontró WhatsApp o navegador para abrir el enlace.",
            Toast.LENGTH_LONG
        ).show()
    }
}
