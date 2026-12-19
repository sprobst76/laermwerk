package de.sprobst.laermwerk.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Version 1 is the initial schema. Schema JSON is exported to `app/schemas/`.
 * No destructive migration fallback: future versions need explicit migrations.
 */
@Database(
    entities = [Measurement::class, LoudMark::class, Place::class, Calibration::class, SystemFloor::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class LaermwerkDatabase : RoomDatabase() {
    abstract fun measurementDao(): MeasurementDao
    abstract fun loudMarkDao(): LoudMarkDao
    abstract fun placeDao(): PlaceDao
    abstract fun calibrationDao(): CalibrationDao
    abstract fun systemFloorDao(): SystemFloorDao

    companion object {
        const val FILE_NAME = "laermwerk.db"

        /** Built-in places, inserted once when the database is created. */
        val DEFAULT_PLACE_NAMES = listOf("Gerät", "Zuluft-Ventil", "Abluft-Ventil", "Schlafzimmer")

        fun create(context: Context): LaermwerkDatabase =
            Room.databaseBuilder(context, LaermwerkDatabase::class.java, FILE_NAME)
                .addCallback(DefaultPlacesCallback)
                .build()

        /** Non-persistent database for tests. */
        fun inMemory(context: Context): LaermwerkDatabase =
            Room.inMemoryDatabaseBuilder(context, LaermwerkDatabase::class.java)
                .addCallback(DefaultPlacesCallback)
                .build()
    }
}

private object DefaultPlacesCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        LaermwerkDatabase.DEFAULT_PLACE_NAMES.forEachIndexed { index, name ->
            db.execSQL(
                "INSERT INTO place (name, sortOrder, builtIn) VALUES (?, ?, 1)",
                arrayOf<Any>(name, index),
            )
        }
    }
}
