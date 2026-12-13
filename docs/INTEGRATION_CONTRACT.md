# FieldProof AI — Integration Contract

This document defines every interface an AI coding agent must implement to
connect the AI engine, database and camera to the frontend.

---

## 1. AI Engine

### Interface: `AiEngineRepository`
```kotlin
interface AiEngineRepository {
    val engineStatus: Flow<EngineStatus>
    suspend fun getNextAction(context: InspectionContext): AgentAction
    suspend fun runBenchmark(): PerformanceMetrics
}
```

### `EngineStatus` states
```kotlin
sealed class EngineStatus {
    object Unavailable : EngineStatus()       // Engine not present / not downloaded
    data class Loading(val progress: Float) : EngineStatus()  // Downloading / initialising
    object Ready : EngineStatus()             // Ready for inference
    data class Error(val message: String) : EngineStatus()
}
```

### `AgentAction`
```kotlin
data class AgentAction(
    val id: String,
    val headline: String,                     // e.g. "Scan barcode on shelf B3"
    val explanation: String,
    val sopReference: SopReference?,
    val evidenceRequirements: List<String>,
    val confidence: Float                     // 0.0–1.0
)
```

### `InspectionContext` (input to AI)
```kotlin
data class InspectionContext(
    val inspectionId: String,
    val manifest: Manifest,
    val observations: List<ScanObservation>,
    val discrepancies: List<Discrepancy>
)
```

---

## 2. Inspection Repository

### Interface: `InspectionRepository`
```kotlin
interface InspectionRepository {
    fun getAllInspections(): Flow<List<Inspection>>
    suspend fun getInspection(id: String): Inspection?
    suspend fun saveInspection(inspection: Inspection)
    suspend fun updateInspection(inspection: Inspection)
    suspend fun deleteInspection(id: String)
    fun getActiveInspection(): Flow<Inspection?>
}
```

---

## 3. Inventory Repository

### Interface: `InventoryRepository`
```kotlin
interface InventoryRepository {
    fun getManifest(manifestId: String): Flow<Manifest?>
    suspend fun importCsv(uri: Uri): Result<Manifest>
    suspend fun deleteManifest(manifestId: String)
}
```

---

## 4. Scan / Camera Repository

### Interface: `ScanRepository`
```kotlin
interface ScanRepository {
    suspend fun processFrame(bitmap: Bitmap): ScanObservation
    fun getObservations(inspectionId: String): Flow<List<ScanObservation>>
    suspend fun saveObservation(observation: ScanObservation)
}
```

The frontend passes each captured frame as a `Bitmap`. The implementation
runs barcode detection (ML Kit or ZXing) and OCR (ML Kit Text Recognition).

---

## 5. SOP Repository

### Interface: `SopRepository`
```kotlin
interface SopRepository {
    fun getAllDocuments(): Flow<List<SopDocument>>
    suspend fun importDocument(uri: Uri): Result<SopDocument>
    suspend fun search(query: String): List<SopSection>
    suspend fun deleteDocument(id: String)
}
```

---

## 6. Report Repository

### Interface: `ReportRepository`
```kotlin
interface ReportRepository {
    suspend fun generateReport(inspectionId: String): InspectionReport
    suspend fun exportPdf(report: InspectionReport, outputUri: Uri): Result<Unit>
    fun getReport(inspectionId: String): Flow<InspectionReport?>
}
```

---

## 7. Navigation Routes

```kotlin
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
}
```

---

## 8. AppContainer — DI Wiring Point

```kotlin
class AppContainer(context: Context) {
    // Replace fake with real implementation here:
    val inspectionRepository: InspectionRepository = FakeInspectionRepository()
    val inventoryRepository: InventoryRepository   = FakeInventoryRepository()
    val aiEngineRepository: AiEngineRepository     = FakeAiEngineRepository()
    val scanRepository: ScanRepository             = FakeScanRepository()
    val sopRepository: SopRepository               = FakeSopRepository()
    val reportRepository: ReportRepository         = FakeReportRepository()
}
```

---

## 9. Domain Model Reference

See `domain/model/` for full data class definitions:

| Model               | Key fields                                              |
|---------------------|---------------------------------------------------------|
| `Inspection`        | id, name, status, manifestId, createdAt, completedAt   |
| `InventoryItem`     | sku, name, barcode, expectedQty, observedQty, imageUri |
| `Manifest`          | id, name, items, importedAt, source                    |
| `ScanObservation`   | id, inspectionId, barcode, ocrText, imageUri, timestamp|
| `Discrepancy`       | id, type, severity, itemSku, details, evidenceUris     |
| `SopDocument`       | id, title, uri, sections, importedAt                   |
| `SopSection`        | documentId, title, body, pageNumber                    |
| `SopReference`      | documentId, sectionTitle, snippet                      |
| `AgentAction`       | id, headline, explanation, sopReference, confidence    |
| `InspectionReport`  | inspectionId, summary, discrepancies, evidenceUris     |
| `EngineStatus`      | Unavailable / Loading(progress) / Ready / Error        |
| `PerformanceMetrics`| inferenceLatencyMs, ocrLatencyMs, availableMemoryMb    |
