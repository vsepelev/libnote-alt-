package com.college.libnote

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.college.libnote.data.repository.BookRepository
import com.college.libnote.data.repository.PopularBookItem
import com.college.libnote.data.repository.SearchResult
import com.college.libnote.domain.model.Book
import com.college.libnote.domain.model.ReadingStatus
import com.college.libnote.domain.model.SavedBook
import com.college.libnote.ui.mascot.MascotEmotion
import com.college.libnote.ui.mascot.MascotUiState
import com.college.libnote.util.BookTranslator
import com.college.libnote.util.ContentFilter
import com.college.libnote.util.GenreUtils
import com.college.libnote.util.NetworkMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import com.college.libnote.domain.model.MovieSearchUiState



sealed interface SearchUiState {
    data object Loading : SearchUiState
    data class Success(
        val books: List<Book>,
        val isFromCache: Boolean,
        val lastUpdatedMillis: Long,
        val isStale: Boolean
    ) : SearchUiState
    data object Empty : SearchUiState
    data object NoCacheOffline : SearchUiState
    data class Error(val message: String) : SearchUiState
}

data class DetailUiState(
    val isLoading: Boolean = true,
    val book: Book? = null,
    val otherBooksByAuthor: List<Book> = emptyList(),
    val noteText: String = "",
    val readingStatus: ReadingStatus? = null,
    val userRating: Int? = null,
    val isSaved: Boolean = false,
    val saveMessage: String? = null,
    val isTranslating: Boolean = false,
    val translatedDescription: String? = null,
    val translateError: String? = null,
    val storeAvailability: com.college.libnote.util.StoreAvailabilityResult =
        com.college.libnote.util.StoreAvailabilityResult(),
    val ratingsBundle: com.college.libnote.util.BookRatingsBundle =
        com.college.libnote.util.BookRatingsBundle(),
    val forumDiscussions: com.college.libnote.util.ForumDiscussionResult =
        com.college.libnote.util.ForumDiscussionResult()
)

enum class PageCountFilter(val label: String) {
    ANY("Любой объём"),
    SHORT("До 200 стр."),
    MEDIUM("200–500 стр."),
    LONG("От 500 стр.")
}

enum class YearPeriodFilter(val label: String) {
    ANY("Все годы"),
    CLASSIC("До 2000 г."),
    MODERN("2000–2019 гг."),
    RECENT("С 2020 г.")
}

enum class SearchSortOrder(val label: String) {
    SMART("По похожести и релевантности"),
    RATING_DESC("По рейтингу Google Books"),
    YEAR_DESC("Сначала новые")
}

enum class PopularPeriod(val label: String) {
    WEEK("За неделю"),
    MONTH("За месяц"),
    YEAR("За год"),
    ALL_TIME("За всё время")
}

enum class PopularSource(val code: String, val label: String) {
    ALL("ALL", "Все источники"),
    CHITAI("CHITAI", "Читай-город"),
    LIVELIB("LIVELIB", "LiveLib"),
    GOOGLE("GOOGLE", "Google Books")
}

data class SearchFilterOptions(
    val onlyReadable: Boolean = false,
    val minRating: Double = 0.0,
    val pageCount: PageCountFilter = PageCountFilter.ANY,
    val yearPeriod: YearPeriodFilter = YearPeriodFilter.ANY,
    val sortOrder: SearchSortOrder = SearchSortOrder.SMART
) {
    val activeCount: Int
        get() = listOf(
            onlyReadable,
            minRating > 0.0,
            pageCount != PageCountFilter.ANY,
            yearPeriod != YearPeriodFilter.ANY,
            sortOrder != SearchSortOrder.SMART
        ).count { it }
}

