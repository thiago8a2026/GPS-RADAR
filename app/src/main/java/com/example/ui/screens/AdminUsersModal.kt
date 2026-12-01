package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.access.AccessConfig
import com.example.access.AccessDateHelper
import com.example.access.SubscriptionAccessStatus
import com.example.access.UserAccessRecord
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CriticalRed
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.AccessUiState
import com.example.ui.viewmodel.AdminUserFilter
import com.example.ui.viewmodel.AdminUsersUiState

@Composable
fun AdminUsersModal(
    uiState: AccessUiState,
    usersState: AdminUsersUiState,
    adminEmail: String,
    onDismiss: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onFilterChanged: (AdminUserFilter) -> Unit,
    onNewEmailChanged: (String) -> Unit,
    onNewExpiryChanged: (String) -> Unit,
    onNewStatusChanged: (SubscriptionAccessStatus) -> Unit,
    onQuickGenerateDays: (Int) -> Unit,
    onSaveUserClicked: () -> Unit,
    onQuickUpdateUser: (UserAccessRecord, SubscriptionAccessStatus, Int?) -> Unit,
    onDeleteUser: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val todayIso = AccessDateHelper.todayIsoDate()
    val allUsers = (usersState as? AdminUsersUiState.Success)?.users.orEmpty()
    val query = AccessConfig.normalizeEmail(uiState.adminSearchQuery)
    val filteredUsers = allUsers.filter { user ->
        val matchesQuery = query.isEmpty() ||
            user.email.lowercase().contains(query) ||
            user.accessCode.lowercase().contains(query)
        val effective = user.effectiveStatus(todayIso)
        val matchesFilter = when (uiState.adminFilter) {
            AdminUserFilter.ALL -> true
            AdminUserFilter.ACTIVE -> effective == SubscriptionAccessStatus.ACTIVO
            AdminUserFilter.PENDING -> effective == SubscriptionAccessStatus.PENDIENTE
            AdminUserFilter.EXPIRED -> effective == SubscriptionAccessStatus.VENCIDO ||
                effective == SubscriptionAccessStatus.REVOCADO
        }
        matchesQuery && matchesFilter
    }

    val activeCount = allUsers.count { it.effectiveStatus(todayIso) == SubscriptionAccessStatus.ACTIVO }
    val pendingCount = allUsers.count { it.effectiveStatus(todayIso) == SubscriptionAccessStatus.PENDIENTE }
    val expiredCount = allUsers.count { it.effectiveStatus(todayIso) == SubscriptionAccessStatus.VENCIDO }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CyberCyan,
        unfocusedBorderColor = CardSurface,
        focusedLabelColor = CyberCyan,
        unfocusedLabelColor = TextSecondary,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = CyberCyan
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.45f)),
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 20.dp)
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .testTag("dialog_admin_users")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AdminPanelSettings,
                        contentDescription = null,
                        tint = ActiveGreen,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Panel Administrador",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Acceso maestro: $adminEmail",
                            color = ActiveGreen,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cerrar panel administrador",
                            tint = TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Códigos maestros: ADMIN-FAOJ • ADMIN-GAFARO • ADMIN-MAESTRO3",
                    color = CyberCyan,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "Activos: $activeCount • Pendientes: $pendingCount • Vencidos: $expiredCount",
                    color = TextSecondary,
                    fontSize = 11.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Generador rápido de códigos de acceso de cliente
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = DeepSpace.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, CardSurface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Generar código de acceso para cliente",
                                color = CyberCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = uiState.adminNewEmail,
                                onValueChange = onNewEmailChanged,
                                label = { Text("Cliente / nota (opcional)") },
                                singleLine = true,
                                enabled = !uiState.isSavingAdminChange,
                                colors = fieldColors,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1.35f)
                                    .testTag("et_admin_new_email")
                            )
                            OutlinedTextField(
                                value = uiState.adminNewExpiry,
                                onValueChange = onNewExpiryChanged,
                                label = { Text("Vence (YYYY-MM-DD)") },
                                singleLine = true,
                                enabled = !uiState.isSavingAdminChange,
                                colors = fieldColors,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("et_admin_new_expiry")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                15 to "+15d",
                                30 to "1m",
                                60 to "2m",
                                365 to "1a",
                                0 to "Perm"
                            ).forEach { (days, label) ->
                                FilledTonalButton(
                                    onClick = { onQuickGenerateDays(days) },
                                    enabled = !uiState.isSavingAdminChange,
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = CardSurface,
                                        contentColor = CyberCyan
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .testTag("btn_quick_gen_${days}d")
                                ) {
                                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }

                            Button(
                                onClick = onSaveUserClicked,
                                enabled = !uiState.isSavingAdminChange,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CyberCyan,
                                    contentColor = DeepSpace
                                ),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_admin_save_user")
                            ) {
                                Text("Generar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SubscriptionAccessStatus.entries.forEach { status ->
                                val selected = uiState.adminNewStatus == status
                                FilterChip(
                                    selected = selected,
                                    onClick = { onNewStatusChanged(status) },
                                    label = { Text(status.displayLabel, fontSize = 11.sp, maxLines = 1) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = statusColor(status).copy(alpha = 0.22f),
                                        selectedLabelColor = statusColor(status)
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = !uiState.lastGeneratedClientCode.isNullOrBlank()) {
                    val code = uiState.lastGeneratedClientCode.orEmpty()
                    val expiry = uiState.lastGeneratedClientExpiry.orEmpty()
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ActiveGreen.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, ActiveGreen.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("card_generated_code_result")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = code,
                                    color = ActiveGreen,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Vence: $expiry",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(code))
                                    Toast.makeText(context, "Código $code copiado", Toast.LENGTH_SHORT).show()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = CardSurface,
                                    contentColor = CyberCyan
                                ),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("btn_copy_generated_code")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copiar código", modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copiar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }

                            FilledTonalButton(
                                onClick = {
                                    shareCodeViaWhatsApp(context, code, expiry, uiState.lastGeneratedClientLabel.orEmpty())
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = ActiveGreen.copy(alpha = 0.22f),
                                    contentColor = ActiveGreen
                                ),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("btn_share_code_whatsapp")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar por WhatsApp", modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = uiState.adminFeedback != null) {
                    Text(
                        text = uiState.adminFeedback.orEmpty(),
                        color = ActiveGreen,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = uiState.adminSearchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text("Buscar por cliente o código…") },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary)
                    },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AdminUserFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = uiState.adminFilter == filter,
                            onClick = { onFilterChanged(filter) },
                            label = { Text(filter.label, fontSize = 11.sp, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyberCyan.copy(alpha = 0.2f),
                                selectedLabelColor = CyberCyan
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                when (usersState) {
                    AdminUsersUiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CyberCyan)
                        }
                    }

                    is AdminUsersUiState.Error -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = usersState.message,
                                color = CriticalRed,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }

                    is AdminUsersUiState.Success -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (filteredUsers.isEmpty()) {
                                item {
                                    Text(
                                        text = "Aún no hay códigos generados. Usa +7d / +30d / +90d arriba para crear uno.",
                                        color = TextSecondary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            } else {
                                items(filteredUsers, key = { "${it.email}_${it.accessCode}" }) { user ->
                                    AdminUserRow(
                                        user = user,
                                        todayIso = todayIso,
                                        isBusy = uiState.isSavingAdminChange,
                                        onCopyCode = { code ->
                                            clipboardManager.setText(AnnotatedString(code))
                                            Toast.makeText(context, "Código $code copiado", Toast.LENGTH_SHORT).show()
                                        },
                                        onActivate30Days = {
                                            onQuickUpdateUser(user, SubscriptionAccessStatus.ACTIVO, 30)
                                        },
                                        onMarkPending = {
                                            onQuickUpdateUser(user, SubscriptionAccessStatus.PENDIENTE, null)
                                        },
                                        onMarkExpired = {
                                            onQuickUpdateUser(user, SubscriptionAccessStatus.VENCIDO, null)
                                        },
                                        onDelete = {
                                            onDeleteUser(user.email.ifBlank { user.accessCode })
                                        }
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

@Composable
private fun AdminUserRow(
    user: UserAccessRecord,
    todayIso: String,
    isBusy: Boolean,
    onCopyCode: (String) -> Unit,
    onActivate30Days: () -> Unit,
    onMarkPending: () -> Unit,
    onMarkExpired: () -> Unit,
    onDelete: () -> Unit
) {
    val effective = user.effectiveStatus(todayIso)
    val badgeColor = statusColor(effective)
    val daysLeft = AccessDateHelper.daysRemaining(user.expiresAt)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DeepSpace.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, CardSurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = user.email.ifBlank { user.accessCode },
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = badgeColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = effective.displayLabel.uppercase(),
                        color = badgeColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (user.accessCode.isNotBlank()) {
                    IconButton(
                        onClick = { onCopyCode(user.accessCode) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copiar código ${user.accessCode}",
                            tint = CyberCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    enabled = !isBusy,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Eliminar registro ${user.email}",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (user.accessCode.isNotBlank()) {
                Text(
                    text = "Código: ${user.accessCode}",
                    color = CyberCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val expiryInfo = if (user.permanent) {
                "Vigencia: Permanente (sin vencimiento)"
            } else {
                buildString {
                    append("Vence: ${user.expiresAt ?: "Sin fecha"}")
                    if (daysLeft != null) {
                        append(if (daysLeft >= 0) " ($daysLeft días)" else " (hace ${-daysLeft} días)")
                    }
                }
            }
            Text(
                text = expiryInfo,
                color = TextSecondary,
                fontSize = 11.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = onActivate30Days,
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = ActiveGreen.copy(alpha = 0.18f),
                        contentColor = ActiveGreen
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                ) {
                    Text("+30d Código", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onMarkPending,
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WarningAmber),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                ) {
                    Text("Pendiente", fontSize = 11.sp, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onMarkExpired,
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, CriticalRed.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CriticalRed),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                ) {
                    Text("Vencido", fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

private fun shareCodeViaWhatsApp(
    context: android.content.Context,
    code: String,
    expiry: String,
    label: String
) {
    val msg = buildString {
        appendLine("Hola${if (label.isNotBlank() && !label.startsWith("ANTHI-")) " $label" else ""}, aquí tienes tu Código de Acceso para GPS ANTHI:")
        appendLine(code)
        appendLine("Vigencia hasta: $expiry")
        append("Pégalo en la pantalla inicial y pulsa 'Activar acceso'.")
    }
    val intent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://wa.me/?text=${Uri.encode(msg)}")
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, "No se pudo abrir WhatsApp.", Toast.LENGTH_SHORT).show()
    }
}

private fun statusColor(status: SubscriptionAccessStatus) = when (status) {
    SubscriptionAccessStatus.ACTIVO -> ActiveGreen
    SubscriptionAccessStatus.PENDIENTE -> WarningAmber
    SubscriptionAccessStatus.VENCIDO,
    SubscriptionAccessStatus.REVOCADO -> CriticalRed
}
