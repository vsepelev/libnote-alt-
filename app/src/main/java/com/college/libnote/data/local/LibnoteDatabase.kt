package com.college.libnote.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CachedBookEntity::class, SavedBookEntity::class, BookAnnotationEntity::class],
    version = 5,
    exportSchema = true
)
abstract class LibnoteDatabase : RoomDatabase() {
    abstract fun libnoteDao(): LibnoteDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_books ADD COLUMN publisher TEXT")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN pageCount INTEGER")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN isbn TEXT")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN averageRating REAL")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN isPublicDomain INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN viewability TEXT NOT NULL DEFAULT 'NO_PAGES'")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN webReaderLink TEXT")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN buyLink TEXT")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN infoLink TEXT")

                db.execSQL("ALTER TABLE saved_books ADD COLUMN publisher TEXT")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN pageCount INTEGER")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN isbn TEXT")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN averageRating REAL")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN isPublicDomain INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN viewability TEXT NOT NULL DEFAULT 'NO_PAGES'")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN webReaderLink TEXT")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN buyLink TEXT")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN infoLink TEXT")
                db.execSQL("ALTER TABLE saved_books ADD COLUMN readingStatus TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_annotations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookId` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `totalPagesSnapshot` INTEGER NOT NULL,
                        `quoteText` TEXT NOT NULL,
                        `comment` TEXT NOT NULL,
                        `isBookmark` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_annotations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookId` TEXT NOT NULL,
                        `pageIndex` INTEGER NOT NULL,
                        `totalPagesSnapshot` INTEGER NOT NULL,
                        `quoteText` TEXT NOT NULL,
                        `comment` TEXT NOT NULL,
                        `isBookmark` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE saved_books ADD COLUMN userRating INTEGER")
            }
        }
    }
}