class LibnoteViewModel(
    private val repository: BookRepository,
    networkMonitor: NetworkMonitor,
    private val prefs: SharedPreferences
) : ViewModel() {

    companion object {
        fun translateGenreToRu(rawGenre: String): String = GenreUtils.translateGenreToRu(rawGenre)
    }

    private val translator = BookTranslator()

    private val _isDarkTheme = MutableStateFlow(prefs.getBoolean("dark_theme", false))
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    private val _isThemeAnimating = MutableStateFlow(false)
    val isThemeAnimating: StateFlow<Boolean> = _isThemeAnimating.asStateFlow()

    private val _showMascot = MutableStateFlow(prefs.getBoolean("show_mascot", true))
    val showMascot: StateFlow<Boolean> = _showMascot.asStateFlow()

    private val _showMascotBubbles = MutableStateFlow(prefs.getBoolean("show_mascot_bubbles", true))
    val showMascotBubbles: StateFlow<Boolean> = _showMascotBubbles.asStateFlow()

    private val _enableMascotSfx = MutableStateFlow(prefs.getBoolean("enable_mascot_sfx", true))
    val enableMascotSfx: StateFlow<Boolean> = _enableMascotSfx.asStateFlow()

    private val _mascotState = MutableStateFlow(MascotUiState())
    val mascotState: StateFlow<MascotUiState> = _mascotState.asStateFlow()

    private var mascotEventCounter = 0L

    fun setShowMascot(enabled: Boolean) {
        _showMascot.value = enabled
        prefs.edit().putBoolean("show_mascot", enabled).apply()
        if (!enabled) resetMascotToIdle()
    }

    fun setShowMascotBubbles(enabled: Boolean) {
        _showMascotBubbles.value = enabled
        prefs.edit().putBoolean("show_mascot_bubbles", enabled).apply()
    }

    fun setEnableMascotSfx(enabled: Boolean) {
        _enableMascotSfx.value = enabled
        prefs.edit().putBoolean("enable_mascot_sfx", enabled).apply()
    }

    fun triggerMascot(emotion: MascotEmotion, customBubble: String? = null) {
        if (!_showMascot.value) return
        mascotEventCounter++
        _mascotState.value = MascotUiState(
            emotion = emotion,
            bubbleText = customBubble ?: emotion.defaultBubble,
            eventId = mascotEventCounter
        )
    }

    fun triggerMascotForStatus(status: ReadingStatus?) {
        val emotion = when (status) {
            ReadingStatus.DROPPED -> MascotEmotion.CRYING
            ReadingStatus.PLANNED -> MascotEmotion.CURIOUS
            ReadingStatus.READING -> MascotEmotion.HAPPY
            ReadingStatus.COMPLETED -> MascotEmotion.CELEBRATE
            null -> return
        }
        triggerMascot(emotion)
    }

    fun resetMascotToIdle() {
        mascotEventCounter++
        _mascotState.value = MascotUiState(
            emotion = MascotEmotion.IDLE,
            bubbleText = null,
            eventId = mascotEventCounter
        )
    }

    fun updateShelfBookStatus(savedBook: SavedBook, newStatus: ReadingStatus?) {
        viewModelScope.launch {
            repository.saveBookWithNoteAndStatus(
                book = savedBook.book,
                note = savedBook.userNote,
                status = newStatus,
                rating = savedBook.userRating
            )
            triggerMascotForStatus(newStatus)
        }
    }

    private val _movieSearchQuery = MutableStateFlow("")
    val movieSearchQuery: StateFlow<String> = _movieSearchQuery.asStateFlow()

    private val _movieSearchState = MutableStateFlow<MovieSearchUiState>(MovieSearchUiState.Idle)
    val movieSearchState: StateFlow<MovieSearchUiState> = _movieSearchState.asStateFlow()

    private var movieSearchJob: Job? = null

    fun onMovieSearchQueryChange(newQuery: String) {
        _movieSearchQuery.value = newQuery
        movieSearchJob?.cancel()
        if (newQuery.isBlank()) {
            _movieSearchState.value = MovieSearchUiState.Idle
            return
        }
        movieSearchJob = viewModelScope.launch {
            delay(280)
            executeMovieSearch(newQuery)
        }
    }

    fun submitMovieSearch(query: String = _movieSearchQuery.value) {
        _movieSearchQuery.value = query
        movieSearchJob?.cancel()
        if (query.isBlank()) {
            _movieSearchState.value = MovieSearchUiState.Idle
            return
        }
        viewModelScope.launch {
            executeMovieSearch(query)
        }
    }

    private suspend fun executeMovieSearch(query: String) {
        if (!isOnline.value) {
            _movieSearchState.value = MovieSearchUiState.Offline
            return
        }
        _movieSearchState.value = MovieSearchUiState.Loading
        try {
            val (movies, resolvedBookTitle) = repository.searchMoviesByBook(query)
            _movieSearchState.value = if (movies.isEmpty()) {
                MovieSearchUiState.Empty
            } else {
                MovieSearchUiState.Success(movies = movies, resolvedBookTitle = resolvedBookTitle)
            }
        } catch (e: Exception) {
            _movieSearchState.value = MovieSearchUiState.Error(
                e.localizedMessage ?: "Не удалось загрузить экранизации"
            )
        }
    }

    private var themeUnlockJob: Job? = null

    val isOnline: StateFlow<Boolean> = networkMonitor.onlineStatusFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), networkMonitor.isOnline())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchState = MutableStateFlow<SearchUiState>(SearchUiState.Empty)
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _recommendedBooks = MutableStateFlow<List<Book>>(emptyList())
    val recommendedBooks: StateFlow<List<Book>> = _recommendedBooks.asStateFlow()

    private val _isLoadingRecommendations = MutableStateFlow(false)
    val isLoadingRecommendations: StateFlow<Boolean> = _isLoadingRecommendations.asStateFlow()

    private val _popularPeriod = MutableStateFlow(PopularPeriod.WEEK)
    val popularPeriod: StateFlow<PopularPeriod> = _popularPeriod.asStateFlow()

    private val _popularSource = MutableStateFlow(PopularSource.ALL)
    val popularSource: StateFlow<PopularSource> = _popularSource.asStateFlow()

    private val _popularCategories = MutableStateFlow<Set<String>>(emptySet())
    val popularCategories: StateFlow<Set<String>> = _popularCategories.asStateFlow()

    private val _popularBooks = MutableStateFlow<List<PopularBookItem>>(emptyList())
    val popularBooks: StateFlow<List<PopularBookItem>> = _popularBooks.asStateFlow()

    private val _isLoadingPopular = MutableStateFlow(false)
    val isLoadingPopular: StateFlow<Boolean> = _isLoadingPopular.asStateFlow()

    private val _upcomingBooks = MutableStateFlow<List<PopularBookItem>>(emptyList())
    val upcomingBooks: StateFlow<List<PopularBookItem>> = _upcomingBooks.asStateFlow()

    private val _isLoadingUpcoming = MutableStateFlow(false)
    val isLoadingUpcoming: StateFlow<Boolean> = _isLoadingUpcoming.asStateFlow()

    private val _detailState = MutableStateFlow(DetailUiState())
    val detailState: StateFlow<DetailUiState> = _detailState.asStateFlow()

    private val _shelfQuery = MutableStateFlow("")
    val shelfQuery: StateFlow<String> = _shelfQuery.asStateFlow()

    private val _shelfStatusFilter = MutableStateFlow<ReadingStatus?>(null)
    val shelfStatusFilter: StateFlow<ReadingStatus?> = _shelfStatusFilter.asStateFlow()

    private val _isRefreshingShelf = MutableStateFlow(false)
    val isRefreshingShelf: StateFlow<Boolean> = _isRefreshingShelf.asStateFlow()

    private val _isAuthorSearchMode = MutableStateFlow(false)
    val isAuthorSearchMode: StateFlow<Boolean> = _isAuthorSearchMode.asStateFlow()

    private val _selectedGenreFilters = MutableStateFlow<Set<String>>(emptySet())
    val selectedGenreFilters: StateFlow<Set<String>> = _selectedGenreFilters.asStateFlow()

    private val _similarBookIds = MutableStateFlow<Set<String>>(emptySet())
    val similarBookIds: StateFlow<Set<String>> = _similarBookIds.asStateFlow()

    private val _searchFilters = MutableStateFlow(SearchFilterOptions())
    val searchFilters: StateFlow<SearchFilterOptions> = _searchFilters.asStateFlow()

    fun selectPopularPeriod(period: PopularPeriod) {
        _popularPeriod.value = period
        loadPopularBooks()
    }

    fun selectPopularSource(source: PopularSource) {
        _popularSource.value = source
        loadPopularBooks()
    }

    fun togglePopularCategory(category: String?) {
        if (category == null) {
            _popularCategories.value = emptySet()
        } else {
            val current = _popularCategories.value
            _popularCategories.value = if (category in current) current - category else current + category
        }
        loadPopularBooks()
    }

    fun loadPopularBooks() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val period = _popularPeriod.value.name
            val source = _popularSource.value.code
            val cats = _popularCategories.value

            val cached = repository.getCachedPopularBooks(period, source, cats)
            if (cached.isNotEmpty()) {
                _popularBooks.value = cached
            } else {
                _isLoadingPopular.value = true
            }

            _popularBooks.value = repository.getPopularBooks(
                periodCode = period,
                sourceCode = source,
                categoriesRu = cats
            )
            _isLoadingPopular.value = false
        }
    }


    fun loadUpcomingBooks() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val cached = repository.getCachedUpcomingBooks()
            if (cached.isNotEmpty()) {
                _upcomingBooks.value = cached
            } else {
                _isLoadingUpcoming.value = true
            }
            _upcomingBooks.value = repository.getUpcomingBooks()
            _isLoadingUpcoming.value = false
        }
    }



    private val _translatedUpcomingMap = MutableStateFlow<Map<String, String>>(emptyMap())
    val translatedUpcomingMap: StateFlow<Map<String, String>> = _translatedUpcomingMap.asStateFlow()

    private val _showTranslatedUpcoming = MutableStateFlow(false)
    val showTranslatedUpcoming: StateFlow<Boolean> = _showTranslatedUpcoming.asStateFlow()
    private val _isTranslatingUpcoming = MutableStateFlow(false)
    val isTranslatingUpcoming: StateFlow<Boolean> = _isTranslatingUpcoming.asStateFlow()
    fun toggleUpcomingTranslation() {
        val nextShow = !_showTranslatedUpcoming.value
        _showTranslatedUpcoming.value = nextShow
        if (!nextShow) return
        val booksToTranslate = _upcomingBooks.value
            .map { it.book }
            .filter { book ->
                book.id !in _translatedUpcomingMap.value && translator.needsTranslation(book.description)
            }
        if (booksToTranslate.isEmpty()) return
        viewModelScope.launch {
            _isTranslatingUpcoming.value = true
            val semaphore = kotlinx.coroutines.sync.Semaphore(4)
            kotlinx.coroutines.coroutineScope {
                booksToTranslate.map { book ->
                    async(kotlinx.coroutines.Dispatchers.IO) {
                        semaphore.acquire()
                        try {
                            translator.translateToRussian(
                                text = book.description,
                                bookTitle = book.title,
                                bookAuthors = book.authors
                            ).onSuccess { translated ->
                                _translatedUpcomingMap.update { it + (book.id to translated) }
                            }
                        } finally {
                            semaphore.release()
                        }
                    }
                }.awaitAll()
            }
            _isTranslatingUpcoming.value = false
        }
    }


    fun updateSearchFilters(newFilters: SearchFilterOptions) {
        _searchFilters.value = newFilters
    }
    fun resetSearchFilters() {
        _searchFilters.value = SearchFilterOptions()
    }
    fun toggleAuthorSearchMode(enabled: Boolean) {
        _isAuthorSearchMode.value = enabled
        if (_searchQuery.value.isNotBlank()) {
            onChipOrSubmitSearch(_searchQuery.value)
        }
    }
    fun toggleGenreFilter(genre: String?) {
        if (genre == null) {
            _selectedGenreFilters.value = emptySet()
        } else {
            val current = _selectedGenreFilters.value
            _selectedGenreFilters.value = if (genre in current) current - genre else current + genre
        }
        val selected = _selectedGenreFilters.value
        if (_searchQuery.value.isBlank() && selected.isNotEmpty()) {
            viewModelScope.launch {
                _searchState.value = SearchUiState.Loading
                val combinedQuery = selected.joinToString(" OR ") { "\"$it\"" }

                when (val res = repository.searchBooks(combinedQuery, authorOnly = false)) {
                    is SearchResult.Success -> {
                        val ranked = repository.rankBooksByShelfSimilarity(res.books)
                        _similarBookIds.value = ranked.filter { it.second }.map { it.first.id }.toSet()
                        _searchState.value = SearchUiState.Success(
                            ranked.map { it.first }, res.isFromCache, res.lastUpdatedMillis, res.isStale
                        )
                    }
                    SearchResult.Empty -> _searchState.value = SearchUiState.Empty
                    SearchResult.NoCacheOffline -> _searchState.value = SearchUiState.NoCacheOffline
                    is SearchResult.Error -> _searchState.value = SearchUiState.Error(res.message)
                }
            }
        } else if (_searchQuery.value.isBlank() && selected.isEmpty()) {
            _searchState.value = SearchUiState.Empty
            refreshRecommendations()
        }
    }
    val savedBooks: StateFlow<List<SavedBook>> = combine(
        repository.observeSavedBooks(),
        _shelfQuery,
        _shelfStatusFilter
    ) { list, query, statusFilter ->
        val q = query.trim().lowercase()
        list.filter { item ->
            val matchesStatus = statusFilter == null || item.readingStatus == statusFilter
            val matchesQuery = q.isEmpty() ||
                    item.book.title.lowercase().contains(q) ||
                    item.book.authors.lowercase().contains(q) ||
                    item.userNote.lowercase().contains(q)
            matchesStatus && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private var searchJob: Job? = null
    init {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            launch { refreshRecommendations() }
            kotlinx.coroutines.delay(450L)
            launch { loadPopularBooks() }
            kotlinx.coroutines.delay(450L)
            launch { loadUpcomingBooks() }
        }
    }
    fun refreshRecommendations() {
        viewModelScope.launch {
            _isLoadingRecommendations.value = true
            _recommendedBooks.value = repository.getRecommendedBooks()
            _isLoadingRecommendations.value = false
        }
    }
    fun toggleTheme() {
        if (_isThemeAnimating.value) return
        _isThemeAnimating.value = true
        val next = !_isDarkTheme.value
        _isDarkTheme.value = next
        prefs.edit().putBoolean("dark_theme", next).apply()
        themeUnlockJob?.cancel()
        themeUnlockJob = viewModelScope.launch {
            delay(3150L)
            _isThemeAnimating.value = false
        }
    }
    fun onThemeAnimationFinished() {
        themeUnlockJob?.cancel()
        _isThemeAnimating.value = false
    }
    fun onSearchQueryChange(newQuery: String) {
        _searchQuery.value = newQuery
        searchJob?.cancel()
        if (newQuery.isBlank()) {
            if (_selectedGenreFilters.value.isNotEmpty()) {
                searchBySelectedGenres(_selectedGenreFilters.value)
            } else {
                _searchState.value = SearchUiState.Empty
                refreshRecommendations()
            }
            return
        }
        searchJob = viewModelScope.launch {
            delay(500)
            executeSearch(newQuery)
        }
    }

    fun onChipOrSubmitSearch(query: String) {
        _searchQuery.value = query
        searchJob?.cancel()
        if (query.isBlank()) {
            if (_selectedGenreFilters.value.isNotEmpty()) {
                searchBySelectedGenres(_selectedGenreFilters.value)
            } else {
                _searchState.value = SearchUiState.Empty
                refreshRecommendations()
            }
            return
        }
        executeSearch(query)
    }

    private fun searchBySelectedGenres(selected: Set<String>) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _searchState.value = SearchUiState.Loading
            val combinedQuery = selected.joinToString(" OR ") { "\"$it\"" }
            when (val res = repository.searchBooks(combinedQuery, authorOnly = false)) {
                is SearchResult.Success -> {
                    val ranked = repository.rankBooksByShelfSimilarity(res.books)
                    _similarBookIds.value = ranked.filter { it.second }.map { it.first.id }.toSet()
                    _searchState.value = SearchUiState.Success(
                        ranked.map { it.first }, res.isFromCache, res.lastUpdatedMillis, res.isStale
                    )
                }
                SearchResult.Empty -> _searchState.value = SearchUiState.Empty
                SearchResult.NoCacheOffline -> _searchState.value = SearchUiState.NoCacheOffline
                is SearchResult.Error -> _searchState.value = SearchUiState.Error(res.message)
            }
        }
    }

    private fun executeSearch(query: String) {
        viewModelScope.launch {
            if (!ContentFilter.isQueryAllowedLocal(query)) {
                _searchState.value = SearchUiState.Error(
                    "Доступ к запрашиваемым материалам ограничен в соответствии с законодательством РФ."
                )
                return@launch
            }
            _searchState.value = SearchUiState.Loading
            _searchState.value = when (val res = repository.searchBooks(query, authorOnly = _isAuthorSearchMode.value)) {
                is SearchResult.Success -> {
                    val (rankedBooks, similarIds) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        val ranked = repository.rankBooksByShelfSimilarity(res.books)
                        val ids = ranked.filter { it.second }.map { it.first.id }.toSet()
                        ranked.map { it.first } to ids
                    }
                    _similarBookIds.value = similarIds
                    SearchUiState.Success(
                        rankedBooks, res.isFromCache, res.lastUpdatedMillis, res.isStale
                    )
                }
                SearchResult.Empty -> SearchUiState.Empty
                SearchResult.NoCacheOffline -> SearchUiState.NoCacheOffline
                is SearchResult.Error -> SearchUiState.Error(res.message)
            }
        }
    }

    private var detailLoadJob: Job? = null

    fun loadBookDetail(bookId: String) {
        detailLoadJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            _detailState.value = DetailUiState(isLoading = true)
            val bundle = repository.getBookDetails(bookId)
            val alreadySaved = savedBooks.value.any { it.book.id == bookId }
            val loadedBook = bundle.book
            _detailState.value = DetailUiState(
                isLoading = false,
                book = loadedBook,
                otherBooksByAuthor = bundle.otherBooksByAuthor,
                noteText = bundle.note,
                readingStatus = bundle.status,
                userRating = bundle.userRating,
                isSaved = alreadySaved,
                storeAvailability = com.college.libnote.util.StoreAvailabilityResult(isChecking = loadedBook != null),
                ratingsBundle = com.college.libnote.util.BookRatingsBundle(isLoading = loadedBook != null),
                forumDiscussions = com.college.libnote.util.ForumDiscussionResult(isChecking = loadedBook != null)
            )
            if (loadedBook != null) {
                triggerMascot(MascotEmotion.INVITE_BOOK)
                val availabilityDeferred = async {
                    com.college.libnote.util.StoreAvailabilityChecker
                        .checkAllStores(loadedBook.title, loadedBook.authors)
                }
                val ratingsDeferred = async {
                    com.college.libnote.util.BookRatingsFetcher
                        .fetchAllRatings(
                            title = loadedBook.title,
                            authors = loadedBook.authors,
                            googleRating = loadedBook.averageRating,
                            isbn = loadedBook.isbn
                        )
                }
                val forumDeferred = async {
                    com.college.libnote.util.ForumAvailabilityChecker
                        .checkBookDiscussions(loadedBook.title, loadedBook.authors)
                }
                _detailState.update {
                    it.copy(
                        storeAvailability = availabilityDeferred.await(),
                        ratingsBundle = ratingsDeferred.await(),
                        forumDiscussions = forumDeferred.await()
                    )
                }
            }
        }
    }
    fun onNoteChanged(text: String) {
        _detailState.update { it.copy(noteText = text, saveMessage = null) }
    }
    fun onReadingStatusChanged(clickedStatus: ReadingStatus) {
        val nextStatus = if (_detailState.value.readingStatus == clickedStatus) null else clickedStatus
        triggerMascotForStatus(nextStatus)
        _detailState.update { it.copy(readingStatus = nextStatus, saveMessage = null) }
        val currentBook = _detailState.value.book ?: return
        if (_detailState.value.isSaved) {
            viewModelScope.launch {
                repository.saveBookWithNoteAndStatus(
                    book = currentBook,
                    note = _detailState.value.noteText,
                    status = nextStatus,
                    rating = _detailState.value.userRating
                )
                _detailState.update {
                    it.copy(
                        saveMessage = if (nextStatus != null) "Статус: ${nextStatus.label}" else "Статус снят"
                    )
                }
            }
        }
    }
    fun onDetailRatingChanged(clickedRating: Int) {
        val currentBook = _detailState.value.book ?: return
        val nextRating = if (_detailState.value.userRating == clickedRating) null else clickedRating
        _detailState.update {
            it.copy(
                userRating = nextRating,
                isSaved = true,
                saveMessage = if (nextRating != null) "Оценка: $nextRating из 5" else "Оценка снята"
            )
        }
        viewModelScope.launch {
            repository.rateBook(currentBook, nextRating)
            refreshRecommendations()
        }
    }
    fun rateBookFromShelf(book: Book, clickedRating: Int, currentRating: Int?) {
        val nextRating = if (currentRating == clickedRating) null else clickedRating
        viewModelScope.launch {
            repository.rateBook(book, nextRating)
            refreshRecommendations()
        }
    }
    fun saveCurrentBook() {
        val currentBook = _detailState.value.book ?: return
        viewModelScope.launch {
            repository.saveBookWithNoteAndStatus(
                book = currentBook,
                note = _detailState.value.noteText,
                status = _detailState.value.readingStatus,
                rating = _detailState.value.userRating
            )
            _detailState.update { it.copy(isSaved = true, saveMessage = "Сохранено на полку") }
            val st = _detailState.value.readingStatus
            if (st != null) {
                triggerMascotForStatus(st)
            } else {
                triggerMascot(MascotEmotion.CURIOUS, "Сохранила книгу на полку!")
            }
        }
    }
    fun canTranslateCurrentBook(): Boolean {
        val desc = _detailState.value.book?.description ?: return false
        return translator.needsTranslation(desc)
    }
    fun translateBookDescription() {
        val currentBook = _detailState.value.book ?: return
        if (_detailState.value.translatedDescription != null) {
            _detailState.update { it.copy(translatedDescription = null) }
            return
        }
        viewModelScope.launch {
            _detailState.update { it.copy(isTranslating = true, translateError = null) }
            translator.translateToRussian(
                text = currentBook.description,
                bookTitle = currentBook.title,
                bookAuthors = currentBook.authors
            ).fold(
                onSuccess = { result ->
                    _detailState.update { it.copy(isTranslating = false, translatedDescription = result) }
                },
                onFailure = { error ->
                    _detailState.update {
                        it.copy(isTranslating = false, translateError = error.message ?: "Ошибка перевода")
                    }
                }
            )
        }
    }
    fun onShelfQueryChange(q: String) {
        _shelfQuery.value = q
    }
    fun onShelfStatusFilterChange(status: ReadingStatus?) {
        _shelfStatusFilter.value = status
    }
    fun deleteFromShelf(bookId: String) {
        viewModelScope.launch {
            repository.deleteSavedBook(bookId)
            refreshRecommendations()
        }
    }
    fun refreshShelfMetadata(onResult: (String) -> Unit) {
        viewModelScope.launch {
            _isRefreshingShelf.value = true
            val res = repository.refreshSavedBooksMetadata()
            _isRefreshingShelf.value = false
            res.fold(
                onSuccess = { onResult("Обновлено книг: $it") },
                onFailure = { onResult(it.message ?: "Ошибка обновления") }
            )
        }
    }
    private val _activeReaderBookId = MutableStateFlow("")
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeBookAnnotations = _activeReaderBookId
        .flatMapLatest { id ->
            if (id.isBlank()) flowOf(emptyList()) else repository.observeBookAnnotations(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun setActiveReaderBook(bookId: String) {
        _activeReaderBookId.value = bookId
    }
    fun toggleBookmark(bookId: String, pageIndex: Int, totalPages: Int, isBookmarked: Boolean) {
        viewModelScope.launch {
            repository.togglePageBookmark(bookId, pageIndex, totalPages, isBookmarked)
        }
    }
    fun saveTextAnnotation(bookId: String, pageIndex: Int, totalPages: Int, quote: String, comment: String) {
        if (quote.isBlank() && comment.isBlank()) return
        viewModelScope.launch {
            repository.addTextHighlightNote(bookId, pageIndex, totalPages, quote, comment)
        }
    }
    fun removeAnnotation(id: Long) {
        viewModelScope.launch { repository.deleteAnnotation(id) }
    }
    class Factory(
        private val repository: BookRepository,
        private val networkMonitor: NetworkMonitor,
        private val prefs: SharedPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LibnoteViewModel(repository, networkMonitor, prefs) as T
    }
}
