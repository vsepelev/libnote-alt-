package com.college.libnote.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.college.libnote.SearchUiState
import com.college.libnote.domain.model.Book
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun SearchScreen(
    viewModel: LibnoteViewModel,
    onBookClick: (String) -> Unit,
    onThemeToggleWithOrigin: (Offset) -> Unit = { viewModel.toggleTheme() }
) {
    val query by viewModel.searchQuery.collectAsState()
    val state by viewModel.searchState.collectAsState()
    val recommendedBooks by viewModel.recommendedBooks.collectAsState()
    val isLoadingRecommendations by viewModel.isLoadingRecommendations.collectAsState()
    val isAuthorMode by viewModel.isAuthorSearchMode.collectAsState()
    val selectedGenre by viewModel.selectedGenreFilter.collectAsState()
    val similarBookIds by viewModel.similarBookIds.collectAsState()
    val savedBooks by viewModel.savedBooks.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()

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
        if (query.isBlank() && selectedGenre == null) {
            viewModel.refreshRecommendations()
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Libnote", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val statusText = when {
                    !isOnline -> "Офлайн-режим"
                    state is SearchUiState.Success && (state as SearchUiState.Success).isStale -> "Кэш устарел (>7 дн.)"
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

        Spacer(Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !isAuthorMode,
                onClick = { viewModel.toggleAuthorSearchMode(false) },
                label = { Text("Все книги") },
                leadingIcon = if (!isAuthorMode) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null
            )
            FilterChip(
                selected = isAuthorMode,
                onClick = { viewModel.toggleAuthorSearchMode(true) },
                label = { Text("Поиск по автору") },
                leadingIcon = {
                    Icon(Icons.Default.PersonSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            )
        }

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onSearchQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(if (isAuthorMode) "Введите имя автора (например, Достоевский)..." else "Поиск книг, авторов, тем...")
            },
            leadingIcon = {
                Icon(if (isAuthorMode) Icons.Default.Person else Icons.Default.Search, null)
            },
            trailingIcon = {
                Row {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Очистить")
                        }
                    }
                    IconButton(onClick = { viewModel.onChipOrSubmitSearch(query) }) {
                        Icon(Icons.Default.Search, contentDescription = "Найти")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp)
        )

        Spacer(Modifier.height(8.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = selectedGenre == null,
                    onClick = { viewModel.selectGenreFilter(null) },
                    label = { Text("Все жанры") }
                )
            }
            items(genreOptions) { genre ->
                FilterChip(
                    selected = selectedGenre.equals(genre, ignoreCase = true),
                    onClick = { viewModel.selectGenreFilter(genre) },
                    label = { Text(genre) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        when (val s = state) {
            SearchUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            SearchUiState.Empty -> {
                if (query.isBlank() && selectedGenre == null) {
                    if (isLoadingRecommendations && recommendedBooks.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (recommendedBooks.isNotEmpty()) {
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
                                text = "${recommendedBooks.size} книг",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(recommendedBooks, key = { it.id }) { book ->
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
                                "Введите название книги, имя автора или выберите жанр выше",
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
                val filteredBooks = remember(s.books, selectedGenre) {
                    if (selectedGenre == null) s.books
                    else s.books.filter { book ->
                        book.categories.any { rawCat ->
                            val ruCat = LibnoteViewModel.translateGenreToRu(rawCat)
                            ruCat.equals(selectedGenre, ignoreCase = true) ||
                                    rawCat.equals(selectedGenre, ignoreCase = true)
                        }
                    }.ifEmpty { s.books }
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
                    items(filteredBooks, key = { it.id }) { book ->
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
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = book.thumbnailUrl,
                contentDescription = book.title,
                modifier = Modifier.size(56.dp, 76.dp).clip(RoundedCornerShape(8.dp)).background(Color.LightGray),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (badgeText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Text(book.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(book.authors, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SuggestionChip(onClick = {}, label = { Text(book.publishedYear) })
                    if (book.isPublicDomain) {
                        SuggestionChip(onClick = {}, label = { Text("Свободное чтение") })
                    }
                }
            }
        }
    }
}
