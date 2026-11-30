package com.example.navigation

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.Log
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class OsmPlaceResult(
    val id: String,
    val title: String,
    val subtitle: String,
    val point: LatLngPoint
)

data class PlaceSearchResponse(
    val results: List<OsmPlaceResult>,
    val errorMessage: String? = null
)

@JsonClass(generateAdapter = true)
data class NominatimAddressDto(
    val road: String? = null,
    val neighbourhood: String? = null,
    val suburb: String? = null,
    val city: String? = null,
    val town: String? = null,
    val village: String? = null,
    val municipality: String? = null,
    val state: String? = null,
    val country: String? = null
)

@JsonClass(generateAdapter = true)
data class NominatimPlaceDto(
    @Json(name = "place_id") val placeId: Long? = null,
    val lat: String? = null,
    val lon: String? = null,
    val name: String? = null,
    @Json(name = "display_name") val displayName: String? = null,
    val type: String? = null,
    val category: String? = null,
    val address: NominatimAddressDto? = null
)

/**
 * Servicio de geocodificación por nombre de lugar usando OpenStreetMap Nominatim
 * con respaldo nativo de Android Geocoder y adaptadores Moshi generados por KSP.
 */
object OsmPlaceSearchService {

    private const val TAG = "OsmPlaceSearchService"
    private const val NOMINATIM_SEARCH_URL = "https://nominatim.openstreetmap.org/search"
    private const val MAX_RESULTS = 6

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder().build()
    private val placeListType = Types.newParameterizedType(List::class.java, NominatimPlaceDto::class.java)
    private val placeListAdapter = moshi.adapter<List<NominatimPlaceDto>>(placeListType)

    suspend fun searchPlaces(
        context: Context,
        rawQuery: String
    ): PlaceSearchResponse = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.length < 2) {
            return@withContext PlaceSearchResponse(
                results = emptyList(),
                errorMessage = "Escribe al menos 2 letras para buscar un lugar."
            )
        }

        val nominatimAttempt = runCatching { queryNominatim(query) }
        val nominatimResults = nominatimAttempt.getOrNull().orEmpty()
        if (nominatimResults.isNotEmpty()) {
            return@withContext PlaceSearchResponse(results = nominatimResults)
        }

        if (nominatimAttempt.isFailure) {
            Log.w(TAG, "Nominatim no disponible (${nominatimAttempt.exceptionOrNull()?.message}); probando Geocoder")
        }

        val geocoderResults = runCatching { queryAndroidGeocoder(context, query) }
            .getOrElse { emptyList() }
        if (geocoderResults.isNotEmpty()) {
            return@withContext PlaceSearchResponse(results = geocoderResults)
        }

        val errorMsg = if (nominatimAttempt.isFailure) {
            "No se pudo conectar con OpenStreetMap. Revisa tu conexión o guarda el pin actual con ese nombre."
        } else {
            "No se encontraron lugares para \"$query\". Intenta con ciudad o barrio."
        }
        PlaceSearchResponse(results = emptyList(), errorMessage = errorMsg)
    }

    private fun queryNominatim(query: String): List<OsmPlaceResult> {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val url = "$NOMINATIM_SEARCH_URL?q=$encoded&format=jsonv2&limit=$MAX_RESULTS&addressdetails=1"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "GPS-ANTHI-Android/1.0")
            .header("Accept", "application/json")
            .header("Accept-Language", "es,en")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            return parseNominatimJson(body)
        }
    }

    fun parseNominatimJson(json: String): List<OsmPlaceResult> {
        if (json.isBlank()) return emptyList()
        val parsed = placeListAdapter.fromJson(json).orEmpty()
        return parsed.mapIndexedNotNull { index, dto ->
            val lat = dto.lat?.trim()?.toDoubleOrNull() ?: return@mapIndexedNotNull null
            val lon = dto.lon?.trim()?.toDoubleOrNull() ?: return@mapIndexedNotNull null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                return@mapIndexedNotNull null
            }

            val title = derivePlaceTitle(dto)
            if (title.isBlank()) return@mapIndexedNotNull null

            val subtitle = derivePlaceSubtitle(dto, title)
            OsmPlaceResult(
                id = (dto.placeId ?: index.toLong()).toString(),
                title = title,
                subtitle = subtitle,
                point = LatLngPoint(latitude = lat, longitude = lon)
            )
        }
    }

    internal fun derivePlaceTitle(dto: NominatimPlaceDto): String {
        val explicitName = dto.name?.trim().orEmpty()
        if (explicitName.isNotEmpty()) return explicitName

        val firstDisplaySegment = dto.displayName
            ?.split(',')
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (firstDisplaySegment.isNotEmpty()) return firstDisplaySegment

        return dto.address?.road?.trim().orEmpty()
    }

    internal fun derivePlaceSubtitle(dto: NominatimPlaceDto, title: String): String {
        val addr = dto.address
        if (addr != null) {
            val locality = addr.city ?: addr.town ?: addr.village ?: addr.municipality
            val area = addr.neighbourhood ?: addr.suburb
            val parts = listOfNotNull(
                addr.road?.trim()?.takeIf { it.isNotEmpty() && !it.equals(title, ignoreCase = true) },
                area?.trim()?.takeIf { it.isNotEmpty() && !it.equals(title, ignoreCase = true) },
                locality?.trim()?.takeIf { it.isNotEmpty() && !it.equals(title, ignoreCase = true) },
                addr.state?.trim()?.takeIf { it.isNotEmpty() && !it.equals(locality, ignoreCase = true) },
                addr.country?.trim()?.takeIf { it.isNotEmpty() }
            ).distinct()
            if (parts.isNotEmpty()) {
                return parts.take(3).joinToString(", ")
            }
        }

        val displayParts = dto.displayName
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && !it.equals(title, ignoreCase = true) }
            .orEmpty()
        return displayParts.take(3).joinToString(", ")
    }

    @Suppress("DEPRECATION")
    private suspend fun queryAndroidGeocoder(
        context: Context,
        query: String
    ): List<OsmPlaceResult> {
        if (!Geocoder.isPresent()) return emptyList()
        val geocoder = Geocoder(context.applicationContext, Locale.getDefault())

        val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocationName(query, MAX_RESULTS, object : Geocoder.GeocodeListener {
                    override fun onGeocode(results: MutableList<Address>) {
                        if (cont.isActive) cont.resume(results)
                    }

                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                })
            }
        } else {
            geocoder.getFromLocationName(query, MAX_RESULTS).orEmpty()
        }

        return addresses.mapIndexedNotNull { idx, addr ->
            if (!addr.hasLatitude() || !addr.hasLongitude()) return@mapIndexedNotNull null
            val title = addr.featureName?.takeIf { it.isNotBlank() }
                ?: addr.thoroughfare?.takeIf { it.isNotBlank() }
                ?: addr.locality?.takeIf { it.isNotBlank() }
                ?: query
            val subtitleParts = listOfNotNull(
                addr.subLocality?.takeIf { it.isNotBlank() && !it.equals(title, ignoreCase = true) },
                addr.locality?.takeIf { it.isNotBlank() && !it.equals(title, ignoreCase = true) },
                addr.adminArea?.takeIf { it.isNotBlank() },
                addr.countryName?.takeIf { it.isNotBlank() }
            ).distinct()
            OsmPlaceResult(
                id = "geo_$idx",
                title = title,
                subtitle = subtitleParts.take(3).joinToString(", "),
                point = LatLngPoint(addr.latitude, addr.longitude)
            )
        }
    }
}
