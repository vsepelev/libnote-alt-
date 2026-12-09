package com.college.libnote.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.college.libnote.LibnoteViewModel
import com.college.libnote.ui.screens.AboutScreen
import com.college.libnote.ui.screens.BookReaderScreen
import com.college.libnote.ui.screens.DetailScreen
import com.college.libnote.ui.screens.SearchScreen
import com.college.libnote.ui.screens.ShelfScreen

@Composable
fun LibnoteApp(
    viewModel: LibnoteViewModel,
    onThemeToggleWithOrigin: (Offset) -> Unit = { viewModel.toggleTheme() }
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val showBottomBar = currentRoute in listOf("search", "shelf", "about")

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == "search",
                        onClick = { navController.navigate("search") { launchSingleTop = true } },
                        icon = { Icon(Icons.Default.Search, contentDescription = "Поиск") },
                        label = { Text("Поиск") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "shelf",
                        onClick = { navController.navigate("shelf") { launchSingleTop = true } },
                        icon = { Icon(Icons.Default.BookmarkBorder, contentDescription = "Моя полка") },
                        label = { Text("Моя полка") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == "about",
                        onClick = { navController.navigate("about") { launchSingleTop = true } },
                        icon = { Icon(Icons.Default.Info, contentDescription = "О приложении") },
                        label = { Text("О приложении") }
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
