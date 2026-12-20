package de.sprobst.laermwerk.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Version 1 is the initial schema, version 2 adds `measurement.purpose` (R2 M1). Schema JSON is
 * exported to `app/schemas/`. No destructive migration fallback: future versions need explicit migrations.
 */
@Database(
    entities = [Measurement::class, LoudMark::class, Place::class, Calibration::class, SystemFloor::class],
    version = 2,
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
        /** Adds the measurement purpose; existing rows (including old drafts) become NORMAL. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE measurement ADD COLUMN purpose TEXT NOT NULL DEFAULT 'NORMAL'")
            }
        }

        const val FILE_NAME = "laermwerk.db"

        /** Built-in places, inserted once when the database is created. */
        val DEFAULT_PLACE_NAMES = listOf("Lüftungsgerät", "Zuluft-Ventil", "Abluft-Ventil", "Schlafzimmer")

        fun create(context: Context): LaermwerkDatabase =
            Room.databaseBuilder(context, LaermwerkDatabase::class.java, FILE_NAME)
                .addCallback(DefaultPlacesCallback)
                .addMigrations(MIGRATION_1_2)
                .build()

        /** Non-persistent database for tests. */
        fun inMemory(context: Context): LaermwerkDatabase =
            Room.inMemoryDatabaseBuilder(context, LaermwerkDatabase::class.java)
                .addCallback(DefaultPlacesCallback)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}

private object DefaultPlacesCallback : RoomDatabase.Callback() {
    /** K1: the built-in place "Gerät" (the ventilation unit) is shown as "Lüftungsgerät"; display name only. */
    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        db.execSQL("UPDATE place SET name = 'Lüftungsgerät' WHERE builtIn = 1 AND name = 'Gerät'")
    }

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
