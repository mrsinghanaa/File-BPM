# Smart File Explorer

Native Android file manager, local Media3 music player, and real-time DSP BPM detection engine built with Kotlin, Jetpack Compose, Material 3, Room, and WorkManager.

## Architecture

- **Core (`core/`)**: Material 3 theme, DataStore preferences (`SettingsDataStore`), Room database (`SmartExplorerDatabase`), scoped/SAF permission manager (`PermissionManager`), type-safe Navigation Compose routes, and interactive `WaveformBeatCanvas`.
- **DSP BPM Engine (`audio/`)**: Pure-Kotlin offline pipeline:
  `MediaExtractor` -> `MediaCodec` -> Mono PCM & Resampling (`22050 Hz`) -> Hann-windowed Radix-2 FFT -> Positive Log-Compressed Spectral Flux -> Adaptive Onset Peak-Picking -> Zero-Mean Unbiased Autocorrelation (`40–240 BPM`) -> Harmonic Comb & Half/Double-Time Disambiguation -> Dynamic Programming Beat Tracker -> Multi-Factor Confidence Scoring.
- **Data & Domain (`domain/`, `data/`)**: Repository interfaces and implementations for `StatFs` + SAF + MediaStore file operations, SHA-256 duplicate detection, MediaStore `ContentObserver` music library sync, BPM cache validation, and playlist management.
- **Services (`services/`)**: Media3 `PlaybackService` (`MediaSessionService`) with audio focus & headphone disconnect handling, plus `BatchAnalysisCoordinator` and `BatchBpmWorker` (`WorkManager`) for controlled-concurrency batch analysis.

## Privacy & Scoped Storage

- Zero `INTERNET` permission: all file indexing, SHA-256 duplicate hashing, audio decoding, and BPM DSP run strictly offline on-device.
- Uses Scoped Storage (`READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE` maxSdk 32) and Storage Access Framework (`OpenDocumentTree` / `OpenDocument`) rather than broad `MANAGE_EXTERNAL_STORAGE`.

## Build & Test Instructions

```bash
# Run unit & Robolectric tests
gradle :app:testDebugUnitTest

# Assemble debug APK
gradle :app:assembleDebug
```
