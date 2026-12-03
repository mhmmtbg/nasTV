package com.mhmmtbg.nastv

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mhmmtbg.nastv.ui.Accent
import com.mhmmtbg.nastv.ui.HomeScreen
import com.mhmmtbg.nastv.ui.LibraryScreen
import com.mhmmtbg.nastv.ui.MovieDetailScreen
import com.mhmmtbg.nastv.ui.NasTvTheme
import com.mhmmtbg.nastv.ui.PlayerScreen
import com.mhmmtbg.nastv.ui.SearchScreen
import com.mhmmtbg.nastv.ui.SettingsScreen
import com.mhmmtbg.nastv.ui.ShowDetailScreen
import com.mhmmtbg.nastv.ui.Surface1

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            NasTvTheme { AppRoot() }
        }
    }
}

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tabs = listOf(
        TabItem("home", "Ana Sayfa", Icons.Filled.Home),
        TabItem("movies", "Filmler", Icons.Filled.PlayArrow),
        TabItem("shows", "Diziler", Icons.AutoMirrored.Filled.List),
        TabItem("settings", "Ayarlar", Icons.Filled.Settings),
    )
    val showBar = tabs.any { it.route == route }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBar) {
                NavigationBar(containerColor = Surface1, tonalElevation = androidx.compose.ui.unit.Dp(0f)) {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = {
                                nav.navigate(t.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Accent,
                                selectedTextColor = Accent,
                                indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") { HomeScreen(nav) }
            composable("movies") { LibraryScreen(nav, movies = true) }
            composable("shows") { LibraryScreen(nav, movies = false) }
            composable("settings") { SettingsScreen() }
            composable("search") { SearchScreen(nav) }
            composable("movie/{id}") { MovieDetailScreen(nav, it.arguments?.getString("id") ?: "") }
            composable("show/{id}") { ShowDetailScreen(nav, it.arguments?.getString("id") ?: "") }
            composable("player/{id}") {
                PlayerScreen(it.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
            }
        }
    }
}
