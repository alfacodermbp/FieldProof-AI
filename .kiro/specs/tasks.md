# FieldProof AI — Task Breakdown

## Status Legend
- [ ] Not started
- [x] Complete
- [~] In progress

---

## Phase 1 — Project Scaffold
- [x] Create directory structure
- [x] Write requirements.md
- [x] Write design.md
- [x] Write tasks.md
- [x] Write steering files
- [x] Write ARCHITECTURE.md
- [x] Write INTEGRATION_CONTRACT.md
- [x] Write FEATURE_STATUS.md
- [x] Write ACCEPTANCE_TESTS.md

## Phase 2 — Gradle & Build Config
- [x] Root build.gradle.kts
- [x] App build.gradle.kts (libs, compose, kapt/ksp)
- [x] settings.gradle.kts
- [x] gradle.properties
- [x] AndroidManifest.xml

## Phase 3 — Domain Layer
- [x] Domain models (Inspection, InventoryItem, Manifest, etc.)
- [x] Repository interfaces
- [x] UI state sealed classes

## Phase 4 — Design System
- [x] Color.kt
- [x] Type.kt
- [x] Theme.kt
- [x] Shape.kt

## Phase 5 — Reusable Components
- [x] ScanBracket
- [x] AccentButton
- [x] StatusChip
- [x] SeverityBadge
- [x] EvidenceCard
- [x] InspectionProgressBar
- [x] EmptyState
- [x] ErrorState
- [x] PermissionRationale
- [x] LoadingOverlay
- [x] BottomNavBar
- [x] MetricCard

## Phase 6 — Navigation
- [x] NavGraph.kt with all routes

## Phase 7 — Screens
- [x] OnboardingScreen
- [x] HomeScreen
- [x] InventoryScreen
- [x] CameraScreen
- [x] AgentScreen
- [x] DiscrepancyScreen
- [x] ReportScreen
- [x] SopLibraryScreen
- [x] HistoryScreen
- [x] DevLabScreen
- [x] SettingsScreen

## Phase 8 — ViewModels
- [x] HomeViewModel
- [x] InspectionViewModel
- [x] InventoryViewModel
- [x] CameraViewModel
- [x] AgentViewModel
- [x] DiscrepancyViewModel
- [x] ReportViewModel
- [x] SopViewModel
- [x] HistoryViewModel
- [x] DevLabViewModel
- [x] SettingsViewModel

## Phase 9 — Fake Repositories (preview/test only)
- [x] FakeInspectionRepository
- [x] FakeInventoryRepository
- [x] FakeAiEngineRepository

## Phase 10 — DI Container
- [x] AppContainer (simple manual DI)
- [x] FieldProofApplication

## Phase 11 — String Resources
- [x] strings.xml (English)
- [x] strings.xml (Hindi values-hi)

## Phase 12 — QA
- [ ] Unit tests for ViewModels
- [ ] Navigation route tests
- [ ] Debug build compilation
