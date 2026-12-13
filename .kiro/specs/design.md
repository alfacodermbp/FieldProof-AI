# FieldProof AI — Design Specification

## Design Language: Industrial Intelligence

The visual language is dark, precise and purposeful. It evokes professional
inspection tooling — not a consumer app, not a generic dashboard. Every element
serves a function.

## Color Palette

| Token              | Hex       | Use                              |
|--------------------|-----------|----------------------------------|
| `background`       | `#090D0B` | Primary screen background        |
| `surface`          | `#141C17` | Cards, bottom sheet, nav bar     |
| `surfaceElevated`  | `#1D2921` | Raised cards, dialogs            |
| `accent`           | `#B6F34A` | Primary CTA, active state, scan  |
| `onBackground`     | `#F5F7F4` | Primary text                     |
| `onSurface`        | `#9CA9A0` | Secondary text, labels           |
| `warning`          | `#F5B942` | Warnings, quantity mismatch      |
| `critical`         | `#EF5350` | Critical discrepancy, errors     |
| `onAccent`         | `#090D0B` | Text on accent button            |

## Typography

Font family: **Inter** (via Google Fonts) + system fallback.

| Style         | Size  | Weight   | Use                        |
|---------------|-------|----------|----------------------------|
| `displayLarge`| 32sp  | SemiBold | Hero metric (86%, 12/14)   |
| `headlineMed` | 24sp  | Medium   | Screen titles              |
| `titleLarge`  | 20sp  | Medium   | Section headings           |
| `titleMed`    | 16sp  | Medium   | Card titles                |
| `bodyLarge`   | 16sp  | Regular  | Primary body               |
| `bodyMed`     | 14sp  | Regular  | Secondary body             |
| `labelLarge`  | 14sp  | Medium   | Buttons                    |
| `labelSmall`  | 11sp  | Medium   | Chips, badges, metadata    |

## Spacing Grid

4dp base unit. Use multiples: 4, 8, 12, 16, 20, 24, 32, 48, 64.
Screen horizontal padding: 16dp. Bottom nav safe area: 80dp.

## Elevation

Elevation is expressed through color lightness only (no box-shadow tinting).
background < surface < surfaceElevated. No Material drop shadows on dark surfaces.

## Shape

Corner radius:
- Buttons: 12dp
- Cards: 16dp
- Bottom sheets: top corners 24dp
- Chips/badges: fully rounded (50dp)
- Camera overlay brackets: 0dp (sharp, industrial)

## Iconography

Material Symbols Outlined, weight 300, optical size 24.
Stroke is thinner than filled icons — matches the precise aesthetic.

## Animation Principles

All animations must:
1. Have a clear purpose (communicate state, guide attention).
2. Respect `Settings.Global.ANIMATOR_DURATION_SCALE` (reduce/stop on 0).
3. Complete within 300 ms for transitions, 500 ms for progress, 1000 ms max for scanning.

| Animation              | Duration | Easing              |
|------------------------|----------|---------------------|
| Screen transition      | 250 ms   | FastOutSlowIn       |
| Scan bracket pulse     | 1000 ms  | Spring (k=400,d=30) |
| Progress fill          | 500 ms   | LinearOutSlowIn     |
| Haptic: success scan   | —        | HapticFeedbackConst.CONFIRM |
| Haptic: discrepancy    | —        | HapticFeedbackConst.REJECT  |
| Panel expand/collapse  | 200 ms   | Spring (k=600,d=25) |

Avoid: heavy enter/exit, lottie files, continuous particle effects.

## Screen-by-Screen Layout

### Onboarding
- Full-screen dark background.
- Large headline + single illustration (SVG/Canvas drawn).
- Pager indicator at bottom.
- Single "Continue" CTA per page.
- Final page: live AI status chip.

### Home Dashboard
- Edge-to-edge. No top app bar on home.
- Full-width "Start Inspection" primary button (accent fill, 56dp tall).
- Stats row: 3 chips (Verified count, Discrepancies, Last date).
- Recent list: compact item rows with status dot.
- Bottom: offline chip + engine status chip.
- Bottom navigation: Home | Scan | Reports | Settings.

### Inventory
- Top search bar (always visible, 48dp).
- Chip row for filter (All / Missing / Mismatch).
- List: SKU · Name · Expected qty · Observed qty.
- Observed qty highlighted accent if match, warning if mismatch.

### Camera (Live Inspection)
- Full-screen CameraX preview (no status bar inset).
- Scanning brackets: four corner L-shapes in accent, animated pulse.
- Top overlay: back button + flashlight toggle + item counter.
- Bottom overlay: 72dp capture button + rescan.
- Slide-up panel: AI next action (unavailable state if engine not ready).
- Result banner: slides in from bottom on barcode/OCR hit.

### Agent
- Split view: objective header + scrollable evidence list.
- Action bar at bottom: Confirm | Correct | Rescan | Skip.
- SOP reference chip on each recommendation.
- Missing evidence banner (warning color).

### Discrepancy Centre
- Filter chips: All | Critical | Warning | Info.
- Cards: type icon + description + severity badge + thumbnail.
- Swipe-to-expand for evidence detail.

### Report
- Summary header with circular progress (like reference screenshot).
- Section list: Items · Discrepancies · Evidence · SOPs · Recommendations.
- Sticky bottom: Export PDF + Share buttons.

### SOP Library
- Search bar + document list.
- Document viewer with section highlighting.
- Source badge on every retrieved section.

### History
- Search bar + date filter.
- Status-colored rows (Complete / In Progress / Flagged).
- Long-press → delete with confirmation.

### Device Intelligence Lab
- Metric cards: 2-column grid.
- Each card: label + live value + unit.
- "Run Benchmark" button (disabled until engine available).
- All values sourced from real APIs — never hardcoded.

### Settings
- Grouped list (Material 3 preference-style).
- Inline toggles and dropdowns.

## Component Inventory
See `ui/components/` for implementations:
- `ScanBracket` — animated corner brackets
- `AccentButton` — primary CTA
- `StatusChip` — engine/connectivity status
- `SeverityBadge` — critical/warning/info
- `EvidenceCard` — photo + meta
- `InspectionProgressBar` — linear with fraction label
- `EmptyState` — icon + headline + subtext
- `ErrorState` — icon + message + retry
- `PermissionRationale` — icon + explanation + grant button
- `LoadingOverlay` — full-screen spinner
- `BottomNavBar` — 4-tab navigation
- `ConfirmDeleteDialog` — destructive confirm
- `MetricCard` — label + value + unit (Dev Lab)
