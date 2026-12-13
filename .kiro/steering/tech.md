# FieldProof AI — Technology Steering

## Stack
- Language: Kotlin (100%)
- UI: Jetpack Compose + Material 3
- Architecture: MVVM + Repository pattern
- Async: Kotlin Coroutines + StateFlow
- Navigation: Navigation Compose
- Build: Gradle Kotlin DSL
- Min SDK: 26 (Android 8.0)
- Target SDK: 35
- Compile SDK: 35

## Architecture Layers
```
app/
  domain/           ← Models + Repository interfaces (pure Kotlin, no Android deps)
  data/             ← Repository implementations + Room DAOs (NOT yet implemented)
  data/fake/        ← In-memory fake repos for Compose previews and tests ONLY
  ui/theme/         ← Color, Type, Shape, Theme
  ui/components/    ← Reusable Compose components
  ui/screens/       ← One package per screen, Screen.kt + ViewModel.kt
  ui/navigation/    ← NavGraph, Routes
  viewmodel/        ← Shared ViewModels (if cross-screen)
  di/               ← AppContainer (manual DI)
```

## Coding Standards
- One Composable per file for top-level screens.
- ViewModel exposes `StateFlow<ScreenUiState>`.
- UI state is a sealed class with Loading, Success, Error, Unavailable variants.
- No business logic in Composables.
- No hardcoded strings in Composable code — always use `stringResource`.
- Previews use fake data only; annotate with `@Preview` and use `FakeX` repos.
- CameraX integration point: `CameraPreviewSurface` composable accepts a
  `LifecycleOwner` and exposes a callback. Real binding done in `CameraViewModel`.
- Room integration point: each repository interface has a `RoomX` implementation
  stub that throws `NotImplementedError` until real implementation is added.

## Dependency Versions (libs.versions.toml)
See build files. Key versions:
- compose-bom: 2024.09.00
- navigation-compose: 2.8.0
- room: 2.6.1
- camerax: 1.3.4
- lifecycle: 2.8.6
- hilt: not used (manual DI to keep it lightweight for hackathon scope)
