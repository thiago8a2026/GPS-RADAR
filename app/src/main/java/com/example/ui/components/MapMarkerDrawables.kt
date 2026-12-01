package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.MotionEvent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import com.example.data.model.SavedLocation
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.min
import kotlin.math.roundToInt

private const val COLOR_DEEP_SPACE_BADGE = 0xEB0B101D.toInt()
private const val COLOR_CYBER_CYAN = 0xFF00F0FF.toInt()
private const val COLOR_ACTIVE_GREEN = 0xFF00E676.toInt()
private const val COLOR_TEXT_PRIMARY = 0xFFF1F5F9.toInt()
private const val COLOR_SHADOW = 0x55000000

/**
 * Crea el marcador oficial de GPS ANTHI usando exactamente el ícono satelital
 * (`Icons.Default.SatelliteAlt`) del encabezado/activación dentro de un emblema circular
 * centrado en el punto real.
 */
fun createSavedPlaceLogoDrawable(
    context: Context,
    isSelected: Boolean = false
): BitmapDrawable {
    val metrics = context.resources.displayMetrics
    val density = metrics.density
    val badgeDiameter = 34f * density
    val padding = 5f * density
    val totalSize = (badgeDiameter + padding * 2f).roundToInt().coerceAtLeast(1)

    val bitmap = Bitmap.createBitmap(totalSize, totalSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = totalSize / 2f
    val cy = totalSize / 2f
    val radius = badgeDiameter / 2f
    val accentColor = if (isSelected) COLOR_ACTIVE_GREEN else COLOR_CYBER_CYAN

    // Halo exterior discreto para contraste sobre calles claras del mapa
    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(if (isSelected) 72 else 46, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
    }
    canvas.drawCircle(cx, cy, radius + 3f * density, haloPaint)

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_SHADOW
    }
    canvas.drawCircle(cx, cy + 1.2f * density, radius, shadowPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_DEEP_SPACE_BADGE
    }
    canvas.drawCircle(cx, cy, radius, fillPaint)

    val strokeWidth = (if (isSelected) 2.2f else 1.7f) * density
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        this.strokeWidth = strokeWidth
        color = accentColor
    }
    canvas.drawCircle(cx, cy, radius - strokeWidth / 2f, borderPaint)

    val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = accentColor
    }
    drawImageVectorCentered(
        canvas = canvas,
        imageVector = Icons.Default.SatelliteAlt,
        cx = cx,
        cy = cy,
        iconSizePx = 19f * density,
        paint = iconPaint
    )

    return BitmapDrawable(context.resources, bitmap)
}

/**
 * Crea el ícono centrado para el pin activo principal de GPS ANTHI (sin marcador de lágrima).
 * Cuando coincide con un punto guardado, dibuja un anillo de mira hueco alrededor para dejar
 * visible el logotipo satelital del punto guardado debajo.
 */
fun createActiveTargetDrawable(
    context: Context,
    isSimulating: Boolean,
    overlapsSavedPlace: Boolean
): BitmapDrawable {
    val density = context.resources.displayMetrics.density
    val totalSize = (50f * density).roundToInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(totalSize, totalSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = totalSize / 2f
    val cy = totalSize / 2f
    val accent = if (isSimulating) COLOR_ACTIVE_GREEN else COLOR_CYBER_CYAN

    val ringRadius = if (overlapsSavedPlace) 20.5f * density else 18f * density
    val tickInner = ringRadius + 1.5f * density
    val tickOuter = ringRadius + 5f * density

    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f * density
        color = Color.argb(70, Color.red(accent), Color.green(accent), Color.blue(accent))
    }
    canvas.drawCircle(cx, cy, ringRadius, glowPaint)

    if (!overlapsSavedPlace) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_DEEP_SPACE_BADGE
        }
        canvas.drawCircle(cx, cy, ringRadius, fillPaint)

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = accent
        }
        drawImageVectorCentered(
            canvas = canvas,
            imageVector = Icons.Default.SatelliteAlt,
            cx = cx,
            cy = cy,
            iconSizePx = 19f * density,
            paint = iconPaint
        )
    }

    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        strokeCap = Paint.Cap.ROUND
        color = accent
    }
    canvas.drawCircle(cx, cy, ringRadius, ringPaint)

    // Cuatro marcas cardinales de mira GPS
    canvas.drawLine(cx, cy - tickInner, cx, cy - tickOuter, ringPaint)
    canvas.drawLine(cx, cy + tickInner, cx, cy + tickOuter, ringPaint)
    canvas.drawLine(cx - tickInner, cy, cx - tickOuter, cy, ringPaint)
    canvas.drawLine(cx + tickInner, cy, cx + tickOuter, cy, ringPaint)

    return BitmapDrawable(context.resources, bitmap)
}

