# Repository working notes

## Current priority

Make the Leisure app solid on the Supernote A5X (Android 8.1, PX30, 2 GB RAM). Keep changes small and device-testable.

## Rules

- `minSdk` stays 27. Lint `NewApi` is an error.
- No `INTERNET` permission until the sync/catalog phase is approved.
- Shared Supernote code goes in `:core`. App screens go in the app module.
- The comic engine mirrors Leisure Vaachak (`vaachak-mobile`). Keep it close to that.
- Never copy AGPL code (for example inkread) into this MIT repository.
- Do not add to `config/detekt/baseline.xml`. Fix the finding instead.

## Validation

```bash
./gradlew detekt
./gradlew :core:testDebugUnitTest :leisure:testDebugUnitTest
./gradlew :core:lintDebug :leisure:lintDebug
./gradlew :leisure:assembleDebug
```
