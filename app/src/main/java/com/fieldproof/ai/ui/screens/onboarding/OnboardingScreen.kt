package com.fieldproof.ai.ui.screens.onboarding

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import com.fieldproof.ai.di.AppContainer
import com.fieldproof.ai.domain.model.EngineStatus
import com.fieldproof.ai.ui.components.FieldProofActionButton
import com.fieldproof.ai.ui.components.StatusChip
import com.fieldproof.ai.ui.components.LocalMotionEnabled
import com.fieldproof.ai.ui.theme.*
import kotlinx.coroutines.launch

data class OnboardingPage(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val body: String
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(
    container: AppContainer,
    onComplete: () -> Unit
) {
    val engineStatus by container.aiEngineRepository.engineStatus.collectAsState(EngineStatus.Unavailable)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
    }

    val pages = listOf(
        OnboardingPage(Icons.Outlined.VerifiedUser,
            "FieldProof AI",
            "See. Verify. Act.\nAn intelligent inspection assistant for your business."),
        OnboardingPage(Icons.Outlined.WifiOff,
            "Offline Intelligence",
            "All processing happens on your device. Your data never leaves your phone."),
        OnboardingPage(Icons.Outlined.CameraAlt,
            "Camera Access",
            "FieldProof uses your camera to scan barcodes and capture inspection evidence."),
        OnboardingPage(Icons.Outlined.Memory,
            "Local AI Engine",
            "Connect an on-device AI model to unlock intelligent inspection guidance.")
    )

    val animate = LocalMotionEnabled.current
    val pager = rememberPagerState { pages.size }

    Box(
        Modifier
            .fillMaxSize()
            .background(Background)
    ) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            OnboardingPageContent(
                page = pages[page],
                isLastPage = page == pages.lastIndex,
                engineStatus = engineStatus
            )
        }

        // Pager indicators
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 140.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            repeat(pages.size) { idx ->
                val selected = idx == pager.currentPage
                Box(
                    Modifier
                        .height(4.dp)
                        .width(if (selected) 24.dp else 6.dp)
                        .background(
                            if (selected) Accent else Surface,
                            RoundedCornerShape(50.dp)
                        )
                )
            }
        }

        // CTA button
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 48.dp)
        ) {
            val isLast = pager.currentPage == pages.lastIndex
            val isCameraPage = pager.currentPage == 2
            FieldProofActionButton(
                text = when {
                    isLast -> "Start Inspecting"
                    isCameraPage && !cameraGranted -> "Grant Camera & Continue"
                    else -> "Continue"
                },
                onClick = {
                    if (isLast) {
                        scope.launch {
                            container.settingsRepository.setOnboardingCompleted(true)
                            onComplete()
                        }
                    } else {
                        if (isCameraPage && !cameraGranted) {
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                        scope.launch {
                            if (animate) pager.animateScrollToPage(pager.currentPage + 1)
                            else pager.scrollToPage(pager.currentPage + 1)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OnboardingPageContent(
    page: OnboardingPage,
    isLastPage: Boolean,
    engineStatus: EngineStatus
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(108.dp)
                .border(1.dp, Success.copy(.55f), CircleShape)
                .background(Brush.radialGradient(listOf(Success.copy(.26f), Background)), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(page.icon, null, tint = Accent, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(40.dp))
        Text(
            page.title,
            style = MaterialTheme.typography.headlineMedium,
            color = OnBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Text(
            page.body,
            style = MaterialTheme.typography.bodyLarge,
            color = OnSurface,
            textAlign = TextAlign.Center
        )
        if (isLastPage) {
            Spacer(Modifier.height(32.dp))
            val (label, active) = when (engineStatus) {
                EngineStatus.Ready    -> "Engine ready" to true
                is EngineStatus.Loading -> "Engine loading…" to false
                else                  -> "Engine unavailable" to false
            }
            StatusChip(label = label, isActive = active)
            if (engineStatus == EngineStatus.Unavailable) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "You can proceed without the AI engine.\nConnect it later in Device Lab.",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurface,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
