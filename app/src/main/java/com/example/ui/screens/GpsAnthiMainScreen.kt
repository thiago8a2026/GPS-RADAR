package com.example.ui.screens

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SavedLocation
import com.example.navigation.CoverageRadiusOption
import com.example.navigation.LatLngPoint
import com.example.navigation.OsmPlaceResult
import com.example.navigation.RouteTraversalMode
import com.example.service.SpoofEngineMode
import com.example.ui.components.OsmMapView
import com.example.ui.components.QuickSavePlaceDialog
import com.example.ui.components.RenameSavedPlaceDialog
import com.example.ui.components.SavedPlacesBottomSheet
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

@Composable
fun GpsAnthiMainScreen(
    uiState: GpsAnthiUiState,
    userEmail: String = "",
    isAdmin: Boolean = false,
    subscriptionExpiry: String? = null,
    onOpenAdminPanel: () -> Unit = {},
    onSignOutClicked: () -> Unit = {},
    onRefreshXposedClicked: () -> Unit,
    onPlaceQueryChanged: (String) -> Unit,
    onSearchPlacesClicked: () -> Unit,
    onDismissSearchResults: () -> Unit,
    onSelectSearchResult: (OsmPlaceResult, Boolean) -> Unit,
    onQuickSavePlaceClicked: () -> Unit,
    onOpenQuickSaveDialog: () -> Unit,
    onQuickSaveNameChanged: (String) -> Unit,
    onConfirmQuickSaveDialog: () -> Unit,
    onDismissQuickSaveDialog: () -> Unit,
    onOpenSavedPlacesSheet: () -> Unit,
    onCloseSavedPlacesSheet: () -> Unit,
    onSavedPlacesFilterChanged: (String) -> Unit,
    onGoToSavedPlace: (SavedLocation) -> Unit,
    onUseSavedPlaceAsOrigin: (SavedLocation) -> Unit,
    onUseSavedPlaceAsDestination: (SavedLocation) -> Unit,
    onStartRenamePlace: (SavedLocation) -> Unit,
    onRenamePlaceInputChanged: (String) -> Unit,
    onConfirmRenamePlace: () -> Unit,
    onDismissRenameDialog: () -> Unit,
    onDeleteSavedPlace: (SavedLocation) -> Unit,
    onToggleManualCoordinates: () -> Unit,
    onEngineModeSelected: (SpoofEngineMode) -> Unit,
    onVerifyRootClicked: () -> Unit,
    onOpenDeveloperOptionsClicked: () -> Unit,
    onControlModeChanged: (ControlTabMode) -> Unit,
    onCoverageRadiusSelected: (CoverageRadiusOption) -> Unit,
    onLatInputChanged: (String) -> Unit,
    onLngInputChanged: (String) -> Unit,
    onApplyCoordinatesClicked: () -> Unit,
    onToggleDrawingRoute: () -> Unit,
    onUndoDrawnRoute: () -> Unit,
    onDrawStrokeStart: (LatLngPoint) -> Unit,
    onDrawStrokeMove: (LatLngPoint) -> Unit,
    onDrawStrokeEnd: () -> Unit,
    onSetPointA: () -> Unit,
    onSetPointB: () -> Unit,
    onCalculateRoadRoute: () -> Unit,
    onClearRoute: () -> Unit,
    onTraversalModeChanged: (RouteTraversalMode) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onPinMoved: (LatLngPoint, Boolean) -> Unit,
    onRecenterClicked: () -> Unit,
    onZoomInClicked: () -> Unit,
    onZoomOutClicked: () -> Unit,
    onZoomChangedFromMap: (Double) -> Unit,
    onPlayClicked: () -> Unit,
    onStopClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val showCoverageOverlay = uiState.controlMode == ControlTabMode.COVERAGE_RADIUS

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Mapa OpenStreetMap (osmdroid) a pantalla completa
        OsmMapView(
            targetPoint = uiState.targetPoint,
            routePoints = if (uiState.controlMode == ControlTabMode.ROAD_ROUTE) uiState.routePoints else emptyList(),
            pointA = if (uiState.controlMode == ControlTabMode.ROAD_ROUTE) uiState.pointA else null,
            pointB = if (uiState.controlMode == ControlTabMode.ROAD_ROUTE) uiState.pointB else null,
            coverageCenter = if (showCoverageOverlay) uiState.coverageCenter else null,
            coverageRadiusMeters = if (showCoverageOverlay) uiState.selectedCoverageRadius.meters else 0,
            zoomLevel = uiState.zoomLevel,
            recenterNonce = uiState.recenterNonce,
            isSimulating = uiState.isSimulating,
            isDrawingRoute = uiState.isDrawingRoute && uiState.controlMode == ControlTabMode.ROAD_ROUTE,
            onPinMoved = onPinMoved,
            onDrawStrokeStart = onDrawStrokeStart,
            onDrawStrokeMove = onDrawStrokeMove,
            onDrawStrokeEnd = onDrawStrokeEnd,
            onZoomChanged = onZoomChangedFromMap,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Barra superior flotante: Estado + Buscador por nombre de lugar + Resultados OSM
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TopStatusCard(
                xposedLabel = uiState.xposedStatus.frameworkLabel,
                isXposedActive = uiState.xposedStatus.isModuleActive,
                isWorldReadableReady = uiState.xposedStatus.isWorldReadableSupported,
                alignmentSummary = uiState.gpsAlignment?.summary,
                isAligned = uiState.gpsAlignment?.isFullyAligned == true,
                userEmail = userEmail,
                isAdmin = isAdmin,
                subscriptionExpiry = subscriptionExpiry,
                onOpenAdminPanel = onOpenAdminPanel,
                onSignOutClicked = onSignOutClicked,
                onRefreshXposedClicked = onRefreshXposedClicked,
                modifier = Modifier.fillMaxWidth()
            )

            PlaceSearchAndSaveBar(
                query = uiState.placeQuery,
                savedCount = uiState.savedPlaces.size,
                isSearching = uiState.isSearchingPlaces,
                onQueryChanged = onPlaceQueryChanged,
                onSearchClicked = {
                    focusManager.clearFocus()
                    onSearchPlacesClicked()
                },
                onQuickSaveClicked = {
                    focusManager.clearFocus()
                    onQuickSavePlaceClicked()
                },
                onOpenSavedPlaces = {
                    focusManager.clearFocus()
                    onOpenSavedPlacesSheet()
                },
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(visible = uiState.hasSearchedPlaces || uiState.isSearchingPlaces) {
                PlaceSearchResultsCard(
                    isSearching = uiState.isSearchingPlaces,
                    results = uiState.searchResults,
                    errorMessage = uiState.searchError,
                    onSelectResult = { result, save ->
                        focusManager.clearFocus()
                        onSelectSearchResult(result, save)
                    },
                    onDismiss = onDismissSearchResults,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedVisibility(visible = uiState.isDrawingRoute) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DeepSpace.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, CyberCyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("banner_drawing_route_active")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Draw,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Dibujo libre activo: desliza tu dedo para trazar",
                            color = CyberCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = onToggleDrawingRoute,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ActiveGreen.copy(alpha = 0.2f),
                                contentColor = ActiveGreen
                            ),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("btn_finish_drawing_banner")
                        ) {
                            Text("Listo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 3. Panel inferior flotante + controles rápidos de mapa
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.End
        ) {
            MapQuickControls(
                onZoomInClicked = onZoomInClicked,
                onZoomOutClicked = onZoomOutClicked,
                onRecenterClicked = onRecenterClicked
            )

            Spacer(modifier = Modifier.height(10.dp))

            BottomControlCard(
                uiState = uiState,
                onOpenQuickSaveDialog = onOpenQuickSaveDialog,
                onOpenSavedPlacesSheet = onOpenSavedPlacesSheet,
                onToggleManualCoordinates = onToggleManualCoordinates,
                onEngineModeSelected = onEngineModeSelected,
                onVerifyRootClicked = onVerifyRootClicked,
                onOpenDeveloperOptionsClicked = onOpenDeveloperOptionsClicked,
                onControlModeChanged = onControlModeChanged,
                onCoverageRadiusSelected = onCoverageRadiusSelected,
                onLatInputChanged = onLatInputChanged,
                onLngInputChanged = onLngInputChanged,
                onApplyCoordinatesClicked = {
                    focusManager.clearFocus()
                    onApplyCoordinatesClicked()
                },
                onToggleDrawingRoute = onToggleDrawingRoute,
                onUndoDrawnRoute = onUndoDrawnRoute,
                onSetPointA = onSetPointA,
                onSetPointB = onSetPointB,
                onCalculateRoadRoute = onCalculateRoadRoute,
                onClearRoute = onClearRoute,
                onTraversalModeChanged = onTraversalModeChanged,
                onSpeedChanged = onSpeedChanged,
                onPlayClicked = {
                    focusManager.clearFocus()
                    onPlayClicked()
                },
                onStopClicked = {
                    focusManager.clearFocus()
                    onStopClicked()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 4. BottomSheet y diálogos para lugares guardados
        if (uiState.isSavedPlacesSheetOpen) {
            SavedPlacesBottomSheet(
                savedPlaces = uiState.savedPlaces,
                filterQuery = uiState.savedPlacesFilter,
                isSimulating = uiState.isSimulating,
                onFilterQueryChanged = onSavedPlacesFilterChanged,
                onSaveCurrentPinClicked = {
                    onCloseSavedPlacesSheet()
                    onOpenQuickSaveDialog()
                },
                onGoToPlace = onGoToSavedPlace,
                onUseAsOrigin = onUseSavedPlaceAsOrigin,
                onUseAsDestination = onUseSavedPlaceAsDestination,
                onRenamePlace = onStartRenamePlace,
                onDeletePlace = onDeleteSavedPlace,
                onDismiss = onCloseSavedPlacesSheet
            )
        }

        if (uiState.isQuickSaveDialogOpen) {
            QuickSavePlaceDialog(
                nameInput = uiState.quickSaveNameInput,
                onNameChanged = onQuickSaveNameChanged,
                onConfirm = onConfirmQuickSaveDialog,
                onDismiss = onDismissQuickSaveDialog
            )
        }

        val renameTarget = uiState.placeToRename
        if (renameTarget != null) {
            RenameSavedPlaceDialog(
                currentTitle = renameTarget.title,
                inputValue = uiState.renamePlaceInput,
                onInputChanged = onRenamePlaceInputChanged,
                onConfirm = onConfirmRenamePlace,
                onDismiss = onDismissRenameDialog
            )
        }
    }
}

@Composable
private fun PlaceSearchAndSaveBar(
    query: String,
    savedCount: Int,
    isSearching: Boolean,
    onQueryChanged: (String) -> Unit,
    onSearchClicked: () -> Unit,
    onQuickSaveClicked: () -> Unit,
    onOpenSavedPlaces: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.testTag("place_search_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.95f)),
        border = BorderStroke(1.dp, CardSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                        contentDescription = "Buscar lugar en el mapa"
                    )
                }
            }

            FilledTonalIconButton(
                onClick = onQuickSaveClicked,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = ActiveGreen.copy(alpha = 0.2f),
                    contentColor = ActiveGreen
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("btn_quick_save_place")
            ) {
                Icon(
                    imageVector = Icons.Default.BookmarkAdd,
                    contentDescription = "Guardar lugar actual con este nombre"
                )
            }

            FilledTonalIconButton(
                onClick = onOpenSavedPlaces,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = CardSurface,
                    contentColor = TextPrimary
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("btn_open_saved_places")
            ) {
                BadgedBox(
                    badge = {
                        if (savedCount > 0) {
                            Badge(
                                containerColor = CyberCyan,
                                contentColor = DeepSpace
                            ) {
                                Text(
                                    text = if (savedCount > 99) "99+" else savedCount.toString(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Bookmarks,
                        contentDescription = "Abrir lugares guardados"
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaceSearchResultsCard(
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
private fun TopStatusCard(
    xposedLabel: String,
    isXposedActive: Boolean,
    isWorldReadableReady: Boolean,
    alignmentSummary: String?,
    isAligned: Boolean,
    userEmail: String,
    isAdmin: Boolean,
    subscriptionExpiry: String?,
    onOpenAdminPanel: () -> Unit,
    onSignOutClicked: () -> Unit,
    onRefreshXposedClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val xposedColor = when {
        isXposedActive -> ActiveGreen
        isWorldReadableReady -> CyberCyan
        else -> WarningAmber
    }

    Card(
        modifier = modifier.testTag("top_status_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.94f)),
        border = BorderStroke(1.dp, CardSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "GPS ANTHI",
                            style = MaterialTheme.typography.titleMedium,
                            color = CyberCyan,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isAdmin) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ActiveGreen.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, ActiveGreen.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = "ADMIN",
                                    color = ActiveGreen,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("badge_admin_role")
                                )
                            }
                        }
                    }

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
                            text = xposedLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = xposedColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("tv_xposed_status")
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                if (isAdmin) {
                    FilledTonalButton(
                        onClick = onOpenAdminPanel,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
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
                            contentDescription = "Abrir panel de usuarios",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Admin", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }

                FilledTonalButton(
                    onClick = onRefreshXposedClicked,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = CardSurface,
                        contentColor = CyberCyan
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("btn_refresh_xposed")
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = "Actualizar estado del módulo LSPosed",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "LSPosed", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }

                if (userEmail.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    FilledTonalIconButton(
                        onClick = onSignOutClicked,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = CardSurface,
                            contentColor = TextSecondary
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("btn_sign_out_access")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Cambiar cuenta",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (userEmail.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                val accountLine = when {
                    isAdmin -> "Acceso Todopoderoso: $userEmail"
                    !subscriptionExpiry.isNullOrBlank() -> "Activo: $userEmail • Vence: $subscriptionExpiry"
                    else -> "Activo: $userEmail"
                }
                Text(
                    text = accountLine,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("tv_active_account_line")
                )
            }

            if (alignmentSummary != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = alignmentSummary,
                    fontSize = 11.sp,
                    color = if (isAligned) ActiveGreen.copy(alpha = 0.9f) else CyberCyan.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MapQuickControls(
    onZoomInClicked: () -> Unit,
    onZoomOutClicked: () -> Unit,
    onRecenterClicked: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalIconButton(
            onClick = onZoomInClicked,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = DarkSurface.copy(alpha = 0.94f),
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
                containerColor = DarkSurface.copy(alpha = 0.94f),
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
private fun BottomControlCard(
    uiState: GpsAnthiUiState,
    onOpenQuickSaveDialog: () -> Unit,
    onOpenSavedPlacesSheet: () -> Unit,
    onToggleManualCoordinates: () -> Unit,
    onEngineModeSelected: (SpoofEngineMode) -> Unit,
    onVerifyRootClicked: () -> Unit,
    onOpenDeveloperOptionsClicked: () -> Unit,
    onControlModeChanged: (ControlTabMode) -> Unit,
    onCoverageRadiusSelected: (CoverageRadiusOption) -> Unit,
    onLatInputChanged: (String) -> Unit,
    onLngInputChanged: (String) -> Unit,
    onApplyCoordinatesClicked: () -> Unit,
    onToggleDrawingRoute: () -> Unit,
    onUndoDrawnRoute: () -> Unit,
    onSetPointA: () -> Unit,
    onSetPointB: () -> Unit,
    onCalculateRoadRoute: () -> Unit,
    onClearRoute: () -> Unit,
    onTraversalModeChanged: (RouteTraversalMode) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onPlayClicked: () -> Unit,
    onStopClicked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (uiState.isSimulating) ActiveGreen.copy(alpha = 0.7f) else CardSurface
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

    Card(
        modifier = modifier.testTag("bottom_control_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.95f)),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = uiState.controlMode == ControlTabMode.FIXED_POINT,
                    onClick = { onControlModeChanged(ControlTabMode.FIXED_POINT) },
                    label = { Text("Fijo", fontSize = 12.sp, maxLines = 1) },
                    leadingIcon = {
                        Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyberCyan.copy(alpha = 0.2f),
                        selectedLabelColor = CyberCyan,
                        selectedLeadingIconColor = CyberCyan
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("tab_fixed_point")
                )

                FilterChip(
                    selected = uiState.controlMode == ControlTabMode.COVERAGE_RADIUS,
                    onClick = { onControlModeChanged(ControlTabMode.COVERAGE_RADIUS) },
                    label = { Text("Radio", fontSize = 12.sp, maxLines = 1) },
                    leadingIcon = {
                        Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyberCyan.copy(alpha = 0.2f),
                        selectedLabelColor = CyberCyan,
                        selectedLeadingIconColor = CyberCyan
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("tab_coverage_radius")
                )

                FilterChip(
                    selected = uiState.controlMode == ControlTabMode.ROAD_ROUTE,
                    onClick = { onControlModeChanged(ControlTabMode.ROAD_ROUTE) },
                    label = { Text("Ruta", fontSize = 12.sp, maxLines = 1) },
                    leadingIcon = {
                        Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyberCyan.copy(alpha = 0.2f),
                        selectedLabelColor = CyberCyan,
                        selectedLeadingIconColor = CyberCyan
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("tab_road_route")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            when (uiState.controlMode) {
                ControlTabMode.FIXED_POINT -> {
                    ActivePlaceSummaryCard(
                        placeName = uiState.activePlaceName,
                        placeSubtitle = uiState.activePlaceSubtitle,
                        savedCount = uiState.savedPlaces.size,
                        onSaveCurrentPin = onOpenQuickSaveDialog,
                        onOpenSavedPlaces = onOpenSavedPlacesSheet
                    )

                    ManualCoordinatesCollapsible(
                        expanded = uiState.showManualCoordinates,
                        enabled = true,
                        latInput = uiState.latInput,
                        lngInput = uiState.lngInput,
                        coordinateError = uiState.coordinateError,
                        fieldColors = fieldColors,
                        toggleTag = "btn_toggle_manual_coords",
                        latTag = "et_lat",
                        lngTag = "et_lng",
                        applyTag = "btn_apply_coords",
                        applyLabel = "Centrar pin en coordenadas",
                        onToggle = onToggleManualCoordinates,
                        onLatInputChanged = onLatInputChanged,
                        onLngInputChanged = onLngInputChanged,
                        onApplyCoordinatesClicked = onApplyCoordinatesClicked
                    )
                }

                ControlTabMode.COVERAGE_RADIUS -> {
                    Text(
                        text = "Radio de cobertura: ${uiState.activePlaceName ?: "pin central en el mapa"}",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CoverageRadiusOption.entries.forEach { option ->
                            val isSelected = uiState.selectedCoverageRadius == option
                            FilterChip(
                                selected = isSelected,
                                onClick = { onCoverageRadiusSelected(option) },
                                label = {
                                    Text(
                                        text = option.label,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyberCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = CyberCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = CardSurface,
                                    selectedBorderColor = CyberCyan
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("btn_radius_${option.meters}")
                            )
                        }
                    }

                    val speedKmh = uiState.selectedCoverageRadius.speedMetersPerSecond * 3.6f
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Paso suave: ${
                                String.format(Locale.US, "%.1f", speedKmh)
                            } km/h • cada ${(uiState.selectedCoverageRadius.tickIntervalMs / 1000.0).toInt()} s",
                            color = CyberCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onOpenSavedPlacesSheet,
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text("Lugares", fontSize = 11.sp, color = CyberCyan)
                        }
                    }

                    ManualCoordinatesCollapsible(
                        expanded = uiState.showManualCoordinates,
                        enabled = !uiState.isSimulating,
                        latInput = uiState.latInput,
                        lngInput = uiState.lngInput,
                        coordinateError = uiState.coordinateError,
                        fieldColors = fieldColors,
                        toggleTag = "btn_toggle_manual_coords_radius",
                        latTag = "et_coverage_lat",
                        lngTag = "et_coverage_lng",
                        applyTag = "btn_apply_coverage_center",
                        applyLabel = "Fijar centro manual",
                        onToggle = onToggleManualCoordinates,
                        onLatInputChanged = onLatInputChanged,
                        onLngInputChanged = onLngInputChanged,
                        onApplyCoordinatesClicked = onApplyCoordinatesClicked
                    )
                }

                ControlTabMode.ROAD_ROUTE -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DeepSpace.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, CardSurface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "A: ${uiState.pointAName ?: "Pin"} → B: ${uiState.pointBName ?: "Sin destino"}",
                                fontSize = 11.sp,
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onOpenSavedPlacesSheet,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("btn_route_pick_saved")
                            ) {
                                Text("Guardados", fontSize = 11.sp, color = CyberCyan, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onToggleDrawingRoute,
                            enabled = !uiState.isSimulating,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (uiState.isDrawingRoute) {
                                    CyberCyan
                                } else {
                                    CyberCyan.copy(alpha = 0.16f)
                                },
                                contentColor = if (uiState.isDrawingRoute) DeepSpace else CyberCyan
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1.45f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_toggle_draw_route")
                        ) {
                            Icon(
                                imageVector = if (uiState.isDrawingRoute) Icons.Default.PanTool else Icons.Default.Draw,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (uiState.isDrawingRoute) "Navegar mapa" else "Dibujar con dedo",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = onUndoDrawnRoute,
                            enabled = !uiState.isSimulating && uiState.canUndoDrawnRoute,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_undo_drawn_route")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Deshacer trazo",
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = onClearRoute,
                            enabled = !uiState.isSimulating && uiState.routePoints.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("btn_clear_route")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Limpiar ruta",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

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
                            Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Fijar A", fontSize = 12.sp, maxLines = 1)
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
                            Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Fijar B y OSRM", fontSize = 12.sp, maxLines = 1)
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RouteTraversalMode.entries.forEach { mode ->
                            val chipLabel = when (mode) {
                                RouteTraversalMode.ONE_WAY -> "Solo ida"
                                RouteTraversalMode.ROUND_TRIP -> "Ida y vuelta"
                                RouteTraversalMode.LOOP -> "Bucle"
                            }
                            FilterChip(
                                selected = uiState.traversalMode == mode,
                                onClick = { onTraversalModeChanged(mode) },
                                enabled = !uiState.isSimulating,
                                label = {
                                    Text(
                                        text = chipLabel,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ActiveGreen.copy(alpha = 0.2f),
                                    selectedLabelColor = ActiveGreen
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("chip_traversal_${mode.name.lowercase(Locale.US)}")
                            )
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
                            modifier = Modifier.size(16.dp)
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

                    if (uiState.isCalculatingRoute) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = CyberCyan)
                            Text("Calculando ruta por calles OSM...", color = TextSecondary, fontSize = 12.sp)
                        }
                    } else if (uiState.routePoints.size >= 2) {
                        val km = uiState.routeDistanceMeters / 1000.0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${uiState.routeSourceLabel ?: "Ruta"} • ${String.format(Locale.US, "%.2f km", km)} (${uiState.routePoints.size} pts)",
                                color = ActiveGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!uiState.isSimulating && uiState.routeSourceLabel != "Ruta dibujada a mano") {
                                Spacer(modifier = Modifier.width(6.dp))
                                OutlinedButton(
                                    onClick = onCalculateRoadRoute,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Text("Recalcular", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Modo de operación",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(4.dp))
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
                Spacer(modifier = Modifier.height(6.dp))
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
                    Text("Solicitar / Reintentar permiso Root (su)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            } else if (uiState.engineMode == SpoofEngineMode.STANDARD_MOCK && uiState.requiresMockAppSelection) {
                Spacer(modifier = Modifier.height(6.dp))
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

            Spacer(modifier = Modifier.height(10.dp))

            val playLabel = if (uiState.controlMode == ControlTabMode.COVERAGE_RADIUS) {
                "Iniciar Radio"
            } else {
                "Play"
            }
            val stopLabel = if (uiState.controlMode == ControlTabMode.COVERAGE_RADIUS) {
                "Detener Radio"
            } else {
                "Stop"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onPlayClicked,
                    enabled = !uiState.isSimulating,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ActiveGreen,
                        contentColor = DeepSpace,
                        disabledContainerColor = ActiveGreen.copy(alpha = 0.25f),
                        disabledContentColor = TextSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_play")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = playLabel,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(playLabel, fontWeight = FontWeight.Bold, maxLines = 1)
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
                        contentDescription = stopLabel,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stopLabel, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = DeepSpace.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (uiState.isSimulating) ActiveGreen else TextSecondary)
                        )
                        Text(
                            text = uiState.spoofStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isSimulating) ActiveGreen else TextSecondary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("tv_spoof_state")
                        )
                    }

                    Text(
                        text = uiState.activeEngineLabel,
                        fontSize = 11.sp,
                        color = if (uiState.isSimulating) CyberCyan else TextSecondary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .testTag("tv_service_status")
                    )

                    AnimatedVisibility(visible = uiState.feedbackMessage != null) {
                        Text(
                            text = uiState.feedbackMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = WarningAmber,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivePlaceSummaryCard(
    placeName: String?,
    placeSubtitle: String,
    savedCount: Int,
    onSaveCurrentPin: () -> Unit,
    onOpenSavedPlaces: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DeepSpace.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, CardSurface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_place_summary_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = null,
                    tint = CyberCyan,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = placeName ?: "Pin libre en el mapa",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = placeSubtitle.ifBlank {
                            "Busca un sitio por nombre arriba o mueve el pin en el mapa"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onSaveCurrentPin,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = ActiveGreen.copy(alpha = 0.18f),
                        contentColor = ActiveGreen
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_save_active_pin")
                ) {
                    Icon(
                        imageVector = Icons.Default.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Guardar lugar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onOpenSavedPlaces,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_saved_places_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Default.Bookmarks,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Guardados ($savedCount)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ManualCoordinatesCollapsible(
    expanded: Boolean,
    enabled: Boolean,
    latInput: String,
    lngInput: String,
    coordinateError: String?,
    fieldColors: androidx.compose.material3.TextFieldColors,
    toggleTag: String,
    latTag: String,
    lngTag: String,
    applyTag: String,
    applyLabel: String,
    onToggle: () -> Unit,
    onLatInputChanged: (String) -> Unit,
    onLngInputChanged: (String) -> Unit,
    onApplyCoordinatesClicked: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .testTag(toggleTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Coordenadas manuales (avanzado)",
                fontSize = 11.sp,
                color = TextSecondary,
                fontWeight = FontWeight.Medium
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Ocultar coordenadas" else "Mostrar coordenadas",
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(latTag)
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
                        keyboardActions = KeyboardActions(
                            onDone = { onApplyCoordinatesClicked() }
                        ),
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(lngTag)
                    )
                }

                AnimatedVisibility(visible = coordinateError != null) {
                    Text(
                        text = coordinateError.orEmpty(),
                        color = CriticalRed,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                if (enabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = onApplyCoordinatesClicked,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(applyTag)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(applyLabel, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
