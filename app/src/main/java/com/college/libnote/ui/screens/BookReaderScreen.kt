package com.college.libnote.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.college.libnote.util.PublicBookTextLoader
import kotlinx.coroutines.launch
import com.college.libnote.ui.mascot.MascotEmotion
import com.college.libnote.ui.mascot.MascotOverlay


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookReaderScreen(viewModel: LibnoteViewModel, onBack: () -> Unit) {
    val detailState by viewModel.detailState.collectAsState()
    val annotations by viewModel.activeBookAnnotations.collectAsState()
    val book = detailState.book
    val showMascot by viewModel.showMascot.collectAsState()
    val showBubbles by viewModel.showMascotBubbles.collectAsState()
    val enableSfx by viewModel.enableMascotSfx.collectAsState()
    val mascotState by viewModel.mascotState.collectAsState()


    var fullText by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var fontSizeSp by remember { mutableIntStateOf(16) }

    // Состояния для диалога выбора конкретного фрагмента / удаления пометки
    var dialogParagraphText by remember { mutableStateOf<String?>(null) }
    var selectedQuoteDraft by remember { mutableStateOf("") }
    var noteCommentDraft by remember { mutableStateOf("") }
    var existingAnnotationForPara by remember {
        mutableStateOf<com.college.libnote.data.local.BookAnnotationEntity?>(null)
    }

    var showAnnotationsSheet by remember { mutableStateOf(false) }
    var annotationSearchQuery by remember { mutableStateOf("") }

    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(book?.id) {
        val currentBook = book ?: return@LaunchedEffect
        viewModel.setActiveReaderBook(currentBook.id)
        isLoading = true
        errorMessage = null
        val res = PublicBookTextLoader.fetchFullText(currentBook.title, currentBook.authors)
        res.fold(
            onSuccess = { text ->
                fullText = text
                isLoading = false
                viewModel.triggerMascot(MascotEmotion.INVITE_BOOK, "Приятного чтения!")
            },
            onFailure = { err ->
                errorMessage = err.message ?: "Текст произведения недоступен"
                isLoading = false
            }
        )
    }

    val pages by produceState(initialValue = emptyList<String>(), fullText, fontSizeSp) {
        val text = fullText
        if (text == null) {
            value = emptyList()
            return@produceState
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val charsPerPage = when {
                fontSizeSp <= 14 -> 1450
                fontSizeSp <= 16 -> 1150
                fontSizeSp <= 18 -> 920
                else -> 750
            }
            val result = ArrayList<String>(text.length / charsPerPage + 1)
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
                result.add(text.substring(idx, end).trim())
                idx = end
            }
            result
        }
    }


    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        pageCount = { pages.size.coerceAtLeast(1) }
    )
    val currentPage = pagerState.currentPage
    val isCurrentPageBookmarked = annotations.any { it.isBookmark && it.pageIndex == currentPage }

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
                                viewModel.toggleBookmark(book.id, currentPage, pages.size, isCurrentPageBookmarked)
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

                    Column(modifier = Modifier.fillMaxSize()) {
                        androidx.compose.foundation.pager.HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) { pageIndex ->
                            val paragraphs = remember(pages[pageIndex]) {
                                pages[pageIndex].split("\n").filter { it.isNotBlank() }
                            }
                            val pageHighlights = annotations.filter { !it.isBookmark && it.pageIndex == pageIndex }

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    // Отступ bottom = 116.dp позволяет докрутить последний абзац выше маскота
                                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 116.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Нажмите на абзац, чтобы выбрать фразу для пометки или удалить существующую",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                paragraphs.forEach { para ->
                                    val matchingAnnotations = pageHighlights.filter {
                                        it.quoteText.isNotBlank() && para.contains(it.quoteText, ignoreCase = true)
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
                                                val firstExisting = matchingAnnotations.firstOrNull()
                                                existingAnnotationForPara = firstExisting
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
// Диалог выбора точного предложения/фрагмента и удаления существующей пометки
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
                    if (existingAnnotationForPara != null)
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
// Кнопка удаления пометки прямо из текста
                    existingAnnotationForPara?.let { existing ->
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
// Если редактировали существующую — сначала удаляем старую версию
                        existingAnnotationForPara?.let { viewModel.removeAnnotation(it.id) }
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
                val filteredAnnotations = remember(annotations, annotationSearchQuery) {
                    val q = annotationSearchQuery.trim().lowercase()
                    if (q.isEmpty()) annotations
                    else annotations.filter {
                        it.comment.lowercase().contains(q) ||
                                it.quoteText.lowercase().contains(q) ||
                                "стр ${it.pageIndex + 1}".contains(q) ||
                                (it.pageIndex + 1).toString() == q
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
                        items(filteredAnnotations, key = { it.id }) { item ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showAnnotationsSheet = false
                                        val targetPage = item.pageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                                        coroutineScope.launch {
                                            pagerState.scrollToPage(targetPage)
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
                                            text = "Страница ${item.pageIndex + 1}",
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
