package com.mhmmtbg.nastv

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mhmmtbg.nastv.ui.FoldersScreen
import com.mhmmtbg.nastv.ui.Glyph
import com.mhmmtbg.nastv.ui.HiddenScreen
import com.mhmmtbg.nastv.ui.HomeScreen
import com.mhmmtbg.nastv.ui.Ico
import com.mhmmtbg.nastv.ui.LibraryScreen
import com.mhmmtbg.nastv.ui.MovieDetailScreen
import com.mhmmtbg.nastv.ui.NasTvTheme
import com.mhmmtbg.nastv.ui.PlayerScreen
import com.mhmmtbg.nastv.ui.SearchScreen
import com.mhmmtbg.nastv.ui.SettingsScreen
import com.mhmmtbg.nastv.ui.SetupScreen
import com.mhmmtbg.nastv.ui.ShowDetailScreen
import com.mhmmtbg.nastv.ui.Txt
import com.mhmmtbg.nastv.ui.Type
import com.mhmmtbg.nastv.ui.pal
import com.mhmmtbg.nastv.ui.tap

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = isTv()
        setContent {
            val dark = tv || isSystemInDarkTheme()
            androidx.compose.runtime.LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
            }
            androidx.compose.runtime.CompositionLocalProvider(com.mhmmtbg.nastv.ui.LocalIsTv provides tv) {
                NasTvTheme(forceDark = tv) { if (tv) com.mhmmtbg.nastv.ui.tv.TvRoot() else AppRoot() }
            }
        }
    }

    private fun isTv(): Boolean {
        val ui = getSystemService(UI_MODE_SERVICE) as android.app.UiModeManager
        return ui.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    }

    override fun onStart() {
        super.onStart()
        // Her açılışta NAS ile eşitle ve yeni eklenenleri tara
        Services.repo.onAppStart()
    }
}

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    TabItem("home", "Ana Sayfa", Ico.Home),
    TabItem("movies", "Filmler", Ico.Film),
    TabItem("shows", "Diziler", Ico.Tv),
    TabItem("search", "Ara", Ico.Search),
    TabItem("settings", "Ayarlar", Ico.Sliders),
)

@Composable
private fun TabBar(nav: NavHostController, current: String?) {
    val p = pal
    Column(Modifier.fillMaxWidth().background(p.bg)) {
        Box(Modifier.fillMaxWidth().height(0.6.dp).background(p.separator))
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { t ->
                val sel = current == t.route
                Column(
                    Modifier.weight(1f).tap {
                        if (!sel) nav.navigate(t.route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Glyph(t.icon, if (sel) p.accent else p.label3, 24.dp)
                    Spacer(Modifier.height(3.dp))
                    Txt(t.label, Type.caption2, if (sel) p.accent else p.label3, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?')
    val showBar = tabs.any { it.route == route }
    val p = pal

    Column(Modifier.fillMaxSize().background(p.bg)) {
        Box(Modifier.weight(1f)) {
            NavHost(nav, startDestination = "home") {
                composable("home") { HomeScreen(nav) }
                composable(
                    "movies?genre={genre}",
                    arguments = listOf(navArgument("genre") { type = NavType.StringType; nullable = true; defaultValue = null }),
                ) { LibraryScreen(nav, movies = true, initialGenre = it.arguments?.getString("genre")) }
                composable(
                    "shows?genre={genre}",
                    arguments = listOf(navArgument("genre") { type = NavType.StringType; nullable = true; defaultValue = null }),
                ) { LibraryScreen(nav, movies = false, initialGenre = it.arguments?.getString("genre")) }
                composable("search") { SearchScreen(nav) }
                composable("settings") { SettingsScreen(nav) }
                composable("setup") { SetupScreen(nav) }
                composable("folders") { FoldersScreen(nav) }
                composable("hidden") { HiddenScreen(nav) }
                composable("movie/{id}") { MovieDetailScreen(nav, it.arguments?.getString("id") ?: "") }
                composable("show/{id}") { ShowDetailScreen(nav, it.arguments?.getString("id") ?: "") }
                composable("player/{id}") {
                    PlayerScreen(it.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
                }
            }
        }
        if (showBar) TabBar(nav, route)
    }
}

fun NavHostController.openGenre(movies: Boolean, genre: String) {
    navigate((if (movies) "movies" else "shows") + "?genre=" + android.net.Uri.encode(genre)) {
        launchSingleTop = true
    }
}
