package com.college.libnote.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import com.college.libnote.ui.mascot.MascotEmotion
import com.college.libnote.ui.mascot.MascotOverlay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.college.libnote.LibnoteViewModel
import com.college.libnote.ui.screens.AboutScreen
import com.college.libnote.ui.screens.BookReaderScreen
import com.college.libnote.ui.screens.DetailScreen
import com.college.libnote.ui.screens.PopularScreen
import com.college.libnote.ui.screens.SearchScreen
import com.college.libnote.ui.screens.ShelfScreen
import com.college.libnote.ui.screens.UpcomingScreen

@Composable
fun LibnoteApp(
    viewModel: LibnoteViewModel,
    onThemeToggleWithOrigin: (Offset) -> Unit = { viewModel.toggleTheme() }
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val isThemeAnimating by viewModel.isThemeAnimating.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val showMascot by viewModel.showMascot.collectAsState()
    val showBubbles by viewModel.showMascotBubbles.collectAsState()
    val enableSfx by viewModel.enableMascotSfx.collectAsState()
    val mascotState by viewModel.mascotState.collectAsState()
    var isExiting by remember { mutableStateOf(false) }

    val isAtRoot = navController.previousBackStackEntry == null
    BackHandler(enabled = isAtRoot && showMascot) {
        if (isExiting) {
            (context as? Activity)?.finish()
        } else {
            isExiting = true
            viewModel.triggerMascot(MascotEmotion.FAREWELL)
            scope.launch {
                delay(1900L)
                (context as? Activity)?.finish()
            }
        }
    }
    var themeButtonCenter by remember { mutableStateOf(Offset.Zero) }

    val showBottomBar = currentRoute in listOf("search", "popular", "upcoming", "shelf", "about")
    // Специальная кнопка смены темы отображается на вкладках, где нет своей кнопки в шапке
    val showDedicatedThemeButton = currentRoute in listOf("popular", "upcoming", "shelf", "about")

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == "search",
                        onClick = { navController.navigate("search") { launchSingleTop = true } },
                        icon = { Icon(Icons.Default.Search, contentDescription = "Поиск") },
                        label = { Text("Поиск", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "popular",
                        onClick = { navController.navigate("popular") { launchSingleTop = true } },
                        icon = { Icon(Icons.Default.LocalFireDepartment, contentDescription = "Топ") },
                        label = { Text("Топ", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "upcoming",
                        onClick = { navController.navigate("upcoming") { launchSingleTop = true } },
                        icon = { Icon(Icons.Default.NewReleases, contentDescription = "Новинки") },
                        label = { Text("Новинки", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "shelf",
                        onClick = { navController.navigate("shelf") { launchSingleTop = true } },
                        icon = { Icon(Icons.Default.BookmarkBorder, contentDescription = "Полка") },
                        label = { Text("Полка", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "about",
                        onClick = { navController.navigate("about") { launchSingleTop = true } },
                        icon = { Icon(Icons.Default.Info, contentDescription = "О нас") },
                        label = { Text("О нас", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = "search",
                modifier = Modifier.fillMaxSize()
            ) {
                composable("search") {
                    SearchScreen(
                        viewModel = viewModel,
                        onBookClick = { bookId -> navController.navigate("detail/$bookId") },
                        onThemeToggleWithOrigin = { origin ->
                            if (!isThemeAnimating) {
                                onThemeToggleWithOrigin(origin)
                            }
                        }
                    )
                }
                composable("popular") {
                    PopularScreen(
                        viewModel = viewModel,
                        onBookClick = { bookId -> navController.navigate("detail/$bookId") }
                    )
                }
                composable("upcoming") {
                    UpcomingScreen(
                        viewModel = viewModel,
                        onBookClick = { bookId -> navController.navigate("detail/$bookId") }
                    )
                }
                composable("shelf") {
                    ShelfScreen(
                        viewModel = viewModel,
                        onBookClick = { bookId -> navController.navigate("detail/$bookId") }
                    )
                }
                composable("about") {
                    AboutScreen(viewModel = viewModel)
                }
                composable(
                    route = "detail/{bookId}",
                    arguments = listOf(navArgument("bookId") { type = NavType.StringType })
                ) { backStack ->
                    val bookId = backStack.arguments?.getString("bookId") ?: return@composable
                    LaunchedEffect(bookId) { viewModel.loadBookDetail(bookId) }
                    DetailScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenOtherBook = { otherId -> navController.navigate("detail/$otherId") },
                        onOpenReader = { id -> navController.navigate("reader/$id") }
                    )
                }
                composable(
                    route = "reader/{bookId}",
                    arguments = listOf(navArgument("bookId") { type = NavType.StringType })
                ) {
                    BookReaderScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            // Специальная кнопка смены темы (не перезагружает страницу и защищена от спама)
            if (showDedicatedThemeButton) {
                FilledTonalIconButton(
                    onClick = {
                        if (!isThemeAnimating) {
                            onThemeToggleWithOrigin(themeButtonCenter)
                        }
                    },
                    enabled = !isThemeAnimating,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 12.dp, end = 16.dp)
                        .size(40.dp)
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInRoot()
                            themeButtonCenter = Offset(
                                pos.x + coords.size.width * 0.5f,
                                pos.y + coords.size.height * 0.5f
                            )
                        }
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = "Сменить тему",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            MascotOverlay(
                state = mascotState,
                visible = showMascot,
                showBubbles = showBubbles,
                enableSfx = enableSfx,
                onOneShotFinished = viewModel::resetMascotToIdle,
                modifier = Modifier.align(Alignment.BottomEnd)
            )
        }
    }
}