/**
 * Insignia circular limpia para marcadores de ruta (A/B) y centro de cobertura.
 */
fun createWaypointBadgeDrawable(
    context: Context,
    label: String,
    accentColor: Int
): BitmapDrawable {
    val metrics = context.resources.displayMetrics
    val density = metrics.density
    val diameter = 28f * density
    val padding = 4f * density
    val totalSize = (diameter + padding * 2f).roundToInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(totalSize, totalSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = totalSize / 2f
    val cy = totalSize / 2f
    val radius = diameter / 2f

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_SHADOW
    }
    canvas.drawCircle(cx, cy + 1f * density, radius, shadowPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_DEEP_SPACE_BADGE
    }
    canvas.drawCircle(cx, cy, radius, fillPaint)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
        color = accentColor
    }
    canvas.drawCircle(cx, cy, radius - 0.9f * density, borderPaint)

    if (label.isNotEmpty()) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, metrics)
        }
        val fm = textPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, cx, baseline, textPaint)
    } else {
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = accentColor
        }
        canvas.drawCircle(cx, cy, 4f * density, dotPaint)
    }

    return BitmapDrawable(context.resources, bitmap)
}

private fun drawImageVectorCentered(
    canvas: Canvas,
    imageVector: ImageVector,
    cx: Float,
    cy: Float,
    iconSizePx: Float,
    paint: Paint
) {
    canvas.save()
    canvas.translate(cx - iconSizePx / 2f, cy - iconSizePx / 2f)
    canvas.scale(
        iconSizePx / imageVector.viewportWidth.coerceAtLeast(1f),
        iconSizePx / imageVector.viewportHeight.coerceAtLeast(1f)
    )
    drawVectorGroup(canvas, imageVector.root, paint)
    canvas.restore()
}

private fun drawVectorGroup(canvas: Canvas, group: VectorGroup, paint: Paint) {
    val hasTransform = group.translationX != 0f ||
        group.translationY != 0f ||
        group.scaleX != 1f ||
        group.scaleY != 1f ||
        group.rotation != 0f

    if (hasTransform) {
        canvas.save()
        canvas.translate(group.translationX, group.translationY)
        canvas.translate(group.pivotX, group.pivotY)
        canvas.rotate(group.rotation)
        canvas.scale(group.scaleX, group.scaleY)
        canvas.translate(-group.pivotX, -group.pivotY)
    }

    for (node in group) {
        when (node) {
            is VectorPath -> {
                val androidPath = node.pathData.toPath().asAndroidPath().apply {
                    fillType = if (node.pathFillType == PathFillType.EvenOdd) {
                        android.graphics.Path.FillType.EVEN_ODD
                    } else {
                        android.graphics.Path.FillType.WINDING
                    }
                }
                canvas.drawPath(androidPath, paint)
            }
            is VectorGroup -> drawVectorGroup(canvas, node, paint)
        }
    }

    if (hasTransform) {
        canvas.restore()
    }
}

/**
 * Overlay ligero que dibuja ÚNICAMENTE el nombre de cada punto guardado justo arriba de su
 * logotipo satelital, evitando cubrir el ícono o recortarse en los bordes de la pantalla.
 */
