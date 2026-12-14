package com.college.libnote

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.college.libnote.data.local.LibnoteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val testDbName = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        LibnoteDatabase::class.java
    )

    @Test
    fun migrate1To5_preservesSavedBooksAndNotes() {
        helper.createDatabase(testDbName, 1).apply {
            execSQL(
                """
                INSERT INTO saved_books VALUES (
                    'book_1', 'История России', 'А. С. Орлов', '2021',
                    'Учебник', 'История', NULL, 'Глава 4 к семинару', 1700000000, 1700000000
                )
                """.trimIndent()
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            testDbName,
            5,
            true,
            LibnoteDatabase.MIGRATION_1_2,
            LibnoteDatabase.MIGRATION_2_3,
            LibnoteDatabase.MIGRATION_3_4,
            LibnoteDatabase.MIGRATION_4_5
        )
        val cursor = db.query(
            "SELECT title, userNote, readingStatus, userRating, isPublicDomain FROM saved_books WHERE bookId = 'book_1'"
        )
        cursor.moveToFirst()
        assertEquals("История России", cursor.getString(0))
        assertEquals("Глава 4 к семинару", cursor.getString(1))
        assertNull(cursor.getString(2))
        assertNull(cursor.getString(3))
        assertEquals(0, cursor.getInt(4))
        cursor.close()
    }
}
