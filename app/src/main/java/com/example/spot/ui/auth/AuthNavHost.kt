package com.example.spot.ui.auth

import android.net.Uri
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

private object AuthRoutes {
    const val SignIn = "sign-in"
    const val SignUp = "sign-up"
    const val Forgot = "forgot-password?email={${ForgotPasswordViewModel.KeyEmail}}"
    fun forgot(email: String) = "forgot-password?email=${Uri.encode(email)}"
}

/**
 * Shown instead of the app while signed out (SpotRoot decides). Its own back stack: signing in replaces
 * this whole flow, so Back can never return here, and signing out starts it fresh at Sign In.
 */
@Composable
fun AuthFlow() {
    val navController = rememberNavController()
    // Instant switches, like the app's tabs.
    NavHost(
        navController = navController,
        startDestination = AuthRoutes.SignIn,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable(AuthRoutes.SignIn) {
            SignInRoute(
                onCreateAccount = { navController.navigate(AuthRoutes.SignUp) { launchSingleTop = true } },
                onForgotPassword = { email -> navController.navigate(AuthRoutes.forgot(email)) { launchSingleTop = true } },
            )
        }
        composable(AuthRoutes.SignUp) {
            SignUpRoute(onSignIn = { if (!navController.popBackStack(AuthRoutes.SignIn, inclusive = false)) navController.navigate(AuthRoutes.SignIn) })
        }
        composable(
            route = AuthRoutes.Forgot,
            arguments = listOf(navArgument(ForgotPasswordViewModel.KeyEmail) { type = NavType.StringType; defaultValue = "" }),
        ) {
            ForgotPasswordRoute(onBack = { navController.popBackStack() })
        }
    }
}
