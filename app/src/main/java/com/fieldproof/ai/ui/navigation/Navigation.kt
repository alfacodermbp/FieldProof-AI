package com.fieldproof.ai.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.fieldproof.ai.ui.components.LocalMotionEnabled
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.*
import androidx.navigation.compose.*
import com.fieldproof.ai.di.AppContainer
import com.fieldproof.ai.domain.model.AppSettings
import com.fieldproof.ai.domain.model.PerformanceMetrics
import com.fieldproof.ai.ui.components.rememberAnimationsEnabled
import com.fieldproof.ai.ui.screens.onboarding.OnboardingScreen
import com.fieldproof.ai.ui.screens.home.HomeScreen
import com.fieldproof.ai.ui.screens.inventory.InventoryScreen
import com.fieldproof.ai.ui.screens.camera.CameraScreen
import com.fieldproof.ai.ui.screens.agent.AgentScreen
import com.fieldproof.ai.ui.screens.discrepancy.DiscrepancyScreen
import com.fieldproof.ai.ui.screens.report.ReportScreen
import com.fieldproof.ai.ui.screens.sop.SopLibraryScreen
import com.fieldproof.ai.ui.screens.history.HistoryScreen
import com.fieldproof.ai.ui.screens.devlab.DevLabScreen
import com.fieldproof.ai.ui.screens.settings.SettingsScreen

object Routes {
    const val ONBOARDING     = "onboarding"
    const val HOME           = "home"
    const val INVENTORY      = "inventory/{inspectionId}"
    const val CAMERA         = "camera/{inspectionId}"
    const val AGENT          = "agent/{inspectionId}"
    const val DISCREPANCY    = "discrepancy/{inspectionId}"
    const val REPORT         = "report/{inspectionId}"
    const val SOP_LIBRARY    = "sop_library"
    const val HISTORY        = "history"
    const val DEV_LAB        = "dev_lab"
    const val SETTINGS       = "settings"

    fun inventory(id: String)   = "inventory/$id"
    fun camera(id: String)      = "camera/$id"
    fun agent(id: String)       = "agent/$id"
    fun discrepancy(id: String) = "discrepancy/$id"
    fun report(id: String)      = "report/$id"
}

@Composable
fun FieldProofNavGraph(
    navController: NavHostController,
    startDestination: String,
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val metrics by container.aiEngineRepository.getPerformanceMetrics()
        .collectAsStateWithLifecycle(initialValue = PerformanceMetrics(null, null, null, null, null, null, null))
    val animationsEnabled = rememberAnimationsEnabled(settings.reducedMotion, metrics.thermalStatus)

    CompositionLocalProvider(LocalMotionEnabled provides animationsEnabled) {
        InspectionDestinations(navController, startDestination, container, modifier)
    }
}

@Composable
private fun InspectionDestinations(
    navController: NavHostController,
    startDestination: String,
    container: AppContainer,
    modifier: Modifier
) {
    val animationsEnabled = LocalMotionEnabled.current
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = {
            if (animationsEnabled) {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(220)) +
                    fadeIn(tween(220))
            } else EnterTransition.None
        },
        exitTransition = {
            if (animationsEnabled) {
                fadeOut(tween(160))
            } else ExitTransition.None
        },
        popEnterTransition = {
            if (animationsEnabled) {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(220)) +
                    fadeIn(tween(220))
            } else EnterTransition.None
        },
        popExitTransition = {
            if (animationsEnabled) {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(200)) +
                    fadeOut(tween(180))
            } else ExitTransition.None
        }
    ) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                container = container,
                onComplete = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.HOME) {
            HomeScreen(
                container = container,
                onNewInspection = { id -> navController.navigate(Routes.inventory(id)) },
                onResumeInspection = { id -> navController.navigate(Routes.camera(id)) },
                onOpenReport = { id -> navController.navigate(Routes.report(id)) },
                onOpenHistory = { navController.navigate(Routes.HISTORY) },
                onOpenSop = { navController.navigate(Routes.SOP_LIBRARY) },
                onOpenDevLab = { navController.navigate(Routes.DEV_LAB) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
            )
        }
        composable(
            Routes.INVENTORY,
            arguments = listOf(navArgument("inspectionId") { type = NavType.StringType })
        ) { back ->
            val id = back.arguments?.getString("inspectionId") ?: return@composable
            InventoryScreen(
                inspectionId = id,
                container = container,
                onStartScan = { navController.navigate(Routes.camera(id)) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            Routes.CAMERA,
            arguments = listOf(navArgument("inspectionId") { type = NavType.StringType })
        ) { back ->
            val id = back.arguments?.getString("inspectionId") ?: return@composable
            CameraScreen(
                inspectionId = id,
                container = container,
                onOpenAgent = { navController.navigate(Routes.agent(id)) },
                onOpenDiscrepancy = { navController.navigate(Routes.discrepancy(id)) },
                onFinish = {
                    navController.navigate(Routes.report(id)) {
                        popUpTo(Routes.HOME)
                        launchSingleTop = true
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            Routes.AGENT,
            arguments = listOf(navArgument("inspectionId") { type = NavType.StringType })
        ) { back ->
            val id = back.arguments?.getString("inspectionId") ?: return@composable
            AgentScreen(
                inspectionId = id,
                container = container,
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            Routes.DISCREPANCY,
            arguments = listOf(navArgument("inspectionId") { type = NavType.StringType })
        ) { back ->
            val id = back.arguments?.getString("inspectionId") ?: return@composable
            DiscrepancyScreen(
                inspectionId = id,
                container = container,
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            Routes.REPORT,
            arguments = listOf(navArgument("inspectionId") { type = NavType.StringType })
        ) { back ->
            val id = back.arguments?.getString("inspectionId") ?: return@composable
            ReportScreen(
                inspectionId = id,
                container = container,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.SOP_LIBRARY) {
            SopLibraryScreen(container = container, onBack = { navController.popBackStack() })
        }
        composable(Routes.HISTORY) {
            HistoryScreen(
                container = container,
                onOpenManifest = { id -> navController.navigate(Routes.inventory(id)) },
                onOpenInspection = { id -> navController.navigate(Routes.report(id)) },
                onResumeInspection = { id -> navController.navigate(Routes.camera(id)) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.DEV_LAB) {
            DevLabScreen(container = container, onBack = { navController.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(container = container, onBack = { navController.popBackStack() })
        }
    }
}
