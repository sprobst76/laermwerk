package de.sprobst.laermwerk

import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository

/** Manual dependency container (plan 2.1); tests pass an in-memory database. */
class AppContainer(val database: LaermwerkDatabase) {
    val measurementRepository = MeasurementRepository(database)
    val placeRepository = PlaceRepository(database)
}
