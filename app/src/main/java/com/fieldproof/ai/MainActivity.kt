package com.fieldproof.ai

import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.rememberNavController
import com.fieldproof.ai.domain.model.AppLanguageMode
import com.fieldproof.ai.domain.model.AppSettings
import com.fieldproof.ai.domain.model.AppThemeMode
import com.fieldproof.ai.ui.navigation.FieldProofNavGraph
import com.fieldproof.ai.ui.navigation.Routes
import com.fieldproof.ai.ui.theme.Background
import com.fieldproof.ai.ui.theme.FieldProofTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as FieldProofApplication).container

        // Read persisted onboarding status once for initial start destination
        val initialSettings = runCatching {
            runBlocking { container.settingsRepository.settings.first() }
        }.getOrDefault(AppSettings())

        val startDestination = if (initialSettings.onboardingCompleted) {
            Routes.HOME
        } else {
            Routes.ONBOARDING
        }

        setContent {
            val settings by container.settingsRepository.settings.collectAsState(initial = initialSettings)

            LaunchedEffect(Unit) {
                container.performanceMonitor.markFirstFrameRendered()
            }

            val darkTheme = when (settings.theme) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            val baseContext = LocalContext.current
            val baseConfig = LocalConfiguration.current
            val localizedContext = remember(settings.language, baseContext, baseConfig) {
                val locale = when (settings.language) {
                    AppLanguageMode.HINDI -> Locale("hi")
                    AppLanguageMode.ENGLISH -> Locale.ENGLISH
                }
                Locale.setDefault(locale)
                val config = Configuration(baseConfig).apply { setLocale(locale) }
                val resContext = baseContext.createConfigurationContext(config)
                object : ContextWrapper(baseContext) {
                    override fun getResources(): Resources = resContext.resources
                }
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalActivityResultRegistryOwner provides this@MainActivity
            ) {
                FieldProofTheme(darkTheme = darkTheme) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = if (darkTheme) Background else androidx.compose.material3.MaterialTheme.colorScheme.background
                    ) {
                        val navController = rememberNavController()
                        FieldProofNavGraph(
                            navController = navController,
                            startDestination = startDestination,
                            container = container
                        )
                    }
                }
            }
        }
    }
}
