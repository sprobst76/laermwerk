package de.sprobst.laermwerk.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

class MeasurementRepository(private val db: LaermwerkDatabase) {
    private val dao = db.measurementDao()

    /** Emits again after every change; null filters match everything. */
    fun observeMeasurements(placeId: Long? = null, level: NoiseLevel? = null): Flow<List<Measurement>> =
        dao.observeFiltered(placeId, level)

    fun observeMeasurement(id: Long): Flow<Measurement?> = dao.observeById(id)

    suspend fun getMeasurement(id: Long): Measurement? = dao.getById(id)

    /** Inserts a finished measurement as DRAFT and returns its id. */
    suspend fun insertDraft(measurement: Measurement): Long {
        require(measurement.status == MeasurementStatus.DRAFT) { "new measurements must start as DRAFT" }
        return dao.insert(measurement)
    }

    /** Confirms a DRAFT measurement. Throws if the measurement is missing or not a DRAFT. */
    suspend fun markSaved(id: Long) {
        db.withTransaction {
            val current = requireNotNull(dao.getById(id)) { "measurement $id does not exist" }
            require(current.status == MeasurementStatus.DRAFT) { "measurement $id is already SAVED" }
            dao.update(current.copy(status = MeasurementStatus.SAVED))
        }
    }

    suspend fun delete(measurement: Measurement) = dao.delete(measurement)

    /** Sets the position and general note of a measurement; blank text is stored as null. */
    suspend fun updateNotes(id: Long, positionNote: String?, note: String?) =
        dao.updateNotes(id, positionNote?.trim()?.ifEmpty { null }, note?.trim()?.ifEmpty { null })
}

class LoudMarkRepository(db: LaermwerkDatabase) {
    private val dao = db.loudMarkDao()

    fun observeAll(): Flow<List<LoudMark>> = dao.observeAll()

    suspend fun add(mark: LoudMark): Long {
        require(mark.rating == null || mark.rating in 1..5) { "rating must be 1..5" }
        return dao.insert(mark)
    }

    suspend fun delete(mark: LoudMark) = dao.delete(mark)

    /** Adds details to an existing mark (place, rating, note); the timestamp stays. */
    suspend fun update(mark: LoudMark) {
        require(mark.rating == null || mark.rating in 1..5) { "rating must be 1..5" }
        dao.update(mark)
    }
}

class PlaceRepository(db: LaermwerkDatabase) {
    private val dao = db.placeDao()

    fun observeAll(): Flow<List<Place>> = dao.observeAll()

    suspend fun add(name: String, sortOrder: Int): Long {
        require(name.isNotBlank()) { "place name must not be blank" }
        return dao.insert(Place(name = name.trim(), sortOrder = sortOrder, builtIn = false))
    }

    suspend fun update(place: Place) {
        require(place.name.isNotBlank()) { "place name must not be blank" }
        dao.update(place)
    }

    suspend fun delete(place: Place) = dao.delete(place)
}

class CalibrationRepository(private val db: LaermwerkDatabase) {
    private val dao = db.calibrationDao()

    /** Active calibration for one (source, rate, encoding) combination, or null. */
    fun observeActive(audioSource: String, sampleRate: Int, encoding: String): Flow<Calibration?> =
        dao.observeActive(audioSource, sampleRate, encoding)

    /** Active calibrations of all (source, rate, encoding) combinations, newest first. */
    fun observeAllActive(): Flow<List<Calibration>> = dao.observeAllActive()

    /** Inserts [calibration] as the single active one for its (source, rate, encoding) key. */
    suspend fun activate(calibration: Calibration): Long = db.withTransaction {
        dao.deactivateFor(calibration.audioSource, calibration.sampleRate, calibration.encoding)
        dao.insert(calibration.copy(active = true))
    }
}

class SystemFloorRepository(db: LaermwerkDatabase) {
    private val dao = db.systemFloorDao()

    /** Most recent system floor for one (source, rate, encoding) combination, or null. */
    fun observeLatest(audioSource: String, sampleRate: Int, encoding: String): Flow<SystemFloor?> =
        dao.observeLatest(audioSource, sampleRate, encoding)

    /** Newest floor per (source, rate, encoding) combination. */
    fun observeAllLatest(): Flow<List<SystemFloor>> = dao.observeAllLatest()

    suspend fun add(floor: SystemFloor): Long = dao.insert(floor)
}
