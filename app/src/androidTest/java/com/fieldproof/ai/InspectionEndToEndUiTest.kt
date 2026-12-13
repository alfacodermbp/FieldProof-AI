package com.fieldproof.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fieldproof.ai.di.AppContainer
import com.fieldproof.ai.domain.model.Inspection
import com.fieldproof.ai.domain.model.InspectionStatus
import com.fieldproof.ai.ui.screens.inventory.InventoryScreen
import com.fieldproof.ai.ui.screens.report.ReportScreen
import com.fieldproof.ai.ui.theme.FieldProofTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class InspectionEndToEndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun seedSampleInspection(id: String): AppContainer {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val container = AppContainer(ctx)
        runBlocking {
            val manifest = container.inventoryRepository.loadSampleManifest()
            container.inspectionRepository.saveInspection(
                Inspection(
                    id = id,
                    name = "UI Test Inspection",
                    location = "Zone T1",
                    inspectorName = "QA",
                    status = InspectionStatus.IN_PROGRESS,
                    manifestId = manifest.id,
                    createdAt = Instant.now(),
                    updatedAt = Instant.now(),
                    completedAt = null
                )
            )
            container.inventoryRepository.updateItemObservation(
                manifest.id,
                "DEMO-SKU-001",
                2,
                null,
                suspectedDamage = false,
                humanConfirmed = true
            )
        }
        return container
    }

    @Test
    fun inventoryScreen_rendersRealRoomManifestItems() {
        val id = "ui-test-inv-1"
        val container = seedSampleInspection(id)

        composeRule.setContent {
            FieldProofTheme(darkTheme = true) {
                InventoryScreen(
                    inspectionId = id,
                    container = container,
                    onStartScan = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("DEMO-SKU-001").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("DEMO-SKU-001").assertIsDisplayed()
        composeRule.onNodeWithText("Start Scanning").assertIsDisplayed()
    }

    @Test
    fun reportScreen_rendersOfflinePdfControls() {
        val id = "ui-test-rep-1"
        val container = seedSampleInspection(id)

        composeRule.setContent {
            FieldProofTheme(darkTheme = true) {
                ReportScreen(
                    inspectionId = id,
                    container = container,
                    onBack = {}
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Export PDF").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Export PDF").assertIsDisplayed()
        composeRule.onNodeWithText("Share PDF").assertIsDisplayed()
    }
}
