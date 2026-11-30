package com.example.data.repository

import com.example.data.dao.LocationDao
import com.example.data.model.SavedLocation
import com.example.navigation.LatLngPoint
import kotlinx.coroutines.flow.Flow

/**
 * Repositorio local (Room) para gestionar lugares guardados por nombre.
 */
class SavedPlacesRepository(
    private val locationDao: LocationDao
) {
    val savedPlaces: Flow<List<SavedLocation>> = locationDao.getAllSavedLocations()

    suspend fun savePlace(
        name: String,
        point: LatLngPoint,
        subtitle: String = "",
        category: String = CATEGORY_FAVORITE
    ): SavedLocation? {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null

        val entity = SavedLocation(
            title = cleanName,
            category = category,
            latitude = point.latitude.coerceIn(-90.0, 90.0),
            longitude = point.longitude.coerceIn(-180.0, 180.0),
            address = subtitle.trim(),
            timestamp = System.currentTimeMillis()
        )
        val generatedId = locationDao.insertLocation(entity)
        return entity.copy(id = generatedId)
    }

    suspend fun renamePlace(id: Long, newName: String): Boolean {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return false
        return locationDao.renameLocation(
            id = id,
            newTitle = cleanName,
            updatedAt = System.currentTimeMillis()
        ) > 0
    }

    suspend fun deletePlace(place: SavedLocation) {
        if (place.id > 0L) {
            locationDao.deleteLocationById(place.id)
        } else {
            locationDao.deleteLocation(place)
        }
    }

    companion object {
        const val CATEGORY_FAVORITE = "Favorite"
    }
}
