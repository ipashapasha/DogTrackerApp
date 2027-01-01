package com.example.dogtracker.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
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
}
