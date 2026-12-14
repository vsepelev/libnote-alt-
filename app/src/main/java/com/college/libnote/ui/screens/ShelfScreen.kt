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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.college.libnote.LibnoteViewModel
import com.college.libnote.domain.model.ReadingStatus

@Composable
fun ShelfScreen(viewModel: LibnoteViewModel, onBookClick: (String) -> Unit) {
    val savedBooks by viewModel.savedBooks.collectAsState()
    val shelfQuery by viewModel.shelfQuery.collectAsState()
    val statusFilter by viewModel.shelfStatusFilter.collectAsState()
    val isRefreshing by viewModel.isRefreshingShelf.collectAsState()
    var statusBanner by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Моя полка", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            TextButton(
                onClick = { viewModel.refreshShelfMetadata { statusBanner = it } },
                enabled = !isRefreshing
            ) {
                Text(if (isRefreshing) "Обновление..." else "Обновить данные")
            }
        }
        statusBanner?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
        }
        OutlinedTextField(
            value = shelfQuery,
            onValueChange = viewModel::onShelfQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Поиск по сохранённым книгам и заметкам...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (shelfQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onShelfQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Очистить")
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
                    selected = statusFilter == null,
                    onClick = { viewModel.onShelfStatusFilterChange(null) },
                    label = { Text("Все") }
                )
            }
            items(ReadingStatus.entries) { status ->
                FilterChip(
                    selected = statusFilter == status,
                    onClick = { viewModel.onShelfStatusFilterChange(status) },
                    label = { Text(status.label) }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (savedBooks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Книг в выбранной категории пока нет")
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 112.dp)
            ) {
                items(savedBooks, key = { it.book.id }) { item ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onBookClick(item.book.id) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(
                                    model = item.book.thumbnailUrl,
                                    contentDescription = item.book.title,
                                    modifier = Modifier.size(48.dp, 64.dp).clip(RoundedCornerShape(6.dp)).background(Color.LightGray),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.book.title, fontWeight = FontWeight.Bold, maxLines = 2)
                                    Text(item.book.authors, style = MaterialTheme.typography.bodySmall)
                                    var statusMenuExpanded by remember { mutableStateOf(false) }
                                    Spacer(Modifier.height(4.dp))
                                    Box {
                                        AssistChip(
                                            onClick = { statusMenuExpanded = true },
                                            label = { Text(item.readingStatus?.label ?: "Выбрать статус") },
                                            trailingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.ArrowDropDown,
                                                    contentDescription = "Сменить статус",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        )
                                        DropdownMenu(
                                            expanded = statusMenuExpanded,
                                            onDismissRequest = { statusMenuExpanded = false }
                                        ) {
                                            ReadingStatus.entries.forEach { status ->
                                                DropdownMenuItem(
                                                    text = { Text(status.label) },
                                                    onClick = {
                                                        statusMenuExpanded = false
                                                        viewModel.updateShelfBookStatus(item, status)
                                                    },
                                                    trailingIcon = if (item.readingStatus == status) {
                                                        { Icon(Icons.Default.Check, contentDescription = null) }
                                                    } else null
                                                )
                                            }
                                            if (item.readingStatus != null) {
                                                HorizontalDivider()
                                                DropdownMenuItem(
                                                    text = { Text("Убрать статус") },
                                                    onClick = {
                                                        statusMenuExpanded = false
                                                        viewModel.updateShelfBookStatus(item, null)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        for (star in 1..5) {
                                            val isSelected = (item.userRating ?: 0) >= star
                                            Icon(
                                                imageVector = if (isSelected) Icons.Default.Star else Icons.Default.StarBorder,
                                                contentDescription = "Оценка $star из 5",
                                                tint = if (isSelected) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clickable {
                                                        viewModel.rateBookFromShelf(item.book, star, item.userRating)
                                                    }
                                                    .padding(1.dp)
                                            )
                                        }
                                    }
                                }
                                IconButton(onClick = { viewModel.deleteFromShelf(item.book.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить")
                                }
                            }
                            if (item.userNote.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(8.dp)) {
                                        Text("МОЯ ЗАМЕТКА", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        Text(item.userNote, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
