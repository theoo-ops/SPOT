package com.example.spot.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.example.spot.ui.connectivity.ConnectivityFrame
import com.example.spot.ui.details.DetailsRoute
import com.example.spot.ui.explore.ExploreMapRoute
import com.example.spot.ui.home.HomeRoute
import com.example.spot.ui.profile.AboutRoute
import com.example.spot.ui.profile.AppSettingsRoute
import com.example.spot.ui.profile.HelpRoute
import com.example.spot.ui.profile.ProfileRoute
import com.example.spot.ui.saved.SavedRoute
import com.example.spot.ui.search.SearchRoute

/** Routes outside the bottom bar (the bar hides on these). */
object SpotRoutes {
    const val ExploreMap = "explore-map"
    const val Details = "details/{id}"
    const val AppSettings = "app-settings"
    const val About = "about"
    const val Help = "help"
    fun details(id: String) = "details/$id"

    /** Set on the Explore entry by Home's search field: focus the search field and open the keyboard. */
    const val FocusSearchKey = "focusSearchField"
}

@Composable
fun SpotNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    // Navigation Compose crossfades by default; screens switch instantly instead.
    NavHost(
        navController = navController,
        startDestination = SpotDestination.Home.route,
        modifier = modifier,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable(SpotDestination.Home.route) {
            DataSurface(replaceWhenEmpty = true) {
                HomeRoute(
                    onSearchClick = {
                        navController.navigateToTab(SpotDestination.Explore)
                        navController.currentBackStackEntry?.savedStateHandle?.set(SpotRoutes.FocusSearchKey, true)
                    },
                    onProfileClick = { navController.navigateToTab(SpotDestination.Profile) },
                    onViewMapClick = { navController.navigate(SpotRoutes.ExploreMap) { launchSingleTop = true } },
                    onSeeAllClick = { navController.navigateToTab(SpotDestination.Explore) },
                    onSpotClick = { id -> navController.navigate(SpotRoutes.details(id)) { launchSingleTop = true } },
                )
            }
        }

        // The Explore tab is the Search screen.
        composable(SpotDestination.Explore.route) { entry ->
            val focusRequested by entry.savedStateHandle.getStateFlow(SpotRoutes.FocusSearchKey, false)
                .collectAsStateWithLifecycle()
            DataSurface(replaceWhenEmpty = true) {
                SearchRoute(
                    focusRequested = focusRequested,
                    onFocusRequestHandled = { entry.savedStateHandle[SpotRoutes.FocusSearchKey] = false },
                    onBack = { navController.navigateToTab(SpotDestination.Home) }, // saves the query for next time
                    onOpenDetails = { id -> navController.navigate(SpotRoutes.details(id)) { launchSingleTop = true } },
                )
            }
        }

        // The Saved tab is Saved Places.
        composable(SpotDestination.Saved.route) {
            TabSurface {
                SavedRoute(
                    onBack = { navController.navigateToTab(SpotDestination.Home) },
                    onOpenDetails = { id -> navController.navigate(SpotRoutes.details(id)) { launchSingleTop = true } },
                    onExplore = { navController.navigateToTab(SpotDestination.Explore) },
                )
            }
        }

        // The Profile tab and its three sub-screens (no bottom bar on those).
        composable(SpotDestination.Profile.route) {
            TabSurface {
                ProfileRoute(
                    onOpenSaved = { navController.navigateToTab(SpotDestination.Saved) },
                    onOpenSettings = { navController.navigate(SpotRoutes.AppSettings) { launchSingleTop = true } },
                    onOpenAbout = { navController.navigate(SpotRoutes.About) { launchSingleTop = true } },
                    onOpenHelp = { navController.navigate(SpotRoutes.Help) { launchSingleTop = true } },
                )
            }
        }
        composable(SpotRoutes.AppSettings) { TabSurface { AppSettingsRoute(onBack = { navController.popBackStack() }) } }
        composable(SpotRoutes.About) { TabSurface { AboutRoute(onBack = { navController.popBackStack() }) } }
        composable(SpotRoutes.Help) { TabSurface { HelpRoute(onBack = { navController.popBackStack() }) } }

        composable(SpotRoutes.ExploreMap) {
            DataSurface(replaceWhenEmpty = false) {
                ExploreMapRoute(
                    onBack = { navController.popBackStack() },
                    onOpenDetails = { id -> navController.navigate(SpotRoutes.details(id)) { launchSingleTop = true } },
                )
            }
        }

        composable(
            route = SpotRoutes.Details,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) {
            TabSurface { DetailsRoute(onBack = { navController.popBackStack() }) }
        }
    }
}

/**
 * Even with no transition, NavHost keeps the outgoing screen for one more frame while the
 * new one is drawn. An opaque background makes the new screen fully cover the old one,
 * so the two never show through each other.
 */
@Composable
private fun TabSurface(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        content()
    }
}

/**
 * A data screen (Home, Search, Explore Map): the offline banner on top and, when [replaceWhenEmpty],
 * the "Try again" state instead of the screen when there are no spots at all. The map keeps its
 * own screen (it still works without pins), so it only gets the banner.
 */
@Composable
private fun DataSurface(replaceWhenEmpty: Boolean, content: @Composable () -> Unit) {
    TabSurface { ConnectivityFrame(replaceWhenEmpty = replaceWhenEmpty, content = content) }
}

/** Standard bottom-nav behaviour: one copy per tab, each tab's state saved and restored. */
fun NavHostController.navigateToTab(destination: SpotDestination) {
    navigate(destination.route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
