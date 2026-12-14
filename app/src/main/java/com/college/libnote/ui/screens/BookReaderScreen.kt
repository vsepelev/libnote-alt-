package com.college.libnote.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.college.libnote.LibnoteViewModel
import com.college.libnote.data.local.BookAnnotationEntity
import com.college.libnote.util.PublicBookTextLoader
import kotlinx.coroutines.launch

private data class ReaderPageSlice(
    val text: String,
    val startChar: Int,
    val endChar: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookReaderScreen(
    bookId: String,
    viewModel: LibnoteViewModel,
    onBack: () -> Unit
) {
    val detailState by viewModel.detailState.collectAsState()
    val annotations by viewModel.activeBookAnnotations.collectAsState()
    val book = detailState.book?.takeIf { it.id == bookId }

    var fullText by remember(bookId) { mutableStateOf<String?>(null) }
    var isLoading by remember(bookId) { mutableStateOf(true) }
    var errorMessage by remember(bookId) { mutableStateOf<String?>(null) }
    var fontSizeSp by remember { mutableIntStateOf(16) }
    var anchorCharOffset by remember(bookId) { mutableIntStateOf(0) }

    var dialogParagraphText by remember { mutableStateOf<String?>(null) }
    var dialogExistingAnnotations by remember { mutableStateOf<List<BookAnnotationEntity>>(emptyList()) }
    var selectedAnnotationToEdit by remember { mutableStateOf<BookAnnotationEntity?>(null) }
    var selectedQuoteDraft by remember { mutableStateOf("") }
    var noteCommentDraft by remember { mutableStateOf("") }

    var showAnnotationsSheet by remember { mutableStateOf(false) }
    var annotationSearchQuery by remember { mutableStateOf("") }

    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(bookId) {
        viewModel.setActiveReaderBook(bookId)
        if (detailState.book?.id != bookId && !detailState.isLoading) {
            viewModel.loadBookDetail(bookId)
        }
    }

    LaunchedEffect(book?.id, detailState.isLoading) {
        if (detailState.isLoading) return@LaunchedEffect
        val currentBook = book
        if (currentBook == null) {
            errorMessage = "Не удалось загрузить данные книги"
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        errorMessage = null
        val res = PublicBookTextLoader.fetchFullText(currentBook.title, currentBook.authors)
        res.fold(
            onSuccess = { text ->
                fullText = text
                isLoading = false
            },
            onFailure = { err ->
                errorMessage = err.message ?: "Текст произведения недоступен"
                isLoading = false
            }
        )
    }

    val pages = remember(fullText, fontSizeSp) {
        val text = fullText ?: return@remember emptyList()
        val charsPerPage = when {
            fontSizeSp <= 14 -> 1450
            fontSizeSp <= 16 -> 1150
            fontSizeSp <= 18 -> 920
            else -> 750
        }
        val result = mutableListOf<ReaderPageSlice>()
        var idx = 0
        while (idx < text.length) {
            var end = (idx + charsPerPage).coerceAtMost(text.length)
            if (end < text.length) {
                val lastBreak = text.lastIndexOf('\n', end)
                val lastSpace = text.lastIndexOf(' ', end)
                val splitAt = maxOf(lastBreak, lastSpace)
                if (splitAt > idx + charsPerPage / 2) {
                    end = splitAt + 1
                }
            }
            result.add(
                ReaderPageSlice(
                    text = text.substring(idx, end).trim(),
                    startChar = idx,
                    endChar = end
                )
            )
            idx = end
        }
        result
    }

    fun resolveLivePageForAnnotation(item: BookAnnotationEntity): Int {
        if (pages.isEmpty()) return 0
        if (!item.isBookmark && item.quoteText.isNotBlank() && fullText != null) {
            val charPos = fullText!!.indexOf(item.quoteText, ignoreCase = true)
            if (charPos >= 0) {
                val foundIdx = pages.indexOfFirst { charPos in it.startChar until it.endChar }
                if (foundIdx >= 0) return foundIdx
            }
        }
        val oldTotal = item.totalPagesSnapshot.coerceAtLeast(1)
        val scaled = ((item.pageIndex.toFloat() / oldTotal.toFloat()) * pages.size.toFloat()).toInt()
        return scaled.coerceIn(0, pages.lastIndex)
    }

    val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
    val currentPage = pagerState.currentPage

    // При смене размера шрифта восстанавливаем страницу по anchorCharOffset
    LaunchedEffect(pages) {
        if (pages.isNotEmpty() && anchorCharOffset > 0) {
            val targetIdx = pages.indexOfFirst { anchorCharOffset in it.startChar until it.endChar }
                .takeIf { it >= 0 } ?: 0
            if (pagerState.currentPage != targetIdx) {
                pagerState.scrollToPage(targetIdx)
            }
        }
    }

    LaunchedEffect(pagerState.currentPage, pages) {
        pages.getOrNull(pagerState.currentPage)?.let { slice ->
            anchorCharOffset = slice.startChar
        }
    }

    val currentBookmark = remember(annotations, currentPage, pages) {
        annotations.firstOrNull { it.isBookmark && resolveLivePageForAnnotation(it) == currentPage }
    }
    val isCurrentPageBookmarked = currentBookmark != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = book?.title ?: "Чтение",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Закрыть")
                    }
                },
                actions = {
                    if (pages.isNotEmpty() && book != null) {
                        IconButton(
                            onClick = {
                                val existing = currentBookmark
                                if (existing != null) {
                                    viewModel.removeAnnotation(existing.id)
                                } else {
                                    viewModel.toggleBookmark(book.id, currentPage, pages.size, false)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (isCurrentPageBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "Закладка",
                                tint = if (isCurrentPageBookmarked) MaterialTheme.colorScheme.primary else LocalContentColor.current
                            )
                        }
                        IconButton(onClick = { showAnnotationsSheet = true }) {
                            Icon(Icons.Default.Bookmarks, contentDescription = "Мои закладки и пометки")
                        }
                        IconButton(onClick = { if (fontSizeSp > 12) fontSizeSp -= 2 }) {
                            Text("А-", fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { if (fontSizeSp < 24) fontSizeSp += 2 }) {
                            Text("А+", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            )
        }
    ) { pad ->
        Box(modifier = Modifier.fillMaxSize().padding(pad)) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(10.dp))
                        Text("Загрузка книги...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                pages.isNotEmpty() -> {
                    val highlightBgColor = MaterialTheme.colorScheme.tertiaryContainer
                    val highlightTextColor = MaterialTheme.colorScheme.onTertiaryContainer
                    val allQuoteAnnotations = remember(annotations) {
                        annotations.filter { !it.isBookmark && it.quoteText.isNotBlank() }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        androidx.compose.foundation.pager.HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) { pageIndex ->
                            val paragraphs = remember(pages[pageIndex]) {
                                pages[pageIndex].text.split("\n").filter { it.isNotBlank() }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Нажмите на абзац, чтобы выбрать фразу для пометки или изменить существующую",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                paragraphs.forEach { para ->
                                    val matchingAnnotations = allQuoteAnnotations.filter {
                                        para.contains(it.quoteText, ignoreCase = true)
                                    }

                                    val styledParagraph = remember(para, matchingAnnotations, highlightBgColor) {
                                        androidx.compose.ui.text.buildAnnotatedString {
                                            append(para)
                                            for (ann in matchingAnnotations) {
                                                val startIdx = para.indexOf(ann.quoteText, ignoreCase = true)
                                                if (startIdx >= 0) {
                                                    addStyle(
                                                        style = androidx.compose.ui.text.SpanStyle(
                                                            background = highlightBgColor,
                                                            color = highlightTextColor,
                                                            fontWeight = FontWeight.Medium
                                                        ),
                                                        start = startIdx,
                                                        end = startIdx + ann.quoteText.length
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Text(
                                        text = styledParagraph,
                                        fontSize = fontSizeSp.sp,
                                        lineHeight = (fontSizeSp + 8).sp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                dialogParagraphText = para
                                                dialogExistingAnnotations = matchingAnnotations
                                                val firstExisting = matchingAnnotations.firstOrNull()
                                                selectedAnnotationToEdit = firstExisting
                                                if (firstExisting != null) {
                                                    selectedQuoteDraft = firstExisting.quoteText
                                                    noteCommentDraft = firstExisting.comment
                                                } else {
                                                    val firstSentence = para
                                                        .split(Regex("(?<=[.!?])\\s+"))
                                                        .firstOrNull { it.isNotBlank() }
                                                        ?: para.take(80)
                                                    selectedQuoteDraft = firstSentence.trim()
                                                    noteCommentDraft = ""
                                                }
                                            }
                                    )
                                }
                            }
                        }
                        Surface(tonalElevation = 3.dp) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Автор: ${book?.authors ?: "Не указан"} • Источник: Викитека / Project Gutenberg (Общественное достояние)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (pagerState.currentPage > 0) {
                                                coroutineScope.launch {
                                                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                                }
                                            }
                                        },
                                        enabled = pagerState.currentPage > 0
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Предыдущая страница")
                                    }
                                    Text(
                                        text = "Стр. ${pagerState.currentPage + 1} из ${pages.size}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    IconButton(
                                        onClick = {
                                            if (pagerState.currentPage < pages.lastIndex) {
                                                coroutineScope.launch {
                                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                                }
                                            }
                                        },
                                        enabled = pagerState.currentPage < pages.lastIndex
                                    ) {
                                        Icon(Icons.Default.ArrowForward, contentDescription = "Следующая страница")
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = errorMessage ?: "Текст недоступен",
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = onBack) {
                            Text("Вернуться к карточке книги")
                        }
                    }
                }
            }
        }
    }

    if (dialogParagraphText != null && book != null) {
        val sentences = remember(dialogParagraphText) {
            dialogParagraphText!!
                .split(Regex("(?<=[.!?])\\s+"))
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }
        AlertDialog(
            onDismissRequest = { dialogParagraphText = null },
            title = {
                Text(
                    if (selectedAnnotationToEdit != null)
                        "Пометка на стр. ${currentPage + 1}"
                    else
                        "Выделить фрагмент (стр. ${currentPage + 1})"
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (dialogExistingAnnotations.isNotEmpty()) {
                        Text("Пометки в этом абзаце:", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(dialogExistingAnnotations, key = { it.id }) { existing ->
                                FilterChip(
                                    selected = selectedAnnotationToEdit?.id == existing.id,
                                    onClick = {
                                        selectedAnnotationToEdit = existing
                                        selectedQuoteDraft = existing.quoteText
                                        noteCommentDraft = existing.comment
                                    },
                                    label = {
                                        Text(
                                            existing.quoteText.take(22) + if (existing.quoteText.length > 22) "…" else "",
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedAnnotationToEdit == null,
                                    onClick = {
                                        selectedAnnotationToEdit = null
                                        val firstSentence = sentences.firstOrNull() ?: dialogParagraphText!!.take(80)
                                        selectedQuoteDraft = firstSentence
                                        noteCommentDraft = ""
                                    },
                                    label = { Text("+ Новая") }
                                )
                            }
                        }
                    }

                    if (sentences.size > 1) {
                        Text("Выберите предложение из абзаца:", style = MaterialTheme.typography.labelMedium)
                        sentences.forEach { sentence ->
                            val isSelected = selectedQuoteDraft == sentence
                            Surface(
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedQuoteDraft = sentence }
                            ) {
                                Text(
                                    text = sentence,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                    Text("Точный выделяемый текст:", style = MaterialTheme.typography.labelMedium)
                    OutlinedTextField(
                        value = selectedQuoteDraft,
                        onValueChange = { selectedQuoteDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4
                    )
                    OutlinedTextField(
                        value = noteCommentDraft,
                        onValueChange = { noteCommentDraft = it },
                        label = { Text("Ваша заметка к фрагменту") },
                        placeholder = { Text("Например: Важный тезис...") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    selectedAnnotationToEdit?.let { existing ->
                        OutlinedButton(
                            onClick = {
                                viewModel.removeAnnotation(existing.id)
                                dialogParagraphText = null
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Убрать эту пометку из текста")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedAnnotationToEdit?.let { viewModel.removeAnnotation(it.id) }
                        viewModel.saveTextAnnotation(
                            bookId = book.id,
                            pageIndex = currentPage,
                            totalPages = pages.size,
                            quote = selectedQuoteDraft,
                            comment = noteCommentDraft
                        )
                        dialogParagraphText = null
                    },
                    enabled = selectedQuoteDraft.isNotBlank()
                ) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogParagraphText = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showAnnotationsSheet) {
        ModalBottomSheet(onDismissRequest = { showAnnotationsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Закладки и пометки в книге", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = annotationSearchQuery,
                    onValueChange = { annotationSearchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Поиск по пометкам, цитатам или номеру стр...") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (annotationSearchQuery.isNotEmpty()) {
                            IconButton(onClick = { annotationSearchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Очистить")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                val resolvedItems = remember(annotations, pages, fullText) {
                    annotations.map { it to resolveLivePageForAnnotation(it) }
                }
                val filteredAnnotations = remember(resolvedItems, annotationSearchQuery) {
                    val q = annotationSearchQuery.trim().lowercase()
                    if (q.isEmpty()) resolvedItems
                    else resolvedItems.filter { (item, livePage) ->
                        item.comment.lowercase().contains(q) ||
                                item.quoteText.lowercase().contains(q) ||
                                "стр ${livePage + 1}".contains(q) ||
                                (livePage + 1).toString() == q
                    }
                }
                if (filteredAnnotations.isEmpty()) {
                    Text(
                        "Закладок и пометок пока нет. Нажмите на флажок вверху или на любой абзац текста.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredAnnotations, key = { it.first.id }) { (item, livePage) ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showAnnotationsSheet = false
                                        coroutineScope.launch {
                                            pagerState.scrollToPage(livePage)
                                        }
                                    },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (item.isBookmark) Icons.Default.Bookmark else Icons.Default.EditNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "Страница ${livePage + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (item.comment.isNotBlank()) {
                                            Text(item.comment, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (item.quoteText.isNotBlank()) {
                                            Text(
                                                text = "«${item.quoteText}»",
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(onClick = { viewModel.removeAnnotation(item.id) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить")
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
