package de.sprobst.laermwerk.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Version 1 is the initial schema, version 2 adds `measurement.purpose` (R2 M1), version 3 adds series/change (K2). Schema JSON is
 * exported to `app/schemas/`. No destructive migration fallback: future versions need explicit migrations.
 */
@Database(
    entities = [
        Measurement::class, LoudMark::class, Place::class, Calibration::class, SystemFloor::class,
        Series::class, Change::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class LaermwerkDatabase : RoomDatabase() {
    abstract fun measurementDao(): MeasurementDao
    abstract fun loudMarkDao(): LoudMarkDao
    abstract fun placeDao(): PlaceDao
    abstract fun calibrationDao(): CalibrationDao
    abstract fun systemFloorDao(): SystemFloorDao
    abstract fun seriesDao(): SeriesDao
    abstract fun changeDao(): ChangeDao

    companion object {
        /** Adds the measurement purpose; existing rows (including old drafts) become NORMAL. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE measurement ADD COLUMN purpose TEXT NOT NULL DEFAULT 'NORMAL'")
            }
        }

        /**
         * K2: measurement series, installation changes, spot-measurement links and calibration provenance in one
         * step. New columns are nullable and carry no foreign keys, so no existing table is rebuilt.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `series` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`placeId` INTEGER NOT NULL, `startedAt` INTEGER NOT NULL, `endedAt` INTEGER, " +
                        "`state` TEXT NOT NULL, `planJson` TEXT NOT NULL, `positionNote` TEXT, `note` TEXT, " +
                        "FOREIGN KEY(`placeId`) REFERENCES `place`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_series_placeId` ON `series` (`placeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_series_startedAt` ON `series` (`startedAt`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `change` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`at` INTEGER NOT NULL, `text` TEXT NOT NULL)",
                )
                db.execSQL("ALTER TABLE measurement ADD COLUMN seriesId INTEGER")
                db.execSQL("ALTER TABLE measurement ADD COLUMN seriesStep INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_measurement_seriesId` ON `measurement` (`seriesId`)")
                db.execSQL("ALTER TABLE loud_mark ADD COLUMN measurementId INTEGER")
                db.execSQL("ALTER TABLE loud_mark ADD COLUMN spotOutcome TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_loud_mark_measurementId` ON `loud_mark` (`measurementId`)")
                for ((column, type) in CALIBRATION_V3_COLUMNS) {
                    db.execSQL("ALTER TABLE calibration ADD COLUMN $column $type")
                }
            }
        }

        private val CALIBRATION_V3_COLUMNS = listOf(
            "referenceDevice" to "TEXT", "signal" to "TEXT", "positionNote" to "TEXT", "runs" to "INTEGER",
            "offsetSpreadDb" to "REAL", "uncertaintyDb" to "REAL", "validFromDbA" to "REAL", "validToDbA" to "REAL",
            "osBuild" to "TEXT", "appVersion" to "TEXT", "bandOffsetsJson" to "TEXT", "controlSourceDbfs" to "REAL",
        )

        const val FILE_NAME = "laermwerk.db"

        /** Built-in places, inserted once when the database is created. */
        val DEFAULT_PLACE_NAMES = listOf("Lüftungsgerät", "Zuluft-Ventil", "Abluft-Ventil", "Schlafzimmer")

        fun create(context: Context): LaermwerkDatabase =
            Room.databaseBuilder(context, LaermwerkDatabase::class.java, FILE_NAME)
                .addCallback(DefaultPlacesCallback)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()

        /** Non-persistent database for tests. */
        fun inMemory(context: Context): LaermwerkDatabase =
            Room.inMemoryDatabaseBuilder(context, LaermwerkDatabase::class.java)
                .addCallback(DefaultPlacesCallback)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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
