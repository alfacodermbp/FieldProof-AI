# FieldProof AI — Requirements

## Product Vision
Transform an Android smartphone into an offline-first inventory verification and
inspection assistant for small businesses, warehouses and retailers.

## Functional Requirements

### FR-01 Onboarding
- REQ-01-1: Show minimal brand introduction on first launch only.
- REQ-01-2: Explain offline intelligence and local data privacy in plain language.
- REQ-01-3: Request and explain the camera permission with rationale.
- REQ-01-4: Display actual local AI engine availability status (not invented).
- REQ-01-5: Show model setup and download progress when a model is being prepared.

### FR-02 Home Dashboard
- REQ-02-1: Primary action to start a new inspection.
- REQ-02-2: Resume any in-progress inspection.
- REQ-02-3: Display recent inspection list with status and date.
- REQ-02-4: Show verified vs expected item count from real data only.
- REQ-02-5: Indicate offline/online connectivity state.
- REQ-02-6: Show local AI engine status (ready, unavailable, loading).
- REQ-02-7: Quick links to reports and inventory.

### FR-03 Inventory and Manifest
- REQ-03-1: Import CSV manifest files via system file picker.
- REQ-03-2: Display expected product list with SKU, name and quantity.
- REQ-03-3: Search inventory by SKU, barcode or product name.
- REQ-03-4: Show expected vs observed quantities side by side.
- REQ-03-5: Validate CSV on import and surface errors clearly.
- REQ-03-6: Label sample/demo inventory mode visibly when active.

### FR-04 Live Inspection Camera
- REQ-04-1: Full-screen CameraX-ready preview surface.
- REQ-04-2: Animated scanning brackets and framing guides.
- REQ-04-3: Display barcode recognition results when available.
- REQ-04-4: Display OCR text results when available.
- REQ-04-5: Capture and rescan actions.
- REQ-04-6: Flashlight toggle.
- REQ-04-7: Manual quantity entry and confirmation.
- REQ-04-8: Real-time inspection progress indicator.
- REQ-04-9: AI-generated next-action panel (unavailable state until engine connected).
- REQ-04-10: Evidence quality warning when image is insufficient.
- REQ-04-11: Permission-denied and camera-error states with recovery path.

### FR-05 Intelligent Inspection Agent
- REQ-05-1: Display current inspection objective.
- REQ-05-2: Show next recommended action from AI engine (unavailable until connected).
- REQ-05-3: Show evidence-backed explanations for recommendations.
- REQ-05-4: Reference applicable SOP sections.
- REQ-05-5: Warn about missing evidence.
- REQ-05-6: Confirm, correct, rescan and skip actions.
- REQ-05-7: All text resources support English and Hindi (strings.xml + values-hi).

### FR-06 Discrepancy Centre
- REQ-06-1: Show missing, unexpected, quantity-mismatch, unreadable-label,
  duplicate-scan and suspected-damage discrepancy types.
- REQ-06-2: Severity filter (critical, warning, info).
- REQ-06-3: Photographic evidence per discrepancy.
- REQ-06-4: Recommended corrective action per discrepancy.
- REQ-06-5: Mark suspected-damage items for human confirmation.

### FR-07 Inspection Report
- REQ-07-1: Inspection summary with date, inspector, location.
- REQ-07-2: Verified vs expected item counts (real data only).
- REQ-07-3: Discrepancy counts by type.
- REQ-07-4: Evidence thumbnail grid.
- REQ-07-5: SOP references cited.
- REQ-07-6: AI recommendations section (unavailable until engine connected).
- REQ-07-7: Human confirmation status per flagged item.
- REQ-07-8: Export report as PDF and share via system intent.

### FR-08 SOP Knowledge Library
- REQ-08-1: Import SOP documents via system file picker.
- REQ-08-2: Search and browse imported documents.
- REQ-08-3: Display relevant sections from search results.
- REQ-08-4: Identify source document and section for every retrieved instruction.

### FR-09 Inspection History
- REQ-09-1: List all saved inspections with search and filter.
- REQ-09-2: Resume any unfinished inspection.
- REQ-09-3: Open previously generated report.
- REQ-09-4: Delete inspection with confirmation dialog.

### FR-10 Device Intelligence Lab
- REQ-10-1: Show actual model name and availability from the AI engine.
- REQ-10-2: Display inference latency measured at runtime (not invented).
- REQ-10-3: Display OCR and barcode processing latency measured at runtime.
- REQ-10-4: Show available memory from Android MemoryInfo API.
- REQ-10-5: Show thermal status when the API is available on the device.
- REQ-10-6: Display current execution mode (CPU / GPU / NPU) from the engine.
- REQ-10-7: Provide benchmark controls that run real measurements.

### FR-11 Settings
- REQ-11-1: Theme selection (system / light / dark).
- REQ-11-2: Language selection (English / Hindi).
- REQ-11-3: Local model management (list, download, delete).
- REQ-11-4: Offline preferences toggle.
- REQ-11-5: Privacy settings and local data management (clear data).
- REQ-11-6: Accessibility settings including reduced-motion toggle.

## Non-Functional Requirements
- NFR-01: Offline-first. All core workflows must function without network.
- NFR-02: No invented data. All numbers shown must come from real runtime values.
- NFR-03: Performance. Smooth 60 fps UI on a mid-range Android device.
- NFR-04: Accessibility. WCAG AA contrast, content descriptions, font scaling.
- NFR-05: Privacy. No data leaves the device without explicit user action.
- NFR-06: Modular. AI engine, database and camera can be swapped via interfaces.
- NFR-07: Battery. Animations respect reduced-motion; camera releases on pause.
- NFR-08: Lifecycle. Inspection state survives rotation and process death via ViewModel + SavedState.
