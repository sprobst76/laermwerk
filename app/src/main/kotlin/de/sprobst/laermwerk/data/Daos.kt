package de.sprobst.laermwerk.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MeasurementDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(measurement: Measurement): Long

    @Update
    suspend fun update(measurement: Measurement)

    @Delete
    suspend fun delete(measurement: Measurement)

    /** Targeted update of the two free-text fields; does not touch any measured value. */
    @Query("UPDATE measurement SET positionNote = :positionNote, note = :note WHERE id = :id")
    suspend fun updateNotes(id: Long, positionNote: String?, note: String?)

    @Query("SELECT * FROM measurement WHERE seriesId = :seriesId ORDER BY seriesStep, startedAt")
    fun observeBySeries(seriesId: Long): Flow<List<Measurement>>

    @Query("SELECT * FROM measurement WHERE id = :id")
    suspend fun getById(id: Long): Measurement?

    @Query("SELECT * FROM measurement WHERE id = :id")
    fun observeById(id: Long): Flow<Measurement?>

    /** Null filters match everything. Newest first. */
    @Query(
        """
        SELECT * FROM measurement
        WHERE (:placeId IS NULL OR placeId = :placeId)
          AND (:level IS NULL OR levelChosen = :level)
        ORDER BY startedAt DESC
        """,
    )
    fun observeFiltered(placeId: Long?, level: NoiseLevel?): Flow<List<Measurement>>
}

@Dao
interface LoudMarkDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(mark: LoudMark): Long

    @Delete
    suspend fun delete(mark: LoudMark)

    @androidx.room.Update
    suspend fun update(mark: LoudMark)

    @Query("SELECT * FROM loud_mark ORDER BY at DESC")
    fun observeAll(): Flow<List<LoudMark>>
}

@Dao
interface PlaceDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(place: Place): Long

    @Update
    suspend fun update(place: Place)

    @Delete
    suspend fun delete(place: Place)

    @Query("SELECT * FROM place ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<Place>>
}

@Dao
interface CalibrationDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(calibration: Calibration): Long

    @Query(
        """
        UPDATE calibration SET active = 0
        WHERE audioSource = :audioSource AND sampleRate = :sampleRate AND encoding = :encoding
        """,
    )
    suspend fun deactivateFor(audioSource: String, sampleRate: Int, encoding: String)

    @Query(
        """
        SELECT * FROM calibration
        WHERE active = 1 AND audioSource = :audioSource AND sampleRate = :sampleRate AND encoding = :encoding
        ORDER BY at DESC LIMIT 1
        """,
    )
    fun observeActive(audioSource: String, sampleRate: Int, encoding: String): Flow<Calibration?>

    @Query("SELECT * FROM calibration WHERE active = 1 ORDER BY at DESC")
    fun observeAllActive(): Flow<List<Calibration>>
}

@Dao
interface SystemFloorDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(floor: SystemFloor): Long

    @Query(
        """
        SELECT * FROM system_floor
        WHERE audioSource = :audioSource AND sampleRate = :sampleRate AND encoding = :encoding
        ORDER BY at DESC LIMIT 1
        """,
    )
    fun observeLatest(audioSource: String, sampleRate: Int, encoding: String): Flow<SystemFloor?>

    /** Newest floor of every (source, rate, encoding) combination. */
    @Query(
        """
        SELECT * FROM system_floor WHERE id IN (
            SELECT id FROM system_floor f WHERE at = (
                SELECT MAX(at) FROM system_floor
                WHERE audioSource = f.audioSource AND sampleRate = f.sampleRate AND encoding = f.encoding
            )
        ) ORDER BY at DESC
        """,
    )
    fun observeAllLatest(): Flow<List<SystemFloor>>
}

@Dao
interface SeriesDao {
    @Insert
    suspend fun insert(series: Series): Long

    @Update
    suspend fun update(series: Series)

    @Query("SELECT * FROM series WHERE id = :id")
    suspend fun getById(id: Long): Series?

    @Query("SELECT * FROM series WHERE id = :id")
    fun observeById(id: Long): Flow<Series?>

    @Query("SELECT * FROM series ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<Series>>

    @Query("UPDATE series SET state = 'ABORTED', endedAt = :now WHERE state = 'RUNNING'")
    suspend fun closeRunning(now: Long)

    /** The series to offer "fortsetzen" for: the newest one that is still RUNNING. */
    @Query("SELECT * FROM series WHERE state = 'RUNNING' ORDER BY startedAt DESC LIMIT 1")
    fun observeRunning(): Flow<Series?>
}

@Dao
interface ChangeDao {
    @Insert
    suspend fun insert(change: Change): Long

    @Delete
    suspend fun delete(change: Change)

    @Query("SELECT * FROM change ORDER BY at DESC")
    fun observeAll(): Flow<List<Change>>
}
