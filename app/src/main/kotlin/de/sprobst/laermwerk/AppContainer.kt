package de.sprobst.laermwerk

import de.sprobst.laermwerk.data.LaermwerkDatabase
import de.sprobst.laermwerk.data.LoudMarkRepository
import de.sprobst.laermwerk.data.MeasurementRepository
import de.sprobst.laermwerk.data.PlaceRepository
import de.sprobst.laermwerk.data.SecretStore
import de.sprobst.laermwerk.data.SettingsRepository

/** Manual dependency container (plan 2.1); tests pass an in-memory database and fake stores. */
class AppContainer(
    val database: LaermwerkDatabase,
    val settingsRepository: SettingsRepository,
    val secretStore: SecretStore,
) {
    val measurementRepository = MeasurementRepository(database)
    val placeRepository = PlaceRepository(database)
    val loudMarkRepository = LoudMarkRepository(database)
}
