package com.example.navigation

import com.example.data.dao.LocationDao
import com.example.data.model.CheckpointReport
import com.example.data.model.SavedLocation
import com.example.data.model.SavedRoute
import com.example.data.repository.SavedPlacesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceSearchAndSavedPlacesTest {

    @Test
    fun parseNominatimJson_extractsTitleSubtitleAndCoordinates() {
        val sampleJson = """
            [
              {
                "place_id": 12345,
                "lat": "7.119349",
                "lon": "-73.112841",
                "name": "Parque San Pío",
                "display_name": "Parque San Pío, Cabecera del Llano, Bucaramanga, Santander, Colombia",
                "address": {
                  "neighbourhood": "Cabecera del Llano",
                  "city": "Bucaramanga",
                  "state": "Santander",
                  "country": "Colombia"
                }
              },
              {
                "place_id": 99999,
                "lat": "140.0",
                "lon": "-73.0",
                "name": "Invalido"
              }
            ]
        """.trimIndent()

        val results = OsmPlaceSearchService.parseNominatimJson(sampleJson)

        assertEquals(1, results.size)
        val first = results.first()
        assertEquals("12345", first.id)
        assertEquals("Parque San Pío", first.title)
        assertTrue(first.subtitle.contains("Cabecera del Llano"))
        assertTrue(first.subtitle.contains("Bucaramanga"))
        assertEquals(7.119349, first.point.latitude, 0.00001)
        assertEquals(-73.112841, first.point.longitude, 0.00001)
    }

    @Test
    fun savedPlacesRepository_savesRenamesAndDeletesWithoutManualCoords() = runBlocking {
        val fakeDao = FakeLocationDao()
        val repository = SavedPlacesRepository(fakeDao)

        val blankAttempt = repository.savePlace("   ", LatLngPoint(7.1, -73.1))
        assertNull(blankAttempt)

        val saved = repository.savePlace(
            name = "  Parque San Pío ",
            point = LatLngPoint(7.1193, -73.1128),
            subtitle = "Cabecera del Llano, Bucaramanga"
        )
        assertNotNull(saved)
        assertEquals("Parque San Pío", saved?.title)

        val initialList = repository.savedPlaces.first()
        assertEquals(1, initialList.size)
        assertEquals("Parque San Pío", initialList.first().title)

        val renamed = repository.renamePlace(saved!!.id, "Parque Central San Pío")
        assertTrue(renamed)
        assertFalse(repository.renamePlace(saved.id, "   "))

        val afterRename = repository.savedPlaces.first()
        assertEquals("Parque Central San Pío", afterRename.first().title)

        repository.deletePlace(afterRename.first())
        val afterDelete = repository.savedPlaces.first()
        assertTrue(afterDelete.isEmpty())
    }

    private class FakeLocationDao : LocationDao {
        private val locations = MutableStateFlow<List<SavedLocation>>(emptyList())
        private var nextId = 1L

        override fun getAllSavedLocations(): Flow<List<SavedLocation>> = locations

        override suspend fun insertLocation(location: SavedLocation): Long {
            val assignedId = if (location.id == 0L) nextId++ else location.id
            val entry = location.copy(id = assignedId)
            locations.value = listOf(entry) + locations.value.filterNot { it.id == assignedId }
            return assignedId
        }

        override suspend fun renameLocation(id: Long, newTitle: String, updatedAt: Long): Int {
            var count = 0
            locations.value = locations.value.map { item ->
                if (item.id == id) {
                    count++
                    item.copy(title = newTitle, timestamp = updatedAt)
                } else {
                    item
                }
            }
            return count
        }

        override suspend fun deleteLocation(location: SavedLocation) {
            locations.value = locations.value.filterNot { it.id == location.id }
        }

        override suspend fun deleteLocationById(id: Long) {
            locations.value = locations.value.filterNot { it.id == id }
        }

        override fun getActiveCheckpoints(): Flow<List<CheckpointReport>> =
            MutableStateFlow(emptyList())

        override suspend fun insertCheckpoints(checkpoints: List<CheckpointReport>) = Unit

        override suspend fun insertCheckpoint(checkpoint: CheckpointReport) = Unit

        override fun getAllSavedRoutes(): Flow<List<SavedRoute>> =
            MutableStateFlow(emptyList())

        override suspend fun insertRoute(route: SavedRoute) = Unit
    }
}
