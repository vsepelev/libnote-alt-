package com.college.libnote.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.college.libnote.LibnoteViewModel

private data class SourceLinkItem(
    val title: String,
    val description: String,
    val url: String
)

@Composable
fun AboutScreen(viewModel: LibnoteViewModel) {
    val context = LocalContext.current
    val showMascot by viewModel.showMascot.collectAsState()
    val showBubbles by viewModel.showMascotBubbles.collectAsState()
    val enableSfx by viewModel.enableMascotSfx.collectAsState()

    fun openSourceUrl(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) { }
    }

    val catalogSources = remember {
        val googleBooksHost = listOf("books", "google", "com").joinToString(".")
        val openLibraryHost = listOf("openlibrary", "org").joinToString(".")
        listOf(
            SourceLinkItem(
                title = "Google Books API",
                description = "Поиск книг, обложки, аннотации, ISBN и подбор рекомендаций",
                url = "https://$googleBooksHost"
            ),
            SourceLinkItem(
                title = "Open Library API",
                description = "Международные метаданные произведений и статистика оценок",
                url = "https://$openLibraryHost"
            )
        )
    }

    val ratingAndForumSources = remember {
        val livelibHost = listOf("www", "livelib", "ru").joinToString(".")
        val litresHost = listOf("www", "litres", "ru").joinToString(".")
        val fantlabHost = listOf("fantlab", "ru").joinToString(".")
        listOf(
            SourceLinkItem(
                title = "LiveLib",
                description = "Рейтинги, рецензии и читательские обсуждения книг",
                url = "https://$livelibHost"
            ),
            SourceLinkItem(
                title = "Литрес",
                description = "Оценки читателей и электронные версии книг",
                url = "https://$litresHost"
            ),
            SourceLinkItem(
                title = "Фантлаб",
                description = "Библиография и обсуждения книг на форумах",
                url = "https://$fantlabHost"
            )
        )
    }

    val storeSources = remember {
        val chitaiHost = listOf("www", "chitai-gorod", "ru").joinToString(".")
        val mdkHost = listOf("mdk-arbat", "ru").joinToString(".")
        val bookvoedHost = listOf("www", "bookvoed", "ru").joinToString(".")
        val ozonHost = listOf("www", "ozon", "ru").joinToString(".")
        val labirintHost = listOf("www", "labirint", "ru").joinToString(".")
        val marketHost = listOf("market", "yandex", "ru").joinToString(".")
        val mapsHost = listOf("yandex", "ru").joinToString(".")

        listOf(
            SourceLinkItem(
                title = "Читай-город",
                description = "Проверка наличия, цен и построение маршрута",
                url = "https://$chitaiHost"
            ),
            SourceLinkItem(
                title = "Московский дом книги (МДК)",
                description = "Проверка наличия и цен в каталоге сети",
                url = "https://$mdkHost"
            ),
            SourceLinkItem(
                title = "Буквоед",
                description = "Проверка наличия в розничной книжной сети",
                url = "https://$bookvoedHost"
            ),
            SourceLinkItem(
                title = "Ozon",
                description = "Онлайн-заказ печатных и электронных книг",
                url = "https://$ozonHost"
            ),
            SourceLinkItem(
                title = "Лабиринт",
                description = "Специализированный книжный интернет-магазин",
                url = "https://$labirintHost"
            ),
            SourceLinkItem(
                title = "Яндекс Маркет",
                description = "Сравнение цен и онлайн-заказ книг",
                url = "https://$marketHost"
            ),
            SourceLinkItem(
                title = "Яндекс Карты",
                description = "Построение маршрутов до ближайших книжных магазинов",
                url = "https://$mapsHost/maps"
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "О приложении",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoStories,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Libnote",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Персональный читательский дневник, каталог книг с умными рекомендациями на основе ваших оценок, встроенной читалкой и поиском наличия в книжных магазинах.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = "Настройки",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Показывать маскота",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Анимированный помощник в правом нижнем углу",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = showMascot,
                        onCheckedChange = viewModel::setShowMascot
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Текстовые облачка (бабблы)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Короткие реплики при действиях с книгами",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = showBubbles,
                        onCheckedChange = viewModel::setShowMascotBubbles,
                        enabled = showMascot
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Звуковые эффекты (SFX)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Короткие звуки реакций маскота",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enableSfx,
                        onCheckedChange = viewModel::setEnableMascotSfx,
                        enabled = showMascot
                    )
                }
            }
        }

        Text(
            text = "Используемые источники данных",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )

        SourceCategoryCard(
            icon = Icons.Default.Public,
            title = "Каталог, метаданные и тексты книг",
            sources = catalogSources,
            onOpenUrl = ::openSourceUrl
        )

        SourceCategoryCard(
            icon = Icons.Default.Star,
            title = "Рейтинги и читательские форумы",
            sources = ratingAndForumSources,
            onOpenUrl = ::openSourceUrl
        )

        SourceCategoryCard(
            icon = Icons.Default.Storefront,
            title = "Наличие в магазинах, цены и навигация",
            sources = storeSources,
            onOpenUrl = ::openSourceUrl
        )

        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun SourceCategoryCard(
    icon: ImageVector,
    title: String,
    sources: List<SourceLinkItem>,
    onOpenUrl: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(2.dp))
            sources.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenUrl(item.url) }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Открыть ${item.title}",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
