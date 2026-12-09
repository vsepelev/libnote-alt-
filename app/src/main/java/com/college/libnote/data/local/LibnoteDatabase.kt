package com.college.libnote.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CachedBookEntity::class, SavedBookEntity::class, BookAnnotationEntity::class],
    version = 4,
    exportSchema = true
)


abstract class LibnoteDatabase : RoomDatabase() {
    abstract fun libnoteDao(): LibnoteDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Добавляем новые колонки в cached_books
                db.execSQL("ALTER TABLE cached_books ADD COLUMN publisher TEXT")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN pageCount INTEGER")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN isbn TEXT")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN averageRating REAL")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN isPublicDomain INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN viewability TEXT NOT NULL DEFAULT 'NO_PAGES'")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN webReaderLink TEXT")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN buyLink TEXT")
                db.execSQL("ALTER TABLE cached_books ADD COLUMN infoLink TEXT")

                // Добавляем новые колонки и статус чтения в saved_books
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
    }
}
