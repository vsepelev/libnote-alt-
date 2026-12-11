package com.college.libnote.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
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

    val showBottomBar = currentRoute in listOf("search", "popular", "upcoming", "shelf", "about")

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
        NavHost(
            navController = navController,
            startDestination = "search",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("search") {
                SearchScreen(
                    viewModel = viewModel,
                    onBookClick = { bookId -> navController.navigate("detail/$bookId") },
                    onThemeToggleWithOrigin = onThemeToggleWithOrigin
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
    }
}