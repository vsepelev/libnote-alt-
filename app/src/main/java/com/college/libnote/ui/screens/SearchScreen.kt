package com.college.libnote.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.college.libnote.LibnoteViewModel
import com.college.libnote.PageCountFilter
import com.college.libnote.SearchFilterOptions
import com.college.libnote.SearchSortOrder
import com.college.libnote.SearchUiState
import com.college.libnote.YearPeriodFilter
import com.college.libnote.domain.model.Book
import java.text.SimpleDateFormat
import java.util.*
import android.app.Activity
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.ui.platform.LocalContext
import com.college.libnote.ui.mascot.MascotEmotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    viewModel: LibnoteViewModel,
    onBookClick: (String) -> Unit,
    onThemeToggleWithOrigin: (Offset) -> Unit = { viewModel.toggleTheme() },
    onExitApp: () -> Unit = {}
) {
    val query by viewModel.searchQuery.collectAsState()
    val state by viewModel.searchState.collectAsState()
    val recommendedBooks by viewModel.recommendedBooks.collectAsState()
    val isLoadingRecommendations by viewModel.isLoadingRecommendations.collectAsState()
    val isAuthorMode by viewModel.isAuthorSearchMode.collectAsState()
    val selectedGenres by viewModel.selectedGenreFilters.collectAsState()
    val similarBookIds by viewModel.similarBookIds.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val filters by viewModel.searchFilters.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val showMascot by viewModel.showMascot.collectAsState()
    var showFilterPanel by remember { mutableStateOf(false) }

    var themeButtonCenter by remember { mutableStateOf(Offset.Zero) }

    val themeRotation by animateFloatAsState(
        targetValue = if (isDarkTheme) 180f else 0f,
        animationSpec = tween(durationMillis = 1200),
        label = "themeIconRotation"
    )

    val genreOptions = remember {
        listOf(
            "Художественная литература",
            "История",
            "Наука",
            "Программирование и IT",
            "Философия",
            "Психология",
            "Экономика",
            "Биографии",
            "Поэзия",
            "Искусство",
            "Медицина",
            "Право"
        )
    }

    LaunchedEffect(Unit) {
        if (query.isBlank() && selectedGenres.isEmpty()) {
            viewModel.refreshRecommendations()
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Libnote", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

            IconButton(
                onClick = { onExitApp() }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = "Выйти из приложения",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val statusText = when {
                    !isOnline -> "Офлайн"
                    state is SearchUiState.Success && (state as SearchUiState.Success).isStale -> "Кэш >7 дн."
                    else -> "Онлайн"
                }
                AssistChip(onClick = {}, label = { Text(statusText) })
                IconButton(
                    onClick = { onThemeToggleWithOrigin(themeButtonCenter) },
                    modifier = Modifier.onGloballyPositioned { coords ->
                        themeButtonCenter = coords.boundsInRoot().center
                    }
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = "Сменить тему",
                        modifier = Modifier.rotate(themeRotation)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = !isAuthorMode,
                onClick = { viewModel.toggleAuthorSearchMode(false) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = { SegmentedButtonDefaults.Icon(active = !isAuthorMode) }
            ) {
                Text("Все книги", maxLines = 1)
            }
            SegmentedButton(
                selected = isAuthorMode,
                onClick = { viewModel.toggleAuthorSearchMode(true) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = {
                    Icon(
                        imageVector = Icons.Default.PersonSearch,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            ) {
                Text("Поиск по автору", maxLines = 1)
            }
        }

        Spacer(Modifier.height(10.dp))

        val totalBadgeCount = filters.activeCount + selectedGenres.size
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onSearchQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    if (isAuthorMode) "Имя автора (например, Достоевский)..." else "Название, автор или тема...",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(if (isAuthorMode) Icons.Default.Person else Icons.Default.Search, contentDescription = null)
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Очистить")
                        }
                    }
                    BadgedBox(
                        badge = {
                            if (totalBadgeCount > 0) {
                                Badge { Text("$totalBadgeCount") }
                            }
                        },
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = { showFilterPanel = !showFilterPanel },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Фильтры и категории",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )

        if (selectedGenres.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(selectedGenres.toList()) { genre ->
                    FilterChip(
                        selected = true,
                        onClick = { viewModel.toggleGenreFilter(genre) },
                        label = { Text(genre) },
                        trailingIcon = {
                            Icon(Icons.Default.Close, contentDescription = "Убрать", modifier = Modifier.size(14.dp))
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        AnimatedVisibility(visible = showFilterPanel) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Фильтры и категории", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (totalBadgeCount > 0) {
                            TextButton(
                                onClick = {
                                    viewModel.resetSearchFilters()
                                    viewModel.toggleGenreFilter(null)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text("Сбросить ($totalBadgeCount)")
                            }
                        }
                    }
                    Text(
                        text = if (selectedGenres.isEmpty()) "Категории (можно выбрать несколько):"
                        else "Выбрано категорий: ${selectedGenres.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        genreOptions.forEach { genre ->
                            val isSelected = genre in selectedGenres
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.toggleGenreFilter(genre) },
                                label = { Text(genre, style = MaterialTheme.typography.labelMedium) },
                                leadingIcon = if (isSelected) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    FilterChip(
                        selected = filters.onlyReadable,
                        onClick = { viewModel.updateSearchFilters(filters.copy(onlyReadable = !filters.onlyReadable)) },
                        label = { Text("Только доступные для чтения онлайн") },
                        leadingIcon = if (filters.onlyReadable) {
                            { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                        } else null
                    )
                    Text("Минимальный рейтинг:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(0.0 to "Любой", 3.5 to "От 3.5 ★", 4.0 to "От 4.0 ★", 4.5 to "От 4.5 ★")) { (rate, title) ->
                            FilterChip(
                                selected = filters.minRating == rate,
                                onClick = { viewModel.updateSearchFilters(filters.copy(minRating = rate)) },
                                label = { Text(title) }
                            )
                        }
                    }
                    Text("Объём книги:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PageCountFilter.entries) { option ->
                            FilterChip(
                                selected = filters.pageCount == option,
                                onClick = { viewModel.updateSearchFilters(filters.copy(pageCount = option)) },
                                label = { Text(option.label) }
                            )
                        }
                    }
                    Text("Год издания:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(YearPeriodFilter.entries) { period ->
                            FilterChip(
                                selected = filters.yearPeriod == period,
                                onClick = { viewModel.updateSearchFilters(filters.copy(yearPeriod = period)) },
                                label = { Text(period.label) }
                            )
                        }
                    }
                    Text("Сортировка:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(SearchSortOrder.entries) { order ->
                            FilterChip(
                                selected = filters.sortOrder == order,
                                onClick = { viewModel.updateSearchFilters(filters.copy(sortOrder = order)) },
                                label = { Text(order.label) }
                            )
                        }
                    }
                }
            }
        }
        when (val s = state) {
            SearchUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            SearchUiState.Empty -> {
                if (query.isBlank() && selectedGenres.isEmpty()) {
                    if (isLoadingRecommendations && recommendedBooks.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (recommendedBooks.isNotEmpty()) {
                        val filteredRecommendations = remember(recommendedBooks, filters) {
                            applyDeepFilters(recommendedBooks, emptySet(), filters)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Подобрано по вашим оценкам",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${filteredRecommendations.size} книг",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(
                                items = filteredRecommendations,
                                key = { it.id },
                                contentType = { "book_item" }
                            ) { book ->
                                BookListCard(
                                    book = book,
                                    badgeText = "Рекомендовано",
                                    onClick = { onBookClick(book.id) }
                                )
                            }
                        }

                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Введите название книги, имя автора или выберите жанры в фильтре",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("По вашему запросу книги не найдены")
                    }
                }
            }
            SearchUiState.NoCacheOffline -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Нет подключения к сети и сохранённого кэша для этого запроса")
            }
            is SearchUiState.Error -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(s.message, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { viewModel.onChipOrSubmitSearch(query) }) { Text("Повторить") }
            }
            is SearchUiState.Success -> {
                val filteredBooks = remember(s.books, selectedGenres, filters) {
                    applyDeepFilters(s.books, selectedGenres, filters)
                }

                val dateStr = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(s.lastUpdatedMillis))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (s.isFromCache) "Из кэша • обновлено $dateStr" else "Актуально • $dateStr",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (s.isStale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("${filteredBooks.size} книг", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(
                        items = filteredBooks,
                        key = { it.id },
                        contentType = { "book_item" }
                    ) { book ->
                        val isSimilar = book.id in similarBookIds
                        BookListCard(
                            book = book,
                            badgeText = if (isSimilar) "Похоже на ваши книги" else null,
                            onClick = { onBookClick(book.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookListCard(
    book: Book,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                    .data(book.thumbnailUrl)
                    .size(220, 330)
                    .crossfade(false)
                    .build(),
                contentDescription = book.title,
                modifier = Modifier
                    .size(56.dp, 82.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.LightGray),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text = book.title,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = book.authors,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = book.publishedYear,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    book.averageRating?.let { rating ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFFFB300),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = "$rating",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}


private fun applyDeepFilters(
    books: List<Book>,
    selectedGenres: Set<String>,
    filters: SearchFilterOptions
): List<Book> {
    val filtered = books.filter { book ->
        val matchesGenre = selectedGenres.isEmpty() || book.categories.any { raw ->
            val ru = LibnoteViewModel.translateGenreToRu(raw)
            selectedGenres.any { sel ->
                ru.equals(sel, ignoreCase = true) || raw.equals(sel, ignoreCase = true)
            }
        }
        val matchesReadable = !filters.onlyReadable ||
                book.isPublicDomain || book.viewability == "ALL_PAGES" || book.viewability == "PARTIAL"
        val matchesRating = filters.minRating <= 0.0 || (book.averageRating ?: 0.0) >= filters.minRating
        val pages = book.pageCount
        val matchesPages = when (filters.pageCount) {
            PageCountFilter.ANY -> true
            PageCountFilter.SHORT -> pages != null && pages < 200
            PageCountFilter.MEDIUM -> pages != null && pages in 200..500
            PageCountFilter.LONG -> pages != null && pages > 500
        }
        val yearInt = book.publishedYear.trim().take(4).toIntOrNull()
        val matchesYear = when (filters.yearPeriod) {
            YearPeriodFilter.ANY -> true
            YearPeriodFilter.CLASSIC -> yearInt != null && yearInt < 2000
            YearPeriodFilter.MODERN -> yearInt != null && yearInt in 2000..2019
            YearPeriodFilter.RECENT -> yearInt != null && yearInt >= 2020
        }
        matchesGenre && matchesReadable && matchesRating && matchesPages && matchesYear
    }

    val resultList = if (filtered.isEmpty() && selectedGenres.isNotEmpty() && filters.activeCount == 0) {
        books
    } else {
        filtered
    }

    return when (filters.sortOrder) {
        SearchSortOrder.SMART -> resultList
        SearchSortOrder.RATING_DESC -> resultList.sortedByDescending { it.averageRating ?: 0.0 }
        SearchSortOrder.YEAR_DESC -> resultList.sortedByDescending { it.publishedYear.trim().take(4).toIntOrNull() ?: 0 }
    }
}