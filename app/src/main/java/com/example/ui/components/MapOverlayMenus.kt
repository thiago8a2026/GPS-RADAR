package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SavedLocation
import com.example.navigation.CoverageRadiusOption
import com.example.navigation.OsmPlaceResult
import com.example.navigation.RouteTraversalMode
import com.example.service.SpoofEngineMode
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CriticalRed
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.ControlTabMode
import com.example.ui.viewmodel.GpsAnthiUiState
import java.util.Locale

enum class BottomMenuPanel {
    NONE,
    FIXED_POINTS,
    ROUTE
}

@Composable
fun TopCompactSearchAndModeBar(
    query: String,
    isSearching: Boolean,
    chipLabel: String,
    statusDotColor: androidx.compose.ui.graphics.Color,
    isStatusMenuOpen: Boolean,
    onQueryChanged: (String) -> Unit,
    onSearchClicked: () -> Unit,
    onToggleStatusMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.testTag("place_search_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.93f)),
        border = BorderStroke(1.dp, if (isStatusMenuOpen) CyberCyan.copy(alpha = 0.65f) else CardSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChanged,
                placeholder = {
                    Text(
                        text = "Buscar lugar (ej. Parque San Pío)",
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchClicked() }),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChanged("") },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Limpiar búsqueda",
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyberCyan,
                    unfocusedBorderColor = CardSurface,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = CyberCyan
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("et_place_query")
            )

            FilledTonalIconButton(
                onClick = onSearchClicked,
                enabled = !isSearching,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = CyberCyan.copy(alpha = 0.2f),
                    contentColor = CyberCyan
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("btn_search_place")
            ) {
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = CyberCyan
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Buscar lugar"
                    )
                }
            }

            Surface(
                onClick = onToggleStatusMenu,
                shape = RoundedCornerShape(12.dp),
                color = if (isStatusMenuOpen) CyberCyan.copy(alpha = 0.18f) else CardSurface.copy(alpha = 0.9f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isStatusMenuOpen) CyberCyan else statusDotColor.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("btn_status_mode_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Text(
                        text = chipLabel,
                        color = if (isStatusMenuOpen) CyberCyan else TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = if (isStatusMenuOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isStatusMenuOpen) "Ocultar estado y modo" else "Mostrar estado y modo",
                        tint = if (isStatusMenuOpen) CyberCyan else TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun OfflineFixedGpsPill(
    isSimulating: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = if (isSimulating) ActiveGreen else WarningAmber
    Surface(
        shape = RoundedCornerShape(50),
        color = DeepSpace.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
        modifier = modifier.testTag("badge_offline_gps_fixed")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = "Sin conexión a internet",
                tint = accent,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "Modo Offline - GPS Fijo",
                color = TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun StatusAndModePopoverCard(
    uiState: GpsAnthiUiState,
    userEmail: String,
    isAdmin: Boolean,
    subscriptionExpiry: String?,
    onEngineModeSelected: (SpoofEngineMode) -> Unit,
    onVerifyRootClicked: () -> Unit,
    onOpenDeveloperOptionsClicked: () -> Unit,
    onRefreshXposedClicked: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onSignOutClicked: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val xposedColor = when {
        uiState.xposedStatus.isModuleActive -> ActiveGreen
        uiState.xposedStatus.isWorldReadableSupported -> CyberCyan
        else -> WarningAmber
    }

    Card(
        modifier = modifier.testTag("card_status_mode_popover"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.97f)),
        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "GPS ANTHI",
                        style = MaterialTheme.typography.titleSmall,
                        color = CyberCyan,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (isAdmin) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ActiveGreen.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, ActiveGreen.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "ADMIN",
                                color = ActiveGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .testTag("badge_admin_role")
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onRefreshXposedClicked,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_refresh_xposed")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Actualizar estado LSPosed",
                        tint = CyberCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cerrar menú de estado",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = DeepSpace.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(xposedColor)
                        )
                        Text(
                            text = uiState.xposedStatus.frameworkLabel,
                            color = xposedColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("tv_xposed_status")
                        )
                    }

                    Text(
                        text = uiState.activeEngineLabel,
                        color = if (uiState.isSimulating) CyberCyan else TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.testTag("tv_service_status")
                    )

                    Text(
                        text = uiState.spoofStatusText,
                        color = if (uiState.isSimulating) ActiveGreen else TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.testTag("tv_spoof_state")
                    )

                    uiState.gpsAlignment?.summary?.let { summary ->
                        Text(
                            text = summary,
                            color = if (uiState.gpsAlignment.isFullyAligned) ActiveGreen else TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Text(
                text = "Selector de modo",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpoofEngineMode.entries.forEach { mode ->
                    val selected = uiState.engineMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onEngineModeSelected(mode) },
                        label = {
                            Text(
                                text = mode.shortLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyberCyan.copy(alpha = 0.22f),
                            selectedLabelColor = CyberCyan
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = CardSurface,
                            selectedBorderColor = CyberCyan
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("chip_engine_${mode.name.lowercase(Locale.US)}")
                    )
                }
            }

            if (uiState.engineMode == SpoofEngineMode.ROOT_SU && !uiState.rootDiagnostics.isGranted) {
                OutlinedButton(
                    onClick = onVerifyRootClicked,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WarningAmber),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_verify_root_su")
                ) {
                    Text("Solicitar / Reintentar Root (su)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            } else if (uiState.engineMode == SpoofEngineMode.STANDARD_MOCK && uiState.requiresMockAppSelection) {
                OutlinedButton(
                    onClick = onOpenDeveloperOptionsClicked,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WarningAmber),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("btn_open_dev_options")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Abrir Opciones de desarrollador", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (userEmail.isNotBlank() || isAdmin) {
                HorizontalDivider(color = CardSurface)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val accountText = when {
                            isAdmin -> "Admin: $userEmail"
                            !subscriptionExpiry.isNullOrBlank() -> "$userEmail • Vence: $subscriptionExpiry"
                            else -> userEmail
                        }
                        Text(
                            text = accountText,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("tv_active_account_line")
                        )
                    }

                    if (isAdmin) {
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onOpenAdminPanel()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ActiveGreen.copy(alpha = 0.18f),
                                contentColor = ActiveGreen
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_open_admin_panel")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Admin", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (userEmail.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onSignOutClicked()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, CardSurface),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_sign_out_access")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription = "Salir o cambiar cuenta",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Salir", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaceSearchResultsCard(
    isSearching: Boolean,
    results: List<OsmPlaceResult>,
    errorMessage: String?,
    onSelectResult: (OsmPlaceResult, Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.testTag("card_place_search_results"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.97f)),
        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isSearching) "Buscando en OpenStreetMap…" else "Lugares encontrados",
                    style = MaterialTheme.typography.labelLarge,
                    color = CyberCyan,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_close_search_results")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cerrar resultados",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (isSearching) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = CyberCyan
                    )
                    Text(
                        text = "Consultando OpenStreetMap…",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            } else if (results.isEmpty() && errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = WarningAmber,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    items(results, key = { it.id }) { place ->
                        HorizontalDivider(color = CardSurface.copy(alpha = 0.7f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable { onSelectResult(place, false) }
                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                                .testTag("search_result_${place.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Place,
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = place.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (place.subtitle.isNotBlank()) {
                                    Text(
                                        text = place.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onSelectResult(place, true) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("btn_save_search_result_${place.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BookmarkAdd,
                                    contentDescription = "Ir y guardar ${place.title}",
                                    tint = ActiveGreen,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DrawingActiveBanner(
    canUndo: Boolean,
    hasPoints: Boolean,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DeepSpace.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, CyberCyan),
        modifier = modifier
            .fillMaxWidth()
            .testTag("banner_drawing_route_active")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Draw,
                contentDescription = null,
                tint = CyberCyan,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Desliza tu dedo para dibujar",
                color = CyberCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.size(42.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Deshacer trazo",
                    tint = if (canUndo) TextPrimary else TextSecondary.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onClear,
                enabled = hasPoints,
                modifier = Modifier.size(42.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Limpiar ruta",
                    tint = if (hasPoints) CriticalRed else TextSecondary.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
            FilledTonalButton(
                onClick = onFinish,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = ActiveGreen.copy(alpha = 0.22f),
                    contentColor = ActiveGreen
                ),
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .testTag("btn_finish_drawing_banner")
            ) {
                Text("Listo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun MapQuickControls(
    onZoomInClicked: () -> Unit,
    onZoomOutClicked: () -> Unit,
    onRecenterClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalIconButton(
            onClick = onZoomInClicked,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = DarkSurface.copy(alpha = 0.92f),
                contentColor = CyberCyan
            ),
            modifier = Modifier
                .size(48.dp)
                .testTag("btn_zoom_in")
        ) {
            Icon(Icons.Default.Add, contentDescription = "Acercar mapa")
        }

        FilledTonalIconButton(
            onClick = onZoomOutClicked,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = DarkSurface.copy(alpha = 0.92f),
                contentColor = CyberCyan
            ),
            modifier = Modifier
                .size(48.dp)
                .testTag("btn_zoom_out")
        ) {
            Icon(Icons.Default.Remove, contentDescription = "Alejar mapa")
        }

        FilledTonalIconButton(
            onClick = onRecenterClicked,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = CyberCyan,
                contentColor = DeepSpace
            ),
            modifier = Modifier
                .size(48.dp)
                .testTag("btn_recenter_pin")
        ) {
            Icon(Icons.Default.MyLocation, contentDescription = "Centrar mapa en pin")
        }
    }
}

@Composable
fun FixedPointsPanel(
    uiState: GpsAnthiUiState,
    onQuickSaveNameChanged: (String) -> Unit,
    onConfirmQuickSave: () -> Unit,
    onGoToSavedPlace: (SavedLocation) -> Unit,
    onStartRenamePlace: (SavedLocation) -> Unit,
    onDeleteSavedPlace: (SavedLocation) -> Unit,
    onOpenSavedPlacesSheet: () -> Unit,
    onControlModeChanged: (ControlTabMode) -> Unit,
    onCoverageRadiusSelected: (CoverageRadiusOption) -> Unit,
    onToggleManualCoordinates: () -> Unit,
    onLatInputChanged: (String) -> Unit,
    onLngInputChanged: (String) -> Unit,
    onApplyCoordinatesClicked: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAdvancedOptions by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = modifier.testTag("panel_fixed_points"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.96f)),
        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bookmarks,
                        contentDescription = null,
                        tint = CyberCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Puntos fijos (${uiState.savedPlaces.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (uiState.savedPlaces.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            onClose()
                            onOpenSavedPlacesSheet()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("btn_saved_places_shortcut")
                    ) {
                        Text("Ver todo", fontSize = 12.sp, color = CyberCyan)
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cerrar puntos fijos",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = "Pin actual: ${uiState.activePlaceName ?: "Ubicación seleccionada en mapa"}",
                color = TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.quickSaveNameInput,
                    onValueChange = onQuickSaveNameChanged,
                    placeholder = {
                        Text(
                            text = "Nombre (ej. Parque San Pío)",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (uiState.quickSaveNameInput.trim().isNotEmpty()) {
                                onConfirmQuickSave()
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberCyan,
                        unfocusedBorderColor = CardSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = CyberCyan
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("et_quick_save_inline")
                )

                Button(
                    onClick = onConfirmQuickSave,
                    enabled = uiState.quickSaveNameInput.trim().isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ActiveGreen,
                        contentColor = DeepSpace
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 50.dp)
                        .testTag("btn_save_inline_place")
                ) {
                    Icon(
                        imageVector = Icons.Default.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Guardar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (uiState.savedPlaces.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DeepSpace.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, CardSurface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Toca el mapa o busca un lugar arriba y escribe un nombre aquí para guardarlo.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 172.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(uiState.savedPlaces, key = { it.id }) { place ->
                        Surface(
                            onClick = { onGoToSavedPlace(place) },
                            shape = RoundedCornerShape(12.dp),
                            color = DeepSpace.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, CardSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("saved_place_quick_${place.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Place,
                                    contentDescription = null,
                                    tint = CyberCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = place.title,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (place.address.isNotBlank()) {
                                        Text(
                                            text = place.address,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onStartRenamePlace(place) },
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Renombrar ${place.title}",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteSavedPlace(place) },
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Eliminar ${place.title}",
                                        tint = CriticalRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showAdvancedOptions = !showAdvancedOptions }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Radio de cobertura / Coordenadas (opcional)",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = if (showAdvancedOptions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = showAdvancedOptions) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = uiState.controlMode == ControlTabMode.FIXED_POINT,
                            onClick = { onControlModeChanged(ControlTabMode.FIXED_POINT) },
                            label = { Text("Pin fijo", fontSize = 11.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                        )
                        FilterChip(
                            selected = uiState.controlMode == ControlTabMode.COVERAGE_RADIUS,
                            onClick = { onControlModeChanged(ControlTabMode.COVERAGE_RADIUS) },
                            label = { Text("Radio", fontSize = 11.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                        )
                    }

                    if (uiState.controlMode == ControlTabMode.COVERAGE_RADIUS) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CoverageRadiusOption.entries.forEach { option ->
                                val isSelected = uiState.selectedCoverageRadius == option
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { onCoverageRadiusSelected(option) },
                                    label = { Text(option.label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .testTag("btn_radius_${option.meters}")
                                )
                            }
                        }
                    }

                    ManualCoordinatesRow(
                        expanded = uiState.showManualCoordinates,
                        enabled = !(uiState.isSimulating && uiState.controlMode == ControlTabMode.COVERAGE_RADIUS),
                        latInput = uiState.latInput,
                        lngInput = uiState.lngInput,
                        coordinateError = uiState.coordinateError,
                        onToggle = onToggleManualCoordinates,
                        onLatInputChanged = onLatInputChanged,
                        onLngInputChanged = onLngInputChanged,
                        onApplyCoordinatesClicked = onApplyCoordinatesClicked
                    )
                }
            }
        }
    }
}

@Composable
fun RoutePlannerPanel(
    uiState: GpsAnthiUiState,
    onStartDrawingOnMap: () -> Unit,
    onUndoDrawnRoute: () -> Unit,
    onClearRoute: () -> Unit,
    onTraversalModeChanged: (RouteTraversalMode) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onSetPointA: () -> Unit,
    onSetPointB: () -> Unit,
    onOpenSavedPlacesSheet: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showOsrmPoints by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = modifier.testTag("panel_route"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.96f)),
        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 350.dp)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Route,
                        contentDescription = null,
                        tint = CyberCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Ruta en mapa",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cerrar menú de ruta",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartDrawingOnMap,
                    enabled = !uiState.isSimulating,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberCyan,
                        contentColor = DeepSpace
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_toggle_draw_route")
                ) {
                    Icon(
                        imageVector = Icons.Default.Draw,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (uiState.isDrawingRoute) "Dibujando…" else "Dibujar con el dedo",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onUndoDrawnRoute,
                    enabled = !uiState.isSimulating && uiState.canUndoDrawnRoute,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_undo_drawn_route")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Deshacer trazo",
                        modifier = Modifier.size(17.dp)
                    )
                }

                OutlinedButton(
                    onClick = onClearRoute,
                    enabled = !uiState.isSimulating && uiState.routePoints.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.routePoints.isNotEmpty()) CriticalRed.copy(alpha = 0.65f) else CardSurface
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CriticalRed),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_clear_route")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Limpiar trazo",
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Limpiar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.DirectionsCar,
                    contentDescription = null,
                    tint = CyberCyan,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${uiState.speedKmh.toInt()} km/h",
                    color = CyberCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(8.dp))
                Slider(
                    value = uiState.speedKmh,
                    onValueChange = onSpeedChanged,
                    valueRange = 5f..80f,
                    colors = SliderDefaults.colors(
                        thumbColor = CyberCyan,
                        activeTrackColor = CyberCyan
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("slider_route_speed")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val options = listOf(
                    RouteTraversalMode.ROUND_TRIP to "Devolverse",
                    RouteTraversalMode.LOOP to "Bucle",
                    RouteTraversalMode.ONE_WAY to "Solo ida"
                )
                options.forEach { (mode, label) ->
                    FilterChip(
                        selected = uiState.traversalMode == mode,
                        onClick = { onTraversalModeChanged(mode) },
                        enabled = !uiState.isSimulating,
                        label = {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ActiveGreen.copy(alpha = 0.22f),
                            selectedLabelColor = ActiveGreen
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("chip_traversal_${mode.name.lowercase(Locale.US)}")
                    )
                }
            }

            if (uiState.isCalculatingRoute) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = CyberCyan)
                    Text("Calculando ruta por calles…", color = TextSecondary, fontSize = 11.sp)
                }
            } else if (uiState.routePoints.size >= 2) {
                val km = uiState.routeDistanceMeters / 1000.0
                Text(
                    text = "${uiState.routeSourceLabel ?: "Ruta"} • ${String.format(Locale.US, "%.2f km", km)} (${uiState.routePoints.size} pts)",
                    color = ActiveGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showOsrmPoints = !showOsrmPoints }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Ruta automática por calles (A → B)",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = if (showOsrmPoints) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = showOsrmPoints) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSetPointA,
                            enabled = !uiState.isSimulating,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_set_point_a")
                        ) {
                            Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Fijar A", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = onSetPointB,
                            enabled = !uiState.isSimulating,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ActiveGreen.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ActiveGreen),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_set_point_b")
                        ) {
                            Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Fijar B y OSRM", fontSize = 12.sp)
                        }
                    }

                    TextButton(
                        onClick = onOpenSavedPlacesSheet,
                        modifier = Modifier
                            .align(Alignment.End)
                            .heightIn(min = 40.dp)
                            .testTag("btn_route_pick_saved")
                    ) {
                        Text("Elegir A/B desde guardados", fontSize = 11.sp, color = CyberCyan)
                    }
                }
            }
        }
    }
}

@Composable
fun BottomActionDock(
    uiState: GpsAnthiUiState,
    activeMenu: BottomMenuPanel,
    onToggleFixedPointsMenu: () -> Unit,
    onToggleRouteMenu: () -> Unit,
    onPlayClicked: () -> Unit,
    onStopClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (uiState.isSimulating) ActiveGreen.copy(alpha = 0.7f) else CardSurface

    Card(
        modifier = modifier.testTag("bottom_control_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.94f)),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(visible = uiState.isSimulating || !uiState.feedbackMessage.isNullOrBlank()) {
                val statusMessage = uiState.feedbackMessage ?: uiState.spoofStatusText
                val isErrorOrNotice = !uiState.feedbackMessage.isNullOrBlank()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isErrorOrNotice) WarningAmber else ActiveGreen)
                    )
                    Text(
                        text = statusMessage,
                        color = if (isErrorOrNotice) WarningAmber else ActiveGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val fixedSelected = activeMenu == BottomMenuPanel.FIXED_POINTS
                FilledTonalButton(
                    onClick = onToggleFixedPointsMenu,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (fixedSelected) CyberCyan.copy(alpha = 0.24f) else CardSurface,
                        contentColor = if (fixedSelected) CyberCyan else TextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_menu_fixed_points")
                ) {
                    BadgedBox(
                        badge = {
                            if (uiState.savedPlaces.isNotEmpty()) {
                                Badge(
                                    containerColor = CyberCyan,
                                    contentColor = DeepSpace
                                ) {
                                    Text(
                                        text = if (uiState.savedPlaces.size > 99) "99+" else uiState.savedPlaces.size.toString(),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bookmarks,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Puntos fijos",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                val routeSelected = activeMenu == BottomMenuPanel.ROUTE || uiState.isDrawingRoute
                val hasRouteReady = uiState.routePoints.size >= 2
                FilledTonalButton(
                    onClick = onToggleRouteMenu,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = when {
                            routeSelected -> CyberCyan.copy(alpha = 0.24f)
                            hasRouteReady -> ActiveGreen.copy(alpha = 0.16f)
                            else -> CardSurface
                        },
                        contentColor = when {
                            routeSelected -> CyberCyan
                            hasRouteReady -> ActiveGreen
                            else -> TextPrimary
                        }
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_menu_route")
                ) {
                    Icon(
                        imageVector = Icons.Default.Route,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasRouteReady) "Ruta •" else "Ruta",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPlayClicked,
                    enabled = !uiState.isSimulating,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ActiveGreen,
                        contentColor = DeepSpace,
                        disabledContainerColor = ActiveGreen.copy(alpha = 0.24f),
                        disabledContentColor = TextSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_play")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }

                FilledTonalButton(
                    onClick = onStopClicked,
                    enabled = uiState.isSimulating,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = CriticalRed,
                        contentColor = TextPrimary,
                        disabledContainerColor = CardSurface,
                        disabledContentColor = TextSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_stop")
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Stop", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ManualCoordinatesRow(
    expanded: Boolean,
    enabled: Boolean,
    latInput: String,
    lngInput: String,
    coordinateError: String?,
    onToggle: () -> Unit,
    onLatInputChanged: (String) -> Unit,
    onLngInputChanged: (String) -> Unit,
    onApplyCoordinatesClicked: () -> Unit
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CyberCyan,
        unfocusedBorderColor = CardSurface,
        focusedLabelColor = CyberCyan,
        unfocusedLabelColor = TextSecondary,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = CyberCyan,
        errorBorderColor = CriticalRed,
        errorLabelColor = CriticalRed
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .testTag("btn_toggle_manual_coords"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Coordenadas manuales (avanzado)",
                fontSize = 11.sp,
                color = TextSecondary
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = latInput,
                        onValueChange = onLatInputChanged,
                        label = { Text("Latitud") },
                        singleLine = true,
                        enabled = enabled,
                        isError = coordinateError != null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Next
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("et_lat")
                    )
                    OutlinedTextField(
                        value = lngInput,
                        onValueChange = onLngInputChanged,
                        label = { Text("Longitud") },
                        singleLine = true,
                        enabled = enabled,
                        isError = coordinateError != null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { onApplyCoordinatesClicked() }),
                        colors = fieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("et_lng")
                    )
                }

                if (coordinateError != null) {
                    Text(
                        text = coordinateError,
                        color = CriticalRed,
                        fontSize = 11.sp
                    )
                }

                if (enabled) {
                    OutlinedButton(
                        onClick = onApplyCoordinatesClicked,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("btn_apply_coords")
                    ) {
                        Text("Ir a coordenadas", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
