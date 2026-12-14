package com.college.libnote.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LibnoteDao {
    @Query("SELECT * FROM cached_books WHERE searchQueryTag = :queryTag ORDER BY title ASC")
    suspend fun getCachedSearch(queryTag: String): List<CachedBookEntity>

    @Query("SELECT * FROM cached_books WHERE id = :bookId LIMIT 1")
    suspend fun getCachedBookById(bookId: String): CachedBookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedBooks(books: List<CachedBookEntity>)

    @Query("DELETE FROM cached_books WHERE searchQueryTag = :queryTag")
    suspend fun clearCacheForQuery(queryTag: String)

    @Query("SELECT * FROM saved_books ORDER BY savedAtMillis DESC")
    fun observeSavedBooks(): Flow<List<SavedBookEntity>>

    @Query("SELECT * FROM saved_books")
    suspend fun getAllSavedBooksOnce(): List<SavedBookEntity>

    @Query("SELECT * FROM saved_books WHERE userRating IS NOT NULL")
    suspend fun getRatedBooksOnce(): List<SavedBookEntity>

    @Query("SELECT * FROM saved_books WHERE bookId = :bookId LIMIT 1")
    suspend fun getSavedBookById(bookId: String): SavedBookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedBook(book: SavedBookEntity)

    @Query("UPDATE saved_books SET userRating = :rating WHERE bookId = :bookId")
    suspend fun updateBookRating(bookId: String, rating: Int?)

    @Query("DELETE FROM saved_books WHERE bookId = :bookId")
    suspend fun deleteSavedBook(bookId: String)

    @Query("SELECT * FROM book_annotations WHERE bookId = :bookId ORDER BY pageIndex ASC, createdAtMillis DESC")
    fun observeAnnotationsForBook(bookId: String): Flow<List<BookAnnotationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnnotation(item: BookAnnotationEntity)

    @Query("DELETE FROM book_annotations WHERE id = :id")
    suspend fun deleteAnnotationById(id: Long)

    @Query("DELETE FROM book_annotations WHERE bookId = :bookId AND pageIndex = :pageIndex AND isBookmark = 1")
    suspend fun removePageBookmark(bookId: String, pageIndex: Int)

    @Query("""
        UPDATE saved_books 
        SET title = :title, 
            authors = :authors, 
            publisher = :publisher,
            publishedYear = :publishedYear, 
            pageCount = :pageCount,
            isbn = :isbn,
            averageRating = :averageRating,
            description = :description, 
            categoriesSerialized = :categoriesSerialized, 
            thumbnailUrl = :thumbnailUrl,
            isPublicDomain = :isPublicDomain,
            viewability = :viewability,
            webReaderLink = :webReaderLink,
            buyLink = :buyLink,
            infoLink = :infoLink,
            metadataUpdatedAtMillis = :updatedAt
        WHERE bookId = :bookId
    """)
    suspend fun updateSavedBookMetadata(
        bookId: String,
        title: String,
        authors: String,
        publisher: String?,
        publishedYear: String,
        pageCount: Int?,
        isbn: String?,
        averageRating: Double?,
        description: String,
        categoriesSerialized: String,
        thumbnailUrl: String?,
        isPublicDomain: Boolean,
        viewability: String,
        webReaderLink: String?,
        buyLink: String?,
        infoLink: String?,
        updatedAt: Long
    )
}

