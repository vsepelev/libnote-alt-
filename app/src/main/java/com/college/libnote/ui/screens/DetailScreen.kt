package com.college.libnote.ui.screens

import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.college.libnote.LibnoteViewModel
import com.college.libnote.domain.model.ReadingStatus
import com.college.libnote.util.ExternalRatingItem
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(
    viewModel: LibnoteViewModel,
    onBack: () -> Unit,
    onOpenOtherBook: (String) -> Unit,
    onOpenReader: (String) -> Unit
) {
    val state by viewModel.detailState.collectAsState()
    val context = LocalContext.current
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()

    var isSpeaking by remember { mutableStateOf(false) }
    var isTtsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { isSpeaking = true }
                    override fun onDone(utteranceId: String?) { isSpeaking = false }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { isSpeaking = false }
                })
            }
        }
        engine
    }

    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val scrollState = rememberScrollState()
    val coverHeaderHeight = 290.dp
    val maxCollapsePx = with(LocalDensity.current) { coverHeaderHeight.toPx() }

    val collapseFraction by remember {
        derivedStateOf {
            if (maxCollapsePx > 0f) (scrollState.value / maxCollapsePx).coerceIn(0f, 1f) else 0f
        }
    }

    val book = state.book

    var coverAppeared by remember(book?.id) { mutableStateOf(false) }
    LaunchedEffect(book?.id) {
        if (book != null) {
            tts.stop()
            isSpeaking = false
            scrollState.scrollTo(0)
            coverAppeared = true
        }
    }

    val entryScale by animateFloatAsState(
        targetValue = if (coverAppeared) 1f else 0.78f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "coverEntryScale"
    )
    val entryAlpha by animateFloatAsState(
        targetValue = if (coverAppeared) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "coverEntryAlpha"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val titleAlpha = ((collapseFraction - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    Box(contentAlignment = Alignment.CenterStart) {
                        Text(
                            text = "Карточка книги",
                            modifier = Modifier.graphicsLayer { alpha = 1f - titleAlpha }
                        )
                        if (book != null) {
                            Text(
                                text = book.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.graphicsLayer { alpha = titleAlpha }
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        }
    ) { pad ->
        if (state.isLoading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(pad),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        if (book == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Книга недоступна или её показ ограничен в соответствии с законодательством РФ.",
                    textAlign = TextAlign.Center
                )
            }
            return@Scaffold
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .imePadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(coverHeaderHeight)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                MaterialTheme.colorScheme.background
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = book.thumbnailUrl,
                    contentDescription = book.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(172.dp, 248.dp)
                        .graphicsLayer {
                            val scrollScale = 1f - (collapseFraction * 0.5f)
                            val scrollAlpha = (1f - collapseFraction * 1.3f).coerceIn(0f, 1f)
                            val finalScale = scrollScale * entryScale

                            scaleX = finalScale
                            scaleY = finalScale
                            alpha = scrollAlpha * entryAlpha
                            translationY = -scrollState.value * 0.3f
                        }
                        .shadow(elevation = 12.dp, shape = RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.LightGray)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
            ) {
                Spacer(modifier = Modifier.height(coverHeaderHeight - 16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    color = MaterialTheme.colorScheme.background,
                    tonalElevation = 1.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp)
                    ) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                                    text = book.authors,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text("Год издания: ${book.publishedYear}", style = MaterialTheme.typography.bodySmall)
                                book.publisher?.let {
                                    Text("Издательство: $it", style = MaterialTheme.typography.bodySmall)
                                }
                                book.pageCount?.let {
                                    Text("Страниц: $it", style = MaterialTheme.typography.bodySmall)
                                }
                                book.isbn?.let {
                                    Text("ISBN: $it", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Рейтинги на площадках",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (state.ratingsBundle.isLoading) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Загружаем оценки читателей...", style = MaterialTheme.typography.bodySmall)
                                    }
                                } else {
                                    val ratingItems = state.ratingsBundle.items.ifEmpty {
                                        listOf(ExternalRatingItem("Google Books", book.averageRating, 5))
                                    }
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(ratingItems) { item ->
                                            val isPrimary = item.sourceName == "Google Books"
                                            Surface(
                                                color = if (isPrimary)
                                                    MaterialTheme.colorScheme.primaryContainer
                                                else
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Text(
                                                        text = item.sourceName,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (isPrimary)
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        else
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        text = item.ratingValue?.let { "★ $it / ${item.maxScale}" } ?: "Нет оценок",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (item.ratingValue != null)
                                                            Color(0xFFFFB300)
                                                        else
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    item.votesCount?.let { votes ->
                                                        Text(
                                                            text = "$votes оценок",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val canRead = book.isPublicDomain || book.viewability == "ALL_PAGES" || book.viewability == "PARTIAL"
                        if (canRead) {
                            Spacer(Modifier.height(14.dp))
                            FilledTonalButton(
                                onClick = { onOpenReader(book.id) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Читать книгу (Общественное достояние)")
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Аннотация", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isTtsReady) {
                                    IconButton(
                                        onClick = {
                                            if (isSpeaking) {
                                                tts.stop()
                                                isSpeaking = false
                                            } else {
                                                val textToRead = state.translatedDescription ?: book.description
                                                val hasCyrillic = textToRead.any { it in 'А'..'я' || it == 'ё' || it == 'Ё' }
                                                tts.language = if (hasCyrillic) Locale("ru", "RU") else Locale.US
                                                tts.speak(textToRead, TextToSpeech.QUEUE_FLUSH, null, "annotation_tts")
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isSpeaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = if (isSpeaking) "Остановить озвучку" else "Озвучить аннотацию",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (viewModel.canTranslateCurrentBook()) {
                                    TextButton(
                                        onClick = viewModel::translateBookDescription,
                                        enabled = !state.isTranslating
                                    ) {
                                        Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            when {
                                                state.isTranslating -> "Перевод..."
                                                state.translatedDescription != null -> "Оригинал"
                                                else -> "Перевести"
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = state.translatedDescription ?: book.description,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        state.translateError?.let { err ->
                            Spacer(Modifier.height(4.dp))
                            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (book.categories.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            Text("Темы", style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(book.categories) { cat ->
                                    SuggestionChip(onClick = {}, label = { Text(LibnoteViewModel.translateGenreToRu(cat)) })
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Наличие в магазинах и покупка",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )

                                val availability = state.storeAvailability
                                val encodedBookQuery = remember(book.id) {
                                    val cleanAuthor = book.authors.split(",").firstOrNull()?.takeIf { it != "Автор не указан" } ?: ""
                                    val fullQuery = listOf(book.title, cleanAuthor).filter { it.isNotBlank() }.joinToString(" ")
                                    URLEncoder.encode(fullQuery, "UTF-8")
                                }

                                fun openExternalUrl(rawUrl: String) {
                                    val fixedUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                                        rawUrl
                                    } else {
                                        "https://$rawUrl"
                                    }
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fixedUrl)))
                                    } catch (_: Exception) { }
                                }

                                if (availability.isChecking) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "Проверяем наличие в Читай-городе, МДК и Буквоеде...",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                } else {
                                    Text(
                                        text = availability.statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (availability.hasAnyAvailable)
                                            MaterialTheme.colorScheme.primary
                                        else
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    availability.offers.forEach { offer ->
                                        Surface(
                                            color = if (offer.isAvailable)
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                            else
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = offer.storeName,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Text(
                                                        text = if (offer.isAvailable) {
                                                            "В наличии" + (offer.priceText?.let { " • $it" } ?: "")
                                                        } else {
                                                            "Нет в наличии"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (offer.isAvailable)
                                                            MaterialTheme.colorScheme.primary
                                                        else
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    IconButton(
                                                        onClick = { openExternalUrl(offer.productUrl) }
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Storefront,
                                                            contentDescription = "Открыть сайт ${offer.storeName}"
                                                        )
                                                    }
                                                    if (offer.isAvailable) {
                                                        FilledTonalIconButton(
                                                            onClick = {
                                                                val mapQuery = URLEncoder.encode(offer.mapQueryName, "UTF-8")
                                                                val yandexMapsHost = listOf("yandex", "ru").joinToString(".")
                                                                try {
                                                                    val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$mapQuery"))
                                                                    context.startActivity(geoIntent)
                                                                } catch (_: Exception) {
                                                                    openExternalUrl("https://$yandexMapsHost/maps/?text=$mapQuery")
                                                                }
                                                            }
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Directions,
                                                                contentDescription = "Маршрут до ${offer.storeName}"
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                Text("Заказать онлайн:", style = MaterialTheme.typography.labelMedium)

                                val ozonHost = listOf("www", "ozon", "ru").joinToString(".")
                                val labirintHost = listOf("www", "labirint", "ru").joinToString(".")
                                val litresHost = listOf("www", "litres", "ru").joinToString(".")
                                val marketHost = listOf("market", "yandex", "ru").joinToString(".")

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item {
                                        OutlinedButton(
                                            onClick = {
                                                openExternalUrl("https://$ozonHost/search/?text=$encodedBookQuery&from_global=true")
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Ozon")
                                        }
                                    }
                                    item {
                                        OutlinedButton(
                                            onClick = {
                                                openExternalUrl("https://$labirintHost/search/$encodedBookQuery/")
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Лабиринт")
                                        }
                                    }
                                    item {
                                        OutlinedButton(
                                            onClick = {
                                                openExternalUrl("https://$litresHost/search/?q=$encodedBookQuery")
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Литрес")
                                        }
                                    }
                                    item {
                                        OutlinedButton(
                                            onClick = {
                                                openExternalUrl("https://$marketHost/search?text=$encodedBookQuery")
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Яндекс Маркет")
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Forum,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "Обсуждения и отзывы читателей",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                val forumState = state.forumDiscussions
                                when {
                                    forumState.isChecking -> {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "Проверяем наличие обсуждений книги...",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                    forumState.hasDiscussions && forumState.directDiscussionUrl != null -> {
                                        Text(
                                            text = "Найдены отзывы и обсуждения (${forumState.sourceName})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        FilledTonalButton(
                                            onClick = {
                                                try {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(forumState.directDiscussionUrl))
                                                    )
                                                } catch (_: Exception) { }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(10.dp)
                                        ) { Icon(
                                                imageVector = Icons.Default.Forum,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text("Перейти к обсуждению (${forumState.sourceName})")
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = "Обсуждения и форумы по этой книге пока не найдены",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (book.authorsList.isNotEmpty()) {
                            Spacer(Modifier.height(18.dp))
                            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Об авторе: ${book.authors}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    val topicsSummary = if (book.categories.isNotEmpty()) {
                                        "Основные направления публикаций в каталоге: ${book.categories.take(3).joinToString(", ") { LibnoteViewModel.translateGenreToRu(it) }}."
                                    } else {
                                        "Автор представлен в каталоге Google Books."
                                    }
                                    Text(topicsSummary, style = MaterialTheme.typography.bodySmall)
                                    if (state.otherBooksByAuthor.isNotEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text("Другие книги автора:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            items(state.otherBooksByAuthor, key = { it.id }) { other ->
                                                Column(
                                                    modifier = Modifier
                                                        .width(96.dp)
                                                        .clickable { onOpenOtherBook(other.id) }
                                                ) {
                                                    AsyncImage(
                                                        model = other.thumbnailUrl,
                                                        contentDescription = other.title,
                                                        modifier = Modifier
                                                            .size(96.dp, 130.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(Color.LightGray),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(
                                                        other.title,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("Моя оценка", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            for (star in 1..5) {
                                val isSelected = (state.userRating ?: 0) >= star
                                IconButton(
                                    onClick = { viewModel.onDetailRatingChanged(star) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = "Оценка $star из 5",
                                        tint = if (isSelected) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = state.userRating?.let { "$it / 5" } ?: "Без оценки",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("Статус чтения", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ReadingStatus.entries) { status ->
                                FilterChip(
                                    selected = state.readingStatus == status,
                                    onClick = { viewModel.onReadingStatusChanged(status) },
                                    label = { Text(status.label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("Моя заметка", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = state.noteText,
                            onValueChange = viewModel::onNoteChanged,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp)
                                .bringIntoViewRequester(bringIntoViewRequester)
                                .onFocusEvent { focusState ->
                                    if (focusState.isFocused) {
                                        coroutineScope.launch {
                                            bringIntoViewRequester.bringIntoView()
                                        }
                                    }
                                },
                            placeholder = { Text("Например: Глава 4, алгоритмы сортировки графов...") },
                            shape = RoundedCornerShape(12.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = viewModel::saveCurrentBook,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Сохранить на полку")
                        }
                        state.saveMessage?.let { msg ->
                            Spacer(Modifier.height(8.dp))
                            Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

