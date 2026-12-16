package com.college.libnote.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.college.libnote.LibnoteViewModel
import com.college.libnote.ui.mascot.FarewellBackdropEffect
import com.college.libnote.ui.mascot.MascotEmotion
import com.college.libnote.ui.mascot.MascotOverlay
import com.college.libnote.ui.screens.AboutScreen
import com.college.libnote.ui.screens.BookReaderScreen
import com.college.libnote.ui.screens.DetailScreen
import com.college.libnote.ui.screens.MoviesScreen
import com.college.libnote.ui.screens.PopularScreen
import com.college.libnote.ui.screens.SearchScreen
import com.college.libnote.ui.screens.ShelfScreen
import com.college.libnote.ui.screens.UpcomingScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

    val isFarewell = isExiting || mascotState.emotion == MascotEmotion.FAREWELL

    val triggerAppExit: () -> Unit = {
        if (isExiting) {
            (context as? Activity)?.finish()
        } else if (showMascot) {
            isExiting = true
            viewModel.triggerMascot(MascotEmotion.FAREWELL)
            scope.launch {
                delay(2150L)
                (context as? Activity)?.finish()
            }
        } else {
            (context as? Activity)?.finish()
        }
    }

    val mascotScale by animateFloatAsState(
        targetValue = if (isFarewell) 2.5f else 1f,
        animationSpec = tween(durationMillis = 480),
        label = "mascotFarewellScale"
    )

    val showBottomBar = currentRoute in listOf("search", "popular", "upcoming", "movies", "shelf", "about")
    val isReaderScreen = currentRoute?.startsWith("reader/") == true

    val mascotBottomPadding by animateDpAsState(
        targetValue = if (isReaderScreen) 96.dp else 0.dp,
        label = "mascotBottomPadding"
    )

    fun navigateToTab(route: String) {
        if (currentRoute == route) return
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BackHandler(enabled = showBottomBar) {
        triggerAppExit()
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar && !isFarewell) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == "search",
                        onClick = { navigateToTab("search") },
                        icon = { Icon(Icons.Default.Search, contentDescription = "Поиск") },
                        label = { Text("Поиск", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "popular",
                        onClick = { navigateToTab("popular") },
                        icon = { Icon(Icons.Default.LocalFireDepartment, contentDescription = "Топ") },
                        label = { Text("Топ", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "upcoming",
                        onClick = { navigateToTab("upcoming") },
                        icon = { Icon(Icons.Default.NewReleases, contentDescription = "Новинки") },
                        label = { Text("Новинки", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "movies",
                        onClick = { navigateToTab("movies") },
                        icon = { Icon(Icons.Default.Videocam, contentDescription = "Фильмы") },
                        label = { Text("Фильмы", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "shelf",
                        onClick = { navigateToTab("shelf") },
                        icon = { Icon(Icons.Default.BookmarkBorder, contentDescription = "Полка") },
                        label = { Text("Полка", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "about",
                        onClick = { navigateToTab("about") },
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
                        },
                        onExitApp = triggerAppExit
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
                composable("movies") {
                    MoviesScreen(viewModel = viewModel)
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

            if (isFarewell) {
                FarewellBackdropEffect(darkTheme = isDarkTheme)
            }

            MascotOverlay(
                state = mascotState,
                visible = showMascot,
                showBubbles = showBubbles,
                enableSfx = enableSfx,
                onOneShotFinished = viewModel::resetMascotToIdle,
                modifier = Modifier
                    .align(if (isFarewell) Alignment.Center else Alignment.BottomEnd)
                    .padding(bottom = if (isFarewell) 0.dp else mascotBottomPadding)
                    .graphicsLayer {
                        scaleX = mascotScale
                        scaleY = mascotScale
                    }
            )
        }
    }
}