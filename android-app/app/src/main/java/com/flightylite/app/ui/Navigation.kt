package com.flightylite.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.flightylite.app.ui.screens.FlightDetailScreen
import com.flightylite.app.ui.screens.HomeScreen
import com.flightylite.app.ui.screens.SettingsScreen

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val DETAIL = "detail/{ident}"
    fun detail(ident: String) = "detail/$ident"
}

@Composable
fun FlightyLiteNavGraph(
    viewModel: FlightViewModel,
    initialFlightIdent: String? = null
) {
    val navController = rememberNavController()
    val flights by viewModel.flights.collectAsState()
    val alerts by viewModel.alerts.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val fcmToken by viewModel.fcmToken.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()

    LaunchedEffect(initialFlightIdent) {
        if (!initialFlightIdent.isNullOrBlank()) {
            navController.navigate(Routes.detail(initialFlightIdent)) {
                launchSingleTop = true
            }
        }
    }

    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                flights = flights,
                isRefreshing = isRefreshing,
                statusMessage = statusMessage,
                onDismissMessage = viewModel::clearStatusMessage,
                onRefreshClick = viewModel::refreshAllFlights,
                onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                onFlightClick = { ident -> navController.navigate(Routes.detail(ident)) }
            )
        }

        composable(
            route = Routes.DETAIL,
            arguments = listOf(navArgument("ident") { type = NavType.StringType })
        ) { backStackEntry ->
            val ident = backStackEntry.arguments?.getString("ident").orEmpty()
            val flight = flights.firstOrNull { it.ident.equals(ident, ignoreCase = true) }
            val flightAlerts = alerts.filter { it.ident.equals(ident, ignoreCase = true) }
            FlightDetailScreen(
                flight = flight,
                alerts = flightAlerts,
                onBackClick = { navController.popBackStack() }
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                fcmToken = fcmToken,
                aeroApiKey = settings.aeroApiKey,
                statusMessage = statusMessage,
                onDismissMessage = viewModel::clearStatusMessage,
                onSaveApiKey = viewModel::saveAeroApiKey,
                onSendTestNotification = viewModel::sendLocalTestNotification,
                onBackClick = { navController.popBackStack() }
            )
        }
    }
}
