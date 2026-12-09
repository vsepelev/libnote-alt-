package com.college.libnote.ui.screens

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
fun SearchScreen(viewModel: LibnoteViewModel, onBookClick: (String) -> Unit) {
    val query by viewModel.searchQuery.collectAsState()
    val state by viewModel.searchState.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val tags = listOf("Алгоритмы", "История", "Экономика", "Физика", "Пушкин")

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
                IconButton(onClick = viewModel::toggleTheme) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = "Сменить тему"
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onSearchQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Поиск книг, авторов, тем...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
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
            items(tags) { tag ->
                FilterChip(
                    selected = query.equals(tag, ignoreCase = true),
                    onClick = { viewModel.onChipOrSubmitSearch(tag) },
                    label = { Text(tag) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        when (val s = state) {
            SearchUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            SearchUiState.Empty -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (query.isBlank()) "Введите название книги или выберите тему выше"
                    else "По вашему запросу книги не найдены"
                )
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
                val dateStr = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(s.lastUpdatedMillis))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (s.isFromCache) "Из кэша • обновлено $dateStr" else "Актуально • $dateStr",
                                style = MaterialTheme.typography.labelMedium,
                        color = if (s.isStale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("${s.books.size} книг", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(s.books, key = { it.id }) { book ->
                        BookListCard(book = book, onClick = { onBookClick(book.id) })
                    }
                }
            }
        }
    }
}
@Composable
private fun BookListCard(book: Book, onClick: () -> Unit) {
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
