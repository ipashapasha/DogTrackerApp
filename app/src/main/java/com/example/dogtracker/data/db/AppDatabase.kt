package com.example.dogtracker.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// From version 2 on: explicit migrations only, never fallbackToDestructiveMigration.
@Database(
    entities = [Dog::class, ProcedureType::class, Event::class, Plan::class],
    version = 5,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dogDao(): DogDao
    abstract fun procedureTypeDao(): ProcedureTypeDao
    abstract fun eventDao(): EventDao
    abstract fun planDao(): PlanDao
    abstract fun backupDao(): BackupDao

    companion object {
        private const val NAME = "dog_tracker.db"

        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .addCallback(SeedCallback)
                .build()

        fun buildInMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .addCallback(SeedCallback)
                .build()
    }
}

/** v2: whether the birth day is known ("род. март 2023" when only the month was said). */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE dogs ADD COLUMN birthDayKnown INTEGER NOT NULL DEFAULT 1")
    }
}

/** v3: a care category per procedure (then for the calendar colors). Built-ins get theirs, custom ones CARE. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE procedure_types ADD COLUMN category TEXT NOT NULL DEFAULT 'CARE'")
        BuiltInProcedure.entries.forEach { procedure ->
            db.execSQL(
                "UPDATE procedure_types SET category = ? WHERE builtIn = ?",
                arrayOf(procedure.category.name, procedure.name),
            )
        }
    }
}

/** v4: the microchip and tattoo numbers from the pet passport. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE dogs ADD COLUMN chipNumber TEXT")
        db.execSQL("ALTER TABLE dogs ADD COLUMN tattooNumber TEXT")
    }
}

/** v5: an emoji per procedure instead of the calendar colors; null keeps the category's. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE procedure_types ADD COLUMN emoji TEXT")
    }
}

/**
 * Creates the single (still unnamed) dog and the built-in procedures when the database
 * is first created. Written as raw inserts because DAOs aren't available yet at this point.
 */
private object SeedCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        val dogId = db.insert("dogs", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
            put("name", "")
        })
        BuiltInProcedure.entries.forEach { procedure ->
            db.insert("procedure_types", SQLiteDatabase.CONFLICT_ABORT, ContentValues().apply {
                put("dogId", dogId)
                put("builtIn", procedure.name)
                put("intervalDays", procedure.defaultIntervalDays)
                put("keywords", "[]")
                put("category", procedure.category.name)
            })
        }
    }
}
