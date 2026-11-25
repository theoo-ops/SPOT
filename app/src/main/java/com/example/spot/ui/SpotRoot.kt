package com.example.spot.ui

import android.animation.ValueAnimator
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.spot.data.auth.AuthState
import com.example.spot.di.AppGraph
import com.example.spot.ui.auth.AuthFlow
import com.example.spot.ui.auth.VerifyEmailRoute
import com.example.spot.ui.motion.LocalAnimationsEnabled
import com.example.spot.ui.splash.SplashMotion
import com.example.spot.ui.splash.SpotSplash
import kotlinx.coroutines.delay

/**
 * Home (or Sign In, when signed out) is composed underneath from the start; the splash is an overlay
 * that fades away. It is not a nav destination, so Back can never return to it and the bottom bar needs
 * no hiding. Firebase knows who is signed in synchronously at launch, so the splash never waits for it.
 */
@Composable
fun SpotRoot() {
    val animate = remember { ValueAnimator.areAnimatorsEnabled() }
    var showSplash by rememberSaveable { mutableStateOf(true) }  // rotation doesn't replay it
    val authState by AppGraph.authRepository.authState.collectAsStateWithLifecycle()

    SystemBarIcons(lightIcons = showSplash, animate = animate)

    // Coming back from Settings (permission or location toggled): re-check location for every screen.
    LifecycleResumeEffect(Unit) {
        AppGraph.userLocationProvider.refresh()
        onPauseOrDispose { }
    }

    CompositionLocalProvider(LocalAnimationsEnabled provides animate) {
        Box(Modifier.fillMaxSize()) {
            when (val auth = authState) {
                // key(uid): a different account gets a brand-new app (back stack, tabs, saved screen
                // state); nothing from the previous account's screens survives.
                is AuthState.SignedIn -> key(auth.uid) { SpotApp() }
                is AuthState.Unverified -> key(auth.uid) { VerifyEmailRoute(auth.email) }
                AuthState.SignedOut -> AuthFlow()
            }
            AnimatedVisibility(
                visible = showSplash,
                enter = EnterTransition.None,
                exit = if (animate) {
                    fadeOut(tween(SplashMotion.ExitMs, easing = SplashMotion.EaseOut))
                } else {
                    ExitTransition.None
                },
            ) {
                SpotSplash(
                    animate = animate,
                    dataReady = true,  // later: your startup data state
                    onFinished = { showSplash = false },
                )
            }
        }
    }
}

/** White bar icons on the burgundy splash, dark ones on Home. */
@Composable
private fun SystemBarIcons(lightIcons: Boolean, animate: Boolean) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    // A restored activity (rotation, process death) shows no splash: MainActivity already chose dark
    // icons, and the visible screen may have changed them since (Details over a photo). Leave them.
    val startedWithSplash = remember { lightIcons }
    LaunchedEffect(lightIcons) {
        if (!startedWithSplash) return@LaunchedEffect
        if (!lightIcons && animate) delay(SplashMotion.BarIconsSwitchDelayMs.toLong())
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = !lightIcons
            isAppearanceLightNavigationBars = !lightIcons
        }
    }
}
