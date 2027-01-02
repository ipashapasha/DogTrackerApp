package com.example.dogtracker.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val dbName = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun migrate1To2KeepsDogsAndMarksBirthDayKnown() {
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL("INSERT INTO dogs (id, name, breed, birthDate, photoUri) VALUES (1, 'Арчи', 'бордер-колли', 19420, NULL)")
        }

        helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2).use { db ->
            db.query("SELECT name, birthDate, birthDayKnown FROM dogs WHERE id = 1").use { cursor ->
                cursor.moveToFirst()
                assertEquals("Арчи", cursor.getString(0))
                assertEquals(19420L, cursor.getLong(1))
                assertEquals(1, cursor.getInt(2))
            }
        }
    }

    @Test
    fun migrate2To3GivesBuiltInsTheirCategoryAndCustomOnesCare() {
        helper.createDatabase(dbName, 2).use { db ->
            db.execSQL("INSERT INTO dogs (id, name, birthDayKnown) VALUES (1, 'Арчи', 1)")
            db.execSQL("INSERT INTO procedure_types (id, dogId, builtIn, intervalDays, keywords) VALUES (1, 1, 'FLEA_TICK', 30, '[]')")
            db.execSQL("INSERT INTO procedure_types (id, dogId, builtIn, intervalDays, keywords) VALUES (2, 1, 'VACCINE', 365, '[]')")
            db.execSQL("INSERT INTO procedure_types (id, dogId, builtIn, intervalDays, keywords) VALUES (3, 1, 'BATH', 21, '[]')")
            db.execSQL("INSERT INTO procedure_types (id, dogId, name, intervalDays, keywords) VALUES (4, 1, 'Уши', 14, '[]')")
        }

        helper.runMigrationsAndValidate(dbName, 3, true, MIGRATION_2_3).use { db ->
            db.query("SELECT category FROM procedure_types ORDER BY id").use { cursor ->
                val categories = buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                assertEquals(listOf("MEDS", "VET", "CARE", "CARE"), categories)
            }
        }
    }

    @Test
    fun migrate3To4AddsEmptyPassportNumbers() {
        helper.createDatabase(dbName, 3).use { db ->
            db.execSQL("INSERT INTO dogs (id, name, birthDayKnown) VALUES (1, 'Арчи', 1)")
        }

        helper.runMigrationsAndValidate(dbName, 4, true, MIGRATION_3_4).use { db ->
            db.query("SELECT name, chipNumber, tattooNumber FROM dogs").use { cursor ->
                cursor.moveToFirst()
                assertEquals("Арчи", cursor.getString(0))
                assertTrue(cursor.isNull(1))
                assertTrue(cursor.isNull(2))
            }
        }
    }

    @Test
    fun migrate4To5LeavesProceduresOnTheirCategoryEmoji() {
        helper.createDatabase(dbName, 4).use { db ->
            db.execSQL("INSERT INTO dogs (id, name, birthDayKnown) VALUES (1, 'Арчи', 1)")
            db.execSQL("INSERT INTO procedure_types (id, dogId, name, intervalDays, keywords, category) VALUES (4, 1, 'Уши', 14, '[]', 'VET')")
        }

        helper.runMigrationsAndValidate(dbName, 5, true, MIGRATION_4_5).use { db ->
            db.query("SELECT name, category, emoji FROM procedure_types").use { cursor ->
                cursor.moveToFirst()
                assertEquals("Уши", cursor.getString(0))
                assertEquals("VET", cursor.getString(1))
                assertTrue(cursor.isNull(2))
            }
        }
    }

    /** A phone that kept the first release's database until now goes through every migration at once. */
    @Test
    fun migrate1To5KeepsEveryRecord() {
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL("INSERT INTO dogs (id, name, breed, birthDate, photoUri) VALUES (1, 'Арчи', 'бордер-колли', 19420, 'dog-1.jpg')")
            db.execSQL("INSERT INTO procedure_types (id, dogId, builtIn, intervalDays, keywords) VALUES (1, 1, 'VACCINE', 365, '[]')")
            db.execSQL("INSERT INTO procedure_types (id, dogId, name, intervalDays, keywords) VALUES (2, 1, 'Уши', 14, '[\"уши\"]')")
            db.execSQL(
                "INSERT INTO events (id, dogId, kind, procedureTypeId, at, drug, source, createdAt) " +
                    "VALUES (10, 1, 'PROCEDURE', 1, 1767225600000, 'Nobivac', 'VOICE', 1767225600000)",
            )
            db.execSQL("INSERT INTO events (id, dogId, kind, at, weightGrams, source, createdAt) VALUES (11, 1, 'WEIGHT', 1767225600000, 18600, 'TEXT', 1767225600000)")
            db.execSQL("INSERT INTO plans (id, dogId, procedureTypeId, dueDate) VALUES (5, 1, 2, 20480)")
        }

        helper.runMigrationsAndValidate(dbName, 5, true, *AppDatabase.MIGRATIONS).use { db ->
            db.query("SELECT name, breed, birthDate, photoUri, birthDayKnown, chipNumber, tattooNumber FROM dogs").use { c ->
                c.moveToFirst()
                assertEquals(listOf("Арчи", "бордер-колли"), listOf(c.getString(0), c.getString(1)))
                assertEquals(19420L, c.getLong(2))
                assertEquals("dog-1.jpg", c.getString(3))
                assertEquals(1, c.getInt(4))
                assertTrue(c.isNull(5) && c.isNull(6))
            }
            db.query("SELECT id, name, intervalDays, keywords, category, emoji FROM procedure_types ORDER BY id").use { c ->
                c.moveToFirst()
                assertEquals("VET", c.getString(4))
                assertTrue(c.isNull(5))
                c.moveToNext()
                assertEquals("Уши", c.getString(1))
                assertEquals(14, c.getInt(2))
                assertEquals("[\"уши\"]", c.getString(3))
                assertEquals("CARE", c.getString(4))
                assertTrue(c.isNull(5))
            }
            db.query("SELECT id, kind, drug, weightGrams FROM events ORDER BY id").use { c ->
                c.moveToFirst()
                assertEquals("Nobivac", c.getString(2))
                c.moveToNext()
                assertEquals(18600, c.getInt(3))
                assertEquals(false, c.moveToNext())
            }
            db.query("SELECT procedureTypeId, dueDate FROM plans").use { c ->
                c.moveToFirst()
                assertEquals(2L to 20480L, c.getLong(0) to c.getLong(1))
            }
        }
    }
}