class SavedPlaceLabelsOverlay(
    context: Context
) : Overlay() {

    var places: List<SavedLocation> = emptyList()
    var selectedPlaceId: Long? = null
    var onPlaceTapped: (SavedLocation) -> Unit = {}

    private val metrics = context.resources.displayMetrics
    private val density = metrics.density

    private val iconRadiusPx = 17f * density
    private val gapAboveIconPx = 5f * density
    private val horizontalPaddingPx = 8f * density
    private val verticalPaddingPx = 3.5f * density
    private val cornerRadiusPx = 8f * density
    private val screenEdgeMarginPx = 8f * density
    private val touchSlopPx = 6f * density

    private val scratchPoint = Point()
    private val pillRect = RectF()
    private val shadowRect = RectF()

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_TEXT_PRIMARY
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11.5f, metrics)
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_DEEP_SPACE_BADGE
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = COLOR_SHADOW
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
        color = Color.argb(150, 0, 240, 255)
    }

    private data class LabelHitBox(
        val place: SavedLocation,
        val rect: RectF
    )

    private val drawnHitBoxes = ArrayList<LabelHitBox>()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        drawnHitBoxes.clear()
        if (places.isEmpty()) return

        val viewWidth = mapView.width.toFloat()
        val viewHeight = mapView.height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) return

        val maxPillTextWidth = min(172f * density, viewWidth * 0.48f)
            .coerceAtLeast(48f * density)
        val fontMetrics = textPaint.fontMetrics
        val textHeight = fontMetrics.descent - fontMetrics.ascent
        val pillHeight = textHeight + verticalPaddingPx * 2f
        val offscreenMargin = 120f * density
        val projection = mapView.projection

        // Dibuja los no seleccionados primero y el seleccionado al final para mantenerlo legible encima
        val orderedPlaces = if (selectedPlaceId != null) {
            places.sortedBy { it.id == selectedPlaceId }
        } else {
            places.asReversed()
        }

        for (place in orderedPlaces) {
            val rawName = place.title.trim()
            if (rawName.isEmpty()) continue

            projection.toPixels(GeoPoint(place.latitude, place.longitude), scratchPoint)
            val px = scratchPoint.x.toFloat()
            val py = scratchPoint.y.toFloat()

            if (px < -offscreenMargin || px > viewWidth + offscreenMargin ||
                py < -offscreenMargin || py > viewHeight + offscreenMargin
            ) {
                continue
            }

            val ellipsizedName = TextUtils.ellipsize(
                rawName,
                textPaint,
                maxPillTextWidth,
                TextUtils.TruncateAt.END
            ).toString()
            val textWidth = textPaint.measureText(ellipsizedName)
            val pillWidth = textWidth + horizontalPaddingPx * 2f

            val maxLeft = (viewWidth - screenEdgeMarginPx - pillWidth).coerceAtLeast(screenEdgeMarginPx)
            val pillLeft = (px - pillWidth / 2f).coerceIn(screenEdgeMarginPx, maxLeft)

            val idealTop = py - iconRadiusPx - gapAboveIconPx - pillHeight
            val pillTop = if (idealTop < screenEdgeMarginPx) {
                val belowTop = py + iconRadiusPx + gapAboveIconPx
                if (belowTop + pillHeight <= viewHeight - screenEdgeMarginPx) {
                    belowTop
                } else {
                    screenEdgeMarginPx
                }
            } else {
                idealTop.coerceAtMost((viewHeight - screenEdgeMarginPx - pillHeight).coerceAtLeast(screenEdgeMarginPx))
            }

            pillRect.set(pillLeft, pillTop, pillLeft + pillWidth, pillTop + pillHeight)
            shadowRect.set(
                pillRect.left,
                pillRect.top + 1.4f * density,
                pillRect.right,
                pillRect.bottom + 1.4f * density
            )

            val isSelected = place.id == selectedPlaceId
            borderPaint.color = if (isSelected) {
                COLOR_ACTIVE_GREEN
            } else {
                Color.argb(155, 0, 240, 255)
            }
            borderPaint.strokeWidth = (if (isSelected) 1.5f else 1.0f) * density

            canvas.drawRoundRect(shadowRect, cornerRadiusPx, cornerRadiusPx, shadowPaint)
            canvas.drawRoundRect(pillRect, cornerRadiusPx, cornerRadiusPx, bgPaint)
            canvas.drawRoundRect(pillRect, cornerRadiusPx, cornerRadiusPx, borderPaint)

            val textBaseline = pillRect.top + (pillHeight - (fontMetrics.ascent + fontMetrics.descent)) / 2f
            canvas.drawText(ellipsizedName, pillRect.left + horizontalPaddingPx, textBaseline, textPaint)

            drawnHitBoxes.add(
                LabelHitBox(
                    place = place,
                    rect = RectF(
                        pillRect.left - touchSlopPx,
                        pillRect.top - touchSlopPx,
                        pillRect.right + touchSlopPx,
                        pillRect.bottom + touchSlopPx
                    )
                )
            )
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        for (i in drawnHitBoxes.indices.reversed()) {
            val hitBox = drawnHitBoxes[i]
            if (hitBox.rect.contains(e.x, e.y)) {
                onPlaceTapped(hitBox.place)
                return true
            }
        }
        return false
    }
}
