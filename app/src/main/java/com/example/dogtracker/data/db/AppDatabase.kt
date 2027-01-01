package com.example.dogtracker.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase

// From version 2 on: explicit migrations only, never fallbackToDestructiveMigration.
@Database(
    entities = [Dog::class, ProcedureType::class, Event::class, Plan::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dogDao(): DogDao
    abstract fun procedureTypeDao(): ProcedureTypeDao
    abstract fun eventDao(): EventDao
    abstract fun planDao(): PlanDao

    companion object {
        private const val NAME = "dog_tracker.db"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addCallback(SeedCallback)
                .build()

        fun buildInMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .addCallback(SeedCallback)
                .build()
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
            })
        }
    }
}
